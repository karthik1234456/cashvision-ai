# Model Assets Placeholder (Phase 4)

Do **not** commit a fake model file here.

After you run `colab/cashvision_train.ipynb` (Phase 3) in Google Colab, copy these two real files into this folder (`app/src/main/assets/`):
1. `cashvision.tflite`
2. `labels.txt` (exact 8 lines in order: `10`, `20`, `50`, `100`, `200`, `500`, `other`, `empty`)

Until both files are present, CashVision runs with a clearly marked **Missing Model Placeholder** on the Scan screen and will never guess a note value.
