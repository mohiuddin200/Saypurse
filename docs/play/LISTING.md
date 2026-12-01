# Google Play listing

Everything to paste into Play Console for Saypurse (`app.saypurse`). Graphics are in this folder.

## Build

```bash
bash scripts/build-bundle.sh
```

Upload `app/build/outputs/bundle/release/app-release.aab`. Bump `versionCode` in `app/build.gradle.kts` before every upload.

**Signing:** choose *Play App Signing* and upload the existing key (`/data/android/keys/kori-release.jks`) as the upload key, so GitHub APKs and Play builds share a signature. Keep that key backed up: losing it means you can't ship updates.

## Store settings

| Field | Value |
|---|---|
| App name | Saypurse |
| Category | Finance |
| Tags | Budget, Expense tracker, Personal finance |
| Price | Free, no ads, no in-app purchases |
| Privacy policy | https://mohiuddin200.github.io/Saypurse/privacy.html |
| Website | https://github.com/mohiuddin200/Saypurse |
| Contact email | *(required by Play: your developer email)* |

## Short description (80 max)

```
Say what you spent in Bangla or English. Saypurse files it and adds it up.
```

## Full description (4000 max)

```
Talk to your money. Say "rickshaw 60, tea 20" or "Rafi ke 500 taka dilam", and Saypurse turns it into Entries you approve with one tap. Later, ask "how much did I spend this month?" and it tells you.

SPEAK OR TYPE, IN BANGLA OR ENGLISH
• Mix languages freely. Saypurse understands everyday Bangla, English and Banglish.
• Several things in one sentence become several Entries.
• Nothing is saved until you tap Save. Got it wrong? Say "that was 400, not 350".

SEE WHERE IT WENT
• Months: spending by category, month by month.
• People: who owes whom, with a shareable statement.
• Trips: split costs with friends, equally or your way.
• Ask questions in plain words and get the answer, worked out on your phone.

ALWAYS ONE TAP AWAY
• A resizable home-screen widget: a mic button, a "Tell Saypurse" bar, or a card with this month and your latest Entries.
• A Quick Settings tile that works even from the lock screen.

PRIVATE BY DESIGN
• No account, no server. Your Entries, People and Trips live on your phone.
• Optional fingerprint or PIN lock.
• Weekly backups to your Downloads folder, and restore any time.

BRING YOUR OWN AI KEY
Saypurse uses Google Gemini (free, with a daily limit) to hear and understand you, or DeepSeek for unlimited use at very low cost. You add your own key in a minute; the app checks it and talks to the service directly. On Gemini's free tier, Google may use what you send to improve its products.

Free and open source (MIT): github.com/mohiuddin200/Saypurse
```

## Graphics

| Asset | File | Play requirement |
|---|---|---|
| App icon | `icon-512.png` | 512×512 PNG |
| Feature graphic | `feature-graphic.png` | 1024×500 |
| Phone screenshots | `phone-conversation.png`, `phone-months.png`, `phone-people.png`, `phone-trip.png`, `phone-trips.png`, `phone-person.png`, `phone-setup.png`, `phone-settings.png` | 2 to 8, sides at most 2:1 |

The screenshots are the ones in `docs/screenshots`, padded to 2:1 (the originals are 9:20, too tall for Play).

## App content answers

**Data safety**

- Does the app collect or share user data? **Yes.** "Collected" in Play's sense includes data sent off the device to a third party, even when the developer never receives it.
- Is all data encrypted in transit? **Yes** (HTTPS only).
- Can users request deletion? **Yes**: Settings → Delete all data, or uninstall.

| Data type | Collected | Shared | Optional? | Purpose |
|---|---|---|---|---|
| Audio → Voice or sound recordings | Yes | Yes (Google Gemini; Groq if a key is added) | Required for voice; typing works without it | App functionality |
| Financial info → Other financial info (amounts, categories, recent Entries sent as context) | Yes | Yes (Gemini or DeepSeek) | Required | App functionality |
| Personal info → Name (the name you enter, People's names) | Yes | Yes (Gemini or DeepSeek) | Required | App functionality |
| Messages → Other in-app messages (what you type or say) | Yes | Yes (Gemini or DeepSeek) | Required | App functionality |

Processed ephemerally: **No** for Gemini's free tier (Google may keep it), so leave that box unticked.
Not collected: location, contacts, identifiers, device ID, app activity, crash logs, analytics.

**Other declarations**

- Ads: **No ads.**
- Target audience: **18 and over** (a finance app; avoids the Families policy).
- Content rating questionnaire: Finance/utility; no violence, sexual content, gambling or user-to-user communication. Expected rating: Everyone / PEGI 3.
- Financial features declaration: **personal budgeting/expense tracking only**: no loans, banking, payments, crypto or investment.
- Government app: No. News app: No. Health: No.
- Permissions: `RECORD_AUDIO` is used only while the user is telling Saypurse something (foreground, user-initiated).
- App access: no login. Reviewers need an AI key to try voice; give them instructions: "Tap *Get your Gemini key*, create a free key, paste it", or provide a test Gemini key in the *App access* section.
