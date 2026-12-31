"""Split sorted CashVision images into train/val/test without splitting augmented or duplicate copies.

Grouping rules (Union-Find):
1. Augmentor copies sharing the same (dataset, class, original_base_filename) stay in the same split.
2. Exact duplicate images (identical SHA-256 content hash) stay in the same split — even across datasets.
3. Exact duplicates appearing in TWO DIFFERENT classes are reported as label conflicts (and kept together/flagged).
4. Optional --link uses NTFS hard links (0 extra disk space; originals in sorted/ and extracted/ remain untouched).
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import os
import random
import re
import shutil
from collections import Counter, defaultdict
from dataclasses import dataclass
from pathlib import Path

CLASSES = ("10", "20", "50", "100", "200", "500", "other", "empty")
SPLITS = ("train", "val", "test")
IMAGE_EXTS = {".jpg", ".jpeg", ".png", ".bmp", ".webp"}

# Matches: <dataset>__<folder>__<denom>_original_<BASE_FILENAME>_<UUID>.<ext>
AUGMENTOR_RE = re.compile(
    r"^(?P<dataset>[^_].*?)__(?P<folder>.*?)__\d+_original_(?P<base>.+?)_[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.[A-Za-z0-9]+$",
    re.IGNORECASE,
)


@dataclass
class ImageRecord:
    path: Path
    label: str
    sha256: str
    aug_group: str | None


class UnionFind:
    def __init__(self, n: int) -> None:
        self.parent = list(range(n))

    def find(self, x: int) -> int:
        while self.parent[x] != x:
            self.parent[x] = self.parent[self.parent[x]]
            x = self.parent[x]
        return x

    def union(self, a: int, b: int) -> None:
        ra, rb = self.find(a), self.find(b)
        if ra != rb:
            self.parent[rb] = ra


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(131072), b""):
            h.update(chunk)
    return h.hexdigest()


def extract_augmentor_group(filename: str, label: str) -> str | None:
    m = AUGMENTOR_RE.match(filename)
    if not m:
        return None
    dataset = m.group("dataset").lower()
    base = m.group("base").lower()
    return f"aug::{dataset}::{label}::{base}"


def split_dataset(
    sorted_dir: Path,
    splits_dir: Path,
    train_ratio: float = 0.70,
    val_ratio: float = 0.15,
    seed: int = 42,
    use_hardlink: bool = True,
    apply: bool = True,
) -> dict[str, object]:
    records: list[ImageRecord] = []
    skipped_unreadable: list[str] = []

    print(f"Scanning and hashing sorted images under {sorted_dir} ...", flush=True)
    for cls in CLASSES:
        cls_dir = sorted_dir / cls
        if not cls_dir.is_dir():
            continue
        files = [p for p in sorted(cls_dir.iterdir()) if p.is_file() and p.suffix.lower() in IMAGE_EXTS]
        for p in files:
            if p.stat().st_size == 0:
                skipped_unreadable.append(f"{cls}/{p.name} (zero_bytes)")
                continue
            digest = sha256_file(p)
            aug_key = extract_augmentor_group(p.name, cls)
            records.append(ImageRecord(path=p, label=cls, sha256=digest, aug_group=aug_key))

    print(f"Hashed {len(records)} readable image(s); skipped {len(skipped_unreadable)} zero-byte file(s).", flush=True)

    # Group by Augmentor base photo key AND exact SHA-256 content hash using Union-Find.
    uf = UnionFind(len(records))
    first_by_sha: dict[str, int] = {}
    first_by_aug: dict[str, int] = {}
    for idx, rec in enumerate(records):
        if rec.sha256 in first_by_sha:
            uf.union(idx, first_by_sha[rec.sha256])
        else:
            first_by_sha[rec.sha256] = idx
        if rec.aug_group is not None:
            if rec.aug_group in first_by_aug:
                uf.union(idx, first_by_aug[rec.aug_group])
            else:
                first_by_aug[rec.aug_group] = idx

    groups: dict[int, list[int]] = defaultdict(list)
    for idx in range(len(records)):
        groups[uf.find(idx)].append(idx)

    # Detect exact duplicate label conflicts (same exact photo inside 2 different classes).
    label_conflicts: list[tuple[list[str], list[str]]] = []
    groups_by_class: dict[str, list[list[int]]] = defaultdict(list)
    for indices in groups.values():
        labels_in_group = sorted({records[i].label for i in indices})
        if len(labels_in_group) > 1:
            label_conflicts.append((labels_in_group, [f"{records[i].label}/{records[i].path.name}" for i in indices[:6]]))
        # Assign conflict group using its most frequent class (or skip? Keep all together in ONE split & report loudly!).
        dominant = Counter(records[i].label for i in indices).most_common(1)[0][0]
        groups_by_class[dominant].append(indices)

    rng = random.Random(seed)
    split_assignment: dict[int, str] = {}
    table: dict[str, dict[str, int]] = {cls: {s: 0 for s in SPLITS} for cls in CLASSES}
    group_table: dict[str, dict[str, int]] = {cls: {s: 0 for s in SPLITS} for cls in CLASSES}

    # Stratified greedy allocation by group count weighted by image count to hit ~70/15/15 cleanly.
    for cls in CLASSES:
        cls_groups = groups_by_class.get(cls, [])
        if not cls_groups:
            continue
        rng.shuffle(cls_groups)
        total_imgs = sum(len(g) for g in cls_groups)
        targets = {
            "train": total_imgs * train_ratio,
            "val": total_imgs * val_ratio,
            "test": total_imgs * (1.0 - train_ratio - val_ratio),
        }
        current = {s: 0 for s in SPLITS}
        for g in cls_groups:
            if len(cls_groups) >= 3:
                # Guarantee non-empty val/test if there are at least 3 distinct groups.
                if current["test"] == 0 and len(cls_groups) >= 3:
                    chosen = "test"
                elif current["val"] == 0 and len(cls_groups) >= 3:
                    chosen = "val"
                else:
                    chosen = max(SPLITS, key=lambda s: targets[s] - current[s])
            else:
                chosen = "train"
            current[chosen] += len(g)
            group_table[cls][chosen] += 1
            for idx in g:
                split_assignment[idx] = chosen
                table[records[idx].label][chosen] += 1

    # Verify zero exact SHA-256 overlap across splits!
    sha_to_splits: dict[str, set[str]] = defaultdict(set)
    aug_to_splits: dict[str, set[str]] = defaultdict(set)
    for idx, rec in enumerate(records):
        sp = split_assignment[idx]
        sha_to_splits[rec.sha256].add(sp)
        if rec.aug_group:
            aug_to_splits[rec.aug_group].add(sp)

    sha_leaks = sum(1 for ss in sha_to_splits.values() if len(ss) > 1)
    aug_leaks = sum(1 for ss in aug_to_splits.values() if len(ss) > 1)

    if apply:
        if splits_dir.exists():
            shutil.rmtree(splits_dir)
        for sp in SPLITS:
            for cls in CLASSES:
                (splits_dir / sp / cls).mkdir(parents=True, exist_ok=True)
        manifest_path = splits_dir / "split_manifest.csv"
        with manifest_path.open("w", newline="", encoding="utf-8") as fh:
            writer = csv.writer(fh)
            writer.writerow(["split", "class", "filename", "sha256", "group_id", "augmentor_base"])
            for idx, rec in enumerate(records):
                sp = split_assignment[idx]
                dest = splits_dir / sp / rec.label / rec.path.name
                if use_hardlink:
                    try:
                        os.link(rec.path, dest)
                    except OSError:
                        shutil.copy2(rec.path, dest)
                else:
                    shutil.copy2(rec.path, dest)
                writer.writerow([sp, rec.label, rec.path.name, rec.sha256, uf.find(idx), rec.aug_group or ""])

    print("\n=== IMAGE COUNTS PER CLASS & SPLIT ===")
    print(f"{'Class':8s} {'train':>8s} {'val':>8s} {'test':>8s} {'TOTAL':>8s}   {'groups(tr/va/te)':>18s}")
    totals = {s: 0 for s in SPLITS}
    for cls in CLASSES:
        tr, va, te = table[cls]["train"], table[cls]["val"], table[cls]["test"]
        totals["train"] += tr
        totals["val"] += va
        totals["test"] += te
        gtr, gva, gte = group_table[cls]["train"], group_table[cls]["val"], group_table[cls]["test"]
        print(f"{cls:8s} {tr:8d} {va:8d} {te:8d} {tr + va + te:8d}   {f'{gtr}/{gva}/{gte}':>18s}")
    grand = sum(totals.values())
    print(f"{'TOTAL':8s} {totals['train']:8d} {totals['val']:8d} {totals['test']:8d} {grand:8d}")

    print("\n=== LEAKAGE & DUPLICATE CHECK ===")
    print(f"  Total unique photo groups:       {len(groups)}")
    print(f"  Exact duplicate images merged:   {len(records) - len(first_by_sha)}")
    print(f"  Cross-split SHA-256 overlaps:    {sha_leaks}")
    print(f"  Cross-split Augmentor overlaps:  {aug_leaks}")
    print(f"  Cross-class exact-dup conflicts: {len(label_conflicts)}")
    for labels_in_g, samples in label_conflicts[:10]:
        print(f"    [CONFLICT] classes={labels_in_g} examples={samples}")

    return {
        "table": table,
        "group_table": group_table,
        "sha_leaks": sha_leaks,
        "aug_leaks": aug_leaks,
        "label_conflicts": label_conflicts,
        "skipped_unreadable": skipped_unreadable,
        "total_images": grand,
        "total_groups": len(groups),
        "exact_dup_images": len(records) - len(first_by_sha),
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Split CashVision sorted dataset into train/val/test keeping duplicates and augmented copies grouped.")
    parser.add_argument("--sorted", type=Path, required=True, help="Sorted 8-class folder")
    parser.add_argument("--out", type=Path, required=True, help="Output splits folder")
    parser.add_argument("--train-ratio", type=float, default=0.70)
    parser.add_argument("--val-ratio", type=float, default=0.15)
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--copy", action="store_true", help="Byte-copy instead of hard-linking.")
    parser.add_argument("--dry-run", action="store_true", help="Only print split plan without writing files.")
    args = parser.parse_args()

    res = split_dataset(
        sorted_dir=args.sorted,
        splits_dir=args.out,
        train_ratio=args.train_ratio,
        val_ratio=args.val_ratio,
        seed=args.seed,
        use_hardlink=not args.copy,
        apply=not args.dry_run,
    )
    return 1 if (res["sha_leaks"] or res["aug_leaks"]) else 0


if __name__ == "__main__":
    raise SystemExit(main())
