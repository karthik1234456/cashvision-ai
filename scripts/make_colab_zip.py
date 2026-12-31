"""Create a fast-upload resized copy of splits/ (splits_colab.zip) for Google Colab training.

Keeps train/val/test splits and all 8 classes identical to training_data/splits/.
Never modifies or deletes any original file in training_data/splits/.
Uses JPEG draft() DCT scaling + parallel workers for speed.
"""

from __future__ import annotations

import argparse
import io
import os
import zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from PIL import Image, ImageOps

SPLITS = ("train", "val", "test")
CLASSES = ("10", "20", "50", "100", "200", "500", "other", "empty")
IMAGE_EXTS = {".jpg", ".jpeg", ".png", ".bmp", ".webp"}


def _encode_one(task: tuple[Path, str, int, int]) -> tuple[str, str, str, bytes]:
    p, sp, cls_idx, max_side = task
    cls = CLASSES[cls_idx]
    with Image.open(p) as im:
        if im.format == "JPEG":
            # Fast libjpeg DCT downscale before full RGB decode (keeps >= 2x target resolution).
            im.draft("RGB", (max_side * 2, max_side * 2))
        im = ImageOps.exif_transpose(im).convert("RGB")
        # Center-crop & resize to match Android LiteRtNoteClassifier.centerCropAndScale identically!
        im = ImageOps.fit(im, (max_side, max_side), method=Image.Resampling.BILINEAR)
        buf = io.BytesIO()
        im.save(buf, format="JPEG", quality=90)
    return sp, cls, f"splits/{sp}/{cls}/{p.stem}.jpg", buf.getvalue()


def build_colab_zip(splits_dir: Path, out_zip: Path, max_side: int = 256, workers: int = 0) -> dict[str, dict[str, int]]:
    out_zip.parent.mkdir(parents=True, exist_ok=True)
    counts: dict[str, dict[str, int]] = {c: {s: 0 for s in SPLITS} for c in CLASSES}
    tasks: list[tuple[Path, str, int, int]] = []
    for sp in SPLITS:
        for cls_idx, cls in enumerate(CLASSES):
            src_dir = splits_dir / sp / cls
            if not src_dir.is_dir():
                continue
            for p in sorted(src_dir.iterdir()):
                if p.is_file() and p.suffix.lower() in IMAGE_EXTS:
                    tasks.append((p, sp, cls_idx, max_side))

    n_workers = workers if workers > 0 else min(8, (os.cpu_count() or 4))
    print(f"Packaging {len(tasks)} images at {max_side}x{max_side} using {n_workers} workers ...", flush=True)

    total = 0
    with zipfile.ZipFile(out_zip, "w", compression=zipfile.ZIP_STORED) as zf:
        with ThreadPoolExecutor(max_workers=n_workers) as pool:
            for sp, cls, arcname, data in pool.map(_encode_one, tasks, chunksize=16):
                zf.writestr(arcname, data)
                counts[cls][sp] += 1
                total += 1
                if total % 1500 == 0:
                    print(f"  Packaged {total}/{len(tasks)} images ...", flush=True)

    size_mb = out_zip.stat().st_size / (1024 * 1024)
    print(f"\nCreated {out_zip} ({total} images, {size_mb:.1f} MB)")
    print(f"{'Class':8s} {'train':>7s} {'val':>7s} {'test':>7s} {'TOTAL':>7s}")
    for cls in CLASSES:
        tr, va, te = counts[cls]["train"], counts[cls]["val"], counts[cls]["test"]
        print(f"{cls:8s} {tr:7d} {va:7d} {te:7d} {tr + va + te:7d}")
    return counts


def main() -> int:
    parser = argparse.ArgumentParser(description="Build a compact splits_colab.zip for fast Google Drive upload.")
    parser.add_argument("--splits", type=Path, default=Path(r"c:\projects\cashvision\training_data\splits"))
    parser.add_argument("--out", type=Path, default=Path(r"c:\projects\cashvision\training_data\splits_colab.zip"))
    parser.add_argument("--size", type=int, default=256)
    parser.add_argument("--workers", type=int, default=0)
    args = parser.parse_args()
    build_colab_zip(args.splits, args.out, max_side=args.size, workers=args.workers)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
