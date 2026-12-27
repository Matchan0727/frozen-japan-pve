package jp.contest.winter.world

import kotlin.math.ceil

internal data class BinchotanDelivery(
    val consumed: Int,
    val firewood: Int,
    val newLevel: Int?,
    /** 回復上限を反映した実際の回復量。 */
    val healed: Double = 0.0
)

internal object HearthCaveSupplies {
    const val FIREWOOD_PER_BINCHOTAN = 3
    const val BINCHOTAN_HEAL = 40.0
    const val YUNOHANA_HEAL = 120.0
    const val YUNOHANA_WARMTH = 45.0
    const val YUNOHANA_RADIUS = 10.0

    fun deliverBinchotan(
        available: Int,
        firewoodNeeded: Int,
        missingHp: Double,
        healAllowance: Double,
        deliverFirewood: (Int) -> DeliveryOutcome,
        heal: (Double) -> Double
    ): BinchotanDelivery {
        val forUpgrade = (firewoodNeeded + FIREWOOD_PER_BINCHOTAN - 1) / FIREWOOD_PER_BINCHOTAN
        val forHealing = ceil(minOf(missingHp, healAllowance).coerceAtLeast(0.0) / BINCHOTAN_HEAL).toInt()
        val consumed = minOf(available, maxOf(forUpgrade, forHealing)).coerceAtLeast(0)
        if (consumed == 0) return BinchotanDelivery(0, 0, null)

        val firewood = minOf(firewoodNeeded, consumed * FIREWOOD_PER_BINCHOTAN)
        val outcome = if (firewood > 0) deliverFirewood(firewood) else null
        // 回復枠を使い切っていても強化分の納品は通し、回復だけを見送る。
        val healed = heal(consumed * BINCHOTAN_HEAL)
        return BinchotanDelivery(consumed, firewood, (outcome as? DeliveryOutcome.LeveledUp)?.newLevel, healed)
    }

    /** 損傷中に回復枠がなければ null を返し、湯の花を消費させない。満タンのときは味方を温めるために使える。 */
    fun infuseYunohana(
        missingHp: Double,
        healAllowance: Double,
        heal: (Double) -> Double,
        warmAllies: (Double) -> Unit
    ): Double? {
        if (missingHp > 0.0 && healAllowance <= 0.0) return null
        val healed = heal(YUNOHANA_HEAL)
        warmAllies(YUNOHANA_WARMTH)
        return healed
    }
}
