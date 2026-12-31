# Known Limitations & Honest Notes

This document lists every real limitation of CashVision v1.0 as tested for the demo. Nothing here is hidden or smoothed over.

## 1. Currency Recognition Model (`cashvision.tflite`)
- **Active model kept unchanged** (`SHA-256: DE966885249F37561688C15ECB24CA12F720506F2C9C56A87EB79F2F747CB450`), trained on public Indian banknote datasets plus curated COCO `val2017` (`other`) and DTD (`empty`).
- **New greenish-yellow `₹20` misread in warm light:** Real-phone diagnostic captures of a new greenish-yellow `₹20` note on a brown desk under warm indoor lighting were misclassified as `₹10` (`>= 90%` confidence) in `108` of `171` note frames (`16` read correctly as `₹20`, `47` rejected as low confidence). Cause: only `9.8%` of `train/20/` are new greenish-yellow `₹20` notes (`~144` likely new vs `~1,185` old red-orange in the training split — see [DATASETS.md](../DATASETS.md)). **Do not rely on CashVision alone for new `₹20` notes without retraining on more real phone photos.**
- **Public test split numbers (2,287 unchanged test images, `0.90` threshold):**
  - Default `0.72` yellow-box crop: `2,063` correct, `52` wrong (`19` note→note), `172` `"Scan again"` (`94.32%` raw, `97.54%` accepted).
  - Full `1.00` square: `2,216` correct, `8` wrong (`5` note→note), `63` `"Scan again"` (`98.38%` raw, `99.64%` accepted).
  - Known test-split confusions include some `₹200` backs vs `₹10` (`6` at `0.72`, `3` at `1.00`), `₹50` vs `₹100` (`5` at `0.72`, `0` at `1.00`), and `other` vs `empty` (`12` at `0.72`, `2` at `1.00`).
- **Same-note diversity in public datasets:** Mendeley `8ckhkssyn3/1` contains multiple shots of the same physical notes, so real-world accuracy on brand-new notes in varied lighting can be lower than public test-split numbers.
- **No `₹2000` denomination support:** `₹2000` notes are mapped to `other` (`"Not supported."`).
- **No visual coin detection:** Coins (`₹1`–`₹9`) are not recognized by the camera model. Users can enter `₹1` and `₹5` coins manually in **Pay & Check Change** and are reminded to check coins separately.
- **Fake-note detection is not included:** CashVision estimates note value only; it cannot verify security features or authenticity.
- **Not a medical or legal guarantee:** Always keep a backup check for important payments.

## 2. Audio, Voice & Languages
- **Temporary TTS placeholder:** Natural recorded English and Kannada audio clips are not yet placed in `app/src/main/res/raw/` (see [AUDIO_CLIPS_TO_RECORD.md](AUDIO_CLIPS_TO_RECORD.md)). The app uses Android's built-in Text-to-Speech as a clearly marked placeholder.
- **Offline voice commands depend on the phone:** Strictly on-device `SpeechRecognizer` requires Android 12+ and an installed offline language pack (especially Kannada `kn-IN`). When unavailable or when recognition fails, the app displays the logged diagnostic reason and the large buttons always work.
- **Always-on `"Hey CashVision"` wake phrase is OFF:** Dropped by design after feasibility review ([PHASE14_WAKE_PHRASE_FEASIBILITY.md](PHASE14_WAKE_PHRASE_FEASIBILITY.md)) — system hotword APIs are unavailable to third-party apps, continuous microphone listening hurts battery and TalkBack, and requires extra background permissions. Use the large **Voice** button or a **Volume Up/Down** button instead.

## 3. Printed MRP Reading (Phase 12)
- Uses bundled offline ML Kit Latin Text Recognition (`74.86 MB` signed release APK; `INTERNET` permission stripped).
- Small, curved, glossy, folded, or dim printed labels can fail or return `"I can't read the price."`. Move closer, use **Torch ON**, and always confirm the detected MRP manually.
- End-to-end live phone OCR verified offline (with `INTERNET` stripped) on the Galaxy A15 release build: read a flat notebook label (`MRP Rs. 25.00`) consistently across `4/4` shots, and safely rejected a curved protein tub (`MRRE ... 1349-00`) with `"I can't read the price."` instead of guessing.

## 4. Deferred Features & Testing Gaps
- **Flip counting (Phases 15–16):** Deferred because no labelled flip-counting videos exist yet.
- **Blind-user field testing:** Real-world testing with blind/low-vision users and on a second Android device has not been completed yet.
- **Dataset licensing limits (non-commercial prototype):** While the 3 Indian currency datasets are **CC BY 4.0**, **COCO `val2017`** includes `344/500` Non-Commercial (NC) images and **DTD `r1.0.1`** is released for **research purposes only**. Replace COCO NC and DTD images before any commercial release.
