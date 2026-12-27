package jp.contest.winter.world

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class HearthHealRateLimiterTest {
    private val limit = HearthHealLimit(windowSeconds = 30, maxHpRatio = 0.25)

    @Test
    fun `30秒間に最大HPの25パーセントまで回復し、超過分は拒否する`() {
        val limiter = HearthHealRateLimiter()
        assertEquals(200.0, limiter.remaining(limit, 800.0, 0))
        limiter.record(150.0, 0)
        assertEquals(50.0, limiter.remaining(limit, 800.0, 1_000))
        limiter.record(50.0, 10_000)
        assertEquals(0.0, limiter.remaining(limit, 800.0, 10_000))
        assertEquals(20, limiter.retryAfterSeconds(limit, 800.0, 10_000))
        assertEquals(1, limiter.retryAfterSeconds(limit, 800.0, 29_500))
    }

    @Test
    fun `古い回復から順に枠が戻る`() {
        val limiter = HearthHealRateLimiter()
        limiter.record(150.0, 0)
        limiter.record(50.0, 10_000)
        assertEquals(0.0, limiter.remaining(limit, 800.0, 29_999))
        assertEquals(150.0, limiter.remaining(limit, 800.0, 30_000))
        assertEquals(0, limiter.retryAfterSeconds(limit, 800.0, 30_000))
        assertEquals(200.0, limiter.remaining(limit, 800.0, 40_000))
    }

    @Test
    fun `リセットするとすぐに満額の枠へ戻る`() {
        val limiter = HearthHealRateLimiter()
        limiter.record(200.0, 0)
        limiter.reset()
        assertEquals(200.0, limiter.remaining(limit, 800.0, 1))
    }

    @Test
    fun `回復していない納品は枠を使わず、端数だけの枠では素材を消費させない`() {
        val limiter = HearthHealRateLimiter()
        limiter.record(0.0, 0)
        assertEquals(200.0, limiter.remaining(limit, 800.0, 0))
        limiter.record(199.5, 0)
        assertEquals(0.0, limiter.remaining(limit, 800.0, 0))
        assertTrue(limiter.retryAfterSeconds(limit, 800.0, 0) > 0)
    }

    @Test
    fun `実数の上限があれば割合の上限と小さい方を使う`() {
        assertEquals(150.0, limit.copy(maxAmount = 150.0).capFor(1_000.0))
        assertEquals(125.0, limit.copy(maxAmount = 150.0).capFor(500.0))
    }

    @Test
    fun `上限到達の案内に残り秒数が入る`() {
        assertTrue(HearthHealStatus(0.0, 12).limited)
        assertFalse(HearthHealStatus(1.0, 0).limited)
        assertEquals("大囲炉裏の修復上限に達しています（あと 12秒 で再回復可能）", HearthHealStatus.limitedMessage(12))
    }
}
