package jp.contest.winter.api

import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

/** 頭上の名前札とボスバーで共通の、体力の丸め方と表記。 */
object HealthText {
    private fun usable(value: Double) = if (value.isFinite()) value else 0.0

    /** 最大HPの整数表示。0 以下や不正な値は 1。 */
    fun max(maxHealth: Double): Int = ceil(usable(maxHealth)).toInt().coerceAtLeast(1)

    /** 現在HPの整数表示。切り上げるので、生きている間は 0 にならない。 */
    fun current(health: Double, maxHealth: Double): Int = ceil(usable(health)).toInt().coerceIn(0, max(maxHealth))

    /** 0.0〜1.0 の残量。 */
    fun ratio(health: Double, maxHealth: Double): Float {
        val max = usable(maxHealth)
        if (max <= 0.0) return 0f
        return (usable(health) / max).coerceIn(0.0, 1.0).toFloat()
    }

    fun number(value: Int): String = String.format(Locale.US, "%,d", value)

    /** 小数第1位まで。生きている間は 0.0% に、減っていれば 100.0% にしない。 */
    fun percent(health: Double, maxHealth: Double): String {
        val ratio = ratio(health, maxHealth)
        var tenths = (ratio * 1000f).roundToInt()
        if (ratio > 0f && tenths == 0) tenths = 1
        if (ratio < 1f && tenths >= 1000) tenths = 999
        return String.format(Locale.US, "%.1f%%", tenths / 10.0)
    }
}
