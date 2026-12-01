package app.saypurse.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate

/**
 * A Backup: everything needed to restore the Owner's Entries, People, Categories and Sources.
 * It deliberately holds no API keys and no Conversation.
 */
@Serializable
data class BackupFile(
    val app: String = "saypurse",
    val version: Int = VERSION,
    /** ISO date-time */
    val exportedAt: String,
    val owner: String,
    val categories: List<String>,
    val sources: List<String>,
    val people: List<Person>,
    val aliases: List<Alias>,
    val entries: List<Entry>,
    /** Added in version 2; older backups have none. */
    val trips: List<Trip> = emptyList(),
) {
    @Serializable
    data class Person(val id: Long, val name: String)

    @Serializable
    data class Alias(val alias: String, val personId: Long)

    @Serializable
    data class Entry(
        val id: Long,
        /** expense, income or person */
        val kind: String,
        val amount: Long,
        val date: String,
        val label: String? = null,
        val personId: Long? = null,
        /** gave, received or forgave */
        val direction: String? = null,
        val note: String = "",
        val createdAt: Long,
        /** Set on the Entries a closed Trip created. */
        val tripId: Long? = null,
    )

    @Serializable
    data class Trip(
        val id: Long,
        val name: String,
        /** Including "You" for the Owner. */
        val members: List<String>,
        val startDate: String,
        val closed: Boolean,
        val createdAt: Long,
        val expenses: List<TripExpense>,
    )

    @Serializable
    data class TripExpense(
        val id: Long,
        val amount: Long,
        val date: String,
        val note: String = "",
        val payer: String,
        val split: List<String>,
        val payment: Boolean = false,
        val createdAt: Long,
    )

    companion object {
        const val VERSION = 2
    }
}

private val backupJson = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

fun encodeBackup(b: BackupFile): String = backupJson.encodeToString(BackupFile.serializer(), b)

/** Reads a Backup and checks it hangs together. Returns the problem in plain words on failure. */
fun decodeBackup(text: String): Result<BackupFile> = runCatching {
    val b = try {
        backupJson.decodeFromString(BackupFile.serializer(), text)
    } catch (e: Exception) {
        error("This isn't a Saypurse backup file.")
    }
    check(b.app == "saypurse" || b.app == "kori") { "This isn't a Saypurse backup file." } // "kori": backups made before the rename
    check(b.version <= BackupFile.VERSION) { "This backup is from a newer Saypurse. Update the app first." }
    val personIds = b.people.map { it.id }.toSet()
    check(personIds.size == b.people.size) { "The backup lists the same person twice." }
    check(b.people.map { it.name.lowercase() }.toSet().size == b.people.size) { "The backup has two people with the same name." }
    b.aliases.forEach { check(it.personId in personIds) { "An alias points at a missing person." } }
    check(b.entries.map { it.id }.toSet().size == b.entries.size) { "The backup lists the same entry twice." }
    b.entries.forEach { e ->
        check(e.kind in setOf("expense", "income", "person")) { "Entry ${e.id} has an unknown kind." }
        check(e.amount > 0) { "Entry ${e.id} has no amount." }
        check(runCatching { LocalDate.parse(e.date) }.isSuccess) { "Entry ${e.id} has a bad date." }
        if (e.kind == "person") {
            check(e.personId in personIds) { "Entry ${e.id} points at a missing person." }
            check(e.direction in setOf("gave", "received", "forgave")) { "Entry ${e.id} has no direction." }
        }
    }
    check(b.trips.map { it.id }.toSet().size == b.trips.size) { "The backup lists the same trip twice." }
    b.trips.forEach { t ->
        check(t.name.isNotBlank() && t.members.isNotEmpty() && t.members.none { it.isBlank() }) { "Trip ${t.id} is missing its name or people." }
        check(runCatching { LocalDate.parse(t.startDate) }.isSuccess) { "Trip ${t.name} has a bad date." }
        t.expenses.forEach { x ->
            check(x.amount > 0 && x.split.isNotEmpty() && x.payer.isNotBlank()) { "A trip expense in ${t.name} is broken." }
            check(runCatching { LocalDate.parse(x.date) }.isSuccess) { "A trip expense in ${t.name} has a bad date." }
        }
    }
    b
}

/** One line for the restore question: "142 entries, 6 people, from 30 Nov 2026". */
fun BackupFile.summary(): String {
    val day = runCatching { LocalDate.parse(exportedAt.take(10)) }.getOrNull()
    val from = day?.let { " from ${it.dayOfMonth} ${it.month.name.lowercase().replaceFirstChar(Char::uppercase).take(3)} ${it.year}" } ?: ""
    return "${entries.size} entries, ${people.size} people$from"
}
