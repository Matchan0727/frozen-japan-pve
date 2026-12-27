from PIL import Image, ImageChops, ImageDraw, ImageFont

from render_ui import ROOT, SCALE

ACTIONBAR_Y_SHIFT = 14
# 体温バーの画像は無彩色。確認画像では HeatGauge.kt の 78% の色を掛ける。
HEAT_PREVIEW = "#ff8c42"
ACTIONBAR_PREVIEW = ROOT / "docs/ui-mockups/actionbar_check.png"
ROUNDED_FONT = ROOT / "ui-src/fonts/MPLUSRounded1c-Medium.ttf"
# HudLayout.estimateTextWidthPx と同じ送り幅を使う。
TEXT_GROUPS = [(2, "."), (6, "0123456789%s×SO"), (8, "∞"),
               (9, "体温解凍しゃがんで福"), (9, "豆ずだ焼き餅弾切れ装"), (9, "填")]
ACTIONBAR_PARTS = {
    "action", "action_warm", "warmer", "safe", "caution", "warning_badge",
    "critical", "critical_flash", "frozen", "fresh", "roasted", "beans",
}


def uses_actionbar(name):
    return name in ACTIONBAR_PARTS or name.startswith(("heat_", "thaw_"))


def shifted(image, height, ascent):
    ascent += ACTIONBAR_Y_SHIFT
    padded_height = max(height, ascent)
    padded = Image.new("RGBA", (image.width, padded_height * SCALE))
    padded.paste(image)
    return padded, padded_height, ascent


def text_atlases():
    font = ImageFont.truetype(ROUNDED_FONT, 9 * SCALE)
    for advance, text in TEXT_GROUPS:
        width = (advance - 1) * SCALE
        atlas = Image.new("RGBA", (width * len(text), 8 * SCALE))
        for i, char in enumerate(text):
            left, top, right, bottom = font.getbbox(char, anchor="ls")
            glyph = Image.new("RGBA", (right - left, bottom - top))
            ImageDraw.Draw(glyph).text((-left, -top), char, font=font, anchor="ls", fill="white")
            if glyph.width > width:
                glyph = glyph.resize((width, glyph.height), Image.Resampling.LANCZOS)
            cell = Image.new("RGBA", (width, atlas.height))
            cell.paste(glyph, ((width - glyph.width) // 2, min(7 * SCALE + top, cell.height - glyph.height)))
            if cell.getchannel("A").getbbox()[2] < width:
                cell.putpixel((width - 1, 0), (255, 255, 255, 1))
            atlas.paste(cell, (i * width, 0))
        yield text, atlas


def write_preview(parts, letters):
    # 26.3 の HUD 座標。通常の ActionBar 文字原点は下端 -72px。
    # 選択名は下端 -59px、文字背景を表示する設定では上に 2px 広がる。
    width, height = 352, 138
    tooltip_top = height - 61
    origin = height - 72
    image = Image.new("RGB", (2 * width * SCALE, height * SCALE))
    draw = ImageDraw.Draw(image)
    font = ImageFont.truetype(ROUNDED_FONT, 10 * SCALE)
    for y in range(image.height):
        t = y / image.height
        draw.line((0, y, image.width, y), fill=(int(35+39*t), int(62+37*t), int(84+40*t)))

    for i, (plate, title, item) in enumerate((
        ("action", "通常時", "お餅ランチャー"),
        ("action_warm", "カイロ効果中", "福豆マシンガン"),
    )):
        center = i * width + width // 2
        start = center - sum(im.width for im, _ in parts[plate]) // (2 * SCALE)

        def part(name, offset, tint=None):
            x = (start + offset) * SCALE
            for bitmap, ascent in parts[name]:
                if tint:
                    bitmap = ImageChops.multiply(bitmap, Image.new("RGBA", bitmap.size, tint))
                y = (origin + 7 - ascent) * SCALE
                assert y + bitmap.getchannel("A").getbbox()[3] <= (tooltip_top - 6) * SCALE
                image.paste(bitmap, (x, y), bitmap)
                x += bitmap.width

        def text(value, offset, color="#4a3423"):
            x = (start + offset) * SCALE
            for char in value:
                if char == " ":
                    x += 4 * SCALE
                    continue
                glyph, ascent = letters[char]
                image.paste(color, (x, (origin + 7 - ascent) * SCALE,
                                   x + glyph.width, (origin + 7 - ascent) * SCALE + glyph.height),
                            glyph.getchannel("A"))
                x += glyph.width + SCALE

        draw.text((center * SCALE, 13 * SCALE), title, font=font, fill="#f1fbff", anchor="mt")
        part(plate, 0)
        part("heat_16", 10, HEAT_PREVIEW)
        part("safe", 92)
        part("fresh" if i == 0 else "beans", 137)
        text("体温  78%", 10)
        text("餅弾  ×12" if i == 0 else "福豆  ×12", 156, "#4a3423" if i == 0 else "#b86b00")
        if i == 1:
            part("warmer", 274)
            text("45s", 286)

        draw.rectangle(((center - 66) * SCALE, tooltip_top * SCALE,
                        (center + 66) * SCALE, (tooltip_top + 13) * SCALE), fill="#223447")
        draw.line(((i * width + 14) * SCALE, tooltip_top * SCALE,
                   ((i + 1) * width - 14) * SCALE, tooltip_top * SCALE), fill="#ffd27c", width=SCALE)
        draw.text((center * SCALE, (tooltip_top + 3) * SCALE), item, font=font, fill="white", anchor="mt")
        draw.text((center * SCALE, (tooltip_top + 17) * SCALE), "選択アイテム名の想定位置",
                  font=font, fill="#ffd27c", anchor="mt")
        for slot in range(9):
            x = (center - 90 + slot * 20) * SCALE
            draw.rectangle((x, (height - 23) * SCALE, x + 20 * SCALE, (height - 3) * SCALE),
                           fill="#32475b", outline="#f4f9ff" if slot == i else "#7796a9", width=SCALE)
    image.save(ACTIONBAR_PREVIEW)
