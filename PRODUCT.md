# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

The marketing site (`site/`, served at saypurse.mohiuddin.me) is `web`.

## Stack

App: Kotlin + Jetpack Compose, Room, Glance widget. Marketing site: plain static HTML/CSS in `site/`, deployed on Vercel (personal scope), no build step.

## Users

People in Bangladesh (and Bangla speakers abroad) who want to track daily spending, money lent to friends, and shared trip costs, but never keep up with typing into an expense app. They speak in a mix of Bangla, English and Banglish ("Rafi ke 500 taka dilam", "রিকশা ভাড়া ৬০ টাকা, চা ২০").

## Product Purpose

Saypurse turns a spoken or typed sentence into money Entries the owner approves with one tap, then answers questions about their money in plain words. Success: tracking costs less effort than forgetting.

## Positioning

Voice-first and bilingual: speaking Bangla/English is the input, not a bolt-on. No server, no account: the phone is the database, and the user brings their own AI key (free Gemini tier or cheap DeepSeek). Open source (MIT).

## Operating Context

Captured in the moment: a rickshaw ride, a tea stall, splitting a bill. Entry points are the app's Talk screen, a resizable home-screen widget, and a Quick Settings tile that works from the lock screen. Currency is taka (৳).

## Capabilities and Constraints

- Talk screen: speak or type; several items in one sentence become several Entries; corrections by voice ("that was 400, not 350").
- Months (spending by category), People (who owes whom, shareable statements), Trips (equal splits, "everyone except X", fewest payments to settle up, shareable Trip Image).
- Questions answered with totals computed on the phone.
- Categories and Sources are the agent's job: it starts from a built-in list and proposes a new one in a Draft only when nothing fits. There is no manual editor.
- Optional gentle daily reminder: one pop-up notification at a chosen time, only on days nothing was said; opens Quick Capture; never shows amounts.
- Optional fingerprint/PIN lock; weekly backups to Downloads; restore; delete all data.
- Requires the user's own Gemini key (free, daily limit) or DeepSeek key; Groq optional backup for speech.
- Android 8.0+. Package `app.saypurse`. Not yet on Google Play: distributed as an APK on GitHub releases.

## Brand Commitments

- Name: Saypurse. Tagline in README: "Talk to your money. In Bangla or English."
- Icon: teal purse (#33D1B8) with dark wave bars (#062923) on near-black (#0B0C0E). Accent text teal #0B7F6F (light) / #33D1B8 (dark).
- Domain language: Entry, People, Trips, Months, Owner, Draft.
- Maker: Mohiuddin (mohiuddin.me, github.com/mohiuddin200). The site credits him in a one-line footer maker link (avatar + "Made by Mohiuddin in Bangladesh"); the app stays the star.

## Evidence on Hand

- Screenshots: `docs/screenshots/*.png` (1080×2400; conversation, months, people, person, trip, trips, setup, settings).
- Accuracy claim from README: on a test set of 69 real sentences in Bangla, English and a mix, free Gemini Flash-Lite and DeepSeek both scored 69/69.
- No testimonials, user counts, ratings or press exist. Do not invent them.

## Product Principles

1. Speaking is faster than typing; never make the user fill a form.
2. The AI proposes, the owner decides: nothing saved without approval.
3. The phone is the database; say plainly what leaves it.
4. Bangla is first-class, not a translation.

## Marketing Site Direction

The owner chose the category standard for saypurse.mohiuddin.me: a clean, calm app landing page, at the craft level of Things (Cultured Code): airy, big real screenshots, quiet confidence. Execute it straight, without irony or smuggled quirk.
