# CashVision Training Datasets & Licences

All raw zips, extracted folders, splits, and metadata stay **outside Git** under `training_data/` (ignored by [.gitignore](.gitignore)).

> **Important licence summary:** The 3 Indian currency datasets are **CC BY 4.0** (usable with attribution). The **COCO val2017** images include **344/500 Non-Commercial (NC)** Flickr images, and **DTD** is released strictly **for research purposes**. This makes the combined dataset suitable for **research, learning, and non-commercial prototypes** only. If you later publish commercially, replace DTD and NC/ND COCO images with your own photos or CC0/CC BY images.

## 1. Summary of all 5 sources

| # | Dataset | Official source | Role in CashVision | Images used | Licence | Notes |
|---|---|---|---|---:|---|---|
| 1 | **Indian Currency Dataset** (`48ympv8jjf/2`) | https://data.mendeley.com/datasets/48ympv8jjf/2 | Supported notes (`10, 20, 50, 100, 200, 500`) + Rs 2000 → `other` | `10,448` | **CC BY 4.0** | Veeramsetty, Singal, & Badal. All 10,448 files are Augmentor outputs (`<denom>_original_<BASE>_<UUID>.jpg`); kept grouped by base name so augmented copies never cross splits. |
| 2 | **Indian Currency Dataset** (`8ckhkssyn3/1`) | https://data.mendeley.com/datasets/8ckhkssyn3/1 (DOI: `10.17632/8ckhkssyn3.1`) | Supported notes + Rs 2000 → `other` | `1,786` | **CC BY 4.0** | Kadam, Meena, Abuzar, & Singal (2023). Mobile-captured raw photos across varied angles/lighting. |
| 3 | **Dataset of Indian (Rupees) and Thai (Baht) Banknotes with Annotations** (`2kfz5yc7pt`) | https://data.mendeley.com/datasets/2kfz5yc7pt (DOI: `10.17632/2kfz5yc7pt.1`) | Supported notes (old + new combined) + Rs 2000 → `other` | `2,000` *(1,000 Thai ignored)* | **CC BY 4.0** | Meshram, Patil, Thamkrongart, & Chumchu (2021). `ThaiBankNotes` (`1,000` JPGs) and `3,000` YOLO `.txt` files skipped. |
| 4 | **COCO `val2017`** (+ `annotations_trainval2017.zip`) | https://cocodataset.org/ (`https://s3.amazonaws.com/images.cocodataset.org/zips/val2017.zip`) | Everyday non-money objects in `other` | `500` | Annotations: **CC BY 4.0**. Images: **Flickr Terms + mixed CC** (see breakdown below). | Lin et al., ECCV 2014. `54` images removed by money/currency caption keywords; `1` removed after visual review (`293245`, motorcycle next to `"500"` sign). Per-image licences & Flickr URLs saved in `training_data/public_metadata/coco_selected_licenses.csv`. |
| 5 | **Describable Textures Dataset (DTD) `r1.0.1`** | https://www.robots.ox.ac.uk/~vgg/data/dtd/ (`dtd-r1.0.1.tar.gz`) | Plain surface backgrounds in `empty` | `500` | **Research purposes** (Oxford VGG; commercial use not explicitly granted; images gathered from Google/Flickr) | Cimpoi, Maji, Kokkinos, Mohamed, & Vedaldi, CVPR 2014. Selected from 21 plain-surface texture categories; excluded busy/printed patterns plus `freckled`, `sprinkled`, `studded`, `grooved_0149`, and `wrinkled_0113`. |

## 2. COCO `val2017` licence breakdown (final 500 selected images)

| Licence (from `instances_val2017.json`) | Images |
|---|---:|
| Attribution-NonCommercial-ShareAlike License | 141 |
| Attribution-NonCommercial-NoDerivs License | 138 |
| Attribution License (CC BY 2.0) | 80 |
| Attribution-NonCommercial License | 65 |
| Attribution-ShareAlike License | 53 |
| Attribution-NoDerivs License | 23 |
| **Total** | **500** *(344 carry Non-Commercial restrictions)* |

## 3. Final split counts (`training_data/splits/`)

| Class | `train` | `val` | `test` | **TOTAL** |
|---|---:|---:|---:|---:|
| `10` | 1,312 | 280 | 280 | **1,872** |
| `20` | 1,378 | 293 | 297 | **1,968** |
| `50` | 1,471 | 315 | 315 | **2,101** |
| `100` | 1,776 | 380 | 380 | **2,536** |
| `200` | 1,403 | 300 | 301 | **2,004** |
| `500` | 1,267 | 271 | 273 | **1,811** |
| `other` *(Rs 2000 + 500 COCO)* | 1,710 | 366 | 366 | **2,442** |
| `empty` *(500 DTD)* | 350 | 75 | 75 | **500** |
| **TOTAL** | **10,667** | **2,280** | **2,287** | **15,234** |

## 4. Duplicate, leakage & new Rs 20 check
- All `10,448` Augmentor images in `48ympv8jjf/2` are grouped by `(dataset, class, original_base_filename)` so augmented copies never cross `train`/`val`/`test`.
- Verified with `scripts/check_dataset.py --splits training_data/splits --skip-dhash`: **`0` errors**, **`0` cross-split SHA-256 overlaps**, **`59` within-split duplicate groups** (safely kept inside one split, e.g. `IMG_1919.jpg` / `IMG_1919_1_.jpg`).
- **New greenish-yellow Rs 20 check** (`scripts/check_new_rs20.py`, HSV hue estimate + visual contact-sheet review):
  - `train`: `144` likely new / `1,185` likely old / `49` uncertain
  - `val`: `38` likely new / `254` likely old / `1` uncertain
  - `test`: `32` likely new / `248` likely old / `17` uncertain
  - Total: `214` likely new greenish-yellow Rs 20 (`182` from `8ckhkssyn3/1`, `20` from `48ympv8jjf/2`, `12` from `2kfz5yc7pt`).
  - **Honest diversity warning:** Visual inspection showed repeated shots of the **same physical notes** (e.g. new Rs 20 serial `41P 467080` and old Rs 20 serial `590 086645` inside `8ckhkssyn3/1`), so different photos of the same serial number can appear across splits. Always test final accuracy on **brand-new physical Rs 20 notes** on your phone!
- Reproducible script chain: `scripts/sort_datasets.py` → `scripts/split_dataset.py` → `scripts/curate_public_other_empty.py` → `scripts/check_dataset.py` → `scripts/check_new_rs20.py` → `scripts/make_320_zip.py`.

## 5. Honest real-world gap reminders
- DTD textures and COCO objects let you train and test your first model right away, **but** they are not identical to a real Indian phone camera pointed at an empty palm, bedsheet, coins, or **new greenish-yellow Rs 20** notes in dim shop light.
- Plan to test honestly on your real phone (Phase 4) and add your own photos later if `empty`, `other`, or new Rs 20 show mistakes!
- In `Indian Currency Dataset1.zip` and `Indian_Thai_BankNotes_Dataset.zip`, different filenames could still show the same physical note; always evaluate final accuracy on **brand-new physical notes** you hold in front of your phone.
