package jp.contest.winter.world

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class HearthCaveSuppliesTest {
    @Test
    fun binchotanCountsForThreeFirewoodAndHealsFortyPerItem() {
        val hearth = HearthModel(500.0).apply { setHp(300.0) }
        val tracker = HearthUpgradeTracker()
        val fuel = HearthCostCategory.FIREWOOD
        val costs = mapOf(fuel to 7, HearthCostCategory.SCRAP to 2)
        fun deliver(available: Int) = HearthCaveSupplies.deliverBinchotan(
            available, tracker.remainingFor(fuel, costs), hearth.maxHp - hearth.hp,
            { tracker.tryDeliver(fuel, it, costs) }, hearth::heal
        )

        assertEquals(BinchotanDelivery(1, 3, null), deliver(1))
        assertEquals(3, tracker.getDelivered(fuel))
        assertEquals(340.0, hearth.hp)
        assertEquals(BinchotanDelivery(4, 4, null), deliver(10))
        assertEquals(7, tracker.getDelivered(fuel))
        assertEquals(500.0, hearth.hp)
        assertEquals(0, deliver(10).consumed)
    }

    @Test
    fun yunohanaHealsAndWarmsIndependentlyOfUpgradeCosts() {
        val hearth = HearthModel(500.0).apply { setHp(320.0) }
        val warmth = mutableListOf<Double>()
        HearthCaveSupplies.infuseYunohana(hearth::heal, warmth::add)
        assertEquals(440.0, hearth.hp)
        assertEquals(listOf(45.0), warmth)
        HearthCaveSupplies.infuseYunohana(hearth::heal, warmth::add)
        assertEquals(500.0, hearth.hp)
    }
}
