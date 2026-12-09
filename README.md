<div align="center">

<img src="docs/screenshots/icon.png" width="96" alt="Saypurse icon" />

# Saypurse

**Talk to your money. In Bangla or English.**

Say *"রিকশা ভাড়া ৬০ টাকা, চা ২০"* or *"Rafi ke 500 taka dilam"*, and Saypurse files it.<br/>
Later, ask *"how much did I spend this month?"* and it tells you.

[![Download APK](https://img.shields.io/github/v/release/mohiuddin200/Saypurse?label=Download%20APK&logo=android&color=0f9d8a)](https://github.com/mohiuddin200/Saypurse/releases/latest)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3ddc84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7f52ff?logo=kotlin&logoColor=white)
![License: MIT](https://img.shields.io/badge/License-MIT-blue)
![No server](https://img.shields.io/badge/Data-stays%20on%20your%20phone-success)

</div>

<p align="center">
  <img src="docs/screenshots/conversation.png" width="24%" alt="The Conversation: speak and approve" />
  <img src="docs/screenshots/months.png" width="24%" alt="Months: where the money went" />
  <img src="docs/screenshots/people.png" width="24%" alt="People: who owes whom" />
  <img src="docs/screenshots/trip.png" width="24%" alt="A Trip with friends, split equally" />
</p>

---

## Why Saypurse?

Most money apps make you fill in a form: amount, category, date, account, note. So you stop using them after a week.

Saypurse is a **voice-first money keeper**. You talk to it the way you'd tell a friend, in **Bangla, English or a mix of both**, and an AI agent turns what you said into tidy records. You check them and tap ✓. That's it.

It was built for everyday life in Bangladesh: rickshaw fares, bazar, tuition money, lending a friend 500 taka, and the eternal *"who paid for what"* on a trip to Cox's Bazar.

- 🗣️ **Speak naturally.** *"আজকে বাজারে চাল 200 তেল 180"* becomes two Grocery expenses.
- 🔒 **Your data never leaves your phone.** No account, no server, no cloud database.
- 💸 **Free to run.** Bring a free Google Gemini key. That's all you need.
- ✅ **Nothing is saved behind your back.** Every change is shown as a card you approve first.

## Features

### 🎙️ Talk, check, tap ✓
The home screen is a single **Conversation**. Hold the mic, say what happened, and Saypurse shows a **Draft** card with what it understood. Approve it, fix a field, or just say the fix out loud (*"no, it was 60"*). One sentence can hold several entries, and dates like *"yesterday"* or *"last Friday"* just work. Someone talking to you mid-recording? Tap **Mute**; the timer pauses and nothing is heard until you unmute.

### ❓ Ask questions about your money
*"What did I spend this week?"*, *"How much does Rafi owe me?"*, *"কত টাকা খরচ হলো এই মাসে?"* You get one clear sentence, a category breakdown, and the list of entries behind it. The numbers are added up by the app from your database, not guessed by the AI.

### ✏️ Corrections by voice
*"That rickshaw was 60, not 40"* or *"delete the last one"* creates a Correction card. You see exactly what changes before anything is touched.

### 👥 People and running balances (khata)
Lend and borrow with friends and family. Saypurse keeps a running **Balance** per person, learns nicknames (*"Rafi bhai"*, *"রাফি"*), and can forgive a debt as a **Write-off**. Every Balance reads plainly as *"Rafi has to pay you"* or *"You have to pay Rafi"*. Long-press a person to delete them along with their khata. Share a clean **Statement** image of everything since you were last settled, straight to WhatsApp or Messenger.

### 🏖️ Trips with friends
Going somewhere as a group? Start a **Trip**, then just say who paid for what. Saypurse splits every expense equally (*"everyone except Tania"* works too), works out the **fewest payments to settle up**, and makes a **Trip Image** to share with the group. Your friends don't need the app. When you close the Trip, your share becomes an expense and anything still owed moves to your People.

### 📅 Months
A calm view of each month: what came in, what went out, and where it went, by category.

### ⚡ Quick Capture
A **home-screen widget** and a **Quick Settings tile** let you record *"rickshaw 40"* from a locked phone in about three seconds, without opening the app. The widget resizes: one cell is a mic button, a row is a "Tell Saypurse" bar, and two rows can also show this month's spending (only if you turn that on in Settings). Tapping it slides up a sheet whose mic swells, shakes and glows with your voice, so you can see it hearing you; Cancel throws the recording away at once. Quick Capture can only *add*, so with the totals left off nothing can be read without unlocking.

### 🔔 Gentle reminder
Forget to note things? Turn on the **Gentle reminder** in Settings and pick a time (9 PM by default). On days you haven't told Saypurse anything, you get one notification; tap it and Quick Capture opens, ready to listen. On days you already did, it stays silent. It never shows amounts, so it's safe on a lock screen.

### 🛡️ Private and safe
- 🔐 Optional **fingerprint / PIN lock**.
- 🔑 API keys are **encrypted with the Android Keystore**.
- 💾 **Daily backup to your own Google Drive** (a hidden folder only Saypurse can see), plus a weekly backup file in `Downloads/Saypurse`. Restore everything on a new phone in one tap.
- 📴 **Works offline.** No internet? Your words are kept as *Pending* and handled when you're back online.
- 🧹 **Clear conversation** to tidy up the chat while keeping every Entry, Person and Trip, or **Delete all data** to start over completely.

## Screenshots

| First launch | Conversation | Months | People |
|:---:|:---:|:---:|:---:|
| <img src="docs/screenshots/setup.png" width="200" /> | <img src="docs/screenshots/conversation.png" width="200" /> | <img src="docs/screenshots/months.png" width="200" /> | <img src="docs/screenshots/people.png" width="200" /> |

| A person's khata | Trips | A Trip | Settings |
|:---:|:---:|:---:|:---:|
| <img src="docs/screenshots/person.png" width="200" /> | <img src="docs/screenshots/trips.png" width="200" /> | <img src="docs/screenshots/trip.png" width="200" /> | <img src="docs/screenshots/settings.png" width="200" /> |

<sub>All screenshots use made-up demo data.</sub>

## Install

### 1. Download the app
1. On your Android phone (Android 8.0 or newer), open the **[latest release](https://github.com/mohiuddin200/Saypurse/releases/latest)**.
2. Download **`Saypurse.apk`**.
3. Open it. If Android asks, allow **"Install unknown apps"** for your browser or Files app, then tap **Install**.

> Saypurse isn't on the Play Store yet. Android warns about any app installed from outside the store; that's expected. The full source code is right here if you want to check it or build it yourself.

### 2. Get your free AI key (about one minute)
On first launch, Saypurse walks you through it in a few short screens: what a key is, a **Get my free key** button that opens the exact page where it's made, then a **Paste** screen. Only the Gemini key is needed to start; DeepSeek and Groq can be added later in **Settings**.

| Key | Needed? | What it does | Cost | Where to get it |
|---|---|---|---|---|
| **Gemini** | ✅ Yes | Hears your voice and understands it | **Free**, with a daily limit | [aistudio.google.com/app/apikey](https://aistudio.google.com/app/apikey) |
| **DeepSeek** | Optional | Understands you, with no daily limit | Very low cost (pay as you go) | [platform.deepseek.com/api_keys](https://platform.deepseek.com/api_keys) |
| **Groq** | Optional | A free backup for the mic when Gemini is busy | Free | [console.groq.com/keys](https://console.groq.com/keys) |

**Getting the Gemini key:** tap *Get my free key* → sign in with your Google account → tap **Create API key** → **Copy** → come back to Saypurse. It spots the copied key and offers to use it (or tap **Paste**), then checks it with Google before saving.

#### How far does the free plan go?
With only a Gemini key, Saypurse runs on Google's free tier. Each voice note uses two requests (one to hear, one to understand) and a typed message uses one. Google sets the daily limit and changes it from time to time; at the time of writing it's a few hundred requests a day, which is plenty for personal use. If you ever run out, Saypurse shows a friendly card and you can continue the next day, or add a DeepSeek key to remove the limit.

**Accuracy:** on our test set of 69 real sentences in Bangla, English and a mix, free Gemini Flash-Lite and DeepSeek both scored **69/69**.

## How it works

```mermaid
flowchart LR
    A["🎙️ You speak<br/>(Bangla / English)"] --> B["Gemini Flash-Lite<br/>speech → text"]
    B --> C["Review<br/>(3 s to fix a misheard word)"]
    C --> D["AI Agent<br/>Gemini or DeepSeek"]
    D --> E["Draft card"]
    E -->|"You tap ✓"| F[("Room database<br/>on your phone")]
    F --> G["Answers, Months,<br/>People, Trips"]
```

- **The phone is the database.** Everything is stored in SQLite (Room) on your device. There's no backend.
- **The AI only sees what it needs.** Your words go to the AI to be understood. For a question, the agent asks the app for one slice (e.g. *"expenses from 24 to 30 Nov"*) and the app adds up the numbers itself. Your whole history is never sent.
- **The AI proposes; you decide.** The agent can only produce Drafts, Questions, Corrections and Follow-ups. Nothing is written until you approve it.
- **Bring your own key.** Calls go straight from your phone to Google / DeepSeek / Groq with your own key. There's no middleman.

> **Privacy note:** what you say is sent to the AI service you chose so it can be understood, along with a little context: your People's names, your categories and your most recent Entries. On Gemini's **free** tier, Google may use that data to improve its products. Everything you save is stored only on the phone. Full details in the [privacy policy](https://saypurse.mohiuddin.me/privacy).

## Build from source

**You need:** JDK 17 or newer, the Android SDK (platform 36), and an Android phone or emulator.

```bash
git clone https://github.com/mohiuddin200/Saypurse.git
```

```bash
cd Saypurse
```

```bash
./gradlew :app:assembleDebug
```

```bash
adb install app/build/outputs/apk/debug/app-debug.apk
```

**Try it with demo data.** Debug builds include a demo loader that fills the app with made-up spending, people and a trip (this wipes whatever is in the debug app):

```bash
adb shell am start -n app.saypurse.debug/app.saypurse.DemoActivity
```

### Tests

The `core` module is plain Kotlin with no Android dependency, so its unit tests run in seconds:

```bash
./gradlew :core:test
```

There's also a **golden test set**: 69 real sentences in Bangla, English and a mix that go through the real AI agent and are checked for the right entries, people, dates and answers. Put your keys in a `secrets.env` file at the repo root (it's git-ignored):

```
DEEPSEEK_API_KEY=...
GEMINI_API_KEY=...
```

```bash
./gradlew :core:golden
```

```bash
./gradlew :core:golden -Pgemini
```

The first runs against DeepSeek; `-Pgemini` runs the free Gemini mode.

## Project structure

```
Saypurse/
├── core/                  Pure Kotlin: the brain, fully unit-tested
│   ├── Agent.kt           Talks to the AI, builds the prompt, repairs its JSON
│   ├── Speech.kt          Gemini / Groq speech-to-text with fallback
│   ├── Ledger.kt          Balances, Settled points, Write-offs
│   ├── Trip.kt            Equal splits and the fewest payments to settle up
│   ├── Answers.kt         Adds up the numbers for Questions
│   └── Backup.kt          The backup file format
├── app/                   Android app (Jetpack Compose)
│   ├── data/              Room database, repository, settings, backups
│   ├── ui/                Conversation, Months, People, Trips, Settings…
│   └── capture/           Home-screen widget and Quick Settings tile
├── docs/adr/              Architecture decisions
├── CONTEXT.md             The project's vocabulary (Entry, Draft, Balance…)
└── PLAN.md                The original build plan
```

**Tech stack:** Kotlin · Jetpack Compose · Room · OkHttp · kotlinx.serialization · WorkManager · BiometricPrompt · Android Keystore.

**Vocabulary:** the code uses a small set of precise words (Entry, Draft, Utterance, Balance, Settled, Trip…). They're all defined in [CONTEXT.md](CONTEXT.md). Reading it first makes the code much easier to follow.

## Roadmap

- [ ] Play Store release
- [ ] Bangla interface
- [x] Gentle daily reminder
- [ ] Budgets
- [ ] Wallets (Cash, bKash, Bank)
- [ ] Recurring entries (rent, subscriptions)
- [ ] Spoken replies

Have an idea? [Open an issue](https://github.com/mohiuddin200/Saypurse/issues).

## Contributing

Contributions are welcome: bug reports, Bangla phrases the agent gets wrong, translations and code. See [CONTRIBUTING.md](CONTRIBUTING.md).

The most valuable contribution is a **sentence Saypurse misunderstood**. Open an issue with what you said and what you expected; it becomes a new case in the golden test set.

## License

[MIT](LICENSE). Free to use, change and share.

<div align="center">

Made with ❤️ in Bangladesh.<br/>

</div>
