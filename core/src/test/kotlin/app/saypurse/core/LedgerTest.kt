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
        assertEquals("You have to pay Tanvir", describeBalance(l.balance, "Tanvir"))
    }

    @Test
    fun `a balance names who has to pay`() {
        assertEquals("Rafi has to pay you", describeBalance(500, "Rafi"))
        assertEquals("All settled with Rafi", describeBalance(0, "Rafi"))
    }

    @Test
    fun `a line is a loan or a repayment depending on the balance before it`() {
        val lent = Ledger.of(listOf(t(500, Direction.GAVE, "2026-11-01"), t(200, Direction.RECEIVED, "2026-11-02"), t(50, Direction.FORGAVE, "2026-11-03")))
        assertEquals(listOf("You lent", "Rafi paid back", "Forgiven"), lent.lines.map { it.words("Rafi") })
        val borrowed = Ledger.of(listOf(t(500, Direction.RECEIVED, "2026-11-01"), t(200, Direction.GAVE, "2026-11-02")))
        assertEquals(listOf("You borrowed", "You paid back"), borrowed.lines.map { it.words("Rafi") })
        assertEquals(listOf("Mohi borrowed", "Mohi paid back"), borrowed.lines.map { it.words("Rafi", "Mohi") })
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

    @Test
    fun `only names that could be the same one are close`() {
        assertEquals(listOf("Mahbubur"), closePeople("Mahbub", listOf("Tanvir", "Mahbubur", "Mehedi")))
        assertEquals(listOf("Sharif"), closePeople("Shorif", listOf("Sharif", "Rafi")))
        assertEquals(emptyList<String>(), closePeople("Mahbub", listOf("Tanvir", "Rafi", "Mehedi")))
        assertEquals(emptyList<String>(), closePeople("Rafi", listOf("Rafi")))
    }

    private fun gave(person: String, amount: Long = 100) =
        DraftEntry(Kind.PERSON, amount, "2026-12-01", person = person, direction = Direction.GAVE)

    @Test
    fun `renaming a person in a draft changes every entry that names them`() {
        val draft = listOf(gave("Shorif"), DraftEntry(Kind.EXPENSE, 50, "2026-12-01", label = "Food"), gave("Shorif"), gave("Rafi"))
        val out = renameDraftPerson(draft, "Shorif", "Shafiq", people = listOf("Rafi"))
        assertEquals(listOf("Shafiq", null, "Shafiq", "Rafi"), out.map { it.person })
        assertEquals(listOf<String?>(null, null, null, null), out.map { it.heard })
    }

    @Test
    fun `a misheard name close to a saved person is kept as their alias`() {
        val out = renameDraftPerson(listOf(gave("Shorif")), "Shorif", "sharif", people = listOf("Sharif", "Rafi"))
        assertEquals("Sharif", out.single().person)
        assertEquals("Shorif", out.single().heard)
    }

    @Test
    fun `a wrong name that is nothing like the saved person leaves no alias`() {
        val out = renameDraftPerson(listOf(gave("Karim")), "Karim", "Sharif", people = listOf("Sharif"))
        assertEquals("Sharif", out.single().person)
        assertEquals(null, out.single().heard)
    }

    @Test
    fun `moving entries from one saved person to another leaves no alias`() {
        val out = renameDraftPerson(listOf(gave("Sharif")), "Sharif", "Sharifa", people = listOf("Sharif", "Sharifa"))
        assertEquals("Sharifa", out.single().person)
        assertEquals(null, out.single().heard)
    }
}
