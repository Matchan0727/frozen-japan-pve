from collections import defaultdict
from math import ceil
import json

from PIL import Image, ImageDraw, ImageFont

from render_ui import ROOT, SCALE

HEIGHT = 9
BASELINE = 7


def guide_font(provider):
    source = ROOT / "src/main/kotlin/jp/contest/winter/ui/dialog/RuleBookDialog.kt"
    text = source.read_text(encoding="utf-8").split("internal class RuleBookDialog", 1)[0]
    # レシピ選択時も実測の送り幅を使う。説明・料理名・材料名を同じアトラスに収録する。
    hub = (ROOT / "ui-src/hub.js").read_text(encoding="utf-8")
    text += "×" + hub.split("const recipeInfo=", 1)[1].split("\nconst book=", 1)[0]
    # 動的な設定値は ASCII の数字と記号で構成される。
    chars = {chr(code) for code in range(33, 127)} | {c for c in text if ord(c) > 127 and not c.isspace()}
    font = ImageFont.truetype(ROOT / "ui-src/fonts/MPLUSRounded1c-Medium.ttf", 8 * SCALE)
    groups = defaultdict(list)
    natural = defaultdict(list)
    for char in sorted(chars):
        left, top, right, bottom = font.getbbox(char, anchor="ls")
        # 字面を切り詰めず、全グリフを同じ原点とベースラインで描く。
        assert left >= -1 and top >= -BASELINE * SCALE and bottom <= (HEIGHT - BASELINE) * SCALE, char
        cell_width = max(1, ceil((right + 1) / SCALE))
        groups[cell_width + 1].append(char)
        natural[round(font.getlength(char))].append(char)

    spaces = {char: round(font.getlength(char)) for char in (" ", "　")}
    advances = {char: round(width / SCALE) for char, width in spaces.items()}
    providers = [dict(type="space", advances=advances)]
    widths = [(width, char) for char, width in advances.items()]
    for char, width in spaces.items():
        natural[width].append(char)
    for advance, chars in sorted(groups.items()):
        cell = (advance - 1) * SCALE
        per_atlas = 256 // cell
        widths.append((advance, "".join(chars)))
        for start in range(0, len(chars), per_atlas):
            batch = chars[start:start + per_atlas]
            atlas = Image.new("RGBA", (cell * len(batch), HEIGHT * SCALE))
            for i, char in enumerate(batch):
                ImageDraw.Draw(atlas).text((i * cell + 1, BASELINE * SCALE), char, font=font, anchor="ls", fill="white")
                # Minecraft はセルの不透明部分の右端までを送り幅に使う。
                marker = ((i + 1) * cell - 1, 0)
                if atlas.getpixel(marker)[3] == 0:
                    atlas.putpixel(marker, (255, 255, 255, 1))
            providers.append(provider(f"guide_font_{advance}_{start}", atlas, HEIGHT, HEIGHT,
                                      "".join(batch)))
    lines = [f"internal const val GUIDE_FONT_SCALE = {SCALE}"]
    for name, entries in (("guideAdvances", widths), ("guideNaturalAdvances", sorted(natural.items()))):
        lines.append(f"internal val {name}: Map<Char, Int> = buildMap {{")
        for advance, group in entries:
            escaped = json.dumps("".join(group), ensure_ascii=False).replace("$", r"\$")
            lines.append(f"    {escaped}.forEach {{ put(it, {advance}) }}")
        lines.append("}")
    return providers, lines
