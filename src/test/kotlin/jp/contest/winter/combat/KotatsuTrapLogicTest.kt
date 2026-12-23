package jp.contest.winter.combat

import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.EnemyType
import jp.contest.winter.api.ItemId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

class KotatsuTrapLogicTest {

    private fun newTrap(
        remainingTicks: Long = KotatsuTrapBalance.TRAP_LIFETIME_TICKS,
        durability: Int = KotatsuTrapBalance.MAX_TOTAL_CAPTURES
    ): KotatsuTrapState = KotatsuTrapState(
        trapId = "test_kotatsu",
        anchor = AnchorPoint(0.5, 64.0, 0.5),
        remainingTicks = remainingTicks,
        remainingDurability = durability
    )

    @Test
    fun `placement limit enforces maximum of 3 active traps per team`() {
        assertTrue(KotatsuTrapLogic.canPlaceTrap(0))
        assertTrue(KotatsuTrapLogic.canPlaceTrap(1))
        assertTrue(KotatsuTrapLogic.canPlaceTrap(2))
        assertFalse(KotatsuTrapLogic.canPlaceTrap(3))
        assertFalse(KotatsuTrapLogic.canPlaceTrap(5))
    }

    @Test
    fun `concurrent sleeping cap allows up to 3 enemies and frees slot when woken`() {
        val trap = newTrap()
        val e1 = UUID.randomUUID()
        val e2 = UUID.randomUUID()
        val e3 = UUID.randomUUID()
        val e4 = UUID.randomUUID()

        assertTrue(KotatsuTrapLogic.tryCaptureToSleep(trap, e1, EnemyType.BANDIT, 1.5))
        assertTrue(KotatsuTrapLogic.tryCaptureToSleep(trap, e2, EnemyType.ONI_MINION, 2.0))
        assertTrue(KotatsuTrapLogic.tryCaptureToSleep(trap, e3, EnemyType.BANDIT, 2.2))
        assertEquals(3, trap.sleepingEnemies.size)
        assertEquals(2, trap.remainingDurability)

        // 4体目は同時寝落ち枠の上限で拒否
        assertFalse(KotatsuTrapLogic.canAttract(trap, e4, EnemyType.BANDIT, 1.0))
        assertFalse(KotatsuTrapLogic.tryCaptureToSleep(trap, e4, EnemyType.BANDIT, 1.0))

        // 1体起床すると空き枠ができ、4体目が寝落ち可能
        assertTrue(KotatsuTrapLogic.wakeEnemy(trap, e1, applyCooldown = true))
        assertEquals(2, trap.sleepingEnemies.size)
        assertTrue(KotatsuTrapLogic.tryCaptureToSleep(trap, e4, EnemyType.BANDIT, 1.2))
        assertEquals(3, trap.sleepingEnemies.size)
        assertEquals(1, trap.remainingDurability)
    }

    @Test
    fun `durability exhaustion and lifetime timeout expire trap cleanly`() {
        val trap = newTrap(durability = 2)
        val e1 = UUID.randomUUID()
        val e2 = UUID.randomUUID()
        val e3 = UUID.randomUUID()

        assertTrue(KotatsuTrapLogic.tryCaptureToSleep(trap, e1, EnemyType.BANDIT, 1.0))
        assertTrue(KotatsuTrapLogic.tryCaptureToSleep(trap, e2, EnemyType.BANDIT, 1.0))
        assertEquals(0, trap.remainingDurability)
        assertFalse(KotatsuTrapLogic.canAttract(trap, e3, EnemyType.BANDIT, 1.0))

        // まだ寝落ち中の敵がいる間は消滅しない
        val midResult = KotatsuTrapLogic.tickTrap(trap, 100L)
        assertFalse(midResult.expired)
        assertTrue(midResult.wokeEnemyIds.isEmpty())

        // 寝落ち時間が満了して全員起きると、耐久0のため消滅する
        val finishResult = KotatsuTrapLogic.tickTrap(trap, 100L)
        assertTrue(finishResult.expired)
        assertEquals(setOf(e1, e2), finishResult.wokeEnemyIds.toSet())

        // 寿命切れ（60秒経過）でも寝落ち中の敵を起こして消滅する
        val timedTrap = newTrap(remainingTicks = 20L, durability = 5)
        val e4 = UUID.randomUUID()
        assertTrue(KotatsuTrapLogic.tryCaptureToSleep(timedTrap, e4, EnemyType.ONI_MINION, 0.8))
        val timeoutResult = KotatsuTrapLogic.tickTrap(timedTrap, 20L)
        assertTrue(timeoutResult.expired)
        assertEquals(listOf(e4), timeoutResult.wokeEnemyIds)
    }

    @Test
    fun `damage wake threshold and reattract cooldown work properly`() {
        val trap = newTrap()
        val enemyId = UUID.randomUUID()

        assertFalse(KotatsuTrapLogic.shouldWakeOnDamage(1.9))
        assertFalse(KotatsuTrapLogic.shouldWakeOnDamage(Double.NaN))
        assertTrue(KotatsuTrapLogic.shouldWakeOnDamage(2.0))
        assertTrue(KotatsuTrapLogic.shouldWakeOnDamage(8.0))

        assertTrue(KotatsuTrapLogic.tryCaptureToSleep(trap, enemyId, EnemyType.BANDIT, 1.0))
        assertTrue(KotatsuTrapLogic.wakeEnemy(trap, enemyId, applyCooldown = true))

        // クールダウン中は再誘引されない
        assertFalse(KotatsuTrapLogic.canAttract(trap, enemyId, EnemyType.BANDIT, 1.0))

        // クールダウン経過後は再誘引可能
        KotatsuTrapLogic.tickTrap(trap, KotatsuTrapBalance.REATTRACT_COOLDOWN_TICKS)
        assertTrue(KotatsuTrapLogic.canAttract(trap, enemyId, EnemyType.BANDIT, 1.0))
    }

    @Test
    fun `snow oni is immune to attraction and triggers smash within range`() {
        val trap = newTrap()
        val oniId = UUID.randomUUID()

        assertFalse(KotatsuTrapLogic.isAttractableEnemy(EnemyType.SNOW_ONI))
        assertTrue(KotatsuTrapLogic.isAttractableEnemy(EnemyType.BANDIT))
        assertTrue(KotatsuTrapLogic.isAttractableEnemy(EnemyType.ONI_MINION))

        assertFalse(KotatsuTrapLogic.canAttract(trap, oniId, EnemyType.SNOW_ONI, 1.0))
        assertFalse(KotatsuTrapLogic.tryCaptureToSleep(trap, oniId, EnemyType.SNOW_ONI, 0.5))

        assertTrue(KotatsuTrapLogic.isSnowOniSmashRange(EnemyType.SNOW_ONI, 3.2))
        assertFalse(KotatsuTrapLogic.isSnowOniSmashRange(EnemyType.SNOW_ONI, 3.3))
        assertFalse(KotatsuTrapLogic.isSnowOniSmashRange(EnemyType.BANDIT, 1.0))
        assertFalse(KotatsuTrapLogic.isSnowOniSmashRange(EnemyType.SNOW_ONI, Double.NaN))
    }

    @Test
    fun `warmth bonus decays with distance and item id resolves by key`() {
        assertEquals(KotatsuTrapBalance.WARMTH_BONUS_C, KotatsuTrapLogic.calculateWarmthBonus(0.0), 1.0e-6)
        assertEquals(0.0, KotatsuTrapLogic.calculateWarmthBonus(KotatsuTrapBalance.WARMTH_RADIUS), 1.0e-6)
        assertEquals(0.0, KotatsuTrapLogic.calculateWarmthBonus(10.0), 1.0e-6)
        assertEquals(0.0, KotatsuTrapLogic.calculateWarmthBonus(Double.NaN), 1.0e-6)
        assertTrue(KotatsuTrapLogic.calculateWarmthBonus(2.0) > 0.0)

        assertEquals(ItemId.KOTATSU_TRAP, ItemId.fromKey("kotatsu_trap"))
    }
}
