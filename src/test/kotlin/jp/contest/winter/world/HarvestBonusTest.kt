package jp.contest.winter.world

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import kotlin.random.Random

class HarvestBonusTest {
    @Test
    fun `採取のおまけは設定した確率で、それぞれの表から1種類だけ出る`() {
        for ((mining, table) in listOf(false to HarvestBonus.logs, true to HarvestBonus.cave)) {
            val random = Random(3)
            val rolls = (0 until 10_000).map { HarvestBonus.roll(mining, random) }
            assertEquals(HarvestBonus.CHANCE, rolls.count { it != null } / 10_000.0, 0.03)
            val seen = rolls.filterNotNull().groupBy { it.first }
            assertEquals(table.map { it.item }.toSet(), seen.keys)
            for (bonus in table) assertTrue(seen.getValue(bonus.item).all { it.second in bonus.amount })
        }
    }
}
