package app.saypurse.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AnswersTest {
    private val today = LocalDate.of(2026, 11, 30)
    private var n = 0L
    private fun e(kind: Kind, amount: Long, date: String, label: String? = null, person: String? = null, d: Direction? = null, note: String = "") =
        SavedEntry(++n, DraftEntry(kind, amount, date, label, person = person, direction = d, note = note))

    private val all = listOf(
        e(Kind.EXPENSE, 40, "2026-11-29", "Transport", note = "rickshaw to university"),
        e(Kind.EXPENSE, 250, "2026-11-30", "Food", note = "lunch"),
        e(Kind.EXPENSE, 1200, "2026-11-25", "Food", note = "dinner"),
        e(Kind.EXPENSE, 8000, "2026-11-01", "Rent"),
        e(Kind.EXPENSE, 500, "2026-10-20", "Food"),
        e(Kind.INCOME, 5000, "2026-11-10", "Tuition"),
        e(Kind.PERSON, 500, "2026-11-28", person = "Rafi", d = Direction.GAVE),
        e(Kind.PERSON, 300, "2026-11-29", person = "Rafi", d = Direction.RECEIVED),
    )

    @Test
    fun `this week's spending adds up only expenses in range`() {
        val a = answer(Query("2026-11-28", "2026-11-30", kinds = listOf(Kind.EXPENSE)), all, bangla = false, today = today)
        assertEquals(290, a.spent)
        assertEquals(listOf("Food", "Transport"), a.breakdown.map { it.label })
        assertEquals("You spent ৳290 from 28 Nov to 30 Nov, mostly on Food (৳250).", a.sentence)
    }

    @Test
    fun `category filter and this month`() {
        val a = answer(Query("2026-11-01", "2026-11-30", labels = listOf("food")), all, bangla = false, today = today)
        assertEquals(1450, a.spent)
        assertTrue(a.sentence.startsWith("You spent ৳1,450 this month"))
    }

    @Test
    fun `answers in Bangla digits when asked in Bangla`() {
        val a = answer(Query("2026-11-30", "2026-11-30"), all, bangla = true, today = today)
        assertEquals("আজ আপনি ৳২৫০ খরচ করেছেন।", a.sentence)
    }

    @Test
    fun `person filter reports both directions`() {
        val a = answer(Query("2026-11-01", "2026-11-30", person = "rafi"), all, bangla = false, today = today)
        assertEquals("With rafi this month: you gave ৳500, got back ৳300.", a.sentence)
    }

    @Test
    fun `search looks in notes`() {
        val a = answer(Query("2026-11-01", "2026-11-30", search = "rickshaw"), all, bangla = false, today = today)
        assertEquals(listOf(40L), a.entries.map { it.entry.amount })
    }

    @Test
    fun `nothing found says so`() {
        val a = answer(Query("2026-09-01", "2026-09-30"), all, bangla = false, today = today)
        assertEquals("Nothing found from 1 Sep to 30 Sep.", a.sentence)
    }

    @Test
    fun `Bangla detection ignores Banglish`() {
        assertTrue(isBangla("এই সপ্তাহে কত খরচ"))
        assertEquals(false, isBangla("ei soptahe koto khoroch"))
    }

    @Test
    fun `named periods use a Saturday week`() {
        val mon = LocalDate.of(2026, 11, 30)
        assertEquals(LocalDate.of(2026, 11, 28) to mon, periodDates("this_week", mon))
        assertEquals(LocalDate.of(2026, 11, 21) to LocalDate.of(2026, 11, 27), periodDates("last_week", mon))
        val sat = LocalDate.of(2026, 11, 28)
        assertEquals(sat to sat, periodDates("this_week", sat))
        assertEquals(LocalDate.of(2026, 10, 1) to LocalDate.of(2026, 10, 31), periodDates("month:2026-10", mon))
        assertEquals(LocalDate.of(2026, 10, 1) to LocalDate.of(2026, 10, 31), periodDates("last_month", mon))
    }
}
