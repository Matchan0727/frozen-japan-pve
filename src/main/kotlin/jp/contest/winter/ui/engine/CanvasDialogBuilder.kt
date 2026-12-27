package jp.contest.winter.ui.engine

import jp.contest.winter.ui.hud.HeatGauge
import jp.contest.winter.ui.hud.HudLayout
import jp.contest.winter.ui.dialog.DialogLayout
import io.papermc.paper.registry.data.dialog.action.DialogAction
import org.bukkit.entity.Player
import io.papermc.paper.datacomponent.DataComponentTypes
import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.body.DialogBody
import io.papermc.paper.registry.data.dialog.type.DialogType
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.event.HoverEvent
import net.kyori.adventure.text.format.ShadowColor
import net.kyori.adventure.text.format.TextColor
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.inventory.ItemStack

internal data class Overlay(val row: Int, val x: Int, val text: String = "", val part: String? = null,
                            val color: Int = 0x4A3423, val tile: Int? = null, val guideFont: Boolean = false)

private fun guideWidthInAtlas(char: Char): Int = guideNaturalAdvances[char] ?: guideNaturalAdvances.getValue('?')
private fun guidePixels(atlasWidth: Int): Int = (atlasWidth + GUIDE_FONT_SCALE / 2) / GUIDE_FONT_SCALE
internal fun guideTextWidth(text: String): Int = guidePixels(text.sumOf(::guideWidthInAtlas))

internal fun UiScreen.field(key: String, text: String, color: Int = 0x4A3423, guideFont: Boolean = false): Overlay {
    val slot = slots.getValue(key)
    val width = if (guideFont) ::guideTextWidth else HudLayout::estimateTextWidthPx
    var value = text
    while (width(value) > slot.maxWidth) value = value.dropLast(1)
    val free = slot.maxWidth - width(value)
    val offset = when (slot.align) {
        "right" -> free
        "center" -> free / 2
        else -> 0
    }
    return Overlay(slot.y / 9, slot.x + offset, value, color = color, guideFont = guideFont)
}

// 選択されたボタンを含む背景だけを差し替え、判定と固定ホバーの座標を保つ。
internal fun UiScreen.withSelection(action: String?): UiScreen {
    if (action == null) return this
    val slices = selectedSlices.getValue("${id}_$action")
    return copy(rows = rows.mapIndexed { y, row ->
        row.mapIndexed { x, code -> slices[y * row.size + x] ?: code }
    })
}

internal object CanvasDialogBuilder {
    private val guideFont = Key.key("winter:ui_guide")
    private fun shift(px: Int) = Component.text(SpaceEncoder.encode(px)).font(Key.key("winter:ui_space"))
    private fun glyph(code: Int, font: String = "slices") =
        Component.text(code.toChar().toString()).font(Key.key("winter:ui_$font"))

    // 本文の上端は標準で 67px。小さい画面では下の操作行を残す。
    fun topRows(rows: Int, guiHeight: Int): Int {
        val center = (guiHeight - 9 * rows - 134 + 9) / 18
        val limit = (guiHeight - 106) / 9 - rows
        return center.coerceIn(0, limit.coerceIn(0, 48))
    }

    private fun preview(button: UiButton, index: Int, topRows: Int): HoverEvent<HoverEvent.ShowItem> {
        // バニラの枠は幅ゼロでも描かれるため専用の透明スプライトを指定する。
        val frame = when {
            button.id.startsWith("pick_") -> ShaderTagColor.CRAFT_FRAME
            button.id.startsWith("select_") -> ShaderTagColor.ALLY_FRAME
            else -> ShaderTagColor.FRAME
        }
        val hub = frame != ShaderTagColor.FRAME
        val panel = requireNotNull(button.panel)
        val tag = if (hub) ShaderTagColor.HUB_PANEL else ShaderTagColor.PANEL
        // 緑成分で余白の行数を伝える。text.vsh と共通。
        fun color(code: Int) = TextColor.color(code - (topRows shl 8))
        val name = Component.text().shadowColor(ShadowColor.none())
        panel.forEachIndexed { part, code ->
            name.append(glyph(code).color(color(tag + part)))
                .append(shift(if (hub) -61 else -121))
        }
        name.append(glyph(if (hub) HUB_HIGHLIGHT else HIGHLIGHT).color(color(frame + index)))
            .append(shift(-button.w - 1))
        return ItemStack.of(Material.PAPER).apply {
            setData(DataComponentTypes.ITEM_NAME, name.build())
            setData(DataComponentTypes.TOOLTIP_STYLE, NamespacedKey("winter", "canvas"))
        }.asHoverEvent()
    }

    private val iconWidths = craftIcons.values.flatMap { listOf(it.large to 38, it.small to 22) }.toMap()
    fun tileWidth(code: Int): Int = iconWidths[code] ?: 36

    fun canvas(screen: UiScreen, overlays: List<Overlay>, tips: Map<String, String>, shader: Boolean, topRows: Int = 0,
               textHover: Set<String> = emptySet()): Component {
        val tiles = screen.buttons.filter { it.panel != null }
        val hits = screen.buttons.associateWith { b ->
            val hover = if (shader && b.panel != null && b.id !in textHover) preview(b, tiles.indexOf(b), topRows)
                else HoverEvent.showText(Component.text(tips[b.id] ?: b.label))
            glyph(b.glyph, "hitbox")
                .clickEvent(ClickEvent.runCommand("/winter ui click ${screen.id} ${b.id}"))
                .hoverEvent(hover)
        }
        val canvas = Component.text().shadowColor(ShadowColor.none()).color(TextColor.color(0xffffff))
        repeat(topRows) { canvas.append(Component.newline()) }
        screen.rows.forEachIndexed { i, row ->
            if (i > 0) canvas.append(Component.newline())
            // FocusableTextWidget は描画幅でもう一度高さを測る。
            // 左右 1px ずつ確保し、末尾グリフ直後の一時的な送りも 302px に収める。
            canvas.append(shift(1))
            // bitmap の送り幅は実寸 + 1。帯同士の隙間を相殺する。
            row.forEach { canvas.append(glyph(it)).append(shift(-1)) }
            canvas.append(shift(-CANVAS_WIDTH))
            var cursor = 0
            for (field in overlays.filter { it.row == i }) {
                canvas.append(shift(field.x - cursor))
                if (field.tile != null) {
                    // 複数行の高さを持つ絵。後の行の背景に隠れないよう、覆う範囲の最終行に置く。
                    canvas.append(glyph(field.tile, "tiles")).append(shift(-1))
                    cursor = field.x + tileWidth(field.tile)
                    continue
                }
                if (field.part != null) {
                    cursor = field.x
                    for ((code, width) in hudParts.getValue(field.part)) {
                        canvas.append(glyph(code, "gauge").colorIfAbsent(HeatGauge.partColor(field.part)?.let(TextColor::color)))
                            .append(shift(-1))
                        cursor += width
                    }
                    continue
                }
                val width = if (field.guideFont) {
                    val text = field.text.map { if (it in guideAdvances) it else '?' }.joinToString("")
                    val color = TextColor.color(field.color)
                    var runStart = 0
                    var atlasWidth = 0
                    var pixels = 0
                    for ((index, char) in text.withIndex()) {
                        atlasWidth += guideWidthInAtlas(char)
                        val next = guidePixels(atlasWidth)
                        val correction = next - pixels - guideAdvances.getValue(char)
                        pixels = next
                        // ビットマップ固有の送りをフォント本来の送りへ戻す。
                        // 文字ごとに丸めず、行頭からの位置を丸めて誤差を蓄積させない。
                        if (correction != 0) {
                            canvas.append(Component.text(text.substring(runStart, index + 1), color).font(guideFont))
                            canvas.append(shift(correction))
                            runStart = index + 1
                        }
                    }
                    if (runStart < text.length) {
                        canvas.append(Component.text(text.substring(runStart), color).font(guideFont))
                    }
                    pixels
                } else HudLayout.appendText(canvas, field.text, field.color)
                cursor = field.x + width
            }
            for ((b, hit) in hits) {
                // 26.3 の判定はグリフの実高を使う。先頭行だけに置く。
                if (i * 9 != b.y) continue
                canvas.append(shift(b.x - cursor)).append(hit)
                cursor = b.x + b.w
            }
            canvas.append(shift(CANVAS_WIDTH + 1 - cursor))
        }
        return canvas.build()
    }

    fun banner(title: String, vararg lines: String, gauge: String? = null): DialogBody =
        DialogBody.plainMessage(bannerComponent(title, *lines, gauge = gauge), 320)

    fun bannerComponent(title: String, vararg lines: String, gauge: String? = null): Component {
        val screen = screens.getValue("custom")
        val fields = mutableListOf(Overlay(1, 14, title))
        lines.forEachIndexed { i, text -> fields += Overlay(4 + i * 2, 16, text) }
        if (gauge != null) fields += Overlay(4, 166, part = gauge)
        val rows = if (lines.isEmpty()) 3 else 4 + lines.size * 2
        return canvas(screen.copy(rows = screen.rows.take(rows)), fields, emptyMap(), false)
    }

    fun build(screen: UiScreen, overlays: List<Overlay>, tips: Map<String, String>, shader: Boolean,
              title: String, guiHeight: Int = 480, keepOpen: Boolean = false,
              textHover: Set<String> = emptySet(),
              extraButtons: List<ActionButton> = emptyList()): Dialog {
        val close = ActionButton.builder(Component.text("閉じる")).width(100)
        if (keepOpen) {
            close.action(DialogAction.customClick({ _, audience ->
                (audience as? Player)?.closeDialog()
            }, DialogLayout.freshOptions()))
        }
        val buttons = extraButtons + close.build()
        val body = canvas(screen, overlays, tips, shader, topRows(screen.rows.size, guiHeight), textHover)
        return Dialog.create { builder ->
            builder.empty().base(
                DialogBase.builder(Component.text(title)).canCloseWithEscape(true).pause(false)
                    .afterAction(if (keepOpen) DialogBase.DialogAfterAction.NONE else DialogBase.DialogAfterAction.CLOSE)
                    .body(listOf(DialogBody.plainMessage(body, 320))).build()
            ).type(DialogType.multiAction(buttons).columns(buttons.size.coerceIn(1, 3)).build())
        }
    }
}
