"""Create an aspect-ratio-preserving training copy with longest side 320 px, then zip it for Google Drive.

Keeps original files in training_data/splits/ completely untouched.
Uses fast libjpeg draft() DCT downscaling + 8 parallel workers.
"""

from __future__ import annotations

import argparse
import os
import shutil
import zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from PIL import Image, ImageOps

SPLITS = ("train", "val", "test")
CLASSES = ("10", "20", "50", "100", "200", "500", "other", "empty")
IMAGE_EXTS = {".jpg", ".jpeg", ".png", ".bmp", ".webp"}


def _resize_one(task: tuple[Path, Path, str, str, int]) -> tuple[str, str, Path]:
    src, dst_root, sp, cls, max_side = task
    dst = dst_root / sp / cls / f"{src.stem}.jpg"
    with Image.open(src) as im:
        if im.format == "JPEG":
            im.draft("RGB", (max_side * 2, max_side * 2))
        im = ImageOps.exif_transpose(im).convert("RGB")
        # Preserves aspect ratio so the longest side is at most 320 pixels (never distorts or upscales).
        im.thumbnail((max_side, max_side), Image.Resampling.BILINEAR)
        im.save(dst, format="JPEG", quality=90)
    return sp, cls, dst


def main() -> int:
    parser = argparse.ArgumentParser(description="Create a longest-side 320px copy of splits/ and zip it for Google Drive.")
    parser.add_argument("--splits", type=Path, default=Path(r"c:\projects\cashvision\training_data\splits"))
    parser.add_argument("--copy-dir", type=Path, default=Path(r"c:\projects\cashvision\training_data\splits_320"))
    parser.add_argument("--zip-out", type=Path, default=Path(r"c:\projects\cashvision\training_data\splits_320.zip"))
    parser.add_argument("--max-side", type=int, default=320)
    args = parser.parse_args()

    if args.copy_dir.exists():
        shutil.rmtree(args.copy_dir)
    for sp in SPLITS:
        for cls in CLASSES:
            (args.copy_dir / sp / cls).mkdir(parents=True, exist_ok=True)

    tasks: list[tuple[Path, Path, str, str, int]] = []
    for sp in SPLITS:
        for cls in CLASSES:
            d = args.splits / sp / cls
            if not d.is_dir():
                continue
            for p in sorted(d.iterdir()):
                if p.is_file() and p.suffix.lower() in IMAGE_EXTS:
                    tasks.append((p, args.copy_dir, sp, cls, args.max_side))

    workers = min(8, os.cpu_count() or 4)
    print(f"Resizing {len(tasks)} images (longest side <= {args.max_side}px, aspect ratio preserved) using {workers} workers ...", flush=True)

    counts = {c: {s: 0 for s in SPLITS} for c in CLASSES}
    written: list[tuple[str, str, Path]] = []
    with ThreadPoolExecutor(max_workers=workers) as pool:
        for i, res in enumerate(pool.map(_resize_one, tasks, chunksize=16), 1):
            sp, cls, dst = res
            counts[cls][sp] += 1
            written.append(res)
            if i % 2000 == 0:
                print(f"  Resized {i}/{len(tasks)} images ...", flush=True)

    print(f"Zipping {len(written)} resized images -> {args.zip_out} ...", flush=True)
    args.zip_out.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(args.zip_out, "w", compression=zipfile.ZIP_STORED) as zf:
        for sp, cls, dst in written:
            zf.write(dst, arcname=f"splits/{sp}/{cls}/{dst.name}")

    zip_mb = args.zip_out.stat().st_size / (1024 * 1024)
    print(f"\nCreated {args.copy_dir} and {args.zip_out} ({len(written)} images, {zip_mb:.1f} MB)")
    print(f"{'Class':8s} {'train':>7s} {'val':>7s} {'test':>7s} {'TOTAL':>7s}")
    totals = {s: 0 for s in SPLITS}
    for cls in CLASSES:
        tr, va, te = counts[cls]["train"], counts[cls]["val"], counts[cls]["test"]
        for s in SPLITS:
            totals[s] += counts[cls][s]
        print(f"{cls:8s} {tr:7d} {va:7d} {te:7d} {tr + va + te:7d}")
    print(f"{'TOTAL':8s} {totals['train']:7d} {totals['val']:7d} {totals['test']:7d} {sum(totals.values()):7d}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
