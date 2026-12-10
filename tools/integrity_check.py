"""Verify library integrity after an interrupted write.

    python tools/integrity_check.py                 structural scan of everything
    python tools/integrity_check.py --deep N        also fully decode the last N
                                                    files named in an apply log
    python tools/integrity_check.py --log PATH

Structural scan is header-only and fast. Deep check decodes the audio, which
makes FLAC frame CRCs and MP3 framing errors surface, so it is aimed at the
handful of files that were being written when the process died.
"""
from __future__ import annotations

import argparse
import re
import subprocess
import sys
from pathlib import Path

import mutagen
from mutagen.flac import FLAC

sys.path.insert(0, str(Path(__file__).parent))
from nas_lib import ROOT, iter_audio, resolve_root  # noqa: E402


def structural(path: Path) -> str | None:
    """Return an error description, or None when the file parses cleanly."""
    try:
        audio = mutagen.File(str(path))
    except Exception as exc:
        return f"{type(exc).__name__}: {exc}"
    if audio is None:
        return "unreadable (mutagen returned None)"
    info = getattr(audio, "info", None)
    if info is None or not getattr(info, "length", 0):
        return "no stream info / zero length"
    if path.suffix.lower() == ".flac":
        try:
            flac = FLAC(str(path))
        except Exception as exc:
            return f"FLAC parse: {type(exc).__name__}: {exc}"
        # Audio must actually be present after the metadata blocks.
        expected = flac.info.total_samples
        if not expected:
            return "STREAMINFO reports zero samples"
    return None


def decode(path: Path) -> str | None:
    """Full decode; FLAC frame CRC errors show up here."""
    proc = subprocess.run(
        ["ffmpeg", "-v", "error", "-i", str(path), "-f", "null", "-"],
        capture_output=True, text=True)
    err = proc.stderr.strip()
    if proc.returncode != 0 or err:
        return err.splitlines()[0] if err else f"exit {proc.returncode}"
    return None


def written_from_log(log: Path) -> list[str]:
    text = log.read_text(encoding="utf-8", errors="replace")
    return re.findall(r"^WRITE\s+(.+)$", text, re.M)


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", type=Path, default=ROOT)
    ap.add_argument("--log", type=Path)
    ap.add_argument("--deep", type=int, default=0,
                    help="fully decode the last N files listed in --log")
    args = ap.parse_args()

    print("=== structural scan ===", flush=True)
    bad = []
    total = 0
    root = resolve_root(args.root)
    for i, path in enumerate(iter_audio(root), 1):
        total += 1
        err = structural(path)
        if err:
            bad.append((path, err))
            print(f"  BAD  {path.relative_to(root)}\n       {err}", flush=True)
        if i % 400 == 0:
            print(f"  {i} ...", flush=True)
    print(f"scanned {total}, structural failures: {len(bad)}")

    if args.deep and args.log:
        names = written_from_log(args.log)
        targets = [n.strip() for n in names[-args.deep:]]
        print(f"\n=== deep decode of last {len(targets)} written files ===",
              flush=True)
        failures = 0
        for rel in targets:
            path = root / rel
            if not path.exists():
                print(f"  MISSING  {rel}")
                failures += 1
                continue
            err = decode(path)
            status = "ok  " if err is None else "FAIL"
            if err:
                failures += 1
            print(f"  {status} {rel}" + (f"\n       {err}" if err else ""),
                  flush=True)
        print(f"deep failures: {failures}")


if __name__ == "__main__":
    main()
