package app.kori.data

import android.content.Context
import androidx.room.Dao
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

@Dao
interface KoriDao {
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
    @Insert suspend fun insertEntries(rows: List<EntryRow>)

    @Query("SELECT COUNT(*) FROM entries")
    fun entryCount(): Flow<Int>

    /** Saves an approved Draft in one go: new labels, new People, the Entries, and the Draft's new state. */
    @Transaction
    suspend fun saveDraft(message: MessageRow, labels: List<LabelRow>, entries: List<Pair<EntryRow, String?>>) {
        insertLabels(labels)
        val rows = entries.map { (row, personName) ->
            if (personName == null) row else {
                val id = personByName(personName)?.id ?: insertPerson(PersonRow(name = personName))
                row.copy(personId = id)
            }
        }
        insertEntries(rows)
        update(message.copy(state = "approved"))
    }
}

@Database(entities = [EntryRow::class, PersonRow::class, LabelRow::class, MessageRow::class], version = 1)
abstract class KoriDb : RoomDatabase() {
    abstract fun dao(): KoriDao

    companion object {
        fun open(context: Context): KoriDb =
            Room.databaseBuilder(context, KoriDb::class.java, "kori.db").build()
    }
}
