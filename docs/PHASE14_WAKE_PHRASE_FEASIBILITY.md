# Phase 14 — Offline "Hey CashVision" Wake Phrase Feasibility Check

**Decision: Do NOT add an always-on `"Hey CashVision"` wake phrase. Keep the large `Voice Cmd` button.**

Your three rules for Phase 14 were:
1. Works **100% offline** (no `INTERNET` permission, no cloud APIs).
2. **No new permissions beyond `RECORD_AUDIO`** (plus existing `CAMERA`, `VIBRATE`).
3. **No heavy battery use.**

## Why an always-on wake phrase fails those rules on normal Android phones

| Option checked | Offline? | Extra permissions beyond mic? | Battery cost | Practical today? |
|---|---|---|---|---|
| Android `AlwaysOnHotwordDetector` (DSP hardware hotword) | Yes | **Blocked** — requires `@SystemApi` / privileged system permissions (`CAPTURE_AUDIO_HOTWORD`), unavailable to normal apps | Low (hardware DSP) | **No** (only OEM/default system assistants can use it) |
| Continuous `SpeechRecognizer.createOnDeviceSpeechRecognizer()` loop | Only if offline pack exists | No extra manifest permission, **but** fights TalkBack for audio focus and times out/beeps every few seconds | **Heavy** (runs full speech NN on CPU continuously, blocks sleep) | **No** |
| Android 14+ foreground microphone service running custom audio model (`AudioRecord` + TFLite KWS) | Yes (if trained) | **Yes — fails rule #2.** Android 14+ throws `SecurityException` unless `FOREGROUND_SERVICE_MICROPHONE` is declared and the service is started while visible | **Moderate–heavy** (mic + CPU always awake) | **No** (also needs hundreds of recorded `"Hey CashVision"` + noise clips we do not have) |
| Third-party wake-word SDK (e.g., Porcupine) | Depends on licence/key | Usually requires foreground mic service + vendor access key / activation | Moderate–heavy | **No** (breaks zero-cloud/zero-cost rule) |

## What we keep instead (works today, zero extra permissions, zero battery drain)
- Large high-contrast **`Voice Cmd`** buttons on **Scan & Count**, **Pay & Check Change**, and **Read MRP** (all TalkBack-labeled, strictly on-device when supported).
- Full button backup for every action (`Undo`, `Repeat`, `Next Note`, `Reset`, giant keypad, `+10`/`+50`/`+100`, note buttons).
- **Zero** extra background mic services, **zero** new permissions, **zero** background battery drain.

## When to revisit this later
Only if you later approve:
1. Adding `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MICROPHONE` (with a persistent mic notification),
2. Accepting higher battery drain while armed, and
3. Recording real positive (`"Hey CashVision"`) + negative background noise audio clips from multiple speakers to train and honestly test a tiny offline keyword-spotting model.
