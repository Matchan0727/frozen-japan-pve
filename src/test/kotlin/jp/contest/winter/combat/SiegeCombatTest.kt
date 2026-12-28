package jp.contest.winter.combat

import jp.contest.winter.api.AnchorPoint
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class SiegeCombatTest {
    @Test fun `雪鬼は五秒間目標を維持し離脱で即時解除、餅詰まりは二十四秒間無効`() {
        val pursuit = EnemyPursuit(100)
        val first = java.util.UUID.randomUUID()
        val next = java.util.UUID.randomUUID()
        assertTrue(pursuit.acquire(first, 0, 2.0, true))
        assertTrue(pursuit.retain(90, 27.0, false))
        assertFalse(pursuit.acquire(next, 99, 2.0, true, true))
        assertEquals(first, pursuit.target)
        assertTrue(pursuit.acquire(next, 100, 2.0, true, true))
        pursuit.clear()
        assertTrue(pursuit.acquire(first, 101, 1.0, true))
        val counter = OniCounter()
        counter.stuffed(100)
        assertFalse(counter.canStuff(579))
        assertTrue(counter.canStuff(580))
    }

    @Test fun `足踏みと経路失敗を検出し各個体の攻撃周期を守る`() {
        val origin = AnchorPoint(0.0, 64.0, 0.0)
        val first = Breach()
        assertFalse(first.blocked(0, origin, false))
        assertFalse(first.blocked(10, origin, false))
        assertTrue(first.blocked(20, origin.copy(x = 0.44), false))
        assertFalse(first.blocked(30, origin.copy(x = 0.45), false))
        assertTrue(first.blocked(30, origin, true))
        assertTrue(first.swing(30, true))
        assertFalse(first.swing(40, true))
        assertTrue(Breach().swing(40, true))
        assertTrue(first.swing(50, true))
    }

    @Test fun `反撃予兆と通常攻撃は連射でも消えず集中被弾と包囲は独立した発動条件`() {
        val counter = OniCounter()
        val clock = EnemyActionClock(true)
        clock.attack(EnemyStrike.SWEEP, 0)
        counter.damage(0, 0.079)
        assertNull(counter.tick(0, 1))
        counter.damage(2, 0.002)
        assertEquals(OniCounter.Event.WARN, counter.tick(2, 1))
        var hits = 0
        for (tick in 2L..15L) {
            repeat(4) { assertFalse(clock.beanImpact(tick)) }
            assertFalse(clock.impact(tick, false))
            clock.tick(tick) { hits++ }
            counter.damage(tick, 0.02)
            assertNull(counter.tick(tick, 8))
        }
        assertEquals(1, hits)
        assertEquals(OniCounter.Event.STRIKE, counter.tick(16, 0))
        assertNull(counter.tick(201, 8))
        assertEquals(OniCounter.Event.WARN, counter.tick(202, 2))
        assertEquals(OniCounter.Event.STRIKE, counter.tick(216, 8))
        counter.damage(322, 0.10)
        assertNull(counter.tick(402, 1))
    }

    @Test fun `攻城人数は補充を含めて四割に丸め多人数ダメージに上限を設ける`() {
        for (n in 10..40) assertTrue(SiegeCombat.attackers(n).toDouble() / n in 0.35..0.45)
        assertEquals(2, SiegeCombat.attackers(5))
        val bandit = EnemyProfile.BANDIT.defaults
        assertEquals(6.75, SiegeCombat.hearthDamage(bandit.hearthDamage, 3))
        assertEquals(8.775, SiegeCombat.hearthDamage(bandit.hearthDamage, 4), 1e-6)
        assertEquals(11.475, SiegeCombat.hearthDamage(bandit.hearthDamage, 8), 1e-6)
        assertEquals(12.15, SiegeCombat.hearthDamage(bandit.hearthDamage, 50), 1e-6)
        val boss = EnemyProfile.SNOW_ONI.defaults
        for ((n, hp) in mapOf(1 to 320.0, 4 to 1184.0, 8 to 2336.0)) {
            assertEquals(hp, boss.maxHp * boss.hpMultiplier(n - 1), 1e-6)
        }
        assertEquals(2336.0, 1024.0 * boss.healthScale(7, 1024.0), 1e-6)
        assertEquals(1.0, boss.healthScale(7, 2336.0))
        assertEquals(15.0, boss.attackDamage)
        assertEquals(0.90, boss.knockbackResistance)
        assertEquals(40.8, SiegeCombat.hearthDamage(boss.hearthDamage, 8), 1e-6)
    }
}
