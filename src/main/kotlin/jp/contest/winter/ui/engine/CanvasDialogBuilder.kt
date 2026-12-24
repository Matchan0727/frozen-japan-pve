package jp.contest.winter.ui.engine

import jp.contest.winter.ui.hud.HudLayout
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

internal data class Overlay(val row: Int, val x: Int, val text: String = "", val part: String? = null)

// 選択されたボタンを含む背景だけを差し替え、判定と固定ホバーの座標を保つ。
internal fun UiScreen.withSelection(action: String?): UiScreen {
    if (action == null) return this
    val slices = selectedSlices.getValue("${id}_$action")
    return copy(rows = rows.mapIndexed { y, row ->
        row.mapIndexed { x, code -> slices[y * row.size + x] ?: code }
    })
}

internal object CanvasDialogBuilder {
    private fun shift(px: Int) = Component.text(SpaceEncoder.encode(px)).font(Key.key("winter:ui_space"))
    private fun glyph(code: Int, font: String = "slices") =
        Component.text(code.toChar().toString()).font(Key.key("winter:ui_$font"))

    private fun preview(button: UiButton, index: Int): HoverEvent<HoverEvent.ShowItem> {
        // バニラの枠は幅ゼロでも描かれるため専用の透明スプライトを指定する。
        val name = Component.empty().shadowColor(ShadowColor.none())
            .append(glyph(requireNotNull(button.panel)).color(TextColor.color(ShaderTagColor.PANEL)))
            .append(shift(-121))
            .append(glyph(HIGHLIGHT).color(TextColor.color(ShaderTagColor.FRAME + index)))
            .append(shift(-50))
        return ItemStack.of(Material.PAPER).apply {
            setData(DataComponentTypes.ITEM_NAME, name)
            setData(DataComponentTypes.TOOLTIP_STYLE, NamespacedKey("winter", "canvas"))
        }.asHoverEvent()
    }

    fun canvas(screen: UiScreen, overlays: List<Overlay>, tips: Map<String, String>, shader: Boolean): Component {
        val tiles = screen.buttons.filter { it.panel != null }
        val hits = screen.buttons.associateWith { b ->
            val hover = if (shader && b.panel != null) preview(b, tiles.indexOf(b))
                else HoverEvent.showText(Component.text(tips[b.id] ?: b.label))
            glyph(b.glyph, "hitbox")
                .clickEvent(ClickEvent.runCommand("/winter ui click ${screen.id} ${b.id}"))
                .hoverEvent(hover)
        }
        val canvas = Component.text().shadowColor(ShadowColor.none()).color(TextColor.color(0xffffff))
        screen.rows.forEachIndexed { i, row ->
            if (i > 0) canvas.append(Component.newline())
            // bitmap の送り幅は実寸 + 1。帯同士の隙間を相殺する。
            row.forEach { canvas.append(glyph(it)).append(shift(-1)) }
            canvas.append(shift(-CANVAS_WIDTH))
            var cursor = 0
            for (field in overlays.filter { it.row == i }) {
                canvas.append(shift(field.x - cursor))
                if (field.part != null) {
                    cursor = field.x
                    for ((code, width) in hudParts.getValue(field.part)) {
                        canvas.append(glyph(code, "gauge")).append(shift(-1))
                        cursor += width
                    }
                    continue
                }
                cursor = field.x + HudLayout.appendText(canvas, field.text, 0xFBE9BB)
            }
            for ((b, hit) in hits) {
                // 26.3 の判定はグリフの実高を使う。先頭行だけに置く。
                if (i * 9 != b.y) continue
                canvas.append(shift(b.x - cursor)).append(hit)
                cursor = b.x + b.w
            }
            canvas.append(shift(CANVAS_WIDTH - cursor))
        }
        return canvas.build()
    }

    fun banner(title: String, vararg lines: String, gauge: String? = null): DialogBody {
        val screen = screens.getValue("custom")
        val fields = mutableListOf(Overlay(1, 14, title))
        lines.forEachIndexed { i, text -> fields += Overlay(4 + i * 2, 16, text) }
        if (gauge != null) fields += Overlay(4, 166, part = gauge)
        val rows = if (lines.isEmpty()) 3 else 4 + lines.size * 2
        return DialogBody.plainMessage(canvas(screen.copy(rows = screen.rows.take(rows)),
            fields, emptyMap(), false), 320)
    }

    fun build(screen: UiScreen, overlays: List<Overlay>, tips: Map<String, String>, shader: Boolean, title: String): Dialog {
        val close = ActionButton.builder(Component.text("閉じる")).width(100).build()
        return Dialog.create { builder ->
            builder.empty().base(
                DialogBase.builder(Component.text(title)).canCloseWithEscape(true).pause(false)
                    .afterAction(DialogBase.DialogAfterAction.CLOSE)
                    .body(listOf(DialogBody.plainMessage(canvas(screen, overlays, tips, shader), 320))).build()
            ).type(DialogType.multiAction(listOf(close)).columns(1).build())
        }
    }
}
