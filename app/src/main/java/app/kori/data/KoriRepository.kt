package app.kori.data

import app.kori.core.Action
import app.kori.core.Answer
import app.kori.core.Change
import app.kori.core.SavedEntry
import app.kori.core.answer
import app.kori.core.isBangla
import app.kori.core.Agent
import app.kori.core.AgentContext
import app.kori.core.AgentReply
import app.kori.core.ApiException
import app.kori.core.DraftEntry
import app.kori.core.FallbackTranscriber
import app.kori.core.GeminiTranscriber
import app.kori.core.GroqTranscriber
import app.kori.core.Direction
import app.kori.core.Kind
import app.kori.core.Ledger
import app.kori.core.PersonTxn
import app.kori.core.ModelConfig
import app.kori.core.ReplyType
import app.kori.core.STARTER_CATEGORIES
import app.kori.core.STARTER_SOURCES
import app.kori.core.Transcriber
import app.kori.core.Turn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.time.LocalDate

/** Turns Utterances into Conversation turns and Drafts, and saves approved Drafts as Entries. */
class KoriRepository(private val db: KoriDb, val settings: Settings) {
    private val dao = db.dao()
    private val lock = Mutex()
    private val draftJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val draftSerializer = ListSerializer(DraftEntry.serializer())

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

    /** Returns the Owner message's id; by the time this returns it has been handled, unless offline. */
    suspend fun sendVoice(wav: File): Long {
        val id = dao.insert(MessageRow(fromOwner = true, text = "", type = "voice", state = "pending", audioPath = wav.path))
        processPending()
        return id
    }

    /** For Quick Capture: what the Owner's message became, and Kori's reply to it (null while still Pending). */
    suspend fun exchange(ownerId: Long): Pair<MessageRow, MessageRow?>? {
        val owner = dao.message(ownerId) ?: return null
        val reply = dao.lastMessages(10).filter { !it.fromOwner && it.id > ownerId }.minByOrNull { it.id }
        return owner to reply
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
            }
            val reply = agent().handle(owner.text, context(before = owner))
            dao.update(owner.copy(state = "done"))
            saveReply(reply, owner.text)
            return true
        } catch (e: IOException) {
            return false
        } catch (e: ApiException) {
            dao.update(owner.copy(state = "done"))
            dao.insert(MessageRow(fromOwner = false, text = explain(e), type = "error"))
            return true
        } catch (e: IllegalStateException) {
            dao.update(owner.copy(state = "done"))
            dao.insert(MessageRow(fromOwner = false, text = e.message ?: "Something went wrong.", type = "error"))
            return true
        }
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
            dao.insert(
                MessageRow(
                    fromOwner = false, text = reply.message, type = "correction", state = "open",
                    draftJson = draftJson.encodeToString(ListSerializer(Change.serializer()), reply.changes),
                ),
            )
            return
        }
        val type = when (reply.type) {
            ReplyType.DRAFT -> "draft"
            ReplyType.FOLLOW_UP -> "follow_up"
            ReplyType.ACTION -> "action"
            else -> "reply"
        }
        val action = reply.action
        // A merge or rename waits for the Owner to confirm; showing a khata needs no confirmation.
        val state = when {
            type == "draft" -> "open"
            type == "action" && action?.op != "show_person" -> "open"
            else -> "done"
        }
        val id = dao.insert(
            MessageRow(
                fromOwner = false, text = reply.message, type = type, state = state,
                draftJson = when (type) {
                    "draft" -> draftJson.encodeToString(draftSerializer, reply.entries)
                    "action" -> draftJson.encodeToString(Action.serializer(), action!!)
                    else -> null
                },
            ),
        )
        if (type == "draft" && reply.replacesOpenDraft) dao.replaceOpenDrafts(keep = id)
    }

    private suspend fun context(before: MessageRow): AgentContext {
        val recent = dao.lastMessages(12).filter { it.id != before.id && it.createdAt <= before.createdAt }.reversed()
        val open = recent.lastOrNull { it.type == "draft" && it.state == "open" }
        val people = dao.people()
        val aliases = dao.aliases()
        return AgentContext(
            today = LocalDate.now(),
            ownerName = settings.ownerName,
            categories = dao.labelsNow("expense").map { it.name },
            sources = dao.labelsNow("income").map { it.name },
            people = people.map { it.name },
            aliases = aliases.groupBy({ a -> people.firstOrNull { it.id == a.personId }?.name ?: "" }, { it.alias })
                .filterKeys { it.isNotEmpty() },
            recentTurns = recent.filter { it.text.isNotBlank() }.takeLast(10).map { Turn(it.fromOwner, it.text) },
            openDraft = open?.draftJson?.let { draftJson.decodeFromString(draftSerializer, it) },
            savedEntries = dao.recentEntries(40).map { it.toSaved() },
        )
    }

    fun draftOf(m: MessageRow): List<DraftEntry> =
        if (m.type != "draft") emptyList()
        else m.draftJson?.let { draftJson.decodeFromString(draftSerializer, it) } ?: emptyList()

    fun answerOf(m: MessageRow): Answer? =
        if (m.type != "answer") null else m.draftJson?.let { draftJson.decodeFromString(Answer.serializer(), it) }

    fun changesOf(m: MessageRow): List<Change> =
        if (m.type != "correction") emptyList()
        else m.draftJson?.let { draftJson.decodeFromString(ListSerializer(Change.serializer()), it) } ?: emptyList()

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

    suspend fun approve(messageId: Long) {
        val m = dao.message(messageId) ?: return
        if (m.state != "open") return
        val entries = draftOf(m)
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
    }

    /** Names in this Draft that are neither a saved Person nor an Alias, and not yet confirmed as new. */
    fun unknownNames(entries: List<DraftEntry>, known: Set<String>): List<String> =
        entries.filter { it.kind == Kind.PERSON && !it.confirmedNew && it.heard == null }
            .mapNotNull { it.person }
            .filter { it.lowercase().trim() !in known }
            .distinct()

    suspend fun discard(messageId: Long) {
        val m = dao.message(messageId) ?: return
        if (m.state == "open") dao.update(m.copy(state = "discarded"))
    }

    suspend fun addLabel(kind: Kind, name: String) =
        dao.insertLabels(listOf(LabelRow(kind.dbName, name.trim(), position = 100)))

    /** How many Entries use this Category/Source; shown before deleting it. */
    suspend fun labelUse(kind: Kind, name: String): Int = dao.countWithLabel(kind.dbName, name)

    /** Deletes a Category/Source; its Entries move to "Other". */
    suspend fun removeLabel(kind: Kind, name: String) = dao.deleteLabelMovingToOther(kind.dbName, name)

    /** Keeps the last 30 days of Conversation. Entries are kept forever. */
    suspend fun trimConversation() {
        dao.trimMessages(before = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000)
    }

    private fun agent() = Agent(ModelConfig(settings.deepseekKey, settings.baseUrl, settings.model))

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
        429 -> "Too many requests right now. Try again in a minute."
        else -> "The AI service said: ${e.message}"
    }
}

val Kind.dbName: String
    get() = when (this) {
        Kind.EXPENSE -> "expense"
        Kind.INCOME -> "income"
        Kind.PERSON -> "person"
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
