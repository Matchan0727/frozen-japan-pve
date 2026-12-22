#!/usr/bin/env python3
"""Validate Minecraft resource pack JSONs, font codepoints, PNG assets, and UiGlyphs.kt sync."""

from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path
from typing import Any

PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"
UNICODE_ESCAPE_RE = re.compile(r"\\u([0-9a-fA-F]{4})")


def _is_valid_png(path: Path) -> bool:
    try:
        with path.open("rb") as fh:
            header = fh.read(24)
        return len(header) >= 24 and header[:8] == PNG_SIGNATURE and header[12:16] == b"IHDR"
    except OSError:
        return False


def _collect_json_codepoints(font_data: dict[str, Any]) -> tuple[list[tuple[int, str]], list[str]]:
    entries: list[tuple[int, str]] = []
    errors: list[str] = []
    providers = font_data.get("providers")
    if not isinstance(providers, list):
        return entries, ["'providers' must be a JSON array"]

    for idx, provider in enumerate(providers):
        if not isinstance(provider, dict):
            errors.append(f"provider[{idx}] must be an object")
            continue
        p_type = provider.get("type")
        if p_type == "space":
            advances = provider.get("advances")
            if not isinstance(advances, dict):
                errors.append(f"provider[{idx}] (space) missing 'advances' object")
                continue
            for key in advances:
                if len(key) != 1:
                    errors.append(f"provider[{idx}] (space) key must be a single character (got length {len(key)})")
                    continue
                entries.append((ord(key), f"space:{advances[key]}"))
        elif p_type == "bitmap":
            chars = provider.get("chars")
            if not isinstance(chars, list):
                errors.append(f"provider[{idx}] (bitmap) missing 'chars' array")
                continue
            file_ref = str(provider.get("file", "<missing>"))
            for row in chars:
                if not isinstance(row, str):
                    errors.append(f"provider[{idx}] (bitmap:{file_ref}) row in 'chars' must be a string")
                    continue
                for ch in row:
                    entries.append((ord(ch), f"bitmap:{file_ref}"))
    return entries, errors


def _strip_kotlin_comments(source: str) -> str:
    without_block = re.sub(r"/\*.*?\*/", "", source, flags=re.DOTALL)
    lines = [re.sub(r"//.*$", "", line) for line in without_block.splitlines()]
    return "\n".join(lines)


def validate_resourcepack(rp_dir: Path, kt_file: Path) -> list[str]:
    errors: list[str] = []

    if not rp_dir.exists():
        return [f"resourcepack directory not found: {rp_dir}"]

    # 1. JSON / .mcmeta syntax check
    json_files = sorted(
        p for p in rp_dir.rglob("*") if p.is_file() and p.suffix.lower() in {".json", ".mcmeta"}
    )
    parsed_json: dict[Path, Any] = {}
    for jf in json_files:
        try:
            parsed_json[jf] = json.loads(jf.read_text(encoding="utf-8"))
        except Exception as exc:
            errors.append(f"[JSON] {jf}: {exc}")

    # 2 & 3. Font duplicate codepoint check, PNG existence, and ascent <= height
    font_files = sorted(rp_dir.glob("assets/*/font/*.json"))
    if not font_files:
        errors.append(f"[FONT] No font JSON files found under {rp_dir / 'assets'}")

    hud_json_codepoints: set[int] = set()
    hud_font_path = rp_dir / "assets" / "winter" / "font" / "hud.json"

    for ff in font_files:
        data = parsed_json.get(ff)
        if not isinstance(data, dict):
            continue

        cp_entries, struct_errors = _collect_json_codepoints(data)
        for msg in struct_errors:
            errors.append(f"[FONT] {ff}: {msg}")

        seen: dict[int, str] = {}
        for cp, origin in cp_entries:
            if cp in seen:
                errors.append(
                    f"[DUPLICATE_CP] {ff}: U+{cp:04X} duplicated between '{seen[cp]}' and '{origin}'"
                )
            else:
                seen[cp] = origin

        if ff.resolve() == hud_font_path.resolve():
            hud_json_codepoints = set(seen.keys())

        providers = data.get("providers", [])
        if isinstance(providers, list):
            for idx, provider in enumerate(providers):
                if not isinstance(provider, dict) or provider.get("type") != "bitmap":
                    continue
                file_ref = provider.get("file")
                if not isinstance(file_ref, str) or ":" not in file_ref:
                    errors.append(f"[BITMAP] {ff} provider[{idx}]: invalid 'file' reference '{file_ref}'")
                    continue

                namespace, rel_path = file_ref.split(":", 1)
                png_path = rp_dir / "assets" / namespace / "textures" / rel_path
                if not png_path.exists():
                    errors.append(f"[MISSING_PNG] {ff} provider[{idx}]: '{file_ref}' -> {png_path} not found")
                elif not _is_valid_png(png_path):
                    errors.append(f"[INVALID_PNG] {ff} provider[{idx}]: {png_path} is not a valid PNG file")

                height = provider.get("height")
                ascent = provider.get("ascent")
                if not isinstance(height, int) or isinstance(height, bool) or height <= 0:
                    errors.append(f"[METRICS] {ff} provider[{idx}] ({file_ref}): invalid height={height!r}")
                if not isinstance(ascent, int) or isinstance(ascent, bool):
                    errors.append(f"[METRICS] {ff} provider[{idx}] ({file_ref}): invalid ascent={ascent!r}")
                if isinstance(height, int) and isinstance(ascent, int) and ascent > height:
                    errors.append(
                        f"[METRICS] {ff} provider[{idx}] ({file_ref}): ascent ({ascent}) > height ({height})"
                    )

    # 4. UiGlyphs.kt <-> font/hud.json sync check
    if not hud_font_path.exists():
        errors.append(f"[SYNC] Missing font file: {hud_font_path}")
    elif not kt_file.exists():
        errors.append(f"[SYNC] Missing Kotlin file: {kt_file}")
    else:
        kt_source = _strip_kotlin_comments(kt_file.read_text(encoding="utf-8"))
        kt_codepoints = {int(match.group(1), 16) for match in UNICODE_ESCAPE_RE.finditer(kt_source)}
        missing_in_kt = sorted(hud_json_codepoints - kt_codepoints)
        extra_in_kt = sorted(kt_codepoints - hud_json_codepoints)
        if missing_in_kt:
            formatted = ", ".join(f"U+{cp:04X}" for cp in missing_in_kt)
            errors.append(f"[SYNC] Codepoints in hud.json missing from UiGlyphs.kt: {formatted}")
        if extra_in_kt:
            formatted = ", ".join(f"U+{cp:04X}" for cp in extra_in_kt)
            errors.append(f"[SYNC] Codepoints in UiGlyphs.kt missing from hud.json: {formatted}")

    return errors


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    repo_root = Path(__file__).resolve().parent.parent
    parser = argparse.ArgumentParser(
        description="Validate resourcepack JSON/mcmeta syntax, font codepoints, PNG assets, and UiGlyphs.kt sync."
    )
    parser.add_argument(
        "--rp-dir",
        type=Path,
        default=repo_root / "resourcepack",
        help="Path to the resourcepack directory (default: %(default)s).",
    )
    parser.add_argument(
        "--kt-file",
        type=Path,
        default=repo_root / "src" / "main" / "kotlin" / "jp" / "contest" / "winter" / "ui" / "hud" / "UiGlyphs.kt",
        help="Path to generated UiGlyphs.kt (default: %(default)s).",
    )
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    errors = validate_resourcepack(args.rp_dir.resolve(), args.kt_file.resolve())
    if errors:
        print(f"VALIDATION FAILED ({len(errors)} error(s)):", file=sys.stderr)
        for err in errors:
            print(f"  - {err}", file=sys.stderr)
        return 1
    print("VALIDATION OK: JSON/mcmeta syntax, codepoints, PNGs, ascent<=height, and UiGlyphs.kt sync all passed.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
