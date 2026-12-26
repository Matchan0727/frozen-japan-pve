#!/usr/bin/env python3
"""Validate Minecraft resource pack JSONs, font codepoints, PNG assets, and UiGlyphs.kt sync."""

from __future__ import annotations

import argparse
import json
import re
import sys
import zlib
from pathlib import Path
from typing import Any

PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"
NAMESPACE_RE = re.compile(r"^[a-z0-9_.-]+$")
PATH_RE = re.compile(r"^[a-z0-9_./-]+$")
UNICODE_ESCAPE_RE = re.compile(r"\\u([0-9a-fA-F]{4})")


def _is_valid_png(path: Path) -> bool:
    """Signature, chunk CRCs and IEND: a truncated or damaged file renders as missing."""
    try:
        data = path.read_bytes()
    except OSError:
        return False
    if data[:8] != PNG_SIGNATURE or data[12:16] != b"IHDR":
        return False
    offset = 8
    while offset + 12 <= len(data):
        length = int.from_bytes(data[offset:offset + 4], "big")
        end = offset + 12 + length
        if end > len(data) or zlib.crc32(data[offset + 4:end - 4]) != int.from_bytes(data[end - 4:end], "big"):
            return False
        if data[offset + 4:offset + 8] == b"IEND":
            return True
        offset = end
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


def _reject_duplicate_keys(pairs: list[tuple[str, Any]]) -> dict[str, Any]:
    result: dict[str, Any] = {}
    for key, value in pairs:
        if key in result:
            raise ValueError(f"duplicate key '{key}'")
        result[key] = value
    return result


def load_json(path: Path) -> Any:
    return json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=_reject_duplicate_keys)


def _split_id(value: str) -> tuple[str, str]:
    namespace, sep, path = value.partition(":")
    return (namespace, path) if sep else ("minecraft", namespace)


def _model_refs(node: Any, pointer: str = "") -> Any:
    """Yield (json pointer, model id) for every model an item definition can select."""
    if isinstance(node, dict):
        kind = str(node.get("type", "")).removeprefix("minecraft:")
        for key in (["model"] if kind == "model" else ["base"] if kind == "special" else []):
            yield f"{pointer}/{key}", node.get(key)
        for key, child in node.items():
            yield from _model_refs(child, f"{pointer}/{key}")
    elif isinstance(node, list):
        for index, child in enumerate(node):
            yield from _model_refs(child, f"{pointer}/{index}")


def validate_references(rp_dir: Path) -> list[str]:
    """Follow item/blockstate/equipment -> model -> parent -> texture -> atlas inside the pack.

    References into the ``minecraft`` namespace and ``builtin/`` are vanilla unless the
    pack ships that file, so they are not reported. Lookups are case sensitive (ZIP is).
    """
    errors: list[str] = []
    mcmeta_path = rp_dir / "pack.mcmeta"
    overlays = [""]
    try:
        mcmeta = load_json(mcmeta_path)
        pack = mcmeta.get("pack", {})
        if "pack_format" not in pack and not ("min_format" in pack and "max_format" in pack):
            errors.append(f"[MCMETA] {mcmeta_path}: pack needs min_format and max_format (or pack_format)")
        for entry in mcmeta.get("overlays", {}).get("entries", []):
            directory = str(entry.get("directory", ""))
            if directory and (rp_dir / directory).is_dir():
                overlays.append(directory + "/")
            else:
                errors.append(f"[MCMETA] overlay directory not found: {directory!r}")
    except (OSError, ValueError, AttributeError) as exc:
        errors.append(f"[MCMETA] {mcmeta_path}: {exc}")

    files = {p.relative_to(rp_dir).as_posix() for p in rp_dir.rglob("*") if p.is_file()}
    assets: dict[str, str] = {}  # "assets/..." -> real relative path (base or overlay)
    for prefix in overlays:
        for rel in sorted(files):
            if rel.startswith(prefix + "assets/"):
                assets[rel[len(prefix):]] = rel

    for logical, rel in sorted(assets.items()):
        parts = logical.split("/")
        if len(parts) < 3 or not NAMESPACE_RE.match(parts[1]) or not PATH_RE.match("/".join(parts[2:])):
            errors.append(f"[PATH] {rel}: not a valid resource location (lowercase a-z0-9_.-/ only)")
        if rel.endswith(".png") and not _is_valid_png(rp_dir / rel):
            errors.append(f"[INVALID_PNG] {rel}: broken or truncated PNG")

    data: dict[str, Any] = {}
    for logical, rel in assets.items():
        if rel.endswith(".json"):
            try:
                data[logical] = load_json(rp_dir / rel)
            except ValueError:
                pass  # reported by the syntax check

    atlas_dirs, atlas_single = {"item", "block"}, set()
    for logical, content in data.items():
        # Item and block models are drawn from these two atlases only.
        if logical not in ("assets/minecraft/atlases/blocks.json", "assets/minecraft/atlases/items.json"):
            continue
        for source in content.get("sources", []):
            kind = str(source.get("type", "")).removeprefix("minecraft:")
            if kind == "directory":
                folder_name = str(source.get("source", "")).strip("/")
                # Another prefix renames the sprites, so models cannot use the file path.
                if source.get("prefix", folder_name + "/") == folder_name + "/":
                    atlas_dirs.add(folder_name)
            elif kind == "single":
                resource = _split_id(str(source.get("resource", "")))
                if _split_id(str(source.get("sprite", source.get("resource", "")))) == resource:
                    atlas_single.add(resource)

    def check(origin: str, value: Any, folder: str, suffix: str) -> str | None:
        """Return the logical path when the pack has it; report it when it must and does not."""
        if not isinstance(value, str) or not value:
            errors.append(f"[REF] {origin}: invalid reference {value!r}")
            return None
        namespace, path = _split_id(value)
        if not NAMESPACE_RE.match(namespace) or not PATH_RE.match(path):
            errors.append(f"[REF] {origin}: invalid resource location '{value}'")
            return None
        target = f"assets/{namespace}/{folder}/{path}{suffix}"
        if target in assets:
            return target
        if namespace != "minecraft" and not path.startswith("builtin/"):
            errors.append(f"[MISSING_{folder.split('/')[0].upper().rstrip('S')}] {origin}: '{value}' -> {target} not found")
        return None

    parents: dict[str, str] = {}
    for logical, content in sorted(data.items()):
        parts = logical.split("/")
        kind = parts[2] if len(parts) > 3 else ""
        if not isinstance(content, dict):
            continue
        if kind == "items":
            if not isinstance(content.get("model"), dict):
                errors.append(f"[REF] {logical}#/model: item definition has no model")
            for pointer, value in _model_refs(content.get("model"), "/model"):
                check(f"{logical}#{pointer}", value, "models", ".json")
        elif kind == "blockstates":
            def walk(node: Any, pointer: str) -> None:
                if isinstance(node, dict):
                    for key, child in node.items():
                        if key == "model" and isinstance(child, str):
                            check(f"{logical}#{pointer}/model", child, "models", ".json")
                        else:
                            walk(child, f"{pointer}/{key}")
                elif isinstance(node, list):
                    for index, child in enumerate(node):
                        walk(child, f"{pointer}/{index}")
            walk(content, "")
        elif kind == "models":
            if "parent" in content:
                target = check(f"{logical}#/parent", content["parent"], "models", ".json")
                if target:
                    parents[logical] = target
            for index, override in enumerate(content.get("overrides", [])):
                check(f"{logical}#/overrides/{index}/model", override.get("model"), "models", ".json")
            for key, value in content.get("textures", {}).items():
                sprite = value.get("sprite") if isinstance(value, dict) else value
                if isinstance(sprite, str) and sprite.startswith("#"):
                    continue
                if check(f"{logical}#/textures/{key}", sprite, "textures", ".png"):
                    path = _split_id(sprite)[1]
                    if _split_id(sprite) not in atlas_single and not any(path.startswith(d + "/") for d in atlas_dirs):
                        errors.append(f"[ATLAS] {logical}#/textures/{key}: '{sprite}' is outside every block/item atlas source")
        elif kind == "equipment":
            for layer, entries in content.get("layers", {}).items():
                for index, entry in enumerate(entries):
                    namespace, path = _split_id(str(entry.get("texture", "")))
                    check(f"{logical}#/layers/{layer}/{index}/texture",
                          f"{namespace}:{layer}/{path}", "textures/entity/equipment", ".png")

    for start in parents:
        seen, current = [start], parents[start]
        while current in parents and current not in seen:
            seen.append(current)
            current = parents[current]
        if current == start and start == min(seen):
            errors.append(f"[CYCLE] parent cycle: {' -> '.join(seen + [start])}")

    return errors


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
            parsed_json[jf] = load_json(jf)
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

    errors.extend(validate_references(rp_dir))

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
    rp_dir = args.rp_dir.resolve()
    errors = validate_resourcepack(rp_dir, args.kt_file.resolve())
    if (rp_dir / "assets" / "bettermodel").exists():
        errors.append(
            "[STALE] resourcepack/assets/bettermodel exists. BetterModel output is generated by the running server "
            "(plugins/BetterModel/build.zip) and merged by scripts/merge_rp.py; do not commit a copy."
        )
    if errors:
        print(f"VALIDATION FAILED ({len(errors)} error(s)):", file=sys.stderr)
        for err in errors:
            print(f"  - {err}", file=sys.stderr)
        return 1
    print("VALIDATION OK: JSON/mcmeta syntax, codepoints, PNGs, ascent<=height, and UiGlyphs.kt sync all passed.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
