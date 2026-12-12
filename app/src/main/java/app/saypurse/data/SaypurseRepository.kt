package app.saypurse.data

import app.saypurse.core.Action
import app.saypurse.core.Answer
import app.saypurse.core.Change
import app.saypurse.core.SavedEntry
import app.saypurse.core.answer
import app.saypurse.core.isBangla
import app.saypurse.core.Agent
import app.saypurse.core.AgentContext
import app.saypurse.core.AgentReply
import app.saypurse.core.ApiException
import app.saypurse.core.DraftEntry
import app.saypurse.core.FallbackTranscriber
import app.saypurse.core.GEMINI_MODEL
import app.saypurse.core.GEMINI_OPENAI_URL
import app.saypurse.core.GeminiTranscriber
import app.saypurse.core.GroqTranscriber
import app.saypurse.core.Direction
import app.saypurse.core.Kind
import app.saypurse.core.Ledger
import app.saypurse.core.PersonTxn
import app.saypurse.core.ModelConfig
import app.saypurse.core.ReplyType
import app.saypurse.core.STARTER_CATEGORIES
import app.saypurse.core.STARTER_SOURCES
import app.saypurse.core.Transcriber
import app.saypurse.core.Turn
import app.saypurse.core.ME
import app.saypurse.core.MemberBalance
import app.saypurse.core.Transfer
import app.saypurse.core.SavedTripExpense
import app.saypurse.core.TripChange
import app.saypurse.core.TripExpense
import app.saypurse.core.renamed
import app.saypurse.core.TripInfo
import app.saypurse.core.TripItem
import app.saypurse.core.TripStart
import app.saypurse.core.renameDraftPerson as renameInDraft
import app.saypurse.core.settleUp
import app.saypurse.core.shareOf
import app.saypurse.core.tripBalances
import app.saypurse.core.tripTotal
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.time.LocalDate

/** Turns Utterances into Conversation turns and Drafts, and saves approved Drafts as Entries. */
class SaypurseRepository(private val db: SaypurseDb, val settings: Settings) {
    private val dao = db.dao()
    private val lock = Mutex()
    private val draftJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val draftSerializer = ListSerializer(DraftEntry.serializer())
    private val tripItems = ListSerializer(TripItem.serializer())
    private val tripChanges = ListSerializer(TripChange.serializer())
    private val names = ListSerializer(String.serializer())

    val messages = dao.messages()

    /** Every saved Person name and Alias, lowercased: anything else in a Draft is an unknown name. */
    val knownNames: Flow<Set<String>> = combine(dao.peopleFlow(), dao.aliasesFlow()) { people, aliases ->
        (people.map { it.name.lowercase().trim() } + aliases.map { it.key }).toSet()
    }

    /** People with their Ledgers, biggest Balance first. */
    val people: Flow<List<PersonLedger>> = combine(dao.peopleFlow(), dao.personEntries()) { people, entries ->
        val byPerson = entries.groupBy { it.personId }
        people.map { p -> PersonLedger(p, ledgerOf(byPerson[p.id].orEmpty())) }
            .sortedWith(compareByDescending<PersonLedger> { kotlin.math.abs(it.ledger.balance) }.thenBy { it.person.name })
    }

    fun person(id: Long): Flow<PersonLedger?> =
        combine(people) { it.first().firstOrNull { pl -> pl.person.id == id } }
    fun labels(kind: Kind) = dao.labels(kind.dbName)

    /** True while the Agent can't be reached and Utterances are waiting as Pending. */
    private val _offline = MutableStateFlow(false)
    val offline: StateFlow<Boolean> = _offline

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    /**
     * Delete all data: every Entry, Person, Trip and the whole Conversation go, and the starter
     * Categories and Sources come back. The Owner's name, API keys and Backup files stay.
     */
    suspend fun deleteAll() = withContext(Dispatchers.IO) {
        lock.withLock {
            dao.pending().mapNotNull { it.audioPath }.forEach { File(it).delete() }
            dao.replaceAll(
                labels = STARTER_CATEGORIES.mapIndexed { i, n -> LabelRow("expense", n, i) } +
                    STARTER_SOURCES.mapIndexed { i, n -> LabelRow("income", n, i) },
                people = emptyList(), aliases = emptyList(), entries = emptyList(),
                trips = emptyList(), tripExpenses = emptyList(),
            )
            settings.activeTripId = 0
        }
    }

    /**
     * Clear the Conversation: every message goes, with any Draft not yet saved and any recording
     * still waiting. Entries, People and Trips stay exactly as they are.
     */
    suspend fun clearConversation() = withContext(Dispatchers.IO) {
        lock.withLock {
            dao.audioPaths().forEach { File(it).delete() }
            dao.clearMessages()
        }
    }

    suspend fun seedLabels() {
        if (dao.labelsNow("expense").isEmpty()) {
            dao.insertLabels(STARTER_CATEGORIES.mapIndexed { i, n -> LabelRow("expense", n, i) })
        }
        if (dao.labelsNow("income").isEmpty()) {
            dao.insertLabels(STARTER_SOURCES.mapIndexed { i, n -> LabelRow("income", n, i) })
        }
    }

    /** Returns the Owner message's id; by the time this returns it has been handled, unless offline. */
    suspend fun sendText(text: String): Long? {
        if (text.isBlank()) return null
        val id = dao.insert(MessageRow(fromOwner = true, text = text.trim(), type = "text", state = "pending"))
        processPending()
        return id
    }

    /**
     * Returns the Owner message's id; by the time this returns it has been handled, unless offline.
     * With [review], it stops once the words are heard (state "review") so the Owner can fix them first.
     */
    suspend fun sendVoice(wav: File, review: Boolean = false): Long {
        val id = dao.insert(
            MessageRow(fromOwner = true, text = "", type = "voice", state = "pending", audioPath = wav.path, review = review),
        )
        processPending()
        return id
    }

    /** The Owner checked (and maybe fixed) what was heard: now it goes to the Agent. */
    suspend fun sendReviewed(messageId: Long, text: String) {
        if (text.isBlank()) {
            dao.moveState(messageId, "review", "discarded")
            return
        }
        // Moved to now, so it sits after anything said while it waited. Only the first Send (or the timer) counts.
        if (dao.releaseReview(messageId, text.trim(), System.currentTimeMillis()) == 1) processPending()
    }

    suspend fun discardReview(messageId: Long) {
        dao.moveState(messageId, "review", "discarded")
    }

    /** For Quick Capture: what the Owner's message became, and Saypurse's reply to it (null while still Pending). */
    suspend fun exchange(ownerId: Long): Pair<MessageRow, MessageRow?>? {
        val owner = dao.message(ownerId) ?: return null
        val replies = dao.lastMessages(10).filter { !it.fromOwner && it.id > ownerId }
        // One Utterance can give a Draft and a Trip Draft; Quick Capture can't show a Trip Draft, so say so.
        val reply = replies.firstOrNull { it.type in setOf("trip_draft", "trip_start", "trip_correction") } ?: replies.minByOrNull { it.id }
        return owner to reply
    }

    /**
     * Quick Capture: the Owner cancelled while it was still working. Whatever came of it is thrown away:
     * the Utterance leaves the Conversation and an open Draft it produced is marked Discarded.
     */
    suspend fun cancelExchange(ownerId: Long) = withContext(Dispatchers.IO) {
        val owner = dao.message(ownerId) ?: return@withContext
        owner.audioPath?.let { File(it).delete() }
        dao.update(owner.copy(state = "discarded", audioPath = null))
        dao.lastMessages(10).filter { !it.fromOwner && it.id > ownerId && it.state == "open" }
            .forEach { dao.update(it.copy(state = "discarded")) }
    }

    /** Works through every Pending Utterance in order; stops at the first network failure. */
    suspend fun processPending() = withContext(Dispatchers.IO) {
        lock.withLock {
            _busy.value = true
            try {
                for (m in dao.pending()) {
                    if (!process(m)) {
                        _offline.value = true
                        return@withLock
                    }
                }
                _offline.value = false
            } finally {
                _busy.value = false
            }
        }
    }

    /** Returns false when offline (the message stays Pending). */
    private suspend fun process(m: MessageRow): Boolean {
        var owner = m
        try {
            if (owner.audioPath != null) {
                val file = File(owner.audioPath!!)
                val text = if (file.exists()) transcriber().transcribe(file.readBytes()) else ""
                file.delete()
                owner = owner.copy(text = text.ifBlank { "(nothing heard)" }, audioPath = null)
                dao.update(owner)
                if (text.isBlank()) {
                    dao.update(owner.copy(state = "done"))
                    dao.insert(MessageRow(fromOwner = false, text = "I didn't hear anything. Try again?", type = "reply"))
                    return true
                }
                if (owner.review) {
                    dao.update(owner.copy(state = "review"))
                    return true
                }
            }
            val reply = agent().handle(owner.text, context(before = owner))
            dao.update(owner.copy(state = "done"))
            saveReply(reply, owner.text)
            return true
        } catch (e: IOException) {
            return false
        } catch (e: ApiException) {
            dao.update(owner.copy(state = "done"))
            val limit = settings.freeMode && e.isDailyLimit
            // An error the Owner can retry remembers which Utterance it answers (its id, in draftJson).
            dao.insert(
                if (limit) MessageRow(fromOwner = false, text = explain(e), type = "limit")
                else MessageRow(fromOwner = false, text = explain(e), type = "error", state = "retry", draftJson = owner.id.toString()),
            )
            return true
        } catch (e: IllegalStateException) {
            dao.update(owner.copy(state = "done"))
            dao.insert(MessageRow(fromOwner = false, text = e.message ?: "Something went wrong.", type = "error"))
            return true
        }
    }

    /** Sends the Utterance behind a failed reply to the Agent again; the error bubble goes away. */
    suspend fun retry(errorId: Long) {
        val error = dao.message(errorId)?.takeIf { it.type == "error" && it.state == "retry" } ?: return
        val owner = error.draftJson?.toLongOrNull()?.let { dao.message(it) } ?: return
        if (dao.deleteMessage(errorId) != 1) return
        dao.update(owner.copy(state = "pending"))
        processPending()
    }

    private suspend fun saveReply(reply: AgentReply, utterance: String) {
        if (reply.type == ReplyType.QUERY) {
            // The Agent only chose which Entries; the numbers are added up here, from the database.
            val q = reply.query!!
            val a = answer(q, dao.entriesBetween(q.from, q.to).map { it.toSaved() }, bangla = isBangla(utterance))
            dao.insert(
                MessageRow(
                    fromOwner = false, text = a.sentence, type = "answer",
                    draftJson = draftJson.encodeToString(Answer.serializer(), a),
                ),
            )
            return
        }
        if (reply.type == ReplyType.CORRECTION) {
            if (reply.changes.isNotEmpty()) {
                dao.insert(
                    MessageRow(
                        fromOwner = false, text = reply.message, type = "correction", state = "open",
                        draftJson = draftJson.encodeToString(ListSerializer(Change.serializer()), reply.changes),
                    ),
                )
            }
            if (reply.tripChanges.isNotEmpty()) {
                dao.insert(
                    MessageRow(
                        fromOwner = false, text = if (reply.changes.isEmpty()) reply.message else "", type = "trip_correction",
                        state = "open", draftJson = draftJson.encodeToString(tripChanges, reply.tripChanges),
                    ),
                )
            }
            return
        }
        if (reply.type == ReplyType.TRIP_START) {
            // A spoken fix to a Trip that hasn't started replaces its card.
            if (reply.replacesOpenDraft) dao.replaceOpen(listOf("trip_start"))
            dao.insert(
                MessageRow(
                    fromOwner = false, text = reply.message, type = "trip_start", state = "open",
                    draftJson = draftJson.encodeToString(TripStart.serializer(), reply.trip!!),
                ),
            )
            return
        }
        if (reply.type == ReplyType.ACTION && reply.action?.op == "use_trip") {
            val name = reply.action!!.person.trim()
            val open = dao.tripsNow().filter { !it.closed }
            val trip = open.firstOrNull { it.name.equals(name, true) } ?: open.firstOrNull { it.name.contains(name, true) }
            val text = when {
                name.equals("none", true) -> { setActiveTrip(null); "Back to your own spending." }
                trip == null -> "There's no open trip called $name."
                else -> { setActiveTrip(trip.id); "New spending now goes to ${trip.name}." }
            }
            dao.insert(MessageRow(fromOwner = false, text = text, type = "reply"))
            return
        }
        if (reply.type == ReplyType.DRAFT) {
            // A spoken fix replaces whatever was still open, before the new cards go in.
            if (reply.replacesOpenDraft) {
                // Only the kind that came back corrected is replaced, so fixing Trip Expenses leaves an open
                // Draft alone; if nothing of that kind is open, the fix moved it to the other kind.
                val kinds = listOfNotNull("draft".takeIf { reply.entries.isNotEmpty() }, "trip_draft".takeIf { reply.tripExpenses.isNotEmpty() })
                val open = dao.lastMessages(12).filter { it.state == "open" }.map { it.type }
                dao.replaceOpen(if (kinds.any { it in open }) kinds else listOf("draft", "trip_draft"))
            }
            if (reply.entries.isNotEmpty()) {
                dao.insert(
                    MessageRow(
                        fromOwner = false, text = reply.message, type = "draft", state = "open",
                        draftJson = draftJson.encodeToString(draftSerializer, reply.entries),
                    ),
                )
            }
            if (reply.tripExpenses.isNotEmpty()) {
                dao.insert(
                    MessageRow(
                        fromOwner = false, text = if (reply.entries.isEmpty()) reply.message else "", type = "trip_draft",
                        state = "open", draftJson = draftJson.encodeToString(tripItems, reply.tripExpenses),
                    ),
                )
            }
            return
        }
        val type = when (reply.type) {
            ReplyType.FOLLOW_UP -> "follow_up"
            ReplyType.ACTION -> "action"
            else -> "reply"
        }
        val action = reply.action
        // A merge or rename waits for the Owner to confirm; showing a khata or a Trip needs no confirmation.
        val state = when {
            type == "action" && action?.op !in setOf("show_person", "show_trip") -> "open"
            else -> "done"
        }
        dao.insert(
            MessageRow(
                fromOwner = false, text = reply.message, type = type, state = state,
                draftJson = if (type == "action") draftJson.encodeToString(Action.serializer(), action!!) else null,
            ),
        )
    }

    private suspend fun context(before: MessageRow): AgentContext {
        val recent = dao.lastMessages(12).filter { it.id != before.id && it.createdAt <= before.createdAt }.reversed()
        val open = recent.lastOrNull { it.type == "draft" && it.state == "open" }
        val people = dao.people()
        val aliases = dao.aliases()
        val openTrips = dao.tripsNow().filter { !it.closed }
        val tripNames = openTrips.associate { it.id to it.name }
        return AgentContext(
            today = LocalDate.now(),
            ownerName = settings.ownerName,
            categories = dao.labelsNow("expense").map { it.name },
            sources = dao.labelsNow("income").map { it.name },
            people = people.map { it.name },
            aliases = aliases.groupBy({ a -> people.firstOrNull { it.id == a.personId }?.name ?: "" }, { it.alias })
                .filterKeys { it.isNotEmpty() },
            // Words the Owner threw away, or hasn't sent yet, were never said to the Agent.
            recentTurns = recent.filter { it.text.isNotBlank() && it.state !in setOf("review", "discarded") }
                .takeLast(10).map { Turn(it.fromOwner, it.text) },
            openDraft = open?.draftJson?.let { draftJson.decodeFromString(draftSerializer, it) },
            savedEntries = savedForCorrections(),
            trips = openTrips.map { TripInfo(it.name, membersOf(it).filter { m -> m != ME }) },
            activeTrip = openTrips.firstOrNull { it.id == activeTripId.value }?.name,
            openTripDraft = recent.lastOrNull { it.type == "trip_draft" && it.state == "open" }?.let(::tripItemsOf),
            openTripStart = recent.lastOrNull { it.type == "trip_start" && it.state == "open" }?.let(::tripStartOf),
            savedTripExpenses = dao.allTripExpenses().filter { it.tripId in tripNames }
                .sortedWith(compareByDescending<TripExpenseRow> { it.createdAt }.thenByDescending { it.id })
                .map { SavedTripExpense(tripNames.getValue(it.tripId), it.toCore()) },
        )
    }

    /**
     * The 40 newest Entries, then each Person's own newest ones that aren't among them, so "change Rafi's 500
     * to 600" still finds Rafi's Entry when it's older than the last 40 things said.
     */
    private suspend fun savedForCorrections(): List<SavedEntry> {
        val recent = dao.recentEntries(40)
        val seen = recent.map { it.entry.id }.toSet()
        val older = dao.personEntriesNow().filter { it.entry.id !in seen }
            .groupBy { it.entry.personId }.values.flatMap { it.take(PER_PERSON) }
            .sortedWith(compareByDescending<EntryWithPerson> { it.entry.createdAt }.thenByDescending { it.entry.id })
            .take(MAX_OLDER_PERSON)
        return (recent + older).map { it.toSaved() }
    }

    fun tripItemsOf(m: MessageRow): List<TripItem> =
        if (m.type != "trip_draft") emptyList()
        else m.draftJson?.let { draftJson.decodeFromString(tripItems, it) } ?: emptyList()

    fun tripStartOf(m: MessageRow): TripStart? =
        if (m.type != "trip_start") null else m.draftJson?.let { draftJson.decodeFromString(TripStart.serializer(), it) }

    fun draftOf(m: MessageRow): List<DraftEntry> =
        if (m.type != "draft") emptyList()
        else m.draftJson?.let { draftJson.decodeFromString(draftSerializer, it) } ?: emptyList()

    fun answerOf(m: MessageRow): Answer? =
        if (m.type != "answer") null else m.draftJson?.let { draftJson.decodeFromString(Answer.serializer(), it) }

    fun changesOf(m: MessageRow): List<Change> =
        if (m.type != "correction") emptyList()
        else m.draftJson?.let { draftJson.decodeFromString(ListSerializer(Change.serializer()), it) } ?: emptyList()

    fun tripChangesOf(m: MessageRow): List<TripChange> =
        if (m.type != "trip_correction") emptyList()
        else m.draftJson?.let { draftJson.decodeFromString(tripChanges, it) } ?: emptyList()

    /** The saved Trip Expenses a Correction points at, as they are now, by id. */
    suspend fun tripTargets(changes: List<TripChange>): Map<Long, TripItem> {
        val ids = changes.map { it.id }.toSet()
        val trips = dao.tripsNow().associate { it.id to it.name }
        return dao.allTripExpenses().filter { it.id in ids }.associate { row ->
            val x = row.toCore()
            row.id to TripItem(trips[row.tripId], x.amount, x.date, x.note, x.payer, x.split, emptyList(), if (x.payment) x.split.firstOrNull() else null)
        }
    }

    /** Changes or removes saved Trip Expenses as the Owner approved. Returns a problem to show, or null. */
    suspend fun approveTripCorrection(messageId: Long): String? {
        val m = dao.message(messageId) ?: return null
        if (m.state != "open") return null
        val changes = tripChangesOf(m)
        val rows = dao.allTripExpenses().filter { r -> changes.any { it.id == r.id } }.associateBy { it.id }
        val trips = dao.tripsNow().associateBy { it.id }
        rows.values.firstNotNullOfOrNull { trips[it.tripId]?.takeIf { t -> t.closed } }
            ?.let { return "${it.name} is closed. Reopen it from Trips first." }
        val updates = changes.mapNotNull { c ->
            val old = rows[c.id] ?: return@mapNotNull null // already gone
            val a = c.after ?: return@mapNotNull null
            old.copy(amount = a.amount, date = a.date, note = a.note, payer = a.paidBy ?: ME, splitJson = draftJson.encodeToString(names, a.split))
        }
        dao.applyTripCorrection(m, updates, changes.filter { it.after == null && it.id in rows }.map { it.id })
        return null
    }

    /** The saved Entries a Correction points at, as they are now. */
    suspend fun entriesFor(changes: List<Change>): Map<Long, SavedEntry> =
        dao.entriesByIds(changes.map { it.id }).associate { it.entry.id to it.toSaved() }

    suspend fun approveCorrection(messageId: Long) {
        val m = dao.message(messageId) ?: return
        if (m.state != "open") return
        val changes = changesOf(m)
        val now = dao.entriesByIds(changes.map { it.id }).associateBy { it.entry.id }
        val updates = changes.mapNotNull { c ->
            val old = now[c.id]?.entry ?: return@mapNotNull null // already gone
            val a = c.after ?: return@mapNotNull null
            old.copy(
                kind = a.kind.dbName, amount = a.amount, date = a.date, label = a.label,
                direction = a.direction?.name?.lowercase(), note = a.note, personId = null,
            ) to a.person
        }
        val labels = changes.mapNotNull { it.after }.filter { it.kind != Kind.PERSON && it.newLabel && it.label != null }
            .map { LabelRow(it.kind.dbName, it.label!!, position = 100) }
        val deletes = changes.filter { it.after == null && it.id in now }.map { it.id }
        dao.applyCorrection(m, labels, updates, deletes)
    }

    fun actionOf(m: MessageRow): Action? =
        if (m.type != "action") null else m.draftJson?.let { draftJson.decodeFromString(Action.serializer(), it) }

    suspend fun messageById(id: Long): MessageRow? = dao.message(id)

    /** Finds a Person by name or Alias; for opening a khata from the Conversation. */
    suspend fun findPerson(name: String): PersonRow? = dao.findPerson(name)

    /** Carries out a confirmed merge or rename. Returns a problem to show, or null when done. */
    suspend fun confirmAction(messageId: Long): String? {
        val m = dao.message(messageId) ?: return null
        val a = actionOf(m) ?: return null
        if (m.state != "open") return null
        val problem = when (a.op) {
            "merge_people" -> {
                val from = dao.findPerson(a.person)
                val into = a.into?.let { dao.findPerson(it) }
                when {
                    from == null -> "I don't know anyone called ${a.person} yet."
                    into == null -> "I don't know anyone called ${a.into} yet."
                    from.id == into.id -> "They're already the same person."
                    else -> { dao.mergePeople(from, into); null }
                }
            }
            "rename_person" -> {
                val p = dao.findPerson(a.person)
                val newName = a.into.orEmpty().trim()
                val clash = dao.personByName(newName)
                when {
                    p == null -> "I don't know anyone called ${a.person} yet."
                    newName.isEmpty() -> "What should the new name be?"
                    clash != null && clash.id != p.id -> "$newName already exists. Say \"${p.name} and $newName are the same person\" to merge them."
                    else -> { dao.renamePerson(p, newName); null }
                }
            }
            else -> null
        }
        dao.update(m.copy(state = if (problem == null) "approved" else "discarded"))
        if (problem != null) dao.insert(MessageRow(fromOwner = false, text = problem, type = "error"))
        return problem
    }

    /** Deletes a Person, their whole khata and their Aliases. Can't be undone. */
    suspend fun deletePerson(id: Long) = dao.removePerson(id)

    suspend fun mergePeople(fromId: Long, intoId: Long) {
        val from = dao.person(fromId) ?: return
        val into = dao.person(intoId) ?: return
        if (from.id != into.id) dao.mergePeople(from, into)
    }

    /** Returns a problem to show, or null when renamed. */
    suspend fun renamePerson(id: Long, newName: String): String? {
        val p = dao.person(id) ?: return null
        val clash = dao.personByName(newName.trim())
        if (clash != null && clash.id != id) return "${newName.trim()} already exists. Use Merge instead."
        if (newName.isNotBlank()) dao.renamePerson(p, newName)
        return null
    }

    /** The Owner tapped a field and changed an Entry in an open Draft. */
    suspend fun editDraft(messageId: Long, entries: List<DraftEntry>) {
        val m = dao.message(messageId) ?: return
        dao.update(m.copy(draftJson = draftJson.encodeToString(draftSerializer, entries)))
    }

    /** Saves an open Draft. Returns the People it added: any name in it that was not saved yet. */
    suspend fun approve(messageId: Long): List<String> {
        val m = dao.message(messageId) ?: return emptyList()
        if (m.state != "open") return emptyList()
        val entries = draftOf(m)
        val known = knownNames.first()
        val added = entries.filter { it.kind == Kind.PERSON && it.heard == null }
            .mapNotNull { it.person?.trim() }.filter { it.lowercase() !in known }.distinctBy { it.lowercase() }
        val labels = entries.filter { it.kind != Kind.PERSON && it.newLabel && it.label != null }
            .map { LabelRow(it.kind.dbName, it.label!!, position = 100) }
        dao.saveDraft(
            m, labels,
            entries.map { e ->
                Triple(
                    EntryRow(
                        kind = e.kind.dbName, amount = e.amount, date = e.date, label = e.label,
                        direction = e.direction?.name?.lowercase(), note = e.note, messageId = m.id,
                    ),
                    e.person,
                    e.heard,
                )
            },
        )
        return added
    }

    /** Fixes a Person's name on every Entry of an open Draft that names them. */
    suspend fun renameDraftPerson(messageId: Long, from: String, to: String) {
        val m = dao.message(messageId) ?: return
        if (m.state != "open") return
        editDraft(messageId, renameInDraft(draftOf(m), from, to, dao.peopleFlow().first().map { it.name }))
    }

    suspend fun discard(messageId: Long) {
        val m = dao.message(messageId) ?: return
        if (m.state == "open") dao.update(m.copy(state = "discarded"))
    }

    /** Keeps the last 30 days of Conversation. Entries are kept forever. */
    suspend fun trimConversation() {
        dao.trimMessages(before = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000)
    }

    /** Whether the Owner told Saypurse anything (app, widget or tile) since [since], in epoch ms. */
    suspend fun ownerSpokeSince(since: Long): Boolean = dao.ownerSpokeSince(since)

    // ---------------- Trips ----------------

    private val _activeTripId = MutableStateFlow(settings.activeTripId.takeIf { it != 0L })
    /** The Trip new spending goes to, or null for the Owner's own. */
    val activeTripId: StateFlow<Long?> = _activeTripId

    fun setActiveTrip(id: Long?) {
        settings.activeTripId = id ?: 0
        _activeTripId.value = id
    }

    fun membersOf(t: TripRow): List<String> = draftJson.decodeFromString(names, t.membersJson)

    private fun TripExpenseRow.toCore() = TripExpense(id, amount, date, note, payer, draftJson.decodeFromString(names, splitJson), payment)

    /** Every Trip with its Members and expenses, open ones first. */
    val trips: Flow<List<TripView>> = combine(dao.trips(), dao.tripExpenses()) { trips, xs ->
        val byTrip = xs.groupBy { it.tripId }
        trips.map { t -> TripView(t, membersOf(t), byTrip[t.id].orEmpty().map { it.toCore() }) }
    }

    suspend fun createTrip(name: String, others: List<String>): Long {
        val id = dao.insertTrip(
            TripRow(name = name.trim(), membersJson = draftJson.encodeToString(names, listOf(ME) + others), startDate = LocalDate.now().toString()),
        )
        setActiveTrip(id)
        return id
    }

    /** The Owner confirmed a spoken "start a trip": it is created and new spending goes to it. */
    suspend fun confirmTripStart(messageId: Long) {
        val m = dao.message(messageId) ?: return
        val t = tripStartOf(m) ?: return
        if (m.state != "open") return
        val id = dao.startTrip(
            m, TripRow(name = t.name, membersJson = draftJson.encodeToString(names, listOf(ME) + t.members), startDate = LocalDate.now().toString()),
        ) { tripId ->
            t.expenses.map { x ->
                TripExpenseRow(
                    tripId = tripId, amount = x.amount, date = x.date, note = x.note, payer = x.paidBy ?: ME,
                    splitJson = draftJson.encodeToString(names, x.split), payment = x.to != null, messageId = m.id,
                )
            }
        } ?: return
        setActiveTrip(id)
    }

    /** The Owner changed a proposed Trip before confirming it. */
    suspend fun editTripStart(messageId: Long, t: TripStart) {
        val m = dao.message(messageId) ?: return
        val fixed = tripStartOf(m)?.renamed(t.name, t.members) ?: t
        dao.update(m.copy(draftJson = draftJson.encodeToString(TripStart.serializer(), fixed)))
    }

    suspend fun editTripDraft(messageId: Long, items: List<TripItem>) {
        val m = dao.message(messageId) ?: return
        dao.update(m.copy(draftJson = draftJson.encodeToString(tripItems, items)))
    }

    /** Saves approved Trip Expenses. Returns a problem to show, or null. */
    suspend fun approveTripDraft(messageId: Long): String? {
        val m = dao.message(messageId) ?: return null
        if (m.state != "open") return null
        val trips = dao.tripsNow()
        val rows = tripItemsOf(m).map { item ->
            val trip = trips.firstOrNull { it.name == item.trip && !it.closed }
                ?: return "${item.trip} isn't open any more. Reopen it from Trips first."
            TripExpenseRow(
                tripId = trip.id, amount = item.amount, date = item.date, note = item.note, payer = item.paidBy ?: ME,
                splitJson = draftJson.encodeToString(names, item.split), payment = item.to != null, messageId = m.id,
            )
        }
        dao.saveTripDraft(m, rows)
        return null
    }

    suspend fun saveTripExpense(tripId: Long, x: TripExpense) {
        val row = TripExpenseRow(
            id = x.id, tripId = tripId, amount = x.amount, date = x.date, note = x.note, payer = x.payer,
            splitJson = draftJson.encodeToString(names, x.split), payment = x.payment,
        )
        if (x.id == 0L) dao.insertTripExpenses(listOf(row)) else {
            val old = dao.allTripExpenses().firstOrNull { it.id == x.id }
            dao.updateTripExpense(row.copy(messageId = old?.messageId, createdAt = old?.createdAt ?: row.createdAt))
        }
    }

    suspend fun deleteTripExpense(id: Long) = dao.deleteTripExpense(id)

    /**
     * Renames the Trip and its Members. [renames] maps old Member names to new ones (expenses follow);
     * [removed] Members must not be on any expense; [added] join from now on.
     */
    suspend fun editTrip(tripId: Long, name: String, renames: Map<String, String>, added: List<String>, removed: List<String>): String? {
        val t = dao.trip(tripId) ?: return null
        val xs = dao.expensesOf(tripId)
        val used = xs.flatMap { listOf(it.payer) + draftJson.decodeFromString(names, it.splitJson) }.toSet()
        removed.firstOrNull { it in used }?.let { return "$it is on some expenses, so they can't leave the trip." }
        val keep = membersOf(t).filter { it !in removed && it !in renames }.map { it.lowercase() }.toSet()
        renames.values.firstOrNull { n -> n.trim().lowercase() in keep || app.saypurse.core.isOwnerWord(n, settings.ownerName) }
            ?.let { return "${it.trim()} is already on this trip. Pick a different name." }
        if (renames.values.map { it.trim().lowercase() }.toSet().size < renames.size) return "Two people can't have the same name."
        val members = (membersOf(t).filter { it !in removed }.map { renames[it] ?: it } + added)
            .map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        if (members.size < 2) return "A trip needs at least one other person."
        val r: (String) -> String = { renames[it] ?: it }
        dao.updateTrip(t.copy(name = name.trim().ifEmpty { t.name }, membersJson = draftJson.encodeToString(names, members)))
        if (renames.isNotEmpty()) {
            dao.updateTripExpenses(xs.map { x ->
                x.copy(payer = r(x.payer), splitJson = draftJson.encodeToString(names, draftJson.decodeFromString(names, x.splitJson).map(r)))
            })
        }
        return null
    }

    /**
     * Closes a Trip: the Owner's share becomes one "Trips" Expense per month, and whatever someone still owes the
     * Owner (or the Owner owes them) after settling up goes on their khata. Returns how many khatas changed.
     */
    suspend fun closeTrip(tripId: Long): Int {
        val t = dao.trip(tripId) ?: return 0
        val view = TripView(t, membersOf(t), dao.expensesOf(tripId).map { it.toCore() })
        val today = LocalDate.now().toString()
        val note = "${t.name} trip"
        val mine = view.expenses.filter { !it.payment }.groupBy { YearMonth.from(LocalDate.parse(it.date)) }
            .mapNotNull { (_, xs) ->
                val share = shareOf(ME, xs, view.members)
                if (share == 0L) null
                else EntryRow(kind = "expense", amount = share, date = xs.maxOf { it.date }, label = "Trips", note = "$note, your share") to null
            }
        val khata = view.settle.filter { it.from == ME || it.to == ME }.map { tr ->
            val person = if (tr.from == ME) tr.to else tr.from
            // They owe the Owner = as if the Owner gave them the money; the Owner owes them = they gave it.
            EntryRow(kind = "person", amount = tr.amount, date = today, direction = if (tr.to == ME) "gave" else "received", note = note) to person
        }
        dao.closeTrip(t, if (mine.isEmpty()) emptyList() else listOf(LabelRow("expense", "Trips", 100)), mine + khata)
        if (activeTripId.value == tripId) setActiveTrip(null)
        return khata.size
    }

    /** A khata payment made after a Trip was closed, and the Trip Payment it becomes if the Trip is reopened. */
    data class LaterPayment(val entry: EntryWithPerson, val asTrip: TripExpense?)

    /**
     * Payments the Owner put on Members' khatas after closing [tripId] ("Tania paid me 2000"). Reopening moves them
     * into the Trip, so they still count against what the Trip says each one owes. [LaterPayment.asTrip] is null for
     * one that can't move (a Write-off, or someone not on the Trip): it stays on the khata.
     */
    suspend fun laterPayments(tripId: Long): List<LaterPayment> {
        val t = dao.trip(tripId) ?: return emptyList()
        val tagged = dao.entriesOfTrip(tripId)
        val people = tagged.mapNotNull { it.personId }.distinct()
        if (people.isEmpty()) return emptyList()
        val members = membersOf(t)
        return dao.laterKhata(people, tagged.minOf { it.createdAt }).map { e ->
            val member = app.saypurse.core.matchMember(e.personName, members)?.takeIf { it != ME }
            val asTrip = when {
                member == null -> null
                e.entry.direction == "received" -> TripExpense(0, e.entry.amount, e.entry.date, e.entry.note.ifBlank { "Paid back" }, member, listOf(ME), payment = true)
                e.entry.direction == "gave" -> TripExpense(0, e.entry.amount, e.entry.date, e.entry.note.ifBlank { "Paid back" }, ME, listOf(member), payment = true)
                else -> null
            }
            LaterPayment(e, asTrip)
        }
    }

    /** Reopens a closed Trip; [laterPayments] that can move go into it as Trip Payments. */
    suspend fun reopenTrip(tripId: Long) {
        val t = dao.trip(tripId) ?: return
        dao.undoClose(t, movable(tripId), reopen = true)
    }

    private suspend fun movable(tripId: Long) = laterPayments(tripId).mapNotNull { p ->
        p.asTrip?.let { x ->
            p.entry.entry.id to TripExpenseRow(
                tripId = tripId, amount = x.amount, date = x.date, note = x.note, payer = x.payer,
                splitJson = draftJson.encodeToString(names, x.split), payment = true,
            )
        }
    }

    suspend fun deleteTrip(tripId: Long) {
        // Take back what closing it added first, so no empty People or trip Entries are left behind.
        dao.trip(tripId)?.let { dao.undoClose(it, emptyList(), reopen = false) }
        dao.deleteTrip(tripId)
        if (activeTripId.value == tripId) setActiveTrip(null)
    }

    // ---------------- Months ----------------

    /** Every saved Entry in one month, newest first. */
    fun month(ym: YearMonth): Flow<List<EntryWithPerson>> =
        dao.entriesBetweenFlow(ym.atDay(1).toString(), ym.atEndOfMonth().toString())

    /** The Owner changed a saved Entry by hand (Months). */
    suspend fun editSaved(id: Long, e: DraftEntry) {
        val old = dao.entry(id) ?: return
        val labels = if (e.kind != Kind.PERSON && e.newLabel && e.label != null) listOf(LabelRow(e.kind.dbName, e.label!!, position = 100)) else emptyList()
        dao.editEntry(
            old.copy(kind = e.kind.dbName, amount = e.amount, date = e.date, label = e.label, direction = e.direction?.name?.lowercase(), note = e.note, personId = null),
            e.person, labels,
        )
    }

    suspend fun deleteSaved(id: Long) = dao.deleteEntries(listOf(id))

    /** The newest saved Entry, for the home-screen widget. */
    suspend fun recentEntries(n: Int): List<EntryWithPerson> = dao.recentEntries(n)

    private fun agent() = Agent(
        if (settings.freeMode) ModelConfig(settings.geminiKey, GEMINI_OPENAI_URL, GEMINI_MODEL)
        else ModelConfig(settings.deepseekKey),
    )

    private fun transcriber(): Transcriber {
        val chain = buildList {
            if (settings.geminiKey.isNotBlank()) add(GeminiTranscriber(settings.geminiKey))
            if (settings.groqKey.isNotBlank()) add(GroqTranscriber(settings.groqKey))
        }
        check(chain.isNotEmpty()) { "Add a Gemini or Groq key in Settings to use the mic." }
        return FallbackTranscriber(chain)
    }

    private fun explain(e: ApiException): String = when (e.code) {
        401, 403 -> "An API key was refused (${e.message}). Check your keys in Settings."
        402 -> "Your DeepSeek balance is empty. Top it up, then try again."
        429 -> when {
            !e.isDailyLimit -> "Too many requests right now. Try again in a minute."
            settings.freeMode -> "That's all of today's free Gemini requests. They come back tomorrow, " +
                "or add a DeepSeek key (it costs very little) to keep going without a daily limit."
            else -> "Gemini's free daily limit for hearing your voice is used up. Type for now, " +
                "or add a free Groq key in Settings as a backup for the mic."
        }
        in 500..599 -> "The AI service is busy right now. Try again in a moment."
        else -> "The AI service said: ${e.message}"
    }
}

private const val PER_PERSON = 8
private const val MAX_OLDER_PERSON = 120

val Kind.dbName: String
    get() = when (this) {
        Kind.EXPENSE -> "expense"
        Kind.INCOME -> "income"
        Kind.PERSON -> "person"
    }

/** One Trip with its Members ("You" first) and expenses, and the sums the screens and the image need. */
data class TripView(val row: TripRow, val members: List<String>, val expenses: List<TripExpense>) {
    val balances: List<MemberBalance> by lazy { tripBalances(members, expenses) }
    val settle: List<Transfer> by lazy { settleUp(balances) }
    val total: Long get() = tripTotal(expenses)
    val myShare: Long get() = shareOf(ME, expenses, members)
    val myNet: Long get() = balances.firstOrNull { it.name == ME }?.net ?: 0
    /** First to last day with spending (or the start day). */
    val days: Pair<String, String> get() {
        val ds = (expenses.map { it.date } + row.startDate).sorted()
        return ds.first() to ds.last()
    }
}

/** One Person and their Ledger. */
data class PersonLedger(val person: PersonRow, val ledger: Ledger)

fun ledgerOf(entries: List<EntryRow>): Ledger = Ledger.of(
    entries.mapNotNull { e ->
        val d = when (e.direction) {
            "gave" -> Direction.GAVE
            "received" -> Direction.RECEIVED
            "forgave" -> Direction.FORGAVE
            else -> return@mapNotNull null
        }
        PersonTxn(e.id, e.amount, d, e.date, order = e.createdAt * 1000 + e.id % 1000, note = e.note)
    },
)

fun EntryWithPerson.toSaved(): SavedEntry = SavedEntry(
    entry.id,
    DraftEntry(
        kind = when (entry.kind) {
            "income" -> Kind.INCOME
            "person" -> Kind.PERSON
            else -> Kind.EXPENSE
        },
        amount = entry.amount,
        date = entry.date,
        label = entry.label,
        person = personName,
        direction = when (entry.direction) {
            "gave" -> Direction.GAVE
            "received" -> Direction.RECEIVED
            "forgave" -> Direction.FORGAVE
            else -> null
        },
        note = entry.note,
    ),
)
