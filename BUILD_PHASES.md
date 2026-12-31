# CashVision: all build phases

Paste one prompt at a time into Antigravity. Move on only when the check passes.
This file replaces the prompts in SETUP_AND_PROMPTS.md (the setup steps there still apply).

Add to the end of every prompt: "Follow PRD.md and AGENTS.md. Show your plan first. After coding, tell me how to test it."

## Version 1

| # | Paste this prompt | Your job | Move on when |
|---|---|---|---|
| 0 | Do not code. Review the PRD, list risks and unclear points, and plan all phases. | Answer its questions | You understand the plan |
| 1 | Set up the project structure, libraries and an empty home screen with large buttons. | Run it on your phone | It opens without crashing |
| 2 | Write a photo collection guide, a script that sorts the downloaded Mendeley datasets (48ympv8jjf/2, 2kfz5yc7pt, 8ckhkssyn3 version 1) into the 8 class folders, and a script that checks my data folders for missing classes, duplicates and train/test overlap. | Download datasets (48ympv8jjf/2, 2kfz5yc7pt, 8ckhkssyn3 version 1), take photos | All 8 classes have photos in all splits |
| 3 | Write a Colab notebook to train, test and export the model as in PRD section 7. | Run it in Colab | You have reviewed wrong answers on unseen notes |
| 4 | Add CameraX and run the model with LiteRT. Show the value or "Scan again". | Copy model and labels into the app | Real notes are recognised on the phone |
| 5 | Add counting with undo, repeat and reset. A note counts once, and the view must be empty before the next. Add unit tests. | Count mixed and repeated notes | Totals are correct |
| 6 | Add wallet memory using Room. Save after every note. | Close and reopen the app | Balance is unchanged |
| 7 | Add bill amount, confirmation, change due, change check and wallet update. Add unit tests. | Try correct, short and extra change | All three are reported correctly |
| 8 | Add recorded English and Kannada audio, vibration, voice commands and button backup. List the clips needed. | Record clips, test in flight mode | It works without internet |
| 9 | Add TalkBack labels, spoken tutorial, torch, camera-blocked warning and battery warnings at 30% and 15%. | Use it with your eyes closed | You can finish a payment |
| 10 | Test every PRD requirement and report pass, fail or untested. Check the final app requests no internet permission. | Test with blind users, with their consent and practice payments | Serious problems are fixed |
| 11 | Prepare a signed release APK, a user guide and dataset credits (CC BY 4.0: Mendeley 48ympv8jjf/2, 2kfz5yc7pt, and 8ckhkssyn3 version 1). | Keep the signing key safe | It installs on another phone |

## Version 1.5 (only after version 1 works)

| # | Paste this prompt | Move on when |
|---|---|---|
| 12 | Add printed MRP reading with bundled ML Kit. Ask the user to confirm, and warn if the asked price is higher. | Unclear labels say "I can't read the price" |
| 13 | Add transaction history, privacy lock and earphone mode. | History matches test payments |
| 14 | Add a "Hey CashVision" wake phrase that works offline. First tell me if this is practical, including battery cost. | It works in a noisy room, or you drop it |

## Version 2: flip counting

| # | Paste this prompt | Move on when |
|---|---|---|
| 15 | Plan the video recording and labelling needed for sideways counting. Do not code the app yet. | You have labelled videos from several people |
| 16 | Train and test an EfficientDet-Lite0 detector and tracker that counts each flipped note once. Keep it as a separate experimental mode. | It is tested on new people and its errors are reported |

## After each phase
1. Run the app on your phone.
2. Ask: "Explain what you changed and run the tests."
3. Save a Git commit.

## If it breaks
"This happened: ... I expected: ... I got: ... Find the cause, explain it simply and propose a fix before changing code."
