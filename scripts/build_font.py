#!/usr/bin/env python3
"""Generate Minecraft custom font JSON and Kotlin UiGlyphs constants from UI PNG assets.

Works with Python 3 standard library only; uses Pillow automatically when installed.
"""

from __future__ import annotations

import argparse
import json
import re
import struct
import sys
import zlib
from dataclasses import dataclass
from pathlib import Path
from typing import Any

PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"

SPACE_OFFSETS: list[int] = [
    -256,
    -128,
    -64,
    -32,
    -16,
    -8,
    -4,
    -2,
    -1,
    1,
    2,
    4,
    8,
    16,
    32,
    64,
    128,
    256,
]

SPACE_BASE_CODEPOINT = 0xE000
BITMAP_BASE_CODEPOINT = 0xE100
PUA_END_CODEPOINT = 0xF8FF

FOLDER_DEFAULTS: dict[str, tuple[int, int]] = {
    "icons": (10, 8),
    "hud": (16, 12),
    "fade": (256, 128),
    "bars": (10, 8),
    "plates": (16, 12),
}

FOLDER_PREFIX_MAP: dict[str, str] = {
    "icons": "ICON",
    "bars": "BAR",
    "plates": "PLATE",
    "fade": "FADE",
    "hud": "HUD",
}

BAR_SEQUENCE_RE = re.compile(r"^bars/([a-zA-Z0-9_-]+)_(\d+)\.png$")


@dataclass(frozen=True)
class GlyphEntry:
    rel_posix: str
    const_name: str
    codepoint: int
    height: int
    ascent: int
    png_width: int
    png_height: int


def _read_png_dimensions(path: Path) -> tuple[int, int]:
    """Read PNG (width, height) using Pillow if available, else stdlib IHDR parsing."""
    try:
        from PIL import Image  # type: ignore

        with Image.open(path) as img:
            return int(img.width), int(img.height)
    except ImportError:
        pass

    with path.open("rb") as fh:
        header = fh.read(24)
    if len(header) < 24 or header[:8] != PNG_SIGNATURE or header[12:16] != b"IHDR":
        raise ValueError(f"Invalid PNG header: {path}")
    width, height = struct.unpack(">II", header[16:24])
    if width <= 0 or height <= 0:
        raise ValueError(f"Invalid PNG dimensions ({width}x{height}): {path}")
    return width, height


def _png_chunk(chunk_type: bytes, data: bytes) -> bytes:
    crc = zlib.crc32(chunk_type + data) & 0xFFFFFFFF
    return struct.pack(">I", len(data)) + chunk_type + data + struct.pack(">I", crc)


def _write_rgba_png(
    path: Path,
    width: int,
    height: int,
    pixels: list[tuple[int, int, int, int]],
) -> None:
    """Write an 8-bit RGBA PNG using Python standard library only."""
    if len(pixels) != width * height:
        raise ValueError(f"Expected {width * height} pixels, got {len(pixels)}")
    path.parent.mkdir(parents=True, exist_ok=True)

    raw_rows = bytearray()
    for y in range(height):
        raw_rows.append(0)  # Filter type 0 (None)
        row_start = y * width
        for x in range(width):
            r, g, b, a = pixels[row_start + x]
            raw_rows.extend((r & 0xFF, g & 0xFF, b & 0xFF, a & 0xFF))

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    idat = zlib.compress(bytes(raw_rows), level=9)
    png_bytes = PNG_SIGNATURE + _png_chunk(b"IHDR", ihdr) + _png_chunk(b"IDAT", idat) + _png_chunk(b"IEND", b"")
    path.write_bytes(png_bytes)


def _make_solid(width: int, height: int, color: tuple[int, int, int, int]) -> list[tuple[int, int, int, int]]:
    return [color] * (width * height)


def _make_plate(
    width: int,
    height: int,
    bg: tuple[int, int, int, int],
    border: tuple[int, int, int, int],
) -> list[tuple[int, int, int, int]]:
    pixels: list[tuple[int, int, int, int]] = []
    for y in range(height):
        for x in range(width):
            is_border = x == 0 or y == 0 or x == width - 1 or y == height - 1
            pixels.append(border if is_border else bg)
    return pixels


def _make_icon_diamond(
    size: int,
    fill: tuple[int, int, int, int],
    accent: tuple[int, int, int, int],
) -> list[tuple[int, int, int, int]]:
    pixels: list[tuple[int, int, int, int]] = []
    center = (size - 1) / 2.0
    max_dist = size * 0.46
    for y in range(size):
        for x in range(size):
            dist = abs(x - center) + abs(y - center)
            if dist <= max_dist * 0.55:
                pixels.append(accent)
            elif dist <= max_dist:
                pixels.append(fill)
            else:
                pixels.append((0, 0, 0, 0))
    return pixels


def _make_bar_frame(
    width: int,
    height: int,
    ratio: float,
    fill_low: tuple[int, int, int, int],
    fill_high: tuple[int, int, int, int],
) -> list[tuple[int, int, int, int]]:
    border = (20, 28, 42, 235)
    track = (34, 42, 56, 200)
    inner_w = width - 2
    filled_w = int(round(inner_w * max(0.0, min(1.0, ratio))))

    def lerp(a: int, b: int, t: float) -> int:
        return int(round(a + (b - a) * t))

    fill_color = (
        lerp(fill_low[0], fill_high[0], ratio),
        lerp(fill_low[1], fill_high[1], ratio),
        lerp(fill_low[2], fill_high[2], ratio),
        255,
    )
    highlight = (
        min(255, fill_color[0] + 35),
        min(255, fill_color[1] + 35),
        min(255, fill_color[2] + 35),
        255,
    )

    pixels: list[tuple[int, int, int, int]] = []
    for y in range(height):
        for x in range(width):
            if x == 0 or y == 0 or x == width - 1 or y == height - 1:
                pixels.append(border)
            elif (x - 1) < filled_w:
                pixels.append(highlight if y == 1 else fill_color)
            else:
                pixels.append(track)
    return pixels


def generate_placeholders(textures_ui_dir: Path) -> list[Path]:
    """Create minimal placeholder PNGs if they do not already exist."""
    created: list[Path] = []

    def create_if_missing(rel_path: str, width: int, height: int, pixels: list[tuple[int, int, int, int]]) -> None:
        target = textures_ui_dir / rel_path
        if target.exists():
            return
        _write_rgba_png(target, width, height, pixels)
        created.append(target)

    # Full-screen fades
    create_if_missing("fade/black.png", 16, 16, _make_solid(16, 16, (0, 0, 0, 255)))
    create_if_missing("fade/white.png", 16, 16, _make_solid(16, 16, (255, 255, 255, 255)))

    # Icons (16x16 distinct color-coded shapes)
    icon_specs: list[tuple[str, tuple[int, int, int, int], tuple[int, int, int, int]]] = [
        ("icons/flame.png", (235, 92, 32, 255), (255, 214, 90, 255)),
        ("icons/thermometer.png", (76, 184, 240, 255), (225, 248, 255, 255)),
        ("icons/mochi.png", (235, 228, 214, 255), (255, 255, 255, 255)),
        ("icons/shield.png", (98, 146, 214, 255), (206, 226, 252, 255)),
        ("icons/futon.png", (196, 86, 102, 255), (248, 226, 206, 255)),
        ("icons/warning.png", (235, 64, 52, 255), (255, 226, 98, 255)),
    ]
    for rel_path, fill, accent in icon_specs:
        create_if_missing(rel_path, 16, 16, _make_icon_diamond(16, fill, accent))

    # 11-step gauges (00..10)
    bar_specs: list[tuple[str, tuple[int, int, int, int], tuple[int, int, int, int]]] = [
        ("hearth", (196, 54, 34, 255), (255, 194, 68, 255)),
        ("temp", (86, 180, 246, 255), (255, 128, 64, 255)),
        ("nabe", (166, 122, 64, 255), (120, 214, 110, 255)),
    ]
    for name, low, high in bar_specs:
        for step in range(11):
            ratio = step / 10.0
            create_if_missing(
                f"bars/{name}_{step:02d}.png",
                64,
                10,
                _make_bar_frame(64, 10, ratio, low, high),
            )

    # Background plates
    create_if_missing("plates/topbar_bg.png", 128, 16, _make_plate(128, 16, (18, 26, 44, 210), (218, 174, 86, 235)))
    create_if_missing("plates/toast_bg.png", 128, 18, _make_plate(128, 18, (64, 22, 24, 220), (238, 104, 72, 245)))
    create_if_missing("plates/nabe_bg.png", 96, 18, _make_plate(96, 18, (32, 28, 24, 215), (216, 168, 92, 235)))

    return created


def _to_screaming_snake(raw: str) -> str:
    cleaned = re.sub(r"[^a-zA-Z0-9]+", "_", raw).strip("_")
    return cleaned.upper()


def _to_pascal_case(raw: str) -> str:
    parts = [p for p in re.split(r"[^a-zA-Z0-9]+", raw) if p]
    return "".join(p[:1].upper() + p[1:].lower() for p in parts)


def _derive_const_name(rel_posix: str) -> str:
    without_ext = rel_posix[:-4] if rel_posix.lower().endswith(".png") else rel_posix
    parts = without_ext.split("/")
    if len(parts) > 1:
        top = parts[0]
        parts[0] = FOLDER_PREFIX_MAP.get(top, _to_screaming_snake(top))
    return _to_screaming_snake("_".join(parts))


def _load_overrides(overrides_path: Path) -> dict[str, dict[str, int]]:
    if not overrides_path.exists():
        return {}
    raw: Any = json.loads(overrides_path.read_text(encoding="utf-8"))
    if not isinstance(raw, dict):
        raise ValueError(f"Overrides file must be a JSON object: {overrides_path}")

    parsed: dict[str, dict[str, int]] = {}
    for key, value in raw.items():
        if key.startswith("_"):
            continue
        if not isinstance(value, dict):
            raise ValueError(f"Override entry for '{key}' must be an object in {overrides_path}")
        entry: dict[str, int] = {}
        for field in ("height", "ascent"):
            if field in value:
                field_val = value[field]
                if not isinstance(field_val, int) or isinstance(field_val, bool):
                    raise ValueError(f"Override '{key}.{field}' must be an integer in {overrides_path}")
                entry[field] = field_val
        parsed[key.replace("\\", "/")] = entry
    return parsed


def _resolve_metrics(
    rel_posix: str,
    png_height: int,
    overrides: dict[str, dict[str, int]],
) -> tuple[int, int]:
    top_folder = rel_posix.split("/", 1)[0] if "/" in rel_posix else ""
    default_height, default_ascent = FOLDER_DEFAULTS.get(
        top_folder,
        (png_height, min(png_height, max(0, png_height - 2))),
    )
    override = overrides.get(rel_posix, {})
    height = override.get("height", default_height)
    ascent = override.get("ascent", default_ascent)
    if height <= 0:
        raise ValueError(f"height must be > 0 for '{rel_posix}' (got {height})")
    if ascent > height:
        raise ValueError(f"ascent ({ascent}) must be <= height ({height}) for '{rel_posix}'")
    return height, ascent


def _build_font_json(space_map: dict[int, int], glyphs: list[GlyphEntry]) -> dict[str, Any]:
    advances: dict[str, int] = {chr(cp): offset for offset, cp in space_map.items()}
    providers: list[dict[str, Any]] = [
        {
            "type": "space",
            "advances": advances,
        }
    ]
    for g in glyphs:
        providers.append(
            {
                "type": "bitmap",
                "file": f"winter:ui/{g.rel_posix}",
                "ascent": g.ascent,
                "height": g.height,
                "chars": [chr(g.codepoint)],
            }
        )
    return {"providers": providers}


def _build_kotlin_source(space_map: dict[int, int], glyphs: list[GlyphEntry]) -> str:
    lines: list[str] = [
        "// DO NOT EDIT: Generated by scripts/build_font.py",
        "package jp.contest.winter.ui.hud",
        "",
        "import net.kyori.adventure.key.Key",
        "import net.kyori.adventure.text.Component",
        "import kotlin.math.abs",
        "import kotlin.math.roundToInt",
        "",
        "/**",
        " * リソースパック `assets/winter/font/hud.json` と同期したカスタムフォント定数・ヘルパー。",
        " */",
        "object UiGlyphs {",
        "",
        '    val FONT_KEY: Key = Key.key("winter", "hud")',
        "",
        "    fun glyph(raw: String): Component = Component.text(raw).font(FONT_KEY)",
        "",
        "    /**",
        "     * 任意の整数ピクセル（負数可）を 2進分解したネガティブ/ポジティブスペース文字列を返す。",
        "     */",
        "    fun shiftRaw(px: Int): String {",
        "        if (px == 0) return \"\"",
        "        val sb = StringBuilder()",
        "        var remaining = abs(px)",
        "        val negative = px < 0",
        "        while (remaining >= 256) {",
        "            sb.append(spaceChar(if (negative) -256 else 256))",
        "            remaining -= 256",
        "        }",
        "        var bit = 128",
        "        while (bit >= 1) {",
        "            if (remaining and bit != 0) {",
        "                sb.append(spaceChar(if (negative) -bit else bit))",
        "            }",
        "            bit = bit shr 1",
        "        }",
        "        return sb.toString()",
        "    }",
        "",
        "    fun shift(px: Int): Component = if (px == 0) Component.empty() else glyph(shiftRaw(px))",
        "",
        "    private fun spaceChar(offset: Int): String = when (offset) {",
    ]

    for offset in SPACE_OFFSETS:
        cp = space_map[offset]
        lines.append(f'        {offset} -> "\\u{cp:04X}"')

    lines.extend(
        [
            '        else -> ""',
            "    }",
            "",
            "    // ---- テクスチャ定数（パス順・決定論的割り当て） ----",
        ]
    )

    for g in glyphs:
        lines.append(f'    const val {g.const_name}: String = "\\u{g.codepoint:04X}"')

    # Group bar sequences (bars/<name>_<digits>.png)
    bar_groups: dict[str, list[tuple[int, GlyphEntry]]] = {}
    for g in glyphs:
        match = BAR_SEQUENCE_RE.match(g.rel_posix)
        if match:
            bar_name = match.group(1)
            step = int(match.group(2))
            bar_groups.setdefault(bar_name, []).append((step, g))

    if bar_groups:
        lines.append("")
        lines.append("    // ---- ゲージ連番ヘルパー（0.0〜1.0） ----")
        for bar_name in sorted(bar_groups):
            frames = [g for _, g in sorted(bar_groups[bar_name], key=lambda item: item[0])]
            list_name = f"BAR_{_to_screaming_snake(bar_name)}_FRAMES"
            pascal = _to_pascal_case(bar_name)
            const_refs = ", ".join(g.const_name for g in frames)
            lines.append(f"    private val {list_name}: List<String> = listOf({const_refs})")
            lines.append("")
            lines.append(f"    fun bar{pascal}Raw(ratio: Double): String {{")
            lines.append("        val safeRatio = if (ratio.isNaN()) 0.0 else ratio.coerceIn(0.0, 1.0)")
            lines.append(f"        val index = (safeRatio * ({list_name}.lastIndex)).roundToInt()")
            lines.append(f"        return {list_name}[index]")
            lines.append("    }")
            lines.append("")
            lines.append(f"    fun bar{pascal}(ratio: Double): Component = glyph(bar{pascal}Raw(ratio))")

    lines.append("}")
    lines.append("")
    return "\n".join(lines)


def build_font(
    rp_dir: Path,
    kt_out: Path,
    overrides_path: Path,
    init_placeholders: bool,
) -> int:
    textures_ui_dir = rp_dir / "assets" / "winter" / "textures" / "ui"
    font_out_path = rp_dir / "assets" / "winter" / "font" / "hud.json"

    if init_placeholders:
        created = generate_placeholders(textures_ui_dir)
        print(f"Placeholders created: {len(created)} file(s)")

    if not textures_ui_dir.exists():
        print(f"ERROR: UI texture directory not found: {textures_ui_dir}", file=sys.stderr)
        print("Hint: Run with --init-placeholders to generate starter PNG assets.", file=sys.stderr)
        return 1

    png_files = sorted(
        (p for p in textures_ui_dir.rglob("*.png") if p.is_file()),
        key=lambda p: p.relative_to(textures_ui_dir).as_posix(),
    )
    if not png_files:
        print(f"ERROR: No PNG files found under {textures_ui_dir}", file=sys.stderr)
        return 1

    overrides = _load_overrides(overrides_path)

    space_map: dict[int, int] = {
        offset: SPACE_BASE_CODEPOINT + idx for idx, offset in enumerate(SPACE_OFFSETS)
    }

    glyphs: list[GlyphEntry] = []
    seen_names: dict[str, str] = {}
    used_codepoints: set[int] = set(space_map.values())

    for idx, png_path in enumerate(png_files):
        rel_posix = png_path.relative_to(textures_ui_dir).as_posix()
        cp = BITMAP_BASE_CODEPOINT + idx
        if cp > PUA_END_CODEPOINT:
            raise ValueError(f"PUA codepoint overflow at '{rel_posix}'")
        if cp in used_codepoints:
            raise ValueError(f"Duplicate codepoint U+{cp:04X} for '{rel_posix}'")
        used_codepoints.add(cp)

        const_name = _derive_const_name(rel_posix)
        if const_name in seen_names:
            raise ValueError(
                f"Duplicate Kotlin constant name '{const_name}' for '{rel_posix}' "
                f"and '{seen_names[const_name]}'"
            )
        seen_names[const_name] = rel_posix

        png_w, png_h = _read_png_dimensions(png_path)
        height, ascent = _resolve_metrics(rel_posix, png_h, overrides)

        glyphs.append(
            GlyphEntry(
                rel_posix=rel_posix,
                const_name=const_name,
                codepoint=cp,
                height=height,
                ascent=ascent,
                png_width=png_w,
                png_height=png_h,
            )
        )

    font_json = _build_font_json(space_map, glyphs)
    font_out_path.parent.mkdir(parents=True, exist_ok=True)
    font_out_path.write_text(json.dumps(font_json, indent=2, ensure_ascii=True) + "\n", encoding="utf-8")

    kt_source = _build_kotlin_source(space_map, glyphs)
    kt_out.parent.mkdir(parents=True, exist_ok=True)
    kt_out.write_text(kt_source, encoding="utf-8")

    print(f"Generated font JSON: {font_out_path} ({len(space_map)} spaces, {len(glyphs)} bitmaps)")
    print(f"Generated Kotlin file: {kt_out}")
    return 0


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    repo_root = Path(__file__).resolve().parent.parent
    parser = argparse.ArgumentParser(
        description="Generate Minecraft resource pack font JSON (hud.json) and UiGlyphs.kt from UI PNGs."
    )
    parser.add_argument(
        "--init-placeholders",
        action="store_true",
        help="Create starter color-coded placeholder PNGs (never overwriting existing files) before building.",
    )
    parser.add_argument(
        "--rp-dir",
        type=Path,
        default=repo_root / "resourcepack",
        help="Path to the resourcepack directory (default: %(default)s).",
    )
    parser.add_argument(
        "--kt-out",
        type=Path,
        default=repo_root / "src" / "main" / "kotlin" / "jp" / "contest" / "winter" / "ui" / "hud" / "UiGlyphs.kt",
        help="Output path for generated UiGlyphs.kt (default: %(default)s).",
    )
    parser.add_argument(
        "--overrides",
        type=Path,
        default=repo_root / "resourcepack" / "glyph-overrides.json",
        help="Path to glyph-overrides.json for per-image height/ascent overrides (default: %(default)s).",
    )
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    try:
        return build_font(
            rp_dir=args.rp_dir.resolve(),
            kt_out=args.kt_out.resolve(),
            overrides_path=args.overrides.resolve(),
            init_placeholders=bool(args.init_placeholders),
        )
    except Exception as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
