# Saypurse

Saypurse is a personal, voice-first money keeper for one person on one Android phone. You tell it in Bangla or English what happened with your money, and it records it; later you ask it what happened.

## Language

### Records

**Entry**:
One saved record of money moving, with an amount in Taka and a date. Every Entry is exactly one of: Expense, Income, or Person Transaction.
_Avoid_: Transaction (too generic), record, item

**Expense**:
Money spent and gone for good, filed under one Category.
_Avoid_: Spending, cost, purchase

**Income**:
Money received for good, not owed back to anyone, filed under one Source.
_Avoid_: Earning, credit

**Source**:
A label from the Owner's own editable list that groups Income (e.g. Tuition, Allowance). Works like Category.
_Avoid_: Income category, tag

**Category**:
A label from the owner's own editable list that groups Expenses (e.g. Food, Transport). The agent may only propose a new one; the owner approves it.
_Avoid_: Tag, type

**Taka**:
The only currency. Amounts in any other currency are flagged, never converted.
_Avoid_: BDT (in UI text), money unit

### People

**Person**:
Someone the owner exchanges money with and keeps a running Balance against.
_Avoid_: Friend, contact, account

**Person Transaction**:
An Entry with a direction only: either "I gave <Person> X" or "<Person> gave me X". It is never counted as Expense or Income.
_Avoid_: Loan, lent, borrowed, repayment (these are readings of the Balance, not kinds of Entry)

**Balance**:
The running total of all Person Transactions with one Person. Positive means they owe the owner; negative means the owner owes them.
_Avoid_: Debt, due, outstanding

**Alias**:
Another spelling or nickname the Owner has confirmed for a Person ("Rafi bhai", "রাফি"), so the Agent recognises it next time.
_Avoid_: Nickname, synonym

**Settled**:
The moment a Person's Balance last reached zero. A Statement starts from here by default.
_Avoid_: Cleared, paid off, closed

**Statement**:
A shareable image of one Person's Person Transactions since they were last Settled, with the Balance shown prominently.
_Avoid_: Export, report, khata image, receipt

**Write-off**:
A Person Transaction where the Owner forgives what a Person owes, bringing the Balance toward zero. It is shown on the Statement as forgiven and never counts as an Expense.
_Avoid_: Forgiveness, discount, cancel

**Split**:
One spoken event that the owner paid for others too; it becomes an Expense for the owner's share plus a Person Transaction for each other Person's share.
_Avoid_: Shared expense, bill split

### Trips

**Trip**:
A group outing where the Owner keeps the books for everyone (e.g. "Cox's Bazar" with six friends). Spending is split equally; the friends never use Saypurse, they get the Trip Image.
_Avoid_: Group, tour, event, shared ledger

**Member**:
Someone on a Trip, the Owner included. A Member is just a name on that Trip; they become a Person only if something is left to settle when the Trip closes.
_Avoid_: Participant, friend

**Trip Expense**:
Money one Member paid for the Trip, split equally between the Members it was for ("everyone except Tania"). Shares are whole Taka; leftover Taka go one each to the first Members listed, so they always add up.
_Avoid_: Shared expense (that is a Split)

**Trip Payment**:
Money one Member gave another during the Trip ("Tania gave me 1000"). It changes who owes whom but is not spending.
_Avoid_: Repayment, transfer

**Active Trip**:
The Trip new spending goes to while the Owner talks. "Just for me" keeps one Utterance out of it.
_Avoid_: Current trip, trip mode

**Settle up**:
The fewest payments that bring every Member's balance to zero.
_Avoid_: Settlement, reconcile

**Trip Image**:
A shareable image of a Trip: the total, what each Member paid and owes, who pays whom, and every Trip Expense.
_Avoid_: Statement (that is for one Person)

**Closing a Trip**:
The Owner's share becomes an Expense under "Trips", and what each Member still owes the Owner (or the Owner owes them) after Settle up goes on their khata as a Person Transaction. Reopening takes these back out.
_Avoid_: Archive, finish

### Capture

**Utterance**:
One thing the owner says or types to the agent. One Utterance may produce several Entries.
_Avoid_: Message, command, input

**Review**:
What the Owner said, as heard, waiting a moment before it goes to the Agent so a misheard word can be fixed. It sends itself after three seconds unless the Owner touches it.
_Avoid_: Preview, confirm

**Draft**:
The Entries the agent proposes from an Utterance, shown for the owner to approve before anything is saved.
_Avoid_: Preview, pending entry, suggestion

**Pending**:
An Utterance captured while the Agent could not be reached; it becomes a Draft once the Agent is reachable again.
_Avoid_: Queued, offline entry, unsent

**Question**:
An Utterance asking about past Entries ("what did I spend this week?"). It is answered in the Conversation and never changes data.
_Avoid_: Query, report, search

**Correction**:
An Utterance that changes or removes existing Entries ("that rickshaw was 60, not 40") or saved Trip Expenses and Trip Payments of an open Trip ("the hotel was 10000, not 12000"). It produces a Draft like any other change. The new amount replaces the old one; it is never added on top.
_Avoid_: Edit, update, undo

**Follow-up**:
A short question the Agent asks back when an Utterance is missing something it needs, such as the amount.
_Avoid_: Clarification, prompt, error

### The agent

**Owner**:
The one person whose money Saypurse keeps. There are no other users.
_Avoid_: User, account holder

**Agent**:
The AI side of Saypurse that turns Utterances into Drafts, answers Questions and asks Follow-ups. It runs on the Owner's own API key.
_Avoid_: Bot, assistant, AI model

**Conversation**:
The single running thread between the Owner and the Agent, and Saypurse's home screen. Entries, not the Conversation, are the record of truth.
_Avoid_: Chat, feed, timeline

**Quick Capture**:
Speaking an Utterance from the home-screen widget or Quick Settings tile and approving its Draft without opening the full app.
_Avoid_: Widget mode, shortcut

**Backup**:
A single file holding all of the Owner's Entries, People, Categories and Sources, from which Saypurse can be fully restored.
_Avoid_: Export (that is a Statement), sync, snapshot
