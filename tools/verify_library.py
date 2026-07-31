"""Post-apply verification of the NAS library."""
from __future__ import annotations

import sys
from collections import Counter
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from nas_lib import (  # noqa: E402
    ROOT, has_replacement_char, is_held, iter_audio, looks_lossy_mojibake,
    read_flac_raw, read_tags,
)

rows = []
invalid_utf8 = []
mojibake = []
for i, path in enumerate(iter_audio(ROOT), 1):
    tags = read_tags(path)
    rows.append((path, tags))
    blob = f"{tags['ARTIST']}{tags['ALBUMARTIST']}{tags['ALBUM']}{tags['TITLE']}"
    if has_replacement_char(blob):
        invalid_utf8.append(path)
    if looks_lossy_mojibake(blob):
        mojibake.append(path)
    if path.suffix.lower() == ".flac":
        raw = read_flac_raw(path)
        if raw and any(bad for _, bad in raw.values()):
            invalid_utf8.append(path)
    if i % 500 == 0:
        print(f"  {i} ...", flush=True)

held = [p for p, _ in rows if is_held(p)]
active = [(p, t) for p, t in rows if not is_held(p)]

print(f"\nfiles: {len(rows)}  (held: {len(held)})")
print(f"\n=== 破損タグ ===")
print(f"  不正UTF-8 (生バイト検査含む): {len(set(invalid_utf8))}")
print(f"  Latin-1 化け残り            : {len(mojibake)}")

print(f"\n=== 欠落 ===")
for field in ("ARTIST", "ALBUMARTIST", "ALBUM", "TITLE"):
    missing = [p for p, t in active if not t[field]]
    print(f"  {field:12} 欠落: {len(missing)}")
    for p in missing[:5]:
        print(f"      {p.relative_to(ROOT)}")

print(f"\n=== 異なり数 ===")
for field in ("ARTIST", "ALBUMARTIST", "ALBUM"):
    print(f"  {field:12} {len({t[field] for _, t in active if t[field]})}")
print(f"  folder       {len({p.relative_to(ROOT).parts[0] for p, _ in active})}")

print(f"\n=== ALBUMARTIST 上位 ===")
for v, c in Counter(t["ALBUMARTIST"] for _, t in active if t["ALBUMARTIST"]
                    ).most_common(12):
    print(f"  {c:5}  {v}")

print(f"\n=== TRACK/DISC 形式 ===")
print("  TRACK  " + str(Counter(
    "slash" if "/" in t["TRACK_RAW"] else
    "zero-pad" if t["TRACK_RAW"][:1] == "0" and len(t["TRACK_RAW"]) > 1 else
    "int" if t["TRACK_RAW"] else "empty" for _, t in active)))
print("  DISC   " + str(Counter(
    "slash" if "/" in t["DISC_RAW"] else
    "zero-pad" if t["DISC_RAW"][:1] == "0" and len(t["DISC_RAW"]) > 1 else
    "int" if t["DISC_RAW"] else "empty" for _, t in active)))

print(f"\n=== m3u8 参照 ===")
for m3u in ROOT.rglob("*.m3u8"):
    total = missing = 0
    for line in m3u.read_text(encoding="utf-8", errors="replace").splitlines():
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        total += 1
        if not (m3u.parent / line).exists() and not Path(line).exists():
            missing += 1
    print(f"  {m3u.name}: {total} 参照 / 解決不能 {missing}")
