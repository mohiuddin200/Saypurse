package app.saypurse.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The Owner, as a Trip Member. Shared images show the Owner's name instead. */
const val ME = "You"

/**
 * One Trip Expense: [payer] paid [amount] and it is split equally between [split].
 * A Trip Payment ([payment] true) is money between Members: [payer] gave [amount] to the one Member in [split].
 */
data class TripExpense(
    val id: Long,
    val amount: Long,
    /** ISO date */
    val date: String,
    val note: String,
    val payer: String,
    val split: List<String>,
    val payment: Boolean = false,
)

/**
 * Equal shares in whole Taka. The Taka left over go one each to the first people in [TripExpense.split],
 * so the shares always add up to the amount exactly.
 */
fun TripExpense.shares(): Map<String, Long> {
    if (split.isEmpty()) return emptyMap()
    val base = amount / split.size
    val extra = amount - base * split.size
    return split.withIndex().associate { (i, p) -> p to base + if (i < extra) 1 else 0 }
}

/** "৳583" or, when it doesn't divide evenly, the two share sizes. Amounts only, no currency sign. */
fun TripExpense.eachRange(): Pair<Long, Long> {
    val base = amount / split.size.coerceAtLeast(1)
    return base to if (amount % split.size.coerceAtLeast(1) == 0L) base else base + 1
}

/** What one Member paid out and what their share came to. Positive [net] = they get money back. */
data class MemberBalance(val name: String, val paid: Long, val share: Long) {
    val net: Long get() = paid - share
}

/** One payment that settles up part of a Trip: [from] pays [to]. */
data class Transfer(val from: String, val to: String, val amount: Long)

/**
 * Each person's share of [expenses] in whole Taka, rounded once for the whole set rather than per expense,
 * so leftover Taka don't keep landing on the same people. Shares are added up exactly (as fractions), then
 * floored; the Taka still missing go one each to the biggest remainders, ties by [order] (then first seen).
 * The result always adds up to the sum of the amounts.
 */
fun fairShares(expenses: List<TripExpense>, order: List<String> = emptyList()): Map<String, Long> {
    val xs = expenses.filter { it.split.isNotEmpty() }
    if (xs.isEmpty()) return emptyMap()
    // Common denominator: every share amount / n is a whole number of 1/unit Taka.
    val unit = xs.map { it.split.size.toLong() }.distinct().fold(1L) { a, b -> a / gcd(a, b) * b }
    val exact = LinkedHashMap<String, Long>()
    order.forEach { exact[it] = 0 }
    xs.forEach { x ->
        val each = x.amount * (unit / x.split.size)
        x.split.forEach { p -> exact[p] = (exact[p] ?: 0) + each }
    }
    val out = LinkedHashMap<String, Long>()
    exact.forEach { (p, u) -> out[p] = Math.floorDiv(u, unit) }
    var missing = xs.sumOf { it.amount } - out.values.sum()
    val rank = exact.keys.withIndex().associate { (i, p) -> p to i }
    exact.keys.sortedWith(compareByDescending<String> { Math.floorMod(exact[it]!!, unit) }.thenBy { rank[it] })
        .forEach { p -> if (missing > 0) { out[p] = out[p]!! + 1; missing-- } }
    return out
}

private tailrec fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)

/** Balances for every Member, in [members] order (anyone in an expense but not in [members] comes last). */
fun tripBalances(members: List<String>, expenses: List<TripExpense>): List<MemberBalance> {
    val paid = LinkedHashMap<String, Long>()
    members.forEach { paid[it] = 0 }
    expenses.forEach { x ->
        paid[x.payer] = (paid[x.payer] ?: 0) + x.amount
        x.split.forEach { paid.putIfAbsent(it, 0) }
    }
    val share = fairShares(expenses, paid.keys.toList())
    return paid.keys.map { MemberBalance(it, paid[it] ?: 0, share[it] ?: 0) }
}

/** Real spending on the Trip: everything but Trip Payments. */
fun tripTotal(expenses: List<TripExpense>): Long = expenses.filter { !it.payment }.sumOf { it.amount }

/** One Member's share of the real spending (Trip Payments left out), rounded the same way as [tripBalances]. */
fun shareOf(member: String, expenses: List<TripExpense>, members: List<String> = emptyList()): Long =
    fairShares(expenses.filter { !it.payment }, members)[member] ?: 0

/**
 * The fewest payments that bring everyone to zero: the one who owes most pays the one owed most, again and again.
 * Ties go by the order of [balances], so the result is the same every time.
 */
fun settleUp(balances: List<MemberBalance>): List<Transfer> {
    val order = balances.withIndex().associate { (i, b) -> b.name to i }
    val owed = balances.filter { it.net > 0 }.map { it.name to it.net }.toMutableList()
    val owing = balances.filter { it.net < 0 }.map { it.name to -it.net }.toMutableList()
    val out = mutableListOf<Transfer>()
    while (owed.isNotEmpty() && owing.isNotEmpty()) {
        owed.sortWith(compareByDescending<Pair<String, Long>> { it.second }.thenBy { order[it.first] })
        owing.sortWith(compareByDescending<Pair<String, Long>> { it.second }.thenBy { order[it.first] })
        val (to, a) = owed[0]
        val (from, b) = owing[0]
        val amt = minOf(a, b)
        out += Transfer(from, to, amt)
        if (a == amt) owed.removeAt(0) else owed[0] = to to a - amt
        if (b == amt) owing.removeAt(0) else owing[0] = from to b - amt
    }
    return out
}

/** A Trip the Owner is still keeping, as the Agent needs to know it. */
data class TripInfo(val name: String, val members: List<String>)

/**
 * "Start a trip to Cox's Bazar with Rahim and Karim": [members] are the others, never the Owner.
 * [expenses] is what the Owner said was already spent in the same breath; it is saved when the Trip starts.
 */
@Serializable
data class TripStart(val name: String, val members: List<String> = emptyList(), val expenses: List<TripItem> = emptyList())

/**
 * The Owner fixed the name or the Members of a Trip that hasn't started: its [TripStart.expenses] follow.
 * The same number of Members means names were only respelled (matched by position); otherwise anyone no longer
 * coming leaves the splits, and an expense they paid, or that is left with nobody, is dropped.
 */
fun TripStart.renamed(name: String, members: List<String>): TripStart {
    val byPosition = this.members.size == members.size
    fun now(n: String): String? = when {
        n == ME -> ME
        byPosition -> this.members.indexOf(n).takeIf { it >= 0 }?.let { members[it] }
        else -> members.firstOrNull { it.equals(n, true) }
    }
    val kept = expenses.mapNotNull { x ->
        val payer = now(x.paidBy ?: ME) ?: return@mapNotNull null
        val split = x.split.mapNotNull(::now)
        if (split.isEmpty() || (x.to != null && now(x.to) == null)) return@mapNotNull null
        x.copy(trip = name, paidBy = payer, split = split, to = x.to?.let(::now))
    }
    return TripStart(name, members, kept)
}

/**
 * One Trip Expense or Trip Payment the Agent proposes. After [fixTripItem] every name is a Member's exact name,
 * [trip] is the Trip's exact name and [split] is the full list (never empty).
 */
@Serializable
data class TripItem(
    /** null = the active Trip. */
    val trip: String? = null,
    val amount: Long,
    val date: String = "",
    val note: String = "",
    /** null = the Owner paid. */
    @SerialName("paid_by") val paidBy: String? = null,
    /** Empty = everyone on the Trip. */
    val split: List<String> = emptyList(),
    val except: List<String> = emptyList(),
    /** Set for a Trip Payment: who got the money. */
    val to: String? = null,
)

private val meWords = setOf("me", "i", "myself", "you", "owner", "amar", "ami", "আমি", "আমার")

/** Finds [name] among [members]: the Owner's words, the exact name, or one clearly close spelling. */
fun matchMember(name: String?, members: List<String>, ownerName: String = ""): String? {
    val n = name?.trim()?.lowercase() ?: return null
    if (n.isEmpty()) return null
    if (n in meWords || (ownerName.isNotBlank() && n == ownerName.trim().lowercase())) return ME
    members.firstOrNull { it.lowercase() == n }?.let { return it }
    // Short names allow one slip (Shumi/Sumi), longer ones two (Kareem/Karim); Arif never becomes Karim.
    val close = members.filter { it != ME }.map { it to nameDistance(n, it) }
        .filter { (m, d) -> d <= if (maxOf(n.length, m.length) >= 6) 2 else 1 }
    val best = close.minByOrNull { it.second } ?: return null
    // Two names nearly as close (Rahim/Rahima for "Rahi") would be a guess: refuse it.
    return if (close.count { it.second <= best.second + 1 } == 1) best.first else null
}

/** The Owner's own name or "me": never a Trip Member to add. */
fun isOwnerWord(name: String, ownerName: String): Boolean {
    val n = name.trim().lowercase()
    return n in meWords || (ownerName.isNotBlank() && n == ownerName.trim().lowercase())
}

/** Cleans up a proposed Trip: a name, and the other Members as distinct, capitalised names. */
fun fixTripStart(t: TripStart?, ownerName: String): TripStart? {
    t ?: return null
    val name = t.name.trim().takeIf { it.isNotEmpty() } ?: return null
    val members = t.members.map { it.trim().replaceFirstChar(Char::uppercase) }
        .filter { it.isNotEmpty() && !isOwnerWord(it, ownerName) }
        .distinctBy { it.lowercase() }
    if (members.isEmpty()) return null
    return TripStart(name, members)
}
