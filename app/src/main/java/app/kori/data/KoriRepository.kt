package app.kori.data

import app.kori.core.Agent
import app.kori.core.AgentContext
import app.kori.core.AgentReply
import app.kori.core.ApiException
import app.kori.core.DraftEntry
import app.kori.core.FallbackTranscriber
import app.kori.core.GeminiTranscriber
import app.kori.core.GroqTranscriber
import app.kori.core.Kind
import app.kori.core.ModelConfig
import app.kori.core.ReplyType
import app.kori.core.STARTER_CATEGORIES
import app.kori.core.STARTER_SOURCES
import app.kori.core.Transcriber
import app.kori.core.Turn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

    suspend fun sendText(text: String) {
        if (text.isBlank()) return
        dao.insert(MessageRow(fromOwner = true, text = text.trim(), type = "text", state = "pending"))
        processPending()
    }

    suspend fun sendVoice(wav: File) {
        dao.insert(MessageRow(fromOwner = true, text = "", type = "voice", state = "pending", audioPath = wav.path))
        processPending()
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
            saveReply(reply)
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

    private suspend fun saveReply(reply: AgentReply) {
        val type = when (reply.type) {
            ReplyType.DRAFT -> "draft"
            ReplyType.FOLLOW_UP -> "follow_up"
            ReplyType.REPLY -> "reply"
        }
        val id = dao.insert(
            MessageRow(
                fromOwner = false, text = reply.message, type = type,
                state = if (type == "draft") "open" else "done",
                draftJson = if (type == "draft") draftJson.encodeToString(draftSerializer, reply.entries) else null,
            ),
        )
        if (type == "draft" && reply.replacesOpenDraft) dao.replaceOpenDrafts(keep = id)
    }

    private suspend fun context(before: MessageRow): AgentContext {
        val recent = dao.lastMessages(12).filter { it.id != before.id && it.createdAt <= before.createdAt }.reversed()
        val open = recent.lastOrNull { it.type == "draft" && it.state == "open" }
        return AgentContext(
            today = LocalDate.now(),
            ownerName = settings.ownerName,
            categories = dao.labelsNow("expense").map { it.name },
            sources = dao.labelsNow("income").map { it.name },
            people = dao.people().map { it.name },
            recentTurns = recent.filter { it.text.isNotBlank() }.takeLast(10).map { Turn(it.fromOwner, it.text) },
            openDraft = open?.draftJson?.let { draftJson.decodeFromString(draftSerializer, it) },
        )
    }

    fun draftOf(m: MessageRow): List<DraftEntry> =
        m.draftJson?.let { draftJson.decodeFromString(draftSerializer, it) } ?: emptyList()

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
                EntryRow(
                    kind = e.kind.dbName, amount = e.amount, date = e.date, label = e.label,
                    direction = e.direction?.name?.lowercase(), note = e.note, messageId = m.id,
                ) to e.person
            },
        )
    }

    suspend fun discard(messageId: Long) {
        val m = dao.message(messageId) ?: return
        if (m.state == "open") dao.update(m.copy(state = "discarded"))
    }

    suspend fun addLabel(kind: Kind, name: String) =
        dao.insertLabels(listOf(LabelRow(kind.dbName, name.trim(), position = 100)))

    suspend fun removeLabel(kind: Kind, name: String) = dao.deleteLabel(kind.dbName, name)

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
