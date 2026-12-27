package jp.contest.winter.combat

import jp.contest.winter.api.ItemId
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import kotlin.random.Random

class EnemyLootTest {
    private val mochi = setOf(ItemId.FRESH_MOCHI, ItemId.ROASTED_MOCHI, ItemId.ZUNDA_MOCHI)
    private val food = setOf(ItemId.SNOW_VEGETABLE, ItemId.RICE, ItemId.RIVER_FISH, ItemId.WILD_MUSHROOM,
        ItemId.BEAR_MEAT, ItemId.YOSENABE)

    private fun rolls(profile: EnemyProfile): List<List<LootDrop>> {
        val loot = EnemyLoot.bundled.getValue(profile)
        return (0 until 2_000).map { loot.roll(Random(it)).filter { drop -> drop.item != ItemId.OLD_COIN } }
    }

    private fun List<LootDrop>.amount(items: Set<ItemId>) = filter { it.item in items }.sumOf { it.amount }
    private fun List<LootDrop>.amount(item: ItemId) = amount(setOf(item))

    @Test
    fun `野盗は複数枠を落とし、食料・餅・福豆のどれも高い確率で出る`() {
        for (profile in listOf(EnemyProfile.BANDIT, EnemyProfile.BANDIT_FIREWOOD, EnemyProfile.BANDIT_FOOD)) {
            val rolls = rolls(profile)
            assertTrue(rolls.all { it.size in 2..4 }, profile.key)
            assertTrue(rolls.all { roll -> roll.all { it.amount >= 1 } && roll.sumOf { it.amount } >= 4 }, profile.key)
            for (group in listOf(food, mochi, setOf(ItemId.ROASTED_BEANS)))
                assertTrue(rolls.count { it.amount(group) > 0 } > rolls.size * 0.35, "${profile.key} $group")
            assertTrue(rolls.mapNotNull { r -> r.amount(ItemId.ROASTED_BEANS).takeIf { it > 0 } }.all { it >= 8 })
        }
    }

    @Test
    fun `食料泥棒は食料、薪泥棒は薪を通常の野盗より多く落とす`() {
        fun average(profile: EnemyProfile, items: Set<ItemId>) = rolls(profile).map { it.amount(items) }.average()
        assertTrue(average(EnemyProfile.BANDIT_FOOD, food) > average(EnemyProfile.BANDIT, food) * 1.5)
        val wood = setOf(ItemId.FIREWOOD)
        assertTrue(average(EnemyProfile.BANDIT_FIREWOOD, wood) > average(EnemyProfile.BANDIT, wood) * 1.5)
    }

    @Test
    fun `子分は福豆と餅を必ず落とし、素材か食材も付く`() {
        for (roll in rolls(EnemyProfile.ONI_MINION)) {
            assertTrue(roll.amount(ItemId.ROASTED_BEANS) in 12..24)
            assertTrue(roll.amount(mochi) >= 3)
            assertTrue(roll.size >= 3)
        }
    }

    @Test
    fun `雪鬼は餅・福豆・食材・湯の花・備長炭・スクラップを必ず落とす`() {
        for (roll in rolls(EnemyProfile.SNOW_ONI)) {
            assertTrue(roll.amount(ItemId.FRESH_MOCHI) in 16..24)
            assertTrue(roll.amount(ItemId.ROASTED_BEANS) in 32..64)
            for (item in listOf(ItemId.YUNOHANA, ItemId.BINCHOTAN, ItemId.SCRAP, ItemId.SNOW_VEGETABLE))
                assertTrue(roll.amount(item) > 0, item.key)
        }
    }

    @Test
    fun `交渉のおまけは枠数と個数が最大になる`() {
        val loot = EnemyLoot.bundled.getValue(EnemyProfile.BANDIT)
        assertEquals(loot.always.size + loot.slots.last + loot.extras.size, loot.roll(Random(1), generous = true).size)
    }

    @Test
    fun `dropsのない旧ファイルは同梱の表を使い、書いた表はそのまま使う`() {
        assertEquals(EnemyLoot.bundled[EnemyProfile.BANDIT],
            EnemySettings.parse(YamlConfiguration().apply { set("winter_bandit.max-hp", 33) }).loot(EnemyProfile.BANDIT))
        val yaml = YamlConfiguration().apply { set("winter_bandit.drops.always.scrap", "2-3") }
        assertEquals(EnemyLoot(always = listOf(LootAmount(ItemId.SCRAP, 2..3))),
            EnemySettings.parse(yaml).loot(EnemyProfile.BANDIT))
        for (bad in listOf("0", "5-2", "1-65", "たくさん")) {
            yaml.set("winter_bandit.drops.always.scrap", bad)
            assertThrows(IllegalArgumentException::class.java) { EnemyLoot.read(yaml, EnemyProfile.BANDIT) }
        }
    }
}
