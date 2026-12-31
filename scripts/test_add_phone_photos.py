import random
import tempfile
import unittest
import zipfile
from pathlib import Path

from PIL import Image

from add_phone_photos import run_ingest


def make_textured_image(path: Path, size=(320, 320), seed=0):
    rng = random.Random(seed)
    path.parent.mkdir(parents=True, exist_ok=True)
    im = Image.new("RGB", size)
    px = im.load()
    for y in range(0, size[1], 8):
        for x in range(0, size[0], 8):
            c = (rng.randint(40, 220), rng.randint(40, 220), rng.randint(40, 220))
            for dy in range(min(8, size[1] - y)):
                for dx in range(min(8, size[0] - x)):
                    px[x + dx, y + dy] = c
    im.save(path, format="JPEG", quality=90)


class TestAddPhonePhotos(unittest.TestCase):
    def test_explicit_splits_keep_test_separate_and_skip_bad_and_dups(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            inbox = root / "inbox"
            out = root / "own_retrain"

            # Good photos in explicit train & test
            make_textured_image(inbox / "train" / "20" / "noteA_front_01.jpg", seed=1)
            make_textured_image(inbox / "test" / "20" / "noteB_front_01.jpg", seed=2)
            # Exact duplicate of train photo placed inside test -> must be skipped!
            (inbox / "test" / "20" / "dup_of_A.jpg").write_bytes(
                (inbox / "train" / "20" / "noteA_front_01.jpg").read_bytes()
            )
            # Too small
            make_textured_image(inbox / "train" / "empty" / "tiny.jpg", size=(100, 100), seed=3)
            # Too dark (black)
            dark_path = inbox / "train" / "empty" / "dark.jpg"
            dark_path.parent.mkdir(parents=True, exist_ok=True)
            Image.new("RGB", (300, 300), (2, 2, 2)).save(dark_path, format="JPEG")
            # Corrupt
            corrupt = inbox / "train" / "other" / "broken.jpg"
            corrupt.parent.mkdir(parents=True, exist_ok=True)
            corrupt.write_bytes(b"not a real jpeg")

            # Dry run copies nothing
            dry = run_ingest(inbox, out, apply=False)
            self.assertEqual(dry["added"], 2)
            self.assertEqual(dry["skipped_reasons"]["duplicate_sha256"], 1)
            self.assertEqual(dry["skipped_reasons"]["too_small"], 1)
            self.assertEqual(dry["skipped_reasons"]["too_dark"], 1)
            self.assertEqual(dry["skipped_reasons"]["corrupt"], 1)
            self.assertFalse((out / "train" / "20").exists())

            # Apply copies cleanly and builds zip
            zip_out = root / "own_retrain.zip"
            applied = run_ingest(inbox, out, apply=True, make_zip=zip_out)
            self.assertEqual(applied["added"], 2)
            self.assertEqual(applied["total_counts"]["train"]["20"], 1)
            self.assertEqual(applied["total_counts"]["test"]["20"], 1)
            self.assertEqual(applied["zip_count"], 2)
            with zipfile.ZipFile(zip_out) as zf:
                names = zf.namelist()
                self.assertTrue(any(n.startswith("own_retrain/train/20/") for n in names))
                self.assertTrue(any(n.startswith("own_retrain/test/20/") for n in names))

    def test_flat_note_prefix_groups_stay_in_same_split(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            inbox = root / "inbox"
            out = root / "own_retrain"
            for i in range(4):
                make_textured_image(inbox / "100" / f"noteXYZ_shot_{i}.jpg", seed=10 + i)
            res = run_ingest(inbox, out, apply=True)
            self.assertTrue(res["used_auto_split"])
            splits_with_100 = [s for s in ("train", "val", "test") if res["total_counts"][s]["100"] > 0]
            self.assertEqual(len(splits_with_100), 1, "All shots of noteXYZ must stay in one split")
            self.assertEqual(res["total_counts"][splits_with_100[0]]["100"], 4)


if __name__ == "__main__":
    unittest.main()
