package app.kori.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The three kinds of Entry (see CONTEXT.md). */
@Serializable
enum class Kind {
    @SerialName("expense") EXPENSE,
    @SerialName("income") INCOME,
    @SerialName("person") PERSON,
}

/** Which way money moved in a Person Transaction. */
@Serializable
enum class Direction {
    /** "I gave <Person> X" */
    @SerialName("gave") GAVE,

    /** "<Person> gave me X" */
    @SerialName("received") RECEIVED,
}

/**
 * One Entry the Agent proposes. Amounts are whole Taka.
 * [label] is the Category for an Expense or the Source for an Income.
 */
@Serializable
data class DraftEntry(
    val kind: Kind,
    val amount: Long,
    /** ISO date, e.g. 2026-11-29. */
    val date: String,
    val label: String? = null,
    /** True when [label] is not on the Owner's list yet and needs approval. */
    @SerialName("new_label") val newLabel: Boolean = false,
    val person: String? = null,
    val direction: Direction? = null,
    val note: String = "",
)

/** What the Agent decided to do with an Utterance. */
@Serializable
enum class ReplyType {
    /** Proposes Entries for the Owner to approve. */
    @SerialName("draft") DRAFT,

    /** Asks the Owner for something missing, such as the amount. */
    @SerialName("follow_up") FOLLOW_UP,

    /** Just talks: future events, other currencies, things Kori can't do yet. */
    @SerialName("reply") REPLY,
}

@Serializable
data class AgentReply(
    val type: ReplyType,
    /** Short text shown in the Conversation, in the Owner's language. */
    val message: String = "",
    val entries: List<DraftEntry> = emptyList(),
    /** True when this Draft replaces the Draft that was still open (a spoken fix). */
    @SerialName("replaces_open_draft") val replacesOpenDraft: Boolean = false,
)

/** One earlier turn of the Conversation, given to the Agent as context. */
data class Turn(val fromOwner: Boolean, val text: String)

/** Everything the Agent needs to know about the Owner's world for one Utterance. */
data class AgentContext(
    val today: java.time.LocalDate,
    val ownerName: String,
    val categories: List<String>,
    val sources: List<String>,
    val people: List<String>,
    val recentTurns: List<Turn> = emptyList(),
    /** The Draft still waiting for approval, if any. */
    val openDraft: List<DraftEntry>? = null,
)

val STARTER_CATEGORIES = listOf(
    "Food", "Groceries", "Transport", "Rent", "Education", "Mobile & Internet",
    "Health", "Shopping", "Bills", "Family", "Gifts", "Other",
)

val STARTER_SOURCES = listOf("Family", "Tuition", "Salary", "Freelance", "Gift", "Other")
