import csv
import hashlib
import random
import tempfile
import unittest
import zipfile
from pathlib import Path

from PIL import Image

from generate_train_augments import CLASSES, build_augmented_dataset


def make_img(path: Path, color: tuple[int, int, int], size=(180, 120), seed=0):
    rng = random.Random(seed)
    path.parent.mkdir(parents=True, exist_ok=True)
    im = Image.new("RGB", size, color)
    px = im.load()
    for y in range(0, size[1], 12):
        for x in range(0, size[0], 12):
            c = tuple(max(0, min(255, ch + rng.randint(-15, 15))) for ch in color)
            for dy in range(min(12, size[1] - y)):
                for dx in range(min(12, size[0] - x)):
                    px[x + dx, y + dy] = c
    im.save(path, format="JPEG", quality=90)


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


class TestGenerateTrainAugments(unittest.TestCase):
    def test_augments_train_only_preserves_val_test_and_includes_own_train(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            base = root / "splits"
            out = root / "splits_aug"
            own = root / "own_retrain"
            zip_out = root / "splits_aug.zip"

            for sp_i, sp in enumerate(("train", "val", "test")):
                for c_i, cls in enumerate(CLASSES):
                    make_img(base / sp / cls / f"{sp}_{cls}.jpg", (40 + c_i * 25, 80, 140), seed=sp_i * 100 + c_i)

            # Put a fake Rs 2000 note inside train/other and verify it is NEVER used as a note background.
            make_img(base / "train" / "other" / "indian_currency_rs2000_fake.jpg", (210, 120, 180), seed=555)
            make_img(base / "train" / "other" / "coco_val2017_00001.jpg", (90, 110, 130), seed=556)

            # Own phone photo in train/10 (included) and test/10 (must NOT enter train!)
            make_img(own / "train" / "10" / "phone_train_noteA.jpg", (180, 120, 70), size=(240, 180), seed=901)
            make_img(own / "test" / "10" / "phone_test_noteB.jpg", (30, 30, 200), size=(240, 180), seed=902)

            res = build_augmented_dataset(
                base_splits=base,
                out_splits=out,
                own_retrain=own,
                per_note_aug=3,
                empty_aug=2,
                other_aug=2,
                canvas_size=160,
                seed=7,
                zip_out=zip_out,
            )

            # Every val and test image must remain byte-for-byte identical.
            for sp in ("val", "test"):
                for cls in CLASSES:
                    orig = base / sp / cls / f"{sp}_{cls}.jpg"
                    copied = out / sp / cls / f"{sp}_{cls}.jpg"
                    self.assertEqual(sha(orig), sha(copied))

            # Train counts include base + own_train + augs (other has 3 base files now).
            self.assertEqual(res["final_counts"]["train"]["10"], 1 + 1 + 3)
            self.assertEqual(res["final_counts"]["train"]["20"], 1 + 0 + 3)
            self.assertEqual(res["final_counts"]["train"]["empty"], 1 + 0 + 2)
            self.assertEqual(res["final_counts"]["train"]["other"], 3 + 0 + 2)

            # Manifest must reference ZERO val/ or test/ sources, ZERO own_retrain/test files,
            # and NEVER put a Rs 2000 photo behind a supported note!
            manifest = Path(res["manifest"])
            with manifest.open("r", encoding="utf-8") as fh:
                rows = list(csv.DictReader(fh))
            self.assertEqual(len(rows), 6 * 3 + 2 + 2)
            for r in rows:
                for col in ("fg_source", "bg_source"):
                    val = r[col].lower()
                    self.assertNotIn("\\val\\", val)
                    self.assertNotIn("/val/", val)
                    self.assertNotIn("\\test\\", val)
                    self.assertNotIn("/test/", val)
                    self.assertNotIn("phone_test_noteb", val)
                if r["class"] in ("10", "20", "50", "100", "200", "500"):
                    self.assertNotIn("rs2000", r["bg_source"].lower())

            # Zip exists and contains exact count.
            with zipfile.ZipFile(zip_out) as zf:
                expected_total = sum(
                    res["final_counts"][sp][c] for sp in ("train", "val", "test") for c in CLASSES
                )
                self.assertEqual(len(zf.namelist()), expected_total)


if __name__ == "__main__":
    unittest.main()
