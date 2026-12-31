# CashVision AI — Phase 10 PRD Audit Report

Date: 2026-12-27  
Build audited: `app/build/outputs/apk/debug/app-debug.apk` (36,573,926 bytes, ~34.9 MB)  
Automated test results: **26/26 Android JUnit tests PASS**, **3/3 Python dataset-script tests PASS**.

> Every item below separates **code & unit tests** from **real-phone / human testing**. Nothing is marked Pass on a real phone unless it was actually run on a real phone.

## 1. PRD Section 3 — Version 1 Features

| ID | Feature | Code / unit-test status | Real-phone / human status | Honest notes & gaps |
|---|---|---|---|---|
| **F1** | Recognise Rs 10, 20, 50, 100, 200, 500; unsure says "Scan again" | **pass** (`RecognitionPolicyTest`: 4/4; LiteRT `2.5.0` CPU code + `MissingModelClassifier` placeholder) | **untested** | `cashvision.tflite` and `labels.txt` are not copied into `app/src/main/assets/` yet. Must be trained in Colab (Phase 3) and tested on real notes. |
| **F2** | Count notes one at a time; view must be empty before next | **pass** (`NoteCounterTest`: 5/5 including two identical notes in a row and partial-empty rejection) | **untested** | Needs real camera test to tune `requiredNoteFrames = 3` and `requiredEmptyFrames = 3` for `< 2 s/note`. |
| **F3** | Undo, repeat, reset by button and voice | **pass** (`NoteCounterTest` + `NumberClipComposerTest`: 2/2; big backup buttons wired + strictly offline `SpeechRecognizer`) | **untested** | Voice commands only work on Android 12+ phones with downloaded offline English/Kannada packs. Buttons always work. |
| **F4** | Wallet memory ("I'm going out"); saved after every note, survives restart | **pass** (Room `2.8.5` + `WalletNotesCodecTest`: 2/2; saves immediately after every note/undo/reset/payment) | **untested** | Must test force-closing/swiping away the app and restarting the phone to confirm Room data persists. |
| **F5** | Payment: user confirms bill amount; app says change due | **pass** (`PaymentCalculatorTest`: 6/6; giant keypad + confirm button + coin notice) | **untested** | Test on phone with TalkBack and eyes closed. |
| **F6** | Change check: correct, short by X, or extra by X | **pass** (`PaymentCalculatorTest`: exact/short/extra/underpaid/coins all pass) | **untested** | **Known UX follow-up:** `PaymentScreen` currently takes change via large note buttons (`+10/+20/.../+500` + `+Rs 1/+Rs 5` coins); wiring direct camera scanning *inside* PaymentScreen is recommended after the real model is tested in Phase 4. |
| **F7** | Wallet update: `new = old - paid + change received` | **pass** (`PaymentCalculatorTest`: PRD example `500 - 100 + 70 = 470`; short `60 -> 460`; extra `80 -> 480`; negative warning) | **untested** | Requires explicit user confirmation before saving to Room. |
| **F8** | Recorded English & Kannada clips, vibration, large buttons as backup | **pass (plumbing)** (`CashVisionFeedback.kt` plays `res/raw/` clips or clearly marked TTS placeholder; 5 vibration patterns; 104-clip list in `docs/AUDIO_CLIPS_TO_RECORD.md`) | **untested** | `app/src/main/res/raw/` does not exist yet — waiting on user to record English and Kannada clips and test in Flight mode. |
| **F9** | Battery warnings at 30% & 15%; torch in low light | **pass** (`BatteryAlertPolicyTest`: 2/2; `BatteryMonitor` uses `ACTION_BATTERY_CHANGED`; `ImageQualityAnalyzerTest`: 3/3; torch toggle + camera-blocked warning) | **untested** | Test covering the lens, dim room torch toggle, and battery thresholds on a real phone. |

## 2. Privacy & Offline Audit (PRD Section 9)

Verified directly on the compiled APK via `aapt2 dump badging`:
- `minSdkVersion`: `26` (Android 8.0) — **pass**
- `targetSdkVersion`: `36` — **pass**
- `android:allowBackup`: **`false`** (verified in merged manifest) — **pass**
- Permissions in compiled APK:
  - `android.permission.CAMERA` (runtime; only requested on Scan screen)
  - `android.permission.VIBRATE` (normal; F8 vibration)
  - `android.permission.RECORD_AUDIO` (runtime; only requested if user taps `Voice Cmd` and on-device voice is available)
  - `com.cashvision.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` (AndroidX internal signature permission)
- **`android.permission.INTERNET`:** **NONE (pass)**
- **`android.permission.ACCESS_NETWORK_STATE`:** **NONE (pass — stripped from LiteRT 2.5.0 with `tools:node="remove"`)**
- Source scan under `app/src/main/kotlin/`: **0 URLs, 0 network SDK imports (`java.net`, `okhttp`, `retrofit`, `firebase`), 0 claims of `"genuine"` or `"no cheating"`** — **pass**

> **Must double-check on phone (Phase 4):** Confirm LiteRT `2.5.0` CPU inference runs cleanly with zero errors after stripping `ACCESS_NETWORK_STATE`.

## 3. PRD Section 8 — Success Measures

| Target | Status | Notes |
|---|---|---|
| No wrong denomination or missed shortage in test set | **untested** | Waiting for Phase 2 datasets/photos + Phase 3 Colab training & unseen-note evaluation. |
| Under 2 seconds per note | **untested** | Scan screen already measures & prints real `inferenceMs` once model is loaded. |
| Full practice payment by a blind user without sighted help | **untested** | Needs consent-based testing below. |

## 4. Safe Blind-User Testing Checklist (Your Job)

Before testing:
- Get **explicit informed consent** from each tester (explain this is a student/prototype test app, not a verified fake-note detector, and use **practice/own cash**, never real shop risk).
- Put the phone in **Flight mode** to confirm offline behavior.
- Turn on **TalkBack**.
- Do not coach or help unless stuck — write down exactly where they hesitated or failed.

Practice tasks:
1. Open the app, choose English or Kannada, and play **Spoken Tutorial**.
2. Count 5 mixed notes (including **two notes of the same value in a row** and **new Rs 20**).
3. Test **Undo**, **Repeat**, and **Reset** (by button; by voice if phone supports it).
4. Close/swipe away CashVision, reopen it, and check **My Wallet** balance.
5. Run 3 practice payments: **exact change** (e.g. bill 30, paid 100, got 70), **short change** (got 60), and **extra change** (got 80), plus one **coin-needed** bill (e.g. bill 35, paid 50 → check Rs 5 coin notice).
6. Show a Rs 2000 note or random object → confirm it says `"Not a supported note"` or `"Scan again"` (never `"genuine"` or `"fake"`).
7. Cover the camera lens and test low light + torch toggle.
8. Record every real mistake, timing (> 2 s?), or confusing phrase so we can fix it before Phase 11 release.
