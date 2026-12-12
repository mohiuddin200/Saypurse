package app.saypurse.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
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

/**
 * Which chat model runs the Agent: DeepSeek, or Gemini in free mode. The Owner only gives the key;
 * any OpenAI-compatible API would work here, but that is a code change, not a setting.
 */
data class ModelConfig(
    val apiKey: String,
    val baseUrl: String = "https://api.deepseek.com",
    val model: String = "deepseek-chat",
)

/** Gemini's OpenAI-compatible address: the free way to run the Agent when there is no DeepSeek key. */
const val GEMINI_OPENAI_URL = "https://generativelanguage.googleapis.com/v1beta/openai"
const val GEMINI_MODEL = "gemini-flash-lite-latest"

/** The API answered but refused (bad key, no balance, …). Not worth retrying. [body] is the raw reply. */
class ApiException(val code: Int, message: String, val body: String = "") : Exception(message) {
    /** Gemini's free daily allowance is used up (a per-minute limit says "PerMinute" instead). */
    val isDailyLimit: Boolean
        get() = code == 429 && !body.contains("PerMinute")
}

// coerceInputValues: the model often sends null for fields it isn't using; treat that as "not set".
internal val json = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true; coerceInputValues = true }

internal val http: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .build()

internal const val USER_AGENT = "saypurse/0.1"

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
            if (!resp.isSuccessful) throw ApiException(resp.code, apiError(text) ?: "HTTP ${resp.code}", text)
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
        query = reply.query?.let { it.copy(person = canon(it.person)) },
        changes = reply.changes.map { c -> c.copy(after = c.after?.let { it.copy(person = canon(it.person)) }) },
        action = reply.action?.let { a ->
            a.copy(person = canon(a.person)!!, into = if (a.op == "merge_people") canon(a.into) else a.into)
        },
    )
}

internal fun apiError(body: String): String? = runCatching {
    // Gemini's OpenAI-compatible address wraps the error in a list.
    val root = json.parseToJsonElement(body).let { if (it is JsonArray) it.first() else it }
    root.jsonObject["error"]?.let { e ->
        (e as? JsonObject)?.get("message")?.jsonPrimitive?.content ?: e.jsonPrimitive.content
    }
}.getOrNull()

/** The model sometimes writes "trip": "Sajek" at the top level; only a {name, members} object belongs there. */
private fun withoutStrayTrip(content: String): String = runCatching {
    val o = json.parseToJsonElement(content).jsonObject
    if (o["trip"] is JsonObject || o["trip"] == null) content
    else json.encodeToString(JsonObject.serializer(), JsonObject(o - "trip"))
}.getOrDefault(content)

/**
 * Parses the model's JSON and repairs what it safely can. Entries that still make no sense
 * are dropped; if none survive, the Owner gets a Follow-up instead of a broken Draft.
 */
fun parseReply(content: String, ctx: AgentContext): AgentReply {
    val parsed = runCatching { json.decodeFromString(AgentReply.serializer(), withoutStrayTrip(content)) }
        .getOrElse { return AgentReply(ReplyType.REPLY, "Sorry, I didn't get that. Could you say it again?") }
    // The model sometimes fills "changes" but labels the reply "reply"; the changes are what it meant.
    // Trip changes labelled "draft" with nothing to draft are a Correction too: never a new Trip Expense.
    val mislabelled = (parsed.type == ReplyType.REPLY && (parsed.changes.isNotEmpty() || parsed.tripChanges.isNotEmpty())) ||
        (parsed.type == ReplyType.DRAFT && parsed.tripChanges.isNotEmpty() && parsed.entries.isEmpty() && parsed.tripExpenses.isEmpty())
    val typed = if (mislabelled) parsed.copy(type = ReplyType.CORRECTION) else parsed
    val reply = resolveNames(typed, ctx)
    return when (reply.type) {
        ReplyType.ACTION -> {
            val a = reply.action
            val ok = a != null && a.person.isNotBlank() && when (a.op) {
                "show_person", "use_trip", "show_trip" -> true
                "merge_people", "rename_person" -> !a.into.isNullOrBlank()
                else -> false
            }
            if (ok) only(reply, action = a)
            else AgentReply(ReplyType.REPLY, reply.message.ifBlank { "Sorry, I couldn't do that." })
        }
        ReplyType.QUERY -> fixQuery(reply.query, ctx)?.let { only(reply, query = it) }
            ?: AgentReply(ReplyType.REPLY, reply.message.ifBlank { "Sorry, I couldn't work out what to look up." })
        ReplyType.CORRECTION -> {
            val saved = ctx.savedEntries.associateBy { it.id }
            val changes = reply.changes.mapNotNull { c ->
                if (c.id !in saved) return@mapNotNull null
                if (c.after == null) c else fixEntry(c.after, ctx)?.let { c.copy(after = it) }
            }.distinctBy { it.id }
            val tripChanges = reply.tripChanges.mapNotNull { fixTripChange(it, ctx) }.distinctBy { it.id }
            if (changes.isEmpty() && tripChanges.isEmpty()) {
                AgentReply(ReplyType.REPLY, "I couldn't find that entry. Which one do you mean? Saying the date or amount helps.")
            } else only(reply, changes = changes, tripChanges = tripChanges)
        }
        ReplyType.DRAFT -> {
            val fixed = reply.entries.mapNotNull { fixEntry(it, ctx) }
            val trip = reply.tripExpenses.mapNotNull { fixTripItem(it, ctx) }
            when {
                // Never save half of what was said: if any trip line can't be placed, ask again.
                trip.size < reply.tripExpenses.size ->
                    AgentReply(ReplyType.FOLLOW_UP, "I couldn't match that to the trip. Who paid, and who was it for?")
                fixed.isEmpty() && trip.isEmpty() ->
                    AgentReply(ReplyType.FOLLOW_UP, reply.message.ifBlank { "How much was it, and what for?" })
                else -> only(reply, entries = fixed, tripExpenses = trip).copy(replacesOpenDraft = reply.replacesOpenDraft)
            }
        }
        ReplyType.TRIP_START -> {
            val t = fixTripStart(reply.trip, ctx.ownerName)
                ?: return AgentReply(ReplyType.FOLLOW_UP, "What's the trip called, and who's coming?")
            // What was spent, said in the same breath, is placed on the Trip as if it had already started.
            val there = ctx.copy(trips = ctx.trips.filter { !it.name.equals(t.name, true) } + TripInfo(t.name, t.members), activeTrip = t.name)
            val spent = reply.tripExpenses.map { fixTripItem(it.copy(trip = null), there) }
            if (spent.any { it == null }) {
                // Never save half of what was said: the Trip can start, the spending is asked for again.
                only(reply, trip = t).copy(message = "I've set up ${t.name}, but I couldn't work out who paid what. Start the trip, then tell me the spending again.")
            } else only(reply, trip = t.copy(expenses = spent.filterNotNull())).copy(replacesOpenDraft = reply.replacesOpenDraft)
        }
        ReplyType.FOLLOW_UP, ReplyType.REPLY -> only(reply)
    }
}

/** Keeps only the part of [r] that belongs to its type. */
private fun only(
    r: AgentReply,
    entries: List<DraftEntry> = emptyList(),
    action: Action? = null,
    query: Query? = null,
    changes: List<Change> = emptyList(),
    trip: TripStart? = null,
    tripExpenses: List<TripItem> = emptyList(),
    tripChanges: List<TripChange> = emptyList(),
) = AgentReply(r.type, r.message, entries, false, action, query, changes, trip, tripExpenses, tripChanges)

/**
 * Works out what a saved Trip Expense becomes: the saved one, with only what the Agent sent changed.
 * Null when it points at nothing saved, names someone not on the Trip, or changes nothing.
 */
fun fixTripChange(c: TripChange, ctx: AgentContext): TripChange? {
    val saved = ctx.savedTripExpenses.firstOrNull { it.expense.id == c.id } ?: return null
    if (c.delete) return TripChange(c.id, delete = true)
    val old = saved.expense
    val members = listOf(ME) + (ctx.trips.firstOrNull { it.name == saved.trip }?.members ?: return null)
    val payer = if (c.paidBy.isNullOrBlank()) old.payer else matchMember(c.paidBy, members, ctx.ownerName) ?: return null
    val date = c.date?.let { d -> runCatching { LocalDate.parse(d) }.getOrNull() }
        ?.let { if (it.isAfter(ctx.today)) ctx.today else it }?.toString() ?: old.date
    val split = if (old.payment) old.split else {
        val chosen = if (c.split.isEmpty()) old.split else c.split.map { matchMember(it, members, ctx.ownerName) ?: return null }
        val out = c.except.mapNotNull { matchMember(it, members, ctx.ownerName) }.toSet()
        members.filter { it in chosen && it !in out }
    }
    if (split.isEmpty() || (old.payment && split.first() == payer)) return null
    val after = TripItem(
        saved.trip, c.amount?.takeIf { it > 0 } ?: old.amount, date, c.note?.trim()?.takeIf { it.isNotEmpty() } ?: old.note,
        payer, split, emptyList(), if (old.payment) split.first() else null,
    )
    val same = after.amount == old.amount && after.date == old.date && after.note == old.note && payer == old.payer && split == old.split
    return if (same) null else TripChange(c.id, after = after)
}

/**
 * Repairs one proposed Trip Expense or Trip Payment against the open Trips: the Trip (named, or the active one),
 * Members spelled as saved, the full split list, and a date that isn't in the future. Null when it can't be placed.
 */
fun fixTripItem(t: TripItem, ctx: AgentContext): TripItem? {
    if (t.amount <= 0) return null
    val named = t.trip?.trim()?.takeIf { it.isNotEmpty() }?.let { n ->
        ctx.trips.firstOrNull { it.name.equals(n, true) }
            ?: ctx.trips.firstOrNull { it.name.contains(n, true) || n.contains(it.name, true) }
    }
    // A Trip that was named but isn't open (closed, misheard) must not fall back to the active one.
    if (!t.trip.isNullOrBlank() && named == null) return null
    val trip = named ?: ctx.trips.firstOrNull { it.name == ctx.activeTrip } ?: return null
    val members = listOf(ME) + trip.members
    val payer = if (t.paidBy.isNullOrBlank()) ME else matchMember(t.paidBy, members, ctx.ownerName) ?: return null
    val parsed = runCatching { LocalDate.parse(t.date) }.getOrNull() ?: ctx.today
    val date = (if (parsed.isAfter(ctx.today)) ctx.today else parsed).toString()
    if (!t.to.isNullOrBlank()) {
        val to = matchMember(t.to, members, ctx.ownerName) ?: return null
        if (to == payer) return null
        return TripItem(trip.name, t.amount, date, t.note.trim(), payer, listOf(to), emptyList(), to)
    }
    val chosen = if (t.split.isEmpty()) members else t.split.map { matchMember(it, members, ctx.ownerName) ?: return null }
    val out = t.except.mapNotNull { matchMember(it, members, ctx.ownerName) }.toSet()
    val split = members.filter { it in chosen && it !in out }
    if (split.isEmpty()) return null
    return TripItem(trip.name, t.amount, date, t.note.trim(), payer, split, emptyList(), null)
}

/** Repairs one proposed Entry, or returns null when it makes no sense. */
fun fixEntry(proposed: DraftEntry, ctx: AgentContext): DraftEntry? {
    // A combined Entry: the app, not the model, adds up the parts.
    val parts = proposed.parts.filter { it > 0 }
    val e = if (parts.isNotEmpty()) proposed.copy(amount = parts.sum(), parts = emptyList()) else proposed.copy(parts = emptyList())
    if (e.amount <= 0) return null
    val parsed = runCatching { LocalDate.parse(e.date) }.getOrNull() ?: ctx.today
    val date = if (parsed.isAfter(ctx.today)) ctx.today else parsed
    return when (e.kind) {
        Kind.EXPENSE, Kind.INCOME -> {
            val list = if (e.kind == Kind.EXPENSE) ctx.categories else ctx.sources
            val label = e.label?.trim().takeUnless { it.isNullOrEmpty() } ?: "Other"
            val match = list.firstOrNull { it.equals(label, ignoreCase = true) }
            e.copy(date = date.toString(), label = match ?: label, newLabel = match == null, person = null, direction = null)
        }
        Kind.PERSON -> {
            val person = e.person?.trim().takeUnless { it.isNullOrEmpty() } ?: return null
            e.copy(date = date.toString(), person = person, direction = e.direction ?: return null, label = null, newLabel = false)
        }
    }
}

/** Turns a named period into inclusive dates. The week starts on Saturday, as in Bangladesh. */
fun periodDates(period: String, today: LocalDate): Pair<LocalDate, LocalDate>? {
    val p = period.trim().lowercase()
    val weekStart = today.minusDays(((today.dayOfWeek.value - java.time.DayOfWeek.SATURDAY.value + 7) % 7).toLong())
    return when {
        p == "today" -> today to today
        p == "yesterday" -> today.minusDays(1) to today.minusDays(1)
        p == "this_week" -> weekStart to today
        p == "last_week" -> weekStart.minusDays(7) to weekStart.minusDays(1)
        p == "this_month" -> today.withDayOfMonth(1) to today
        p == "last_month" -> today.minusMonths(1).withDayOfMonth(1) to today.withDayOfMonth(1).minusDays(1)
        p == "this_year" -> today.withDayOfYear(1) to today
        p.startsWith("month:") -> runCatching {
            val ym = java.time.YearMonth.parse(p.removePrefix("month:"))
            ym.atDay(1) to ym.atEndOfMonth()
        }.getOrNull()
        else -> null
    }
}

/** Makes a Query safe: valid dates in order, not past today, labels spelled as on the Owner's lists. */
fun fixQuery(q: Query?, ctx: AgentContext): Query? {
    q ?: return null
    val named = q.period?.let { periodDates(it, ctx.today) }
    var from = named?.first ?: runCatching { LocalDate.parse(q.from) }.getOrNull() ?: return null
    var to = named?.second ?: runCatching { LocalDate.parse(q.to) }.getOrNull() ?: return null
    if (from.isAfter(to)) from = to.also { to = from }
    if (to.isAfter(ctx.today)) to = ctx.today
    if (from.isAfter(to)) from = to
    val all = ctx.categories + ctx.sources
    return q.copy(
        from = from.toString(), to = to.toString(), period = null,
        labels = q.labels.map { l -> all.firstOrNull { it.equals(l.trim(), true) } ?: l.trim() },
        search = q.search?.trim()?.takeIf { it.isNotEmpty() },
    )
}

private fun savedList(ctx: AgentContext): String =
    ctx.savedEntries.take(160).joinToString("\n") { (id, e) ->
        val what = when (e.kind) {
            Kind.PERSON -> "person ${e.direction?.name?.lowercase()} ${e.person}"
            else -> "${e.kind.name.lowercase()} ${e.label}"
        }
        "#$id ${e.date} $what ${e.amount}" + if (e.note.isNotBlank()) " \"${e.note}\"" else ""
    }.ifBlank { "(none)" }

private fun who(n: String) = if (n == ME) "the Owner" else n

private fun savedTripList(ctx: AgentContext): String =
    ctx.savedTripExpenses.take(80).joinToString("\n") { (trip, x) ->
        val what = if (x.payment) "payment ${who(x.payer)} gave ${who(x.split.first())}"
        else "paid by ${who(x.payer)}, for ${x.split.joinToString { who(it) }}"
        "id ${x.id}: $trip ${x.date} \"${x.note}\" ${x.amount} $what"
    }.ifBlank { "(none)" }

private fun knownPeople(ctx: AgentContext): String =
    ctx.people.joinToString { p ->
        val also = ctx.aliases[p].orEmpty()
        if (also.isEmpty()) p else "$p (also said as ${also.joinToString()})"
    }.ifBlank { "(none yet)" }

fun systemPrompt(ctx: AgentContext): String {
    val weekday = ctx.today.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    val turns = ctx.recentTurns.takeLast(10).joinToString("\n") {
        (if (it.fromOwner) "Owner: " else "Saypurse: ") + it.text
    }.ifBlank { "(none)" }
    val open = ctx.openDraft?.let { json.encodeToString(kotlinx.serialization.builtins.ListSerializer(DraftEntry.serializer()), it) } ?: "(none)"
    val openTrip = ctx.openTripDraft?.let { json.encodeToString(kotlinx.serialization.builtins.ListSerializer(TripItem.serializer()), it) } ?: "(none)"
    val openStart = ctx.openTripStart?.let { json.encodeToString(TripStart.serializer(), it) } ?: "(none)"
    return """
You are Saypurse, a money-keeping agent for one person in Bangladesh (the Owner${if (ctx.ownerName.isNotBlank()) ", ${ctx.ownerName}" else ""}).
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
2. One Utterance can hold several Entries, but costs of the same kind go together: everything in one Utterance
   with the same kind, Category (or Source, or Person and direction) and date is ONE Entry. Put each amount
   said in "parts" (the app adds them up) and say what it covers in "note".
   - A journey told step by step ("বাসা থেকে ইউনিভার্সিটি রিকশা 10, তারপর 20, বাসে 30, উবারে 800, তারপর 50,
     আসার সময় 10, 20, 35") = ONE Transport Entry, "parts": [10, 20, 30, 800, 50, 10, 20, 35],
     note "home to university and back: rickshaw, bus, Uber".
   - "rice 200, oil 180, rickshaw home 40" = Groceries "parts": [200, 180] note "rice, oil"
     + Transport "parts": [40] note "rickshaw home".
   - Different Categories, Sources, People, directions or dates stay separate Entries.
   - A single amount still goes in "parts" as a list of one.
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
6. Future events and promises that name a time ("I will pay Rafi tomorrow", "he will give me 300 on Friday")
   are NOT recorded: reply type "reply" and say you only record what already happened.
   A debt that already stands, said with no future time, IS recorded as a "person" entry dated today:
   "I will get 300 from Rafi", "Rafi owes me 300", "Rafir kache 300 pabo", "রাফির কাছে ৩০০ টাকা পাবো"
   = person 300 Rafi "gave" (the Owner gave it earlier). "I owe Tanvir 500", "Tanvir amar kache 500 pabe",
   "তানভীর আমার কাছে ৫০০ পাবে" = person 500 Tanvir "received".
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
11. "note": a few words in English describing the Entry (e.g. "rickshaw home to university"); for a combined
    Entry, name the things it covers ("rice, oil, onions").
12. If there is an open Draft and the Owner corrects it ("no, 150", "that was yesterday", "make it transport"),
    return the whole corrected Draft with "replaces_open_draft": true.
13. Requests about People are type "action" with "action": {"op", "person", "into"}:
    - "show Rafi's khata", "how much does Rafi owe me", "Rafi er hisab dekhao" -> {"op": "show_person", "person": "Rafi"}
    - "Rafiul and Rafi are the same person" -> {"op": "merge_people", "person": "Rafiul", "into": "Rafi"}
      ("person" is the one that goes away, "into" the one kept; keep the known Person if only one is known.)
    - "rename Rafi to Rafi Ahmed" -> {"op": "rename_person", "person": "Rafi", "into": "Rafi Ahmed"}
    Use the known spelling for People in actions.
14. Questions about past money ("how much did I spend this week", "এই মাসে কত খরচ", "how much on transport in
    November", "what did I spend yesterday", "how much tuition income this month", "what did I give Tanvir this month")
    are type "query" with "query": {"period", "from", "to", "kinds", "labels", "person", "search"}. You do NOT answer
    or add up anything yourself: the app calculates the answer from saved Entries.
    - "period": the app turns it into dates, so use it whenever it fits: "today", "yesterday", "this_week",
      "last_week", "this_month", "last_month", "this_year", or "month:YYYY-MM" for a named month (this year unless
      that would be in the future; "October" = "month:${ctx.today.year}-10" if October ${ctx.today.year} has started).
      No period mentioned: "this_month".
    - Only for other ranges ("since the 15th", "1 to 10 November") leave "period" null and give ISO "from"/"to"
      (inclusive).
    - "kinds": ["expense"] for spending/খরচ, ["income"] for earning/আয়, ["person"] for lending/money with People,
      [] for "what happened"/everything.
    - "labels": Categories/Sources from the lists above, only when the Owner names one. "person": a known Person.
    - "search": a word to find in notes, only for specific things that aren't a Category ("rickshaw", "burger").
    - "How much does Rafi owe me" is still the show_person action, not a query.
15. Corrections to SAVED Entries ("the rickshaw yesterday was 60 not 40", "change the lunch to Food",
    "delete the last one", "remove the dinner") are type "correction" with
    "changes": [{"id": <id from Recently saved Entries>, "after": <the whole corrected Entry> or null to delete}].
    Picking the id: use the line in Recently saved Entries whose quoted note, Category/Source, Person, amount
    or date matches the words of the request, wherever it sits in the list. Never fall back to the newest line:
    the newest Entry (first in the list) is the target ONLY when they say "the last one"/"last entry"/শেষেরটা.
    Only use ids from the list.
    When a request to change or delete names something that no line mentions (or several lines match equally),
    reply type "follow_up" with no "changes", asking which one.
    "Rafi's 500 was actually 600", "the money I gave Tanvir was 300 not 200" are corrections of that Person's Entry:
    keep its kind "person", person and direction, change only what the Owner fixed.
    Nothing changes until the Owner taps Save on the correction card, so "message" asks, it never claims
    it's done ("Change Rafi's 500 to 600?", not "Changed it"). Only type "correction" can change or delete a saved
    Entry: NEVER say in a "reply" or "follow_up" that you changed, updated, fixed or deleted something.
    (Fixes to the open Draft are rule 12, not corrections.)
    Never refuse or question a new Entry because a similar one is already saved: the Owner may pay or be paid
    the same amount twice. Recently saved Entries are only for Corrections.
16. Trips. ${tripsLine(ctx)}
    - "start a trip to Cox's Bazar with Rahim, Karim and Sumi", "Sajek trip shuru korlam Rafi ar Tanvir er sathe"
      -> type "trip_start", "trip": {"name": "Cox's Bazar", "members": ["Rahim", "Karim", "Sumi"]}.
      Never list the Owner as a member. Write names in English letters, capitalised.
      When the same Utterance also says what was already spent ("...I paid 3000 for the bus, Rahim paid 1500 for
      food, Karim didn't pay anything"), the type is still "trip_start" and every amount said goes in
      "trip_expenses" (described below, "trip": null) so the money is saved with the Trip. Someone who paid
      nothing gets no line. Never drop an amount the Owner said.
    - While a Trip is active, spending the Owner describes is a Trip expense in "trip_expenses", NOT in "entries",
      unless the Owner says it is only theirs ("just for me", "personal", "amar nijer", "only mine"). Income and
      money with someone not on the Trip stay normal "entries". One Utterance may give both.
      Each Trip expense: {"trip": null for the active Trip or a Trip's name, "amount", "date", "note",
      "paid_by": null when the Owner paid, else the member's name, "split": [] for everyone or the names it was for
      (use "me" for the Owner), "except": names left out, "to": null}.
      "dinner 3500" -> paid_by null, split []. "Rahim paid the hotel 12000" -> paid_by "Rahim".
      "boat ride 1400, everyone except Tania" -> except ["Tania"]. "Karim and I had coffee 300" -> split ["me", "Karim"].
      Only split equally; never work out shares yourself.
    - Money between members during a Trip ("Tania gave me 1000", "I paid Rahim back 500", "Karim gave Sumi 200")
      is a Trip payment: "paid_by" = who gave (null for the Owner), "to" = who got it ("me" for the Owner), no split.
    - With no active Trip, a Trip expense needs the Trip named ("add 500 lunch to the Sajek trip").
    - "switch to the Sajek trip" -> action {"op": "use_trip", "person": "Sajek"}; "stop the trip", "back to my own"
      -> {"op": "use_trip", "person": "none"}. "show the trip", "who owes what on the trip"
      -> {"op": "show_trip", "person": the Trip's name}.
    - Never turn Trip shares into "person" entries: the app settles Trips itself.
    - Fixing what is still waiting: when the Owner corrects the Open Trip Draft ("no, the bus was 2500", "Rahim paid
      that, not me"), return type "draft" with ALL of its "trip_expenses" as they should now be and
      "replaces_open_draft": true. When they correct the Open Trip start (a name, who is coming, an amount),
      return the whole "trip_start" again with its "trip_expenses" and "replaces_open_draft": true.
      A changed amount REPLACES the old one: never add the two together, never add a second line for it.
    - Fixing what is SAVED on a Trip ("the hotel was 10000 not 12000", "Rahim paid the dinner, not me", "delete
      the boat ride", "change my bus fare to 2500") is type "correction" with
      "trip_changes": [{"id": <id from Saved Trip expenses>, then ONLY what changes: "amount", "date", "note",
      "paid_by", "split", "except"}] or {"id": <id>, "delete": true}. The new amount is the amount it becomes,
      not a difference. Never put such a fix in "trip_expenses": that would add the money a second time.
      If no saved line matches what they describe, reply type "follow_up" asking which one.
      New spending ("another 500 for snacks", "we also paid 300 for parking") is a new Trip expense, not a fix.
17. "message": one short friendly line in the Owner's language (Bangla script if they spoke Bangla,
    English if they spoke English) summarising what you understood or asking your question.
    Never write "owe", "owes", "owed", "you will get" or "you will give" in English:
    say "Rafi has to pay you 500" or "you have to pay Rafi 500".

## Recent Conversation
$turns

## Open Draft (waiting for approval)
$open

## Open Trip Draft (waiting for approval)
$openTrip

## Open Trip start (waiting to be started)
$openStart

## Recently saved Entries (newest first)
${savedList(ctx)}

## Saved Trip expenses (open Trips, newest first)
${savedTripList(ctx)}

## Output
Reply with JSON only:
{"type": "draft" | "follow_up" | "reply" | "action" | "query" | "correction" | "trip_start",
 "message": "...",
 "replaces_open_draft": false,
 "entries": [{"kind": "expense|income|person", "parts": [0], "amount": 0, "date": "YYYY-MM-DD",
              "label": "Category or Source, or null", "person": "name or null",
              "direction": "gave|received|forgave or null", "note": "..."}],
 "action": null,
 "query": null,
 "changes": [],
 "trip": null,
 "trip_expenses": [],
 "trip_changes": []}
""".trimIndent()
}

private fun tripsLine(ctx: AgentContext): String {
    if (ctx.trips.isEmpty()) return "No Trips are open."
    val list = ctx.trips.joinToString("; ") { "${it.name} (with ${it.members.joinToString()})" }
    val active = ctx.activeTrip?.let { "The active Trip is $it." } ?: "No Trip is active: spending is the Owner's own."
    return "Open Trips: $list. $active"
}
