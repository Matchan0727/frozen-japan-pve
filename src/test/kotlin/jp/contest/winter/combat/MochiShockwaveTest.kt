package jp.contest.winter.combat

import org.bukkit.util.BoundingBox
import org.bukkit.util.Vector
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class MochiShockwaveTest {
    @Test
    fun `選択中を優先して全種類から残弾を探す`() {
        val stock = mutableMapOf(MochiAmmoType.FRESH to 1, MochiAmmoType.ROASTED to 1, MochiAmmoType.ZUNDA to 1)
        for (ammo in MochiAmmoType.entries) {
            assertEquals(ammo, MochiShockwave.selectAmmo(ammo) { stock.getValue(it) })
        }
        stock[MochiAmmoType.ROASTED] = 0
        assertEquals(MochiAmmoType.FRESH, MochiShockwave.selectAmmo(MochiAmmoType.ROASTED) { stock.getValue(it) })
        stock[MochiAmmoType.FRESH] = 0
        assertEquals(MochiAmmoType.ZUNDA, MochiShockwave.selectAmmo(MochiAmmoType.ROASTED) { stock.getValue(it) })
        stock[MochiAmmoType.ZUNDA] = 0
        assertNull(MochiShockwave.selectAmmo(MochiAmmoType.ROASTED) { stock.getValue(it) })
    }

    @Test
    fun `使用した餅の種類で効果と雪鬼に与える速度が変わる`() {
        val fresh = MochiShockwave.forAmmo(MochiAmmoType.FRESH)
        val roasted = MochiShockwave.forAmmo(MochiAmmoType.ROASTED)
        val zunda = MochiShockwave.forAmmo(MochiAmmoType.ZUNDA)
        assertEquals(40, fresh.landingSlowTicks)
        assertEquals(6.0, roasted.fireDamage)
        assertEquals(60, zunda.zundaTicks)
        assertEquals(0, roasted.landingSlowTicks)
        assertEquals(0.0, zunda.fireDamage)
        assertEquals(0, fresh.zundaTicks)
        val forward = Vector(0.0, 0.0, 1.0)
        assertEquals(Vector(0.0, 0.88, 2.8), roasted.velocity(forward))
        assertEquals(roasted.velocity(forward), zunda.velocity(forward))
        assertEquals(3.22, fresh.velocity(forward).z, 1e-6)
        assertEquals(1.012, fresh.velocity(forward).y, 1e-6)
    }

    @Test
    fun `巨体の端が射程や扇の境界に重なれば当たる`() {
        val eye = Vector(0.0, 1.6, 0.0)
        val forward = Vector(0.0, 0.0, 1.0)
        assertTrue(MochiShockwave.intersects(eye, forward, BoundingBox(-1.0, 0.0, 6.1, 1.0, 5.0, 8.1)))
        assertTrue(MochiShockwave.intersects(eye, forward, BoundingBox(2.7, 0.0, 1.0, 4.0, 5.0, 2.5)))
        assertFalse(MochiShockwave.intersects(eye, forward, BoundingBox(3.1, 0.0, 1.0, 4.0, 5.0, 2.5)))
        assertFalse(MochiShockwave.intersects(eye, forward, BoundingBox(-1.0, 0.0, -4.0, 1.0, 5.0, -2.0)))
    }

    @Test
    fun `雪鬼のアニメ再生待ちでも20tickの吹き飛ばしを適用する`() {
        val clock = EnemyActionClock(boss = true)
        assertTrue(clock.shockwave(0))
        clock.tick(88)
        clock.attack(EnemyStrike.LEFT, 110)
        assertFalse(clock.shockwave(120))
        assertEquals(EnemyActionState.KNOCKBACK, clock.state)
        clock.tick(139)
        assertEquals(EnemyActionState.KNOCKBACK, clock.state)
        clock.tick(140)
        assertEquals(EnemyActionState.NORMAL, clock.state)
        assertTrue(clock.shockwave(240))
    }

    @Test
    fun `クリエイティブ時は残弾0かつクールダウン中でも選択弾種で消費せず連続発動できる`() {
        val zeroStock: (MochiAmmoType) -> Int = { 0 }
        val nonZeroStock: (MochiAmmoType) -> Int = { 5 }

        for (ammo in MochiAmmoType.entries) {
            val first = MochiShockwave.decideFire(
                isCreative = true,
                nowMillis = 1_000L,
                lastShockwaveMillis = 999L, // クールダウン真っ只中
                cooldownMillis = EnemyTactics.SHOCKWAVE_COOLDOWN_MS,
                preferred = ammo,
                count = zeroStock
            )
            assertEquals(ShockwaveFireDecision.Fire(ammo = ammo, consumeAmmo = false), first)

            val second = MochiShockwave.decideFire(
                isCreative = true,
                nowMillis = 1_001L,
                lastShockwaveMillis = 1_000L,
                cooldownMillis = EnemyTactics.SHOCKWAVE_COOLDOWN_MS,
                preferred = ammo,
                count = nonZeroStock
            )
            assertEquals(ShockwaveFireDecision.Fire(ammo = ammo, consumeAmmo = false), second)
        }
    }

    @Test
    fun `サバイバル時はクールダウンと残弾消費・弾切れ判定が従来通り機能する`() {
        val cooldown = MochiShockwave.decideFire(
            isCreative = false,
            nowMillis = 1_500L,
            lastShockwaveMillis = 1_000L,
            cooldownMillis = EnemyTactics.SHOCKWAVE_COOLDOWN_MS,
            preferred = MochiAmmoType.FRESH,
            count = { 3 }
        )
        assertTrue(cooldown is ShockwaveFireDecision.Cooldown)
        assertEquals(EnemyTactics.SHOCKWAVE_COOLDOWN_MS - 500L, (cooldown as ShockwaveFireDecision.Cooldown).remainingMillis)

        val outOfAmmo = MochiShockwave.decideFire(
            isCreative = false,
            nowMillis = 10_000L,
            lastShockwaveMillis = 1_000L,
            cooldownMillis = EnemyTactics.SHOCKWAVE_COOLDOWN_MS,
            preferred = MochiAmmoType.ROASTED,
            count = { 0 }
        )
        assertEquals(ShockwaveFireDecision.OutOfAmmo, outOfAmmo)

        val fired = MochiShockwave.decideFire(
            isCreative = false,
            nowMillis = 10_000L,
            lastShockwaveMillis = 1_000L,
            cooldownMillis = EnemyTactics.SHOCKWAVE_COOLDOWN_MS,
            preferred = MochiAmmoType.ROASTED,
            count = { if (it == MochiAmmoType.ZUNDA) 2 else 0 }
        )
        assertEquals(ShockwaveFireDecision.Fire(ammo = MochiAmmoType.ZUNDA, consumeAmmo = true), fired)
    }
}
