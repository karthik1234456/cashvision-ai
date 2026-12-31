"""Automated unit tests for Phase 2 scripts using temporary folders (no fake datasets kept)."""

from __future__ import annotations

import io
import tempfile
import unittest
from pathlib import Path

from PIL import Image

import check_dataset
import sort_datasets
import split_dataset


def make_png(color: tuple[int, int, int]) -> bytes:
    buf = io.BytesIO()
    Image.new("RGB", (8, 8), color=color).save(buf, format="PNG")
    return buf.getvalue()


class DataScriptsTest(unittest.TestCase):
    def test_detect_class_old_new_2000_thai_and_ambiguous(self) -> None:
        self.assertEqual(sort_datasets.detect_class(Path("ds1/Rs.2000/img1.jpg"))[0], "other")
        self.assertEqual(sort_datasets.detect_class(Path("ds2/IndianBankNotes/Training/INDIA2000/a.jpg"))[0], "other")
        self.assertEqual(sort_datasets.detect_class(Path("ds2/IndianBankNotes/Training/INDIA100NEW/a.jpg"))[0], "100")
        self.assertEqual(sort_datasets.detect_class(Path("ds2/IndianBankNotes/Validation/INDIA100OLD/a.jpg"))[0], "100")
        self.assertEqual(sort_datasets.detect_class(Path("ds2/IndianBankNotes/Training/INDIA10NEW/a.jpg"))[0], "10")
        self.assertEqual(sort_datasets.detect_class(Path("ds2/IndianBankNotes/Training/INDIA20/a.jpg"))[0], "20")
        self.assertEqual(sort_datasets.detect_class(Path("ds2/ThaiBankNotes/Training/THAI100/a.jpg"))[0], "__IGNORE_THAI__")
        self.assertEqual(sort_datasets.detect_class(Path("ds2/ThaiBankNotes/Vaidation/THAI500/a.jpg"))[0], "__IGNORE_THAI__")
        # Wrapper folder names containing both 'indian' and 'thai' must NOT skip Indian notes inside them!
        self.assertEqual(sort_datasets.detect_class(Path("indian_thai_banknotes/IndianBankNotes/Training/INDIA50OLD/a.jpg"))[0], "50")
        self.assertEqual(sort_datasets.detect_class(Path("indian_thai_banknotes/Indian_Thai_BankNotes_Dataset/IndianBankNotes/Training/INDIA100NEW/a.jpg"))[0], "100")
        self.assertEqual(sort_datasets.detect_class(Path("indian_thai_banknotes/Indian_Thai_BankNotes_Dataset/ThaiBankNotes/Vaidation/THAI100/a.jpg"))[0], "__IGNORE_THAI__")
        self.assertIsNone(sort_datasets.detect_class(Path("ds1/mystery/photo.jpg"))[0])

    def test_sort_datasets_ignores_thai_and_keeps_originals(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            raw = root / "raw"
            out = root / "sorted"
            (raw / "indian_thai_banknotes" / "IndianBankNotes" / "Training" / "INDIA2000").mkdir(parents=True)
            (raw / "indian_thai_banknotes" / "IndianBankNotes" / "Training" / "INDIA50NEW").mkdir(parents=True)
            (raw / "indian_thai_banknotes" / "ThaiBankNotes" / "Training" / "THAI100").mkdir(parents=True)
            (raw / "indian_currency_dataset" / "mystery").mkdir(parents=True)

            p_2000 = raw / "indian_thai_banknotes" / "IndianBankNotes" / "Training" / "INDIA2000" / "a.png"
            p_50 = raw / "indian_thai_banknotes" / "IndianBankNotes" / "Training" / "INDIA50NEW" / "b.png"
            p_thai = raw / "indian_thai_banknotes" / "ThaiBankNotes" / "Training" / "THAI100" / "t.png"
            p_weird = raw / "indian_currency_dataset" / "mystery" / "c.png"
            p_2000.write_bytes(make_png((255, 0, 0)))
            p_50.write_bytes(make_png((0, 255, 0)))
            p_thai.write_bytes(make_png((255, 255, 0)))
            p_weird.write_bytes(make_png((0, 0, 255)))

            res = sort_datasets.sort_datasets(raw, out, apply=True, use_hardlink=True)
            self.assertEqual(res["other"], 1)
            self.assertEqual(res["50"], 1)
            self.assertEqual(res["ignored_thai"], 1)
            self.assertEqual(res["needs_review"], 1)
            self.assertTrue(p_2000.exists())
            self.assertTrue(p_thai.exists())
            self.assertTrue((out / "empty").is_dir())

    def test_split_keeps_augmentor_and_duplicate_copies_together(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            sorted_dir = root / "sorted"
            splits_dir = root / "splits"
            for cls in split_dataset.CLASSES:
                (sorted_dir / cls).mkdir(parents=True)

            # Create 4 Augmentor copies of the same base photo (different bytes, same base name).
            for i in range(4):
                uuid = f"00000000-0000-0000-0000-00000000000{i}"
                (sorted_dir / "10" / f"ds0__Rs.10__10_original_IMG_99.jpg_{uuid}.png").write_bytes(make_png((i * 40, 10, 10)))

            # Create 2 exact duplicates with totally different names.
            dup_bytes = make_png((200, 100, 50))
            (sorted_dir / "10" / "ds1__10__photoA.png").write_bytes(dup_bytes)
            (sorted_dir / "10" / "ds2__INDIA10OLD__renamedCopy.png").write_bytes(dup_bytes)

            # Add extra distinct notes so train/val/test all get groups.
            for k in range(6):
                (sorted_dir / "10" / f"ds1__10__unique_{k}.png").write_bytes(make_png((10, k * 35, 200)))

            res = split_dataset.split_dataset(sorted_dir, splits_dir, seed=42, use_hardlink=True, apply=True)
            self.assertEqual(res["sha_leaks"], 0)
            self.assertEqual(res["aug_leaks"], 0)
            self.assertEqual(res["total_images"], 12)
            # 12 files collapsed into 1 (aug x4) + 1 (dup x2) + 6 = 8 unique groups!
            self.assertEqual(res["total_groups"], 8)

    def test_check_dataset_catches_missing_classes_and_cross_split_overlap(self) -> None:
        with tempfile.TemporaryDirectory() as td:
            splits = Path(td) / "splits"
            idx = 0
            for split in check_dataset.SPLITS:
                for cls in check_dataset.CLASSES:
                    d = splits / split / cls
                    d.mkdir(parents=True)
                    (d / f"{split}_{cls}.png").write_bytes(make_png((idx * 10 % 256, idx * 23 % 256, idx * 41 % 256)))
                    idx += 1

            clean = check_dataset.check_dataset(splits)
            self.assertEqual(clean["errors"], [])

            shared = make_png((123, 45, 67))
            (splits / "train" / "10" / "dup.png").write_bytes(shared)
            (splits / "test" / "10" / "dup_copy.png").write_bytes(shared)
            bad = check_dataset.check_dataset(splits)
            self.assertTrue(any("OVERLAP" in e for e in bad["errors"]))

            (splits / "val" / "20" / "val_20.png").unlink()
            missing = check_dataset.check_dataset(splits)
            self.assertTrue(any("Empty class folder: val/20/" in e for e in missing["errors"]))


if __name__ == "__main__":
    unittest.main()
