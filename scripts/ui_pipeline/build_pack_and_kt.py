import argparse
import json
from PIL import Image, ImageDraw
from render_ui import ROOT, WIDTH, HEIGHT, render, render_hud
from gen_hitbox import hitbox

PACK = ROOT / "resourcepack/assets/winter"
OUT = PACK / "textures/ui/generated"
KT = ROOT / "src/main/kotlin/jp/contest/winter/ui/engine/UiScreensGenerated.kt"
PREVIEW = ROOT / "docs/ui-mockups/pipeline_debug_preview.png"


def build():
    OUT.mkdir(parents=True, exist_ok=True)
    KT.parent.mkdir(parents=True, exist_ok=True)
    fonts = {"hud": [], "slices": [], "hitbox": [], "space": [{"type": "space", "advances": {
        chr(0xe800 + i + offset): sign * (1 << i)
        for sign, offset in [(1, 0), (-1, 10)] for i in range(10)
    }}]}
    ids = iter(range(0xe900, 0xf800))
    glyphs = {}

    def bitmap(name, image, height, kind="slices", ascent=7):
        if name not in glyphs:
            code = next(ids)
            assert max(image.size) <= 256
            image.save(OUT / (name + ".png"))
            fonts[kind].append(dict(type="bitmap", file="winter:ui/generated/"+name+".png",
                                    height=height, ascent=ascent, chars=[chr(code)]))
            glyphs[name] = code
        return glyphs[name]

    lines = ["""// 自動生成。編集は ui-src と scripts/ui_pipeline で行う。
package jp.contest.winter.ui.engine

internal data class UiButton(
    val id: String, val label: String, val x: Int, val y: Int, val w: Int, val h: Int,
    val glyph: Int, val hover: String? = null, val panel: Int? = null
)
internal data class UiScreen(val id: String, val rows: List<List<Int>>, val buttons: List<UiButton>)
internal const val SPACE_START = 0xe800
internal const val CANVAS_WIDTH = 300
internal val screens = listOf("""]
    selections = {}
    for screen, bg, buttons, panels in render():
        preview_dir = ROOT / "build/ui-preview"
        preview_dir.mkdir(parents=True, exist_ok=True)
        bg.save(preview_dir / (screen + ".png"))
        lines.append(f'    UiScreen("{screen}", listOf(')
        for y in range(0, HEIGHT, 9):
            row = []
            for x in range(0, WIDTH, 100):
                strip = bg.crop((2*x, 2*y, 2*x+200, 2*y+18))
                row.append(bitmap(f"{screen}_{y}_{x}", strip, 9))
            lines.append("        listOf("+", ".join(map(str, row))+"),")
        lines.append("    ), listOf(")
        for b in buttons:
            x, y, w, h = (b[k] for k in "xywh")
            assert x >= 0 and y >= 0 and x+w <= WIDTH and y+h <= HEIGHT
            if b.get("hover"):
                i = list(panels).index(b["hover"])
                assert (x,y,w,h) == (138+52*(i%3), 27+27*(i//3), 49, 27), "text.vsh の座標も更新してください"
            assert all(isinstance(n, int) for n in (x,y,w,h)) and y % 9 == h % 9 == 0, b
            # activeRight は bitmap 幅 + 1。ファイル名は DOM の判定寸法。
            glyph = bitmap(f"hit_{w}_{h}", hitbox(w - 1, h), h, "hitbox")
            if "selected" in b:
                key = screen + "_" + b["id"]
                pressed = b["selected"]
                pressed.save(preview_dir / (key + ".png"))
                selections[key] = {}
                for sy in range(y, y+h, 9):
                    for sx in range(x//100*100, x+w, 100):
                        box = (2*sx, 2*sy, 2*sx+200, 2*sy+18)
                        tile = pressed.crop(box)
                        if tile.tobytes() != bg.crop(box).tobytes():
                            selections[key][sy//9*3 + sx//100] = tile
                assert selections[key], key
            extra = ""
            if key := b.get("hover"):
                assert panels[key].size == (240, 180)
                extra = f', "{key}", {bitmap("panel_"+key, panels[key], 90)}'
            lines.append(f'        UiButton("{b["id"]}", "{b["label"]}", {x}, {y}, {w}, {h}, {glyph}{extra}),')
        lines.append("    )),")
        if screen == "craft":
            preview = Image.new("RGBA", bg.size)
            for y in range(0, HEIGHT, 9):
                for x in range(0, WIDTH, 100):
                    preview.paste(Image.open(OUT / f"craft_{y}_{x}.png"), (2*x, 2*y))
            preview.paste(panels["mochi_launcher"], (18, 54))
            draw = ImageDraw.Draw(preview, "RGBA")
            for y in range(0, HEIGHT*2, 18):
                draw.line((0, y, WIDTH*2, y), "#7199b0")
            for b in buttons:
                x, y, w, h = (2*b[k] for k in "xywh")
                draw.rectangle((x, y, x+w-1, y+h-1), outline="#52f4cb")
            preview.save(PREVIEW)
    lines.append(").associateBy { it.id }")
    # 両辺を 256px アトラスの半分より大きくし、UV から四隅を識別する。
    frame = Image.new("RGBA", (245, 135))
    ImageDraw.Draw(frame).rounded_rectangle((0, 0, 244, 134), 15, outline="#ffe084", width=7)
    lines.append(f'internal const val HIGHLIGHT = {bitmap("highlight", frame, 27)}')
    parts = {}
    for name, image, ascent in render_hud():
        if name == "celsius":
            image.save(OUT / "celsius.png")
            fonts["text"] = [
                dict(type="bitmap", file="winter:ui/generated/celsius.png", height=8, ascent=7, chars=["℃"]),
                # ascii.png の空セル（送り 1px）より先に空白幅を確定する。
                dict(type="space", advances={" ": 4, "　": 9}),
                dict(type="reference", id="minecraft:include/default"),
                dict(type="reference", id="minecraft:default"),
            ]
            continue
        strips = parts.setdefault(name, [])
        code = bitmap(f"hud_{name}_{len(strips)}", image, image.height//2, "hud", ascent)
        if name.startswith(("heat_", "hp_")):
            # 次行の背景に隠れないよう Dialog では同じ行の上から 3px に描く。
            fonts.setdefault("gauge", []).append(dict(fonts["hud"][-1], ascent=4))
        strips.append(f"{code} to {image.width//2}")
    lines.append("internal val hudParts = mapOf(")
    for name, strips in parts.items():
        lines.append(f'    "{name}" to listOf({", ".join(strips)}),')
    lines.append(")")
    # 通常の背景と異なる帯だけを追加。既存のグリフ番号を維持する。
    lines.append("internal val selectedSlices = mapOf(")
    for key, tiles in selections.items():
        pairs = [f'{i} to {bitmap(f"selected_{key}_{i}", tile, 9)}' for i, tile in tiles.items()]
        lines.append(f'    "{key}" to mapOf({", ".join(pairs)}),')
    lines.append(")")
    KT.write_text("\n".join(lines)+"\n", encoding="utf-8")
    for name, providers in fonts.items():
        (PACK / f"font/ui_{name}.json").write_text(json.dumps(dict(providers=providers), indent=2)+"\n")
    # HUD 専用に使う白いバニラバーの帯だけを消す。
    boss = ROOT / "resourcepack/assets/minecraft/textures/gui/sprites/boss_bar"
    boss.mkdir(parents=True, exist_ok=True)
    for suffix in ("background", "progress"):
        Image.new("RGBA", (182, 5)).save(boss / f"white_{suffix}.png")
    tooltip = PACK / "textures/gui/sprites/tooltip"
    tooltip.mkdir(parents=True, exist_ok=True)
    for suffix in ("background", "frame"):
        Image.new("RGBA", (16, 16)).save(tooltip / f"canvas_{suffix}.png")


if __name__ == "__main__":
    argparse.ArgumentParser(description="統合メニューを生成").parse_args()
    build()
    from validate_ui import validate
    validate()
