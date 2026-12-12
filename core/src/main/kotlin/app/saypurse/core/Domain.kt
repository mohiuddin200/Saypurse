package app.saypurse.core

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

    /** A Write-off: the Owner forgives X of what the Person owes. No money moves. */
    @SerialName("forgave") FORGAVE,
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
    /**
     * From the Agent only: the separate amounts one combined Entry is made of ("rickshaw 10, bus 30, Uber 800").
     * The app adds them up into [amount] so the total is always exact, then clears this.
     */
    val parts: List<Long> = emptyList(),
    /**
     * Set by the app, never the Agent: the name as the Agent heard it, when the Owner said it is an
     * existing Person ([person] then holds that Person's name). Saved as an Alias on approval.
     */
    val heard: String? = null,
    /** Set by the app: the Owner confirmed [person] is someone new. */
    @SerialName("confirmed_new") val confirmedNew: Boolean = false,
)

/** What the Agent decided to do with an Utterance. */
@Serializable
enum class ReplyType {
    /** Proposes Entries for the Owner to approve. */
    @SerialName("draft") DRAFT,

    /** Asks the Owner for something missing, such as the amount. */
    @SerialName("follow_up") FOLLOW_UP,

    /** Just talks: future events, other currencies, things Saypurse can't do yet. */
    @SerialName("reply") REPLY,

    /** Asks to do something other than record Entries: see [Action]. */
    @SerialName("action") ACTION,

    /** A Question: the app looks up the Entries in [Query] and answers from them. */
    @SerialName("query") QUERY,

    /** A Correction: changes or removes saved Entries, see [Change]. Approved like a Draft. */
    @SerialName("correction") CORRECTION,

    /** Starts a Trip, see [TripStart]. The Owner confirms it like a Draft. */
    @SerialName("trip_start") TRIP_START,
}

/** Which saved Entries a Question is about. Empty lists mean "any". Dates are ISO and inclusive. */
@Serializable
data class Query(
    val from: String = "",
    val to: String = "",
    /**
     * A named period the app turns into dates, so the model never does date arithmetic:
     * today, yesterday, this_week, last_week, this_month, last_month, this_year, month:YYYY-MM.
     */
    val period: String? = null,
    val kinds: List<Kind> = emptyList(),
    val labels: List<String> = emptyList(),
    val person: String? = null,
    /** Words to look for in notes, e.g. "rickshaw". */
    val search: String? = null,
)

/** One part of a Correction: the saved Entry [id] becomes [after], or is removed when [after] is null. */
@Serializable
data class Change(val id: Long, val after: DraftEntry? = null)

/**
 * One part of a Correction to a saved Trip Expense or Trip Payment [id]. The Agent sends only what the Owner
 * changed ([delete], or any of [amount], [date], [note], [paidBy], [split], [except]); the app fills in [after],
 * the whole item as it will be (null when deleted), so nothing the Owner didn't mention can change.
 */
@Serializable
data class TripChange(
    val id: Long,
    val delete: Boolean = false,
    val amount: Long? = null,
    val date: String? = null,
    val note: String? = null,
    @SerialName("paid_by") val paidBy: String? = null,
    val split: List<String> = emptyList(),
    val except: List<String> = emptyList(),
    /** Set by the app, never the Agent. */
    val after: TripItem? = null,
)

/** A saved Trip Expense or Trip Payment of an open Trip, as the Agent sees it for Corrections. */
data class SavedTripExpense(val trip: String, val expense: TripExpense)

/** A saved Entry, as the Agent sees it when the Owner asks to correct something. */
@Serializable
data class SavedEntry(val id: Long, val entry: DraftEntry)

/** Something the Owner asked for that isn't an Entry. */
@Serializable
data class Action(
    /** "show_person", "merge_people", "rename_person", "use_trip" or "show_trip" */
    val op: String,
    /** The Person to show, the one to merge away, or the one to rename; or the Trip ("none" for use_trip = no Trip). */
    val person: String,
    /** For merge: the Person to keep. For rename: the new name. */
    val into: String? = null,
)

@Serializable
data class AgentReply(
    val type: ReplyType,
    /** Short text shown in the Conversation, in the Owner's language. */
    val message: String = "",
    val entries: List<DraftEntry> = emptyList(),
    /** True when this Draft replaces the Draft that was still open (a spoken fix). */
    @SerialName("replaces_open_draft") val replacesOpenDraft: Boolean = false,
    val action: Action? = null,
    val query: Query? = null,
    val changes: List<Change> = emptyList(),
    val trip: TripStart? = null,
    /** Trip Expenses and Trip Payments; a Draft may hold these, [entries], or both. */
    @SerialName("trip_expenses") val tripExpenses: List<TripItem> = emptyList(),
    /** Corrections to saved Trip Expenses; part of a Correction, alongside or instead of [changes]. */
    @SerialName("trip_changes") val tripChanges: List<TripChange> = emptyList(),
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
    /** Other spellings the Owner confirmed, by Person name. */
    val aliases: Map<String, List<String>> = emptyMap(),
    val recentTurns: List<Turn> = emptyList(),
    /** The Draft still waiting for approval, if any. */
    val openDraft: List<DraftEntry>? = null,
    /** The most recently saved Entries, newest first, so Corrections can point at them. */
    val savedEntries: List<SavedEntry> = emptyList(),
    /** Trips still open. [TripInfo.members] are the others, not the Owner. */
    val trips: List<TripInfo> = emptyList(),
    /** The Trip new spending goes to, or null when the Owner is just keeping their own. */
    val activeTrip: String? = null,
    /** Trip Expenses waiting for approval, if any, so a spoken fix replaces them instead of adding more. */
    val openTripDraft: List<TripItem>? = null,
    /** A Trip waiting to be started, if any. */
    val openTripStart: TripStart? = null,
    /** What is already saved on the open Trips, newest first, so Corrections can point at it. */
    val savedTripExpenses: List<SavedTripExpense> = emptyList(),
)

val STARTER_CATEGORIES = listOf(
    "Food", "Groceries", "Transport", "Rent", "Education", "Mobile & Internet",
    "Health", "Shopping", "Bills", "Family", "Gifts", "Other",
)

val STARTER_SOURCES = listOf("Family", "Tuition", "Salary", "Freelance", "Gift", "Other")
