#!/usr/bin/env python3
"""
Generate extra composite training images strictly from the TRAIN split ONLY.

What it adds (to teach real-world robustness while keeping note values readable):
- Notes (10, 20, 50, 100, 200, 500) pasted onto varied TRAIN-only backgrounds
  (train/empty and train/other scenes, simulating clutter around the note).
- Random rotation (never horizontally flipped, so numbers/text never mirror).
- Random dimming/brightness and warm/cool indoor lighting tint.
- Random mild defocus/motion blur and subtle camera sensor noise.
- Optional hand-like finger/thumb occlusion entering from ONE outer edge or
  bottom corner ONLY (leaving the center and majority of the note visible).
- Extra dimmed/blurred/rotated/palm-edge images for train/empty and train/other.
- Automatically includes own_retrain/train/ phone photos if present.

Strict leakage guarantee:
- NEVER reads val/ or test/ for foreground notes or backgrounds.
- Copies val/ and test/ byte-for-byte unchanged, then verifies SHA-256 equality.
- Writes augmentation_manifest.csv recording every train-only source file used.
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import os
import random
import shutil
import zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from typing import Dict, List, Optional, Tuple

from PIL import Image, ImageDraw, ImageEnhance, ImageFilter, ImageOps

SPLITS = ("train", "val", "test")
NOTE_CLASSES = ("10", "20", "50", "100", "200", "500")
CLASSES = ("10", "20", "50", "100", "200", "500", "other", "empty")
IMAGE_EXTS = {".jpg", ".jpeg", ".png", ".bmp", ".webp"}

# Realistic range of Indian skin tones (RGB) for synthetic finger/thumb edges.
SKIN_TONES: Tuple[Tuple[int, int, int], ...] = (
    (112, 74, 52),
    (138, 94, 66),
    (160, 114, 82),
    (182, 134, 98),
    (198, 154, 118),
    (96, 62, 44),
)

# Extra smooth plain desk/wall/cloth fallback tones blended subtly on some empty shots.
PLAIN_BG_TONES: Tuple[Tuple[int, int, int], ...] = (
    (74, 56, 42),
    (128, 112, 92),
    (48, 52, 60),
    (185, 180, 168),
    (82, 64, 58),
    (60, 74, 66),
)


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def list_images(folder: Path) -> List[Path]:
    if not folder.is_dir():
        return []
    return sorted(p for p in folder.iterdir() if p.is_file() and p.suffix.lower() in IMAGE_EXTS)


def looks_like_new_rs20_greenish(path: Path) -> bool:
    """Quick HSV check so new greenish-yellow Rs 20 notes get extra augmentation coverage."""
    try:
        with Image.open(path) as im:
            small = im.convert("HSV").resize((48, 48))
            px = list(small.get_flattened_data()) if hasattr(small, "get_flattened_data") else list(small.getdata())
        greenish = sum(1 for h, s, v in px if 32 <= h <= 78 and s >= 45 and v >= 60)
        return (greenish / len(px)) >= 0.22
    except Exception:
        return False


def is_safe_note_background(path: Path) -> bool:
    """
    Allow ONLY non-money COCO scenes from train/other/ (never Rs 2000 notes!)
    and plain surfaces from train/empty/ or user own_retrain/train/empty/.
    """
    name = path.name.lower()
    parent = path.parent.name.lower()
    if parent == "empty":
        return True
    if parent == "other":
        # Public dataset Rs 2000 notes come from Indian Currency datasets; COCO scenes are non-money.
        return name.startswith("coco_val2017_")
    return False


def has_clean_note_content(path: Path) -> bool:
    """Reject Augmentor-padded images with huge blank white/black borders so pasted notes stay readable."""
    try:
        with Image.open(path) as im:
            gray = im.convert("L").resize((48, 48))
            px = list(gray.get_flattened_data()) if hasattr(gray, "get_flattened_data") else list(gray.getdata())
        very_dark = sum(1 for v in px if v <= 12) / len(px)
        very_bright = sum(1 for v in px if v >= 242) / len(px)
        return very_dark < 0.25 and very_bright < 0.28
    except Exception:
        return False


def prepare_background(bg_path: Optional[Path], size: int, rng: random.Random, full_frame: bool = False) -> Image.Image:
    if bg_path is not None:
        with Image.open(bg_path) as raw:
            im = ImageOps.exif_transpose(raw).convert("RGB")
        # Random square crop / cover resize to canvas size.
        w, h = im.size
        min_side = min(w, h)
        crop_side = min_side if full_frame else int(min_side * rng.uniform(0.85, 1.0))
        crop_side = max(16, min(crop_side, min_side))
        left = rng.randint(0, max(0, w - crop_side))
        top = rng.randint(0, max(0, h - crop_side))
        bg = im.crop((left, top, left + crop_side, top + crop_side)).resize((size, size), Image.Resampling.BILINEAR)
        if rng.random() < 0.5:
            bg = bg.rotate(rng.choice((90, 180, 270)), expand=False)
        # Slightly soften busy backgrounds so the note stands out clearly like a real camera focus plane.
        if rng.random() < 0.65:
            bg = bg.filter(ImageFilter.GaussianBlur(radius=rng.uniform(0.4, 1.8)))
    else:
        base = rng.choice(PLAIN_BG_TONES)
        bg = Image.new("RGB", (size, size), base)
        draw = ImageDraw.Draw(bg)
        for _ in range(18):
            x0, y0 = rng.randint(-40, size), rng.randint(-40, size)
            x1, y1 = x0 + rng.randint(30, 140), y0 + rng.randint(30, 140)
            delta = rng.randint(-22, 22)
            col = tuple(max(0, min(255, c + delta)) for c in base)
            draw.ellipse((x0, y0, x1, y1), fill=col)
        bg = bg.filter(ImageFilter.GaussianBlur(radius=rng.uniform(2.0, 5.0)))
    return bg


def rotate_no_black_corners(im: Image.Image, angle: float) -> Image.Image:
    """Rotate and crop the largest safe interior square so zero black triangles appear."""
    w, h = im.size
    side = min(w, h)
    rotated = im.rotate(angle, resample=Image.Resampling.BILINEAR, expand=False)
    # Safe crop factor for arbitrary angle <= 35 deg: ~0.707 guarantees zero exposed corners.
    rad = abs(angle) * 3.14159265 / 180.0
    import math
    denom = math.cos(rad) + math.sin(rad)
    safe = max(16, int(side / max(1.0, denom)))
    left = (w - safe) // 2
    top = (h - safe) // 2
    return rotated.crop((left, top, left + safe, top + safe)).resize((w, h), Image.Resampling.BILINEAR)


def apply_lighting_and_blur(
    im: Image.Image,
    rng: random.Random,
    dim_prob: float = 0.65,
    blur_prob: float = 0.55,
) -> Tuple[Image.Image, List[str]]:
    ops: List[str] = []

    # Brightness: lean toward dim indoor lighting while keeping note values clearly readable.
    if rng.random() < dim_prob:
        b_factor = rng.uniform(0.52, 0.84)
        im = ImageEnhance.Brightness(im).enhance(b_factor)
        ops.append(f"dim({b_factor:.2f})")
    else:
        b_factor = rng.uniform(0.88, 1.20)
        im = ImageEnhance.Brightness(im).enhance(b_factor)
        ops.append(f"bright({b_factor:.2f})")

    # Contrast tweak
    c_factor = rng.uniform(0.78, 1.18)
    im = ImageEnhance.Contrast(im).enhance(c_factor)

    # Warm bulb / cool shade color tint (subtle, never destroys denomination color cues).
    if rng.random() < 0.45:
        r, g, b = im.split()
        if rng.random() < 0.65:
            # Warm indoor yellow bulb
            r = r.point(lambda x: min(255, int(x * 1.09)))
            b = b.point(lambda x: int(x * 0.90))
            ops.append("warm_tint")
        else:
            # Cool evening shade
            r = r.point(lambda x: int(x * 0.91))
            b = b.point(lambda x: min(255, int(x * 1.09)))
            ops.append("cool_tint")
        im = Image.merge("RGB", (r, g, b))

    # Mild defocus / motion blur
    if rng.random() < blur_prob:
        radius = rng.uniform(0.55, 1.55)
        im = im.filter(ImageFilter.GaussianBlur(radius=radius))
        ops.append(f"blur({radius:.2f})")

    # Subtle sensor grain
    if rng.random() < 0.35:
        sigma = rng.uniform(3.0, 9.0)
        im = Image.blend(
            im,
            Image.effect_noise(im.size, sigma).convert("RGB"),
            alpha=rng.uniform(0.04, 0.10),
        )
        ops.append("grain")

    return im, ops


def draw_hand_occlusion(
    canvas: Image.Image,
    note_box: Optional[Tuple[int, int, int, int]],
    rng: random.Random,
    is_empty: bool = False,
) -> str:
    """
    Draws 1 or 2 rounded finger/thumb silhouettes with soft shadow entering ONLY from
    an outer edge or bottom corner so the note value in the middle stays readable.
    """
    w, h = canvas.size
    overlay = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    shadow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    od = ImageDraw.Draw(overlay)
    sd = ImageDraw.Draw(shadow)

    base_skin = rng.choice(SKIN_TONES)
    darker = tuple(max(0, c - 26) for c in base_skin) + (255,)
    skin_rgba = base_skin + (255,)
    nail_rgba = (
        min(255, base_skin[0] + 38),
        min(255, base_skin[1] + 32),
        min(255, base_skin[2] + 28),
        220,
    )

    if note_box is not None:
        nx0, ny0, nx1, ny1 = note_box
        nw = nx1 - nx0
        nh = ny1 - ny0
    else:
        nx0, ny0, nx1, ny1 = w // 6, h // 6, w * 5 // 6, h * 5 // 6
        nw, nh = nx1 - nx0, ny1 - ny0

    # Restrict occlusion strictly to an outer edge strip (~13-22% depth) or one thumb corner.
    side = rng.choice(("bottom_left", "bottom_right", "left_edge", "right_edge", "bottom_edge"))
    num_fingers = 1 if is_empty or rng.random() < 0.55 else 2

    def capsule(draw_obj, p0, p1, radius, color):
        draw_obj.line([p0, p1], fill=color, width=int(radius * 2))
        for cx, cy in (p0, p1):
            draw_obj.ellipse((cx - radius, cy - radius, cx + radius, cy + radius), fill=color)

    for k in range(num_fingers):
        f_rad = max(10, int(w * rng.uniform(0.042, 0.062)))
        offset = k * int(f_rad * 2.1)
        if side == "bottom_left":
            start = (max(0, nx0 - f_rad), h + f_rad)
            end = (nx0 + int(nw * rng.uniform(0.10, 0.19)) + offset, ny1 - int(nh * rng.uniform(0.06, 0.16)))
        elif side == "bottom_right":
            start = (min(w, nx1 + f_rad), h + f_rad)
            end = (nx1 - int(nw * rng.uniform(0.10, 0.19)) - offset, ny1 - int(nh * rng.uniform(0.06, 0.16)))
        elif side == "left_edge":
            fy = ny0 + int(nh * rng.uniform(0.40, 0.76)) + (offset if k == 0 else -offset // 2)
            start = (-f_rad, fy + rng.randint(-10, 10))
            end = (nx0 + int(nw * rng.uniform(0.08, 0.16)), fy)
        elif side == "right_edge":
            fy = ny0 + int(nh * rng.uniform(0.40, 0.76)) + (offset if k == 0 else -offset // 2)
            start = (w + f_rad, fy + rng.randint(-10, 10))
            end = (nx1 - int(nw * rng.uniform(0.08, 0.16)), fy)
        else:  # bottom_edge
            fx = nx0 + int(nw * rng.uniform(0.26, 0.62)) + offset
            start = (fx + rng.randint(-10, 10), h + f_rad)
            end = (fx, ny1 - int(nh * rng.uniform(0.08, 0.17)))

        # Soft shadow directly beneath the finger (no harsh cartoon outline).
        capsule(sd, (start[0] + 3, start[1] + 4), (end[0] + 3, end[1] + 4), f_rad + 1, (0, 0, 0, 82))
        capsule(od, start, end, f_rad, skin_rgba)
        capsule(od, (start[0], start[1]), (end[0], end[1]), max(4, f_rad - 3), tuple(min(255, c + 12) for c in base_skin) + (200,))
        # Soft fingertip highlight on ~35% of fingers.
        if rng.random() < 0.35:
            nr = max(4, int(f_rad * 0.42))
            od.ellipse((end[0] - nr, end[1] - nr, end[0] + nr, end[1] + nr), fill=(nail_rgba[0], nail_rgba[1], nail_rgba[2], 140))

    overlay = overlay.filter(ImageFilter.GaussianBlur(radius=0.9))
    shadow = shadow.filter(ImageFilter.GaussianBlur(radius=4.0))
    composed = Image.alpha_composite(canvas.convert("RGBA"), shadow)
    composed = Image.alpha_composite(composed, overlay)
    return side, composed.convert("RGB")


def generate_one_note(
    task: tuple,
) -> dict:
    cls, idx, note_path, bg_path, dst_path, canvas_size, seed = task
    rng = random.Random(seed)
    bg = prepare_background(bg_path, canvas_size, rng)

    with Image.open(note_path) as raw:
        note = ImageOps.exif_transpose(raw).convert("RGB")

    # Gentle inner trim only (keeps 92-100% of note photo intact so denominations are never cut).
    nw, nh = note.size
    trim_x = int(nw * rng.uniform(0.0, 0.04))
    trim_y = int(nh * rng.uniform(0.0, 0.04))
    if nw - 2 * trim_x >= 32 and nh - 2 * trim_y >= 32:
        note = note.crop((trim_x, trim_y, nw - trim_x, nh - trim_y))

    # Scale note so it fills ~68-88% of the square frame (value stays clear, clutter surrounds edges).
    target_long = int(canvas_size * rng.uniform(0.68, 0.88))
    note.thumbnail((target_long, target_long), Image.Resampling.BILINEAR)

    # Rotate WITHOUT horizontal flip (preserves readable digits & text).
    if rng.random() < 0.35:
        base_angle = rng.choice((0, 90, 180, 270))
        angle = base_angle + rng.uniform(-28, 28)
    else:
        angle = rng.uniform(-35, 35)

    # Rounded mask so pasted edges blend gently instead of harsh raw corners.
    mask = Image.new("L", note.size, 0)
    md = ImageDraw.Draw(mask)
    md.rounded_rectangle((0, 0, note.width - 1, note.height - 1), radius=max(4, min(note.size) // 24), fill=255)

    rgba_note = note.convert("RGBA")
    rgba_note.putalpha(mask)
    rotated = rgba_note.rotate(angle, resample=Image.Resampling.BILINEAR, expand=True)

    # Place centered with small jitter so the note remains inside the guide box zone.
    max_jx = max(0, (canvas_size - rotated.width) // 2)
    max_jy = max(0, (canvas_size - rotated.height) // 2)
    jx = rng.randint(-min(max_jx, int(canvas_size * 0.08)), min(max_jx, int(canvas_size * 0.08)))
    jy = rng.randint(-min(max_jy, int(canvas_size * 0.08)), min(max_jy, int(canvas_size * 0.08)))
    px = (canvas_size - rotated.width) // 2 + jx
    py = (canvas_size - rotated.height) // 2 + jy

    # Soft drop shadow under note
    alpha_ch = rotated.getchannel("A")
    sh = Image.new("RGBA", bg.size, (0, 0, 0, 0))
    sh_patch = Image.new("RGBA", rotated.size, (0, 0, 0, 85))
    sh_patch.putalpha(alpha_ch.point(lambda a: int(a * 0.45)))
    sh.paste(sh_patch, (px + 4, py + 5), sh_patch)
    sh = sh.filter(ImageFilter.GaussianBlur(radius=3.0))
    composed = Image.alpha_composite(bg.convert("RGBA"), sh)
    composed.paste(rotated, (px, py), rotated)
    out = composed.convert("RGB")

    # Clamped bounding box of placed note inside canvas for edge-only hand occlusion.
    note_box = (
        max(0, px),
        max(0, py),
        min(canvas_size, px + rotated.width),
        min(canvas_size, py + rotated.height),
    )

    ops = [f"rot({angle:.0f})", f"scale({target_long})"]
    if rng.random() < 0.60:
        side, out = draw_hand_occlusion(out, note_box, rng, is_empty=False)
        ops.append(f"hand({side})")

    out, light_ops = apply_lighting_and_blur(out, rng)
    ops.extend(light_ops)

    dst_path.parent.mkdir(parents=True, exist_ok=True)
    out.save(dst_path, format="JPEG", quality=rng.randint(76, 92))
    return {
        "class": cls,
        "output_file": dst_path.name,
        "fg_source": str(note_path),
        "bg_source": str(bg_path) if bg_path is not None else "synthetic_plain",
        "ops": ";".join(ops),
    }


def generate_one_non_note(task: tuple) -> dict:
    cls, idx, src_path, dst_path, canvas_size, seed = task
    rng = random.Random(seed)
    im = prepare_background(src_path, canvas_size, rng, full_frame=(cls == "other"))
    ops = ["crop_resize"]
    if rng.random() < 0.50:
        angle = rng.uniform(-30, 30)
        im = rotate_no_black_corners(im, angle)
        ops.append(f"rot_safe({angle:.0f})")
    if cls == "empty" and rng.random() < 0.45:
        side, im = draw_hand_occlusion(im, None, rng, is_empty=True)
        ops.append(f"hand({side})")
    elif cls == "other" and rng.random() < 0.30:
        side, im = draw_hand_occlusion(im, None, rng, is_empty=False)
        ops.append(f"hand({side})")
    im, light_ops = apply_lighting_and_blur(im, rng, dim_prob=0.65, blur_prob=0.55)
    ops.extend(light_ops)
    dst_path.parent.mkdir(parents=True, exist_ok=True)
    im.save(dst_path, format="JPEG", quality=rng.randint(76, 92))
    return {
        "class": cls,
        "output_file": dst_path.name,
        "fg_source": str(src_path),
        "bg_source": "self",
        "ops": ";".join(ops),
    }


def build_augmented_dataset(
    base_splits: Path,
    out_splits: Path,
    own_retrain: Optional[Path] = None,
    per_note_aug: int = 400,
    empty_aug: int = 350,
    other_aug: int = 300,
    canvas_size: int = 320,
    seed: int = 42,
    zip_out: Optional[Path] = None,
) -> Dict[str, object]:
    rng = random.Random(seed)

    # Validate inputs strictly
    for sp in SPLITS:
        for cls in CLASSES:
            if not (base_splits / sp / cls).is_dir():
                raise FileNotFoundError(f"Missing required folder: {base_splits / sp / cls}")

    if out_splits.exists():
        shutil.rmtree(out_splits)
    for sp in SPLITS:
        for cls in CLASSES:
            (out_splits / sp / cls).mkdir(parents=True, exist_ok=True)

    # 1. Copy base TRAIN, VAL, TEST identically (val & test are NEVER modified or used for augmentation!).
    copied_counts: Dict[str, Dict[str, int]] = {sp: {c: 0 for c in CLASSES} for sp in SPLITS}
    val_test_hashes: Dict[str, str] = {}
    for sp in SPLITS:
        for cls in CLASSES:
            for src in list_images(base_splits / sp / cls):
                dst = out_splits / sp / cls / src.name
                shutil.copy2(src, dst)
                copied_counts[sp][cls] += 1
                if sp in ("val", "test"):
                    val_test_hashes[f"{sp}/{cls}/{src.name}"] = sha256_file(src)

    # 2. Optionally include own_retrain/train/ phone photos (if present). Never mix own val/test into train!
    own_train_added: Dict[str, int] = {c: 0 for c in CLASSES}
    own_train_sources: Dict[str, List[Path]] = {c: [] for c in CLASSES}
    if own_retrain is not None and (own_retrain / "train").is_dir():
        for cls in CLASSES:
            for src in list_images(own_retrain / "train" / cls):
                dst_name = f"own_{src.stem}.jpg"
                dst = out_splits / "train" / cls / dst_name
                with Image.open(src) as im:
                    im = ImageOps.exif_transpose(im).convert("RGB")
                    im.thumbnail((canvas_size, canvas_size), Image.Resampling.BILINEAR)
                    im.save(dst, format="JPEG", quality=92)
                own_train_added[cls] += 1
                own_train_sources[cls].append(dst)

    # 3. Build TRAIN-ONLY pools (asserting path contains '/train/' or '\\train\\').
    def assert_train_only(paths: List[Path], label: str) -> None:
        for p in paths:
            parts = {part.lower() for part in p.parts}
            if "train" not in parts or "val" in parts or "test" in parts:
                raise RuntimeError(f"LEAKAGE BLOCKED ({label}): non-train path detected: {p}")

    empty_pool = list_images(base_splits / "train" / "empty") + own_train_sources["empty"]
    other_pool = list_images(base_splits / "train" / "other") + own_train_sources["other"]
    assert_train_only(empty_pool, "empty_bg_pool")
    assert_train_only(other_pool, "other_bg_pool")

    # CRITICAL: Never put a Rs 2000 note photo from train/other/ behind a supported note!
    safe_other_bg_pool = [p for p in other_pool if is_safe_note_background(p)]
    print(f"Background pools: empty={len(empty_pool)}, non-money_other(COCO)={len(safe_other_bg_pool)} (excluded {len(other_pool) - len(safe_other_bg_pool)} Rs 2000/non-COCO files from note backgrounds)")

    note_tasks = []
    for cls in NOTE_CLASSES:
        base_notes = list_images(base_splits / "train" / cls)
        own_notes = own_train_sources[cls]
        assert_train_only(base_notes + own_notes, f"note_{cls}")

        # Prefer clean, non-padded source note photos so pasted notes aren't mostly blank border.
        clean_base_notes = [p for p in base_notes if has_clean_note_content(p)]
        if len(clean_base_notes) >= 20:
            base_notes = clean_base_notes
        green_rs20 = [p for p in base_notes if cls == "20" and looks_like_new_rs20_greenish(p)]
        for i in range(per_note_aug):
            # Prioritize user phone photos if present (~35%), and new greenish-yellow Rs 20 (~35%).
            if own_notes and rng.random() < 0.35:
                note_path = rng.choice(own_notes)
            elif cls == "20" and green_rs20 and rng.random() < 0.35:
                note_path = rng.choice(green_rs20)
            else:
                note_path = rng.choice(base_notes)

            # 50% non-money COCO cluttered scene, 38% empty surface, 12% synthetic plain desk/wall gradient
            roll = rng.random()
            if roll < 0.50 and safe_other_bg_pool:
                bg_path: Optional[Path] = rng.choice(safe_other_bg_pool)
            elif roll < 0.88 and empty_pool:
                bg_path = rng.choice(empty_pool)
            else:
                bg_path = None

            dst_path = out_splits / "train" / cls / f"aug_v1_{cls}_{i:04d}_{note_path.stem[:18]}.jpg"
            note_tasks.append((cls, i, note_path, bg_path, dst_path, canvas_size, rng.randint(0, 1_000_000_000)))

    non_note_tasks = []
    for i in range(empty_aug):
        src = rng.choice(empty_pool)
        dst_path = out_splits / "train" / "empty" / f"aug_v1_empty_{i:04d}_{src.stem[:18]}.jpg"
        non_note_tasks.append(("empty", i, src, dst_path, canvas_size, rng.randint(0, 1_000_000_000)))
    for i in range(other_aug):
        src = rng.choice(other_pool)
        dst_path = out_splits / "train" / "other" / f"aug_v1_other_{i:04d}_{src.stem[:18]}.jpg"
        non_note_tasks.append(("other", i, src, dst_path, canvas_size, rng.randint(0, 1_000_000_000)))

    workers = min(8, os.cpu_count() or 4)
    manifest_rows: List[dict] = []
    aug_counts: Dict[str, int] = {c: 0 for c in CLASSES}
    with ThreadPoolExecutor(max_workers=workers) as pool:
        for row in pool.map(generate_one_note, note_tasks, chunksize=16):
            manifest_rows.append(row)
            aug_counts[row["class"]] += 1
        for row in pool.map(generate_one_non_note, non_note_tasks, chunksize=16):
            manifest_rows.append(row)
            aug_counts[row["class"]] += 1

    # 4. Write provenance manifest (inside out_splits root, outside train/val/test class dirs).
    manifest_path = out_splits / "augmentation_manifest.csv"
    with manifest_path.open("w", newline="", encoding="utf-8") as fh:
        writer = csv.DictWriter(fh, fieldnames=["class", "output_file", "fg_source", "bg_source", "ops"])
        writer.writeheader()
        writer.writerows(manifest_rows)

    # 5. Double-check every VAL and TEST file SHA-256 is byte-for-byte identical to base_splits.
    for rel, expected_hash in val_test_hashes.items():
        actual_hash = sha256_file(out_splits / rel)
        if actual_hash != expected_hash:
            raise RuntimeError(f"VAL/TEST INTEGRITY FAILURE on {rel}")

    # 6. Optionally zip for Google Drive (stored mode — JPEGs are already compressed).
    zip_files = 0
    if zip_out is not None:
        zip_out.parent.mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(zip_out, "w", compression=zipfile.ZIP_STORED) as zf:
            for sp in SPLITS:
                for cls in CLASSES:
                    for p in list_images(out_splits / sp / cls):
                        zf.write(p, arcname=f"splits/{sp}/{cls}/{p.name}")
                        zip_files += 1

    final_counts = {
        sp: {c: len(list_images(out_splits / sp / c)) for c in CLASSES}
        for sp in SPLITS
    }
    return {
        "copied_counts": copied_counts,
        "own_train_added": own_train_added,
        "aug_counts": aug_counts,
        "final_counts": final_counts,
        "val_test_verified": len(val_test_hashes),
        "zip_files": zip_files,
        "manifest": str(manifest_path),
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Create train-only augmented dataset (keeps val/test byte-identical).")
    parser.add_argument("--splits", type=Path, default=Path(r"c:\projects\cashvision\training_data\splits_320"))
    parser.add_argument("--out", type=Path, default=Path(r"c:\projects\cashvision\training_data\splits_320_aug"))
    parser.add_argument("--own-retrain", type=Path, default=Path(r"c:\projects\cashvision\training_data\own_retrain"))
    parser.add_argument("--per-note", type=int, default=400)
    parser.add_argument("--empty-aug", type=int, default=350)
    parser.add_argument("--other-aug", type=int, default=300)
    parser.add_argument("--size", type=int, default=320)
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--zip-out", type=Path, default=Path(r"c:\projects\cashvision\training_data\splits_320_aug.zip"))
    args = parser.parse_args()

    res = build_augmented_dataset(
        base_splits=args.splits,
        out_splits=args.out,
        own_retrain=args.own_retrain,
        per_note_aug=args.per_note,
        empty_aug=args.empty_aug,
        other_aug=args.other_aug,
        canvas_size=args.size,
        seed=args.seed,
        zip_out=args.zip_out,
    )
    print(f"Verified {res['val_test_verified']} val/test files are byte-for-byte UNCHANGED.")
    print(f"Own phone train photos included: {res['own_train_added']}")
    print(f"Manifest saved: {res['manifest']}")
    print("\nClass     base_tr   own_tr    aug_tr  TOTAL_tr     val    test")
    fc = res["final_counts"]
    cc = res["copied_counts"]
    for cls in CLASSES:
        print(
            f"{cls:8s}  {cc['train'][cls]:7d}  {res['own_train_added'][cls]:7d}  "
            f"{res['aug_counts'][cls]:7d}  {fc['train'][cls]:8d}  {fc['val'][cls]:6d}  {fc['test'][cls]:6d}"
        )
    if args.zip_out is not None and args.zip_out.exists():
        mb = args.zip_out.stat().st_size / (1024 * 1024)
        print(f"\nZipped {res['zip_files']} images -> {args.zip_out} ({mb:.1f} MB)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
