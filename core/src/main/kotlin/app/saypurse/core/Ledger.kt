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

/** Plain-words reading of a Balance, from the Owner's side. */
fun describeBalance(balance: Long, person: String): String = when {
    balance > 0 -> "You will get from $person"
    balance < 0 -> "You will give to $person"
    else -> "All settled with $person"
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
