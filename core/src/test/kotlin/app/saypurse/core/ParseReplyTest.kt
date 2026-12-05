package app.saypurse.core

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ParseReplyTest {
    private val ctx = AgentContext(
        today = LocalDate.of(2026, 11, 30), ownerName = "",
        categories = STARTER_CATEGORIES, sources = STARTER_SOURCES, people = listOf("Rafi"),
    )

    @Test
    fun `matches labels to the Owner's list ignoring case`() {
        val r = parseReply(
            """{"type":"draft","entries":[{"kind":"expense","amount":40,"date":"2026-11-30","label":"transport"}]}""", ctx,
        )
        assertEquals("Transport", r.entries.single().label)
        assertEquals(false, r.entries.single().newLabel)
    }

    @Test
    fun `a combined Entry's amount is the exact sum of its parts`() {
        // The model wrote a wrong total; the parts win.
        val r = parseReply(
            """{"type":"draft","entries":[{"kind":"expense","parts":[10,20,30,800,50,10,20,35],"amount":965,
                "date":"2026-11-30","label":"Transport","note":"home to university and back"}]}""", ctx,
        )
        assertEquals(975, r.entries.single().amount)
        assertTrue(r.entries.single().parts.isEmpty())
    }

    @Test
    fun `marks unknown labels as new`() {
        val r = parseReply(
            """{"type":"draft","entries":[{"kind":"expense","amount":40,"date":"2026-11-30","label":"Snacks"}]}""", ctx,
        )
        assertTrue(r.entries.single().newLabel)
    }

    @Test
    fun `drops person entries without a name and falls back to a follow-up`() {
        val r = parseReply(
            """{"type":"draft","message":"","entries":[{"kind":"person","amount":500,"date":"2026-11-30","direction":"gave"}]}""", ctx,
        )
        assertEquals(ReplyType.FOLLOW_UP, r.type)
        assertTrue(r.entries.isEmpty())
    }

    @Test
    fun `bad dates become today and zero amounts are dropped`() {
        val r = parseReply(
            """{"type":"draft","entries":[
                {"kind":"expense","amount":40,"date":"yesterday","label":"Food"},
                {"kind":"expense","amount":0,"date":"2026-11-30","label":"Food"}]}""", ctx,
        )
        assertEquals(listOf("2026-11-30"), r.entries.map { it.date })
    }

    @Test
    fun `garbage becomes a polite reply`() {
        assertEquals(ReplyType.REPLY, parseReply("not json", ctx).type)
    }

    @Test
    fun `confirmed aliases and capitalisation map to the saved name`() {
        val c = ctx.copy(people = listOf("Rafi"), aliases = mapOf("Rafi" to listOf("Rafiq")))
        val r = parseReply(
            """{"type":"draft","entries":[
                {"kind":"person","amount":700,"date":"2026-11-30","person":"Rafiq","direction":"gave"},
                {"kind":"person","amount":100,"date":"2026-11-30","person":"rafi","direction":"received"}]}""", c,
        )
        assertEquals(listOf("Rafi", "Rafi"), r.entries.map { it.person })
    }

    @Test
    fun `actions without what they need become a plain reply`() {
        val r = parseReply("""{"type":"action","message":"","action":{"op":"merge_people","person":"Rafiul"}}""", ctx)
        assertEquals(ReplyType.REPLY, r.type)
    }

    @Test
    fun `a query with a named period and null dates is understood`() {
        val r = parseReply(
            """{"type":"query","query":{"period":"last_week","from":null,"to":null,"kinds":["expense"],"person":null}}""", ctx,
        )
        assertEquals(ReplyType.QUERY, r.type)
        assertEquals("2026-11-21", r.query!!.from)
        assertEquals("2026-11-27", r.query!!.to)
    }

    private val withRafi = ctx.copy(
        savedEntries = listOf(
            SavedEntry(7, DraftEntry(Kind.PERSON, 500, "2026-11-20", person = "Rafi", direction = Direction.GAVE)),
        ),
    )

    @Test
    fun `a correction to a Person's Entry keeps them on the khata`() {
        val r = parseReply(
            """{"type":"correction","message":"Change Rafi's 500 to 600?","changes":[{"id":7,"after":
                {"kind":"person","amount":600,"date":"2026-11-20","person":"rafi","direction":"gave"}}]}""", withRafi,
        )
        assertEquals(ReplyType.CORRECTION, r.type)
        val after = r.changes.single().after!!
        assertEquals(600, after.amount)
        assertEquals("Rafi", after.person)
    }

    @Test
    fun `changes sent as a plain reply still become a correction`() {
        val r = parseReply(
            """{"type":"reply","message":"Updated Rafi's amount","changes":[{"id":7,"after":
                {"kind":"person","amount":600,"date":"2026-11-20","person":"Rafi","direction":"gave"}}]}""", withRafi,
        )
        assertEquals(ReplyType.CORRECTION, r.type)
        assertEquals(7, r.changes.single().id)
    }
}
