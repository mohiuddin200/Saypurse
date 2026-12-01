package app.saypurse.ui

import app.saypurse.core.Direction
import app.saypurse.core.DraftEntry
import app.saypurse.core.Kind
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
    Kind.PERSON -> when (e.direction) {
        Direction.GAVE -> "Gave ${e.person}"
        Direction.FORGAVE -> "Forgave ${e.person}"
        else -> "From ${e.person}"
    }
}

/** How a Person Transaction reads on a khata or Statement, from the Owner's side. */
fun directionWords(d: Direction, person: String): String = when (d) {
    Direction.GAVE -> "You gave"
    Direction.RECEIVED -> "$person gave"
    Direction.FORGAVE -> "Forgiven"
}

fun kindName(k: Kind): String = when (k) {
    Kind.EXPENSE -> "Expense"
    Kind.INCOME -> "Income"
    Kind.PERSON -> "Person"
}
