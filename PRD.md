# CashVision AI: Product Requirements Document

## 1. Vision and mission
**Vision:** every blind or visually impaired person can handle cash independently and confidently.
**Mission:** a simple, offline Android assistant that counts notes and checks change using camera, voice and vibration.

## 2. Users
Blind and low-vision people in India who pay with cash. English and Kannada.

## 3. Version 1 features
| ID | Feature | Done when |
|----|---------|-----------|
| F1 | Recognise Rs 10, 20, 50, 100, 200, 500 | Unsure results say "Scan again"; it never guesses |
| F2 | Count notes one at a time | A note counts once; the view must be empty before the next |
| F3 | Undo, repeat, reset | Works by button and voice |
| F4 | Wallet memory ("I'm going out") | Count is saved after every note and survives a restart |
| F5 | Payment | User confirms the bill amount; app says the change due |
| F6 | Change check | Says correct, short by X, or extra by X |
| F7 | Wallet update | New balance = old balance - paid + change received |
| F8 | Voice and vibration | Recorded English and Kannada clips; large buttons as backup |
| F9 | Battery and safety | Spoken warnings at 30% and 15%; torch in low light |

Example: wallet Rs 500, price Rs 30, paid Rs 100, change due Rs 70, new balance Rs 470.

## 4. Later versions
- V1.5: read the printed MRP and warn if the asked price is higher. Say "I can't read the price" when unsure. Also transaction history and a "Hey CashVision" wake phrase.
- V2: flip counting (bundle held in both hands, notes moved sideways), using EfficientDet-Lite0 object detection and video data.

## 5. Not included
Fake note detection, coins, overlapping notes (V1). The app must never call a note genuine or promise "no cheating". Amounts that need coins: tell the user to check coins separately.

## 6. Tools
Android Studio, Kotlin, Jetpack Compose, CameraX, LiteRT, MobileNetV3-Small (TensorFlow, Google Colab), Room, Android SpeechRecognizer (on-device), recorded audio clips, TalkBack. V1.5 adds ML Kit Text Recognition (bundled).
Minimum Android 8. Voice commands only where on-device recognition works; otherwise buttons.

## 7. Model
- Classes, in this order: 10, 20, 50, 100, 200, 500, other, empty
- Input 224 x 224 RGB, pixel values 0-255
- Accept only if confidence is at least 0.90 and several frames in a row agree (tune in testing)
- Data: Mendeley 48ympv8jjf/2, 2kfz5yc7pt, and 8ckhkssyn3/1 (all CC BY 4.0, credit the authors), plus own photos, including new Rs 20, folded, worn, dim and held-in-fingers notes
- Put Rs 2000 notes under "other"
- Keep test notes completely separate from training notes. Do not let augmented copies cross splits.

## 8. Success measures
Targets to aim for: no wrong denomination or missed shortage in the test set; under 2 seconds per note; all of a practice payment completed by a blind user without sighted help. Report actual results honestly.

## 9. Privacy
Everything stays on the phone. Version 1 asks for no internet permission.
