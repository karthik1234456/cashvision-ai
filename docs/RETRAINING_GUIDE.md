# CashVision Retraining Guide (Exact Steps)

Your current model is already safely backed up here (do **not** delete it):
- `c:\projects\cashvision\model_backups\v1_initial\cashvision.tflite`
- `c:\projects\cashvision\model_backups\v1_initial\labels.txt`
- SHA-256: `DE966885249F37561688C15ECB24CA12F720506F2C9C56A87EB79F2F747CB450`

## Option A — Retrain right now with the new augmented train-only dataset
`scripts\generate_train_augments.py` already created **`training_data\splits_320_aug.zip`** from **`train\` ONLY**:
- Extra **+400** images per note class (`10, 20, 50, 100, 200, 500`), **+350** `empty`, **+300** `other` (**+3,050** total train-only images).
- Notes pasted onto varied **non-money** COCO and DTD `train\` backgrounds (never Rs 2000 notes!), rotated (never flipped), dimmed, mildly blurred, with edge-only hand/finger shapes keeping the value visible.
- All **`4,567` `val/` and `test/` images remain byte-for-byte unchanged** (SHA-256 verified).

## Option B — Add your real phone photos first (recommended!)
1. Copy your real phone photos into the git-ignored folders:
   ```text
   c:\projects\cashvision\training_data\phone_inbox\
     train\  10\  20\  50\  100\  200\  500\  other\  empty\
     val\    10\  20\  50\  100\  200\  500\  other\  empty\
     test\   10\  20\  50\  100\  200\  500\  other\  empty\
   ```
   **Golden rule:** Put **different physical notes** (different serial numbers/lighting) in `test\` than in `train\` and `val\`. Top priority: `empty` (real palms/desks/bedsheets), `other` (cups/pens/coins/receipts/Rs 2000), and new greenish-yellow `20`.

2. Validate, copy into `own_retrain\`, zip `own_retrain.zip`, and rebuild `splits_320_aug.zip` including your phone `train\` photos:
   ```powershell
   $py = "python" # or path to your local Python 3.14 executable
   # Dry run first (shows corrupt, tiny, too-dark, glare, and duplicate photos):
   & $py scripts\add_phone_photos.py
   # Copy good photos and zip own_retrain.zip:
   & $py scripts\add_phone_photos.py --apply --make-zip training_data\own_retrain.zip
   # Re-run train-only augmentation (automatically mixes in own_retrain\train\ only):
   & $py scripts\generate_train_augments.py --per-note 400 --empty-aug 350 --other-aug 300 --seed 42
   ```

## Upload to Google Drive & Train in Colab
Upload to **`MyDrive/CashVision/`**:
1. **`training_data\splits_320_aug.zip`** *(replaces `splits_320.zip` — Colab automatically prefers it)*
2. **`training_data\own_retrain.zip`** *(optional — only if you added phone photos)*
3. A copy of `model_backups\v1_initial\cashvision.tflite` renamed to **`old_cashvision.tflite`** *(for automatic old-vs-new comparison on the exact same test photos)*

Then:
1. Open `colab\cashvision_train.ipynb` in Google Colab (**Runtime -> Change runtime type -> T4 GPU**).
2. Run all cells top-to-bottom.
   - Cell 8 & Cell 9 evaluate honestly on **`PUBLIC TEST`** and (if uploaded) separately on **`OWN_RETRAIN TEST`**.
   - Cell 11 tests both **`old_cashvision.tflite`** and the new **`cashvision.tflite`** on the **exact same test photos** at threshold `0.90` and prints:
     - **`DECISION: NEW MODEL IS BETTER`** (fewer wrong answers accepted at `>= 0.90`, or tied wrongs with higher accepted count / accuracy)
     - OR **`DECISION: KEEP OLD MODEL`**.
3. **Only replace `app\src\main\assets\cashvision.tflite` and `labels.txt` if the new model beats the old one on the same test photos!** Keep `model_backups\v1_initial\` untouched until real-phone testing passes.
