package app.saypurse.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LedgerTest {
    private var n = 0L
    private fun t(amount: Long, d: Direction, date: String) = PersonTxn(++n, amount, d, date, n)

    @Test
    fun `gave increases what they owe, received and forgave reduce it`() {
        val l = Ledger.of(
            listOf(
                t(500, Direction.GAVE, "2026-11-01"),
                t(300, Direction.GAVE, "2026-11-02"),
                t(200, Direction.RECEIVED, "2026-11-03"),
                t(100, Direction.FORGAVE, "2026-11-04"),
            ),
        )
        assertEquals(500, l.balance)
    }

    @Test
    fun `statement starts after the last time the balance hit zero`() {
        val l = Ledger.of(
            listOf(
                t(500, Direction.GAVE, "2026-10-01"),
                t(500, Direction.RECEIVED, "2026-10-10"), // Settled
                t(200, Direction.GAVE, "2026-11-01"),
                t(300, Direction.GAVE, "2026-11-05"),
            ),
        )
        assertEquals(listOf(200L, 300L), l.sinceSettled().map { it.txn.amount })
        assertEquals("2026-10-10", l.lastSettled())
    }

    @Test
    fun `when settled right now the statement shows the last full round`() {
        val l = Ledger.of(
            listOf(
                t(100, Direction.GAVE, "2026-09-01"),
                t(100, Direction.RECEIVED, "2026-09-02"),
                t(400, Direction.GAVE, "2026-11-01"),
                t(400, Direction.RECEIVED, "2026-11-20"),
            ),
        )
        assertEquals(0, l.balance)
        assertEquals(listOf(400L, 400L), l.sinceSettled().map { it.txn.amount })
    }

    @Test
    fun `never settled shows everything and has no settled date`() {
        val l = Ledger.of(listOf(t(100, Direction.GAVE, "2026-11-01"), t(50, Direction.GAVE, "2026-11-02")))
        assertEquals(2, l.sinceSettled().size)
        assertNull(l.lastSettled())
    }

    @Test
    fun `the Owner owing someone is a negative balance`() {
        val l = Ledger.of(listOf(t(2000, Direction.RECEIVED, "2026-11-01")))
        assertEquals(-2000, l.balance)
        assertEquals("You will give to Tanvir", describeBalance(l.balance, "Tanvir"))
    }

    @Test
    fun `same-day entries keep the order they were saved in`() {
        val l = Ledger.of(
            listOf(
                PersonTxn(1, 300, Direction.RECEIVED, "2026-11-01", order = 2),
                PersonTxn(2, 300, Direction.GAVE, "2026-11-01", order = 1),
            ),
        )
        assertEquals(listOf(300L, 0L), l.lines.map { it.balanceAfter })
    }

    @Test
    fun `similar names come first`() {
        assertEquals("Rafi", similarPeople("Rafiq", listOf("Tanvir", "Rafi", "Mehedi")).first())
    }
}
