#!/usr/bin/env python3
"""
Compare two LiteRT (.tflite) CashVision models locally on the exact same unchanged test split.

Preprocessing matches Android GuideBoxCrop.kt + NoteClassifier.kt exactly:
- Upright RGB image (EXIF-transposed)
- Centered square crop using GUIDE_BOX_FRACTION (default 0.72, matching ScanScreen "Box: Normal")
- Bilinear resize to 224 x 224
- Float32 pixel values strictly in 0.0..255.0 (model has built-in MobileNetV3 preprocessing)
- Confidence gate: >= 0.90 -> accepted (correct or wrong); < 0.90 -> "scan again"
"""

from __future__ import annotations

import argparse
import hashlib
import json
from collections import Counter
from pathlib import Path
from typing import Dict, List, Tuple

import numpy as np
from PIL import Image, ImageOps

try:
    from ai_edge_litert.interpreter import Interpreter
except ImportError:
    from tensorflow.lite.python.interpreter import Interpreter  # type: ignore

CLASSES = ("10", "20", "50", "100", "200", "500", "other", "empty")
IMAGE_EXTS = {".jpg", ".jpeg", ".png", ".bmp", ".webp"}


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def preprocess_like_app(path: Path, box_fraction: float, input_size: int = 224) -> np.ndarray:
    with Image.open(path) as raw:
        im = ImageOps.exif_transpose(raw).convert("RGB")
        w, h = im.size
        min_side = min(w, h)
        crop_size = max(1, min(min_side, int(min_side * box_fraction)))
        left = (w - crop_size) // 2
        top = (h - crop_size) // 2
        cropped = im.crop((left, top, left + crop_size, top + crop_size))
        resized = cropped.resize((input_size, input_size), Image.Resampling.BILINEAR)
        arr = np.asarray(resized, dtype=np.float32)
    return arr[None, ...]


def collect_test_files(test_dir: Path) -> List[Tuple[int, str, Path]]:
    items: List[Tuple[int, str, Path]] = []
    for idx, cls in enumerate(CLASSES):
        cls_dir = test_dir / cls
        if not cls_dir.is_dir():
            raise FileNotFoundError(f"Missing class folder in test split: {cls_dir}")
        for p in sorted(cls_dir.iterdir()):
            if p.is_file() and p.suffix.lower() in IMAGE_EXTS:
                items.append((idx, cls, p))
    return items


def run_model_on_items(
    model_path: Path,
    items: List[Tuple[int, str, Path]],
    box_fraction: float,
    threshold: float,
) -> Dict[str, object]:
    interp = Interpreter(model_path=str(model_path))
    interp.allocate_tensors()
    in_d = interp.get_input_details()[0]
    out_d = interp.get_output_details()[0]

    in_shape = tuple(int(x) for x in in_d["shape"])
    out_shape = tuple(int(x) for x in out_d["shape"])
    if in_shape != (1, 224, 224, 3) or in_d["dtype"] != np.float32:
        raise ValueError(f"Unexpected input tensor on {model_path}: shape={in_shape}, dtype={in_d['dtype']}")
    if out_shape != (1, len(CLASSES)) or out_d["dtype"] != np.float32:
        raise ValueError(f"Unexpected output tensor on {model_path}: shape={out_shape}, dtype={out_d['dtype']}")

    per_class = {
        cls: {"total": 0, "correct": 0, "wrong": 0, "scan_again": 0}
        for cls in CLASSES
    }
    confusions: Counter[str] = Counter()
    confusion_max_conf: Dict[str, float] = {}
    wrong_examples: List[dict] = []
    note_to_note_wrong = 0
    raw_correct = 0
    errors = 0

    for true_idx, true_cls, path in items:
        try:
            inp = preprocess_like_app(path, box_fraction=box_fraction)
        except Exception as exc:
            errors += 1
            print(f"  [WARN] Skipping unreadable image {path}: {exc}")
            continue
        interp.set_tensor(in_d["index"], inp)
        interp.invoke()
        probs = interp.get_tensor(out_d["index"])[0]
        pred_idx = int(np.argmax(probs))
        conf = float(probs[pred_idx])
        pred_cls = CLASSES[pred_idx]

        per_class[true_cls]["total"] += 1
        if pred_idx == true_idx:
            raw_correct += 1
        if conf < threshold:
            per_class[true_cls]["scan_again"] += 1
        elif pred_idx == true_idx:
            per_class[true_cls]["correct"] += 1
        else:
            per_class[true_cls]["wrong"] += 1
            key = f"{true_cls}->{pred_cls}"
            confusions[key] += 1
            confusion_max_conf[key] = max(confusion_max_conf.get(key, 0.0), conf)
            if true_cls not in ("other", "empty") and pred_cls not in ("other", "empty"):
                note_to_note_wrong += 1
            if len(wrong_examples) < 40:
                wrong_examples.append({"file": path.name, "true": true_cls, "pred": pred_cls, "conf": round(conf, 4)})

    total = sum(v["total"] for v in per_class.values())
    correct = sum(v["correct"] for v in per_class.values())
    wrong = sum(v["wrong"] for v in per_class.values())
    scan_again = sum(v["scan_again"] for v in per_class.values())
    return {
        "model": str(model_path),
        "sha256": sha256_file(model_path),
        "input_shape": list(in_shape),
        "output_shape": list(out_shape),
        "total": total,
        "unreadable_skipped": errors,
        "correct": correct,
        "wrong": wrong,
        "note_to_note_wrong": note_to_note_wrong,
        "scan_again": scan_again,
        "raw_acc_pct": round((100.0 * raw_correct / total) if total else 0.0, 2),
        "accepted_acc_pct": round((100.0 * correct / (correct + wrong)) if (correct + wrong) else 0.0, 2),
        "per_class": per_class,
        "confusions": dict(confusions.most_common()),
        "confusion_max_conf": {k: round(v, 4) for k, v in confusion_max_conf.items()},
        "wrong_examples_sample": wrong_examples,
    }


def print_table(title: str, res: Dict[str, object]) -> None:
    print(f"\n=== {title} ===")
    print(f"  File: {res['model']} (sha256={str(res['sha256'])[:16]}...)")
    print(f"  Input: {res['input_shape']} float32 (0..255) | Output: {res['output_shape']} float32")
    print(f"  {'Class':8s} {'Total':>6s} {'Correct':>8s} {'Wrong':>7s} {'ScanAgain':>10s}")
    pc = res["per_class"]  # type: ignore[assignment]
    for cls in CLASSES:
        c = pc[cls]
        print(f"  {cls:8s} {c['total']:6d} {c['correct']:8d} {c['wrong']:7d} {c['scan_again']:10d}")
    print(f"  {'TOTAL':8s} {res['total']:6d} {res['correct']:8d} {res['wrong']:7d} {res['scan_again']:10d}")
    print(f"  Raw accuracy (no gate): {res['raw_acc_pct']}% | Accepted accuracy: {res['accepted_acc_pct']}% | Note->note wrong: {res['note_to_note_wrong']}")
    confs = res["confusions"]  # type: ignore[assignment]
    if confs:
        max_c = res["confusion_max_conf"]  # type: ignore[assignment]
        print("  Accepted wrong confusions (true->pred: count [max conf]):")
        for k, v in confs.items():
            print(f"    {k:12s}: {v:3d}  [max={max_c[k]:.3f}]")
    else:
        print("  Accepted wrong confusions: NONE")


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--old-model", type=Path, required=True)
    parser.add_argument("--new-model", type=Path, required=True)
    parser.add_argument("--test-dir", type=Path, required=True)
    parser.add_argument("--labels", type=Path, default=Path(r"c:\projects\cashvision\app\src\main\assets\labels.txt"))
    parser.add_argument("--box-fraction", type=float, default=0.72)
    parser.add_argument("--threshold", type=float, default=0.90)
    parser.add_argument("--json-out", type=Path, default=None)
    args = parser.parse_args()

    labels = [l.strip() for l in args.labels.read_text(encoding="utf-8").splitlines() if l.strip()]
    if tuple(labels) != CLASSES:
        raise ValueError(f"labels.txt mismatch: {labels} != {list(CLASSES)}")

    items = collect_test_files(args.test_dir)
    print(f"Test dir: {args.test_dir} | Photos: {len(items)} | box_fraction={args.box_fraction} | threshold={args.threshold}")

    old_res = run_model_on_items(args.old_model, items, args.box_fraction, args.threshold)
    new_res = run_model_on_items(args.new_model, items, args.box_fraction, args.threshold)

    print_table("OLD MODEL (app\\src\\main\\assets\\cashvision.tflite)", old_res)
    print_table("NEW MODEL (Downloads\\cashvision (1).tflite)", new_res)

    no_more_wrong = (
        int(new_res["wrong"]) <= int(old_res["wrong"])  # type: ignore[arg-type]
        and int(new_res["note_to_note_wrong"]) <= int(old_res["note_to_note_wrong"])  # type: ignore[arg-type]
    )
    not_fewer_correct = int(new_res["correct"]) >= int(old_res["correct"])  # type: ignore[arg-type]
    strictly_better = (
        int(new_res["wrong"]) < int(old_res["wrong"])  # type: ignore[arg-type]
        or int(new_res["note_to_note_wrong"]) < int(old_res["note_to_note_wrong"])  # type: ignore[arg-type]
        or int(new_res["correct"]) > int(old_res["correct"])  # type: ignore[arg-type]
        or float(new_res["raw_acc_pct"]) > float(old_res["raw_acc_pct"])  # type: ignore[arg-type]
    )
    replace_ok = no_more_wrong and not_fewer_correct and strictly_better
    print("\n=== DECISION ===")
    print(f"  OLD: correct={old_res['correct']}  wrong={old_res['wrong']}  scan_again={old_res['scan_again']}  note->note_wrong={old_res['note_to_note_wrong']}  raw_acc={old_res['raw_acc_pct']}%")
    print(f"  NEW: correct={new_res['correct']}  wrong={new_res['wrong']}  scan_again={new_res['scan_again']}  note->note_wrong={new_res['note_to_note_wrong']}  raw_acc={new_res['raw_acc_pct']}%")
    print(f"  no_more_wrong={no_more_wrong}  not_fewer_correct={not_fewer_correct}  strictly_better={strictly_better}")
    print("  VERDICT:", "REPLACE_WITH_NEW" if replace_ok else "KEEP_OLD")

    if args.json_out is not None:
        args.json_out.parent.mkdir(parents=True, exist_ok=True)
        args.json_out.write_text(
            json.dumps(
                {
                    "test_dir": str(args.test_dir),
                    "box_fraction": args.box_fraction,
                    "threshold": args.threshold,
                    "replace_recommended": replace_ok,
                    "old": old_res,
                    "new": new_res,
                },
                indent=2,
            ),
            encoding="utf-8",
        )
        print(f"  Saved JSON report: {args.json_out}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
