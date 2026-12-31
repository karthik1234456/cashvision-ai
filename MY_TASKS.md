# My Tasks (things Antigravity cannot do)

Check off each box once you complete it on your own PC, phone, or browser.

## Setup
- [ ] **Android phone setup:** Turn on Developer options and USB debugging on your Android phone, connect via USB, and check `adb devices` shows your phone.
- [ ] *(Optional)* Install Android Studio from https://developer.android.com/studio and point it to your local Android SDK folder.
- [ ] **Phase 1 check:** Install and open the app on your phone and confirm the home screen opens without crashing.

## Phase 2 & 3 — Data & AI model
- [ ] Download Mendeley dataset **48ympv8jjf/2** (CC BY 4.0) into `c:\projects\cashvision_data\raw\48ympv8jjf_2\`.
- [ ] Download Mendeley dataset **2kfz5yc7pt** (CC BY 4.0) into `c:\projects\cashvision_data\raw\2kfz5yc7pt\`.
- [ ] Download Mendeley dataset **8ckhkssyn3 version 1** (CC BY 4.0) into `c:\projects\cashvision_data\raw\8ckhkssyn3_1\`.
- [ ] Save the exact **author names, dataset titles, and links** from those 3 Mendeley pages so we can put them in `CREDITS.md` (Phase 11).
- [ ] Take your own photos following `docs/PHOTO_COLLECTION_GUIDE.md` — include **new Rs 20**, folded/worn/dim/held-in-fingers notes, **Rs 2000 under `other`**, and varied **`empty`** backgrounds (desk, palm, cloth, dim room). Keep test notes physically separate!
- [ ] Run `scripts/sort_datasets.py` and `scripts/check_dataset.py` (Phase 2) and fix any missing classes, duplicates, or train/test overlap.
- [ ] Upload your checked data zip to Google Drive, run `colab/cashvision_train.ipynb` (Phase 3) in Google Colab, and **review every wrong answer** in the confusion matrix and error gallery.
- [x] Copy `cashvision.tflite` and `labels.txt` into `app/src/main/assets/` and rebuild the app. *(Done — `3,783,872` bytes uncompressed inside `app-debug.apk`.)*

## Phase 4–7 — On-phone testing
- [ ] **Phase 4 check:** Test real Rs 10, 20, 50, 100, 200, 500, Rs 2000, and non-note objects on your phone. Confirm unsure views say "Scan again".
- [ ] **Phase 5 check:** Count mixed notes AND two identical notes in a row (e.g., Rs 100, remove, Rs 100). Test undo, repeat, and reset.
- [ ] **Phase 6 check:** Scan notes, fully close/swipe away the app, reopen it, and confirm the wallet balance is unchanged.
- [ ] **Phase 7 check:** Run practice payments for **exact change**, **short change**, **extra change**, and **coin-needed change** (e.g. Rs 15). Confirm all are reported accurately.

## Phase 8–9 — Audio, offline voice & accessibility
- [ ] Record all **English** and **Kannada** audio clips listed in `docs/AUDIO_CLIPS_TO_RECORD.md` and copy them into `app/src/main/res/raw/`. (Until then, the app uses Android TextToSpeech as a clearly marked placeholder.)
- [ ] **Phase 8 check:** Put your phone in **Flight mode** and test counting, payments, audio clips, vibration, and buttons without internet. Check whether your phone has an offline Kannada speech pack installed (optional).
- [ ] **Phase 9 check:** Turn on **TalkBack**, practice with your eyes closed using the spoken tutorial, test low-light torch toggle, cover the lens to test the camera-blocked warning, and watch battery warnings at 30% and 15%.

## Phase 10 — Real-user testing
- [ ] Recruit blind / low-vision testers **with their consent** and test using **practice payments**. Record honest pass/fail notes and any difficulties.

## Phase 11 — Release signing key
- [ ] Generate your **own private release keystore** using `docs/KEYSTORE_GUIDE.md`. Back it up safely in two places (never commit it to Git or share passwords).
- [ ] Replace the bracketed author/title/DOI placeholders in `CREDITS.md` with the exact details from the 3 Mendeley Data pages (`48ympv8jjf/2`, `2kfz5yc7pt`, `8ckhkssyn3/1`).
- [ ] Create the git-ignored `keystore.properties` file, build the signed release APK (`assembleRelease`), **test it on real notes**, and install it on a **second Android phone** to verify.
