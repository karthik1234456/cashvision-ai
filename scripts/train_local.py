#!/usr/bin/env python3
"""
Train CashVision MobileNetV3-Small locally on this PC (PRD section 7).

Key design guarantees:
- Exact PRD class order: 10, 20, 50, 100, 200, 500, other, empty
- Exact input format: 224 x 224 RGB float32 in 0..255 (include_preprocessing=True)
- NO horizontal flips (digits/text never mirror).
- Balances new greenish-yellow Rs 20 inside TRAIN ONLY (since public datasets are ~90% old red-orange Rs 20).
- Includes user phone crops from own_retrain/train/ (e.g. own Rs 20 + empty brown desk) in TRAIN ONLY.
- Keeps val/ and test/ 100% UNCHANGED from splits_320/ (ZERO leakage, ZERO own phone photos in val/test).
- Exports clean inference-only candidate_cashvision.tflite + labels.txt to --out-dir
  (never overwrites app/src/main/assets/ automatically).
"""

from __future__ import annotations

import argparse
import json
import os
import pathlib
import random
from pathlib import Path
from typing import List, Tuple

import numpy as np
import tensorflow as tf
from PIL import Image
from sklearn.metrics import classification_report

CLASSES = ["10", "20", "50", "100", "200", "500", "other", "empty"]
IMG_SIZE = (224, 224)
IMAGE_EXTS = {".jpg", ".jpeg", ".png", ".bmp", ".webp"}
DEFAULT_THRESHOLD = 0.90


def is_greenish_new_rs20(path: Path) -> bool:
    try:
        with Image.open(path) as im:
            small = im.convert("HSV").resize((48, 48))
            px = list(small.get_flattened_data()) if hasattr(small, "get_flattened_data") else list(small.getdata())
        g = sum(1 for h, s, v in px if 30 <= h <= 78 and s >= 40 and v >= 55) / len(px)
        r = sum(1 for h, s, v in px if (h <= 22 or h >= 235) and s >= 45 and v >= 55) / len(px)
        return g >= 0.22 and g > r
    except Exception:
        return False


def list_images(folder: Path) -> List[Path]:
    if not folder.is_dir():
        return []
    return sorted(p for p in folder.iterdir() if p.is_file() and p.suffix.lower() in IMAGE_EXTS)


def build_train_file_list(
    train_dir: Path,
    own_train_dir: Path | None,
    green_rs20_repeat: int,
    own_note_repeat: int,
    own_empty_repeat: int,
    seed: int,
) -> Tuple[List[str], List[int], dict]:
    rng = random.Random(seed)
    paths: List[str] = []
    labels: List[int] = []
    summary = {}

    for idx, cls in enumerate(CLASSES):
        base_files = list_images(train_dir / cls)
        own_files = list_images(own_train_dir / cls) if (own_train_dir and (own_train_dir / cls).is_dir()) else []
        cls_paths: List[str] = [str(p) for p in base_files]

        extra_green = 0
        if cls == "20" and green_rs20_repeat > 1:
            green_files = [p for p in base_files if is_greenish_new_rs20(p)]
            for _ in range(green_rs20_repeat - 1):
                cls_paths.extend(str(p) for p in green_files)
            extra_green = len(green_files) * (green_rs20_repeat - 1)

        extra_own = 0
        if own_files:
            rep = own_empty_repeat if cls == "empty" else own_note_repeat
            for _ in range(rep):
                cls_paths.extend(str(p) for p in own_files)
            extra_own = len(own_files) * rep

        paths.extend(cls_paths)
        labels.extend([idx] * len(cls_paths))
        summary[cls] = {
            "base": len(base_files),
            "green_rs20_extra": extra_green,
            "own_unique": len(own_files),
            "own_effective": extra_own,
            "total": len(cls_paths),
        }

    # Shuffle deterministically
    combined = list(zip(paths, labels))
    rng.shuffle(combined)
    paths_s, labels_s = zip(*combined)
    return list(paths_s), list(labels_s), summary


def decode_and_crop_square(path: tf.Tensor, label: tf.Tensor) -> Tuple[tf.Tensor, tf.Tensor]:
    raw = tf.io.read_file(path)
    img = tf.image.decode_image(raw, channels=3, expand_animations=False)
    img.set_shape([None, None, 3])
    # Center square crop preserving aspect ratio, resized to 224x224 in [0..255] float32.
    shape = tf.shape(img)
    h, w = shape[0], shape[1]
    min_side = tf.minimum(h, w)
    top = (h - min_side) // 2
    left = (w - min_side) // 2
    img = tf.image.crop_to_bounding_box(img, top, left, min_side, min_side)
    img = tf.image.resize(img, IMG_SIZE, method="bilinear")
    img = tf.cast(img, tf.float32)  # strictly 0..255!
    return img, label


def make_dataset_from_lists(paths: List[str], labels: List[int], batch_size: int, shuffle: bool, seed: int) -> tf.data.Dataset:
    ds = tf.data.Dataset.from_tensor_slices((paths, labels))
    if shuffle:
        ds = ds.shuffle(buffer_size=min(len(paths), 8192), seed=seed, reshuffle_each_iteration=True)
    ds = ds.map(decode_and_crop_square, num_parallel_calls=tf.data.AUTOTUNE)
    ds = ds.batch(batch_size).prefetch(tf.data.AUTOTUNE)
    return ds


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--train-dir", type=Path, default=Path(r"c:\projects\cashvision\training_data\splits_320_aug\train"))
    parser.add_argument("--val-dir", type=Path, default=Path(r"c:\projects\cashvision\training_data\splits_320\val"))
    parser.add_argument("--test-dir", type=Path, default=Path(r"c:\projects\cashvision\training_data\splits_320\test"))
    parser.add_argument("--own-train-dir", type=Path, default=Path(r"c:\projects\cashvision\training_data\own_retrain\train"))
    parser.add_argument("--out-dir", type=Path, default=Path(r"c:\projects\cashvision\training_data\local_models\v2_rs20_fix"))
    parser.add_argument("--batch-size", type=int, default=64)
    parser.add_argument("--epochs-stage1", type=int, default=8)
    parser.add_argument("--epochs-stage2", type=int, default=10)
    parser.add_argument("--green-repeat", type=int, default=4)
    parser.add_argument("--own-note-repeat", type=int, default=4)
    parser.add_argument("--own-empty-repeat", type=int, default=6)
    parser.add_argument("--seed", type=int, default=42)
    args = parser.parse_args()

    # Safety assertion: val and test must NEVER point into train or own_retrain!
    for label, p in (("val", args.val_dir), ("test", args.test_dir)):
        low = str(p).lower()
        if "own_retrain" in low or "aug" in low:
            raise RuntimeError(f"Safety check failed: {label} should point to unchanged splits_320/{label}, got {p}")

    tf.keras.utils.set_random_seed(args.seed)
    print(f"TensorFlow: {tf.__version__} | GPUs: {tf.config.list_physical_devices('GPU')}", flush=True)

    train_paths, train_labels, summary = build_train_file_list(
        train_dir=args.train_dir,
        own_train_dir=args.own_train_dir,
        green_rs20_repeat=args.green_repeat,
        own_note_repeat=args.own_note_repeat,
        own_empty_repeat=args.own_empty_repeat,
        seed=args.seed,
    )
    print("\n=== EFFECTIVE TRAIN MIX (TRAIN ONLY) ===", flush=True)
    for cls in CLASSES:
        print(f"  {cls:6s}: {summary[cls]}", flush=True)
    print(f"  TOTAL train samples/epoch: {len(train_paths)}", flush=True)

    # Balanced class weights from effective train counts
    total_tr = len(train_paths)
    class_weights = {
        idx: total_tr / (len(CLASSES) * summary[cls]["total"])
        for idx, cls in enumerate(CLASSES)
    }
    print("Class weights:", {CLASSES[k]: round(v, 2) for k, v in class_weights.items()}, flush=True)

    train_ds = make_dataset_from_lists(train_paths, train_labels, args.batch_size, shuffle=True, seed=args.seed)
    val_ds = tf.keras.utils.image_dataset_from_directory(
        args.val_dir,
        class_names=CLASSES,
        label_mode="int",
        color_mode="rgb",
        image_size=IMG_SIZE,
        crop_to_aspect_ratio=True,
        batch_size=args.batch_size,
        shuffle=False,
    ).prefetch(tf.data.AUTOTUNE)
    test_ds = tf.keras.utils.image_dataset_from_directory(
        args.test_dir,
        class_names=CLASSES,
        label_mode="int",
        color_mode="rgb",
        image_size=IMG_SIZE,
        crop_to_aspect_ratio=True,
        batch_size=args.batch_size,
        shuffle=False,
    ).prefetch(tf.data.AUTOTUNE)

    # Confirm pixel range stays 0..255
    xb, _ = next(iter(train_ds.take(1)))
    print(f"Sample batch: dtype={xb.dtype}, shape={xb.shape}, min={float(tf.reduce_min(xb)):.1f}, max={float(tf.reduce_max(xb)):.1f}", flush=True)

    # Train-only augmentation — NO horizontal flip!
    data_augmentation = tf.keras.Sequential([
        tf.keras.layers.RandomRotation(factor=0.5, fill_mode="nearest"),
        tf.keras.layers.RandomTranslation(height_factor=0.10, width_factor=0.10, fill_mode="nearest"),
        tf.keras.layers.RandomZoom(height_factor=(-0.15, 0.22), width_factor=(-0.15, 0.22), fill_mode="nearest"),
        tf.keras.layers.RandomBrightness(factor=0.25, value_range=(0, 255)),
        tf.keras.layers.RandomContrast(factor=0.28),
    ], name="train_only_augmentation")

    base_model = tf.keras.applications.MobileNetV3Small(
        input_shape=(224, 224, 3),
        include_top=False,
        weights="imagenet",
        include_preprocessing=True,  # expects RGB float32 in [0..255]
        minimalistic=False,
    )
    base_model.trainable = False

    inputs = tf.keras.Input(shape=(224, 224, 3), dtype=tf.float32, name="image_0_255")
    x = data_augmentation(inputs)
    x = base_model(x, training=False)
    x = tf.keras.layers.GlobalAveragePooling2D()(x)
    x = tf.keras.layers.Dropout(0.25)(x)
    outputs = tf.keras.layers.Dense(len(CLASSES), activation="softmax", name="probs")(x)

    model = tf.keras.Model(inputs, outputs, name="cashvision_mobilenetv3_small")
    model.compile(
        optimizer=tf.keras.optimizers.Adam(learning_rate=1e-3),
        loss="sparse_categorical_crossentropy",
        metrics=["accuracy"],
    )

    print("\n=== STAGE 1: HEAD TRAINING ===", flush=True)
    model.fit(
        train_ds,
        validation_data=val_ds,
        epochs=args.epochs_stage1,
        class_weight=class_weights,
        callbacks=[tf.keras.callbacks.EarlyStopping(monitor="val_loss", patience=4, restore_best_weights=True)],
        verbose=2,
    )

    print("\n=== STAGE 2: FINE-TUNING TOP 40% (BatchNorm FROZEN) ===", flush=True)
    base_model.trainable = True
    fine_tune_at = int(len(base_model.layers) * 0.6)
    for layer in base_model.layers[:fine_tune_at]:
        layer.trainable = False
    for layer in base_model.layers:
        if isinstance(layer, tf.keras.layers.BatchNormalization):
            layer.trainable = False

    args.out_dir.mkdir(parents=True, exist_ok=True)
    best_keras = args.out_dir / "best_cashvision.keras"
    model.compile(
        optimizer=tf.keras.optimizers.Adam(learning_rate=1e-4),
        loss="sparse_categorical_crossentropy",
        metrics=["accuracy"],
    )
    model.fit(
        train_ds,
        validation_data=val_ds,
        epochs=args.epochs_stage2,
        class_weight=class_weights,
        callbacks=[
            tf.keras.callbacks.EarlyStopping(monitor="val_loss", patience=5, restore_best_weights=True),
            tf.keras.callbacks.ReduceLROnPlateau(monitor="val_loss", factor=0.5, patience=2, min_lr=1e-6),
            tf.keras.callbacks.ModelCheckpoint(str(best_keras), monitor="val_loss", save_best_only=True),
        ],
        verbose=2,
    )

    # Evaluate on UNCHANGED test set
    y_true, y_probs = [], []
    for bx, by in test_ds:
        y_true.append(by.numpy())
        y_probs.append(model.predict(bx, verbose=0))
    y_true = np.concatenate(y_true)
    y_probs = np.concatenate(y_probs)
    y_pred = np.argmax(y_probs, axis=1)
    y_conf = np.max(y_probs, axis=1)
    print("\n=== UNCHANGED TEST REPORT (no gate) ===", flush=True)
    print(classification_report(y_true, y_pred, target_names=CLASSES, digits=4, zero_division=0), flush=True)
    acc_mask = y_conf >= DEFAULT_THRESHOLD
    n_acc = int(np.sum(acc_mask))
    n_wrong = int(np.sum((y_pred != y_true) & acc_mask))
    print(f"Gate @{DEFAULT_THRESHOLD:.2f}: accepted={n_acc}/{len(y_true)}, wrong={n_wrong}", flush=True)

    # Export clean inference-only model (NO augmentation layer)
    infer_inputs = tf.keras.Input(shape=(224, 224, 3), dtype=tf.float32, name="image_0_255")
    y = infer_inputs
    for layer in model.layers:
        if layer.name in ("image_0_255", "train_only_augmentation"):
            continue
        y = layer(y, training=False)
    infer_model = tf.keras.Model(infer_inputs, y, name="cashvision_infer")

    chk_imgs, _ = next(iter(test_ds.take(1)))
    max_diff = float(np.max(np.abs(model(chk_imgs, training=False).numpy() - infer_model(chk_imgs, training=False).numpy())))
    print(f"Max diff train(eval) vs clean export: {max_diff:.6f}", flush=True)
    assert max_diff < 1e-4, f"Export mismatch: {max_diff}"

    tflite_bytes = tf.lite.TFLiteConverter.from_keras_model(infer_model).convert()
    tflite_path = args.out_dir / "candidate_cashvision.tflite"
    labels_path = args.out_dir / "labels.txt"
    tflite_path.write_bytes(tflite_bytes)
    labels_path.write_text("\n".join(CLASSES) + "\n", encoding="utf-8")

    meta_path = args.out_dir / "train_summary.json"
    meta_path.write_text(
        json.dumps(
            {
                "tf_version": tf.__version__,
                "gpus": [str(g) for g in tf.config.list_physical_devices("GPU")],
                "train_summary": summary,
                "train_samples_per_epoch": total_tr,
                "test_raw_acc_pct": round(100.0 * float(np.mean(y_pred == y_true)), 2),
                "test_accepted_at_090": n_acc,
                "test_wrong_at_090": n_wrong,
                "test_total": len(y_true),
                "tflite_bytes": len(tflite_bytes),
                "export_max_diff": max_diff,
            },
            indent=2,
        ),
        encoding="utf-8",
    )
    print(f"\nSaved candidate model: {tflite_path} ({len(tflite_bytes)} bytes)", flush=True)
    print(f"Saved labels: {labels_path}", flush=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
