package app.saypurse.core

import kotlinx.serialization.Serializable
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale

/**
 * The answer to a Question. Every number here is calculated from saved Entries in code;
 * the Agent only decides which Entries the Question is about.
 */
@Serializable
data class Answer(
    val sentence: String,
    val spent: Long,
    val earned: Long,
    val gave: Long,
    val received: Long,
    val forgave: Long,
    /** Expenses by Category (or Income by Source when there are no Expenses), biggest first. */
    val breakdown: List<Part>,
    /** Newest first. */
    val entries: List<SavedEntry>,
    val query: Query,
) {
    @Serializable
    data class Part(val label: String, val amount: Long)
}

fun matches(q: Query, e: DraftEntry): Boolean {
    if (e.date < q.from || e.date > q.to) return false
    if (q.kinds.isNotEmpty() && e.kind !in q.kinds) return false
    if (q.labels.isNotEmpty() && q.labels.none { it.equals(e.label, ignoreCase = true) }) return false
    if (q.person != null && !q.person.equals(e.person, ignoreCase = true)) return false
    val s = q.search?.trim()?.lowercase()
    if (!s.isNullOrEmpty()) {
        val hay = listOfNotNull(e.note, e.label, e.person).joinToString(" ").lowercase()
        if (s !in hay) return false
    }
    return true
}

fun answer(q: Query, all: List<SavedEntry>, bangla: Boolean, today: LocalDate = LocalDate.now()): Answer {
    val hits = all.filter { matches(q, it.entry) }
        .sortedWith(compareByDescending<SavedEntry> { it.entry.date }.thenByDescending { it.id })
    fun sum(k: Kind, d: Direction? = null) =
        hits.filter { it.entry.kind == k && (d == null || it.entry.direction == d) }.sumOf { it.entry.amount }
    val spent = sum(Kind.EXPENSE)
    val earned = sum(Kind.INCOME)
    val gave = sum(Kind.PERSON, Direction.GAVE)
    val received = sum(Kind.PERSON, Direction.RECEIVED)
    val forgave = sum(Kind.PERSON, Direction.FORGAVE)
    val byKind = if (spent > 0) Kind.EXPENSE else Kind.INCOME
    val breakdown = hits.filter { it.entry.kind == byKind }
        .groupBy { it.entry.label ?: "Other" }
        .map { (l, es) -> Answer.Part(l, es.sumOf { it.entry.amount }) }
        .sortedByDescending { it.amount }

    val period = periodText(q, today, bangla)
    val top = breakdown.firstOrNull()?.takeIf { breakdown.size > 1 }
    val sentence = if (bangla) {
        when {
            hits.isEmpty() -> "$period কিছু পাইনি।"
            q.person != null -> "$period ${q.person}-কে দিয়েছেন ${tk(gave, true)}, ফেরত পেয়েছেন ${tk(received, true)}" +
                (if (forgave > 0) ", মাফ করেছেন ${tk(forgave, true)}" else "") + "।"
            spent > 0 -> "$period আপনি ${tk(spent, true)} খরচ করেছেন" +
                (top?.let { ", সবচেয়ে বেশি ${it.label}-এ (${tk(it.amount, true)})" } ?: "") +
                (if (earned > 0) "; আয় ${tk(earned, true)}" else "") + "।"
            earned > 0 -> "$period আপনার আয় ${tk(earned, true)}।"
            else -> "$period দিয়েছেন ${tk(gave, true)}, পেয়েছেন ${tk(received, true)}।"
        }
    } else {
        when {
            hits.isEmpty() -> "Nothing found $period."
            q.person != null -> "With ${q.person} $period: you gave ${tk(gave)}, got back ${tk(received)}" +
                (if (forgave > 0) ", forgave ${tk(forgave)}" else "") + "."
            spent > 0 -> "You spent ${tk(spent)} $period" +
                (top?.let { ", mostly on ${it.label} (${tk(it.amount)})" } ?: "") +
                (if (earned > 0) "; income ${tk(earned)}" else "") + "."
            earned > 0 -> "You earned ${tk(earned)} $period."
            else -> "$period you gave ${tk(gave)} and received ${tk(received)}."
        }
    }
    return Answer(sentence, spent, earned, gave, received, forgave, breakdown, hits, q)
}

private val BN_DIGITS = "০১২৩৪৫৬৭৮৯"
private val BN_MONTHS = listOf(
    "জানুয়ারি", "ফেব্রুয়ারি", "মার্চ", "এপ্রিল", "মে", "জুন",
    "জুলাই", "আগস্ট", "সেপ্টেম্বর", "অক্টোবর", "নভেম্বর", "ডিসেম্বর",
)

fun bnDigits(s: String): String = s.map { if (it in '0'..'9') BN_DIGITS[it - '0'] else it }.joinToString("")

/** ৳1,350 or ৳১,৩৫০ */
fun tk(amount: Long, bangla: Boolean = false): String {
    val t = "৳" + NumberFormat.getIntegerInstance(Locale.US).format(amount)
    return if (bangla) bnDigits(t) else t
}

/** True when the text has any Bangla script in it. Banglish in Latin letters counts as English. */
fun isBangla(text: String): Boolean = text.any { it in 'ঀ'..'৿' }

private fun periodText(q: Query, today: LocalDate, bangla: Boolean): String {
    val from = LocalDate.parse(q.from)
    val to = LocalDate.parse(q.to)
    fun day(d: LocalDate) = if (bangla) "${bnDigits(d.dayOfMonth.toString())} ${BN_MONTHS[d.monthValue - 1]}"
    else "${d.dayOfMonth} ${d.month.name.lowercase().replaceFirstChar { it.uppercase() }.take(3)}"
    return when {
        from == to && to == today -> if (bangla) "আজ" else "today"
        from == to && to == today.minusDays(1) -> if (bangla) "গতকাল" else "yesterday"
        from == to -> if (bangla) day(from) + " তারিখে" else "on ${day(from)}"
        from.dayOfMonth == 1 && to == today && from.month == today.month -> if (bangla) "এই মাসে" else "this month"
        else -> if (bangla) "${day(from)} থেকে ${day(to)}" else "from ${day(from)} to ${day(to)}"
    }
}
