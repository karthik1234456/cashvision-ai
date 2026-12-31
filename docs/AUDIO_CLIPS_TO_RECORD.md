# Audio Clips to Record (Phase 8 — English & Kannada)

Copy your recorded files into **`app/src/main/res/raw/`**.
- Use **lowercase letters, numbers, and underscores only** (Android requirement).
- **Recommended format:** `.ogg` (mono, 24–32 kHz) to keep the APK small. `.wav` or `.m4a` also work (same filename stem!).
- Record in a quiet room at one steady volume, leaving ~0.1 s silence at the start and end.
- **Until you install the clips**, CashVision uses Android `TextToSpeech` as a clearly marked placeholder.

## 1. Core prompts (English `en_*.ogg` and Kannada `kn_*.ogg`)

| Filename stem | English phrase to record | Kannada meaning to record |
|---|---|---|
| `{en/kn}_ready` | "Ready. Show one note." | "ಸಿದ್ಧವಾಗಿದೆ. ಒಂದು ನೋಟು ತೋರಿಸಿ." |
| `{en/kn}_scan_again` | "Scan again." | "ಮತ್ತೆ ಸ್ಕ್ಯಾನ್ ಮಾಡಿ." |
| `{en/kn}_not_supported` | "Not a supported note." | "ಇದು ಬೆಂಬಲಿತ ನೋಟಲ್ಲ." |
| `{en/kn}_remove_note` | "Remove the note before the next one." | "ಮುಂದಿನ ನೋಟಿಗೆ ಮೊದಲು ಈ ನೋಟನ್ನು ತೆಗೆಯಿರಿ." |
| `{en/kn}_next_ready` | "Ready for the next note." | "ಮುಂದಿನ ನೋಟಿಗೆ ಸಿದ್ಧ." |
| `{en/kn}_added` | "Added" | "ಸೇರಿಸಲಾಗಿದೆ" |
| `{en/kn}_removed` | "Removed" | "ತೆಗೆಯಲಾಗಿದೆ" |
| `{en/kn}_total` | "Total" | "ಒಟ್ಟು" |
| `{en/kn}_nothing_to_undo` | "Nothing to undo." | "ತೆಗೆಯಲು ಏನೂ ಇಲ್ಲ." |
| `{en/kn}_reset_done` | "Count reset to zero." | "ಲೆಕ್ಕ ಸೊನ್ನೆಗೆ ಮರುಹೊಂದಿಸಲಾಗಿದೆ." |
| `{en/kn}_change_due` | "Change due" | "ಬಾಕಿ ಬರಬೇಕಾದ ಹಣ" |
| `{en/kn}_change_correct` | "Change is correct." | "ಬಾಕಿ ಹಣ ಸರಿಯಾಗಿದೆ." |
| `{en/kn}_change_short` | "Change is short by" | "ಬಾಕಿ ಹಣ ಕಡಿಮೆ ಇದೆ" |
| `{en/kn}_change_extra` | "Change is extra by" | "ಬಾಕಿ ಹಣ ಹೆಚ್ಚಾಗಿದೆ" |
| `{en/kn}_check_coins` | "Check coins separately." | "ನಾಣ್ಯಗಳನ್ನು ಪ್ರತ್ಯೇಕವಾಗಿ ಪರಿಶೀಲಿಸಿ." |
| `{en/kn}_payment_saved` | "Payment saved. New wallet balance" | "ಪಾವತಿ ಉಳಿಸಲಾಗಿದೆ. ಹೊಸ ವಾಲೆಟ್ ಬ್ಯಾಲೆನ್ಸ್" |
| `{en/kn}_low_light` | "Low light. Turning on the torch." | "ಬೆಳಕು ಕಡಿಮೆ ಇದೆ. ಟಾರ್ಚ್ ಆನ್ ಮಾಡಲಾಗುತ್ತಿದೆ." |
| `{en/kn}_camera_blocked` | "Camera may be covered. Move your finger away." | "ಕ್ಯಾಮೆರಾ ಮುಚ್ಚಿರುವಂತಿದೆ. ಬೆರಳನ್ನು ಸರಿಸಿ." |
| `{en/kn}_battery_30` | "Battery is at 30 percent." | "ಬ್ಯಾಟರಿ ಶೇಕಡಾ 30 ಇದೆ." |
| `{en/kn}_battery_15` | "Battery is low at 15 percent. Please charge soon." | "ಬ್ಯಾಟರಿ ಕಡಿಮೆ ಇದೆ, ಶೇಕಡಾ 15. ದಯವಿಟ್ಟು ಚಾರ್ಜ್ ಮಾಡಿ." |
| `{en/kn}_word_rupees` | "rupees" | "ರೂಪಾಯಿಗಳು" |
| `{en/kn}_tutorial_welcome` | "Welcome to CashVision. It works completely offline. Use Count Notes to scan one note at a time, My Wallet to check your saved balance, and Pay to check change." | "ಕ್ಯಾಶ್ ವಿಷನ್‌ಗೆ ಸ್ವಾಗತ. ಇದು ಇಂಟರ್ನೆಟ್ ಇಲ್ಲದೆ ಕೆಲಸ ಮಾಡುತ್ತದೆ. ಒಂದೊಂದೇ ನೋಟು ಎಣಿಸಲು ಕೌಂಟ್ ನೋಟ್ಸ್, ಉಳಿಸಿದ ಹಣ ನೋಡಲು ಮೈ ವಾಲೆಟ್, ಮತ್ತು ಬಾಕಿ ಪರಿಶೀಲಿಸಲು ಪೇ ಬಳಸಿ." |

## 2. Reusable number clips (for dynamic totals & change amounts)

Record once for **`en_`** and once for **`kn_`** (30 short clips per language):

- Units & teens: `num_0`, `num_1`, `num_2`, `num_3`, `num_4`, `num_5`, `num_6`, `num_7`, `num_8`, `num_9`, `num_10`, `num_11`, `num_12`, `num_13`, `num_14`, `num_15`, `num_16`, `num_17`, `num_18`, `num_19`
- Tens: `num_20`, `num_30`, `num_40`, `num_50`, `num_60`, `num_70`, `num_80`, `num_90`
- Place words: `num_100` ("hundred" / "ನೂರು"), `num_1000` ("thousand" / "ಸಾವಿರ")

Example: `Rs 570` plays: `en_num_5` + `en_num_100` + `en_num_70` + `en_word_rupees`.

## 3. Total clips to record
- 22 core prompts × 2 languages = **44 clips**
- 30 number clips × 2 languages = **60 clips**
- **Grand total: 104 very short clips** (each 0.5–2 seconds).
