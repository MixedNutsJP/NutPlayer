"""Emit the one-sided file lists needed to reconcile NAS and server.

    python tools/sync_lists.py --server-inventory srv.tsv --out-dir fixes

Writes NUL-free, newline-separated relative paths suitable for `tar -T`.
The ラブライブ 夏への扉 pair is skipped: the two sides hold the same track under
names that differ only by a trailing dot, so copying either way would create a
duplicate rather than fix anything.
"""
from __future__ import annotations

import argparse
import sys
import unicodedata
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from nas_lib import ROOT, resolve_root  # noqa: E402

AUDIO = (".flac", ".mp3", ".wav", ".m4a")
SKIP_STEMS = {"夏への扉 Never end ver.", "夏への扉 Never end ver"}


def norm(s: str) -> str:
    return unicodedata.normalize("NFC", s.replace("\\", "/"))


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--server-inventory", type=Path, required=True)
    ap.add_argument("--out-dir", type=Path, default=Path("fixes"))
    ap.add_argument("--root", type=Path, default=ROOT)
    args = ap.parse_args()

    root = resolve_root(args.root)
    nas = {norm(str(p.relative_to(root)))
           for p in root.rglob("*")
           if p.is_file() and p.suffix.lower() in AUDIO}
    srv = set()
    for line in args.server_inventory.read_text(encoding="utf-8").splitlines():
        if not line.strip():
            continue
        _, _, rel = line.partition("\t")
        rel = rel.lstrip("./")
        if Path(rel).suffix.lower() in AUDIO:
            srv.add(norm(rel))

    skip = lambda r: Path(r).stem in SKIP_STEMS
    to_server = sorted(r for r in nas - srv if not skip(r))
    to_nas = sorted(r for r in srv - nas if not skip(r))
    skipped = sorted(r for r in (nas ^ srv) if skip(r))

    # newline="\n" is required: the default translates to CRLF on Windows and
    # tar would then treat the trailing \r as part of the filename.
    args.out_dir.mkdir(exist_ok=True)
    for name, items in (("copy_to_server.txt", to_server),
                        ("copy_to_nas.txt", to_nas)):
        with open(args.out_dir / name, "w", encoding="utf-8", newline="\n") as fh:
            fh.write("\n".join(items) + "\n")

    print(f"NAS  -> server : {len(to_server)} files")
    print(f"server -> NAS  : {len(to_nas)} files")
    print(f"\n除外 (同一曲・ファイル名のみ相違): {len(skipped)}")
    for r in skipped:
        print(f"  {r}")


if __name__ == "__main__":
    main()
