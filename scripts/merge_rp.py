#!/usr/bin/env python3
"""Merge the FrozenJapanPvE UI resource pack with the BetterModel generated resource pack.

Outputs a deterministic merged ZIP (default: build/winter-pack.zip) and SHA-1 sidecar,
validating the merged staging directory with scripts/validate_rp.py before packaging.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import shutil
import sys
import tempfile
import zipfile
from pathlib import Path
from typing import Any

# Ensure scripts/ is importable when executed directly
SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

from validate_rp import validate_resourcepack  # noqa: E402

EXCLUDED_FILES = {"glyph-overrides.json"}


def _sha1_hex(path: Path) -> str:
    digest = hashlib.sha1()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(8192), b""):
            digest.update(chunk)
    return digest.hexdigest()


def _canonical(obj: Any) -> str:
    return json.dumps(obj, ensure_ascii=False, sort_keys=True, separators=(",", ":"))


def _dedupe_append(base_list: list[Any], extra_list: list[Any]) -> list[Any]:
    result = list(base_list)
    seen = {_canonical(item) for item in result}
    for item in extra_list:
        key = _canonical(item)
        if key not in seen:
            result.append(item)
            seen.add(key)
    return result


def _merge_pack_mcmeta(base: dict[str, Any], extra: dict[str, Any]) -> dict[str, Any]:
    merged = dict(base)
    if "overlays" in extra and isinstance(extra["overlays"], dict):
        base_overlays = merged.get("overlays") if isinstance(merged.get("overlays"), dict) else {}
        base_entries = base_overlays.get("entries") if isinstance(base_overlays.get("entries"), list) else []
        extra_entries = extra["overlays"].get("entries") if isinstance(extra["overlays"].get("entries"), list) else []
        merged["overlays"] = {**base_overlays, **extra["overlays"], "entries": _dedupe_append(base_entries, extra_entries)}
    if "filter" in extra and isinstance(extra["filter"], dict):
        base_filter = merged.get("filter") if isinstance(merged.get("filter"), dict) else {}
        base_blocks = base_filter.get("block") if isinstance(base_filter.get("block"), list) else []
        extra_blocks = extra["filter"].get("block") if isinstance(extra["filter"].get("block"), list) else []
        merged["filter"] = {"block": _dedupe_append(base_blocks, extra_blocks)}
    return merged


def _merge_dict_recursive(base: dict[str, Any], extra: dict[str, Any]) -> dict[str, Any]:
    """Merge JSON objects safely without overwriting existing UI keys."""
    merged = dict(base)
    for k, v in extra.items():
        if k not in merged:
            merged[k] = v
        elif isinstance(merged[k], dict) and isinstance(v, dict):
            merged[k] = _merge_dict_recursive(merged[k], v)
        elif isinstance(merged[k], list) and isinstance(v, list):
            merged[k] = _dedupe_append(merged[k], v)
        # Scalar conflict: preserve base (UI pack) value
    return merged


def _merge_model_node(base_node: dict[str, Any], extra_node: dict[str, Any]) -> dict[str, Any]:
    """Merge two Minecraft 1.21.4+ / 26.3 item model definition trees."""
    b_type = base_node.get("type")
    e_type = extra_node.get("type")

    if b_type == "minecraft:select" and e_type == "minecraft:select":
        if base_node.get("property") == extra_node.get("property"):
            merged = dict(base_node)
            b_cases = base_node.get("cases") if isinstance(base_node.get("cases"), list) else []
            e_cases = extra_node.get("cases") if isinstance(extra_node.get("cases"), list) else []
            merged["cases"] = _dedupe_append(b_cases, e_cases)
            return merged

    if b_type == "minecraft:range_dispatch" and e_type == "minecraft:range_dispatch":
        if base_node.get("property") == extra_node.get("property"):
            merged = dict(base_node)
            b_entries = base_node.get("entries") if isinstance(base_node.get("entries"), list) else []
            e_entries = extra_node.get("entries") if isinstance(extra_node.get("entries"), list) else []
            combined = _dedupe_append(b_entries, e_entries)
            try:
                combined.sort(key=lambda item: float(item.get("threshold", 0.0)) if isinstance(item, dict) else 0.0)
            except (TypeError, ValueError):
                pass
            merged["entries"] = combined
            return merged

    # If base is select and extra is range_dispatch (or vice versa), chain via fallback
    if b_type == "minecraft:select" and e_type == "minecraft:range_dispatch":
        merged = dict(base_node)
        fb = merged.get("fallback")
        if isinstance(fb, dict) and fb.get("type") in ("minecraft:select", "minecraft:range_dispatch"):
            merged["fallback"] = _merge_model_node(fb, extra_node)
        else:
            merged["fallback"] = extra_node
        return merged

    if b_type == "minecraft:range_dispatch" and e_type == "minecraft:select":
        return _merge_model_node(extra_node, base_node)

    # Default: preserve base UI definition
    return base_node


def _merge_json_by_path(rel_posix: str, base_data: Any, extra_data: Any) -> Any:
    if rel_posix == "pack.mcmeta" and isinstance(base_data, dict) and isinstance(extra_data, dict):
        return _merge_pack_mcmeta(base_data, extra_data)

    if isinstance(base_data, dict) and isinstance(extra_data, dict):
        # sounds.json / lang/*.json
        if rel_posix.endswith("/sounds.json") or "/lang/" in rel_posix:
            return _merge_dict_recursive(base_data, extra_data)

        # font/*.json -> merge providers array
        if "/font/" in rel_posix and isinstance(base_data.get("providers"), list) and isinstance(extra_data.get("providers"), list):
            merged = dict(base_data)
            merged["providers"] = _dedupe_append(base_data["providers"], extra_data["providers"])
            return merged

        # atlases/*.json -> merge sources array
        if "/atlases/" in rel_posix and isinstance(base_data.get("sources"), list) and isinstance(extra_data.get("sources"), list):
            merged = dict(base_data)
            merged["sources"] = _dedupe_append(base_data["sources"], extra_data["sources"])
            return merged

        # assets/minecraft/items/*.json -> 1.21.4+ / 26.3 item definition merge
        if rel_posix.startswith("assets/minecraft/items/") and isinstance(base_data.get("model"), dict) and isinstance(extra_data.get("model"), dict):
            merged = dict(base_data)
            merged["model"] = _merge_model_node(base_data["model"], extra_data["model"])
            return merged

        # models/item/*.json with legacy overrides
        if "/models/" in rel_posix and isinstance(base_data.get("overrides"), list) and isinstance(extra_data.get("overrides"), list):
            merged = dict(base_data)
            merged["overrides"] = _dedupe_append(base_data["overrides"], extra_data["overrides"])
            return merged

        return _merge_dict_recursive(base_data, extra_data)

    return base_data


def _extract_source_to_dir(source: Path, dest: Path) -> None:
    if source.is_dir():
        shutil.copytree(source, dest, dirs_exist_ok=True)
    elif source.is_file() and source.suffix.lower() == ".zip":
        with zipfile.ZipFile(source, "r") as zf:
            zf.extractall(dest)
    else:
        raise FileNotFoundError(f"Unsupported pack source: {source}")


def _resolve_bettermodel_source(bm_path: Path) -> Path | None:
    if bm_path.exists():
        return bm_path
    # Auto-detect sibling build.zip if default directory doesn't exist
    if bm_path.suffix == "":
        zip_candidate = bm_path.with_suffix(".zip")
        if zip_candidate.exists():
            return zip_candidate
    return None


def _copy_and_merge_tree(src_dir: Path, dst_dir: Path, is_extra: bool, conflicts: list[str]) -> None:
    for src_file in sorted(p for p in src_dir.rglob("*") if p.is_file()):
        rel = src_file.relative_to(src_dir)
        rel_posix = rel.as_posix()
        if src_file.name in EXCLUDED_FILES:
            continue

        dst_file = dst_dir / rel
        if not dst_file.exists():
            dst_file.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(src_file, dst_file)
            continue

        if not is_extra:
            shutil.copy2(src_file, dst_file)
            continue

        # Merge conflict between UI pack and BetterModel pack
        if src_file.suffix.lower() in {".json", ".mcmeta"}:
            try:
                base_json = json.loads(dst_file.read_text(encoding="utf-8"))
                extra_json = json.loads(src_file.read_text(encoding="utf-8"))
                merged_json = _merge_json_by_path(rel_posix, base_json, extra_json)
                dst_file.write_text(json.dumps(merged_json, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
                conflicts.append(f"merged JSON: {rel_posix}")
            except Exception as exc:
                conflicts.append(f"FAILED JSON merge ({exc}): {rel_posix} (kept UI pack)")
        else:
            conflicts.append(f"kept UI pack binary/file: {rel_posix}")


def _write_deterministic_zip(staging_dir: Path, output_zip: Path) -> None:
    output_zip.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(output_zip, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for file_path in sorted(p for p in staging_dir.rglob("*") if p.is_file()):
            arcname = file_path.relative_to(staging_dir).as_posix()
            info = zipfile.ZipInfo(arcname, date_time=(1980, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            zf.writestr(info, file_path.read_bytes())


def merge_packs(
    ui_pack: Path,
    bettermodel_pack: Path,
    output_zip: Path,
    kt_file: Path,
    allow_missing_bm: bool = False,
) -> int:
    if not ui_pack.exists():
        print(f"ERROR: UI resourcepack not found: {ui_pack}", file=sys.stderr)
        return 1

    resolved_bm = _resolve_bettermodel_source(bettermodel_pack)
    if resolved_bm is None:
        if not allow_missing_bm:
            print(
                f"ERROR: BetterModel pack not found at '{bettermodel_pack}' (or '{bettermodel_pack}.zip').\n"
                "Run './gradlew runServer' once with BetterModel installed to generate it, "
                "pass '--bettermodel-pack <path>', or pass '--allow-missing-bettermodel' for UI-only packaging.",
                file=sys.stderr,
            )
            return 1
        print(f"WARN: BetterModel pack not found at '{bettermodel_pack}'. Packaging UI pack only.")

    conflicts: list[str] = []
    with tempfile.TemporaryDirectory(prefix="winter_rp_merge_") as tmp_root:
        tmp = Path(tmp_root)
        staging = tmp / "staging"
        staging.mkdir(parents=True, exist_ok=True)

        ui_src = tmp / "ui"
        _extract_source_to_dir(ui_pack, ui_src)
        _copy_and_merge_tree(ui_src, staging, is_extra=False, conflicts=conflicts)

        if resolved_bm is not None:
            bm_src = tmp / "bm"
            _extract_source_to_dir(resolved_bm, bm_src)
            _copy_and_merge_tree(bm_src, staging, is_extra=True, conflicts=conflicts)

        errors = validate_resourcepack(staging, kt_file)
        if errors:
            print(f"MERGED PACK VALIDATION FAILED ({len(errors)} error(s)):", file=sys.stderr)
            for err in errors:
                print(f"  - {err}", file=sys.stderr)
            return 1

        _write_deterministic_zip(staging, output_zip)

    sha1 = _sha1_hex(output_zip)
    sha1_path = output_zip.with_name(output_zip.name + ".sha1")
    sha1_path.write_text(sha1 + "\n", encoding="utf-8")

    print(f"MERGED PACK OK: {output_zip} ({output_zip.stat().st_size} bytes)")
    print(f"SHA-1: {sha1} (written to {sha1_path.name})")
    if conflicts:
        print(f"Conflict resolutions ({len(conflicts)}):")
        for c in conflicts:
            print(f"  - {c}")
    return 0


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    repo_root = Path(__file__).resolve().parent.parent
    parser = argparse.ArgumentParser(
        description="Safely merge FrozenJapanPvE UI resourcepack with BetterModel's generated pack."
    )
    parser.add_argument(
        "--ui-pack",
        type=Path,
        default=repo_root / "resourcepack",
        help="Path to the UI resourcepack directory or zip (default: %(default)s).",
    )
    parser.add_argument(
        "--bettermodel-pack",
        type=Path,
        default=repo_root / "run" / "plugins" / "BetterModel" / "build",
        help="Path to BetterModel output pack directory or zip (default: %(default)s).",
    )
    parser.add_argument(
        "--output",
        type=Path,
        default=repo_root / "build" / "winter-pack.zip",
        help="Output merged resourcepack zip path (default: %(default)s).",
    )
    parser.add_argument(
        "--kt-file",
        type=Path,
        default=repo_root / "src" / "main" / "kotlin" / "jp" / "contest" / "winter" / "ui" / "hud" / "UiGlyphs.kt",
        help="Path to generated UiGlyphs.kt for validation sync check (default: %(default)s).",
    )
    parser.add_argument(
        "--allow-missing-bettermodel",
        action="store_true",
        help="If set, proceed with UI-only packaging when the BetterModel pack does not exist yet.",
    )
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    return merge_packs(
        ui_pack=args.ui_pack.resolve(),
        bettermodel_pack=args.bettermodel_pack.resolve(),
        output_zip=args.output.resolve(),
        kt_file=args.kt_file.resolve(),
        allow_missing_bm=args.allow_missing_bettermodel,
    )


if __name__ == "__main__":
    sys.exit(main())
