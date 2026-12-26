#!/usr/bin/env python3
"""Merge the FrozenJapanPvE UI resource pack with the BetterModel generated resource pack.

Outputs a deterministic merged ZIP (default: build/winter-pack.zip) and SHA-1 sidecar,
validating the merged staging directory with scripts/validate_rp.py before packaging.

``assets/bettermodel/`` belongs to BetterModel: it is taken as a whole from the running
server's build.zip and must not exist in the UI pack. The server's bettermodel-refs.json
(written by the plugin) proves that build.zip is the one that server generated, from the
same .bbmodel files, and that every item_model the server sends is in the result.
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

from validate_rp import load_json, validate_resourcepack  # noqa: E402

EXCLUDED_FILES = {"glyph-overrides.json"}
GENERATED_NAMESPACE = "assets/bettermodel/"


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
            names = [i.filename.lower() for i in zf.infolist() if not i.is_dir()]
            duplicates = sorted({n for n in names if names.count(n) > 1}) if len(set(names)) != len(names) else []
            if duplicates:
                raise ValueError(f"{source.name} has entries that overwrite each other: {duplicates[:5]}")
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


def _copy_and_merge_tree(
    src_dir: Path, dst_dir: Path, is_extra: bool, conflicts: list[str], errors: list[str]
) -> None:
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
                errors.append(f"[MERGE] JSON merge failed for {rel_posix}: {exc}")
        elif rel_posix == "pack.png" or src_file.read_bytes() == dst_file.read_bytes():
            conflicts.append(f"kept UI pack file: {rel_posix}")
        else:
            errors.append(f"[MERGE] {rel_posix} differs between the UI pack and the BetterModel pack")


def check_bettermodel_refs(staging: Path, bm_pack: Path, refs_path: Path, models_dir: Path) -> list[str]:
    """Compare the merged pack with what the running server says it will send to clients."""
    if not refs_path.is_file():
        return [
            f"[REFS] {refs_path} not found. Start the server once with this plugin and BetterModel; "
            "it writes plugins/FrozenJapanPvE/bettermodel-refs.json next to the pack it generated."
        ]
    refs = load_json(refs_path)
    version = refs.get("betterModelVersion")
    models = refs.get("models") or {}
    errors: list[str] = []

    if bm_pack.is_file() and refs.get("packSha1") != _sha1_hex(bm_pack):
        errors.append(
            f"[STALE] {bm_pack} (SHA-1 {_sha1_hex(bm_pack)}) is not the pack BetterModel {version} "
            f"generated on that server (SHA-1 {refs.get('packSha1')}). Copy both files from the same server."
        )

    sources = sorted(p for category in ("enemies", "props") for p in (models_dir / category).glob("*.bbmodel"))
    if not sources:
        errors.append(f"[REFS] no .bbmodel files under {models_dir}")
    for source in sources:
        entry = models.get(source.stem)
        if not entry or not entry.get("items"):
            errors.append(f"[REFS] model '{source.stem}' is not loaded on the server (BetterModel {version})")
            continue
        if entry.get("sourceSha256") != hashlib.sha256(source.read_bytes()).hexdigest():
            errors.append(f"[STALE] model '{source.stem}': the server built it from a different file than {source}")

    missing_before = len(errors)
    for model_id, entry in sorted(models.items()):
        for item in entry.get("items", []):
            namespace, _, path = item.partition(":")
            definition = f"assets/{namespace}/items/{path}.json"
            if not (staging / definition).is_file():
                errors.append(f"[MISSING_ITEM_MODEL] model '{model_id}': server sends '{item}', {definition} not in pack")
    if len(errors) > missing_before:
        errors.insert(missing_before, (
            "[HINT] BetterModel can keep an older build.zip after a version switch: move build.zip and "
            ".cache/zip-hash.txt out of plugins/BetterModel, run 'bm reload', and package again."
        ))
    return errors


def _verify_zip(staging_dir: Path, output_zip: Path) -> list[str]:
    """The ZIP on disk must hold exactly the validated staging files."""
    expected = {p.relative_to(staging_dir).as_posix(): p for p in staging_dir.rglob("*") if p.is_file()}
    with zipfile.ZipFile(output_zip) as zf:
        actual = set(zf.namelist())
        errors = [f"[ZIP] {name} missing from {output_zip.name}" for name in sorted(set(expected) - actual)]
        errors += [f"[ZIP] unexpected entry {name}" for name in sorted(actual - set(expected))]
        errors += [f"[ZIP] {n} differs" for n, p in expected.items() if n in actual and zf.read(n) != p.read_bytes()]
    return errors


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
    refs_path: Path | None = None,
    models_dir: Path | None = None,
) -> int:
    # An output left over from an earlier run must not be mistaken for this one.
    output_zip.unlink(missing_ok=True)
    output_zip.with_name(output_zip.name + ".sha1").unlink(missing_ok=True)

    if not ui_pack.exists():
        print(f"ERROR: UI resourcepack not found: {ui_pack}", file=sys.stderr)
        return 1

    resolved_bm = _resolve_bettermodel_source(bettermodel_pack)
    if resolved_bm is None:
        if not allow_missing_bm:
            print(
                f"ERROR: BetterModel pack not found at '{bettermodel_pack}'.\n"
                "Copy build.zip and bettermodel-refs.json from the server (see docs/ui-pipeline.md) and pass "
                "'-PbettermodelPack=<build.zip>' to Gradle, or '--bettermodel-pack <path>' to this script.",
                file=sys.stderr,
            )
            return 1
        print(f"WARN: BetterModel pack not found at '{bettermodel_pack}'. Packaging UI pack only.")

    conflicts: list[str] = []
    with tempfile.TemporaryDirectory(prefix="winter_rp_merge_") as tmp_root:
        tmp = Path(tmp_root)
        staging = tmp / "staging"
        staging.mkdir(parents=True, exist_ok=True)

        errors: list[str] = []
        try:
            ui_src = tmp / "ui"
            _extract_source_to_dir(ui_pack, ui_src)
            if (ui_src / GENERATED_NAMESPACE).exists():
                errors.append(
                    f"[STALE] {ui_pack} contains {GENERATED_NAMESPACE}: that namespace comes only from "
                    "the running server's BetterModel pack. Delete the copy."
                )
            _copy_and_merge_tree(ui_src, staging, is_extra=False, conflicts=conflicts, errors=errors)

            if resolved_bm is not None:
                bm_src = tmp / "bm"
                _extract_source_to_dir(resolved_bm, bm_src)
                _copy_and_merge_tree(bm_src, staging, is_extra=True, conflicts=conflicts, errors=errors)
                errors += check_bettermodel_refs(
                    staging,
                    resolved_bm,
                    refs_path or resolved_bm.parent.parent / "FrozenJapanPvE" / "bettermodel-refs.json",
                    models_dir or SCRIPT_DIR.parent / "assets" / "bettermodel",
                )
        except (OSError, ValueError, zipfile.BadZipFile) as exc:
            errors.append(f"[INPUT] {exc}")

        errors += validate_resourcepack(staging, kt_file)
        if not errors:
            # Write beside the target and swap in only when complete, so a failed run never
            # leaves a half-written or unverified pack under the distribution name.
            output_zip.parent.mkdir(parents=True, exist_ok=True)
            partial = output_zip.with_name(output_zip.name + ".partial")
            _write_deterministic_zip(staging, partial)
            errors += _verify_zip(staging, partial)
            if not errors:
                partial.replace(output_zip)
            partial.unlink(missing_ok=True)

        if errors:
            print(f"MERGED PACK VALIDATION FAILED ({len(errors)} error(s)):", file=sys.stderr)
            for err in errors[:40]:
                print(f"  - {err}", file=sys.stderr)
            if len(errors) > 40:
                print(f"  ... and {len(errors) - 40} more", file=sys.stderr)
            return 1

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
    parser.add_argument(
        "--refs",
        type=Path,
        help="bettermodel-refs.json written by the plugin "
        "(default: <bettermodel pack>/../../FrozenJapanPvE/bettermodel-refs.json).",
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
        refs_path=args.refs.resolve() if args.refs else None,
    )


if __name__ == "__main__":
    sys.exit(main())
