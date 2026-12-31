"""Curate 500 non-money COCO val2017 images ('other') and 500 plain-surface DTD images ('empty').

Workflow:
1. Extract val2017.zip, annotations_trainval2017.zip, and dtd-r1.0.1.tar.gz.
2. Filter COCO strictly against money/currency captions & generate 10x10 contact sheets.
3. Select 500 plain surface textures from DTD & generate 10x10 contact sheets.
4. Support --exclude-coco and --exclude-dtd lists after visual inspection.
5. Split deterministically (350 train / 75 val / 75 test) with ZERO SHA-256 duplicates,
   and save exact license/provenance CSVs under training_data/public_metadata/.
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import os
import random
import re
import shutil
import tarfile
import zipfile
from collections import Counter, defaultdict
from pathlib import Path

from PIL import Image, ImageDraw

MONEY_REGEX = re.compile(
    r"\b("
    r"money|cash|dollar|dollars|usd|rupee|rupees|inr|euro|euros|pound|pounds|"
    r"yen|baht|yuan|peso|pesos|franc|cent|cents|penny|pennies|nickel|dime|quarter|"
    r"coin|coins|banknote|banknotes|bank\s*note|currency|currencies|bill|bills|"
    r"wallet|wallets|purse|checkbook|cheque|cheques|check|checks|atm|"
    r"credit\s*card|debit\s*card|bank\s*card|cash\s*register|register|"
    r"pay|paying|paid|payment|price|prices|price\s*tag|receipt|receipts|"
    r"bank|banks|vault|safe|piggy\s*bank|tip\s*jar|buck|bucks|fortune|wealth|"
    r"invoice|voucher|coupon|lottery|ticket|tickets|change\s*jar|spare\s*change|"
    r"note|notes|monopoly"
    r")\b",
    re.IGNORECASE,
)

# Everyday indoor/handheld/common object categories for 'other' (non-currency).
PREFERRED_COCO_CATS = {
    "person", "cell phone", "book", "bottle", "cup", "bowl", "chair", "dining table",
    "laptop", "mouse", "keyboard", "remote", "clock", "backpack", "handbag", "umbrella",
    "scissors", "toothbrush", "vase", "potted plant", "bed", "couch", "tv", "apple",
    "banana", "orange", "spoon", "fork", "knife", "wine glass", "car", "bicycle",
    "cat", "dog", "sandwich", "pizza", "cake", "microwave", "oven", "refrigerator",
    "suitcase", "tie", "teddy bear", "hair drier", "sink", "toilet", "bench", "sports ball",
}

# Plain, everyday surface textures (wood, cloth, stone, wall, floor, matted/wrinkled surfaces).
# Excludes printed/paisley/banded/striped/chequered/lacelike/graphic patterns.
DTD_PLAIN_CATEGORIES = (
    "blotchy",
    "bumpy",
    "cracked",
    "crystalline",
    "fibrous",
    "flecked",
    "gauzy",
    "grooved",
    "knitted",
    "marbled",
    "matted",
    "meshed",
    "perforated",
    "pitted",
    "porous",
    "scratched",
    "smeared",
    "stained",
    "stratified",
    "veined",
    "woven",
    "wrinkled",
)


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(131072), b""):
            h.update(chunk)
    return h.hexdigest()


def extract_if_needed(downloads_dir: Path, extract_dir: Path) -> tuple[Path, Path, Path]:
    coco_img_dir = extract_dir / "coco_val2017" / "val2017"
    coco_ann_dir = extract_dir / "coco_ann" / "annotations"
    dtd_img_dir = extract_dir / "dtd" / "dtd" / "images"

    if not coco_img_dir.is_dir():
        z = downloads_dir / "val2017.zip"
        print(f"Extracting {z.name} ...", flush=True)
        (extract_dir / "coco_val2017").mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(z, "r") as zf:
            zf.extractall(extract_dir / "coco_val2017")

    if not (coco_ann_dir / "captions_val2017.json").is_file():
        z = downloads_dir / "annotations_trainval2017.zip"
        print(f"Extracting val2017 annotation JSONs from {z.name} ...", flush=True)
        (extract_dir / "coco_ann").mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(z, "r") as zf:
            for member in zf.namelist():
                if member.endswith(("captions_val2017.json", "instances_val2017.json")):
                    zf.extract(member, extract_dir / "coco_ann")

    if not dtd_img_dir.is_dir():
        t = downloads_dir / "dtd-r1.0.1.tar.gz"
        print(f"Extracting {t.name} ...", flush=True)
        (extract_dir / "dtd").mkdir(parents=True, exist_ok=True)
        with tarfile.open(t, "r:gz") as tf:
            tf.extractall(extract_dir / "dtd")

    return coco_img_dir, coco_ann_dir, dtd_img_dir


def make_contact_sheets(items: list[tuple[str, Path]], out_dir: Path, prefix: str, tile: int = 100, cols: int = 10) -> list[Path]:
    out_dir.mkdir(parents=True, exist_ok=True)
    per_sheet = cols * cols
    sheet_paths: list[Path] = []
    for s_idx in range(0, len(items), per_sheet):
        chunk = items[s_idx : s_idx + per_sheet]
        rows = (len(chunk) + cols - 1) // cols
        canvas = Image.new("RGB", (cols * tile, rows * tile), (255, 255, 255))
        draw = ImageDraw.Draw(canvas)
        for i, (label, img_path) in enumerate(chunk):
            r, c = divmod(i, cols)
            try:
                with Image.open(img_path) as im:
                    im = im.convert("RGB")
                    im.thumbnail((tile - 2, tile - 14))
                    x = c * tile + (tile - im.width) // 2
                    y = r * tile + 12 + (tile - 14 - im.height) // 2
                    canvas.paste(im, (x, y))
            except Exception:
                draw.rectangle([c * tile, r * tile, (c + 1) * tile, (r + 1) * tile], fill=(255, 0, 0))
            draw.text((c * tile + 2, r * tile + 1), label[:14], fill=(0, 0, 0))
        sp = out_dir / f"{prefix}_sheet_{s_idx // per_sheet + 1}.jpg"
        canvas.save(sp, format="JPEG", quality=82)
        sheet_paths.append(sp)
    return sheet_paths


def select_coco_other(
    coco_img_dir: Path,
    coco_ann_dir: Path,
    count: int,
    exclude_ids: set[str],
    existing_hashes: set[str],
    seed: int = 42,
) -> tuple[list[dict[str, str]], int, int]:
    captions_data = json.loads((coco_ann_dir / "captions_val2017.json").read_text(encoding="utf-8"))
    instances_data = json.loads((coco_ann_dir / "instances_val2017.json").read_text(encoding="utf-8"))

    license_names = {lic["id"]: lic["name"] for lic in instances_data["licenses"]}
    cat_names = {c["id"]: c["name"] for c in instances_data["categories"]}

    caps_by_img: dict[int, list[str]] = defaultdict(list)
    for ann in captions_data["annotations"]:
        caps_by_img[ann["image_id"]].append(ann["caption"])

    cats_by_img: dict[int, set[str]] = defaultdict(set)
    for ann in instances_data["annotations"]:
        cname = cat_names.get(ann["category_id"], "")
        if cname:
            cats_by_img[ann["image_id"]].add(cname)

    money_filtered = 0
    excluded_manual = 0
    candidates: list[dict[str, object]] = []
    for img in instances_data["images"]:
        img_id = img["id"]
        id_str = f"{img_id:012d}"
        if id_str in exclude_ids or str(img_id) in exclude_ids:
            excluded_manual += 1
            continue
        joined_caps = " | ".join(caps_by_img.get(img_id, []))
        if MONEY_REGEX.search(joined_caps):
            money_filtered += 1
            continue
        img_path = coco_img_dir / img["file_name"]
        if not img_path.is_file():
            continue
        cats = cats_by_img.get(img_id, set())
        preferred = sorted(cats & PREFERRED_COCO_CATS)
        if not preferred:
            continue
        candidates.append({
            "image_id": id_str,
            "file_name": img["file_name"],
            "path": img_path,
            "primary_cat": preferred[0],
            "cats": ",".join(sorted(cats)),
            "license_id": str(img.get("license", "")),
            "license_name": license_names.get(img.get("license", -1), "Unknown"),
            "flickr_url": img.get("flickr_url", ""),
            "captions": joined_caps,
        })

    # Sort deterministically and sample evenly across preferred categories for variety.
    rng = random.Random(seed)
    by_cat: dict[str, list[dict[str, object]]] = defaultdict(list)
    for cand in candidates:
        by_cat[str(cand["primary_cat"])].append(cand)
    for lst in by_cat.values():
        rng.shuffle(lst)

    selected: list[dict[str, str]] = []
    seen_hashes = set(existing_hashes)
    cat_keys = sorted(by_cat.keys())
    idx_by_cat = {k: 0 for k in cat_keys}
    while len(selected) < count:
        progressed = False
        for k in cat_keys:
            if len(selected) >= count:
                break
            lst = by_cat[k]
            pos = idx_by_cat[k]
            while pos < len(lst):
                cand = lst[pos]
                pos += 1
                p = Path(str(cand["path"]))
                digest = sha256_file(p)
                if digest in seen_hashes:
                    continue
                seen_hashes.add(digest)
                selected.append({
                    "id": str(cand["image_id"]),
                    "file_name": str(cand["file_name"]),
                    "path": str(p),
                    "sha256": digest,
                    "primary_cat": k,
                    "cats": str(cand["cats"]),
                    "license_id": str(cand["license_id"]),
                    "license_name": str(cand["license_name"]),
                    "flickr_url": str(cand["flickr_url"]),
                })
                progressed = True
                break
            idx_by_cat[k] = pos
        if not progressed:
            break

    return selected, money_filtered, excluded_manual


def select_dtd_empty(
    dtd_img_dir: Path,
    count: int,
    exclude_names: set[str],
    existing_hashes: set[str],
    seed: int = 42,
) -> list[dict[str, str]]:
    rng = random.Random(seed)
    by_cat: dict[str, list[Path]] = {}
    for cat in DTD_PLAIN_CATEGORIES:
        cat_dir = dtd_img_dir / cat
        if not cat_dir.is_dir():
            continue
        files = [
            p for p in sorted(cat_dir.iterdir())
            if p.is_file() and p.suffix.lower() in {".jpg", ".jpeg", ".png"}
            and p.name not in exclude_names and p.stem not in exclude_names
        ]
        rng.shuffle(files)
        by_cat[cat] = files

    selected: list[dict[str, str]] = []
    seen_hashes = set(existing_hashes)
    cat_keys = sorted(by_cat.keys())
    pos_map = {k: 0 for k in cat_keys}
    while len(selected) < count:
        progressed = False
        for k in cat_keys:
            if len(selected) >= count:
                break
            files = by_cat[k]
            pos = pos_map[k]
            while pos < len(files):
                p = files[pos]
                pos += 1
                try:
                    with Image.open(p) as im:
                        im.verify()
                except Exception:
                    continue
                digest = sha256_file(p)
                if digest in seen_hashes:
                    continue
                seen_hashes.add(digest)
                selected.append({
                    "id": p.stem,
                    "file_name": p.name,
                    "path": str(p),
                    "sha256": digest,
                    "category": k,
                })
                progressed = True
                break
            pos_map[k] = pos
        if not progressed:
            break
    return selected


def split_and_install(
    items: list[dict[str, str]],
    target_class: str,
    prefix: str,
    splits_dir: Path,
    train_count: int = 350,
    val_count: int = 75,
    seed: int = 42,
    apply: bool = False,
) -> dict[str, int]:
    rng = random.Random(seed)
    shuffled = list(items)
    rng.shuffle(shuffled)
    counts = {"train": 0, "val": 0, "test": 0}
    if apply:
        # Remove previously installed files with the same public prefix (never touches user/Mendeley note photos!).
        for sp in ("train", "val", "test"):
            d = splits_dir / sp / target_class
            d.mkdir(parents=True, exist_ok=True)
            for old in d.glob(f"{prefix}__*"):
                old.unlink()

    for idx, item in enumerate(shuffled):
        if idx < train_count:
            sp = "train"
        elif idx < train_count + val_count:
            sp = "val"
        else:
            sp = "test"
        counts[sp] += 1
        item["split"] = sp
        if apply:
            src = Path(item["path"])
            dest = splits_dir / sp / target_class / f"{prefix}__{item['file_name']}"
            if dest.exists():
                dest.unlink()
            try:
                os.link(src, dest)
            except OSError:
                shutil.copy2(src, dest)
    return counts


def main() -> int:
    parser = argparse.ArgumentParser(description="Curate COCO val2017 ('other') and DTD ('empty') for CashVision.")
    parser.add_argument("--downloads", type=Path, default=Path(r"c:\projects\cashvision\training_data\downloads"))
    parser.add_argument("--extract", type=Path, default=Path(r"c:\projects\cashvision\training_data\public_extracted"))
    parser.add_argument("--meta", type=Path, default=Path(r"c:\projects\cashvision\training_data\public_metadata"))
    parser.add_argument("--splits", type=Path, default=Path(r"c:\projects\cashvision\training_data\splits"))
    parser.add_argument("--count", type=int, default=500)
    parser.add_argument("--exclude-coco", type=str, default="")
    parser.add_argument("--exclude-dtd", type=str, default="")
    parser.add_argument("--apply", action="store_true", help="Install curated images into splits/{train,val,test}/{other,empty}.")
    args = parser.parse_args()

    coco_img_dir, coco_ann_dir, dtd_img_dir = extract_if_needed(args.downloads, args.extract)

    # Hash existing split images (excluding previously added coco/dtd prefixes) to prevent duplicates.
    existing_hashes: set[str] = set()
    for p in args.splits.rglob("*"):
        if p.is_file() and p.suffix.lower() in {".jpg", ".jpeg", ".png", ".bmp", ".webp"}:
            if p.name.startswith(("coco_val2017__", "dtd_r101__")):
                continue
            existing_hashes.add(sha256_file(p))
    print(f"Hashed {len(existing_hashes)} existing note-dataset image files for duplicate avoidance.", flush=True)

    excl_coco = {s.strip() for s in args.exclude_coco.split(",") if s.strip()}
    excl_dtd = {s.strip() for s in args.exclude_dtd.split(",") if s.strip()}

    coco_items, money_filtered, excluded_manual = select_coco_other(
        coco_img_dir, coco_ann_dir, args.count, excl_coco, existing_hashes, seed=42
    )
    dtd_items = select_dtd_empty(dtd_img_dir, args.count, excl_dtd, existing_hashes, seed=42)

    print(f"COCO selected: {len(coco_items)} (filtered out {money_filtered} by money keywords, {excluded_manual} manually excluded)")
    print(f"DTD selected:  {len(dtd_items)} from {len(set(x['category'] for x in dtd_items))} plain surface categories")

    coco_lic_counts = Counter(x["license_name"] for x in coco_items)
    print("COCO license breakdown among selected 500:")
    for lic, n in coco_lic_counts.most_common():
        print(f"  {lic}: {n}")

    # Build contact sheets for visual inspection.
    args.meta.mkdir(parents=True, exist_ok=True)
    coco_sheets = make_contact_sheets([(f"{i}:{x['id'][-6:]}", Path(x["path"])) for i, x in enumerate(coco_items)], args.meta, "coco_other")
    dtd_sheets = make_contact_sheets([(f"{i}:{x['category'][:5]}", Path(x["path"])) for i, x in enumerate(dtd_items)], args.meta, "dtd_empty")
    print(f"Contact sheets created: {len(coco_sheets)} COCO, {len(dtd_sheets)} DTD in {args.meta}")

    train_n = int(round(args.count * 0.70))
    val_n = int(round(args.count * 0.15))
    c_counts = split_and_install(coco_items, "other", "coco_val2017", args.splits, train_n, val_n, seed=42, apply=args.apply)
    d_counts = split_and_install(dtd_items, "empty", "dtd_r101", args.splits, train_n, val_n, seed=42, apply=args.apply)
    print(f"COCO 'other' split ({'APPLIED' if args.apply else 'DRY RUN'}): {c_counts}")
    print(f"DTD  'empty' split ({'APPLIED' if args.apply else 'DRY RUN'}): {d_counts}")

    with (args.meta / "coco_selected_licenses.csv").open("w", newline="", encoding="utf-8") as fh:
        writer = csv.DictWriter(fh, fieldnames=["split", "id", "file_name", "primary_cat", "cats", "license_id", "license_name", "flickr_url", "sha256", "path"])
        writer.writeheader()
        writer.writerows(coco_items)

    with (args.meta / "dtd_selected.csv").open("w", newline="", encoding="utf-8") as fh:
        writer = csv.DictWriter(fh, fieldnames=["split", "id", "file_name", "category", "sha256", "path"])
        writer.writeheader()
        writer.writerows(dtd_items)

    return 0


if __name__ == "__main__":
    raise SystemExit(main())
