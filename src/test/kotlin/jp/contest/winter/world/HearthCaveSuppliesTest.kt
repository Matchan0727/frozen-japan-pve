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
            Double.MAX_VALUE, { tracker.tryDeliver(fuel, it, costs) }, { hearth.healed(it) }
        )

        assertEquals(BinchotanDelivery(1, 3, null, 40.0), deliver(1))
        assertEquals(3, tracker.getDelivered(fuel))
        assertEquals(340.0, hearth.hp)
        assertEquals(BinchotanDelivery(4, 4, null, 160.0), deliver(10))
        assertEquals(7, tracker.getDelivered(fuel))
        assertEquals(500.0, hearth.hp)
        assertEquals(0, deliver(10).consumed)
    }

    @Test
    fun yunohanaHealsAndWarmsIndependentlyOfUpgradeCosts() {
        val hearth = HearthModel(500.0).apply { setHp(320.0) }
        val warmth = mutableListOf<Double>()
        HearthCaveSupplies.infuseYunohana(hearth.maxHp - hearth.hp, 200.0, { hearth.healed(it) }) { warmth += it }
        assertEquals(440.0, hearth.hp)
        assertEquals(listOf(45.0), warmth)
        HearthCaveSupplies.infuseYunohana(hearth.maxHp - hearth.hp, 200.0, { hearth.healed(it) }) { warmth += it }
        assertEquals(500.0, hearth.hp)
    }

    @Test
    fun `回復枠がなくても強化に必要な備長炭は納品でき、余りは消費しない`() {
        val tracker = HearthUpgradeTracker()
        val costs = mapOf(HearthCostCategory.FIREWOOD to 4)
        val healed = mutableListOf<Double>()
        fun deliver(needed: Int) = HearthCaveSupplies.deliverBinchotan(10, needed, 300.0, 0.0,
            { tracker.tryDeliver(HearthCostCategory.FIREWOOD, it, costs) }, { healed += it; 0.0 })
        val delivery = deliver(4)
        assertEquals(2, delivery.consumed)
        assertEquals(0.0, delivery.healed)
        assertNotNull(delivery.newLevel)
        // 強化にも回復にも使えないときは1個も減らない。
        assertEquals(BinchotanDelivery(0, 0, null), deliver(0))
        assertEquals(1, healed.size)
    }

    @Test
    fun `湯の花は損傷中で回復枠がなければ使わず、満タンなら味方を温める`() {
        val warmth = mutableListOf<Double>()
        assertNull(HearthCaveSupplies.infuseYunohana(100.0, 0.0, { fail("回復しない") }) { warmth += it })
        assertTrue(warmth.isEmpty())
        assertEquals(0.0, HearthCaveSupplies.infuseYunohana(0.0, 0.0, { 0.0 }) { warmth += it })
        assertEquals(listOf(45.0), warmth)
    }

    private fun HearthModel.healed(amount: Double): Double {
        val before = hp
        heal(amount)
        return hp - before
    }
}
