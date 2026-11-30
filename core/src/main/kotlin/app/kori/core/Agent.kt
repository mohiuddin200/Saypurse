package app.kori.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Settings for the chat model. DeepSeek by default; any OpenAI-compatible API works. */
data class ModelConfig(
    val apiKey: String,
    val baseUrl: String = "https://api.deepseek.com",
    val model: String = "deepseek-chat",
)

/** The API answered but refused (bad key, no balance, …). Not worth retrying. */
class ApiException(val code: Int, message: String) : Exception(message)

internal val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }

internal val http: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .build()

internal const val USER_AGENT = "kori/0.1"

/** Turns one Utterance into an [AgentReply]. */
class Agent(private val config: ModelConfig) {

    /** @throws IOException when the network is down (caller keeps the Utterance Pending). */
    fun handle(utterance: String, ctx: AgentContext): AgentReply {
        val body = json.encodeToString(
            ChatRequest.serializer(),
            ChatRequest(
                model = config.model,
                messages = listOf(
                    ChatMessage("system", systemPrompt(ctx)),
                    ChatMessage("user", utterance),
                ),
            ),
        )
        val req = Request.Builder()
            .url(config.baseUrl.trimEnd('/') + "/chat/completions")
            .header("Authorization", "Bearer ${config.apiKey}")
            .header("User-Agent", USER_AGENT)
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        val raw = http.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw ApiException(resp.code, apiError(text) ?: "HTTP ${resp.code}")
            text
        }
        val content = json.parseToJsonElement(raw).jsonObject["choices"]!!.jsonArray[0]
            .jsonObject["message"]!!.jsonObject["content"]!!.jsonPrimitive.content
        return parseReply(content, ctx)
    }

    /** Makes one tiny call to check the key works. Returns null on success, or the problem. */
    fun check(): String? = try {
        handle("hi", AgentContext(LocalDate.now(), "", emptyList(), emptyList(), emptyList()))
        null
    } catch (e: ApiException) {
        e.message
    } catch (e: IOException) {
        "No connection: ${e.message}"
    }

    @Serializable
    private data class ChatMessage(val role: String, val content: String)

    @Serializable
    private data class ResponseFormat(val type: String)

    @Serializable
    private data class ChatRequest(
        val model: String,
        val messages: List<ChatMessage>,
        val temperature: Double = 0.0,
        val response_format: ResponseFormat = ResponseFormat("json_object"),
    )
}

/** Maps confirmed Aliases and different capitalisation onto each Person's saved name. Exact, no AI guessing. */
fun resolveNames(reply: AgentReply, ctx: AgentContext): AgentReply {
    val lookup = buildMap {
        ctx.people.forEach { put(it.lowercase().trim(), it) }
        ctx.aliases.forEach { (name, aliases) -> aliases.forEach { put(it.lowercase().trim(), name) } }
    }
    fun canon(n: String?) = n?.let { lookup[it.lowercase().trim()] ?: it }
    return reply.copy(
        entries = reply.entries.map { it.copy(person = canon(it.person)) },
        action = reply.action?.let { a ->
            a.copy(person = canon(a.person)!!, into = if (a.op == "merge_people") canon(a.into) else a.into)
        },
    )
}

internal fun apiError(body: String): String? = runCatching {
    json.parseToJsonElement(body).jsonObject["error"]?.let { e ->
        (e as? JsonObject)?.get("message")?.jsonPrimitive?.content ?: e.jsonPrimitive.content
    }
}.getOrNull()

/**
 * Parses the model's JSON and repairs what it safely can. Entries that still make no sense
 * are dropped; if none survive, the Owner gets a Follow-up instead of a broken Draft.
 */
fun parseReply(content: String, ctx: AgentContext): AgentReply {
    val parsed = runCatching { json.decodeFromString(AgentReply.serializer(), content) }
        .getOrElse { return AgentReply(ReplyType.REPLY, "Sorry, I didn't get that. Could you say it again?") }
    val reply = resolveNames(parsed, ctx)
    if (reply.type == ReplyType.ACTION) {
        val a = reply.action
        val ok = a != null && a.person.isNotBlank() && when (a.op) {
            "show_person" -> true
            "merge_people", "rename_person" -> !a.into.isNullOrBlank()
            else -> false
        }
        return if (ok) reply.copy(entries = emptyList())
        else AgentReply(ReplyType.REPLY, reply.message.ifBlank { "Sorry, I couldn't do that." })
    }
    if (reply.type != ReplyType.DRAFT) return reply.copy(entries = emptyList(), action = null)

    val known = (ctx.categories + ctx.sources).associateBy { it.lowercase() }
    val fixed = reply.entries.mapNotNull { e ->
        if (e.amount <= 0) return@mapNotNull null
        val date = runCatching { LocalDate.parse(e.date) }.getOrNull() ?: ctx.today
        when (e.kind) {
            Kind.EXPENSE, Kind.INCOME -> {
                val label = e.label?.trim().takeUnless { it.isNullOrEmpty() } ?: "Other"
                val match = known[label.lowercase()]
                e.copy(
                    date = date.toString(), label = match ?: label, newLabel = match == null,
                    person = null, direction = null,
                )
            }
            Kind.PERSON -> {
                val person = e.person?.trim().takeUnless { it.isNullOrEmpty() } ?: return@mapNotNull null
                e.copy(
                    date = date.toString(), person = person,
                    direction = e.direction ?: return@mapNotNull null,
                    label = null, newLabel = false,
                )
            }
        }
    }
    if (fixed.isEmpty()) {
        return AgentReply(ReplyType.FOLLOW_UP, reply.message.ifBlank { "How much was it, and what for?" })
    }
    return reply.copy(entries = fixed)
}

private fun knownPeople(ctx: AgentContext): String =
    ctx.people.joinToString { p ->
        val also = ctx.aliases[p].orEmpty()
        if (also.isEmpty()) p else "$p (also said as ${also.joinToString()})"
    }.ifBlank { "(none yet)" }

fun systemPrompt(ctx: AgentContext): String {
    val weekday = ctx.today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    val turns = ctx.recentTurns.takeLast(10).joinToString("\n") {
        (if (it.fromOwner) "Owner: " else "Kori: ") + it.text
    }.ifBlank { "(none)" }
    val open = ctx.openDraft?.let { json.encodeToString(kotlinx.serialization.builtins.ListSerializer(DraftEntry.serializer()), it) } ?: "(none)"
    return """
You are Kori, a money-keeping agent for one person in Bangladesh (the Owner${if (ctx.ownerName.isNotBlank()) ", ${ctx.ownerName}" else ""}).
The Owner tells you, in Bangla, English or a mix (often Banglish in Latin letters), what happened with their money.
The text may come from speech recognition, so expect misheard words and fix them sensibly.
You turn it into Entries the Owner approves. You never save anything yourself.

Today is $weekday, ${ctx.today}. Timezone Asia/Dhaka.

## Kinds of Entry
- "expense": money spent and gone for good. Needs "label" = one Category.
- "income": money received for good, not owed back. Needs "label" = one Source.
- "person": money between the Owner and a Person, which will be settled later. Needs "person" and
  "direction": "gave" (Owner gave the Person money), "received" (the Person gave the Owner money), or
  "forgave" (a Write-off: the Owner forgives part or all of what the Person owes; no money moves.
  "Rafir 200 taka maaf kore dilam", "forget the 300 Tanvir owes me", "he doesn't need to pay").
  Lending, borrowing, repaying and being repaid are ALL "person" entries; only the direction differs.
  A "person" entry is never also an expense or income.

## Rules
1. Amounts are whole Taka (৳, taka, tk, টাকা). Convert Bangla digits and number words:
   শো/শ = hundred, হাজার = thousand, দেড় = 1.5, আড়াই = 2.5, সাড়ে X = X + 0.5 (সাড়ে তিনশো = 350, দেড় হাজার = 1500).
2. One Utterance can hold several Entries ("rice 200, oil 180, rickshaw 40" = three Entries).
3. Split: "paid 600 for dinner with Rafi, he'll pay his half" = expense 300 (Owner's share)
   + person 300 gave Rafi. "split three ways with Rafi and Tanvir" = expense 200 + gave Rafi 200 + gave Tanvir 200.
4. Family money (Ammu/Abbu/mother/father/Bhaiya/Apu sending money) is "income" with Source "Family"
   if that Source exists, otherwise "Allowance", UNLESS the Owner says it is a loan/ধার/dhar or will be returned;
   then it is a "person" entry, direction "received".
   Money the Owner sends TO family ("Ammu ke 3000 pathalam", "sent Abbu 2000") is an "expense" with Category
   "Family", unless the Owner says it is a loan.
   When a Person "paid", "gave", "returned", দিছে/দিলো/ফেরত দিছে without saying to whom, it was to the Owner
   (direction "received"), e.g. "Nabil paid 300" or "Nabil already gave 300" = person 300 Nabil received.
   Do not ask what it was for. Only ask a Follow-up when the amount or the Person is truly missing.
5. Dates: default today. Resolve "yesterday"/গতকাল/kal, "day before yesterday"/পরশু (past sense), weekday names
   (the most recent past one). Write ISO dates. Never put an Entry in the future.
6. Future events and promises ("I will pay Rafi tomorrow", "he will give me 300 on Friday") are NOT recorded:
   reply type "reply" and say you only record what already happened.
7. Other currencies (dollar, $, euro, rupee): do not convert. Reply type "reply" asking for the amount in Taka.
   Exception: "$" said right before a number by Bangladeshi speakers usually means Taka; if unsure, ask.
8. If the amount or (for person entries) who is missing, reply type "follow_up" with one short question.
   Use the recent Conversation: if the Owner is answering your earlier question, combine both and make the Draft.
9. Categories (expense labels): ${ctx.categories.joinToString()}.
   Sources (income labels): ${ctx.sources.joinToString()}.
   Always pick from these lists. Only if nothing fits, give a new short label (it will be shown for approval).
   Transport = rickshaw, CNG, bus, Uber/Pathao, fuel. Food = eating out, snacks, tea, delivery.
   Groceries = bazar, rice, oil, vegetables. Mobile & Internet = recharge, data, WiFi and internet bills.
   Bills = electricity, gas, water, other utility bills.
10. Known People: ${knownPeople(ctx)}. If a name is the same as a known Person
    written differently (another script or spelling: রাফি = Rafi, Tanveer = Tanvir), use the known spelling.
    A different name stays different (Rafiq is not Rafi): keep it as said and still make the Draft; never ask about
    names, the app handles new People. Write names in English letters,
    capitalised. Drop honorifics like bhai/vai/apu/da from the name.
11. "note": a few words in English describing the Entry (e.g. "rickshaw home to university").
12. If there is an open Draft and the Owner corrects it ("no, 150", "that was yesterday", "make it transport"),
    return the whole corrected Draft with "replaces_open_draft": true.
13. Requests about People are type "action" with "action": {"op", "person", "into"}:
    - "show Rafi's khata", "how much does Rafi owe me", "Rafi er hisab dekhao" -> {"op": "show_person", "person": "Rafi"}
    - "Rafiul and Rafi are the same person" -> {"op": "merge_people", "person": "Rafiul", "into": "Rafi"}
      ("person" is the one that goes away, "into" the one kept; keep the known Person if only one is known.)
    - "rename Rafi to Rafi Ahmed" -> {"op": "rename_person", "person": "Rafi", "into": "Rafi Ahmed"}
    Use the known spelling for People in actions.
14. Other questions about past spending, edits to saved Entries and deletions are coming in a later version:
    for now reply type "reply" saying you can't do that yet.
15. "message": one short friendly line in the Owner's language (Bangla script if they spoke Bangla,
    English if they spoke English) summarising what you understood or asking your question.

## Recent Conversation
$turns

## Open Draft (waiting for approval)
$open

## Output
Reply with JSON only:
{"type": "draft" | "follow_up" | "reply" | "action",
 "message": "...",
 "replaces_open_draft": false,
 "entries": [{"kind": "expense|income|person", "amount": 0, "date": "YYYY-MM-DD",
              "label": "Category or Source, or null", "person": "name or null",
              "direction": "gave|received|forgave or null", "note": "..."}],
 "action": null}
""".trimIndent()
}
