package jp.contest.winter.combat

import org.bukkit.util.BoundingBox
import org.bukkit.util.Vector
import kotlin.math.sqrt

internal sealed interface ShockwaveFireDecision {
    data class Cooldown(val remainingMillis: Long) : ShockwaveFireDecision
    data object OutOfAmmo : ShockwaveFireDecision
    data class Fire(val ammo: MochiAmmoType, val consumeAmmo: Boolean) : ShockwaveFireDecision
}

internal enum class MochiShockwave(
    val label: String,
    val impulseScale: Double = 1.0,
    val landingSlowTicks: Int = 0,
    val fireDamage: Double = 0.0,
    val zundaTicks: Int = 0
) {
    FRESH("つきたて餅", impulseScale = 1.15, landingSlowTicks = 40),
    ROASTED("焼き餅", fireDamage = 6.0),
    ZUNDA("ずんだ餅", zundaTicks = 60);

    fun velocity(direction: Vector): Vector = direction.clone().multiply(HORIZONTAL_SPEED * impulseScale).setY(LIFT * impulseScale)

    companion object {
        const val RANGE = 6.5
        const val HORIZONTAL_SPEED = 2.80
        const val LIFT = 0.88
        const val STEERING_LOCK_TICKS = 20L
        const val ZUNDA_DISTANCE = 4.0
        private const val CONE_COS = 0.65
        private val coneSin = sqrt(1.0 - CONE_COS * CONE_COS)

        fun selectAmmo(preferred: MochiAmmoType, count: (MochiAmmoType) -> Int): MochiAmmoType? =
            preferred.takeIf { count(it) > 0 } ?: MochiAmmoType.entries.firstOrNull { it != preferred && count(it) > 0 }

        fun decideFire(
            isCreative: Boolean,
            nowMillis: Long,
            lastShockwaveMillis: Long?,
            cooldownMillis: Long = EnemyTactics.SHOCKWAVE_COOLDOWN_MS,
            preferred: MochiAmmoType,
            count: (MochiAmmoType) -> Int
        ): ShockwaveFireDecision {
            if (isCreative) {
                return ShockwaveFireDecision.Fire(ammo = preferred, consumeAmmo = false)
            }
            if (lastShockwaveMillis != null && cooldownMillis > 0L) {
                val remaining = cooldownMillis - (nowMillis - lastShockwaveMillis).coerceAtLeast(0L)
                if (remaining > 0L) {
                    return ShockwaveFireDecision.Cooldown(remaining)
                }
            }
            val ammo = selectAmmo(preferred, count) ?: return ShockwaveFireDecision.OutOfAmmo
            return ShockwaveFireDecision.Fire(ammo = ammo, consumeAmmo = true)
        }

        fun forAmmo(ammo: MochiAmmoType): MochiShockwave = when (ammo) {
            MochiAmmoType.FRESH -> FRESH
            MochiAmmoType.ROASTED -> ROASTED
            MochiAmmoType.ZUNDA -> ZUNDA
        }

        // 高さが最も近い断面で、敵の当たり判定と扇の内側・両端との交差を調べる。
        fun intersects(eye: Vector, forward: Vector, box: BoundingBox): Boolean {
            val y = eye.y.coerceIn(box.minY, box.maxY)
            val dy = y - eye.y
            if (dy * dy > RANGE * RANGE) return false
            val range = sqrt(RANGE * RANGE - dy * dy)
            val nearest = Vector(eye.x.coerceIn(box.minX, box.maxX) - eye.x, 0.0, eye.z.coerceIn(box.minZ, box.maxZ) - eye.z)
            val distanceSquared = nearest.lengthSquared()
            if (distanceSquared > range * range) return false
            if (distanceSquared == 0.0 || nearest.dot(forward) >= sqrt(distanceSquared) * CONE_COS) return true

            val side = Vector(-forward.z, 0.0, forward.x).multiply(coneSin)
            val axis = forward.clone().multiply(CONE_COS)
            val origin = Vector(eye.x, (box.minY + box.maxY) * 0.5, eye.z)
            return box.rayTrace(origin, axis.clone().add(side), range) != null ||
                box.rayTrace(origin, axis.subtract(side), range) != null
        }
    }
}

internal enum class ProjectileImpulse(val horizontal: Double, val lift: Double, val bossScale: Double) {
    BEAN(0.20, 0.05, 0.30),
    MOCHI(0.85, 0.30, 0.60);

    fun velocity(direction: Vector, boss: Boolean): Vector =
        direction.clone().multiply(horizontal).setY(lift).multiply(if (boss) bossScale else 1.0)
}
