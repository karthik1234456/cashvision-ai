# Decisions (Phase 0 defaults)

These are the simple, beginner-friendly defaults used for CashVision Version 1 so we can keep moving. Tell me anytime if you want to change one.

| # | Topic | Decision (in simple words) | Why |
|---|---|---|---|
| 1 | Old vs. new rupee notes | Support both old and new series if they are in the training datasets and photos. If an old note is not recognised, say "Scan again" — never guess. | Real cash in India mixes both series. |
| 2 | Rs 2000 and non-note objects ("other") | Say "Not a supported note" (never say "fake" or "genuine"). | Rs 2000 is treated as "other" per PRD. Saying "fake" would violate the PRD. |
| 3 | Coins in change | Track notes (Rs 10, 20, 50, 100, 200, 500) automatically. When change includes Rs 1–9, say "Check Rs X in coins separately." | Version 1 does not detect coins. |
| 4 | Short or extra change | Always ask the user to confirm before updating the wallet. Add the **actual** change received: `new = old - paid + actual_received`. | Stops wrong wallet totals if change is short (e.g., Rs 500 - 100 + 60 = 460, not 470). |
| 5 | Manual wallet edit & negative balance | Allow manually setting or resetting the starting wallet balance, and warn clearly before a payment drops the balance below Rs 0. | Users may forget to scan a note before leaving home. |
| 6 | Entering the bill amount | Large high-contrast keypad + quick `+10`, `+50`, `+100` buttons + spoken readback before Confirm. Optional offline voice where supported. | Works offline on every Android phone, even without voice support. |
| 7 | Frame counting rule | Start with `3` matching frames in a row (`>= 0.90` confidence) to accept a note, and `3` matching `"empty"` frames to unlock the next note. Tune on your real phone later. | Balances speed (< 2 seconds per note) with safety against guessing. |
| 8 | Language & temporary voice | Big English / Kannada selector on first use and in Settings. Use Android TextToSpeech **only as a clearly marked placeholder** until you record real clips in Phase 8. | Lets you test screens right away while keeping final clips offline and natural. |
| 9 | Android Auto Backup (privacy) | Set `android:allowBackup="false"` in `AndroidManifest.xml`. | Keeps wallet data strictly on the phone (no copy to Google Drive). |
| 10 | Test phone | Unknown for now — assume Android 8.0+ (`minSdk = 26`), where on-device Kannada speech recognition may NOT exist. | Buttons + TalkBack always work even without voice commands. |
| 11 | Navigation library | Keep Navigation 3 (`1.0.1`) from the starter project template. | Avoids changing tools unnecessarily (AGENTS.md rule). |
| 12 | Datasets & photos folder | Keep downloaded Mendeley datasets and your own photos **outside** Git, in `c:\projects\cashvision_data\`. | Keeps the Git repo and APK small and clean. |

## Permissions & tools note
- **Agreed tools kept unchanged:** AGP `9.0.1`, Gradle `9.1.0`, Kotlin `2.3.20`, Compose BOM `2026.03.01`, Navigation 3 `1.0.1`, `compileSdk = 36`, `targetSdk = 36`, `minSdk = 26`.
- **Libraries added in Phase 1:** CameraX `1.6.2`, LiteRT `2.5.0`, Room `2.8.5` with KSP `2.3.16`.
- **Permissions used in V1:** `CAMERA` (Phase 4, asked only when scanning), `VIBRATE` (Phase 8, normal permission), `RECORD_AUDIO` (Phase 8, asked only if the user turns on voice commands). **NO `INTERNET` permission. NO `ACCESS_NETWORK_STATE` (stripped from LiteRT's merged manifest with `tools:node="remove"` — verify on phone in Phase 4). NO cloud APIs. ZERO cost.**
- **Money math:** Stored as whole rupees (`Int` / `Long`) in plain Kotlin — no decimal rounding bugs.

## Version 1.5 decisions (added after V1)
| # | Topic | Decision (in simple words) | Why |
|---|---|---|---|
| 13 | Phase 14 `"Hey CashVision"` wake phrase | **Dropped — keep the large `Voice Cmd` button.** | Hardware hotword (`AlwaysOnHotwordDetector`) is system-only; continuous listening on Android 14+ needs `FOREGROUND_SERVICE_MICROPHONE`, drains battery heavily, conflicts with TalkBack, and has no recorded wake-word audio dataset. See `docs/PHASE14_WAKE_PHRASE_FEASIBILITY.md`. |
| 14 | Phases 15–16 flip counting | **Deferred until video data exists.** | No sideways flip-counting videos have been recorded or labelled yet. |
| 15 | Bundled ML Kit OCR (`INTERNET` permission) | **Stripped `INTERNET` via `tools:node="remove"` in `AndroidManifest.xml`.** | `com.google.mlkit:text-recognition:16.0.1` bundles its model offline but tries to merge `INTERNET` for telemetry; removing it keeps CashVision strictly offline (verify OCR on phone). |
