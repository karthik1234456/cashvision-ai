#!/usr/bin/env python3
"""
Inspects phone photos, checks quality & duplicates, and copies them safely into
training_data/own_retrain/{train,val,test}/{10,20,50,100,200,500,other,empty}/.

Safety rules:
- Dry-run by default; pass --apply to copy files. Originals are NEVER deleted.
- Explicit inbox/{train,val,test}/<class>/ folders always keep test strictly separate.
- Flat inbox/<class>/ photos are grouped by note/filename prefix before splitting 70/15/15
  so shots of the same note stay in one split (never mixed across train and test).
- Rejects corrupt images, tiny images (<224 px), near-black/blown-out/blank frames,
  and exact SHA-256 duplicates across all splits.
"""

from __future__ import annotations

import argparse
import hashlib
import math
import re
import shutil
import zipfile
from collections import defaultdict
from pathlib import Path
from typing import Dict, List, Optional, Set, Tuple

from PIL import Image, ImageOps, ImageStat

CLASSES = ("10", "20", "50", "100", "200", "500", "other", "empty")
SPLITS = ("train", "val", "test")
IMAGE_EXTS = {".jpg", ".jpeg", ".png", ".webp", ".bmp"}

MIN_SIDE_PX = 224
MIN_MEAN_LUMA = 15.0
MAX_MEAN_LUMA = 245.0
MIN_STD_LUMA = 5.0
ZIP_MAX_SIDE_PX = 512

GENERIC_PREFIXES = {"img", "dsc", "pxl", "photo", "pic", "image", "vid", "screenshot", "whatsapp"}


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def group_key_for_filename(cls: str, filename: str) -> str:
    """
    Groups photos sharing a note-ID prefix (e.g. noteA_front_01.jpg -> 'noteA').
    For generic phone camera prefixes like IMG_20261231_120102.jpg, uses the stem
    (so unrelated photos are not lumped into one giant group), while warning the user
    to place separate physical test notes in inbox/test/<class>/.
    """
    stem = Path(filename).stem.lower()
    parts = re.split(r"[_\-\s]+", stem)
    if len(parts) >= 2 and parts[0] not in GENERIC_PREFIXES and not parts[0].isdigit():
        return f"{cls}:{parts[0]}"
    return f"{cls}:{stem}"


def deterministic_split_for_group(group_key: str) -> str:
    bucket = int(hashlib.sha256(group_key.encode("utf-8")).hexdigest()[:8], 16) % 100
    if bucket < 70:
        return "train"
    if bucket < 85:
        return "val"
    return "test"


def check_image_quality(path: Path) -> Tuple[bool, str]:
    try:
        with Image.open(path) as raw:
            im = ImageOps.exif_transpose(raw)
            im.load()
            w, h = im.size
            if min(w, h) < MIN_SIDE_PX:
                return False, f"too_small({w}x{h})"
            gray = im.convert("L")
            stat = ImageStat.Stat(gray)
            mean_luma = float(stat.mean[0])
            std_luma = float(stat.stddev[0])
            if not (math.isfinite(mean_luma) and math.isfinite(std_luma)):
                return False, "invalid_stats"
            if mean_luma < MIN_MEAN_LUMA:
                return False, f"too_dark(luma={mean_luma:.1f})"
            if mean_luma > MAX_MEAN_LUMA:
                return False, f"overexposed(luma={mean_luma:.1f})"
            if std_luma < MIN_STD_LUMA:
                return False, f"blank_or_flat(std={std_luma:.1f})"
            return True, f"ok({w}x{h},luma={mean_luma:.0f})"
    except Exception as exc:
        return False, f"corrupt({type(exc).__name__})"


def collect_existing_hashes(dirs: List[Path]) -> Set[str]:
    hashes: Set[str] = set()
    for root in dirs:
        if not root.is_dir():
            continue
        for p in root.rglob("*"):
            if p.is_file() and p.suffix.lower() in IMAGE_EXTS:
                try:
                    hashes.add(sha256_file(p))
                except OSError:
                    continue
    return hashes


def discover_candidates(input_dir: Path) -> Tuple[List[Tuple[Path, str, Optional[str]]], List[str]]:
    """
    Returns list of (file_path, class_name, explicit_split_or_None) and warning strings.
    Supports either:
      input/{train,val,test}/<class>/*.jpg
      input/<class>/*.jpg
    """
    items: List[Tuple[Path, str, Optional[str]]] = []
    warnings: List[str] = []
    if not input_dir.is_dir():
        return items, [f"Input folder does not exist: {input_dir}"]

    split_order = {"train": 0, "val": 1, "test": 2}
    children = sorted(
        (c for c in input_dir.iterdir() if c.is_dir()),
        key=lambda p: (split_order.get(p.name.lower(), 3), p.name.lower()),
    )
    for child in children:
        name = child.name.lower()
        if name in SPLITS:
            for cls_dir in sorted(child.iterdir()):
                if not cls_dir.is_dir():
                    continue
                cls_name = cls_dir.name.lower()
                if cls_name not in CLASSES:
                    warnings.append(f"Ignored unknown class folder: {cls_dir}")
                    continue
                for p in sorted(cls_dir.rglob("*")):
                    if p.is_file() and p.suffix.lower() in IMAGE_EXTS:
                        items.append((p, cls_name, name))
        elif name in CLASSES:
            for p in sorted(child.rglob("*")):
                if p.is_file() and p.suffix.lower() in IMAGE_EXTS:
                    items.append((p, name, None))
        else:
            warnings.append(f"Ignored unknown folder (use 10/20/50/100/200/500/other/empty or train/val/test): {child}")

    return items, warnings


def ensure_split_dirs(out_dir: Path) -> None:
    for split in SPLITS:
        for cls in CLASSES:
            (out_dir / split / cls).mkdir(parents=True, exist_ok=True)


def unique_dest(dest_dir: Path, src_name: str, digest: str) -> Path:
    base = Path(src_name).stem
    ext = Path(src_name).suffix.lower() or ".jpg"
    candidate = dest_dir / f"{base}_{digest[:8]}{ext}"
    if not candidate.exists():
        return candidate
    idx = 1
    while True:
        c = dest_dir / f"{base}_{digest[:8]}_{idx}{ext}"
        if not c.exists():
            return c
        idx += 1


def build_retrain_zip(out_dir: Path, zip_path: Path, max_side: int = ZIP_MAX_SIDE_PX) -> int:
    count = 0
    zip_path.parent.mkdir(parents=True, exist_ok=True)
    tmp_dir = zip_path.parent / "_own_retrain_zip_tmp"
    if tmp_dir.exists():
        shutil.rmtree(tmp_dir)
    tmp_dir.mkdir(parents=True, exist_ok=True)
    try:
        with zipfile.ZipFile(zip_path, "w", compression=zipfile.ZIP_DEFLATED) as zf:
            for split in SPLITS:
                for cls in CLASSES:
                    cls_dir = out_dir / split / cls
                    if not cls_dir.is_dir():
                        continue
                    for p in sorted(cls_dir.rglob("*")):
                        if not p.is_file() or p.suffix.lower() not in IMAGE_EXTS:
                            continue
                        with Image.open(p) as raw:
                            im = ImageOps.exif_transpose(raw).convert("RGB")
                            w, h = im.size
                            longest = max(w, h)
                            if longest > max_side:
                                scale = max_side / longest
                                im = im.resize((max(1, int(round(w * scale))), max(1, int(round(h * scale)))), Image.Resampling.LANCZOS)
                            arc_name = f"own_retrain/{split}/{cls}/{p.stem}.jpg"
                            tmp_jpg = tmp_dir / f"{count}.jpg"
                            im.save(tmp_jpg, format="JPEG", quality=92)
                            zf.write(tmp_jpg, arcname=arc_name)
                            count += 1
    finally:
        if tmp_dir.exists():
            shutil.rmtree(tmp_dir)
    return count


def run_ingest(
    input_dir: Path,
    out_dir: Path,
    apply: bool,
    check_against: Optional[Path] = None,
    make_zip: Optional[Path] = None,
) -> Dict[str, object]:
    candidates, warnings = discover_candidates(input_dir)
    compare_dirs = [out_dir]
    if check_against and check_against.is_dir():
        compare_dirs.append(check_against)
    seen_hashes = collect_existing_hashes(compare_dirs)

    added_counts: Dict[Tuple[str, str], int] = defaultdict(int)
    skipped_reasons: Dict[str, int] = defaultdict(int)
    used_auto_split = False
    planned_copies: List[Tuple[Path, str, str, str]] = []  # (src, split, cls, digest)

    # First pass: compute hashes, quality, and split assignments (respecting explicit splits).
    for src, cls, explicit_split in candidates:
        digest = sha256_file(src)
        if digest in seen_hashes:
            skipped_reasons["duplicate_sha256"] += 1
            continue
        ok, reason = check_image_quality(src)
        if not ok:
            bucket = reason.split("(", 1)[0]
            skipped_reasons[bucket] += 1
            warnings.append(f"Skipped {src.name}: {reason}")
            continue
        seen_hashes.add(digest)
        if explicit_split is not None:
            split = explicit_split
        else:
            used_auto_split = True
            split = deterministic_split_for_group(group_key_for_filename(cls, src.name))
        planned_copies.append((src, split, cls, digest))
        added_counts[(split, cls)] += 1

    if apply:
        ensure_split_dirs(out_dir)
        for src, split, cls, digest in planned_copies:
            dest = unique_dest(out_dir / split / cls, src.name, digest)
            shutil.copy2(src, dest)

    # Count total photos currently in out_dir (plus planned if dry-run).
    total_counts: Dict[str, Dict[str, int]] = {s: {c: 0 for c in CLASSES} for s in SPLITS}
    for s in SPLITS:
        for c in CLASSES:
            d = out_dir / s / c
            existing = sum(1 for p in d.rglob("*") if p.is_file() and p.suffix.lower() in IMAGE_EXTS) if d.is_dir() else 0
            total_counts[s][c] = existing + (0 if apply else added_counts[(s, c)])

    zip_count = 0
    if apply and make_zip is not None:
        zip_count = build_retrain_zip(out_dir, make_zip)

    return {
        "apply": apply,
        "found": len(candidates),
        "added": len(planned_copies),
        "added_counts": dict(added_counts),
        "skipped_reasons": dict(skipped_reasons),
        "total_counts": total_counts,
        "warnings": warnings,
        "used_auto_split": used_auto_split,
        "zip_count": zip_count,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Check and add phone photos into own_retrain/{train,val,test}/.")
    parser.add_argument("--input", type=Path, default=Path("training_data/phone_inbox"), help="Folder with phone photos.")
    parser.add_argument("--out", type=Path, default=Path("training_data/own_retrain"), help="Destination own_retrain folder.")
    parser.add_argument("--check-against", type=Path, default=Path("training_data/splits_320"), help="Optional existing split dir to deduplicate against.")
    parser.add_argument("--apply", action="store_true", help="Actually copy photos (default is dry-run).")
    parser.add_argument("--make-zip", type=Path, default=None, help="When used with --apply, write resized (512 px max side) own_retrain.zip.")
    args = parser.parse_args()

    res = run_ingest(args.input, args.out, apply=args.apply, check_against=args.check_against, make_zip=args.make_zip)
    mode = "APPLIED" if res["apply"] else "DRY RUN (nothing copied; add --apply)"
    print(f"=== Phone Photo Ingest [{mode}] ===")
    print(f"Found: {res['found']} | {'Added' if res['apply'] else 'Would add'}: {res['added']} | Skipped: {res['skipped_reasons']}")
    if res["used_auto_split"]:
        print(
            "WARNING: Some photos used flat class folders (no train/val/test subfolders). "
            "To guarantee physical notes never cross splits, put test notes in phone_inbox\\test\\<class>\\!"
        )
    print("\nTotal counts in own_retrain (class | train | val | test):")
    tc = res["total_counts"]
    for cls in CLASSES:
        print(f"  {cls:6s} | {tc['train'][cls]:5d} | {tc['val'][cls]:5d} | {tc['test'][cls]:5d}")
    if res["warnings"]:
        print("\nNotes / skipped details:")
        for w in res["warnings"][:30]:
            print(f"  - {w}")
        if len(res["warnings"]) > 30:
            print(f"  ... ({len(res['warnings']) - 30} more)")
    if args.apply and args.make_zip is not None:
        print(f"\nCreated zip: {args.make_zip} ({res['zip_count']} images, max side {ZIP_MAX_SIDE_PX} px)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
