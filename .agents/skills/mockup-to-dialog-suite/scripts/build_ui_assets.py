#!/usr/bin/env python3
"""
ui-spec.json から Minecraft リソースパック（PNG/Font JSON/9-slice）と
Kotlin用グリフ定数・確認用プレビュー画像を一括生成するスクリプト。
依存: pip install pillow
"""

from __future__ import annotations

import json
import math
import os
import sys
from pathlib import Path
from typing import Any

from PIL import Image, ImageDraw, ImageFont

# 負のスペース / 正のスペース用 PUA 領域 (U+F800 - U+F8FF)
SPACE_POWERS = [1, 2, 4, 8, 16, 32, 64, 128, 256]
NEG_SPACE_BASE = 0xF800  # -1 .. -256
POS_SPACE_BASE = 0xF820  # +1 .. +256
GLYPH_PUA_START = 0xE000
MAX_PNG_PX = 256


def hex_to_rgba(hex_str: str, default_alpha: int = 255) -> tuple[int, int, int, int]:
    s = hex_str.lstrip("#")
    if len(s) == 6:
        return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), default_alpha)
    if len(s) == 8:
        return (int(s[0:2], 16), int(s[2:4], 16), int(s[4:6], 16), int(s[6:8], 16))
    raise ValueError(f"Invalid hex color: {hex_str}")


def lerp_color(
    c1: tuple[int, int, int, int], c2: tuple[int, int, int, int], t: float
) -> tuple[int, int, int, int]:
    return tuple(int(c1[i] + (c2[i] - c1[i]) * t) for i in range(4))  # type: ignore[return-value]


def load_font(size: int, font_path: str | None = None) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    candidates = [
        font_path,
        "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf",
        "/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc",
        "/System/Library/Fonts/ヒラギノ角ゴシック W6.ttc",
        "C:/Windows/Fonts/meiryob.ttc",
        "C:/Windows/Fonts/arialbd.ttf",
    ]
    for path in candidates:
        if path and os.path.exists(path):
            try:
                return ImageFont.truetype(path, size)
            except OSError:
                continue
    return ImageFont.load_default()


def to_pascal_case(snake: str) -> str:
    return "".join(part.capitalize() for part in snake.replace("-", "_").split("_") if part)


class GlyphAllocator:
    def __init__(self, start_codepoint: int = GLYPH_PUA_START) -> None:
        self.next_cp = start_codepoint
        self.providers: list[dict[str, Any]] = []
        self.entries: list[dict[str, Any]] = []

    def add_space_provider(self) -> None:
        advances: dict[str, int] = {}
        for idx, p in enumerate(SPACE_POWERS):
            advances[chr(NEG_SPACE_BASE + idx)] = -p
            advances[chr(POS_SPACE_BASE + idx)] = p
        self.providers.append({"type": "space", "advances": advances})

    def register_bitmap(
        self,
        key: str,
        texture_ref: str,
        logical_w: int,
        logical_h: int,
        ascent: int,
    ) -> dict[str, Any]:
        if ascent > logical_h:
            raise ValueError(
                f"Minecraft制約違反: {key} の ascent({ascent}) > height({logical_h})"
            )
        cp = self.next_cp
        self.next_cp += 1
        ch = chr(cp)
        self.providers.append(
            {
                "type": "bitmap",
                "file": texture_ref,
                "ascent": ascent,
                "height": logical_h,
                "chars": [ch],
            }
        )
        # Minecraftのbitmap文字の送り幅は描画幅 + 1px（文字間ギャップ）
        entry = {
            "key": key,
            "codepoint": cp,
            "char": ch,
            "width_px": logical_w,
            "height_px": logical_h,
            "advance_px": logical_w + 1,
            "ascent": ascent,
            "file": texture_ref,
        }
        self.entries.append(entry)
        return entry


def draw_panel_and_cards(spec: dict[str, Any], scale: int) -> Image.Image:
    canvas = spec["canvas"]
    theme = spec["theme"]
    w, h = canvas["width"] * scale, canvas["height"] * scale
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)

    bg_top = hex_to_rgba(theme["panel_bg_top"])
    bg_bottom = hex_to_rgba(theme["panel_bg_bottom"])
    border_gold = hex_to_rgba(theme["border_primary"])
    border_inner = hex_to_rgba(theme["border_secondary"])
    radius = canvas.get("corner_radius", 8) * scale

    # 縦グラデーションの角丸パネルを作成
    grad = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    g_draw = ImageDraw.Draw(grad)
    for y in range(h):
        c = lerp_color(bg_top, bg_bottom, y / max(1, h - 1))
        g_draw.line([(0, y), (w, y)], fill=c)

    mask = Image.new("L", (w, h), 0)
    m_draw = ImageDraw.Draw(mask)
    m_draw.rounded_rectangle([2 * scale, 2 * scale, w - 3 * scale, h - 3 * scale], radius=radius, fill=255)
    img.paste(grad, (0, 0), mask)

    # 二重枠線（和風・工業風共通で映える構造）
    draw.rounded_rectangle(
        [2 * scale, 2 * scale, w - 3 * scale, h - 3 * scale],
        radius=radius,
        outline=border_gold,
        width=max(1, 2 * scale),
    )
    draw.rounded_rectangle(
        [5 * scale, 5 * scale, w - 6 * scale, h - 6 * scale],
        radius=max(1, radius - 2 * scale),
        outline=border_inner,
        width=max(1, scale),
    )

    # 四隅の飾り（和風/装飾枠オプション）
    if theme.get("corner_ornaments", True):
        orn = 10 * scale
        t = max(1, 2 * scale)
        corners = [
            (0, 0, 1, 1),
            (w - 1, 0, -1, 1),
            (0, h - 1, 1, -1),
            (w - 1, h - 1, -1, -1),
        ]
        for cx, cy, dx, dy in corners:
            draw.line([(cx, cy + dy * orn), (cx, cy), (cx + dx * orn, cy)], fill=border_gold, width=t)

    # ヘッダーバナー（任意）
    header = spec.get("header")
    if header:
        hw = header["width"] * scale
        hh = header["height"] * scale
        hx = (w - hw) // 2
        hy = header.get("y", 4) * scale
        h_bg = hex_to_rgba(header.get("bg", "#3A1C16EE"))
        draw.rounded_rectangle(
            [hx, hy, hx + hw, hy + hh],
            radius=4 * scale,
            fill=h_bg,
            outline=border_gold,
            width=max(1, scale),
        )

    # カード枠を描画
    card_bg = hex_to_rgba(theme["card_bg"])
    card_border = hex_to_rgba(theme["card_border"])
    for card in spec.get("cards", []):
        x1 = card["x"] * scale
        y1 = card["y"] * scale
        x2 = (card["x"] + card["width"]) * scale
        y2 = (card["y"] + card["height"]) * scale
        draw.rounded_rectangle(
            [x1, y1, x2, y2],
            radius=6 * scale,
            fill=card_bg,
            outline=card_border,
            width=max(1, scale),
        )

    return img


def slice_and_save_panel(
    panel_img: Image.Image,
    scale: int,
    out_dir: Path,
    namespace: str,
    screen_id: str,
    allocator: GlyphAllocator,
    top_ascent: int,
) -> list[dict[str, Any]]:
    """
    256x256px制約を守るようパネルをタイル分割して保存し、グリフ登録する。
    """
    w_px, h_px = panel_img.size
    max_tile_px = MAX_PNG_PX
    cols = math.ceil(w_px / max_tile_px)
    rows = math.ceil(h_px / max_tile_px)
    tile_w_px = math.ceil(w_px / cols)
    tile_h_px = math.ceil(h_px / rows)

    tiles_meta: list[dict[str, Any]] = []
    for r in range(rows):
        for c in range(cols):
            x0 = c * tile_w_px
            y0 = r * tile_h_px
            x1 = min(w_px, x0 + tile_w_px)
            y1 = min(h_px, y0 + tile_h_px)
            crop = panel_img.crop((x0, y0, x1, y1))

            fname = f"panel_r{r}_c{c}.png"
            crop.save(out_dir / fname)

            logical_w = math.ceil((x1 - x0) / scale)
            logical_h = math.ceil((y1 - y0) / scale)
            logical_x = x0 // scale
            logical_y = y0 // scale
            # 1行目のベースラインから論理Y座標ぶん下にずらす
            ascent = top_ascent - logical_y

            entry = allocator.register_bitmap(
                key=f"PANEL_R{r}_C{c}",
                texture_ref=f"{namespace}:ui/{screen_id}/{fname}",
                logical_w=logical_w,
                logical_h=logical_h,
                ascent=ascent,
            )
            tiles_meta.append(
                {
                    "row": r,
                    "col": c,
                    "x_px": logical_x,
                    "y_px": logical_y,
                    "glyph": entry,
                }
            )
    return tiles_meta


def generate_gauges(
    spec: dict[str, Any],
    scale: int,
    out_dir: Path,
    namespace: str,
    screen_id: str,
    allocator: GlyphAllocator,
) -> dict[str, list[dict[str, Any]]]:
    result: dict[str, list[dict[str, Any]]] = {}
    for gauge in spec.get("gauges", []):
        gid = gauge["id"]
        gw = gauge["width"]
        gh = gauge["height"]
        steps = gauge.get("steps", 10)
        segments = gauge.get("segments", 20)
        ascent = gauge.get("ascent", gh - 1)

        bg_c = hex_to_rgba(gauge.get("bg_color", "#141A26EE"))
        border_c = hex_to_rgba(gauge.get("border_color", "#8A6F45FF"))
        fill_start = hex_to_rgba(gauge["fill_start"])
        fill_end = hex_to_rgba(gauge.get("fill_end", gauge["fill_start"]))

        entries: list[dict[str, Any]] = []
        for s in range(steps + 1):
            ratio = s / steps
            img = Image.new("RGBA", (gw * scale, gh * scale), (0, 0, 0, 0))
            draw = ImageDraw.Draw(img)
            # 外枠
            draw.rounded_rectangle(
                [0, 0, gw * scale - 1, gh * scale - 1],
                radius=max(1, (gh // 2) * scale),
                fill=bg_c,
                outline=border_c,
                width=max(1, scale),
            )
            # 内部セグメント描画
            pad = 2 * scale
            inner_w = gw * scale - pad * 2
            inner_h = gh * scale - pad * 2
            filled_segs = round(segments * ratio)
            gap = max(1, scale)
            seg_w = max(1, (inner_w - gap * (segments - 1)) / segments)

            for i in range(filled_segs):
                sx1 = int(pad + i * (seg_w + gap))
                sx2 = int(min(pad + inner_w, sx1 + seg_w))
                c = lerp_color(fill_start, fill_end, i / max(1, segments - 1))
                draw.rectangle([sx1, pad, sx2, pad + inner_h - 1], fill=c)

            fname = f"gauge_{gid}_{s:02d}.png"
            img.save(out_dir / fname)
            entry = allocator.register_bitmap(
                key=f"GAUGE_{gid.upper()}_{s:02d}",
                texture_ref=f"{namespace}:ui/{screen_id}/{fname}",
                logical_w=gw,
                logical_h=gh,
                ascent=ascent,
            )
            entries.append(entry)
        result[gid] = entries
    return result


def generate_big_number_glyphs(
    spec: dict[str, Any],
    scale: int,
    out_dir: Path,
    namespace: str,
    screen_id: str,
    allocator: GlyphAllocator,
) -> dict[str, dict[str, Any]]:
    cfg = spec.get("big_font")
    if not cfg:
        return {}

    chars = cfg.get("chars", "0123456789-/.%℃+")
    logical_h = cfg.get("height", 16)
    ascent = cfg.get("ascent", logical_h - 2)
    font = load_font(int(logical_h * scale * 0.92), cfg.get("ttf_path"))
    text_color = hex_to_rgba(cfg.get("color", "#FFFFFF"))

    glyph_map: dict[str, dict[str, Any]] = {}
    for idx, ch in enumerate(chars):
        # 一時キャンバスに描画して左右の余白を正確にトリミング
        tmp = Image.new("RGBA", (logical_h * scale * 2, logical_h * scale), (0, 0, 0, 0))
        d = ImageDraw.Draw(tmp)
        d.text((2 * scale, 0), ch, font=font, fill=text_color)
        bbox = tmp.getbbox()
        if bbox:
            x0, _, x1, _ = bbox
            cropped = tmp.crop((max(0, x0 - scale), 0, min(tmp.width, x1 + scale), tmp.height))
        else:
            cropped = Image.new("RGBA", (max(4, logical_h // 2) * scale, logical_h * scale), (0, 0, 0, 0))

        logical_w = max(1, math.ceil(cropped.width / scale))
        fname = f"bignum_{idx:02d}.png"
        cropped.save(out_dir / fname)

        entry = allocator.register_bitmap(
            key=f"BIGNUM_{idx:02d}",
            texture_ref=f"{namespace}:ui/{screen_id}/{fname}",
            logical_w=logical_w,
            logical_h=logical_h,
            ascent=ascent,
        )
        glyph_map[ch] = entry
    return glyph_map


def generate_nine_slice_buttons(spec: dict[str, Any], rp_root: Path) -> None:
    btn = spec.get("button_style")
    if not btn or not btn.get("override_vanilla_widgets", False):
        return

    widget_dir = rp_root / "assets" / "minecraft" / "textures" / "gui" / "sprites" / "widget"
    widget_dir.mkdir(parents=True, exist_ok=True)

    variants = {
        "button": (btn["bg"], btn["border"]),
        "button_highlighted": (btn["hover_bg"], btn["hover_border"]),
        "button_disabled": (btn.get("disabled_bg", "#1B202C"), btn.get("disabled_border", "#4A5264")),
    }
    w, h = 200, 20
    mcmeta = {
        "gui": {
            "scaling": {
                "type": "nine_slice",
                "width": w,
                "height": h,
                "border": 4,
            }
        }
    }
    for name, (bg_hex, bd_hex) in variants.items():
        img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
        d = ImageDraw.Draw(img)
        d.rounded_rectangle(
            [0, 0, w - 1, h - 1],
            radius=3,
            fill=hex_to_rgba(bg_hex),
            outline=hex_to_rgba(bd_hex),
            width=1,
        )
        # 内側ハイライトライン
        d.line([(3, 2), (w - 4, 2)], fill=(255, 255, 255, 35), width=1)
        img.save(widget_dir / f"{name}.png")
        (widget_dir / f"{name}.png.mcmeta").write_text(
            json.dumps(mcmeta, indent=2, ensure_ascii=False), encoding="utf-8"
        )


def generate_preview(
    panel_img: Image.Image,
    spec: dict[str, Any],
    scale: int,
    preview_path: Path,
) -> None:
    """AIの視覚セルフチェック用に、仮データを載せたプレビューPNGを出力する。"""
    preview = panel_img.copy()
    draw = ImageDraw.Draw(preview)
    title_font = load_font(12 * scale)
    label_font = load_font(9 * scale)
    val_font = load_font(16 * scale)

    header = spec.get("header")
    if header and "sample_title" in header:
        bbox = draw.textbbox((0, 0), header["sample_title"], font=title_font)
        tw = bbox[2] - bbox[0]
        tx = (preview.width - tw) // 2
        ty = (header.get("y", 4) + 4) * scale
        draw.text((tx, ty), header["sample_title"], font=title_font, fill=(245, 232, 199, 255))

    for card in spec.get("cards", []):
        cx = (card["x"] + 8) * scale
        cy = (card["y"] + 6) * scale
        if "sample_label" in card:
            draw.text((cx, cy), card["sample_label"], font=label_font, fill=(220, 228, 240, 255))
        if "sample_value" in card:
            draw.text((cx, cy + 14 * scale), card["sample_value"], font=val_font, fill=(255, 255, 255, 255))
        if "sample_sub" in card:
            draw.text((cx, cy + 36 * scale), card["sample_sub"], font=label_font, fill=(185, 195, 210, 255))

    preview_path.parent.mkdir(parents=True, exist_ok=True)
    preview.save(preview_path)


def generate_kotlin_constants(
    spec: dict[str, Any],
    out_kt: Path,
    tiles_meta: list[dict[str, Any]],
    gauges: dict[str, list[dict[str, Any]]],
    bignums: dict[str, dict[str, Any]],
) -> None:
    pkg = spec["kotlin"]["package"]
    screen_id = spec["screen_id"]
    cls_name = f"Generated{to_pascal_case(screen_id)}Glyphs"
    namespace = spec["namespace"]
    canvas_w = spec["canvas"]["width"]

    lines: list[str] = [
        f"package {pkg}",
        "",
        "import net.kyori.adventure.key.Key",
        "",
        "// AUTO-GENERATED by scripts/build_ui_assets.py — 手動編集禁止",
        f"object {cls_name} {{",
        f'    val FONT_KEY: Key = Key.key("{namespace}", "{screen_id}")',
        f"    const val CANVAS_WIDTH_PX: Int = {canvas_w}",
        "",
        "    data class GlyphSpec(val char: String, val widthPx: Int, val advancePx: Int)",
        "    data class PanelTile(val xPx: Int, val yPx: Int, val glyph: GlyphSpec)",
        "",
        "    val PANEL_TILES: List<PanelTile> = listOf(",
    ]
    for t in tiles_meta:
        g = t["glyph"]
        cp_esc = f"\\u{g['codepoint']:04X}"
        lines.append(
            f'        PanelTile({t["x_px"]}, {t["y_px"]}, GlyphSpec("{cp_esc}", {g["width_px"]}, {g["advance_px"]})),'
        )
    lines.append("    )")
    lines.append("")

    for gid, entries in gauges.items():
        const_name = f"GAUGE_{gid.upper()}"
        lines.append(f"    val {const_name}: List<GlyphSpec> = listOf(")
        for g in entries:
            cp_esc = f"\\u{g['codepoint']:04X}"
            lines.append(f'        GlyphSpec("{cp_esc}", {g["width_px"]}, {g["advance_px"]}),')
        lines.append("    )")
        lines.append("")

    if bignums:
        lines.append("    val BIG_FONT: Map<Char, GlyphSpec> = mapOf(")
        for ch, g in bignums.items():
            cp_esc = f"\\u{g['codepoint']:04X}"
            ch_lit = "\\\\" if ch == "\\" else ch
            lines.append(
                f"        '{ch_lit}' to GlyphSpec(\"{cp_esc}\", {g['width_px']}, {g['advance_px']}),"
            )
        lines.append("    )")
        lines.append("")

    # カード座標定数
    lines.append("    object Cards {")
    for card in spec.get("cards", []):
        cid = card["id"].upper()
        lines.append(f"        const val {cid}_X: Int = {card['x']}")
        lines.append(f"        const val {cid}_Y: Int = {card['y']}")
        lines.append(f"        const val {cid}_W: Int = {card['width']}")
        lines.append(f"        const val {cid}_H: Int = {card['height']}")
    lines.append("    }")
    lines.append("}")
    lines.append("")

    out_kt.parent.mkdir(parents=True, exist_ok=True)
    out_kt.write_text("\n".join(lines), encoding="utf-8")


def main() -> None:
    if len(sys.argv) < 2:
        print("Usage: python3 scripts/build_ui_assets.py <ui-spec.json>")
        sys.exit(1)

    spec_path = Path(sys.argv[1])
    spec = json.loads(spec_path.read_text(encoding="utf-8"))

    namespace = spec["namespace"]
    screen_id = spec["screen_id"]
    scale = int(spec["canvas"].get("texture_scale", 1))

    rp_root = Path(spec["output"]["resource_pack_dir"])
    tex_dir = rp_root / "assets" / namespace / "textures" / "ui" / screen_id
    font_dir = rp_root / "assets" / namespace / "font"
    tex_dir.mkdir(parents=True, exist_ok=True)
    font_dir.mkdir(parents=True, exist_ok=True)

    allocator = GlyphAllocator(start_codepoint=spec.get("pua_start", GLYPH_PUA_START))
    allocator.add_space_provider()

    panel_img = draw_panel_and_cards(spec, scale)
    tiles_meta = slice_and_save_panel(
        panel_img=panel_img,
        scale=scale,
        out_dir=tex_dir,
        namespace=namespace,
        screen_id=screen_id,
        allocator=allocator,
        top_ascent=int(spec["canvas"].get("top_ascent", 10)),
    )
    gauges = generate_gauges(spec, scale, tex_dir, namespace, screen_id, allocator)
    bignums = generate_big_number_glyphs(spec, scale, tex_dir, namespace, screen_id, allocator)
    generate_nine_slice_buttons(spec, rp_root)

    # font JSON 保存
    font_json_path = font_dir / f"{screen_id}.json"
    font_json_path.write_text(
        json.dumps({"providers": allocator.providers}, indent=2, ensure_ascii=False),
        encoding="utf-8",
    )

    # Kotlin定数出力
    kt_dir = Path(spec["kotlin"]["output_dir"])
    out_kt = kt_dir / f"Generated{to_pascal_case(screen_id)}Glyphs.kt"
    generate_kotlin_constants(spec, out_kt, tiles_meta, gauges, bignums)

    # プレビュー出力
    preview_path = Path(spec["output"].get("preview_dir", "ui-specs/previews")) / f"{screen_id}_preview.png"
    generate_preview(panel_img, spec, scale, preview_path)

    print(f"[OK] RP textures : {tex_dir}")
    print(f"[OK] Font JSON   : {font_json_path}")
    print(f"[OK] Kotlin const: {out_kt}")
    print(f"[OK] Preview PNG : {preview_path}")


if __name__ == "__main__":
    main()