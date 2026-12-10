"""Audit the NAS library and emit a one-row-per-change CSV for human review.

    python tools/tag_audit.py                  -> fixes/plan_<date>.csv + summary
    python tools/tag_audit.py --summary-only   -> counts only, no CSV

Nothing here writes to the library. The CSV it produces is the only thing
tag_apply.py will act on, so editing `proposed` (or deleting a row) is how you
overrule any judgement made below.
"""
from __future__ import annotations

import argparse
import csv
import re
import sys
from collections import Counter
from datetime import date
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from nas_lib import (  # noqa: E402
    ROOT,
    resolve_root,
    folder_artist,
    has_replacement_char,
    is_held,
    iter_audio,
    looks_lossy_mojibake,
    normalize_text,
    read_flac_raw,
    recover_latin1_cp932,
    read_tags,
    rel_parts,
)

OUT_DIR = Path(__file__).resolve().parent.parent / "fixes"

# --- category C: confirmed naming corrections -----------------------------
NAME_FIXES = {
    "いきものががり": ("いきものがかり", "誤字 (公式: いきものがかり)"),
    "DECOx27": ("DECO*27", "表記統一 (公式: DECO*27)"),
    "Silent Siren": ("SILENT SIREN", "2016-12-30 に公式表記変更"),
}

# --- K-ON! character singles -----------------------------------------------
# 「けいおん!」イメージソング (2009, ポニーキャニオン). Each single is
# 1: 担当楽器の歌 / 2: イメージソング / 3: 『レッツゴー』ソロ版.
# https://ja.wikipedia.org/wiki/「けいおん!」イメージソング
_KEION_SINGLE = "「けいおん!」イメージソング {}"
_KEION_MINI = "「けいおん!」劇中歌ミニアルバム 放課後ティータイム"
_HTT = "桜高軽音部 (豊崎愛生, 日笠陽子, 佐藤聡美, 寿美菜子)"

def _single(char, cv, track):
    return {"ALBUM": _KEION_SINGLE.format(char),
            "ARTIST": f"{char}({cv})", "ALBUMARTIST": f"{char}({cv})",
            "TRACK": str(track)}

FILE_OVERRIDES = {
    "けいおん\\ギー太に首ったけ.mp3": _single("平沢唯", "豊崎愛生", 1),
    "けいおん\\Sunday Siesta.mp3": _single("平沢唯", "豊崎愛生", 2),
    "けいおん\\「レッツゴー」平沢唯Ver.mp3": _single("平沢唯", "豊崎愛生", 3),
    "けいおん\\Heart Goes Boom.mp3": _single("秋山澪", "日笠陽子", 1),
    "けいおん\\(Hello Little Girl).mp3": _single("秋山澪", "日笠陽子", 2),
    "けいおん\\「レッツゴー」秋山澪Ver.mp3": _single("秋山澪", "日笠陽子", 3),
    "けいおん\\Girly Storm 疾走 Stick.mp3": _single("田井中律", "佐藤聡美", 1),
    "けいおん\\けいおん!キャラソン 田井中律 「目指せハッピー100%↑↑↑」.mp3":
        _single("田井中律", "佐藤聡美", 2),
    "けいおん\\田井中律「レッツゴー.mp3": _single("田井中律", "佐藤聡美", 3),
    "けいおん\\Dear My Keys ~鍵盤の魔法~.mp3": _single("琴吹紬", "寿美菜子", 1),
    "けいおん\\Humming Bird.mp3": _single("琴吹紬", "寿美菜子", 2),
    "けいおん\\「レッツゴー」紬Ver_).mp3": _single("琴吹紬", "寿美菜子", 3),
    "けいおん\\じゃじゃ馬Way To Go.mp3": _single("中野梓", "竹達彩奈", 1),
    "けいおん\\私は私の道を行く.mp3": _single("中野梓", "竹達彩奈", 2),
    "けいおん\\「レッツゴー」(梓Ver_).mp3": _single("中野梓", "竹達彩奈", 3),
    "けいおん\\Lovely Sister LOVE .mp3": _single("平沢憂", "米澤円", 1),
    "けいおん\\Oui!愛言葉.mp3": _single("平沢憂", "米澤円", 2),
    "けいおん\\「Coolly Hotty Tension Hi!!.mp3": _single("真鍋和", "藤東知夏", 1),
    "けいおん\\プロローグ.mp3": _single("真鍋和", "藤東知夏", 2),
    # 劇中歌ミニアルバム (2009-07-22). Track order not confirmed, so no TRACK.
    "けいおん\\カレーのちライス.mp3":
        {"ALBUM": _KEION_MINI, "ARTIST": _HTT, "ALBUMARTIST": "放課後ティータイム"},
    "けいおん\\わたしの恋はホッチキス唯&澪 MainVo .mp3":
        {"ALBUM": _KEION_MINI, "ARTIST": _HTT, "ALBUMARTIST": "放課後ティータイム"},
    "けいおん\\ふわふわ時間 唯MainVo .mp3":
        {"ALBUM": _KEION_MINI, "ARTIST": _HTT, "ALBUMARTIST": "放課後ティータイム"},
    "けいおん\\ふでペン ~ボールペン~【vo：唯&澪.mp3":
        {"ALBUM": _KEION_MINI, "ARTIST": _HTT, "ALBUMARTIST": "放課後ティータイム"},
    # 桜高軽音部 名義のシングル
    "けいおん\\Cagayake! GIRLS.mp3": {"ALBUMARTIST": "桜高軽音部"},
    "けいおん\\Don't say _lazy_.mp3": {"ALBUMARTIST": "桜高軽音部"},
    "けいおん\\翼をください.mp3": {
        "ALBUM": "TVアニメ「けいおん!」劇中歌 ふわふわ時間",
        "ARTIST": _HTT, "ALBUMARTIST": "桜高軽音部", "TRACK": "2"},
    "けいおん\\天使にふれたよ.mp3": {
        "ALBUM": "TVアニメ「けいおん!!」劇中歌集 放課後ティータイム II",
        "ARTIST": "放課後ティータイム", "ALBUMARTIST": "放課後ティータイム"},
    # ラジオCD。Track 5 が『レッツゴー』(唯・澪・律・紬・梓Mix)。
    # https://ja.wikipedia.org/wiki/らじおん!
    "けいおん\\レッツゴー!【5人バージョン】.mp3": {
        "ALBUM": "TVアニメ「けいおん!」「らじおん!」スペシャル Vol.1",
        "ARTIST": "桜高軽音部 (豊崎愛生, 日笠陽子, 佐藤聡美, 寿美菜子, 竹達彩奈)",
        "ALBUMARTIST": "桜高軽音部", "TRACK": "5"},
    # 抽選特典CD (2009, 応募締切 09-30)。公式表記はコーラスがハスキー唯 =
    # メインは澪、という読み。ARTIST が秋山澪単独であること、尺が通常版より
    # 16秒短いこと (ラップ欠落) と整合するが、確証は取れていない。
    "けいおん\\ふわふわ時間(澪ラップなしver.).mp3": {
        "ALBUM": '「けいおん!」連動応募スペシャルCD "ふわふわ時間" '
                 "#6『学園祭!』バージョン",
        "ALBUMARTIST": "桜高軽音部",
        "_reason": "収録作品の推定 (特典CDの公式表記・尺・ARTIST から。要確認)"},
}

# Folder name -> canonical artist, used when filling an empty ALBUMARTIST.
# The folder is a filesystem-safe approximation, not always the real name.
FOLDER_CANON = {
    "DECO27": "DECO*27",
    "SilentSiren": "SILENT SIREN",
}

# --- category B: values a mapping must supply -----------------------------
# Left empty: every case found so far round-trips losslessly through
# recover_latin1_cp932(). Add entries here only if a value resists that.
LOSSY_FIXES: dict[str, str] = {}

# --- category F: rips that matched no CDDB entry --------------------------
# Everything in these folders is a placeholder rather than a real tag.
PATH_OVERRIDES = {
    ("BEMANI", "BEMANI ReGLOSS"): {
        "ALBUM": "ReGLOSS × BEMANI",
        "ALBUMARTIST": "ReGLOSS",
    },
    ("MixedNuts",): {
        "ALBUM": "MixedNuts",
    },
    # The folder name here is the series, not the artist; the unit is the
    # correct album artist for everything underneath.
    ("けいおん", "放課後ティータイム"): {
        "ALBUMARTIST": "放課後ティータイム",
    },
    # ゲームOST。作曲は稲毛謙介と山岡晃の2名。
    # https://en.wikipedia.org/wiki/Silent_Hill_f
    ("SILENT HILL f - Soundtrack",): {
        "ALBUM": "SILENT HILL f - Soundtrack",
        "ARTIST": "Kensuke Inage, Akira Yamaoka",
        "ALBUMARTIST": "Kensuke Inage, Akira Yamaoka",
    },
}

# ReGLOSS × BEMANI (2025-09-29 コラボ配信): per-track vocalist.
# https://remywiki.com/ReGLOSS_x_BEMANI
TITLE_ARTIST = {
    "murmur twins (guitar pop ver.)": "音乃瀬奏",
    "カジノファイヤーことみちゃん": "一条莉々華",
    "朱と碧のランページ": "儒烏風亭らでん",
    "リメンバーリメンバー": "轟はじめ",
    "Shooting Star": "ReGLOSS",
}

PLACEHOLDER_ARTISTS = {"Unknown Artist", "Unknown", "不明なアーティスト"}
PLACEHOLDER_ALBUMS = re.compile(r"^(CD|Unknown Album|Audio CD)\s*(\(.*\))?$", re.I)
PLACEHOLDER_TITLE = re.compile(r"^Track\s*0*(\d{1,3})$", re.I)

TRACK_IN_NAME = re.compile(r"^\s*(\d{1,3})[\s._\-]")

# Shortest existing title still treated as an ID3v1 truncation rather than a
# deliberately short name.
TRUNCATED_MIN = 25


class Row(dict):
    pass


def plan_for_file(path: Path, root: Path) -> list[Row]:
    rel = str(path.relative_to(root))
    parts = rel_parts(path, root)
    folder = folder_artist(path, root)
    tags = read_tags(path)
    rows: list[Row] = []

    raw = read_flac_raw(path) if path.suffix.lower() == ".flac" else None
    recovered = {}
    if raw:
        for key, (value, invalid) in raw.items():
            if invalid:
                recovered[key.upper()] = value

    overrides: dict[str, str] = {}
    for prefix, values in PATH_OVERRIDES.items():
        if parts[: len(prefix)] == prefix:
            overrides.update(values)
    overrides.update(FILE_OVERRIDES.get(rel, {}))
    override_reason = overrides.pop("_reason",
                                    "収録作品の明示指定 (公式ディスコグラフィ照合)")

    def emit(field, proposed, cats, reason):
        current = tags.get(field, "")
        if proposed == current:
            return
        rows.append(Row(file=rel, field=field, current=current,
                        proposed=proposed, category="+".join(cats), reason=reason))

    def is_placeholder(field, value):
        if field == "ARTIST":
            return value in PLACEHOLDER_ARTISTS
        if field == "ALBUM":
            return bool(PLACEHOLDER_ALBUMS.match(value))
        if field == "TITLE":
            return bool(PLACEHOLDER_TITLE.match(value))
        return False

    for field in ("ARTIST", "ALBUMARTIST", "ALBUM", "TITLE"):
        value = tags.get(field, "")
        cats: list[str] = []
        reasons: list[str] = []

        # A: undecodable bytes -> exact CP932 recovery from the raw block
        if has_replacement_char(value) and field in recovered:
            value = recovered[field]
            cats.append("A")
            reasons.append("CP932 復元")

        # B: CP932 bytes surfacing as Latin-1 (ID3v2.3 ISO-8859-1 frames)
        elif looks_lossy_mojibake(value):
            recovered_b = LOSSY_FIXES.get(value) or recover_latin1_cp932(value)
            if recovered_b:
                value = recovered_b
                cats.append("B")
                reasons.append("文字化け復元 (Latin-1→CP932)")
            else:
                rows.append(Row(file=rel, field=field, current=value, proposed="",
                                category="B", reason="要調査: 文字化け・復元候補未確定"))
                continue

        # C: confirmed naming corrections
        if field in ("ARTIST", "ALBUMARTIST") and value in NAME_FIXES:
            value, why = NAME_FIXES[value]
            cats.append("C")
            reasons.append(why)

        # F: placeholders left by a rip that matched no disc database entry
        if is_placeholder(field, value):
            replacement = ""
            if field == "TITLE":
                replacement = path.stem
            elif field == "ARTIST":
                replacement = TITLE_ARTIST.get(path.stem, "")
            elif field == "ALBUM":
                replacement = overrides.get("ALBUM", "")
            if replacement:
                value = replacement
                cats.append("F")
                reasons.append(f"プレースホルダ置換 ({tags.get(field)!r})")
            else:
                rows.append(Row(file=rel, field=field, current=value, proposed="",
                                category="F",
                                reason="要調査: プレースホルダのまま・置換候補未確定"))
                continue

        # Explicit corrections take precedence over the folder default, but a
        # folder-level override only fills a blank -- it must not flatten an
        # existing album artist that already names the unit and its members.
        if field in overrides and value != overrides[field] and (
                not value or rel in FILE_OVERRIDES):
            value = overrides[field]
            cats.append("F")
            reasons.append(override_reason
                           if rel in FILE_OVERRIDES else "アルバム単位の明示指定")

        # D: fill an empty ALBUMARTIST from the folder (never overwrite)
        if field == "ALBUMARTIST" and not value:
            value = FOLDER_CANON.get(folder, folder)
            cats.append("D")
            reasons.append("欠落補完 (フォルダ名)")

        # F: fill other empty fields where the source is unambiguous
        if field == "TITLE":
            # Strip a leading track number: it is captured separately below,
            # and leaving it in the title reads badly in every player.
            from_name = TRACK_IN_NAME.sub("", path.stem).strip() or path.stem
            if not value:
                value = from_name
                cats.append("F")
                reasons.append("欠落補完 (ファイル名)")
            elif (len(value) >= TRUNCATED_MIN
                  and (path.stem.startswith(value) or from_name.startswith(value))
                  and from_name != value):
                # ID3v1 capped titles at 30 characters and the truncation was
                # carried into ID3v2. The length floor keeps deliberately short
                # titles ("LAND" for "LAND (Album Version).flac") out of scope.
                value = from_name
                cats.append("F")
                reasons.append("切り詰められたタイトルを復元 (ID3v1の30文字制限)")
        if not value and field == "ALBUM" and len(parts) >= 3:
            value = parts[-2]
            cats.append("F")
            reasons.append("欠落補完 (アルバムフォルダ名)")
        if not value and field == "ARTIST":
            value = FOLDER_CANON.get(folder, folder)
            cats.append("F")
            reasons.append("欠落補完 (フォルダ名)")

        # E: character-width / tilde normalisation
        if field in ("ALBUM", "TITLE"):
            normalized = normalize_text(value)
            if normalized != value:
                value = normalized
                cats.append("E")
                reasons.append("文字種正規化 (全角英数→半角, チルダ統一)")

        if cats:
            emit(field, value, cats, " / ".join(reasons))

    # G: numeric formats -- compare against what is physically stored, not
    # against the value read_tags already normalised while parsing "n/m".
    for field in ("TRACK", "DISC"):
        num = tags.get(field, "")
        total = tags.get(field + "TOTAL", "")
        stored_num = tags.get(field + "_RAW", "")
        stored_total = tags.get(field + "TOTAL_STORED", "")

        if not num:
            if field == "TRACK":
                placeholder = PLACEHOLDER_TITLE.match(tags.get("TITLE", ""))
                m = TRACK_IN_NAME.match(path.stem)
                if "TRACK" in overrides:
                    rows.append(Row(file=rel, field="TRACK", current="",
                                    proposed=overrides["TRACK"], category="F",
                                    reason=override_reason))
                elif placeholder:
                    rows.append(Row(file=rel, field="TRACK", current="",
                                    proposed=str(int(placeholder.group(1))),
                                    category="F",
                                    reason="欠落補完 (元 TITLE の 'Track NN')"))
                elif m:
                    rows.append(Row(file=rel, field="TRACK", current="",
                                    proposed=str(int(m.group(1))), category="F",
                                    reason="欠落補完 (ファイル名先頭の番号)"))
            continue

        if path.suffix.lower() == ".flac":
            # Vorbis keeps the number and the total in separate keys.
            if num != stored_num:
                rows.append(Row(file=rel, field=field, current=stored_num,
                                proposed=num, category="G",
                                reason="番号形式の正規化 (ゼロ埋め/n/m を整数へ)"))
            if total and total != stored_total:
                rows.append(Row(file=rel, field=field + "TOTAL",
                                current=stored_total, proposed=total, category="G",
                                reason="総数を専用フィールドへ分離"))
        else:
            # ID3 legitimately stores "n/m" in one frame; only zero padding
            # and stray whitespace are worth touching.
            canonical = f"{num}/{total}" if total else num
            if canonical != stored_num:
                rows.append(Row(file=rel, field=field, current=stored_num,
                                proposed=canonical, category="G",
                                reason="番号形式の正規化 (ゼロ埋めを解除)"))
    return rows


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", type=Path, default=ROOT)
    ap.add_argument("--summary-only", action="store_true")
    args = ap.parse_args()

    rows: list[Row] = []
    held = scanned = 0
    root = resolve_root(args.root)
    for i, path in enumerate(iter_audio(root), 1):
        if is_held(path, root):
            held += 1
            continue
        scanned += 1
        rows.extend(plan_for_file(path, root))
        if i % 400 == 0:
            print(f"  {i} ...", flush=True)

    cats = Counter(r["category"] for r in rows)
    files = len({r["file"] for r in rows})
    print(f"\nscanned {scanned} files ({held} held), "
          f"{len(rows)} changes across {files} files")
    for cat, count in sorted(cats.items()):
        print(f"  {count:5}  {cat}")

    todo = [r for r in rows if not r["proposed"]]
    if todo:
        print(f"\n要調査 (proposed 未確定): {len(todo)}")
        for r in todo[:20]:
            print(f"    {r['file']}  {r['field']}={r['current']!r}")

    if args.summary_only:
        return

    OUT_DIR.mkdir(exist_ok=True)
    stamp = f"{date.today():%Y%m%d}"

    out = OUT_DIR / f"plan_{stamp}.csv"
    with open(out, "w", encoding="utf-8-sig", newline="") as fh:
        w = csv.DictWriter(
            fh, fieldnames=["file", "field", "current", "proposed",
                            "category", "reason"])
        w.writeheader()
        w.writerows(rows)

    # Reviewing 3,500 rows one by one is not realistic; most are the same
    # transformation repeated across an album. Collapse identical
    # (field, current, proposed) triples so the judgement calls stand out.
    groups: dict[tuple, list[Row]] = {}
    for r in rows:
        groups.setdefault(
            (r["category"], r["field"], r["current"], r["proposed"], r["reason"]),
            []).append(r)

    summary = OUT_DIR / f"plan_{stamp}_summary.csv"
    with open(summary, "w", encoding="utf-8-sig", newline="") as fh:
        w = csv.writer(fh)
        w.writerow(["count", "category", "field", "current", "proposed",
                    "reason", "example_file"])
        for key, members in sorted(
                groups.items(), key=lambda kv: (-len(kv[1]), kv[0][0])):
            cat, field, current, proposed, reason = key
            w.writerow([len(members), cat, field, current, proposed, reason,
                        members[0]["file"]])

    print(f"\n-> {out}          ({len(rows)} 行 / 適用対象)")
    print(f"-> {summary}  ({len(groups)} 行 / 目視確認用)")


if __name__ == "__main__":
    main()
