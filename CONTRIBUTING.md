# Contributing to Saypurse

Thanks for helping! Saypurse is small and focused, so a short note before you start saves everyone time.

## Reporting a misunderstood sentence

This is the most useful thing you can send. Open an issue with:

- **What you said**, exactly as you said it (Bangla script, Banglish or English).
- **What Saypurse did.**
- **What you expected** (amount, category, person, date).

Good cases become new lines in `core/src/test/resources/golden.jsonl`, the test set every change to the agent must pass.

## Reporting a bug

Include your Android version, phone model, the Saypurse version (from the release you installed), and the steps to make it happen. **Never paste your API keys** into an issue, and blur names and amounts in screenshots if they're real.

## Working on the code

1. Read [CONTEXT.md](CONTEXT.md) first. The code uses its words (Entry, Draft, Utterance, Balance, Trip…) on purpose; please use them too.
2. Logic goes in `core/` (plain Kotlin, unit-tested); `app/` is the Android side.
3. Before opening a pull request:

   ```bash
   ./gradlew :core:test :app:assembleDebug
   ```

   If you changed the agent's instructions, also run the golden set (`./gradlew :core:golden`; see the README for keys).
4. Keep pull requests to one change, with a short description of *why*.

## Ground rules

- **The phone is the database.** No servers, analytics or trackers.
- **The AI proposes, the person decides.** Nothing is saved without an approval.
- **Taka only.** Other currencies are flagged, never converted.
