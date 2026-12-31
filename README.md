# CashVision AI

**Offline Indian Currency Assistant for Blind & Low-Vision Users**

CashVision helps blind and low-vision users count Indian Rupee notes (`₹10`, `₹20`, `₹50`, `₹100`, `₹200`, `₹500`), track their wallet balance, pay bills and check returned change, read printed MRP labels, and review transaction history — **100% offline** with **zero internet permission** and **no cloud APIs**.

> **Demo version — verify amounts yourself.** CashVision **can misread notes** (especially newer greenish-yellow `₹20` notes in warm light) and **does NOT detect fake notes**.

---

## Install on Android (Signed Release APK)

1. Open the **[Releases](../../releases)** page and download `app-release.apk` from **`v1.0-demo`**.
2. On your Android phone (Android 8.0 / API 26 or newer), tap the downloaded APK.
3. If prompted, enable **Allow from this source** (*Install unknown apps*), then tap **Install**.
4. Open **CashVision** and grant **Camera** (for scanning notes/MRP) and optional **Microphone** (only for offline voice commands).
5. **Verify privacy:** go to *Settings → Apps → CashVision → Permissions*. Only **Camera** and **Microphone** appear — **zero Internet permission**.

*(Note: If an older debug build is already installed, Android requires uninstalling it first before installing the release-signed APK, which clears the old debug app's saved wallet balance and history.)*

---

## Key Features

- **Count Notes (One at a Time):** CameraX + LiteRT (`cashvision.tflite`, 8 classes: `10`, `20`, `50`, `100`, `200`, `500`, `other`, `empty`) using a yellow centered guide box (`0.72` normal / `0.58` closer toggle) to ignore clutter. Below the `0.90` confidence threshold, it never guesses — it says **"Scan again"** with a double-buzz warning. Auto-resets when the note is removed (plus a quiet **Next Note (Backup)** button).
- **Spoken & Felt First:** Distinct vibration patterns + spoken prompts (`1 short buzz` = note counted, `2 light taps` = Ready, `3 rising pulses` = exact paid, `2 strong 220 ms buzzes` = warning / `"Scan again"`). High-contrast colors help low-vision users and sighted helpers only.
- **My Wallet ("I'm going out"):** Offline Room SQLite storage persists your balance across restarts, with manual quick-adjust and two-step reset.
- **Pay & Check Change:** Giant keypad or offline voice (`"Pay 150"`), always read back and confirmed manually. Tracks running totals, balance still needed, `₹1`/`₹5` coins separately, and warns **short** / **extra** before updating your wallet.
- **Read MRP & Check Price:** Bundled offline ML Kit Latin OCR (`com.google.mlkit:text-recognition:16.0.1`). Confirms detected MRP manually, warns if asked price is higher, and says **"I can't read the price."** on unclear or curved labels.
- **Transaction History & Privacy:** Offline Room v2 history (clear-history preserves wallet balance), **Earphone Mode** (mutes cash amounts on loudspeaker when unplugged), optional **4-digit offline PIN lock**, Torch toggle, glare/blocked-lens alerts, and 30%/15% battery alerts.
- **Offline Voice Commands:** Tap **Voice** or press **Volume Up/Down** on Count Notes, Payment, or MRP screens. Immediately stops app speech, plays a short beep/vibration, and listens strictly on-device (`SpeechRecognizer.createOnDeviceSpeechRecognizer`). Large buttons always work if an offline language pack is missing.

---

## Tested Results (`v1.0-demo`)

- **Automated unit tests:** `testDebugUnitTest` — **45 / 45 passed** (`0` failures, `0` errors).
- **Static checks & release build:** `lintDebug`, `lintVitalRelease`, and `assembleRelease` succeeded (`74.86 MB` APK, APK Signature Scheme v2).
- **Permissions audit** (`aapt2 dump badging` & on-phone `dumpsys package`): **only** `CAMERA`, `VIBRATE`, `RECORD_AUDIO`, and `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. **Zero `INTERNET`**, **zero `ACCESS_NETWORK_STATE`**, non-debuggable, `allowBackup="false"`.
- **Real phone test (Samsung Galaxy A15, Android 17 / SDK 37, `0` crashes):**
  - Cold launch: `379–746 ms`.
  - Live note counting (`10–21 ms/frame`): auto-reset worked on every note (`500 → 200 → 20 → 50 → 100 → 200 → other rejected → 50 → 20 = Rs 1140`, plus `200 → 50 → 100 = Rs 1490`).
  - Offline `en-IN` voice: recognized `"pay to ₹50"` → `50` and `"pay 150"` → `150` with zero internet permission. *(One transient `ERROR_11` occurred once before succeeding on retry.)*
  - Payment flow: bill confirm, short-change warning, and offline wallet updates (`Rs 1490 → 1240 → 1040`).
  - Offline MRP OCR: read `MRP Rs. 25.00` cleanly across `4/4` captures on a flat notebook; safely rejected a curved protein tub with `"I can't read the price."`.
- **Public test split (`2,287` images, `0.90` threshold):**
  - `0.72` yellow-box crop: `2,063` correct, `52` wrong (`19` note→note), `172` `"Scan again"` (`94.32%` raw / `97.54%` accepted).
  - `1.00` full square: `2,216` correct, `8` wrong (`5` note→note), `63` `"Scan again"` (`98.38%` raw / `99.64%` accepted).

---

## Known Limitations

- **Can misread notes:** Real-phone captures of newer greenish-yellow `₹20` notes on a brown desk under warm light were misclassified as `₹10` (`108 / 171` frames) because only `9.8%` of `train/20/` are newer `₹20` notes. Verify amounts yourself.
- **Does NOT detect fake notes:** CashVision estimates denomination only and cannot verify security features or authenticity.
- **No `₹2000` or visual coin detection:** `₹2000` maps to `other` (`"Not supported."`); `₹1`/`₹5` coins are entered manually.
- **Temporary TTS placeholder:** Natural recorded English/Kannada voice clips (`app/src/main/res/raw/`) are not added yet; Android Text-to-Speech is used temporarily.
- **Untested on phone so far:** Live Privacy PIN lock, Earphone Mode plugged/unplugged, populated **Transaction History** visual verification, Kannada offline voice pack, second Android device, and blind-user field tests.
- **Dataset licensing (non-commercial prototype):** The 3 Indian currency datasets are **CC BY 4.0**, but COCO `val2017` includes `344/500` Non-Commercial images and DTD `r1.0.1` is research-only. Replace them before commercial release.
- **Hands-free wake phrase is OFF** by design (system-only hotword APIs, battery/TalkBack conflict). Full details in [docs/KNOWN_LIMITATIONS.md](docs/KNOWN_LIMITATIONS.md).

---

## Tech Stack & Build from Source

Kotlin `2.3.20`, KSP `2.3.16`, AGP `9.0.1`, Gradle `9.1.0`, Compose BOM `2026.03.01`, Navigation 3 `1.0.1`, CameraX `1.6.2`, LiteRT `2.5.0`, Room `2.8.5`, bundled ML Kit Text Recognition `16.0.1`, `minSdk 26`, `compileSdk`/`targetSdk 36`.  
Active model (`app/src/main/assets/cashvision.tflite`): SHA-256 `DE966885249F37561688C15ECB24CA12F720506F2C9C56A87EB79F2F747CB450`.

```powershell
# Set JAVA_HOME (JDK 17) and ANDROID_HOME / ANDROID_SDK_ROOT first
.\gradlew.bat testDebugUnitTest --no-daemon
.\gradlew.bat assembleDebug --no-daemon
.\gradlew.bat lintDebug assembleRelease lintVitalRelease --no-daemon
```

Release signing reads private values from git-ignored `keystore.properties` (see [keystore.properties.example](keystore.properties.example) and [docs/KEYSTORE_GUIDE.md](docs/KEYSTORE_GUIDE.md)). **Never commit `*.jks`, `*.keystore`, or `keystore.properties`.**

---

## Credits & Documentation

- [Credits & Dataset Licences](CREDITS.md) — full citations for all 5 datasets and open-source libraries
- [Datasets & Split Counts](DATASETS.md)
- [Known Limitations](docs/KNOWN_LIMITATIONS.md)
- [User Guide](docs/USER_GUIDE.md)
- [Build Status](STATUS.md) · [Design Decisions](DECISIONS.md)
- [Audio Clips to Record](docs/AUDIO_CLIPS_TO_RECORD.md) · [Retraining Guide](docs/RETRAINING_GUIDE.md)
