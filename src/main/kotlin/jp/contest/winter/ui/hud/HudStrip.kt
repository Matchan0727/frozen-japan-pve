package jp.contest.winter.ui.hud

import jp.contest.winter.ui.engine.SpaceEncoder
import jp.contest.winter.ui.engine.hudParts
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.ShadowColor
import net.kyori.adventure.text.format.TextColor

/** HTML の論理ピクセルで背景とゲーム値を合成する。 */
internal class HudStrip(
    background: String,
    private val partFont: Key = Key.key("winter:ui_hud"),
    private val textFont: Key = HudLayout.textFont
) {
    private val line = Component.text().shadowColor(ShadowColor.none())
    private var cursor = 0
    private val width = hudParts.getValue(background).sumOf { it.second }

    init { part(0, background) }

    private fun move(x: Int) {
        if (x != cursor) line.append(Component.text(SpaceEncoder.encode(x - cursor)).font(Key.key("winter:ui_space")))
        cursor = x
    }

    /** [tint] は無彩色の画像を染める色。省略時は画像の色をそのまま使う。 */
    fun part(x: Int, name: String, tint: Int? = null) = apply {
        move(x)
        for ((code, size) in hudParts.getValue(name)) {
            line.append(Component.text(code.toChar().toString(), tint?.let(TextColor::color)).font(partFont))
            cursor += size + 1
            move(cursor - 1)
        }
    }

    fun text(x: Int, value: String, color: Int = 0x4a3423, font: Key = textFont) = apply {
        move(x)
        cursor += HudLayout.appendText(line, value, color, font)
    }

    fun build(): Component {
        move(width)
        return line.build()
    }
}
