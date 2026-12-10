"""THE IDOLM@STER フォルダの二重置きを解消する。

背景（2026-08-02 の調査）:
    `THE IDOLM@STER/` 直下に 92 ファイル、その下のアルバムフォルダ 6 つに 91 ファイルが
    あり、直下の 91 ファイルはサブフォルダ側と **FLAC の STREAMINFO に記録された
    音声 MD5 が完全に一致**していた。タグ（ALBUM / DISCNUMBER / TRACKNUMBER）も同一で、
    「同じ曲が複数のアルバムに正規収録されている」ケースではない。
    公式の収録曲（Spotify で確認）でも 4 枚に共通する曲は 1 曲も無い。

    残る 1 件 `LOVEオーダーメイド.flac` だけは音声 MD5 が一意（274.520 秒 =
    サブフォルダ側より 0.72 秒長い別リップ）。タグは同じ disc2/track8 を主張するため、
    残すとアルバムに 2 行並ぶ。利用者の判断で削除対象に含めた。

削除するのは**直下のベタ置きだけ**。アルバムごとにフォルダが分かれた状態を残す。

使い方:
    python dedupe_idolmaster.py            # dry-run。何も消さない
    python dedupe_idolmaster.py --apply    # 実行
"""
import argparse
import json
import os
import sys
import collections
from datetime import datetime, timezone
from pathlib import Path

from mutagen.flac import FLAC

sys.path.insert(0, str(Path(__file__).resolve().parent))
from nas_lib import resolve_root  # noqa: E402


def nas_root() -> str:
    """対象フォルダ。

    ライブラリのルートは環境変数 `NUTPLAYER_LIBRARY_ROOT` から取る
    （docs/adr/0074 決定5）。**直書きしない** — 走らせる人ごとに違うパスで、
    このリポジトリは公開されている。

    呼ぶのを `main` の中に留めるのは、`--help` を環境変数なしで出せるようにするため。
    """
    return str(resolve_root(None) / "THE IDOLM@STER")
MANIFEST_DIR = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "fixes")

TAG_KEYS = ("album", "albumartist", "artist", "discnumber", "tracknumber", "title", "date")


def read(path, rel, name):
    f = FLAC(path)
    return {
        "rel": rel,
        "name": name,
        "path": path,
        "size": os.path.getsize(path),
        "audio_md5": format(f.info.md5_signature, "032x"),
        "seconds": round(f.info.length, 3),
        "total_samples": f.info.total_samples,
        "tags": {k: (f.get(k, [""])[0] or "").strip() for k in TAG_KEYS},
    }


def scan(root):
    out = []
    for dirpath, dirs, files in os.walk(root):
        rel = os.path.relpath(dirpath, root).replace(os.sep, "/")
        for name in sorted(files):
            if name.lower().endswith(".flac"):
                out.append(read(os.path.join(dirpath, name), rel, name))
    return out


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--apply", action="store_true", help="実際に削除する")
    args = parser.parse_args()

    root = nas_root()
    files = scan(root)
    roots = [f for f in files if f["rel"] == "."]
    subs = [f for f in files if f["rel"] != "."]
    print(f"直下 {len(roots)} ファイル / サブフォルダ {len(subs)} ファイル / 計 {len(files)}")

    by_audio = collections.defaultdict(list)
    for f in subs:
        by_audio[f["audio_md5"]].append(f)

    # 削除対象と、その根拠（サブフォルダ側の対応ファイル）を組にする
    targets = []
    unmatched = []
    for f in roots:
        twin = by_audio.get(f["audio_md5"])
        if twin:
            targets.append((f, twin[0], "音声 MD5 が一致"))
        else:
            # 音声が一致する相手が居ないもの。曲名でサブフォルダ側を探す。
            same_title = [s for s in subs if s["tags"]["title"] == f["tags"]["title"]]
            if same_title:
                targets.append((f, same_title[0], "別リップ（曲は同じ・音声は不一致）"))
            else:
                unmatched.append(f)

    print(f"削除対象 {len(targets)} / 対応が見つからないもの {len(unmatched)}")
    print()

    if unmatched:
        print("!! サブフォルダ側に対応が無いファイル。**削除しない**")
        for f in unmatched:
            print(f"   {f['name']}  {f['size']:,} B  album={f['tags']['album']!r}")
        print()

    # サブフォルダ側が 1 ファイルも消えないことを念のため確認する
    assert all(t[1]["rel"] != "." for t in targets), "残す側に直下のファイルが混ざっている"

    total = sum(t[0]["size"] for t in targets)
    print(f"削除する合計サイズ: {total / 1024 ** 3:.2f} GB")
    print()
    print("=== 削除対象（先頭10件）===")
    for f, twin, why in targets[:10]:
        print(f"  {f['name']}")
        print(f"      {why} → 残す: [{twin['rel']}] {twin['name']}")
    if len(targets) > 10:
        print(f"  … 他 {len(targets) - 10} 件")
    print()

    stamp = datetime.now(timezone.utc).strftime("%Y%m%d")
    manifest_path = os.path.join(MANIFEST_DIR, f"dedupe_idolmaster_{stamp}.json")
    manifest = {
        "created_at": datetime.now(timezone.utc).isoformat(),
        "nas_root": root,
        "reason": "THE IDOLM@STER 直下のベタ置きがサブフォルダ側と音声 MD5 で一致する二重置きだったため",
        "removed": [
            {
                "rel_path": f"THE IDOLM@STER/{f['name']}",
                "size": f["size"],
                "audio_md5": f["audio_md5"],
                "seconds": f["seconds"],
                "total_samples": f["total_samples"],
                "tags": f["tags"],
                "kept_instead": f"THE IDOLM@STER/{twin['rel']}/{twin['name']}",
                "kept_audio_md5": twin["audio_md5"],
                "why": why,
            }
            for f, twin, why in targets
        ],
    }
    os.makedirs(MANIFEST_DIR, exist_ok=True)
    with open(manifest_path, "w", encoding="utf-8") as fp:
        json.dump(manifest, fp, ensure_ascii=False, indent=2)
    print(f"記録を書き出した: {manifest_path}")

    if not args.apply:
        print()
        print("dry-run。何も削除していない。実行するには --apply を付ける")
        return 0

    print()
    print("削除を実行する…")
    removed = 0
    for f, twin, why in targets:
        os.remove(f["path"])
        removed += 1
    print(f"削除した: {removed} ファイル")

    after = scan(root)
    print()
    print("=== 削除後の状態 ===")
    per = collections.Counter(f["rel"] for f in after)
    for rel, n in sorted(per.items()):
        print(f"  {n:>4}  {rel}")
    print(f"  計 {len(after)} ファイル")
    return 0


if __name__ == "__main__":
    sys.exit(main())
