# Kori

Kori (কড়ি, the cowrie shells once used as money in Bengal) is a personal, voice-first money keeper for one person on one Android phone. You tell it in Bangla or English what happened with your money, and it records it; later you ask it what happened.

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

### Capture

**Utterance**:
One thing the owner says or types to the agent. One Utterance may produce several Entries.
_Avoid_: Message, command, input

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
An Utterance that changes or removes existing Entries ("that rickshaw was 60, not 40"). It produces a Draft like any other change.
_Avoid_: Edit, update, undo

**Follow-up**:
A short question the Agent asks back when an Utterance is missing something it needs, such as the amount.
_Avoid_: Clarification, prompt, error

### The agent

**Owner**:
The one person whose money Kori keeps. There are no other users.
_Avoid_: User, account holder

**Agent**:
The AI side of Kori that turns Utterances into Drafts, answers Questions and asks Follow-ups. It runs on the Owner's own API key.
_Avoid_: Bot, assistant, AI model

**Conversation**:
The single running thread between the Owner and the Agent, and Kori's home screen. Entries, not the Conversation, are the record of truth.
_Avoid_: Chat, feed, timeline

**Quick Capture**:
Speaking an Utterance from the home-screen widget or Quick Settings tile and approving its Draft without opening the full app.
_Avoid_: Widget mode, shortcut

**Backup**:
A single file holding all of the Owner's Entries, People, Categories and Sources, from which Kori can be fully restored.
_Avoid_: Export (that is a Statement), sync, snapshot
