package app.saypurse

import android.app.Activity
import android.os.Bundle
import android.os.Process
import android.widget.Toast
import app.saypurse.core.Answer
import app.saypurse.core.BackupFile
import app.saypurse.core.Direction
import app.saypurse.core.DraftEntry
import app.saypurse.core.Kind
import app.saypurse.core.Query
import app.saypurse.core.STARTER_CATEGORIES
import app.saypurse.core.STARTER_SOURCES
import app.saypurse.core.SavedEntry
import app.saypurse.core.answer
import app.saypurse.data.SaypurseDb
import app.saypurse.data.MessageRow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Debug builds only. Replaces everything with made-up demo data (a few weeks of spending, three
 * People, an open Trip and a short Conversation), then restarts. Nothing here talks to an AI service.
 *
 *     adb shell am start -n app.saypurse.debug/app.saypurse.DemoActivity
 *
 * Add `--es set english` for an all-English set (English chat, local names and taka amounts), used in the launch video.
 */
class DemoActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as SaypurseApp
        val global = intent.getStringExtra("set") == "english"
        val today = LocalDate.now()
        fun day(ago: Long) = today.minusDays(ago).toString()
        val now = System.currentTimeMillis()

        var id = 0L
        fun entry(kind: String, amount: Long, ago: Long, label: String? = null, person: Long? = null, dir: String? = null, note: String = "") =
            BackupFile.Entry(++id, kind, amount, day(ago), label, person, dir, note, now - ago * 86_400_000L - id)

        val entries = if (global) listOf(
            entry("income", 35000, 27, "Salary", note = "monthly pay"),
            entry("income", 6000, 20, "Freelance", note = "logo design"),
            entry("expense", 12000, 26, "Rent"),
            entry("expense", 1450, 24, "Groceries", note = "weekly bazar"),
            entry("expense", 499, 22, "Mobile & Internet", note = "data pack"),
            entry("expense", 850, 18, "Food", note = "dinner with friends"),
            entry("expense", 650, 15, "Health", note = "medicine"),
            entry("expense", 1800, 12, "Shopping", note = "shirt"),
            entry("expense", 980, 9, "Groceries", note = "fish and vegetables"),
            entry("expense", 180, 6, "Food", note = "coffee and cake"),
            entry("expense", 1200, 4, "Education", note = "books"),
            entry("expense", 350, 2, "Transport", note = "Uber"),
            entry("expense", 250, 0, "Food", note = "lunch"),
            entry("expense", 120, 0, "Food", note = "coffee"),
            entry("person", 2000, 21, person = 1, dir = "gave"),
            entry("person", 800, 10, person = 1, dir = "received"),
            entry("person", 1500, 16, person = 2, dir = "received"),
            entry("person", 700, 7, person = 3, dir = "gave"),
        ) else listOf(
            entry("income", 12000, 27, "Tuition", note = "two students"),
            entry("income", 5000, 20, "Family", note = "from Abbu"),
            entry("expense", 8000, 26, "Rent", note = "mess rent"),
            entry("expense", 1450, 24, "Groceries", note = "rice, oil, eggs"),
            entry("expense", 499, 22, "Mobile & Internet", note = "data pack"),
            entry("expense", 320, 18, "Food", note = "biryani with friends"),
            entry("expense", 650, 15, "Health", note = "medicine"),
            entry("expense", 1200, 12, "Shopping", note = "shirt"),
            entry("expense", 860, 9, "Groceries", note = "vegetables, fish"),
            entry("expense", 260, 6, "Food", note = "tea and snacks"),
            entry("expense", 1100, 4, "Education", note = "books"),
            entry("expense", 180, 2, "Transport", note = "rickshaw"),
            entry("expense", 120, 1, "Food", note = "lunch"),
            entry("expense", 60, 0, "Transport", note = "rickshaw"),
            entry("expense", 20, 0, "Food", note = "tea"),
            entry("person", 2000, 21, person = 1, dir = "gave"),
            entry("person", 800, 10, person = 1, dir = "received"),
            entry("person", 1500, 16, person = 2, dir = "received"),
            entry("person", 500, 7, person = 3, dir = "gave"),
        )
        val names = listOf("Rafi", "Tania", "Sabbir")
        val members = listOf("You") + names
        fun tx(n: Long, amount: Long, ago: Long, note: String, payer: String, split: List<String> = members, payment: Boolean = false) =
            BackupFile.TripExpense(n, amount, day(ago), note, payer, split, payment, now - ago * 86_400_000L + n)
        val trip = if (global) BackupFile.Trip(
            1, "Cox's Bazar", members, day(5), closed = false, createdAt = now - 5 * 86_400_000L,
            expenses = listOf(
                tx(1, 4800, 5, "Bus tickets", "You"),
                tx(2, 9000, 5, "Hotel, 2 nights", "Rafi"),
                tx(3, 3200, 4, "Seafood dinner", "Tania"),
                tx(4, 900, 4, "Beach bikes", "Sabbir", listOf("You", "Rafi", "Sabbir")),
                tx(5, 1300, 3, "Breakfast and tea", "You"),
                tx(6, 1000, 3, "Tania paid me back", "Tania", listOf("You"), payment = true),
            ),
        ) else BackupFile.Trip(
            1, "Cox's Bazar", members, day(5), closed = false, createdAt = now - 5 * 86_400_000L,
            expenses = listOf(
                tx(1, 4800, 5, "Bus tickets", "You"),
                tx(2, 6000, 5, "Hotel, 2 nights", "Rafi"),
                tx(3, 2200, 4, "Seafood dinner", "Tania"),
                tx(4, 900, 4, "Beach bikes", "Sabbir", listOf("You", "Rafi", "Sabbir")),
                tx(5, 1300, 3, "Breakfast and tea", "You"),
                tx(6, 1000, 3, "Tania paid me back", "Tania", listOf("You"), payment = true),
            ),
        )
        val backup = BackupFile(
            exportedAt = LocalDateTime.now().toString(), owner = "Arif",
            categories = STARTER_CATEGORIES, sources = STARTER_SOURCES,
            people = names.mapIndexed { i, n -> BackupFile.Person(i + 1L, n) },
            aliases = if (global) emptyList() else listOf(BackupFile.Alias("রাফি", 1)),
            entries = entries, trips = listOf(trip),
        )

        val json = Json { encodeDefaults = true }
        val drafts = ListSerializer(DraftEntry.serializer())
        val saved = entries.map { e ->
            SavedEntry(e.id, DraftEntry(Kind.valueOf(e.kind.uppercase()), e.amount, e.date, e.label, note = e.note))
        }
        val month: Answer = answer(Query(from = today.withDayOfMonth(1).toString(), to = today.toString(), period = "this_month", kinds = listOf(Kind.EXPENSE)), saved, bangla = false)
        val t = now - 600_000L

        runBlocking {
            app.repo.settings.apply {
                ownerName = "Arif"
                geminiKey = "demo-key"
                appLock = false
                activeTripId = 0
            }
            app.backups.restore(backup)
            val dao = SaypurseDb.open(this@DemoActivity).dao()
            val (said, first, second) = if (global) Triple("Lunch 250, coffee 120", DraftEntry(Kind.EXPENSE, 250, day(0), "Food", note = "lunch"), DraftEntry(Kind.EXPENSE, 120, day(0), "Food", note = "coffee"))
                else Triple("রিকশা ভাড়া ৬০ টাকা, চা ২০", DraftEntry(Kind.EXPENSE, 60, day(0), "Transport", note = "rickshaw"), DraftEntry(Kind.EXPENSE, 20, day(0), "Food", note = "tea"))
            dao.insert(MessageRow(fromOwner = true, text = said, type = "voice", createdAt = t))
            dao.insert(
                MessageRow(
                    fromOwner = false, text = "Two expenses.", type = "draft", state = "approved", createdAt = t + 1,
                    draftJson = json.encodeToString(drafts, listOf(first, second)),
                ),
            )
            dao.insert(MessageRow(fromOwner = true, text = "How much did I spend this month?", type = "text", createdAt = t + 2))
            dao.insert(
                MessageRow(
                    fromOwner = false, text = month.sentence, type = "answer", createdAt = t + 3,
                    draftJson = json.encodeToString(Answer.serializer(), month),
                ),
            )
            val friend = names[0]
            val lent = 500L
            dao.insert(MessageRow(fromOwner = true, text = if (global) "I lent Rafi 500" else "Rafi ke 500 taka dilam", type = "voice", createdAt = t + 4))
            dao.insert(
                MessageRow(
                    fromOwner = false, text = "You gave $friend $lent.", type = "draft", state = "open", createdAt = t + 5,
                    draftJson = json.encodeToString(drafts, listOf(
                        DraftEntry(Kind.PERSON, lent, day(0), person = friend, direction = Direction.GAVE),
                    )),
                ),
            )
        }
        Toast.makeText(this, "Demo data loaded", Toast.LENGTH_SHORT).show()
        Thread.sleep(1500) // Settings are written in the background; let them reach the disk before the restart.
        finishAffinity()
        Process.killProcess(Process.myPid())
    }
}
