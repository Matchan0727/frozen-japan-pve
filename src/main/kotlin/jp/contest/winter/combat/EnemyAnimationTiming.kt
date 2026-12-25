package jp.contest.winter.combat

import kotlin.math.ceil

/** モデルのアニメーションの長さに合わせる計算。 */
object EnemyAnimationTiming {
    /** 雪玉投擲モーションで、手の中の雪玉が消える（手を離れる）時刻。等速再生の tick。 */
    const val SNOWBALL_RELEASE_TICKS = 16L

    /** 口を開けて構えた後の投擲の再生速度。 */
    const val WINDUP_THROW_SPEED = 1.6f

    /** 単発の動作を移動アニメーションで上書きさせない時間。指定値とモデルの実時間の長い方。 */
    fun protectTicks(requested: Long, clipTicks: Long?, speed: Float): Long =
        if (clipTicks == null) requested else maxOf(requested, ceil(clipTicks / speed - 0.001f).toLong())

    /** [targetTicks] で再生し終わる速度。長さが分からなければ [fallbackClipTicks] を使う。 */
    fun speedToFit(clipTicks: Long?, fallbackClipTicks: Long, targetTicks: Long): Float =
        ((clipTicks ?: fallbackClipTicks).toFloat() / targetTicks).coerceIn(0.5f, 4.0f)

    /** 投擲モーションを [speed] で再生したとき、雪玉が手を離れるまでの tick。 */
    fun releaseDelay(speed: Float): Long = ceil(SNOWBALL_RELEASE_TICKS / speed - 0.001f).toLong()

    /** 経路の探し直しで一瞬止まるだけなら歩き続ける。AI の2回ぶん続けて止まったら待機にする。 */
    const val IDLE_SETTLE_TICKS = CombatBalance.AI_TICK_INTERVAL * 2
}
