# All data on the phone; the Agent uses the Owner's own DeepSeek key

Saypurse has no server and no user accounts. Entries live only in a database on the Owner's phone, and the Agent calls the DeepSeek API directly with a key the Owner pastes into Settings. This keeps the app free to run and private by default, at the cost of no sync between devices and no recovery if the phone is lost without a backup.

## Consequences

- When the Owner asks a Question, the Agent asks the app for only the Entries it needs (for example "Expenses from 24 to 30 Nov") and the app sends that slice. The whole history is never sent.
- Names and amounts in Utterances and in those slices do reach DeepSeek's servers.
- Backups are the Owner's responsibility, so Saypurse must make exporting a backup file easy.

## Considered options

- **Neon (hosted Postgres).** Rejected: its credentials cannot be kept secret inside an Android app, so it would need a server in between, plus real sign-in.
- **Convex.** Rejected for now: it would need real sign-in and puts the history on a free tier Saypurse does not control. It is the first choice if Saypurse ever needs a second device or a web view.
- A weekly Backup file shared to Google Drive covers losing the phone at no cost.
