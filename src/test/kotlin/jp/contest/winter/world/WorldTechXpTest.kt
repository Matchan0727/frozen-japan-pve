package jp.contest.winter.world

import jp.contest.winter.api.BlockPos
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.SkillId
import jp.contest.winter.skill.SkillExpLogic
import org.bukkit.Material
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.UUID

class WorldTechXpTest {
    @Test
    fun `successful renewable harvests add conservative tech XP and do not reach Lv1 after a few blocks`() {
        val harvest = HarvestableBlockService(HarvestableBlockRule.ores() + HarvestableBlockRule.logs())
        val sources = listOf(
            Material.COAL_ORE to 2,
            Material.DEEPSLATE_IRON_ORE to 3,
            Material.MAGMA_BLOCK to 6,
            Material.SPRUCE_LOG to 1
        )
        val world = UUID.randomUUID()
        var progress = SkillExpLogic.defaultProgress(SkillId.TECH)
        for ((index, source) in sources.withIndex()) {
            val (material, xp) = source
            val key = WorldBlock(world, BlockPos(index, 0, 0))
            val previous = progress
            fun collect() = harvest.harvest(key, material, {}, {}, { _, _ -> },
                awardTechXp = { progress = SkillExpLogic.addExp(progress, it).first })
            assertTrue(collect())
            assertFalse(collect())
            assertEquals(xp, SkillExpLogic.gainedExp(previous, progress))
        }
        // 4種の採取を1回ずつ行っても累計12XPにとどまり、Lv1(100XP)には到達しない
        assertEquals(0, progress.level)
        assertEquals(12, progress.currentExp)
        assertEquals(100, progress.nextLevelExp)
    }

    @Test
    fun `hearth XP follows accepted amounts and credits the finishing contribution once`() {
        val tracker = HearthUpgradeTracker(maxLevel = 2)
        val fuel = HearthCostCategory.FIREWOOD
        val scrap = HearthCostCategory.SCRAP
        val required = mapOf(fuel to 2, scrap to 1)
        val wood = tracker.tryDeliver(fuel, 40, required)
        val rejected = tracker.tryDeliver(fuel, 40, required)
        val completed = tracker.tryDeliver(scrap, 40, required)
        assertEquals(10, SupplyTechXp.hearth(wood))
        assertEquals(0, SupplyTechXp.hearth(rejected))
        assertEquals(38, SupplyTechXp.hearth(completed))
        assertEquals(24, SupplyTechXp.binchotan(BinchotanDelivery(2, 5, null)))
        assertEquals(54, SupplyTechXp.binchotan(BinchotanDelivery(2, 5, 2)))
        assertEquals(0, SupplyTechXp.binchotan(BinchotanDelivery(0, 0, null)))
        assertEquals(25, SupplyTechXp.forItem(ItemId.YUNOHANA, 1))
        assertEquals(16, SupplyTechXp.forItem(ItemId.SCRAP, 2))
        assertEquals(10, SupplyTechXp.forItem(ItemId.REPAIR_KIT, 1))

        val gained = listOf(wood, rejected, completed).sumOf(SupplyTechXp::hearth)
        val progress = SkillExpLogic.addExp(SkillExpLogic.defaultProgress(SkillId.TECH), gained).first
        assertEquals(0, progress.level)
        assertEquals(48, progress.currentExp)
    }

    @Test
    fun `defense placement XP is limited per player and each base coordinate is credited once per session`() {
        val placement = DefensePlacementXp()
        val player = UUID.randomUUID()
        val teammate = UUID.randomUUID()
        val first = BlockPos(1, 2, 3)
        val second = BlockPos(2, 2, 3)
        val third = BlockPos(3, 2, 3)
        assertEquals(10, placement.claim(player, first, 0L))
        assertEquals(0, placement.claim(player, first, 1L))
        assertEquals(0, placement.claim(player, second, 4_999_999_999L))
        assertEquals(0, placement.claim(teammate, first, 4_999_999_999L))
        assertEquals(10, placement.claim(teammate, third, 4_999_999_999L))
        assertEquals(0, placement.claim(player, first, 5_000_000_000L))
        val xp = placement.claim(player, second, 5_000_000_000L)
        val progress = SkillExpLogic.addExp(SkillExpLogic.defaultProgress(SkillId.TECH), xp).first
        assertEquals(10, progress.currentExp)
        placement.clear()
        assertEquals(10, placement.claim(player, first, 5_000_000_001L))
    }
}
