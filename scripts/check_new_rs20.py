"""Estimate how many new greenish-yellow Rs 20 notes are in splits/{train,val,test}/20/.

Important: color heuristics are ONLY an estimate (lighting, white balance, and Augmentor color
jitter can make old reddish-orange Rs 20 look yellow or new Rs 20 look dull). Always inspect
the generated sample contact sheets visually!
"""

from __future__ import annotations

import argparse
import colorsys
import csv
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from PIL import Image, ImageDraw

SPLITS = ("train", "val", "test")
IMAGE_EXTS = {".jpg", ".jpeg", ".png", ".bmp", ".webp"}


def classify_rs20_color(task: tuple[str, Path]) -> tuple[str, str, Path, float, float, float]:
    sp, p = task
    with Image.open(p) as im:
        if im.format == "JPEG":
            im.draft("RGB", (160, 160))
        im = im.convert("RGB")
        # Focus on the center 70% box where the banknote sits, shrunk to 64x64 for speed.
        w, h = im.size
        crop = im.crop((int(w * 0.15), int(h * 0.15), int(w * 0.85), int(h * 0.85))).resize((64, 64))
        pixels = list(crop.get_flattened_data()) if hasattr(crop, "get_flattened_data") else list(crop.getdata())

    green_yellow_weight = 0.0
    red_orange_weight = 0.0
    total_sat = 0.0
    sat_pixels = 0
    for r, g, b in pixels:
        hue, sat, val = colorsys.rgb_to_hsv(r / 255.0, g / 255.0, b / 255.0)
        if sat < 0.16 or val < 0.15:
            continue
        deg = hue * 360.0
        total_sat += sat
        sat_pixels += 1
        # New Rs 20 is fluorescent greenish-yellow (~48°..125°).
        # Old Rs 20 is reddish-orange / pinkish-brown (< 32° or > 330°).
        if 48.0 <= deg <= 125.0:
            green_yellow_weight += sat
        elif deg <= 32.0 or deg >= 330.0:
            red_orange_weight += sat

    total_w = green_yellow_weight + red_orange_weight
    gy_share = (green_yellow_weight / total_w) if total_w > 0 else 0.0
    ro_share = (red_orange_weight / total_w) if total_w > 0 else 0.0
    avg_sat = (total_sat / sat_pixels) if sat_pixels else 0.0

    if sat_pixels >= 120 and gy_share >= 0.65:
        bucket = "likely_new_greenish_yellow"
    elif sat_pixels >= 120 and ro_share >= 0.65:
        bucket = "likely_old_red_orange"
    else:
        bucket = "uncertain"
    return sp, bucket, p, gy_share, ro_share, avg_sat


def save_contact_sheet(items: list[tuple[str, Path]], out_path: Path, max_items: int = 36, cols: int = 6, tile: int = 130) -> None:
    sample = items[:max_items]
    if not sample:
        return
    rows = (len(sample) + cols - 1) // cols
    canvas = Image.new("RGB", (cols * tile, rows * tile), (255, 255, 255))
    draw = ImageDraw.Draw(canvas)
    for idx, (label, path) in enumerate(sample):
        r, c = divmod(idx, cols)
        try:
            with Image.open(path) as im:
                if im.format == "JPEG":
                    im.draft("RGB", (tile * 2, tile * 2))
                im = im.convert("RGB")
                im.thumbnail((tile - 4, tile - 16))
                x = c * tile + (tile - im.width) // 2
                y = r * tile + 14 + (tile - 16 - im.height) // 2
                canvas.paste(im, (x, y))
        except Exception:
            draw.rectangle([c * tile, r * tile, (c + 1) * tile, (r + 1) * tile], fill=(255, 0, 0))
        draw.text((c * tile + 2, r * tile + 1), label[:20], fill=(0, 0, 0))
    canvas.save(out_path, format="JPEG", quality=85)


def main() -> int:
    parser = argparse.ArgumentParser(description="Check how many new greenish-yellow Rs 20 notes exist per split.")
    parser.add_argument("--splits", type=Path, default=Path(r"c:\projects\cashvision\training_data\splits"))
    parser.add_argument("--out", type=Path, default=Path(r"c:\projects\cashvision\training_data\public_metadata\rs20_check"))
    args = parser.parse_args()

    args.out.mkdir(parents=True, exist_ok=True)
    tasks: list[tuple[str, Path]] = []
    for sp in SPLITS:
        d = args.splits / sp / "20"
        if d.is_dir():
            for p in sorted(d.iterdir()):
                if p.is_file() and p.suffix.lower() in IMAGE_EXTS:
                    tasks.append((sp, p))

    print(f"Scanning {len(tasks)} Rs 20 images across train/val/test ...", flush=True)
    with ThreadPoolExecutor(max_workers=8) as pool:
        results = list(pool.map(classify_rs20_color, tasks, chunksize=16))

    counts: dict[str, Counter[str]] = {sp: Counter() for sp in SPLITS}
    by_dataset: dict[str, Counter[str]] = {}
    samples: dict[str, list[tuple[str, Path]]] = {
        "likely_new_greenish_yellow": [],
        "likely_old_red_orange": [],
        "uncertain": [],
    }
    rows = []
    for sp, bucket, p, gy, ro, avg_sat in results:
        counts[sp][bucket] += 1
        ds = p.name.split("__", 1)[0]
        by_dataset.setdefault(ds, Counter())[bucket] += 1
        samples[bucket].append((f"{sp}:{ds[:10]}:{int(gy*100)}%", p))
        rows.append([sp, bucket, ds, p.name, f"{gy:.3f}", f"{ro:.3f}", f"{avg_sat:.3f}"])

    # Sort greenish-yellow samples by highest greenish-yellow score so we inspect the strongest candidates first.
    samples["likely_new_greenish_yellow"].sort(key=lambda x: int(x[0].split(":")[-1].rstrip("%")), reverse=True)

    with (args.out / "rs20_color_report.csv").open("w", newline="", encoding="utf-8") as fh:
        w = csv.writer(fh)
        w.writerow(["split", "estimate", "dataset", "filename", "green_yellow_share", "red_orange_share", "avg_saturation"])
        w.writerows(rows)

    print("\n=== RS 20 COLOR ESTIMATE BY SPLIT (visual check required!) ===")
    print(f"{'Split':8s} {'likely_new_GY':>15s} {'likely_old_RO':>15s} {'uncertain':>12s} {'TOTAL':>8s}")
    tot = Counter()
    for sp in SPLITS:
        c = counts[sp]
        tot.update(c)
        print(f"{sp:8s} {c['likely_new_greenish_yellow']:15d} {c['likely_old_red_orange']:15d} {c['uncertain']:12d} {sum(c.values()):8d}")
    print(f"{'TOTAL':8s} {tot['likely_new_greenish_yellow']:15d} {tot['likely_old_red_orange']:15d} {tot['uncertain']:12d} {sum(tot.values()):8d}")

    print("\n=== BY DATASET ===")
    for ds, c in sorted(by_dataset.items()):
        print(f"  {ds:28s}: new_GY={c['likely_new_greenish_yellow']:4d}, old_RO={c['likely_old_red_orange']:4d}, uncertain={c['uncertain']:4d}")

    for bucket, fname in (
        ("likely_new_greenish_yellow", "rs20_likely_new_greenish_yellow.jpg"),
        ("likely_old_red_orange", "rs20_likely_old_red_orange.jpg"),
        ("uncertain", "rs20_uncertain.jpg"),
    ):
        out_img = args.out / fname
        save_contact_sheet(samples[bucket], out_img, max_items=36, cols=6, tile=130)
        if out_img.exists():
            print(f"Saved sample sheet: {out_img} ({min(36, len(samples[bucket]))} samples)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
