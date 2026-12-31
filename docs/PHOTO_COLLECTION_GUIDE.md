# CashVision Photo Collection & Dataset Guide (Phase 2)

Keep all datasets and photos **outside** the Git repo so your project stays small:
`c:\projects\cashvision_data\`

## 1. The 8 classes (exact PRD order)
1. `10` — Rs 10 notes (old and/or new series)
2. `20` — Rs 20 notes (especially **new greenish-yellow Rs 20** + old if you have them)
3. `50` — Rs 50 notes
4. `100` — Rs 100 notes
5. `200` — Rs 200 notes
6. `500` — Rs 500 notes
7. `other` — **Rs 2000 notes**, coins, cards, random objects, hands holding non-notes, crumpled non-note paper, foreign notes
8. `empty` — no note in view (empty table, palm, dark trousers, bedsheet, floor, bag, dim wall)

> **Never mix Rs 2000 into any supported note folder.** Put every Rs 2000 photo in `other`.

## 2. Folder layout to use
```text
c:\projects\cashvision_data\
  raw\
    48ympv8jjf_2\      <-- unzip Mendeley 48ympv8jjf/2 here (CC BY 4.0)
    2kfz5yc7pt\        <-- unzip Mendeley 2kfz5yc7pt here (CC BY 4.0)
    8ckhkssyn3_1\      <-- unzip Mendeley 8ckhkssyn3 version 1 here (CC BY 4.0)
    own_photos\        <-- your own photos, sorted into train / val / test folders by physical note
  sorted\              <-- created by scripts/sort_datasets.py (originals stay untouched!)
    10\ 20\ 50\ 100\ 200\ 500\ other\ empty\
    needs_review\      <-- anything ambiguous goes here for YOU to check
  splits\              <-- final dataset you zip and upload to Google Colab
    train\
      10\ 20\ 50\ 100\ 200\ 500\ other\ empty\
    val\
      10\ 20\ 50\ 100\ 200\ 500\ other\ empty\
    test\
      10\ 20\ 50\ 100\ 200\ 500\ other\ empty\
```

> While downloading the 3 Mendeley datasets, write down each dataset's **exact author names, title, year, and URL** so we can add them to `CREDITS.md` in Phase 11 (required by CC BY 4.0).

## 3. Golden rule for train / val / test splits
- **Split by physical note and photo session, never randomly by image.**
- Take a *different set of physical notes* (and a different table/lighting) for `test\` than for `train\` and `val\`.
- **Never** copy augmented photos across splits. Do all augmentation *inside* Colab on `train\` only.
- Aim for roughly: **70% train / 15% val / 15% test** (with at least ~150+ varied photos per class for training if possible, and at least ~30–50 unseen-note photos per class in `test`).

## 4. What own photos to take (very important!)
For each denomination (`10, 20, 50, 100, 200, 500`):
- Both **front and back** sides
- **New Rs 20** (many public datasets miss or under-represent it!)
- **Folded, creased, slightly worn, and rotated** notes (not just flat crisp notes)
- **Dim light, indoor warm bulb, daylight, and torch light**
- **Held in fingers** (edges or corner slightly covered — just like a blind user holds cash!)
- Different backgrounds (palm, wooden table, cloth, floor, dark jeans)
- Close-up and slightly further away (matching phone-to-hand distance)
- Name files using a note ID so you can keep notes separated, e.g. `own_noteA_front_dim_01.jpg`.

For **`other`**:
- **Rs 2000** notes (if available)
- Coins, metro/bus tickets, cards, receipts, hands without notes, book covers, plain clutter, food wrappers

For **`empty`**:
- Empty palm, open desk, bedsheet, jeans/trousers, floor, bag interior, wall — in bright and dim light
- *(Without varied `empty` photos, the app cannot reset to "ready for the next note"!)*

## 5. How to run the Phase 2 scripts
Open PowerShell inside `c:\projects\cashvision`:

1. **Inspect what is inside your downloaded folders first:**
   ```powershell
   python scripts\sort_datasets.py --raw c:\projects\cashvision_data\raw --out c:\projects\cashvision_data\sorted --inspect
   ```
2. **Preview sorting (dry run — copies nothing yet):**
   ```powershell
   python scripts\sort_datasets.py --raw c:\projects\cashvision_data\raw --out c:\projects\cashvision_data\sorted
   ```
3. **Actually copy into the 8 class folders (originals stay untouched):**
   ```powershell
   python scripts\sort_datasets.py --raw c:\projects\cashvision_data\raw --out c:\projects\cashvision_data\sorted --apply
   ```
   Review everything placed in `sorted\needs_review\` and `sorted\sort_report.csv`, and move ambiguous images manually to the right class (or delete junk).
4. **Move/copy notes into `splits\train`, `splits\val`, and `splits\test`** keeping each physical note inside **one** split only.
5. **Run the dataset checker before uploading to Colab:**
   ```powershell
   python scripts\check_dataset.py --splits c:\projects\cashvision_data\splits
   ```
   *(Optional: install Pillow with `pip install pillow` to enable near-duplicate perceptual-hash checking and deeper image-corruption checks.)*

Fix every `FAIL` reported by `check_dataset.py` before starting Phase 3 Colab training.
