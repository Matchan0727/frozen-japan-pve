#!/usr/bin/env python3
"""
リソースパックのフォントJSON・PNGサイズ・Unicode重複・参照切れを検証するスクリプト。
Usage: python3 scripts/validate_rp.py <resource_pack_dir>
"""

from __future__ import annotations

import json
import sys
from pathlib import Path

from PIL import Image

MAX_PNG_SIZE = 256


def validate(rp_root: Path) -> int:
    errors: list[str] = []
    assets_dir = rp_root / "assets"
    if not assets_dir.exists():
        print(f"[ERROR] assets directory not found: {assets_dir}")
        return 1

    # 1. 全JSON構文チェック
    for jpath in assets_dir.rglob("*.json"):
        try:
            json.loads(jpath.read_text(encoding="utf-8"))
        except Exception as e:
            errors.append(f"JSON構文エラー {jpath}: {e}")

    # 2. font/*.json の厳密検証
    for font_file in assets_dir.rglob("font/*.json"):
        data = json.loads(font_file.read_text(encoding="utf-8"))
        seen_chars: dict[str, str] = {}

        for idx, prov in enumerate(data.get("providers", [])):
            ptype = prov.get("type")
            if ptype == "space":
                for ch in prov.get("advances", {}).keys():
                    if ch in seen_chars:
                        errors.append(f"Unicode重複 ({font_file}): U+{ord(ch):04X}")
                    seen_chars[ch] = f"space[{idx}]"
            elif ptype == "bitmap":
                height = prov.get("height", 8)
                ascent = prov.get("ascent", 0)
                if ascent > height:
                    errors.append(
                        f"ascent超過 ({font_file} provider[{idx}]): ascent({ascent}) > height({height})"
                    )
                file_ref: str = prov.get("file", "")
                if ":" in file_ref:
                    ns, rel = file_ref.split(":", 1)
                else:
                    ns, rel = "minecraft", file_ref
                tex_path = assets_dir / ns / "textures" / rel
                if not tex_path.exists():
                    errors.append(f"テクスチャ欠落 ({font_file}): {tex_path}")
                else:
                    with Image.open(tex_path) as im:
                        if im.width > MAX_PNG_SIZE or im.height > MAX_PNG_SIZE:
                            errors.append(
                                f"PNGサイズ超過 ({tex_path}): {im.width}x{im.height} > {MAX_PNG_SIZE}px"
                            )
                for row in prov.get("chars", []):
                    for ch in row:
                        if ch == "\u0000":
                            continue
                        if ch in seen_chars:
                            errors.append(
                                f"Unicode重複 ({font_file}): U+{ord(ch):04X} ({seen_chars[ch]} と競合)"
                            )
                        seen_chars[ch] = f"bitmap[{idx}]:{file_ref}"

    if errors:
        print(f"[FAIL] {len(errors)}件のエラーが見つかりました:")
        for e in errors:
            print(f"  - {e}")
        return 1

    print("[PASS] リソースパック検証に問題ありません。")
    return 0


if __name__ == "__main__":
    if len(sys.argv) < 2:
        print("Usage: python3 scripts/validate_rp.py <resource_pack_dir>")
        sys.exit(1)
    sys.exit(validate(Path(sys.argv[1])))