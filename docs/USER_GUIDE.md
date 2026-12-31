# CashVision User Guide (Version 1)

CashVision is a simple, **offline** Android assistant that helps blind and visually impaired users count Indian currency notes (Rs 10, 20, 50, 100, 200, 500) and check change using camera, voice, and vibration.

## Privacy
- Works completely offline — **no internet permission** and no cloud uploads.
- Your wallet balance stays strictly on your phone (Android Auto Backup is turned off).
- Camera permission is requested only when you open **Count Notes**.
- Microphone permission is requested only if you tap **Voice Cmd** on a phone that supports offline speech recognition.

## What CashVision does NOT do (Version 1)
- Does **not** detect fake notes. It never calls a note "genuine" or guarantees "no cheating."
- Does **not** detect coins (if change includes Rs 1–9, it tells you to check coins separately).
- Does **not** read overlapping bundles — show **one note at a time**.
- Treats **Rs 2000** notes as **"Not a supported note."**

## How to use each button on the Home screen
1. **Count Notes**
   - Hold **one note** in front of the back camera.
   - Wait until you hear the note value and feel a single buzz.
   - Move the note away until the camera sees an empty background and you hear **"Ready for next note"** (double light tap).
   - If unsure, CashVision says **"Scan again"** and never guesses.
   - Use **Undo**, **Repeat**, or **Reset All** buttons anytime (or **Voice Cmd** if supported on your phone).
   - In dim light, tap **Turn On Torch**. If your finger covers the lens, CashVision warns you to move it away.
2. **My Wallet ("I'm going out")**
   - Every note counted is saved automatically after each note and survives closing or restarting the phone.
   - Use quick adjust buttons (`+10`, `+50`, `+100`, `+500`, `-10`, `-50`) if you need to correct your starting balance manually.
   - **Reset Wallet to Rs 0** asks for confirmation before clearing.
3. **Pay & Check Change**
   - Enter the shopkeeper's bill using the big keypad or `+10 / +50 / +100`, then tap **Confirm Bill**.
   - Tap the notes you handed over (`+10`, `+20`, `+50`, `+100`, `+200`, `+500`). CashVision announces the **change due** (and reminds you to check coins separately if needed).
   - Enter the change you received. CashVision tells you **"Change is correct,"** **"Short by Rs X,"** or **"Extra by Rs X."**
   - Tap **Confirm & Update Wallet** to save: `new balance = old balance - paid + actual change received`.
4. **Language & Settings**
   - Switch between **English** and **ಕನ್ನಡ (Kannada)**.
   - Turn **Vibration** on or off, test audio/vibration, and see whether offline voice commands are available on your phone.
5. **Spoken Tutorial**
   - Step-by-step spoken walkthrough you can replay anytime.

## Battery warnings
CashVision speaks a warning (and vibrates) when battery reaches **30%** and **15%** while not charging.

## Vibration guide
- **1 short pulse:** note counted / action accepted
- **2 light taps:** view is empty, ready for the next note
- **2 long buzzes:** scan again, unsupported note, camera blocked, or short change
- **3 pulses:** exact change / payment saved
- **3 slow pulses:** battery alert (30% or 15%)
