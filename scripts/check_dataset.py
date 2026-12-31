"""Check CashVision dataset splits for missing classes, corrupt images, duplicates, and train/test overlap.

Expected layout (PRD section 7):
  <splits>/
    train/  10 20 50 100 200 500 other empty
    val/    10 20 50 100 200 500 other empty
    test/   10 20 50 100 200 500 other empty

Exits 0 when all critical checks pass, 1 when any critical failure is found.
"""

from __future__ import annotations

import argparse
import hashlib
import re
from collections import defaultdict
from pathlib import Path

SPLITS = ("train", "val", "test")
CLASSES = ("10", "20", "50", "100", "200", "500", "other", "empty")
IMAGE_EXTS = {".jpg", ".jpeg", ".png", ".bmp", ".webp"}
MIN_WARN = {"train": 30, "val": 10, "test": 10}

try:
    from PIL import Image  # type: ignore
    HAS_PIL = True
except ImportError:
    HAS_PIL = False


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def is_readable_image(path: Path) -> tuple[bool, str]:
    try:
        size = path.stat().st_size
        if size == 0:
            return False, "zero_bytes"
        with path.open("rb") as fh:
            header = fh.read(16)
        if HAS_PIL:
            with Image.open(path) as img:
                img.verify()
            return True, "ok_pil"
        # Lightweight header check when Pillow is not installed.
        if (
            header.startswith(b"\xff\xd8\xff")
            or header.startswith(b"\x89PNG\r\n\x1a\n")
            or header.startswith(b"BM")
            or (header.startswith(b"RIFF") and header[8:12] == b"WEBP")
        ):
            return True, "ok_header"
        return False, "unknown_image_header"
    except Exception as exc:  # noqa: BLE001
        return False, f"corrupt:{exc}"


def dhash(path: Path, hash_size: int = 8) -> int | None:
    if not HAS_PIL:
        return None
    try:
        with Image.open(path) as img:
            if img.format == "JPEG":
                img.draft("L", ((hash_size + 1) * 4, hash_size * 4))
            gray = img.convert("L").resize((hash_size + 1, hash_size))
            pixels = list(gray.get_flattened_data()) if hasattr(gray, "get_flattened_data") else list(gray.getdata())
        bits = 0
        for row in range(hash_size):
            row_start = row * (hash_size + 1)
            for col in range(hash_size):
                bits = (bits << 1) | (1 if pixels[row_start + col] > pixels[row_start + col + 1] else 0)
        return bits
    except Exception:  # noqa: BLE001
        return None


def note_session_key(filename: str) -> str | None:
    """Detect user-labeled physical note IDs like 'own_noteA_front_01.jpg'."""
    match = re.search(r"(note[a-z0-9_-]+)", filename, re.IGNORECASE)
    return match.group(1).lower() if match else None


def check_dataset(splits_dir: Path, near_dup_distance: int = 4, skip_dhash: bool = False) -> dict[str, list[str]]:
    errors: list[str] = []
    warnings: list[str] = []

    if not splits_dir.exists():
        return {"errors": [f"Splits folder does not exist: {splits_dir}"], "warnings": []}

    sha_locations: dict[str, list[tuple[str, str, Path]]] = defaultdict(list)
    dhash_entries: list[tuple[str, str, Path, int]] = []
    note_id_splits: dict[str, set[str]] = defaultdict(set)

    print(f"Checking dataset splits under: {splits_dir}")
    print(f"Pillow available (full corrupt & near-duplicate check): {'YES' if HAS_PIL else 'NO (install with: pip install pillow)'}\n")

    for split in SPLITS:
        split_dir = splits_dir / split
        if not split_dir.is_dir():
            errors.append(f"Missing split folder: {split}/")
            continue
        print(f"--- {split.upper()} ---")
        for cls in CLASSES:
            cls_dir = split_dir / cls
            if not cls_dir.is_dir():
                errors.append(f"Missing class folder: {split}/{cls}/")
                print(f"  {cls:8s}: MISSING")
                continue

            images = [p for p in sorted(cls_dir.rglob("*")) if p.is_file() and p.suffix.lower() in IMAGE_EXTS]
            non_images = [p for p in sorted(cls_dir.rglob("*")) if p.is_file() and p.suffix.lower() not in IMAGE_EXTS]
            if non_images:
                warnings.append(f"{split}/{cls}/ has {len(non_images)} non-image file(s) that will be ignored.")
            if not images:
                errors.append(f"Empty class folder: {split}/{cls}/ (0 images)")
                print(f"  {cls:8s}: 0 images (FAIL)")
                continue

            print(f"  {cls:8s}: {len(images):5d} images")
            if len(images) < MIN_WARN[split]:
                warnings.append(f"Low image count in {split}/{cls}/: {len(images)} (recommend >= {MIN_WARN[split]}).")

            for img_path in images:
                ok, status = is_readable_image(img_path)
                if not ok:
                    errors.append(f"Unreadable image {split}/{cls}/{img_path.name} ({status})")
                    continue
                digest = sha256_file(img_path)
                sha_locations[digest].append((split, cls, img_path))

                nid = note_session_key(img_path.name)
                if nid:
                    note_id_splits[nid].add(split)

                if HAS_PIL and not skip_dhash:
                    dh = dhash(img_path)
                    if dh is not None:
                        dhash_entries.append((split, cls, img_path, dh))

    # Exact duplicate & cross-split leakage checks.
    within_dups = 0
    cross_split_dups = 0
    for digest, locs in sha_locations.items():
        if len(locs) < 2:
            continue
        unique_splits = {loc[0] for loc in locs}
        sample = ", ".join(f"{s}/{c}/{p.name}" for s, c, p in locs[:4])
        if len(unique_splits) > 1:
            cross_split_dups += 1
            errors.append(f"TRAIN/VAL/TEST OVERLAP (exact duplicate sha256={digest[:10]}): {sample}")
        else:
            within_dups += 1
            if within_dups <= 20:
                warnings.append(f"Duplicate inside {next(iter(unique_splits))}: {sample}")
    if within_dups > 20:
        warnings.append(f"...and {within_dups - 20} more within-split exact duplicate group(s).")

    # Note ID cross-split warning.
    for nid, found_splits in sorted(note_id_splits.items()):
        if len(found_splits) > 1:
            warnings.append(f"Physical note ID '{nid}' appears in multiple splits {sorted(found_splits)} — check for leakage!")

    # Near-duplicate cross-split check (only if Pillow is installed; cap pairs to keep runtime fast).
    near_matches = 0
    if HAS_PIL and not skip_dhash and len(dhash_entries) <= 4000:
        for i in range(len(dhash_entries)):
            s1, c1, p1, h1 = dhash_entries[i]
            for j in range(i + 1, len(dhash_entries)):
                s2, c2, p2, h2 = dhash_entries[j]
                if s1 == s2:
                    continue
                if (h1 ^ h2).bit_count() <= near_dup_distance:
                    near_matches += 1
                    if near_matches <= 20:
                        warnings.append(f"Near-duplicate across splits: {s1}/{c1}/{p1.name} <-> {s2}/{c2}/{p2.name}")
    elif HAS_PIL and not skip_dhash:
        warnings.append(f"Skipped pairwise near-duplicate scan ({len(dhash_entries)} images > 4000 cap); exact SHA-256 check still ran.")

    print("\n=== SUMMARY ===")
    print(f"  Errors (FAIL):   {len(errors)}")
    print(f"  Warnings:        {len(warnings)}")
    print(f"  Exact cross-split overlaps: {cross_split_dups}")
    print(f"  Exact within-split dup groups: {within_dups}")
    if HAS_PIL and not skip_dhash and len(dhash_entries) <= 4000:
        print(f"  Near-duplicate cross-split warnings: {near_matches}")
    elif skip_dhash:
        print("  Near-duplicate check: SKIPPED (--skip-dhash)")
    elif not HAS_PIL:
        print("  Near-duplicate check: NOT RUN (Pillow not installed)")
    else:
        print(f"  Near-duplicate check: SKIPPED ({len(dhash_entries)} images > 4000 cap)")

    if errors:
        print("\nFAILURES:")
        for e in errors[:50]:
            print(f"  [FAIL] {e}")
    if warnings:
        print("\nWARNINGS:")
        for w in warnings[:30]:
            print(f"  [WARN] {w}")

    return {"errors": errors, "warnings": warnings}


def main() -> int:
    parser = argparse.ArgumentParser(description="Check CashVision train/val/test folders for errors and leakage.")
    parser.add_argument("--splits", type=Path, required=True, help="Path to splits folder containing train/, val/, test/")
    parser.add_argument("--near-distance", type=int, default=4, help="Max dHash Hamming distance for near-duplicate warning (default 4)")
    parser.add_argument("--skip-dhash", action="store_true", help="Skip dHash computation on very large datasets (exact SHA-256 still runs).")
    args = parser.parse_args()

    result = check_dataset(args.splits, near_dup_distance=args.near_distance, skip_dhash=args.skip_dhash)
    return 1 if result["errors"] else 0


if __name__ == "__main__":
    raise SystemExit(main())
