"""Apply a reviewed plan CSV to the NAS library.

    python tools/tag_apply.py fixes/plan_20260731.csv                # dry run
    python tools/tag_apply.py fixes/plan_20260731.csv --only いきものがかり
    python tools/tag_apply.py fixes/plan_20260731.csv --apply

Only what the CSV says is written. Rows whose `proposed` is empty are skipped,
and a row whose `current` no longer matches the file is skipped as well so a
stale plan can never silently overwrite newer edits.
"""
from __future__ import annotations

import argparse
import csv
import sys
import unicodedata
from collections import Counter, defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from nas_lib import ROOT, read_tags, resolve_root, write_fields  # noqa: E402


# tag_audit records `current` as the value physically stored in the file, so
# the drift check has to compare against the same representation rather than
# the normalised one read_tags() derives while parsing "n/m".
STORED_KEY = {
    "TRACK": "TRACK_RAW",
    "DISC": "DISC_RAW",
    "TRACKTOTAL": "TRACKTOTAL_STORED",
    "DISCTOTAL": "DISCTOTAL_STORED",
}


def load(plan: Path) -> dict[str, list[dict]]:
    """Group plan rows by file.

    Paths are written by the Windows-side audit, so separators are normalised
    and names are NFC-composed; SMB and ext4 disagree on how Japanese names
    with dakuten are stored, and the plan must resolve on both.
    """
    grouped: dict[str, list[dict]] = defaultdict(list)
    with open(plan, encoding="utf-8-sig", newline="") as fh:
        for row in csv.DictReader(fh):
            rel = unicodedata.normalize("NFC", row["file"].replace("\\", "/"))
            row["file"] = rel
            grouped[rel].append(row)
    return grouped


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("plan", type=Path)
    ap.add_argument("--root", type=Path, default=ROOT)
    ap.add_argument("--only", default="",
                    help="only files whose relative path starts with this")
    ap.add_argument("--apply", action="store_true",
                    help="actually write; without it nothing is modified")
    args = ap.parse_args()

    grouped = load(args.plan)
    stats = Counter()
    touched = 0

    for rel, rows in sorted(grouped.items()):
        if args.only and not rel.startswith(args.only):
            continue
        path = resolve_root(args.root) / rel
        if not path.exists():
            print(f"MISSING  {rel}")
            stats["missing"] += 1
            continue

        current = read_tags(path)
        updates: dict[str, str] = {}
        for row in rows:
            field, proposed = row["field"], row["proposed"]
            stored = current.get(STORED_KEY.get(field, field), "")
            if not proposed:
                stats["skipped:empty"] += 1
                continue
            if stored != row["current"]:
                print(f"DRIFT    {rel} [{field}] "
                      f"file={stored!r} plan={row['current']!r}")
                stats["skipped:drift"] += 1
                continue
            if stored == proposed:
                stats["skipped:nochange"] += 1
                continue
            updates[field] = proposed
            stats[f"field:{field}"] += 1

        if not updates:
            continue
        touched += 1
        print(f"{'WRITE' if args.apply else 'PLAN '}    {rel}")
        for field, value in updates.items():
            was = current.get(STORED_KEY.get(field, field), "")
            print(f"           {field}: {was!r} -> {value!r}")
        if args.apply:
            try:
                write_fields(path, updates)
            except Exception as exc:  # keep going; report at the end
                print(f"ERROR    {rel}: {type(exc).__name__}: {exc}")
                stats["error"] += 1

    print(f"\n{'wrote' if args.apply else 'would write'} {touched} files")
    for key, count in sorted(stats.items()):
        print(f"  {count:5}  {key}")
    if not args.apply:
        print("\n(dry run -- pass --apply to write)")


if __name__ == "__main__":
    main()
