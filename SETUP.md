# Setup and starting prompts

## What you need
- A computer, a Google account and an Android phone with a USB cable
- Android Studio (from developer.android.com/studio)
- Google Antigravity (from antigravity.google)
- Google Colab (in the browser) for training

## Setup
1. Install Android Studio and finish its setup wizard, which installs the Android SDK.
2. Create a new project: Empty Activity (Compose), name CashVision, minimum SDK 26. Run the blank app once.
3. On the phone, turn on Developer options and USB debugging. Connect it and run the app on it.
4. Install Antigravity, sign in and open the CashVision project folder.
5. Copy PRD.md and AGENTS.md into the top of that folder.
6. In Antigravity, use Planning mode and keep review of commands turned on.
7. Save a copy of the project (Git) after each phase works.

## Prompts: paste one at a time

**Prompt 0**
> Read PRD.md and AGENTS.md. Do not write code. List anything unclear or risky, then give a phase-wise plan.

**Prompt 1: model**
> Phase 1. Write a Google Colab notebook that trains the model in PRD section 7, tests it on unseen notes, shows a confusion matrix and exports cashvision.tflite and labels.txt. Tell me the exact photo folder layout.

**Prompt 2: recognition**
> Phase 2. Add a CameraX screen that runs cashvision.tflite with LiteRT and shows and speaks the note value, or "Scan again". Use TextToSpeech only as a temporary placeholder for recorded clips.

**Prompt 3: counting**
> Phase 3. Build F2, F3 and F4. Add unit tests, including two notes of the same value in a row.

**Prompt 4: payments**
> Phase 4. Build F5, F6 and F7 with unit tests for correct, short and extra change.

**Prompt 5: accessibility**
> Phase 5. Build F8 and F9. List every audio clip I must record, with its file name.

**Prompt 6: testing**
> Phase 6. Check the app against every row in PRD section 3 and report what passes, fails or is untested.

**When something breaks**
> This happened: [what you did]. I expected: [result]. I got: [result or error]. Find the cause, explain it simply, then propose a fix before changing code.

## Your jobs (Antigravity cannot do these)
- Download the datasets and take your own photos
- Run the training in Colab and copy the model files into the app
- Record the English and Kannada clips
- Test offline voice in flight mode, then test with blind users

## Start today
1. Do setup steps 1-6.
2. Run Prompt 0.
3. Take photos of each note, both sides, in different light.
