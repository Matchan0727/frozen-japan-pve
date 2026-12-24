package com.example.ui

import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.ShadowColor
import net.kyori.adventure.text.format.TextColor
import kotlin.math.abs

object NegativeSpace {
    private val POWERS = intArrayOf(256, 128, 64, 32, 16, 8, 4, 2, 1)
    private const val NEG_BASE = 0xF800 // bit index: 1->0, 2->1, ..., 256->8
    private const val POS_BASE = 0xF820

    /**
     * 指定ピクセル数だけ水平移動するスペース Component を生成する。
     * 負の値で左戻り、正の値で右送り。
     */
    fun shift(px: Int, fontKey: Key): Component {
        if (px == 0) return Component.empty()
        val base = if (px < 0) NEG_BASE else POS_BASE
        var remaining = abs(px)
        val sb = StringBuilder()

        for (i in POWERS.indices) {
            val p = POWERS[i]
            val bitIndex = (POWERS.size - 1) - i
            while (remaining >= p) {
                sb.append((base + bitIndex).toChar())
                remaining -= p
            }
        }
        return Component.text(sb.toString()).font(fontKey)
    }
}

/**
 * バニラ通常フォント（ASCII + 全角日本語）の簡易ピクセル幅計算。
 * 厳密に揃えたい数字・見出しは BIG_FONT 等のカスタムグリフを使う。
 */
object VanillaTextWidth {
    private val NARROW_CHARS = mapOf(
        '!' to 2, '.' to 2, ',' to 2, ':' to 2, ';' to 2, '|' to 2, '\'' to 2, 'i' to 2,
        'l' to 3, '`' to 3,
        ' ' to 4, 't' to 4, 'I' to 4, '[' to 4, ']' to 4, '(' to 4, ')' to 4, '{' to 4, '}' to 4,
        'f' to 5, 'k' to 5, '<' to 5, '>' to 5
    )

    fun measure(text: String, bold: Boolean = false): Int {
        var total = 0
        for (ch in text) {
            val base = when {
                ch.code <= 0x7F -> NARROW_CHARS[ch] ?: 6
                // 全角文字（日本語ひらがな・カタカナ・漢字・全角記号）は基本 9px（8px + 1px間隔）
                else -> 9
            }
            total += if (bold) base + 1 else base
        }
        return total
    }
}

/**
 * DialogBody.plainMessage 向けに「固定幅の1行」を絶対X座標指定で合成するビルダー。
 * 行末で必ず canvasWidthPx までパディングするため、Dialogの中央揃えでも左右ズレしない。
 */
class DialogCanvasBuilder(
    private val canvasWidthPx: Int,
    private val uiFontKey: Key,
) {
    private val lines = mutableListOf<Component>()

    fun row(block: RowScope.() -> Unit) {
        val scope = RowScope(canvasWidthPx, uiFontKey)
        scope.block()
        lines += scope.build()
    }

    /** 空行（パネル高さ合わせ用） */
    fun spacerRow() {
        row { /* パディングのみで固定幅の空行を生成 */ }
    }

    /** 複数行を改行で結合して1つの Component にする（DialogBody.plainMessage 1個で描画可能） */
    fun buildJoined(): Component {
        val builder = Component.text()
        lines.forEachIndexed { idx, line ->
            if (idx > 0) builder.append(Component.newline())
            builder.append(line)
        }
        return builder.build()
    }

    /** 行ごとに独立した Component リストとして取得 */
    fun buildLines(): List<Component> = lines.toList()

    class RowScope(
        private val canvasWidthPx: Int,
        private val uiFontKey: Key,
    ) {
        private val builder: TextComponent.Builder = Component.text()
        private var cursorPx: Int = 0

        private fun moveTo(targetX: Int) {
            val delta = targetX - cursorPx
            if (delta != 0) {
                builder.append(NegativeSpace.shift(delta, uiFontKey))
                cursorPx = targetX
            }
        }

        /** カスタム画像グリフ（パネルタイル・ゲージ・アイコン）を絶対X座標に配置 */
        fun drawGlyph(xPx: Int, char: String, advancePx: Int) {
            moveTo(xPx)
            builder.append(
                Component.text(char)
                    .font(uiFontKey)
                    .color(NamedTextColor.WHITE)
                    .shadowColor(ShadowColor.none())
            )
            cursorPx += advancePx
        }

        /** 特大数字フォント（BIG_FONT）で文字列を絶対X座標に描画 */
        fun drawBigText(
            xPx: Int,
            text: String,
            glyphMap: Map<Char, Pair<String, Int>>, // char -> (puaChar, advancePx)
            color: TextColor = NamedTextColor.WHITE,
        ) {
            moveTo(xPx)
            for (ch in text) {
                val entry = glyphMap[ch] ?: continue
                builder.append(
                    Component.text(entry.first)
                        .font(uiFontKey)
                        .color(color)
                        .shadowColor(ShadowColor.none())
                )
                cursorPx += entry.second
            }
        }

        /** 通常フォントのテキストを絶対X座標に描画 */
        fun drawText(
            xPx: Int,
            text: String,
            color: TextColor = NamedTextColor.WHITE,
            shadow: Boolean = true,
            bold: Boolean = false,
        ) {
            moveTo(xPx)
            var comp = Component.text(text, color)
                .font(Key.key("minecraft", "default"))
            if (!shadow) {
                comp = comp.shadowColor(ShadowColor.none())
            }
            if (bold) {
                comp = comp.decorate(net.kyori.adventure.text.format.TextDecoration.BOLD)
            }
            builder.append(comp)
            cursorPx += VanillaTextWidth.measure(text, bold)
        }

        /** 右揃えで通常テキストを配置（rightEdgePx が文字の右端になる） */
        fun drawTextRight(
            rightEdgePx: Int,
            text: String,
            color: TextColor = NamedTextColor.WHITE,
            shadow: Boolean = true,
            bold: Boolean = false,
        ) {
            val w = VanillaTextWidth.measure(text, bold)
            drawText(rightEdgePx - w, text, color, shadow, bold)
        }

        internal fun build(): Component {
            // 全行の総幅を canvasWidthPx に正規化
            val pad = canvasWidthPx - cursorPx
            if (pad != 0) {
                builder.append(NegativeSpace.shift(pad, uiFontKey))
            }
            return builder.build()
        }
    }
}