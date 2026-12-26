package jp.contest.winter.world

import kotlin.math.ceil

internal data class BinchotanDelivery(val consumed: Int, val firewood: Int, val newLevel: Int?)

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
        deliverFirewood: (Int) -> DeliveryOutcome,
        heal: (Double) -> Unit
    ): BinchotanDelivery {
        val forUpgrade = (firewoodNeeded + FIREWOOD_PER_BINCHOTAN - 1) / FIREWOOD_PER_BINCHOTAN
        val forHealing = ceil(missingHp / BINCHOTAN_HEAL).toInt()
        val consumed = minOf(available, maxOf(forUpgrade, forHealing)).coerceAtLeast(0)
        if (consumed == 0) return BinchotanDelivery(0, 0, null)

        val firewood = minOf(firewoodNeeded, consumed * FIREWOOD_PER_BINCHOTAN)
        val outcome = if (firewood > 0) deliverFirewood(firewood) else null
        heal(consumed * BINCHOTAN_HEAL)
        return BinchotanDelivery(consumed, firewood, (outcome as? DeliveryOutcome.LeveledUp)?.newLevel)
    }

    fun infuseYunohana(heal: (Double) -> Unit, warmAllies: (Double) -> Unit) {
        heal(YUNOHANA_HEAL)
        warmAllies(YUNOHANA_WARMTH)
    }
}
