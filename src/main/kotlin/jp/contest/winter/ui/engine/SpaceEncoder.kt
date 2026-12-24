package jp.contest.winter.ui.engine

import kotlin.math.abs

object SpaceEncoder {
    // 符号付き二進表現。連続する 1 は上位桁への繰り上げで短縮する。
    fun encode(px: Int): String = buildString {
        var n = abs(px.toLong())
        fun digit(bit: Int, negative: Boolean) =
            (SPACE_START + bit + if (negative xor (px < 0)) 10 else 0).toChar()
        // クライアントは一文字ごとに折り返す。負の送りを先にまとめて
        // 途中の幅が始点・終点の大きい方を超えないようにする。
        val forward = StringBuilder()
        for (bit in 0..8) {
            if (n % 2L != 0L) {
                val carry = bit < 8 && n % 4L == 3L
                val ch = digit(bit, carry)
                if (ch.code >= SPACE_START + 10) append(ch) else forward.append(ch)
                if (carry) n++
            }
            n /= 2
        }
        repeat(n.toInt()) { append(digit(9, false)) }
        append(forward)
    }
}
