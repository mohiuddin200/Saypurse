package app.kori.data

import android.content.Context
import androidx.room.AutoMigration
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
 * [state] for Owner messages: "pending" (waiting for the network), "done".
 * [state] for Agent messages carrying a Draft: "open", "approved", "discarded", "replaced".
 */
@Entity(tableName = "messages")
data class MessageRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fromOwner: Boolean,
    val text: String,
    /** Agent: "draft", "follow_up", "reply", "error". Owner: "text" or "voice". */
    val type: String,
    val state: String = "done",
    /** JSON list of DraftEntry, for Drafts. */
    val draftJson: String? = null,
    /** WAV file of a voice Utterance still waiting to be transcribed. */
    val audioPath: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

/** A saved Entry with its Person's name, for answers and Corrections. */
data class EntryWithPerson(@Embedded val entry: EntryRow, val personName: String?)

@Dao
interface KoriDao {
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
    @Query("SELECT * FROM entries ORDER BY id") suspend fun allEntries(): List<EntryRow>
    @Query("SELECT * FROM labels") suspend fun allLabels(): List<LabelRow>
    @Query("DELETE FROM entries") suspend fun clearEntries()
    @Query("DELETE FROM people") suspend fun clearPeople()
    @Query("DELETE FROM aliases") suspend fun clearAliases()
    @Query("DELETE FROM labels") suspend fun clearLabels()
    @Query("DELETE FROM messages") suspend fun clearMessages()
    @Insert suspend fun insertPeople(rows: List<PersonRow>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAliases(rows: List<AliasRow>)

    /** Restore: everything is replaced in one go, or nothing changes. */
    @Transaction
    suspend fun replaceAll(labels: List<LabelRow>, people: List<PersonRow>, aliases: List<AliasRow>, entries: List<EntryRow>) {
        clearEntries(); clearAliases(); clearPeople(); clearLabels(); clearMessages()
        insertLabels(labels)
        insertPeople(people)
        insertAliases(aliases)
        insertEntries(entries)
    }

    /** Old Conversation goes; Drafts still waiting and Pending Utterances stay. Entries are never touched. */
    @Query("DELETE FROM messages WHERE createdAt < :before AND state NOT IN ('open', 'pending')")
    suspend fun trimMessages(before: Long): Int

    @Query("SELECT COUNT(*) FROM entries WHERE kind = :kind AND label = :name")
    suspend fun countWithLabel(kind: String, name: String): Int

    /** Deleting a Category or Source moves its Entries to "Other" first. */
    @Transaction
    suspend fun deleteLabelMovingToOther(kind: String, name: String) {
        insertLabels(listOf(LabelRow(kind, "Other", 999)))
        moveLabel(kind, name, "Other")
        deleteLabel(kind, name)
    }

    @Query("UPDATE entries SET label = :to WHERE kind = :kind AND label = :from")
    suspend fun moveLabel(kind: String, from: String, to: String)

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

    @Insert suspend fun insert(m: MessageRow): Long
    @Update suspend fun update(m: MessageRow)

    @Query("UPDATE messages SET state = 'replaced' WHERE type = 'draft' AND state = 'open' AND id != :keep")
    suspend fun replaceOpenDrafts(keep: Long)

    @Query("SELECT * FROM labels WHERE kind = :kind ORDER BY position, name")
    fun labels(kind: String): Flow<List<LabelRow>>

    @Query("SELECT * FROM labels WHERE kind = :kind ORDER BY position, name")
    suspend fun labelsNow(kind: String): List<LabelRow>

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertLabels(rows: List<LabelRow>)

    @Query("DELETE FROM labels WHERE kind = :kind AND name = :name")
    suspend fun deleteLabel(kind: String, name: String)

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
    entities = [EntryRow::class, PersonRow::class, LabelRow::class, MessageRow::class, AliasRow::class],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class KoriDb : RoomDatabase() {
    abstract fun dao(): KoriDao

    companion object {
        fun open(context: Context): KoriDb =
            Room.databaseBuilder(context, KoriDb::class.java, "kori.db").build()
    }
}
