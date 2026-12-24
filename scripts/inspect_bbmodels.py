#!/usr/bin/env python3
"""Inspect all .bbmodel files under assets/bettermodel/ and generate docs/bettermodel-inventory.md."""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Any

KEY_BONE_CANDIDATES = {
    "root",
    "body",
    "pelvis",
    "spine",
    "chest",
    "neck",
    "head",
    "jaw",
    "mouth_center",
    "mouth_forward",
    "mouth_inner",
    "mouth_back",
    "mochi_in_mouth",
    "mochi_stretch",
    "mochi_tip",
    "snowball",
    "weapon",
    "tow_rope",
    "rope_tail_end",
    "cargo",
    "shoiko",
    "bundle",
    "effects",
}


def resolve_outliner_bones(data: dict[str, Any]) -> tuple[list[dict[str, Any]], dict[str, str]]:
    """Resolve Blockbench 4.x/5.x bone hierarchy using both root 'groups' and 'outliner'."""
    groups_by_uuid: dict[str, dict[str, Any]] = {}
    for grp in data.get("groups", []):
        if isinstance(grp, dict) and grp.get("uuid"):
            groups_by_uuid[str(grp["uuid"])] = grp

    bones: list[dict[str, Any]] = []
    uuid_to_name: dict[str, str] = {}

    def walk(nodes: list[Any], parent_name: str | None) -> None:
        for node in nodes:
            if isinstance(node, dict):
                uuid = str(node.get("uuid", ""))
                meta = groups_by_uuid.get(uuid, {})
                name = str(node.get("name") or meta.get("name") or uuid or "<unnamed>")
                origin = node.get("origin") or meta.get("origin") or [0, 0, 0]
                if uuid:
                    uuid_to_name[uuid] = name
                bones.append(
                    {
                        "name": name,
                        "parent": parent_name,
                        "origin": origin,
                    }
                )
                children = node.get("children")
                if isinstance(children, list):
                    walk(children, name)
            elif isinstance(node, str):
                # Element UUID reference
                continue

    outliner = data.get("outliner")
    if isinstance(outliner, list):
        walk(outliner, None)

    # Fallback: include any groups not referenced in outliner
    seen = {b["name"] for b in bones}
    for grp in data.get("groups", []):
        if isinstance(grp, dict):
            name = str(grp.get("name", ""))
            if name and name not in seen:
                bones.append(
                    {
                        "name": name,
                        "parent": None,
                        "origin": grp.get("origin") or [0, 0, 0],
                    }
                )
                seen.add(name)

    return bones, uuid_to_name


def has_scale_keyframes(animations: list[dict[str, Any]]) -> bool:
    for anim in animations:
        animators = anim.get("animators")
        if not isinstance(animators, dict):
            continue
        for animator in animators.values():
            if not isinstance(animator, dict):
                continue
            for kf in animator.get("keyframes", []):
                if isinstance(kf, dict) and kf.get("channel") == "scale":
                    return True
    return False


def has_large_vanilla_bounds(elements: list[dict[str, Any]]) -> list[str]:
    warnings: list[str] = []
    for elem in elements:
        if not isinstance(elem, dict):
            continue
        elem_type = elem.get("type", "cube")
        if elem_type != "cube":
            continue
        frm = elem.get("from")
        to = elem.get("to")
        if not (isinstance(frm, list) and isinstance(to, list) and len(frm) == 3 and len(to) == 3):
            continue
        if any(v < -16 or v > 32 for v in frm) or any(v < -16 or v > 32 for v in to):
            size = [abs(to[i] - frm[i]) for i in range(3)]
            if max(size) > 48:
                warnings.append(f"cube '{elem.get('name', '?')}' max_extent={max(size):.1f}u (>48u)")
    return warnings


def inspect_model(path: Path, category: str) -> dict[str, Any]:
    data = json.loads(path.read_text(encoding="utf-8"))
    model_id = path.stem
    model_identifier = str(data.get("model_identifier") or model_id)
    format_version = str(data.get("meta", {}).get("format_version") or data.get("format_version") or "unknown")
    resolution = data.get("resolution") or {}
    res_str = f"{resolution.get('width', '?')}x{resolution.get('height', '?')}"

    elements = data.get("elements") or []
    elem_counts: dict[str, int] = {}
    locators: list[dict[str, Any]] = []
    non_cube_types: set[str] = set()
    hitbox_elements: list[str] = []

    for elem in elements:
        if not isinstance(elem, dict):
            continue
        etype = str(elem.get("type") or "cube")
        elem_counts[etype] = elem_counts.get(etype, 0) + 1
        ename = str(elem.get("name") or "")
        if "hitbox" in ename.lower() or "hit_box" in ename.lower():
            hitbox_elements.append(ename)
        if etype == "locator":
            locators.append(
                {
                    "name": ename,
                    "position": elem.get("position") or [0, 0, 0],
                }
            )
        elif etype != "cube":
            non_cube_types.add(etype)

    bones, _ = resolve_outliner_bones(data)
    bone_names = [b["name"] for b in bones]
    hitbox_bones = [n for n in bone_names if "hitbox" in n.lower() or "hit_box" in n.lower() or n.lower() == "b_hitbox"]
    key_bones = [n for n in bone_names if n in KEY_BONE_CANDIDATES]

    animations_raw = data.get("animations") or []
    animations: list[dict[str, Any]] = []
    for anim in animations_raw:
        if not isinstance(anim, dict):
            continue
        length_sec = float(anim.get("length") or 0.0)
        animations.append(
            {
                "name": str(anim.get("name") or ""),
                "length_sec": length_sec,
                "length_ticks": round(length_sec * 20),
                "loop": str(anim.get("loop") or "once"),
            }
        )

    warnings: list[str] = []
    if non_cube_types:
        warnings.append(f"[WARNING] Cube/Locator 以外の要素が含まれています: {sorted(non_cube_types)}")
    scale_used = has_scale_keyframes(animations_raw)
    large_cubes = has_large_vanilla_bounds(elements)

    return {
        "model_id": model_id,
        "category": category,
        "file": f"assets/bettermodel/{category}/{path.name}",
        "model_identifier": model_identifier,
        "format_version": format_version,
        "resolution": res_str,
        "elem_counts": elem_counts,
        "bones": bone_names,
        "key_bones": key_bones,
        "locators": locators,
        "hitbox_bones": hitbox_bones,
        "hitbox_elements": hitbox_elements,
        "animations": animations,
        "warnings": warnings,
        "scale_used": scale_used,
        "large_cubes": large_cubes,
    }


def render_markdown(models: list[dict[str, Any]]) -> str:
    lines: list[str] = []
    lines.append("# BetterModel アセットインベントリ（実ファイル自動抽出）")
    lines.append("")
    lines.append("> `scripts/inspect_bbmodels.py` により `assets/bettermodel/{enemies,props}/*.bbmodel` から自動生成。")
    lines.append("> 推測によるモデルID・アニメーション名の記述を避け、常にこのファイルと `docs/models/*.md` を正とする。")
    lines.append("")

    enemies = [m for m in models if m["category"] == "enemies"]
    props = [m for m in models if m["category"] == "props"]

    lines.append("## サマリー")
    lines.append("")
    lines.append(f"- 敵モデル (`enemies/`): **{len(enemies)}** ファイル")
    lines.append(f"- プロップモデル (`props/`): **{len(props)}** ファイル")
    lines.append(f"- 合計: **{len(models)}** ファイル")
    lines.append("")
    lines.append("| モデルID | 区分 | format | テクスチャ | Cube | Locator | 他要素 | ボーン | アニメ | ヒットボックス設定 | 警告 |")
    lines.append("|---|---|---|---|---:|---:|---:|---:|---:|---|---|")

    for m in models:
        cubes = m["elem_counts"].get("cube", 0)
        locs = m["elem_counts"].get("locator", 0)
        others = sum(v for k, v in m["elem_counts"].items() if k not in ("cube", "locator"))
        hb = "あり" if (m["hitbox_bones"] or m["hitbox_elements"]) else "なし"
        warn = "; ".join(m["warnings"]) if m["warnings"] else "なし（Cube/Locatorのみ）"
        lines.append(
            f"| `{m['model_id']}` | `{m['category']}` | {m['format_version']} | {m['resolution']} | "
            f"{cubes} | {locs} | {others} | {len(m['bones'])} | {len(m['animations'])} | {hb} | {warn} |"
        )
    lines.append("")

    for section_title, group in [("敵モデル詳細 (`enemies/`)", enemies), ("プロップモデル詳細 (`props/`)", props)]:
        lines.append(f"## {section_title}")
        lines.append("")
        for m in group:
            lines.append(f"### `{m['model_id']}`")
            lines.append("")
            lines.append(f"- ファイル: `{m['file']}`")
            lines.append(f"- `model_identifier`: `{m['model_identifier']}` / format: `{m['format_version']}` / テクスチャ: `{m['resolution']}`")
            lines.append(f"- 要素数: `{m['elem_counts']}`")
            if m["warnings"]:
                for w in m["warnings"]:
                    lines.append(f"- **{w}**")
            else:
                lines.append("- 非Cube警告: なし（Cube / Locator のみ）")

            notes: list[str] = []
            if m["scale_used"]:
                notes.append("スケールキーフレーム使用あり（BetterModel 3.x 実機確認推奨）")
            if m["large_cubes"]:
                notes.append(f"大型Cubeあり: {', '.join(m['large_cubes'])}")
            if notes:
                lines.append(f"- 互換メモ: {' / '.join(notes)}")

            if m["hitbox_bones"] or m["hitbox_elements"]:
                lines.append(f"- ヒットボックス設定: bones={m['hitbox_bones']} elements={m['hitbox_elements']}")
            else:
                lines.append("- ヒットボックス設定: なし（プラグイン側で `mouth_center` 等から判定）")

            if m["locators"]:
                loc_str = ", ".join(f"`{l['name']}` {l['position']}" for l in m["locators"])
                lines.append(f"- ロケーター ({len(m['locators'])}): {loc_str}")
            else:
                lines.append("- ロケーター: なし")

            key_str = ", ".join(f"`{b}`" for b in m["key_bones"]) if m["key_bones"] else "（該当なし）"
            lines.append(f"- 主要ボーン ({len(m['key_bones'])}/{len(m['bones'])}): {key_str}")
            all_bones_str = ", ".join(f"`{b}`" for b in m["bones"])
            lines.append(f"- 全ボーン一覧 ({len(m['bones'])}): {all_bones_str}")
            lines.append("")

            if m["animations"]:
                lines.append(f"#### アニメーション一覧 ({len(m['animations'])}本)")
                lines.append("")
                lines.append("| 名前 | 秒 | tick (20TPS) | ループ設定 |")
                lines.append("|---|---:|---:|---|")
                for a in m["animations"]:
                    lines.append(f"| `{a['name']}` | {a['length_sec']:.2f} | {a['length_ticks']} | `{a['loop']}` |")
                lines.append("")
            else:
                lines.append("#### アニメーション一覧 (0本)")
                lines.append("")
                lines.append("静的モデル（アニメーションなし）。")
                lines.append("")

    return "\n".join(lines).rstrip() + "\n"


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    repo_root = Path(__file__).resolve().parent.parent
    parser = argparse.ArgumentParser(
        description="Inspect all .bbmodel files under assets/bettermodel/ and write docs/bettermodel-inventory.md."
    )
    parser.add_argument(
        "--assets-dir",
        type=Path,
        default=repo_root / "assets" / "bettermodel",
        help="Root directory containing enemies/ and props/ (default: %(default)s).",
    )
    parser.add_argument(
        "--output",
        type=Path,
        default=repo_root / "docs" / "bettermodel-inventory.md",
        help="Output Markdown path (default: %(default)s).",
    )
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    assets_dir: Path = args.assets_dir.resolve()
    models: list[dict[str, Any]] = []

    for category in ("enemies", "props"):
        cat_dir = assets_dir / category
        if not cat_dir.exists():
            continue
        for bb_file in sorted(cat_dir.glob("*.bbmodel")):
            models.append(inspect_model(bb_file, category))

    if not models:
        print(f"ERROR: No .bbmodel files found under {assets_dir}", file=sys.stderr)
        return 1

    md = render_markdown(models)
    output_path: Path = args.output.resolve()
    output_path.parent.mkdir(parents=True, exist_ok=True)
    output_path.write_text(md, encoding="utf-8")
    print(f"Generated {output_path} ({len(models)} models).")
    return 0


if __name__ == "__main__":
    sys.exit(main())
