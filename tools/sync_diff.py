"""Compare the NAS (canonical) against the server copy of the library.

    python tools/sync_diff.py --server-inventory srv.tsv

The server side is produced separately over SSH; this reads that listing and
diffs it against a fresh scan of the NAS. Paths are compared after Unicode NFC
normalisation because SMB and ext4 do not agree on how Japanese filenames with
dakuten are composed.
"""
from __future__ import annotations

import argparse
import sys
import unicodedata
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from nas_lib import ROOT, resolve_root  # noqa: E402

AUDIO_EXT = (".flac", ".mp3", ".wav", ".m4a")


def norm(path: str) -> str:
    return unicodedata.normalize("NFC", path.replace("\\", "/"))


def nas_inventory(root: Path) -> dict[str, int]:
    out = {}
    for p in root.rglob("*"):
        if p.is_file() and p.suffix.lower() in AUDIO_EXT:
            out[norm(str(p.relative_to(root)))] = p.stat().st_size
    return out


def load_server(path: Path) -> dict[str, int]:
    out = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line.strip():
            continue
        size, _, rel = line.partition("\t")
        rel = rel.lstrip("./")
        if Path(rel).suffix.lower() in AUDIO_EXT:
            out[norm(rel)] = int(size)
    return out


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--server-inventory", type=Path, required=True)
    ap.add_argument("--root", type=Path, default=ROOT)
    args = ap.parse_args()

    nas = nas_inventory(resolve_root(args.root))
    srv = load_server(args.server_inventory)
    print(f"NAS   : {len(nas)} files, {sum(nas.values())/2**30:.1f} GB")
    print(f"Server: {len(srv)} files, {sum(srv.values())/2**30:.1f} GB")

    only_nas = sorted(set(nas) - set(srv))
    only_srv = sorted(set(srv) - set(nas))
    common = set(nas) & set(srv)
    size_diff = sorted(r for r in common if nas[r] != srv[r])

    print(f"\n=== NAS のみ ({len(only_nas)}) ===")
    for r in only_nas[:40]:
        print(f"  {nas[r]/2**20:8.1f} MB  {r}")
    if len(only_nas) > 40:
        print(f"  ... 他 {len(only_nas)-40} 件")

    print(f"\n=== サーバのみ ({len(only_srv)}) ===")
    top = {}
    for r in only_srv:
        top.setdefault(r.split("/")[0], []).append(r)
    for folder, items in sorted(top.items(), key=lambda kv: -len(kv[1])):
        print(f"  [{folder}] {len(items)} 件")
        for r in items[:5]:
            print(f"        {r}")
        if len(items) > 5:
            print(f"        ... 他 {len(items)-5} 件")

    print(f"\n=== 両方にあるがサイズ差あり ({len(size_diff)}) ===")
    for r in size_diff[:30]:
        delta = nas[r] - srv[r]
        print(f"  NAS {nas[r]:>11,} / SRV {srv[r]:>11,}  ({delta:+,})  {r}")
    if len(size_diff) > 30:
        print(f"  ... 他 {len(size_diff)-30} 件")

    print(f"\n=== まとめ ===")
    print(f"  同一パス          : {len(common)}")
    print(f"    うちサイズ一致  : {len(common) - len(size_diff)}")
    print(f"    うちサイズ相違  : {len(size_diff)}   ← タグ更新分の想定")
    print(f"  NAS のみ          : {len(only_nas)}")
    print(f"  サーバのみ        : {len(only_srv)}   ← 削除判断が必要")


if __name__ == "__main__":
    main()
