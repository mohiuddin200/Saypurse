package app.kori.core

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

@Serializable
data class GoldenCase(
    val id: Int,
    val say: String,
    val type: ReplyType,
    val entries: List<ExpectedEntry> = emptyList(),
    val turns: List<GoldenTurn> = emptyList(),
    val open: List<DraftEntry>? = null,
    val replaces: Boolean = false,
    val action: Action? = null,
    val aliases: Map<String, List<String>> = emptyMap(),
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
    if (got.type != case.type) problems += "type ${got.type} (wanted ${case.type})"
    if (case.replaces && !got.replacesOpenDraft) problems += "did not replace the open Draft"
    case.action?.let { want ->
        val a = got.action
        if (a == null || a.op != want.op || !a.person.equals(want.person, true) ||
            (want.into != null && !a.into.equals(want.into, true))
        ) problems += "action $a (wanted $want)"
    }
    if (case.type != ReplyType.DRAFT) return problems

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
    val key = readSecret("DEEPSEEK_API_KEY") ?: run {
        System.err.println("DEEPSEEK_API_KEY missing from secrets.env"); exitProcess(2)
    }
    val agent = Agent(ModelConfig(key))
    val only = args.firstOrNull()?.toIntOrNull()
    val cases = loadGolden().filter { only == null || it.id == only }
    val gate = Semaphore(8)

    val results = runBlocking(Dispatchers.IO) {
        cases.map { case ->
            async {
                gate.withPermit {
                    val ctx = AgentContext(
                        today = GOLDEN_TODAY, ownerName = "Mohiuddin",
                        categories = STARTER_CATEGORIES, sources = STARTER_SOURCES, people = GOLDEN_PEOPLE,
                        aliases = case.aliases,
                        recentTurns = case.turns.map { Turn(it.owner, it.text) }, openDraft = case.open,
                    )
                    val got = runCatching { agent.handle(case.say, ctx) }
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
                println("      got ${r.type}: ${r.message} ${r.action ?: ""}")
                r.entries.forEach { println("        ${it.kind} ${it.amount} ${it.label ?: ""}${it.person ?: ""} ${it.direction ?: ""} ${it.date}") }
            }
            problems.forEach { println("      - $it") }
        }
    }
    println("\n$passed/${results.size} passed")
    if (passed != results.size) exitProcess(1)
}
