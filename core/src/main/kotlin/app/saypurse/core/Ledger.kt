package app.saypurse.core

/** One Person Transaction, as the Ledger needs it. [order] breaks ties between same-day Entries. */
data class PersonTxn(
    val id: Long,
    val amount: Long,
    val direction: Direction,
    /** ISO date */
    val date: String,
    val order: Long,
    val note: String = "",
)

/** How a Person Transaction moves the Balance. Positive Balance = the Person owes the Owner. */
fun PersonTxn.effect(): Long = when (direction) {
    Direction.GAVE -> amount
    Direction.RECEIVED, Direction.FORGAVE -> -amount
}

/** A Person Transaction with the Balance right after it. */
data class LedgerLine(val txn: PersonTxn, val balanceAfter: Long)

data class Ledger(
    /** Oldest first. */
    val lines: List<LedgerLine>,
) {
    val balance: Long get() = lines.lastOrNull()?.balanceAfter ?: 0

    /**
     * The lines a Statement shows by default: everything since the Person was last Settled.
     * When they are Settled right now, it shows the last full round, ending at zero.
     */
    fun sinceSettled(): List<LedgerLine> {
        val zeros = lines.indices.filter { lines[it].balanceAfter == 0L }
        val start = when {
            balance != 0L -> zeros.lastOrNull()?.plus(1) ?: 0
            zeros.size >= 2 -> zeros[zeros.size - 2] + 1
            else -> 0
        }
        return lines.drop(start)
    }

    /** The date the Person was last Settled, or null if never. */
    fun lastSettled(): String? {
        val before = if (balance == 0L) lines.dropLast(1) else lines
        return before.lastOrNull { it.balanceAfter == 0L }?.txn?.date
            ?: if (balance == 0L) lines.lastOrNull()?.txn?.date else null
    }

    companion object {
        fun of(txns: List<PersonTxn>): Ledger {
            var running = 0L
            val lines = txns.sortedWith(compareBy({ it.date }, { it.order })).map {
                running += it.effect()
                LedgerLine(it, running)
            }
            return Ledger(lines)
        }
    }
}

/** Plain-words reading of a Balance, from the Owner's side: who has to pay whom. */
fun describeBalance(balance: Long, person: String): String = when {
    balance > 0 -> "$person has to pay you"
    balance < 0 -> "You have to pay $person"
    else -> "All settled with $person"
}

/**
 * What a line on a khata was, read from the Balance before it: giving money to someone the Owner had to pay is
 * paying back, not lending, and money from someone who had to pay the Owner is them paying back, not a new loan.
 * [you] is how the Owner is named: "You" in the app, their name on a Statement the Person reads too.
 */
fun LedgerLine.words(person: String, you: String = "You"): String {
    val before = balanceAfter - txn.effect()
    return when (txn.direction) {
        Direction.GAVE -> if (before < 0) "$you paid back" else "$you lent"
        Direction.RECEIVED -> if (before > 0) "$person paid back" else "$you borrowed"
        Direction.FORGAVE -> "Forgiven"
    }
}

/** Edit distance, for suggesting which known Person an unknown name might be. */
fun nameDistance(a: String, b: String): Int {
    val x = a.lowercase().trim()
    val y = b.lowercase().trim()
    var prev = IntArray(y.length + 1) { it }
    for (i in 1..x.length) {
        val cur = IntArray(y.length + 1)
        cur[0] = i
        for (j in 1..y.length) {
            cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (x[i - 1] == y[j - 1]) 0 else 1)
        }
        prev = cur
    }
    return prev[y.length]
}

/** Known People most like [name], closest first. */
fun similarPeople(name: String, known: List<String>, max: Int = 3): List<String> =
    known.sortedBy { nameDistance(name, it) }.take(max)

/** True when [a] and [b] could be one name heard two ways: a letter or two apart, or one starts with the other. */
fun isCloseName(a: String, b: String): Boolean {
    val x = a.lowercase().trim()
    val y = b.lowercase().trim()
    if (x.isEmpty() || y.isEmpty() || x == y) return false
    val short = minOf(x.length, y.length)
    if (short >= 4 && (x.startsWith(y) || y.startsWith(x))) return true
    return nameDistance(x, y) <= if (short <= 4) 1 else 2
}

/** Known People an unfamiliar [name] may really be, closest first. Empty when nobody is close. */
fun closePeople(name: String, known: List<String>, max: Int = 2): List<String> =
    known.filter { isCloseName(name, it) }.sortedBy { nameDistance(name, it) }.take(max)

/**
 * Changes the Person [from] to [to] on every Entry of a Draft that names them, so a misheard name is fixed once.
 * When [to] is a saved Person and the name first heard is close to theirs, it is kept to be saved as an Alias.
 */
fun renameDraftPerson(entries: List<DraftEntry>, from: String, to: String, people: List<String>): List<DraftEntry> {
    val target = to.trim()
    if (target.isEmpty()) return entries
    val saved = people.firstOrNull { it.trim().equals(target, true) }
    return entries.map { e ->
        if (e.kind != Kind.PERSON || e.person?.trim().equals(from.trim(), true) != true) return@map e
        val first = e.heard ?: from
        val alias = first.takeIf { saved != null && people.none { p -> p.trim().equals(first.trim(), true) } && isCloseName(first, saved) }
        e.copy(person = saved ?: target, heard = alias, confirmedNew = false)
    }
}
