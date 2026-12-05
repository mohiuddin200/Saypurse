package app.saypurse.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TripTest {
    private val six = listOf(ME, "Rahim", "Karim", "Sumi", "Nabil", "Tania")
    private fun x(amount: Long, payer: String = ME, split: List<String> = six, payment: Boolean = false) =
        TripExpense(0, amount, "2026-11-29", "", payer, split, payment)

    @Test
    fun `shares add up exactly, leftover Taka going to the first people`() {
        val s = x(3500).shares()
        assertEquals(3500, s.values.sum())
        assertEquals(listOf(584L, 584, 583, 583, 583, 583), six.map { s[it] })
    }

    @Test
    fun `balances are paid minus share`() {
        val b = tripBalances(six, listOf(x(3500), x(12000, payer = "Rahim"), x(1400, payer = "Karim", split = six - "Tania")))
        val me = b.first { it.name == ME }
        assertEquals(3500, me.paid)
        assertEquals(584 + 2000 + 280, me.share)
        assertEquals(0, b.sumOf { it.net })
    }

    @Test
    fun `settle up clears every balance in at most n-1 payments`() {
        val b = tripBalances(six, listOf(x(7200), x(12000, payer = "Rahim"), x(3500), x(1400, payer = "Karim", split = six - "Tania"), x(1300, payer = "Sumi")))
        val t = settleUp(b)
        assertTrue(t.size <= six.size - 1)
        val after = b.associate { it.name to it.net }.toMutableMap()
        t.forEach { after[it.from] = after[it.from]!! + it.amount; after[it.to] = after[it.to]!! - it.amount }
        assertTrue(after.values.all { it == 0L })
        assertTrue(t.all { it.amount > 0 })
    }

    @Test
    fun `leftover Taka are rounded once per trip, not piled on the first people every time`() {
        val four = listOf(ME, "Akash", "Aqib", "Shakil")
        val xs = listOf(
            x(30, split = four - ME),
            x(410, split = four),
            x(70, payer = "Aqib", split = four),
        )
        val b = tripBalances(four, xs).associate { it.name to it.net }
        assertEquals(mapOf(ME to 320L, "Akash" to -130L, "Aqib" to -60L, "Shakil" to -130L), b)
        assertEquals(120, shareOf(ME, xs, four))
        assertEquals(
            listOf(Transfer("Akash", ME, 130), Transfer("Shakil", ME, 130), Transfer("Aqib", ME, 60)),
            settleUp(tripBalances(four, xs)),
        )
    }

    @Test
    fun `fair shares always add up to the spending`() {
        val xs = listOf(x(1001), x(7, split = six - "Tania"), x(5, payer = "Rahim", split = listOf("Sumi", "Nabil", "Tania")))
        val s = fairShares(xs, six)
        assertEquals(1013, s.values.sum())
    }

    @Test
    fun `a trip payment moves the balance but not the spending`() {
        val two = listOf(ME, "Rahim")
        val xs = listOf(x(1000, split = two), x(500, payer = "Rahim", split = listOf(ME), payment = true))
        assertEquals(1000, tripTotal(xs))
        assertEquals(500, shareOf(ME, xs))
        assertEquals(emptyList(), settleUp(tripBalances(two, xs)))
    }

    @Test
    fun `members match by spelling, the Owner's words, and one clearly close name`() {
        assertEquals(ME, matchMember("me", six))
        assertEquals(ME, matchMember("Mohiuddin", six, ownerName = "Mohiuddin"))
        assertEquals("Karim", matchMember("kareem", six))
        assertEquals("Sumi", matchMember("Shumi", six))
        assertNull(matchMember("Arif", six))
        assertNull(matchMember("Rahi", listOf(ME, "Rahim", "Rahima")))
    }

    @Test
    fun `a new trip drops the Owner and repeats`() {
        val t = fixTripStart(TripStart(" Cox's Bazar ", listOf("rahim", "Me", "Karim", "RAHIM", "Mohiuddin")), "Mohiuddin")!!
        assertEquals("Cox's Bazar", t.name)
        assertEquals(listOf("Rahim", "Karim"), t.members)
        assertNull(fixTripStart(TripStart("Sajek", listOf("me")), ""))
    }

    private val ctx = AgentContext(
        today = LocalDate.of(2026, 11, 30), ownerName = "Mohiuddin",
        categories = STARTER_CATEGORIES, sources = STARTER_SOURCES, people = emptyList(),
        trips = listOf(TripInfo("Cox's Bazar", six - ME), TripInfo("Flat", listOf("Sumi", "Nabil"))),
        activeTrip = "Cox's Bazar",
    )

    @Test
    fun `trip expenses go to the active trip with the full split list`() {
        val r = parseReply(
            """{"type":"draft","trip_expenses":[{"amount":1400,"date":"2026-11-30","note":"Boat ride","except":["tania"]},
               {"amount":12000,"note":"Hotel","paid_by":"Rahim"}]}""", ctx,
        )
        assertEquals(ReplyType.DRAFT, r.type)
        val (boat, hotel) = r.tripExpenses
        assertEquals("Cox's Bazar", boat.trip)
        assertEquals(ME, boat.paidBy)
        assertEquals(six - "Tania", boat.split)
        assertEquals("Rahim", hotel.paidBy)
        assertEquals(six, hotel.split)
        assertEquals("2026-11-30", hotel.date)
    }

    @Test
    fun `a named trip wins over the active one, and payments keep one recipient`() {
        val r = parseReply(
            """{"type":"draft","trip_expenses":[{"trip":"flat","amount":900,"split":["me","sumi"]},
               {"amount":1000,"paid_by":"Tania","to":"me"}]}""", ctx,
        )
        assertEquals("Flat", r.tripExpenses[0].trip)
        assertEquals(listOf(ME, "Sumi"), r.tripExpenses[0].split)
        assertEquals(listOf(ME), r.tripExpenses[1].split)
        assertEquals("Tania", r.tripExpenses[1].paidBy)
    }

    @Test
    fun `a stranger in a trip expense asks again instead of guessing`() {
        val r = parseReply("""{"type":"draft","trip_expenses":[{"amount":500,"paid_by":"Arif"}]}""", ctx)
        assertEquals(ReplyType.FOLLOW_UP, r.type)
    }

    @Test
    fun `trip start is cleaned up`() {
        val r = parseReply("""{"type":"trip_start","message":"ok","trip":{"name":"Sylhet","members":["Rafi","me"]}}""", ctx)
        assertEquals(ReplyType.TRIP_START, r.type)
        assertEquals(TripStart("Sylhet", listOf("Rafi")), r.trip)
    }

    @Test
    fun `a closed or unknown trip by name never falls back to the active one`() {
        val r = parseReply("""{"type":"draft","trip_expenses":[{"trip":"Sajek","amount":500,"note":"Lunch"}]}""", ctx)
        assertEquals(ReplyType.FOLLOW_UP, r.type)
    }

    @Test
    fun `a trip line that can't be placed is never dropped quietly`() {
        val r = parseReply(
            """{"type":"draft","entries":[{"kind":"expense","amount":60,"date":"2026-11-30","label":"Transport"}],
               "trip_expenses":[{"amount":500,"paid_by":"Arif"}]}""", ctx,
        )
        assertEquals(ReplyType.FOLLOW_UP, r.type)
        assertTrue(r.entries.isEmpty())
    }

    @Test
    fun `a stray top-level trip name doesn't lose the utterance`() {
        val r = parseReply("""{"type":"draft","trip":"Cox's Bazar","trip_expenses":[{"amount":3500,"note":"Dinner"}]}""", ctx)
        assertEquals(ReplyType.DRAFT, r.type)
        assertEquals(3500, r.tripExpenses.single().amount)
    }
}
