"""Dump every tag on the NAS library to JSON, and restore from that dump.

    python tools/tag_backup.py dump                      -> fixes/backup_<date>.json
    python tools/tag_backup.py restore fixes/backup_X.json --apply

The dump is the rollback for every change made by tag_apply.py, so it must be
taken before the first write.
"""
from __future__ import annotations

import argparse
import json
import sys
from datetime import date
from pathlib import Path

import mutagen

sys.path.insert(0, str(Path(__file__).parent))
from nas_lib import (  # noqa: E402
    ROOT,
    iter_audio,
    read_flac_raw,
    read_tags,
    resolve_root,
    write_fields,
)

OUT_DIR = Path(__file__).resolve().parent.parent / "fixes"


def dump(root: Path) -> Path:
    OUT_DIR.mkdir(exist_ok=True)
    out_path = OUT_DIR / f"backup_{date.today():%Y%m%d}.json"
    records = []
    for i, path in enumerate(iter_audio(root), 1):
        rel = str(path.relative_to(root))
        entry = {"rel": rel, "fields": read_tags(path)}
        # Keep the undecodable originals as hex so a restore is byte-exact.
        if path.suffix.lower() == ".flac":
            raw = read_flac_raw(path)
            if raw and any(invalid for _, invalid in raw.values()):
                entry["raw_cp932"] = {k: v for k, (v, bad) in raw.items() if bad}
        records.append(entry)
        if i % 400 == 0:
            print(f"  {i} ...", flush=True)
    out_path.write_text(
        json.dumps(records, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    print(f"dumped {len(records)} files -> {out_path}")
    return out_path


def restore(root: Path, backup: Path, apply: bool) -> None:
    records = json.loads(backup.read_text(encoding="utf-8"))
    changed = 0
    for rec in records:
        path = root / rec["rel"]
        if not path.exists():
            print(f"  MISSING {rec['rel']}")
            continue
        current = read_tags(path)
        target = rec["fields"]
        diff = {k: v for k, v in target.items() if current.get(k, "") != v}
        if not diff:
            continue
        changed += 1
        print(f"  {rec['rel']}: {list(diff)}")
        if apply:
            write_fields(path, diff)
    print(f"{'restored' if apply else 'would restore'} {changed} files")


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("mode", choices=["dump", "restore"])
    ap.add_argument("backup", nargs="?", type=Path)
    ap.add_argument("--root", type=Path, default=ROOT)
    ap.add_argument("--apply", action="store_true")
    args = ap.parse_args()

    if args.mode == "dump":
        dump(resolve_root(args.root))
    else:
        if not args.backup:
            ap.error("restore needs a backup file")
        restore(resolve_root(args.root), args.backup, args.apply)


if __name__ == "__main__":
    main()
