package app.saypurse.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** A saved Entry. [label] is the Category (Expense) or Source (Income); [personId] is set for Person Transactions. */
@Entity(tableName = "entries", indices = [Index("date"), Index("personId")])
data class EntryRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** "expense", "income" or "person" */
    val kind: String,
    val amount: Long,
    /** ISO date */
    val date: String,
    val label: String? = null,
    val personId: Long? = null,
    /** "gave" or "received" */
    val direction: String? = null,
    val note: String = "",
    /** The Conversation message whose Draft created this Entry. */
    val messageId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    /** Set on the Entries a Trip created when it was closed; they go away again if it is reopened. */
    val tripId: Long? = null,
)

/** A Trip: a group the Owner keeps the shared spending for. [membersJson] is a JSON list of names, "You" first. */
@Entity(tableName = "trips")
data class TripRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val membersJson: String,
    /** ISO date */
    val startDate: String,
    @ColumnInfo(defaultValue = "0") val closed: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

/** One Trip Expense or Trip Payment. [splitJson] is a JSON list of Member names. */
@Entity(tableName = "trip_expenses", indices = [Index("tripId")])
data class TripExpenseRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val tripId: Long,
    val amount: Long,
    /** ISO date */
    val date: String,
    val note: String = "",
    val payer: String,
    val splitJson: String,
    @ColumnInfo(defaultValue = "0") val payment: Boolean = false,
    val messageId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "people", indices = [Index(value = ["name"], unique = true)])
data class PersonRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
)

/** Another spelling or nickname the Owner confirmed for a Person. [key] is the lowercased alias. */
@Entity(tableName = "aliases", indices = [Index("personId")])
data class AliasRow(
    @PrimaryKey val key: String,
    val alias: String,
    val personId: Long,
)

/** One item on the Owner's Category list (kind "expense") or Source list (kind "income"). */
@Entity(tableName = "labels", primaryKeys = ["kind", "name"])
data class LabelRow(val kind: String, val name: String, val position: Int = 0)

/**
 * One turn of the Conversation.
 * [state] for Owner messages: "pending" (waiting for the network), "review" (heard, waiting for the Owner to
 * check the words before they go to the Agent), "done", "discarded".
 * [state] for Agent messages carrying a Draft: "open", "approved", "discarded", "replaced".
 */
@Entity(tableName = "messages")
data class MessageRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fromOwner: Boolean,
    val text: String,
    /** Agent: "draft", "follow_up", "reply", "error", "limit" (free Gemini requests used up). Owner: "text" or "voice". */
    val type: String,
    val state: String = "done",
    /** JSON list of DraftEntry, for Drafts. For an "error" in state "retry": the id of the Owner message that failed. */
    val draftJson: String? = null,
    /** WAV file of a voice Utterance still waiting to be transcribed. */
    val audioPath: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    /** Voice only: stop at "review" after transcribing, so the Owner can fix the words before sending. */
    @ColumnInfo(defaultValue = "0") val review: Boolean = false,
)

/** A saved Entry with its Person's name, for answers and Corrections. */
data class EntryWithPerson(@Embedded val entry: EntryRow, val personName: String?)

@Dao
interface SaypurseDao {
    @Query(
        "SELECT e.*, p.name AS personName FROM entries e LEFT JOIN people p ON p.id = e.personId " +
            "WHERE e.date BETWEEN :from AND :to",
    )
    suspend fun entriesBetween(from: String, to: String): List<EntryWithPerson>

    @Query(
        "SELECT e.*, p.name AS personName FROM entries e LEFT JOIN people p ON p.id = e.personId " +
            "ORDER BY e.createdAt DESC, e.id DESC LIMIT :n",
    )
    suspend fun recentEntries(n: Int): List<EntryWithPerson>

    @Query(
        "SELECT e.*, p.name AS personName FROM entries e LEFT JOIN people p ON p.id = e.personId " +
            "WHERE e.id IN (:ids)",
    )
    suspend fun entriesByIds(ids: List<Long>): List<EntryWithPerson>

    @Update suspend fun updateEntry(e: EntryRow)

    @Query("DELETE FROM entries WHERE id IN (:ids)")
    suspend fun deleteEntries(ids: List<Long>)

    // ---- Backup and restore ----
    @Query(
        "SELECT e.*, p.name AS personName FROM entries e LEFT JOIN people p ON p.id = e.personId " +
            "WHERE e.date BETWEEN :from AND :to ORDER BY e.date DESC, e.createdAt DESC, e.id DESC",
    )
    fun entriesBetweenFlow(from: String, to: String): Flow<List<EntryWithPerson>>

    @Query("SELECT * FROM entries WHERE id = :id") suspend fun entry(id: Long): EntryRow?

    /** The Owner changed a saved Entry by hand. */
    @Transaction
    suspend fun editEntry(row: EntryRow, personName: String?, labels: List<LabelRow>) {
        insertLabels(labels)
        val pid = personName?.let { findPerson(it)?.id ?: insertPerson(PersonRow(name = it.trim())) }
        updateEntry(row.copy(personId = pid))
    }

    // ---- Trips ----
    @Query("SELECT * FROM trips ORDER BY closed, createdAt DESC") fun trips(): Flow<List<TripRow>>
    @Query("SELECT * FROM trips ORDER BY closed, createdAt DESC") suspend fun tripsNow(): List<TripRow>
    @Query("SELECT * FROM trips WHERE id = :id") suspend fun trip(id: Long): TripRow?
    @Query("SELECT * FROM trip_expenses ORDER BY date, createdAt, id") fun tripExpenses(): Flow<List<TripExpenseRow>>
    @Query("SELECT * FROM trip_expenses WHERE tripId = :tripId ORDER BY date, createdAt, id")
    suspend fun expensesOf(tripId: Long): List<TripExpenseRow>
    @Query("SELECT * FROM trip_expenses ORDER BY id") suspend fun allTripExpenses(): List<TripExpenseRow>
    @Insert suspend fun insertTrip(t: TripRow): Long
    @Insert suspend fun insertTrips(rows: List<TripRow>)
    @Update suspend fun updateTrip(t: TripRow)
    @Insert suspend fun insertTripExpenses(rows: List<TripExpenseRow>)
    @Update suspend fun updateTripExpense(x: TripExpenseRow)
    @Update suspend fun updateTripExpenses(rows: List<TripExpenseRow>)
    @Query("DELETE FROM trip_expenses WHERE id = :id") suspend fun deleteTripExpense(id: Long)
    @Query("DELETE FROM entries WHERE tripId = :tripId") suspend fun deleteTripEntries(tripId: Long)
    @Query("DELETE FROM trip_expenses WHERE tripId = :tripId") suspend fun deleteExpensesOf(tripId: Long)
    @Query("DELETE FROM trips WHERE id = :id") suspend fun deleteTripRow(id: Long)
    @Query("DELETE FROM trips") suspend fun clearTrips()
    @Query("DELETE FROM trip_expenses") suspend fun clearTripExpenses()

    @Transaction
    suspend fun deleteTrip(id: Long) {
        deleteTripEntries(id); deleteExpensesOf(id); deleteTripRow(id)
    }

    /** Saves approved Trip Expenses and marks their Draft approved. */
    @Transaction
    suspend fun saveTripDraft(message: MessageRow, rows: List<TripExpenseRow>) {
        // A second tap finds it already approved and saves nothing.
        if (moveState(message.id, "open", "approved") == 0) return
        insertTripExpenses(rows)
    }

    /** Whether the Owner said or typed anything since [since] (epoch ms), for the daily reminder. */
    @Query("SELECT EXISTS(SELECT 1 FROM messages WHERE fromOwner = 1 AND createdAt >= :since)")
    suspend fun ownerSpokeSince(since: Long): Boolean

    /** Changes a message's state only if it is still [from]; returns 1 when it did. Stops double taps and races. */
    @Query("UPDATE messages SET state = :to WHERE id = :id AND state = :from")
    suspend fun moveState(id: Long, from: String, to: String): Int

    /** Sends reviewed words on, only if they are still waiting for review. */
    @Query("UPDATE messages SET text = :text, state = 'pending', createdAt = :now WHERE id = :id AND state = 'review'")
    suspend fun releaseReview(id: Long, text: String, now: Long): Int

    /** Creates a confirmed Trip and marks its card approved. Returns the new Trip's id. */
    @Transaction
    suspend fun startTrip(message: MessageRow, trip: TripRow, expenses: (tripId: Long) -> List<TripExpenseRow> = { emptyList() }): Long? {
        if (moveState(message.id, "open", "approved") == 0) return null
        val id = insertTrip(trip)
        // What the Owner said was already spent goes in with the Trip, or not at all.
        insertTripExpenses(expenses(id))
        return id
    }

    /** Applies an approved Correction to saved Trip Expenses. A second tap finds it already approved. */
    @Transaction
    suspend fun applyTripCorrection(message: MessageRow, updates: List<TripExpenseRow>, deletes: List<Long>) {
        if (moveState(message.id, "open", "approved") == 0) return
        updateTripExpenses(updates)
        deletes.forEach { deleteTripExpense(it) }
    }

    /**
     * Closes a Trip: the Owner's share becomes Expenses and what the others owe the Owner (or the Owner owes them)
     * goes onto their khata as Person Transactions. All of them carry [TripRow.id] so reopening can take them back.
     */
    @Transaction
    suspend fun closeTrip(trip: TripRow, labels: List<LabelRow>, entries: List<Pair<EntryRow, String?>>) {
        insertLabels(labels)
        deleteTripEntries(trip.id)
        insertEntries(entries.map { (row, personName) ->
            val pid = personName?.let { findPerson(it)?.id ?: insertPerson(PersonRow(name = it.trim())) }
            row.copy(personId = pid, tripId = trip.id)
        })
        updateTrip(trip.copy(closed = true))
    }

    @Query("SELECT * FROM entries WHERE tripId = :tripId") suspend fun entriesOfTrip(tripId: Long): List<EntryRow>

    /** Khata Entries for these People that the Owner added after [after] (epoch ms), not by a Trip. */
    @Query(
        "SELECT e.*, p.name AS personName FROM entries e LEFT JOIN people p ON p.id = e.personId " +
            "WHERE e.personId IN (:personIds) AND e.tripId IS NULL AND e.createdAt > :after ORDER BY e.date, e.createdAt",
    )
    suspend fun laterKhata(personIds: List<Long>, after: Long): List<EntryWithPerson>

    @Query("SELECT COUNT(*) FROM entries WHERE personId = :personId") suspend fun entryCountOf(personId: Long): Int
    @Query("DELETE FROM aliases WHERE personId = :personId") suspend fun deleteAliasesOf(personId: Long)
    @Query("DELETE FROM entries WHERE personId = :personId") suspend fun deleteEntriesOf(personId: Long)

    /** Every Person Transaction with its Person's name, newest first, so Corrections can reach older ones too. */
    @Query(
        "SELECT e.*, p.name AS personName FROM entries e JOIN people p ON p.id = e.personId " +
            "WHERE e.kind = 'person' ORDER BY e.createdAt DESC, e.id DESC",
    )
    suspend fun personEntriesNow(): List<EntryWithPerson>

    /** A Person goes, with every Entry on their khata and every Alias. */
    @Transaction
    suspend fun removePerson(personId: Long) {
        deleteEntriesOf(personId)
        deleteAliasesOf(personId)
        deletePerson(personId)
    }

    /**
     * Takes back what closing a Trip added: its Entries, People who were only there because of it, and
     * ([moved]) khata payments made after closing, which go back into the Trip as Trip Payments instead.
     */
    @Transaction
    suspend fun undoClose(trip: TripRow, moved: List<Pair<Long, TripExpenseRow>>, reopen: Boolean) {
        val people = entriesOfTrip(trip.id).mapNotNull { it.personId }.distinct()
        insertTripExpenses(moved.map { it.second })
        if (moved.isNotEmpty()) deleteEntries(moved.map { it.first })
        deleteTripEntries(trip.id)
        people.forEach { if (entryCountOf(it) == 0) { deleteAliasesOf(it); deletePerson(it) } }
        if (reopen) updateTrip(trip.copy(closed = false))
    }

    @Query("SELECT * FROM entries ORDER BY id") suspend fun allEntries(): List<EntryRow>
    @Query("SELECT * FROM labels") suspend fun allLabels(): List<LabelRow>
    @Query("DELETE FROM entries") suspend fun clearEntries()
    @Query("DELETE FROM people") suspend fun clearPeople()
    @Query("DELETE FROM aliases") suspend fun clearAliases()
    @Query("DELETE FROM labels") suspend fun clearLabels()
    @Query("DELETE FROM messages") suspend fun clearMessages()
    @Query("SELECT audioPath FROM messages WHERE audioPath IS NOT NULL") suspend fun audioPaths(): List<String>
    @Insert suspend fun insertPeople(rows: List<PersonRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAliases(rows: List<AliasRow>)

    /** Restore: everything is replaced in one go, or nothing changes. */
    @Transaction
    suspend fun replaceAll(
        labels: List<LabelRow>, people: List<PersonRow>, aliases: List<AliasRow>, entries: List<EntryRow>,
        trips: List<TripRow>, tripExpenses: List<TripExpenseRow>,
    ) {
        clearEntries(); clearAliases(); clearPeople(); clearLabels(); clearMessages(); clearTripExpenses(); clearTrips()
        insertLabels(labels)
        insertPeople(people)
        insertAliases(aliases)
        insertEntries(entries)
        insertTrips(trips)
        insertTripExpenses(tripExpenses)
    }

    /** Old Conversation goes; Drafts still waiting and Pending Utterances stay. Entries are never touched. */
    @Query("DELETE FROM messages WHERE createdAt < :before AND state NOT IN ('open', 'pending', 'review')")
    suspend fun trimMessages(before: Long): Int

    /** Applies an approved Correction in one go. [updates] pairs each changed row with its Person's name. */
    @Transaction
    suspend fun applyCorrection(message: MessageRow, labels: List<LabelRow>, updates: List<Pair<EntryRow, String?>>, deletes: List<Long>) {
        insertLabels(labels)
        updates.forEach { (row, personName) ->
            val pid = personName?.let { findPerson(it)?.id ?: insertPerson(PersonRow(name = it.trim())) }
            updateEntry(row.copy(personId = pid))
        }
        if (deletes.isNotEmpty()) deleteEntries(deletes)
        update(message.copy(state = "approved"))
    }

    @Query("SELECT * FROM messages ORDER BY createdAt, id")
    fun messages(): Flow<List<MessageRow>>

    @Query("SELECT * FROM messages ORDER BY createdAt DESC, id DESC LIMIT :n")
    suspend fun lastMessages(n: Int): List<MessageRow>

    @Query("SELECT * FROM messages WHERE fromOwner = 1 AND state = 'pending' ORDER BY createdAt, id")
    suspend fun pending(): List<MessageRow>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun message(id: Long): MessageRow?

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun deleteMessage(id: Long): Int

    @Insert suspend fun insert(m: MessageRow): Long
    @Update suspend fun update(m: MessageRow)

    @Query("UPDATE messages SET state = 'replaced' WHERE type IN (:types) AND state = 'open'")
    suspend fun replaceOpen(types: List<String>)

    @Query("SELECT * FROM labels WHERE kind = :kind ORDER BY position, name")
    fun labels(kind: String): Flow<List<LabelRow>>

    @Query("SELECT * FROM labels WHERE kind = :kind ORDER BY position, name")
    suspend fun labelsNow(kind: String): List<LabelRow>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertLabels(rows: List<LabelRow>)

    @Query("SELECT * FROM people ORDER BY name")
    suspend fun people(): List<PersonRow>

    @Query("SELECT * FROM people WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun personByName(name: String): PersonRow?

    @Insert suspend fun insertPerson(p: PersonRow): Long

    @Query("SELECT * FROM people ORDER BY name")
    fun peopleFlow(): Flow<List<PersonRow>>

    @Query("SELECT * FROM people WHERE id = :id")
    suspend fun person(id: Long): PersonRow?

    @Query("SELECT * FROM aliases")
    suspend fun aliases(): List<AliasRow>

    @Query("SELECT * FROM aliases")
    fun aliasesFlow(): Flow<List<AliasRow>>

    @Query("SELECT * FROM aliases WHERE `key` = :key")
    suspend fun alias(key: String): AliasRow?

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAlias(a: AliasRow)

    @Query("SELECT * FROM entries WHERE kind = 'person'")
    fun personEntries(): Flow<List<EntryRow>>

    @Query("UPDATE entries SET personId = :into WHERE personId = :from")
    suspend fun moveEntries(from: Long, into: Long)

    @Query("UPDATE aliases SET personId = :into WHERE personId = :from")
    suspend fun moveAliases(from: Long, into: Long)

    @Query("DELETE FROM people WHERE id = :id")
    suspend fun deletePerson(id: Long)

    @Query("UPDATE people SET name = :name WHERE id = :id")
    suspend fun setPersonName(id: Long, name: String)

    /** Finds a Person by saved name or confirmed Alias. */
    suspend fun findPerson(name: String): PersonRow? =
        personByName(name.trim()) ?: alias(name.lowercase().trim())?.let { person(it.personId) }

    /** All of [from]'s Entries and Aliases move to [into]; [from]'s name becomes an Alias of [into]. */
    @Transaction
    suspend fun mergePeople(from: PersonRow, into: PersonRow) {
        moveEntries(from.id, into.id)
        moveAliases(from.id, into.id)
        deletePerson(from.id)
        insertAlias(AliasRow(from.name.lowercase().trim(), from.name, into.id))
    }

    /** The old name stays as an Alias, so the Agent still recognises it. */
    @Transaction
    suspend fun renamePerson(p: PersonRow, newName: String) {
        setPersonName(p.id, newName.trim())
        insertAlias(AliasRow(p.name.lowercase().trim(), p.name, p.id))
    }
    @Insert suspend fun insertEntries(rows: List<EntryRow>)

    @Query("SELECT COUNT(*) FROM entries")
    fun entryCount(): Flow<Int>

    /** Saves an approved Draft in one go: new labels, new People, the Entries, and the Draft's new state. */
    @Transaction
    suspend fun saveDraft(message: MessageRow, labels: List<LabelRow>, entries: List<Triple<EntryRow, String?, String?>>) {
        insertLabels(labels)
        val rows = entries.map { (row, personName, heard) ->
            if (personName == null) row else {
                val id = findPerson(personName)?.id ?: insertPerson(PersonRow(name = personName.trim()))
                // The Owner said this unfamiliar name is an existing Person: remember it.
                if (heard != null && !heard.equals(personName, true)) {
                    insertAlias(AliasRow(heard.lowercase().trim(), heard.trim(), id))
                }
                row.copy(personId = id)
            }
        }
        insertEntries(rows)
        update(message.copy(state = "approved"))
    }
}

@Database(
    entities = [
        EntryRow::class, PersonRow::class, LabelRow::class, MessageRow::class, AliasRow::class,
        TripRow::class, TripExpenseRow::class,
    ],
    version = 3,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
)
abstract class SaypurseDb : RoomDatabase() {
    abstract fun dao(): SaypurseDao

    companion object {
        fun open(context: Context): SaypurseDb =
            // File keeps its old name so existing installs keep their data.
            Room.databaseBuilder(context, SaypurseDb::class.java, "kori.db").build()
    }
}
