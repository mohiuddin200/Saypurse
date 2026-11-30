package app.kori.ui

import app.kori.core.Direction
import app.kori.core.DraftEntry
import app.kori.core.Kind
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** ৳1,350 */
fun taka(amount: Long): String = "৳" + NumberFormat.getIntegerInstance(Locale.US).format(amount)

/** Today, Yesterday, or 28 Nov. */
fun dayLabel(iso: String, today: LocalDate = LocalDate.now()): String {
    val d = runCatching { LocalDate.parse(iso) }.getOrNull() ?: return iso
    return when (d) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> d.format(DateTimeFormatter.ofPattern(if (d.year == today.year) "d MMM" else "d MMM yyyy"))
    }
}

/** The one-line description of an Entry: "Transport", "Gave Rafi", "From Rafi". */
fun headline(e: DraftEntry): String = when (e.kind) {
    Kind.EXPENSE, Kind.INCOME -> e.label ?: "Other"
    Kind.PERSON -> if (e.direction == Direction.GAVE) "Gave ${e.person}" else "From ${e.person}"
}

fun kindName(k: Kind): String = when (k) {
    Kind.EXPENSE -> "Expense"
    Kind.INCOME -> "Income"
    Kind.PERSON -> "Person"
}
