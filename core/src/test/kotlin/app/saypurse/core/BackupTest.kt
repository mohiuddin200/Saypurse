package app.saypurse.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BackupTest {
    private val good = BackupFile(
        exportedAt = "2026-11-30T14:00:00", owner = "Mohiuddin",
        categories = listOf("Food", "Transport"), sources = listOf("Tuition"),
        people = listOf(BackupFile.Person(1, "Rafi")),
        aliases = listOf(BackupFile.Alias("Rafiq", 1)),
        entries = listOf(
            BackupFile.Entry(10, "expense", 40, "2026-11-29", "Transport", createdAt = 1),
            BackupFile.Entry(11, "person", 500, "2026-11-30", personId = 1, direction = "gave", createdAt = 2),
        ),
    )

    @Test
    fun `round trip keeps everything`() {
        assertEquals(good, decodeBackup(encodeBackup(good)).getOrThrow())
    }

    @Test
    fun `summary counts entries and people`() {
        assertEquals("2 entries, 1 people from 30 Nov 2026", good.summary())
    }

    @Test
    fun `rejects files that are not Saypurse backups`() {
        assertEquals("This isn't a Saypurse backup file.", decodeBackup("""{"hello":1}""").exceptionOrNull()?.message)
        assertEquals("This isn't a Saypurse backup file.", decodeBackup(encodeBackup(good.copy(app = "other"))).exceptionOrNull()?.message)
    }

    @Test
    fun `still reads backups made before the rename`() {
        val old = good.copy(app = "kori")
        assertEquals(old, decodeBackup(encodeBackup(old)).getOrThrow())
    }

    @Test
    fun `rejects broken links and newer versions`() {
        val orphan = good.copy(entries = good.entries + BackupFile.Entry(12, "person", 5, "2026-11-30", personId = 9, direction = "gave", createdAt = 3))
        assertTrue(decodeBackup(encodeBackup(orphan)).exceptionOrNull()!!.message!!.contains("missing person"))
        assertTrue(decodeBackup(encodeBackup(good.copy(version = 3))).exceptionOrNull()!!.message!!.contains("newer Saypurse"))
    }
}
