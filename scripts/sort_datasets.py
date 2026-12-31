"""Sort downloaded Mendeley Indian currency datasets into the 8 CashVision class folders.

Classes (PRD section 7): 10, 20, 50, 100, 200, 500, other, empty
- Combines old and new Indian designs (e.g. INDIA10OLD + INDIA10NEW -> 10).
- Maps Rs 2000 notes to 'other'.
- Ignores Thai banknotes (ThaiBankNotes / THAI*).
- Never deletes or modifies original files (copies by default; --link uses NTFS hard links to save disk space).
- Sends ambiguous/unknown labels to 'needs_review/' instead of guessing.
"""

from __future__ import annotations

import argparse
import csv
import os
import re
import shutil
from collections import Counter
from pathlib import Path

CLASSES = ("10", "20", "50", "100", "200", "500", "other", "empty")
IMAGE_EXTS = {".jpg", ".jpeg", ".png", ".bmp", ".webp"}

THAI_PATTERN = re.compile(r"(?:thai\s*bank\s*notes|thaibanknotes|\bthai\s*\d+|\bthai\b)", re.IGNORECASE)

# Ordered from most specific to least specific so 2000 never matches 200/20 and 200 never matches 20.
LABEL_PATTERNS: list[tuple[re.Pattern[str], str]] = [
    (re.compile(r"(?:^|[^0-9])2000(?:[^0-9]|$)"), "other"),
    (re.compile(r"\b(?:two\s*thousand)\b", re.IGNORECASE), "other"),
    (re.compile(r"(?:^|[^0-9])500(?:[^0-9]|$)"), "500"),
    (re.compile(r"\bfive\s*hundred\b", re.IGNORECASE), "500"),
    (re.compile(r"(?:^|[^0-9])200(?:[^0-9]|$)"), "200"),
    (re.compile(r"\btwo\s*hundred\b", re.IGNORECASE), "200"),
    (re.compile(r"(?:^|[^0-9])100(?:[^0-9]|$)"), "100"),
    (re.compile(r"\bone\s*hundred\b", re.IGNORECASE), "100"),
    (re.compile(r"(?:^|[^0-9])50(?:[^0-9]|$)"), "50"),
    (re.compile(r"\bfifty\b", re.IGNORECASE), "50"),
    (re.compile(r"(?:^|[^0-9])20(?:[^0-9]|$)"), "20"),
    (re.compile(r"\btwenty\b", re.IGNORECASE), "20"),
    (re.compile(r"(?:^|[^0-9])10(?:[^0-9]|$)"), "10"),
    (re.compile(r"\bten\b", re.IGNORECASE), "10"),
    (re.compile(r"\b(?:empty|no[_\s-]?note|blank|background|bg)\b", re.IGNORECASE), "empty"),
    (re.compile(r"\b(?:other|others|unknown|non[_\s-]?currency|non[_\s-]?note|coin|coins|card|cards|invalid)\b", re.IGNORECASE), "other"),
]


def _normalize_segment(text: str) -> str:
    return text.replace("_", " ").replace("-", " ")


def is_thai_path(relative_path: Path) -> bool:
    """Return True if folder/filename marks Thai banknotes (ignoring wrapper folders mentioning both Indian and Thai)."""
    for part in relative_path.parts:
        cleaned = _normalize_segment(part).lower()
        # Wrapper zip/extract folder names contain both 'indian' and 'thai' — do not skip Indian notes inside them.
        if "indian" in cleaned and "thai" in cleaned:
            continue
        if THAI_PATTERN.search(cleaned):
            return True
    return False


def _match_text(text: str) -> set[str]:
    cleaned = _normalize_segment(text)
    matches: set[str] = set()
    for pattern, label in LABEL_PATTERNS:
        if pattern.search(cleaned):
            matches.add(label)
            if label == "other" and "2000" in cleaned:
                matches = {"other"}
                break
    return matches


def detect_class(relative_path: Path) -> tuple[str | None, str]:
    """Infer class from folder names first, then filename.

    Returns ("__IGNORE_THAI__" for Thai notes, class name in CLASSES, or None if ambiguous), plus reason.
    """
    if is_thai_path(relative_path):
        return "__IGNORE_THAI__", "ignored_thai_banknote"

    generic = {
        "train", "training", "val", "valid", "validation", "vaidation",
        "test", "testing", "images", "image", "data", "raw", "dataset", "extracted",
        "indianbanknotes", "indian_banknotes", "indian currency dataset",
        "indian_currency_dataset", "indian_currency_dataset1", "indian_thai_banknotes",
    }

    parts = list(relative_path.parts[:-1])
    for folder in reversed(parts):
        if folder.lower() in generic:
            continue
        matches = _match_text(folder)
        if len(matches) == 1:
            return next(iter(matches)), f"folder:{folder}"
        if len(matches) > 1:
            return None, f"ambiguous_folder:{folder}->{sorted(matches)}"

    stem = relative_path.stem
    matches = _match_text(stem)
    if len(matches) == 1:
        return next(iter(matches)), f"filename:{stem}"
    if len(matches) > 1:
        return None, f"ambiguous_filename:{stem}->{sorted(matches)}"
    return None, "no_matching_label"


def inspect_tree(raw_dir: Path) -> None:
    counts: Counter[Path] = Counter()
    for path in sorted(raw_dir.rglob("*")):
        if path.is_file() and path.suffix.lower() in IMAGE_EXTS:
            counts[path.parent.relative_to(raw_dir)] += 1
    if not counts:
        print(f"No image files found under: {raw_dir}")
        return
    print(f"Image folders found under {raw_dir}:")
    for folder, n in sorted(counts.items()):
        guess, reason = detect_class(folder / "sample.jpg")
        print(f"  {str(folder):72s} {n:6d} images -> {guess or 'needs_review'} ({reason})")


def _safe_dest_name(dataset_tag: str, src: Path, rel: Path) -> str:
    # Keep dataset tag + immediate class folder + original filename so Augmentor names stay parseable.
    parent_tag = re.sub(r"[^A-Za-z0-9._-]", "_", rel.parent.name) if rel.parent.name else "root"
    clean_name = re.sub(r"[^A-Za-z0-9._-]", "_", src.name)
    return f"{dataset_tag}__{parent_tag}__{clean_name}"


def sort_datasets(raw_dir: Path, out_dir: Path, apply: bool, use_hardlink: bool = False) -> dict[str, int]:
    """Scan raw_dir and plan (or perform) copying/hard-linking into out_dir/<class>, needs_review/, or ignored."""
    summary: Counter[str] = Counter()
    rows: list[tuple[str, str, str, str]] = []

    if apply:
        for cls in CLASSES:
            (out_dir / cls).mkdir(parents=True, exist_ok=True)
        (out_dir / "needs_review").mkdir(parents=True, exist_ok=True)

    for src in sorted(raw_dir.rglob("*")):
        if not src.is_file() or src.suffix.lower() not in IMAGE_EXTS:
            continue
        rel = src.relative_to(raw_dir)
        dataset_tag = re.sub(r"[^A-Za-z0-9_-]", "_", rel.parts[0]) if len(rel.parts) > 1 else "root"
        cls, reason = detect_class(rel)

        if cls == "__IGNORE_THAI__":
            summary["ignored_thai"] += 1
            rows.append((str(rel), "ignored_thai", reason, ""))
            continue

        target_bucket = cls if cls in CLASSES else "needs_review"
        dest_name = _safe_dest_name(dataset_tag, src, rel)
        dest = out_dir / target_bucket / dest_name

        counter = 1
        while dest.exists():
            dest = out_dir / target_bucket / f"{Path(dest_name).stem}_{counter}{src.suffix.lower()}"
            counter += 1

        if apply:
            if use_hardlink:
                try:
                    os.link(src, dest)
                except OSError:
                    shutil.copy2(src, dest)
            else:
                shutil.copy2(src, dest)
        summary[target_bucket] += 1
        rows.append((str(rel), target_bucket, reason, str(dest.relative_to(out_dir))))

    if apply:
        report_path = out_dir / "sort_report.csv"
        with report_path.open("w", newline="", encoding="utf-8") as fh:
            writer = csv.writer(fh)
            writer.writerow(["source_relative_path", "destination_bucket", "rule", "destination_relative_path"])
            writer.writerows(rows)
        print(f"Report written to: {report_path}")

    mode = (
        ("HARD-LINKED (0 extra disk space; originals untouched)" if use_hardlink else "COPIED (originals untouched)")
        if apply
        else "DRY RUN (nothing written; add --apply)"
    )
    print(f"\n=== {mode} ===")
    for bucket in (*CLASSES, "needs_review", "ignored_thai"):
        print(f"  {bucket:14s}: {summary[bucket]:6d}")
    print(f"  {'TOTAL_SORTED':14s}: {sum(summary[c] for c in CLASSES):6d}")
    if summary["needs_review"] > 0:
        print("\nACTION NEEDED: Check 'needs_review/' manually. Do not guess unclear labels.")
    return dict(summary)


def main() -> int:
    parser = argparse.ArgumentParser(description="Sort downloaded Indian currency datasets into the 8 CashVision class folders.")
    parser.add_argument("--raw", type=Path, required=True, help="Folder containing extracted datasets")
    parser.add_argument("--out", type=Path, required=True, help="Output folder for sorted 8-class folders")
    parser.add_argument("--inspect", action="store_true", help="Only print discovered folder tree and guessed class rules.")
    parser.add_argument("--apply", action="store_true", help="Actually write sorted files.")
    parser.add_argument("--link", action="store_true", help="Use NTFS hard links instead of byte-copying (saves disk space; originals untouched).")
    args = parser.parse_args()

    if not args.raw.exists():
        print(f"ERROR: Raw folder does not exist: {args.raw}")
        return 1
    if args.inspect:
        inspect_tree(args.raw)
        return 0
    sort_datasets(args.raw, args.out, apply=args.apply, use_hardlink=args.link)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
