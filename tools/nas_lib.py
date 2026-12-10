r"""Shared helpers for auditing and fixing tags on a music library.

The library root comes from the NUTPLAYER_LIBRARY_ROOT environment variable
(see docs/adr/0074 decision 5). It is never hardcoded: the path is specific to
whoever runs these scripts, and this repository is public.

    PowerShell:  $env:NUTPLAYER_LIBRARY_ROOT = "\\nas\share\MUSIC"
    sh:          export NUTPLAYER_LIBRARY_ROOT=/mnt/nas/MUSIC

All scripts here read/write UTF-8 and never rename files or folders.
"""
from __future__ import annotations

import os
import re
from pathlib import Path

import mutagen
from mutagen.flac import FLAC
from mutagen.id3 import ID3, TALB, TIT2, TPE1, TPE2, TPOS, TRCK

LIBRARY_ROOT_ENV = "NUTPLAYER_LIBRARY_ROOT"

#: Library root, or None when the environment variable is unset.
#: Scripts pass this as the argparse default and then call resolve_root(),
#: so an unset variable fails loudly instead of silently scanning the cwd.
ROOT: Path | None = (
    Path(os.environ[LIBRARY_ROOT_ENV]) if os.environ.get(LIBRARY_ROOT_ENV) else None
)


def resolve_root(value: Path | None) -> Path:
    """Return the library root, or exit with a readable message.

    Never fall back to the current directory: these scripts write tags, and a
    wrong root would rewrite the wrong files.
    """
    if value is not None:
        return value
    raise SystemExit(
        f"{LIBRARY_ROOT_ENV} is not set. Point it at the music library root, "
        f"or pass --root explicitly."
    )


AUDIO_EXT = (".flac", ".mp3")

# Folders excluded from every automatic fix (see plan: unresolved items).
HOLD_PREFIXES = (("ゆず", "TOWA"),)

# Logical field -> (vorbis key, id3 frame class)
FIELDS = {
    "ARTIST": ("artist", TPE1),
    "ALBUMARTIST": ("albumartist", TPE2),
    "ALBUM": ("album", TALB),
    "TITLE": ("title", TIT2),
}
# Numeric fields live in one frame for ID3 ("n/m") but two keys for Vorbis.
NUMERIC = {
    "TRACK": ("tracknumber", "totaltracks", TRCK),
    "DISC": ("discnumber", "totaldiscs", TPOS),
}


# --------------------------------------------------------------------------
# iteration
# --------------------------------------------------------------------------
def iter_audio(root: Path | None = ROOT):
    for p in sorted(resolve_root(root).rglob("*")):
        if p.suffix.lower() in AUDIO_EXT:
            yield p


def rel_parts(path: Path, root: Path | None = ROOT) -> tuple[str, ...]:
    return path.relative_to(resolve_root(root)).parts


def is_held(path: Path, root: Path | None = ROOT) -> bool:
    parts = rel_parts(path, root)
    return any(parts[: len(pref)] == pref for pref in HOLD_PREFIXES)


def folder_artist(path: Path, root: Path | None = ROOT) -> str:
    """Top-level directory name, used as the series / fallback artist."""
    return rel_parts(path, root)[0]


# --------------------------------------------------------------------------
# raw FLAC vorbis-comment parsing (needed for tags holding non-UTF-8 bytes)
# --------------------------------------------------------------------------
def read_flac_raw(path: Path) -> dict[str, tuple[str, bool]] | None:
    """Return {key: (value, was_invalid_utf8)} straight from the file bytes.

    mutagen silently replaces undecodable bytes with U+FFFD, which destroys the
    original CP932 content, so recovery has to go through the raw block.
    """
    with open(path, "rb") as fh:
        if fh.read(4) != b"fLaC":
            return None
        while True:
            header = fh.read(4)
            if len(header) < 4:
                return None
            is_last = header[0] & 0x80
            block_type = header[0] & 0x7F
            length = int.from_bytes(header[1:4], "big")
            payload = fh.read(length)
            if block_type == 4:  # VORBIS_COMMENT
                return _parse_vorbis(payload)
            if is_last:
                return None


def _parse_vorbis(data: bytes) -> dict[str, tuple[str, bool]]:
    out: dict[str, tuple[str, bool]] = {}
    off = 0
    vendor_len = int.from_bytes(data[off : off + 4], "little")
    off += 4 + vendor_len
    count = int.from_bytes(data[off : off + 4], "little")
    off += 4
    for _ in range(count):
        size = int.from_bytes(data[off : off + 4], "little")
        off += 4
        entry = data[off : off + size]
        off += size
        if b"=" not in entry:
            continue
        raw_key, raw_val = entry.split(b"=", 1)
        key = raw_key.decode("ascii", "replace").lower()
        try:
            out[key] = (raw_val.decode("utf-8"), False)
        except UnicodeDecodeError:
            # Legacy CP932 bytes written into a UTF-8 field.
            out[key] = (raw_val.decode("cp932", "replace"), True)
    return out


# --------------------------------------------------------------------------
# reading
# --------------------------------------------------------------------------
def read_tags(path: Path) -> dict[str, str]:
    """Uniform tag view. Values are '' when absent.

    Besides the normalised values this also reports what is physically stored
    (`*_RAW`, `*TOTAL_STORED`) so the audit can tell a real change apart from a
    value it merely derived while reading.
    """
    audio = mutagen.File(str(path))
    keys = (list(FIELDS)
            + ["TRACK", "TRACKTOTAL", "DISC", "DISCTOTAL"]
            + ["TRACK_RAW", "DISC_RAW", "TRACKTOTAL_STORED", "DISCTOTAL_STORED"])
    out = {k: "" for k in keys}
    if audio is None or audio.tags is None:
        return out

    if path.suffix.lower() == ".flac":
        tags = audio.tags
        for field, (vkey, _) in FIELDS.items():
            vals = tags.get(vkey)
            if vals:
                out[field] = vals[0]
        for field, (vkey, tkey, _) in NUMERIC.items():
            vals = tags.get(vkey)
            if vals:
                out[field + "_RAW"] = vals[0].strip()
                num, total = split_numeric(vals[0])
                out[field], out[field + "TOTAL"] = num, total
            totals = tags.get(tkey)
            if totals:
                out[field + "TOTAL_STORED"] = totals[0].strip()
                if not out[field + "TOTAL"]:
                    out[field + "TOTAL"] = totals[0].strip()
    else:
        tags = audio.tags
        for field, (_, frame) in FIELDS.items():
            fr = tags.get(frame.__name__)
            if fr is not None and fr.text:
                out[field] = str(fr.text[0])
        for field, (_, _, frame) in NUMERIC.items():
            fr = tags.get(frame.__name__)
            if fr is not None and fr.text:
                out[field + "_RAW"] = str(fr.text[0]).strip()
                out[field], out[field + "TOTAL"] = split_numeric(str(fr.text[0]))
                # ID3 keeps "n/m" in a single frame, so the total is stored too.
                out[field + "TOTAL_STORED"] = out[field + "TOTAL"]
    return out


def split_numeric(value: str) -> tuple[str, str]:
    """'11/15' -> ('11', '15');  '04' -> ('4', '')."""
    value = (value or "").strip()
    if not value:
        return "", ""
    if "/" in value:
        num, _, total = value.partition("/")
    else:
        num, total = value, ""
    num, total = num.strip(), total.strip()
    return (str(int(num)) if num.isdigit() else num,
            str(int(total)) if total.isdigit() else total)


# --------------------------------------------------------------------------
# normalisation (category E)
# --------------------------------------------------------------------------
_WIDTH_MAP = {}
for _a, _b in ((0xFF10, 0xFF19), (0xFF21, 0xFF3A), (0xFF41, 0xFF5A)):
    for _cp in range(_a, _b + 1):
        _WIDTH_MAP[_cp] = _cp - 0xFEE0
_WIDTH_MAP[0x3000] = 0x20  # ideographic space
_WIDTH_MAP[0xFF0D] = 0x2D  # fullwidth hyphen-minus

TILDE = "\uff5e"  # fullwidth tilde, the form already dominant in the tags


def normalize_text(value: str) -> str:
    """Halfwidth alphanumerics + unified tilde. Deliberately NOT NFKC:
    NFKC would also fold μ, ☆, ≡ and other characters we must keep intact."""
    if not value:
        return value
    out = value.translate(_WIDTH_MAP)
    out = out.replace("~", TILDE).replace("\u301c", TILDE)
    return out


# --------------------------------------------------------------------------
# mojibake detection
# --------------------------------------------------------------------------
def has_replacement_char(value: str) -> bool:
    """Category A: bytes mutagen could not decode."""
    return "\ufffd" in (value or "")


_LATIN_GARBAGE = re.compile(r"[\u0080-\u024f]")
_CJK = re.compile(r"[\u3040-\u30ff\u4e00-\u9fff]")


def looks_lossy_mojibake(value: str) -> bool:
    """Category B: CP932 bytes surfacing as Latin-1 characters."""
    if not value:
        return False
    return len(_LATIN_GARBAGE.findall(value)) >= 2


def recover_latin1_cp932(value: str) -> str | None:
    """Undo a Latin-1 misreading of CP932 bytes.

    ID3v2.3 frames declaring ISO-8859-1 keep every original byte as a codepoint
    <= 0xFF, so the round trip is lossless. Returns None when the round trip
    does not produce Japanese text, so ordinary accented Latin text is left be.
    """
    if not value:
        return None
    try:
        raw = value.encode("latin-1")
    except UnicodeEncodeError:
        return None
    try:
        out = raw.decode("cp932")
    except UnicodeDecodeError:
        return None
    return out if _CJK.search(out) else None


# --------------------------------------------------------------------------
# writing
# --------------------------------------------------------------------------
def write_fields(path: Path, updates: dict[str, str]) -> None:
    """Apply {FIELD: value} to one file. MP3 is saved as ID3v2.3 so that older
    DAPs (FiiO etc.) can still read the tags."""
    if path.suffix.lower() == ".flac":
        audio = FLAC(str(path))
        for field, value in updates.items():
            if field in FIELDS:
                audio[FIELDS[field][0]] = [value]
            elif field in ("TRACK", "DISC"):
                audio[NUMERIC[field][0]] = [value]
            elif field in ("TRACKTOTAL", "DISCTOTAL"):
                audio[NUMERIC[field[: -len("TOTAL")]][1]] = [value]
        audio.save()
    else:
        try:
            audio = ID3(str(path))
        except mutagen.id3.ID3NoHeaderError:
            audio = ID3()
        current = read_tags(path)
        merged = {**current, **updates}
        for field, (_, frame) in FIELDS.items():
            if field in updates:
                audio.setall(frame.__name__, [frame(encoding=3, text=[merged[field]])])
        for field, (_, _, frame) in NUMERIC.items():
            if field in updates or field + "TOTAL" in updates:
                num, total = merged[field], merged[field + "TOTAL"]
                text = f"{num}/{total}" if num and total else num
                if text:
                    audio.setall(frame.__name__, [frame(encoding=3, text=[text])])
        audio.save(str(path), v2_version=3)
