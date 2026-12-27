from collections import defaultdict
from math import ceil
import json

from PIL import Image, ImageDraw, ImageFont

from render_ui import ROOT, SCALE

HEIGHT = 9


def guide_font(provider):
    source = ROOT / "src/main/kotlin/jp/contest/winter/ui/dialog/RuleBookDialog.kt"
    text = source.read_text(encoding="utf-8").split("internal class RuleBookDialog", 1)[0]
    # 動的な設定値は ASCII の数字と記号で構成される。
    chars = {chr(code) for code in range(33, 127)} | {c for c in text if ord(c) > 127 and not c.isspace()}
    font = ImageFont.truetype(ROOT / "ui-src/fonts/MPLUSRounded1c-Medium.ttf", 8 * SCALE)
    groups = defaultdict(list)
    for char in sorted(chars):
        left, top, right, bottom = font.getbbox(char, anchor="ls")
        width = max(1, ceil(max(right - left, font.getlength(char)) / SCALE))
        groups[width + 1].append((char, left, top, bottom))

    providers = [dict(type="space", advances={" ": 3, "　": 8})]
    widths = [(3, " "), (8, "　")]
    for advance, glyphs in sorted(groups.items()):
        cell = (advance - 1) * SCALE
        per_atlas = 256 // cell
        widths.append((advance, "".join(glyph[0] for glyph in glyphs)))
        for start in range(0, len(glyphs), per_atlas):
            batch = glyphs[start:start + per_atlas]
            atlas = Image.new("RGBA", (cell * len(batch), HEIGHT * SCALE))
            for i, (char, left, top, bottom) in enumerate(batch):
                origin = min(max(6 * SCALE, -top), atlas.height - bottom)
                ImageDraw.Draw(atlas).text((i * cell - left, origin), char, font=font, anchor="ls", fill="white")
                # Minecraft はセルの不透明部分の右端までを送り幅に使う。
                atlas.putpixel(((i + 1) * cell - 1, 0), (255, 255, 255, 1))
            providers.append(provider(f"guide_font_{advance}_{start}", atlas, HEIGHT, HEIGHT,
                                      "".join(glyph[0] for glyph in batch)))
    lines = ["internal val guideAdvances: Map<Char, Int> = buildMap {"]
    for advance, group in widths:
        escaped = json.dumps(group, ensure_ascii=False).replace("$", r"\$")
        lines.append(f"    {escaped}.forEach {{ put(it, {advance}) }}")
    lines.append("}")
    return providers, lines
