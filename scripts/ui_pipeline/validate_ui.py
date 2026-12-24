import json
import re
from PIL import Image
from build_pack_and_kt import PACK, KT, PREVIEW, ROOT


def validate():
    seen = set()
    source = KT.read_text(encoding="utf-8")
    assert source.count("    UiScreen(") == 12
    assert source.count('UiButton("pick_') == 9
    slices = {}
    for name in ("hud", "space", "slices", "hitbox"):
        providers = json.loads((PACK / f"font/ui_{name}.json").read_text())["providers"]
        assert providers
        for p in providers:
            if name == "space":
                assert p["advances"] == {chr(0xe800+i): (1 if i<10 else -1)*2**(i%10)
                                         for i in range(20)}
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
                if filename.startswith("panel_") or filename == "highlight.png":
                    assert min(im.size) > 128
                    assert im.width * p["height"] == im.height * (49 if filename == "highlight.png" else 120)
                if name == "hitbox":
                    _, w, h = filename.removesuffix(".png").split("_")
                    assert (im.width+1, im.height) == (int(w), int(h))
                    assert p["height"] == im.height
                    assert alpha.getpixel((0,0)) == alpha.getpixel((-1,-1)) == 1
                    assert alpha.histogram()[1:] == [2]+[0]*254
    # 実際の差し替え表で画面を復元して、選択中の原本と全画素を比較する。
    variants = re.findall(r'"(craft_pick_\w+|lobby_\w+)" to mapOf\((.+?)\)', source)
    assert len(variants) == 13
    preview = ROOT / "build/ui-preview"
    for key, entries in variants:
        screen = key.split("_")[0]
        patch = {int(i): slices[int(c)] for i, c in re.findall(r"(\d+) to (\d+)", entries)}
        assert patch and all(0 <= i < 48 for i in patch)
        if not preview.is_dir():
            continue
        with Image.open(preview / (key + ".png")) as expected:
            for i in range(48):
                row, col = divmod(i, 3)
                path = patch.get(i, PACK / f"textures/ui/generated/{screen}_{row*9}_{col*100}.png")
                x, y = col * 200, row * 18
                with Image.open(path) as tile:
                    assert tile.tobytes() == expected.crop((x, y, x+200, y+18)).tobytes(), (key, i)
    for gauge in ("heat", "hp"):
        for i in range(21):
            assert f'"{gauge}_{i}" to listOf(' in source
    text = json.loads((PACK / "font/ui_text.json").read_text())["providers"]
    units = text[0]
    assert text[1] == {"type": "space", "advances": {" ": 4, "　": 9}}, "空白の幅を参照フォントより優先する"
    assert units["chars"] == ["℃"] and units["ascent"] == 7
    with Image.open(PACK / "textures/ui/generated/celsius.png") as unit:
        assert unit.size == (20, 16) and unit.getchannel("A").getbbox()[2] == 20
    gauges = json.loads((PACK / "font/ui_gauge.json").read_text())["providers"]
    assert len(gauges) == 63 and all(p["height"] == p["ascent"] == 4 for p in gauges)
    assert Image.open(PREVIEW).size == (600, 288)
    print(f"UI OK ({len(seen)} glyphs)")


if __name__ == "__main__":
    validate()
