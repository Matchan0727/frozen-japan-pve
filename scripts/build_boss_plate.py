"""雪鬼ボスバーの下地(氷色の札)とゲージを作る。実行: python scripts/build_boss_plate.py

HUD の他の札(ui-src/hud/hud.css の .plate)と同じ配色に、紺の縁と雪の結晶を足したもの。
出力: textures/ui/boss/plate_0..2.png、font/ui_boss.json、青/緑/黄/赤のボスバー画像。
文字と数値はプラグインが重ねる。札の幅はバニラのゲージ(182px)にそろえる。
"""
import json
import math
from pathlib import Path

from PIL import Image, ImageDraw

SCALE, TILE, WIDTH, HEIGHT, ASCENT = 3, 62, 186, 11, 8
PACK = Path(__file__).resolve().parents[1] / "resourcepack" / "assets" / "winter"


def flake(draw, cx, cy, radius):
    for k in range(6):
        angle = math.pi / 3 * k + math.pi / 6
        end = (cx + radius * math.cos(angle), cy + radius * math.sin(angle))
        draw.line([(cx, cy), end], fill=(47, 127, 184, 255), width=2)
        for side in (-1, 1):
            mid = (cx + radius * 0.6 * math.cos(angle), cy + radius * 0.6 * math.sin(angle))
            tip = (mid[0] + radius * 0.34 * math.cos(angle + side * 0.9), mid[1] + radius * 0.34 * math.sin(angle + side * 0.9))
            draw.line([mid, tip], fill=(47, 127, 184, 255), width=2)


def plate():
    w, h = WIDTH * SCALE, HEIGHT * SCALE
    gradient = Image.new("RGBA", (w, h))
    paint = ImageDraw.Draw(gradient)
    top, bottom = (255, 251, 242), (214, 240, 255)
    for y in range(h):
        mix = y / (h - 1)
        paint.line([(0, y), (w, y)], fill=tuple(round(a + (b - a) * mix) for a, b in zip(top, bottom)) + (255,))
    mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, w - 1, h - 1], radius=4 * SCALE, fill=255)
    image = Image.composite(gradient, Image.new("RGBA", (w, h)), mask)
    edge = ImageDraw.Draw(image)
    # 文字の上下に余白が残るよう、縁は細くする
    edge.rounded_rectangle([0, 0, w - 1, h - 1], radius=4 * SCALE, outline=(31, 58, 95, 255), width=2)
    for cx in (9 * SCALE, w - 9 * SCALE):
        flake(edge, cx, h / 2, 4 * SCALE)
    return image


GAUGES = {
    "blue": ((86, 196, 255), (26, 128, 214)),
    "green": ((104, 222, 122), (35, 158, 78)),
    "yellow": ((255, 222, 84), (232, 164, 20)),
    "red": ((255, 112, 92), (214, 40, 40)),
}


def gauge():
    """バニラと同じ 182x5 の場所に、札と同じ紺の縁を持つ角丸ゲージを描く。"""
    out = PACK.parent / "minecraft" / "textures" / "gui" / "sprites" / "boss_bar"
    size = (182 * SCALE, 5 * SCALE)
    # 上の1段(SCALE px)は札の下端が重なるので空ける
    box = [0, SCALE, size[0] - 1, size[1] - 1]
    for name, (top, bottom) in GAUGES.items():
        back = Image.new("RGBA", size)
        ImageDraw.Draw(back).rounded_rectangle(box, radius=6, fill=(70, 84, 112, 255), outline=(31, 58, 95, 255), width=2)
        back.save(out / f"{name}_background.png")
        fill = Image.new("RGBA", size)
        paint = ImageDraw.Draw(fill)
        for y in range(SCALE + 2, size[1] - 2):
            mix = (y - SCALE - 2) / (size[1] - SCALE - 5)
            paint.line([(2, y), (size[0] - 3, y)], fill=tuple(round(a + (b - a) * mix) for a, b in zip(top, bottom)) + (255,))
        fill.save(out / f"{name}_progress.png")


def main():
    gauge()
    image = plate()
    out = PACK / "textures" / "ui" / "boss"
    out.mkdir(parents=True, exist_ok=True)
    providers = []
    for index in range(WIDTH // TILE):
        tile = image.crop((index * TILE * SCALE, 0, (index + 1) * TILE * SCALE, HEIGHT * SCALE))
        # 透明な右端でも文字の送り幅を一定にする。
        if tile.getchannel("A").getbbox()[2] != tile.width:
            tile.putpixel((tile.width - 1, 0), (255, 255, 255, 1))
        tile.save(out / f"plate_{index}.png")
        providers.append({"type": "bitmap", "file": f"winter:ui/boss/plate_{index}.png",
                          "height": HEIGHT, "ascent": ASCENT, "chars": [chr(0xE900 + index)]})
    (PACK / "font" / "ui_boss.json").write_text(json.dumps({"providers": providers}, indent=2) + "\n", encoding="utf-8")
    image.save(Path(__file__).resolve().parents[1] / "build" / "boss_plate_preview.png")
    print("ok")


if __name__ == "__main__":
    main()
