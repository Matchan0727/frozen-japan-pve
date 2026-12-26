package jp.contest.winter.world

import jp.contest.winter.api.BlockPos
import jp.contest.winter.api.BoundingBox3i
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.ZoneId
import jp.contest.winter.setup.MapConfigCodec
import jp.contest.winter.temp.TemperatureLogic
import jp.contest.winter.api.SeasonStage
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.UUID

class CaveGameplayTest {
    private val cave = checkNotNull(MapConfigCodec.readCaveArea(YamlConfiguration().apply {
        loadFromString("""
            cave-region: {min-x: 0, min-y: 50, min-z: -12, max-x: 60, max-y: 74, max-z: 12}
            cave-entrance: {x: 0.5, y: 64, z: 0.5}
            cave-geothermal-core: {x: 50.5, y: 64, z: 0.5, radius: 7.0}
        """.trimIndent())
    }))

    @Test
    fun caveTakesPriorityInsideMountain() {
        val zones = mapOf(ZoneId.MOUNTAIN to BoundingBox3i(-20, 40, -30, 100, 100, 30))
        assertEquals(ZoneId.CAVE, resolveMapZone(zones, Location(null, 1.0, 64.0, 0.0), cave))
        assertEquals(ZoneId.MOUNTAIN, resolveMapZone(zones, Location(null, -1.0, 64.0, 0.0), cave))
        assertEquals(ZoneId.MOUNTAIN, resolveMapZone(zones, Location(null, 1.0, 80.0, 0.0), cave))
    }

    @Test
    fun caveClimateProgressesIntoColdThenRecoversInTheDome() {
        fun climate(x: Double, z: Double = 0.5) = cave.climateAt(Location(null, x, 64.0, z))
        assertEquals(CaveClimate(CaveLayer.ENTRANCE, -6.0), climate(0.5))
        assertEquals(CaveClimate(CaveLayer.MIDDLE, -11.0), climate(25.5))
        assertEquals(CaveClimate(CaveLayer.MIDDLE, -16.0), climate(50.5, 9.5))
        val dome = checkNotNull(climate(50.5))
        assertEquals(CaveClimate(CaveLayer.GEOTHERMAL, 12.0), dome)
        assertTrue(TemperatureLogic.calculateBodyTempDelta(dome.ambientC, SeasonStage.SETSUBUN, 1.0, 0.5) > 0.0)
        assertNull(climate(-1.0))
    }

    @Test
    fun caveOreOverridesOverlappingProtectionAndOnlyWaterBlocksMagmaHarvest() {
        val overlap = BoundingBox3i(0, 50, -12, 60, 74, 12)
        val zones = mapOf(ZoneId.BASE_TOWN to overlap)
        val service = HarvestableBlockService(HarvestableBlockRule.ores())
        val world = UUID.randomUUID()
        val cases = listOf(
            Triple(Material.MAGMA_BLOCK, Location(null, 58.5, 62.5, 0.5), ItemId.YUNOHANA),
            Triple(Material.COAL_ORE, Location(null, 1.5, 62.5, 0.5), ItemId.BINCHOTAN),
            Triple(Material.IRON_ORE, Location(null, 25.5, 62.5, 0.5), ItemId.SCRAP)
        )
        for ((material, location, expected) in cases) {
            val pos = BlockPos.from(location)
            val key = WorldBlock(world, pos)
            val zone = resolveMapZone(zones, location, cave)
            assertEquals(ZoneId.CAVE, zone)
            assertFalse(WorldBlockRules.canBreak(zones, pos, placed = false, locked = false))
            assertEquals(HarvestBreak.HARVEST, service.breakDecision(material, zone, waterAbove = false, protected = true))
            val drops = mutableListOf<ItemId>()
            assertTrue(service.harvest(key, material, {}, {}, { item, _ -> drops.add(item) }))
            assertEquals(listOf(expected), drops)
            assertTrue(service.waiting(key))
            assertTrue(service.shouldNotifyWaiting(key))
            assertFalse(service.shouldNotifyWaiting(key))
            service.tick(60 * 20L)
            assertFalse(service.waiting(key))
        }
        assertFalse(cave.isGeothermal(cases.first().second))
        assertEquals(HarvestBreak.PROTECT, service.breakDecision(Material.MAGMA_BLOCK, ZoneId.CAVE, true, false))
        assertEquals(HarvestBreak.HARVEST, service.breakDecision(Material.IRON_ORE, ZoneId.CAVE, true, true))
        assertEquals(HarvestBreak.NORMAL, service.breakDecision(Material.MAGMA_BLOCK, ZoneId.BASE_TOWN, false, true))
    }

    @Test
    fun oreRulesIssueOneRewardAndRestoreOriginalDataAtTheirOwnDeadline() {
        val cases = listOf(
            OreCase(Material.COAL_ORE, ItemId.BINCHOTAN, 1..2, Material.COBBLESTONE, 30),
            OreCase(Material.DEEPSLATE_COAL_ORE, ItemId.BINCHOTAN, 1..2, Material.COBBLED_DEEPSLATE, 30),
            OreCase(Material.IRON_ORE, ItemId.SCRAP, 1..2, Material.COBBLESTONE, 35),
            OreCase(Material.DEEPSLATE_IRON_ORE, ItemId.SCRAP, 1..2, Material.COBBLED_DEEPSLATE, 35),
            OreCase(Material.GOLD_ORE, ItemId.YUNOHANA, 1..1, Material.BASALT, 60),
            OreCase(Material.DEEPSLATE_GOLD_ORE, ItemId.YUNOHANA, 1..1, Material.COBBLED_DEEPSLATE, 60),
            OreCase(Material.MAGMA_BLOCK, ItemId.YUNOHANA, 1..1, Material.BASALT, 60)
        )
        val service = HarvestableBlockService(HarvestableBlockRule.ores())
        val pos = BlockPos(1, 65, 2)
        val world = UUID.randomUUID()
        for (case in cases) {
            val key = WorldBlock(world, pos)
            val original = "minecraft:${case.material.name.lowercase()}"
            var state = original
            val rewards = mutableListOf<Pair<ItemId, Int>>()
            fun harvest() = service.harvest(key, case.material,
                restore = { state = original },
                replace = { state = it.name },
                give = { item, n -> rewards.add(item to n) })
            assertTrue(harvest(), case.material.name)
            assertEquals(case.temporary.name, state)
            assertFalse(harvest())
            val (item, count) = rewards.single()
            assertEquals(case.item, item)
            assertTrue(count in case.amount)
            service.tick(case.seconds * 20L - 1L)
            assertTrue(service.waiting(key))
            assertEquals(case.temporary.name, state)
            service.tick(1)
            assertFalse(service.waiting(key))
            assertEquals(original, state)
            assertTrue(harvest())
            service.restoreAll()
            assertEquals(original, state)
            assertFalse(service.waiting(key))
        }
    }

    private data class OreCase(
        val material: Material, val item: ItemId, val amount: IntRange, val temporary: Material, val seconds: Int
    )
}
