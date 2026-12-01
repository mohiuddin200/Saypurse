# Saypurse — build plan

Saypurse is a voice-first, AI-agent money keeper for one person on one Android phone. You tell it in Bangla or English what happened with your money; it files it. Later you ask it what happened. Terms used here are defined in [CONTEXT.md](CONTEXT.md). The core architecture decision is [ADR 0001](docs/adr/0001-on-device-data-bring-your-own-key.md).

## What Saypurse is, in one screen

The home screen is the **Conversation**: a thread with the Agent and a big mic at the bottom (plus a text box). Everything happens there:

- Say "Rafi ke 500 dilam, rickshaw 40" → a **Draft** card with two Entries → tap ✓.
- Ask "what did I spend this week?" → one sentence, a Category breakdown, tap to see the Entries.
- Say "that rickshaw was 60" → a Correction Draft → tap ✓.
- Ask "show Rafi's khata" → his Balance and history, with a **Share Statement** button.

No dashboard, no tabs, no charts. The widget and Quick Settings tile let you record without opening the app.

## Settled decisions

| Area | Decision |
|---|---|
| Entry kinds | Expense (with Category), Income (with Source), Person Transaction (direction only: I gave / they gave) |
| Lending | Never counts as Expense or Income; Balance per Person; Write-off for forgiven debts |
| Splits | One Utterance → Expense for my share + Person Transaction per other Person |
| Many Entries per Utterance | Yes, approved together on one Draft |
| Saving | Always via a Draft you approve; tap a field or say a fix to change it |
| Categories / Sources | Your own editable lists; Agent may only propose new ones |
| Family money | Income unless you say it's borrowed or will be returned; one-tap type switch on the Draft |
| Currency | Taka only; other currencies flagged |
| People | Unknown names ask "existing or new?"; answers become Aliases; Merge and rename by voice |
| Questions | In v1. Agent asks the app for only the slice it needs; whole history never sent |
| Follow-ups | Agent asks back when something is missing |
| Future events | Not recorded ("I'll pay Rafi tomorrow" is refused politely) |
| Context | Agent sees the last ~10 turns of the Conversation |
| Offline | Utterance saved as Pending, turned into a Draft when back online |
| Data | On the phone only. No server, no accounts, no Convex/Neon |
| Security | Fingerprint/PIN to open the app; Quick Capture works without unlock (add-only) |
| Statement | Since last Settled by default; Balance large at top; your name in the header |
| Backup | Automatic weekly file + "Back up now" to Drive; restore after confirm |
| Conversation history | Last 30 days kept; Entries kept forever |
| AI | Your DeepSeek key; settings for key, model (`deepseek-chat`), base URL (model and URL later fixed in code) |
| Speech | Gemini Flash-Lite, Groq Whisper as fallback (see "Voice input") |
| Min Android | 8.0 (API 26) |

**Not in v1:** budgets, charts/dashboards, recurring entries, reminders (the gentle daily reminder came later), wallets (Cash/bKash/Bank), multiple devices or sync, spoken replies.

## Voice input

DeepSeek's chat models can't hear audio. DeepSeek does now have a separate speech-to-text endpoint (`/v1/tools/asr`), but its 20 supported languages **do not include Bangla**, so it can't be the main option.

Phase 0 result (30 Nov 2026, 20 recordings of the Owner; `scripts/voice_lab.py`, `scripts/amount_check.py`):

| Engine | Amounts right after DeepSeek reads the transcript | Notes |
|---|---|---|
| **Gemini Flash-Lite** | **17/17** (the one "miss" was the checker counting "3 ways") | Writes amounts as digits; sometimes answers in Banglish Latin, which DeepSeek reads fine |
| Groq Whisper large-v3 | 11/17 | English perfect; Bangla amounts become sound-alikes, misses are off by 10× (2000→200, 5000→500) |
| DeepSeek ASR | 5/17 | No Bangla support; writes Bangla in Hindi script |
| Android built-in (Google) | 0 results | Nothing recognised on the Owner's phone |
| Gemini Flash | not measured | Overloaded (503) during the test; free tier only ~20 requests a day anyway |

Saypurse treats speech-to-text as a swappable setting. Default: **Gemini Flash-Lite** (free tier, about 500 requests a day), falling back to **Groq Whisper** if Gemini is down or out of quota, and saving the Utterance as Pending if there is no internet.

Caveat: on Gemini's free tier Google may use the audio to improve its products. The paid tier does not.

## Tech stack

| Part | Choice |
|---|---|
| Language / UI | Kotlin, Jetpack Compose |
| Storage | Room (SQLite on the phone) |
| AI calls | DeepSeek chat API with tool calling (OpenAI-compatible format) |
| Speech | Pluggable: Gemini Flash-Lite (default) / Groq Whisper (fallback) |
| Key storage | Encrypted on the phone (Android Keystore) |
| Lock | BiometricPrompt (fingerprint or device PIN) |
| Widget / tile | Jetpack Glance widget + Quick Settings tile, opening a small capture popup |
| Statement image | Compose view drawn to a bitmap, shared via Android share sheet |
| Backup | WorkManager weekly job + share-sheet export |
| Build | Gradle from the command line; install to your phone over wireless debugging |

## Phases

### Phase 0 — Tooling and voice test
- Install a JDK and the Android SDK command-line tools on `/data` (nothing Android is installed today).
- Build an empty app and install it on your phone over wireless debugging.
- Record ~20 real Utterances (Bangla, English, mixed) and compare Android built-in, Groq Whisper and OpenAI on them.

**Done when:** an APK built here runs on your phone, and we've picked the default speech option from real results.

### Phase 1 — The core loop
- First launch: name → DeepSeek key (tested with one call) → speech language/provider → lock.
- Conversation screen with mic and text box.
- Agent turns an Utterance into a Draft: Expense, Income, Person Transaction, Split, several Entries at once, dates like "yesterday".
- Draft cards: approve, discard, tap to edit, or say a fix.
- Categories and Sources with starter lists.
- Pending Utterances when offline.
- The 50-Utterance test set, runnable from the command line against your key.

**Done when:** you use Saypurse for every spend for a week, and the test set passes.

### Phase 2 — People and Statements
- New-name prompt, Aliases, Merge, rename.
- Balance per Person; Settled point; Write-off.
- Person page reached by asking or tapping.
- Statement image with your name, shared to WhatsApp/Messenger.

**Done when:** you can send Rafi a correct Statement covering several lends and repayments.

### Phase 3 — Questions and Corrections
- Agent tool calls to fetch only the Entries it needs.
- Answer format: sentence → breakdown → expandable list.
- Corrections and deletes by voice, as Drafts.
- Follow-ups when something is missing; ~10 turns of context; future events refused.

**Done when:** "what did I spend this week", "how much does Rafi owe me", "that rickshaw was 60" and "delete the last one" all work in Bangla and English.

### Phase 4 — Quick Capture and lock
- Home-screen widget and Quick Settings tile → small listening popup → Draft → ✓, without opening the app.
- Fingerprint lock on the app; Quick Capture add-only without unlock.

**Done when:** from a locked phone, recording "rickshaw 40" takes about three seconds and nothing can be read without unlocking.

### Phase 5 — Backup and polish
- Weekly automatic Backup; "Back up now" to Drive; restore with confirmation.
- Conversation trimmed to 30 days.
- Deleting a Category moves its Expenses to Other, after showing the count.
- Signed release APK.

**Done when:** you can wipe the app, restore a Backup and see every Entry and Balance again.

## Open items

- Phone: Google Pixel 7a, Android 17. Install over Wireless debugging (`scripts/pair-qr.sh`).
- Phase 0 is done; the default speech option is Gemini Flash-Lite.
