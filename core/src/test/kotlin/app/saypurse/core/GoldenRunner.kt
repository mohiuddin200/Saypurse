package app.saypurse.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate
import kotlin.system.exitProcess

/**
 * The Utterance test set: runs every line of golden.jsonl through the real Agent and checks the
 * result. Run with `./gradlew :core:golden` whenever the Agent's instructions change.
 */

@Serializable
data class ExpectedEntry(
    val kind: Kind,
    val amount: Long,
    val label: String? = null,
    val person: String? = null,
    val direction: Direction? = null,
    val date: String? = null,
)

@Serializable
data class GoldenTurn(val owner: Boolean, val text: String)

/** An expected part of a Correction: the saved Entry [id] is deleted, or gets these values. */
@Serializable
data class ExpectedChange(
    val id: Long,
    val delete: Boolean = false,
    val amount: Long? = null,
    val date: String? = null,
    val label: String? = null,
)

@Serializable
data class GoldenCase(
    val id: Int,
    val say: String,
    /** One type, or several allowed ones separated by "|". */
    val type: String,
    val entries: List<ExpectedEntry> = emptyList(),
    val turns: List<GoldenTurn> = emptyList(),
    val open: List<DraftEntry>? = null,
    val replaces: Boolean = false,
    val action: Action? = null,
    val aliases: Map<String, List<String>> = emptyMap(),
    val query: Query? = null,
    val changes: List<ExpectedChange> = emptyList(),
)

/** What every case has already saved, newest first. Today is Monday 30 Nov; this week began Saturday 28 Nov. */
val GOLDEN_SAVED = listOf(
    SavedEntry(101, DraftEntry(Kind.EXPENSE, 250, "2026-11-30", "Food", note = "lunch")),
    SavedEntry(100, DraftEntry(Kind.EXPENSE, 40, "2026-11-29", "Transport", note = "rickshaw to university")),
    SavedEntry(99, DraftEntry(Kind.PERSON, 300, "2026-11-29", person = "Rafi", direction = Direction.RECEIVED, note = "Rafi paid back")),
    SavedEntry(98, DraftEntry(Kind.PERSON, 500, "2026-11-28", person = "Rafi", direction = Direction.GAVE, note = "gave Rafi")),
    SavedEntry(97, DraftEntry(Kind.EXPENSE, 1200, "2026-11-25", "Food", note = "dinner")),
    SavedEntry(96, DraftEntry(Kind.INCOME, 5000, "2026-11-10", "Tuition", note = "tuition fee")),
    SavedEntry(95, DraftEntry(Kind.EXPENSE, 8000, "2026-11-01", "Rent", note = "house rent")),
)

val GOLDEN_TODAY: LocalDate = LocalDate.of(2026, 11, 30) // a Monday
val GOLDEN_PEOPLE = listOf("Rafi", "Tanvir", "Mehedi", "Saiful")

fun loadGolden(): List<GoldenCase> {
    val j = Json { ignoreUnknownKeys = true }
    val text = object {}.javaClass.getResource("/golden.jsonl")!!.readText()
    return text.lines().filter { it.isNotBlank() }.map { j.decodeFromString(GoldenCase.serializer(), it) }
}

/** Returns the problems with [got], or an empty list when it matches [case]. */
fun check(case: GoldenCase, got: AgentReply): List<String> {
    val problems = mutableListOf<String>()
    val allowed = case.type.split("|").map { t -> ReplyType.entries.first { it.name.equals(t, true) } }
    if (got.type !in allowed) problems += "type ${got.type} (wanted ${case.type})"
    case.query?.let { want ->
        val q = got.query
        if (q == null) problems += "no query (wanted $want)"
        else {
            if (q.from != want.from || q.to != want.to) problems += "dates ${q.from}..${q.to} (wanted ${want.from}..${want.to})"
            if (want.kinds.toSet() != q.kinds.toSet() && !(want.kinds.isEmpty() && q.kinds.size == Kind.entries.size)) {
                problems += "kinds ${q.kinds} (wanted ${want.kinds})"
            }
            if (want.labels.map { it.lowercase() }.toSet() != q.labels.map { it.lowercase() }.toSet()) problems += "labels ${q.labels} (wanted ${want.labels})"
            if (!want.person.equals(q.person, true)) problems += "person ${q.person} (wanted ${want.person})"
        }
    }
    if (case.changes.isNotEmpty()) {
        val got2 = got.changes.associateBy { it.id }
        for (w in case.changes) {
            val c = got2[w.id]
            when {
                c == null -> problems += "no change for #${w.id}"
                w.delete && c.after != null -> problems += "#${w.id} changed instead of deleted"
                !w.delete && c.after == null -> problems += "#${w.id} deleted instead of changed"
                !w.delete -> {
                    val a = c.after!!
                    if (w.amount != null && a.amount != w.amount) problems += "#${w.id} amount ${a.amount} (wanted ${w.amount})"
                    if (w.date != null && a.date != w.date) problems += "#${w.id} date ${a.date} (wanted ${w.date})"
                    if (w.label != null && !a.label.equals(w.label, true)) problems += "#${w.id} label ${a.label} (wanted ${w.label})"
                }
            }
        }
        (got2.keys - case.changes.map { it.id }.toSet()).forEach { problems += "extra change #$it" }
    }
    if (case.replaces && !got.replacesOpenDraft) problems += "did not replace the open Draft"
    case.action?.let { want ->
        val a = got.action
        if (a == null || a.op != want.op || !a.person.equals(want.person, true) ||
            (want.into != null && !a.into.equals(want.into, true))
        ) problems += "action $a (wanted $want)"
    }
    if (ReplyType.DRAFT !in allowed) return problems

    val remaining = got.entries.toMutableList()
    for (want in case.entries) {
        val hit = remaining.firstOrNull { e ->
            e.kind == want.kind && e.amount == want.amount &&
                (want.label == null || e.label.equals(want.label, ignoreCase = true)) &&
                (want.person == null || e.person.equals(want.person, ignoreCase = true)) &&
                (want.direction == null || e.direction == want.direction) &&
                e.date == (want.date ?: GOLDEN_TODAY.toString())
        }
        if (hit == null) problems += "missing $want" else remaining.remove(hit)
    }
    remaining.forEach { problems += "extra $it" }
    return problems
}

fun readSecret(name: String): String? =
    File("secrets.env").takeIf { it.exists() }?.readLines()
        ?.map { it.trim() }?.firstOrNull { it.startsWith("$name=") }
        ?.substringAfter("=")?.trim()?.takeIf { it.isNotEmpty() }

fun main(args: Array<String>) {
    // -Pgemini runs the free mode: Gemini Flash-Lite through its OpenAI-compatible address.
    val gemini = System.getenv("SAYPURSE_AGENT") == "gemini"
    val keyName = if (gemini) "GEMINI_API_KEY" else "DEEPSEEK_API_KEY"
    val key = readSecret(keyName) ?: run {
        System.err.println("$keyName missing from secrets.env"); exitProcess(2)
    }
    val agent = Agent(if (gemini) ModelConfig(key, GEMINI_OPENAI_URL, GEMINI_MODEL) else ModelConfig(key))
    val only = args.firstOrNull()?.toIntOrNull()
    val cases = loadGolden().filter { only == null || it.id == only }
    // The free tier allows about 15 requests a minute, so Gemini goes one at a time.
    val gate = Semaphore(if (gemini) 1 else 8)

    val results = runBlocking(Dispatchers.IO) {
        cases.map { case ->
            async {
                gate.withPermit {
                    val ctx = AgentContext(
                        today = GOLDEN_TODAY, ownerName = "Mohiuddin",
                        categories = STARTER_CATEGORIES, sources = STARTER_SOURCES, people = GOLDEN_PEOPLE,
                        aliases = case.aliases,
                        savedEntries = GOLDEN_SAVED,
                        recentTurns = case.turns.map { Turn(it.owner, it.text) }, openDraft = case.open,
                    )
                    val got = runCatching { agent.handle(case.say, ctx) }
                    if (gemini) Thread.sleep(4_500)
                    case to got
                }
            }
        }.awaitAll()
    }

    var passed = 0
    for ((case, got) in results.sortedBy { it.first.id }) {
        val problems = got.fold({ check(case, it) }, { listOf("error: ${it.message}") })
        if (problems.isEmpty()) {
            passed++
        } else {
            println("✗ %2d  %s".format(case.id, case.say))
            got.getOrNull()?.let { r ->
                println("      got ${r.type}: ${r.message} ${r.action ?: ""}${r.query ?: ""}${r.changes.ifEmpty { "" }}")
                r.entries.forEach { println("        ${it.kind} ${it.amount} ${it.label ?: ""}${it.person ?: ""} ${it.direction ?: ""} ${it.date}") }
            }
            problems.forEach { println("      - $it") }
        }
    }
    println("\n$passed/${results.size} passed")
    if (passed != results.size) exitProcess(1)
}
