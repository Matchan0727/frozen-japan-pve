package jp.contest.winter.combat

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EnemyAnimationTimingTest {
    @Test
    fun `a one shot is protected for its real length`() {
        // mochi_recover は 1.4 秒。20tick の固定値では歩行に途中で上書きされていた
        assertEquals(28L, EnemyAnimationTiming.protectTicks(20L, 28L, 1.0f))
        assertEquals(20L, EnemyAnimationTiming.protectTicks(20L, 12L, 1.0f))
        assertEquals(20L, EnemyAnimationTiming.protectTicks(20L, null, 1.0f))
    }

    @Test
    fun `strike speed follows the clip in the model`() {
        // attack_double_slam (56tick) を 20tick の攻撃に合わせる
        assertEquals(2.8f, EnemyAnimationTiming.speedToFit(56L, 38L, 20L))
        assertEquals(1.9f, EnemyAnimationTiming.speedToFit(null, 38L, 20L))
    }

    @Test
    fun `the boulder appears when the hands let go`() {
        val quick = EnemyAnimationTiming.speedToFit(16L, 16L, CombatBalance.SNOW_ONI_QUICK_THROW_WINDUP_TICKS)
        assertEquals(CombatBalance.SNOW_ONI_QUICK_THROW_WINDUP_TICKS, EnemyAnimationTiming.releaseDelay(quick))
        assertEquals(10L, EnemyAnimationTiming.releaseDelay(EnemyAnimationTiming.WINDUP_THROW_SPEED))
    }

    @Test
    fun `one AI tick without a path does not switch walk to idle`() {
        assertTrue(EnemyAnimationTiming.IDLE_SETTLE_TICKS > CombatBalance.AI_TICK_INTERVAL)
    }
}
