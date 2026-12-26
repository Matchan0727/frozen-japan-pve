import json
import re
from PIL import Image
from build_pack_and_kt import PACK, KT, PREVIEW, ROOT, strip_at, SCALE, TILE, COLUMNS
from actionbar import ACTIONBAR_PREVIEW, ACTIONBAR_Y_SHIFT, TEXT_GROUPS, uses_actionbar


def validate():
    seen = set()
    source = KT.read_text(encoding="utf-8")
    assert source.count("    UiScreen(") == 12
    assert source.count('UiButton("pick_') == 9
    assert source.count('UiButton("select_') == 2
    for path in PACK.glob("font/ui_*.json"):
        json.loads(path.read_text(encoding="utf-8"))
    slices = {}
    for name in ("hud", "space", "slices", "hitbox"):
        providers = json.loads((PACK / f"font/ui_{name}.json").read_text())["providers"]
        assert providers
        for p in providers:
            if name == "space":
                assert p["advances"] == {chr(0xe800+i): (1 if i<10 else -1)*2**(i%10)
                                         for i in range(20)}
                assert not seen.intersection(map(ord,p["advances"]))
                seen.update(map(ord, p["advances"]))
                continue
            code = ord(p["chars"][0])
            assert code not in seen and str(code) in source
            seen.add(code)
            if name == "slices":
                slices[code] = PACK / "textures" / p["file"].split(":")[1]
            with Image.open(PACK / "textures" / p["file"].split(":")[1]) as im:
                assert max(im.size) <= 256 and p["ascent"] <= p["height"] <= 256
                alpha = im.getchannel("A")
                assert alpha.getbbox()[2] == im.width
                assert name == "hud" or p["ascent"] == 7
                filename = p["file"].split("/")[-1]
                if filename.startswith("panel_") or filename.endswith("highlight.png"):
                    assert min(im.size) > 128
                    assert im.width * p["height"] == im.height * ({"highlight.png":49,"hub_highlight.png":36}.get(filename,60 if p["height"] == 72 else 120))
                if name == "hitbox":
                    _, w, h = filename.removesuffix(".png").split("_")
                    assert (im.width+1, im.height) == (int(w), int(h))
                    assert p["height"] == im.height
                    assert alpha.getpixel((0,0)) == alpha.getpixel((-1,-1)) == 1
                    assert alpha.histogram()[1:] == [2]+[0]*254
    # 実際の差し替え表で画面を復元して、選択中の原本と全画素を比較する。
    variants = re.findall(r'"(craft_pick_\w+|ally_select_\w+|lobby_\w+)" to mapOf\((.+?)\)', source)
    assert len(variants) == 15
    preview = ROOT / "build/ui-preview"
    for key, entries in variants:
        screen = key.split("_")[0]
        patch = {int(i): slices[int(c)] for i, c in re.findall(r"(\d+) to (\d+)", entries)}
        length = COLUMNS * (16 if screen == "lobby" else 21)
        assert patch and all(0 <= i < length for i in patch)
        if not preview.is_dir():
            continue
        with Image.open(preview / (key + ".png")) as expected:
            for i in range(length):
                row, col = divmod(i, COLUMNS)
                path = patch.get(i, PACK / f"textures/ui/generated/{screen}_{row*9}_{col*TILE}.png")
                with Image.open(path) as tile:
                    original = strip_at(expected, col*TILE, row*9)
                    assert tile.tobytes() == original.tobytes(), (key,i)
    # 固定表示した詳細の上下左右とタイル枠を画素単位で検査する。
    if preview.is_dir():
        generated = PACK / "textures/ui/generated"
        with Image.open(generated / "hub_highlight.png") as frame:
            assert frame.getchannel("A").getbbox() == (0,5,180,175)
            assert frame.getpixel((90,90))[3] == 0
        for key, _ in variants:
            if key.startswith("lobby_"):
                continue
            item = key.split("_", 2)[2]
            panel = Image.new("RGBA", (360,432))
            for i in range(4):
                with Image.open(generated / f"panel_{item}_{i}.png") as part:
                    assert part.size == (180,216)
                    panel.paste(part, (180*(i%2),216*(i//2)))
            assert panel.getchannel("A").getextrema() == (255,255)
            with Image.open(preview / (key + ".png")) as selected:
                # 条件欄だけは選択時にサーバーの動的テキストを使用。
                assert selected.crop((69,108,429,420)).tobytes() == panel.crop((0,0,360,312)).tobytes(), item
    with Image.open(ROOT / "docs/ui-mockups/phase2_hud_preview.png") as hud:
        assert hud.size == (640*SCALE, 360*SCALE)
    for zone in ("base_town", "mountain", "bridge_river", "city", "field"):
        for prefix in ("zone_", "side_zone_"):
            assert f'"{prefix}{zone}" to listOf(' in source
    for gauge in ("heat", "hp", "repair", "thaw"):
        for i in range(21):
            assert f'"{gauge}_{i}" to listOf(' in source
    text = json.loads((PACK / "font/ui_text.json").read_text())["providers"]
    units = text[0]
    assert text[1] == {"type": "space", "advances": {" ": 4, "　": 9}}, "空白の幅を参照フォントより優先する"
    assert units["chars"] == ["℃"] and units["ascent"] == 7
    with Image.open(PACK / "textures/ui/generated/celsius.png") as unit:
        assert unit.size == (10*SCALE, 8*SCALE) and unit.getchannel("A").getbbox()[2] == 10*SCALE
    gauges = json.loads((PACK / "font/ui_gauge.json").read_text())["providers"]
    assert len(gauges) == 105 and all(p["height"] == p["ascent"] == 4 for p in gauges)
    hud = json.loads((PACK / "font/ui_hud.json").read_text())["providers"]
    expected = {}
    for p in hud:
        name = p["file"].split("/")[-1].removeprefix("hud_").removesuffix(".png").rsplit("_", 1)[0]
        if uses_actionbar(name):
            expected[p["chars"][0]] = p
    actionbar = json.loads((PACK / "font/ui_actionbar.json").read_text())["providers"]
    actual = set()
    for p in actionbar:
        chars, = p["chars"]
        assert not actual.intersection(chars)
        actual.update(chars)
        original = expected.get(chars)
        base_ascent = original["ascent"] if original else 7
        base_height = original["height"] if original else 8
        assert p["ascent"] == base_ascent + ACTIONBAR_Y_SHIFT
        assert p["height"] == max(base_height, p["ascent"])
        with Image.open(PACK / "textures" / p["file"].split(":")[1]) as im:
            assert im.height == p["height"] * SCALE and max(im.size) <= 256
            assert im.getchannel("A").getbbox()[3] <= base_height * SCALE
            if original:
                with Image.open(PACK / "textures" / original["file"].split(":")[1]) as before:
                    assert im.width == before.width
                    assert im.crop((0, 0, before.width, before.height)).tobytes() == before.tobytes()
            else:
                advance = dict((text, width) for width, text in TEXT_GROUPS)[chars]
                cell = (advance - 1) * SCALE
                assert im.width == cell * len(chars)
                for x in range(0, im.width, cell):
                    assert im.getchannel("A").crop((x, 0, x+cell, im.height)).getbbox()[2] == cell
    assert actual == expected.keys() | set("".join(text for _, text in TEXT_GROUPS))
    with Image.open(ACTIONBAR_PREVIEW) as preview:
        assert preview.size == (704*SCALE, 138*SCALE)
    assert Image.open(PREVIEW).size == (300*SCALE, 189*SCALE)
    print(f"UI OK ({len(seen)} glyphs)")


if __name__ == "__main__":
    validate()
