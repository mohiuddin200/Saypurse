# Backups go to the Owner's own Google Drive, not to a sync service

Losing the phone shouldn't mean losing the khata, and a weekly file in Downloads disappears with the phone. Saypurse now backs up every day to the Owner's own Google Drive, in the hidden app folder (`drive.appdata`), and offers to restore from it during setup. Android Auto Backup is also on for the database and main settings, but only when Google's backup is end-to-end encrypted.

This keeps [0001](0001-on-device-data-bring-your-own-key.md) intact: there is still no Saypurse server and no Saypurse account. The phone stays the database, and Drive only holds a copy.

## Consequences

- One Backup file on Drive, replaced each day. A freshly set-up phone with no data never uploads, so it can't wipe the real Backup before the Owner restores it.
- Restoring replaces everything, as with a Backup file. There is no merge, so two phones in use at once don't stay in step.
- API keys never leave the phone: Backup files leave them out, and in Auto Backup they are encrypted with a key that never leaves the phone.

## Considered options

- **Google Sheets as the store.** Rejected: no transactions, Owners would edit cells and break the format, the API is slow and rate-limited, and the permission it needs triggers Google's verification review.
- **Live two-way sync between phones.** Rejected for now: it needs conflict rules, deletion markers and stable IDs across phones, which is a backend in all but name. Most Owners use one phone.
