package jp.contest.winter.ui.hud

/**
 * 体温バーの色。`heat_*` の画像は無彩色なので、描画時にこの色を掛けて全体を1色に染める。
 * 段階の間を補間すると黄と水色の間に緑が出て虹色に戻るため、段階ごとに切り替える。
 */
internal object HeatGauge {
    private val bands = listOf(
        88 to 0xFF6B35,
        75 to 0xFF8C42,
        50 to 0xFFD166,
        25 to 0x4CC9F0,
        10 to 0x3A86FF
    )
    private const val COLDEST = 0x4361EE

    fun color(percent: Int): Int = bands.firstOrNull { percent >= it.first }?.second ?: COLDEST

    /** 部品名 `heat_0`～`heat_20` の色。ほかの部品は染めない。 */
    fun partColor(part: String): Int? =
        if (part.startsWith("heat_")) part.removePrefix("heat_").toIntOrNull()?.let { color(it * 5) } else null
}
