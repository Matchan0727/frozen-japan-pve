package jp.contest.winter.setup

import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.BoundingBox3i
import jp.contest.winter.api.EnemySpawnAnchors
import jp.contest.winter.api.GameConfig
import jp.contest.winter.api.MapAnchorsConfig
import jp.contest.winter.api.SeasonStage
import jp.contest.winter.api.StationAnchor
import jp.contest.winter.api.StationType
import jp.contest.winter.api.ZoneId
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MapConfigCodecTest {

    private fun sampleAnchors(): MapAnchorsConfig = MapAnchorsConfig(
        worlds = SeasonStage.entries.associateWith { "test_world" },
        lobbySpawn = AnchorPoint(10.5, 70.0, 10.5, 90f, 0f),
        playerSpawns = listOf(AnchorPoint(0.5, 65.0, 4.5, 180f, 0f)),
        hearth = AnchorPoint(0.5, 65.0, 0.5, 0f, 0f),
        repairDepot = AnchorPoint(5.5, 65.0, -3.5, 90f, 0f),
        nabePots = listOf(StationAnchor("nabe_main", StationType.NABE_POT, AnchorPoint(-3.5, 65.0, 0.5, 90f, 0f))),
        gateThermometers = listOf(StationAnchor("gate_north", StationType.GATE_THERMOMETER, AnchorPoint(0.5, 65.0, -16.5, 0f, 0f))),
        futons = listOf(StationAnchor("futon_1", StationType.FUTON, AnchorPoint(-6.5, 65.0, -5.5, 0f, 0f))),
        barricadeRegions = listOf(BoundingBox3i.of(-5, 65, 10, 5, 67, 12)),
        zones = mapOf(
            ZoneId.BASE_TOWN to BoundingBox3i.of(-20, 60, -20, 20, 90, 20),
            ZoneId.MOUNTAIN to BoundingBox3i.of(-50, 60, -100, 50, 120, -21)
        ),
        enemySpawns = EnemySpawnAnchors(
            cityBandits = listOf(AnchorPoint(10.5, 65.0, 40.5)),
            raidBandits = listOf(AnchorPoint(4.5, 65.0, 30.5)),
            snowOniBoss = AnchorPoint(0.5, 65.0, 50.5),
            oniMinions = listOf(AnchorPoint(3.5, 65.0, 50.5))
        )
    )

    @Test
    fun `map anchors and optional stations round trip through yaml`() {
        val original = sampleAnchors()
        val dashboard = AnchorPoint(2.5, 65.0, -2.5, 180f, 0f)
        val garage = AnchorPoint(8.5, 65.0, 6.5, 90f, 0f)
        val mochiUsu = AnchorPoint(-6.5, 65.0, 2.5, -90f, 0f)

        val yaml = YamlConfiguration()
        MapConfigCodec.writeMapAnchors(
            yaml, original, dashboard, forceLoadChunkRadius = 3, garageAnchor = garage, mochiUsuAnchor = mochiUsu
        )
        val raw = yaml.saveToString()

        val reloadedYaml = YamlConfiguration().apply { loadFromString(raw) }
        val reloaded = GameConfig.parseMapAnchors(reloadedYaml)
        val reloadedDashboard = MapConfigCodec.readDashboardAnchor(reloadedYaml)
        val reloadedGarage = MapConfigCodec.readGarageAnchor(reloadedYaml)

        assertEquals(original.worlds, reloaded.worlds)
        assertEquals(original.lobbySpawn, reloaded.lobbySpawn)
        assertEquals(original.nabePots.first().point, reloaded.nabePots.first().point)
        assertEquals(original.zones[ZoneId.MOUNTAIN], reloaded.zones[ZoneId.MOUNTAIN])
        assertEquals(dashboard, reloadedDashboard)
        assertEquals(garage, reloadedGarage)
        assertEquals(mochiUsu, MapConfigCodec.readMochiUsuAnchor(reloadedYaml))
        assertEquals(3, reloadedYaml.getInt("force-load-chunk-radius"))
    }

    @Test
    fun `named destructibles round trip through yaml`() {
        val regions = listOf(
            NamedDestructibleRegion("north_fence", BoundingBox3i.of(-4, 65, -10, 4, 67, -10)),
            NamedDestructibleRegion("south_gate", BoundingBox3i.of(-2, 65, 15, 2, 68, 16))
        )
        val yaml = YamlConfiguration()
        MapConfigCodec.writeNamedDestructibles(yaml, regions)
        val raw = yaml.saveToString()

        val reloadedYaml = YamlConfiguration().apply { loadFromString(raw) }
        val reloaded = MapConfigCodec.readNamedDestructibles(reloadedYaml)

        assertEquals(regions, reloaded)
    }

    @Test
    fun `validateSetup flags missing required anchors`() {
        val missingNabe = sampleAnchors().copy(nabePots = emptyList(), playerSpawns = emptyList())
        val report = MapConfigCodec.validateSetup(missingNabe) { it == "test_world" }
        assertFalse(report.isReady)
        assertEquals(2, report.errors.size)

        val validReport = MapConfigCodec.validateSetup(sampleAnchors()) { it == "test_world" }
        assertTrue(validReport.isReady)
        assertTrue(validReport.errors.isEmpty())
        assertTrue(validReport.warnings.isEmpty())
    }
}
