from io import BytesIO
from pathlib import Path
from PIL import Image
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parents[2]
WIDTH, HEIGHT = 300, 144


def render():
    with sync_playwright() as pw:
        browser = pw.chromium.launch(channel="chrome")
        page = browser.new_page(viewport=dict(width=WIDTH, height=HEIGHT), device_scale_factor=2)
        src = ROOT / "ui-src"
        for path in sorted(src.glob("hub_*.html")) + sorted(src.glob("dialogs/*.html")):
            page.goto(path.as_uri())
            page.evaluate("document.fonts.ready")
            assert page.evaluate("Array.from(document.images).every(i => i.naturalWidth > 0)")
            buttons = page.locator("[data-ui-action]").evaluate_all(r"""nodes => nodes.map(n => {
                const {x,y,width:w,height:h}=n.getBoundingClientRect()
                return {x,y,w,h,id:n.dataset.uiAction,hover:n.dataset.uiHover,label:n.innerText.trim().replace(/\s+/g,' ')}
            })""")
            background = Image.open(BytesIO(page.screenshot())).convert("RGBA")
            # ホバー用 article が重なる前に、選択中の各ボタンを撮影する。
            for btn in buttons:
                node = page.locator('[data-ui-action="'+btn["id"]+'"]')
                if node.get_attribute("aria-pressed") != "false":
                    continue
                node.evaluate("n => n.setAttribute('aria-pressed', 'true')")
                # 再描画時に別のアイコンや和紙ノイズが変わっても、選択範囲外に持ち込まない。
                crop = Image.open(BytesIO(node.screenshot())).convert("RGBA")
                assert crop.size == (2 * btn["w"], 2 * btn["h"])
                btn["selected"] = background.copy()
                btn["selected"].paste(crop, (2 * btn["x"], 2 * btn["y"]))
                node.evaluate("n => n.setAttribute('aria-pressed', 'false')")
            panels = {}
            for btn in buttons:
                if not btn.get("hover"):
                    continue
                page.locator('[data-ui-action="'+btn["id"]+'"]').evaluate(r"""n => {
                    document.querySelector('article')?.remove()
                    const a=document.querySelector('template').content.firstElementChild.cloneNode(true)
                    a.querySelector('img').src=n.querySelector('img').src
                    a.querySelector('b').textContent=n.innerText.trim().replace(/\s+/g,' ')
                    a.querySelector('strong').textContent=n.dataset.description
                    a.querySelector('small').textContent=n.dataset.cost || '選択して必要素材を確認'
                    document.body.append(a)
                }""")
                panels[btn["hover"]] = Image.open(BytesIO(page.locator("article").screenshot())).convert("RGBA")
            name = path.stem.removeprefix("hub_")
            yield name, background, buttons, panels
            if name == "result":
                page.evaluate("document.body.className='ice'")
                yield "defeat", Image.open(BytesIO(page.screenshot())).convert("RGBA"), buttons, panels
        browser.close()


def render_hud():
    with sync_playwright() as pw:
        browser = pw.chromium.launch(channel="chrome")
        page = browser.new_page(viewport=dict(width=320, height=360), device_scale_factor=2)
        url = (ROOT / "ui-src/hud/index.html").as_uri()
        page.set_viewport_size(dict(width=640, height=360))
        page.goto(url)
        page.screenshot(path=ROOT / "build/ui-preview/hud.png")
        page.goto(url + "?parts")
        page.evaluate("document.fonts.ready")
        assert page.evaluate("Array.from(document.images).every(i => i.naturalWidth > 0)")
        for node in page.locator("[data-part]").all():
            name = node.get_attribute("data-part")
            ascent = int(node.get_attribute("data-ascent") or 7)
            gauge = name in ("heat", "hp")
            for step in range(21 if gauge else 1):
                if gauge:
                    node.evaluate("(n, step) => n.style.setProperty('--fill', step * 5 + '%')", step)
                im = Image.open(BytesIO(node.screenshot(omit_background=True))).convert("RGBA")
                assert im.width % 2 == im.height % 2 == 0
                for x in range(0, im.width, 192):
                    part = im.crop((x, 0, min(im.width, x+192), im.height))
                    # 透明な右端でも bitmap の送り幅を固定する。
                    if part.getchannel("A").getbbox()[2] != part.width:
                        part.putpixel((part.width-1, 0), (255,255,255,1))
                    yield name + (f"_{step}" if gauge else ""), part, ascent
        browser.close()
