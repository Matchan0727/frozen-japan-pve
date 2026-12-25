package jp.contest.winter.world

import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.BoundingBox3i
import jp.contest.winter.api.EnemySpawnAnchors
import jp.contest.winter.api.MapAnchorsConfig
import jp.contest.winter.api.SeasonStage
import jp.contest.winter.api.ZoneId
import jp.contest.winter.setup.MapConfigCodec
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HearthRegionTest {

    @Test
    fun `contains and containsBlock handle inclusive block bounds and continuous AABB`() {
        val region = HearthRegion.of(10, 64, -5, 4, 66, -1)
        assertEquals(4, region.minX)
        assertEquals(10, region.maxX)
        assertEquals(7, region.sizeX)
        assertEquals(3, region.sizeY)
        assertEquals(5, region.sizeZ)

        assertTrue(region.containsBlock(4, 64, -5))
        assertTrue(region.containsBlock(10, 66, -1))
        assertFalse(region.containsBlock(3, 64, -5))
        assertFalse(region.containsBlock(11, 66, -1))

        assertTrue(region.contains(4.0, 64.0, -5.0))
        assertTrue(region.contains(11.0, 67.0, 0.0)) // max + 1.0 inclusive surface
        assertFalse(region.contains(11.01, 65.0, -2.0))
        assertFalse(region.contains(Double.NaN, 65.0, -2.0))
    }

    @Test
    fun `distanceToSurface and nearestSurfacePoint work outside on boundary and strictly inside`() {
        val region = HearthRegion(0, 64, 0, 2, 65, 2) // [0..3] x [64..66] x [0..3]

        // 内部
        assertEquals(0.0, region.distanceToSurface(1.5, 65.0, 1.5), 1.0e-6)
        // 境界
        assertEquals(0.0, region.distanceToSurface(3.0, 65.0, 1.5), 1.0e-6)
        // 外部（+X 方向に 2m）
        assertEquals(2.0, region.distanceToSurface(5.0, 65.0, 1.5), 1.0e-6)
        val outsideSurface = region.nearestSurfacePoint(5.0, 65.0, 1.5)
        assertEquals(3.0, outsideSurface.x, 1.0e-6)
        assertEquals(65.0, outsideSurface.y, 1.0e-6)
        assertEquals(1.5, outsideSurface.z, 1.0e-6)

        // 角からの距離 (3,4,0) -> 5.0
        assertEquals(5.0, region.distanceToSurface(6.0, 65.0, -4.0), 1.0e-6)

        // 厳密内部 (2.7, 65.0, 1.5) は maxX=3.0 面が一番近い
        val insideSurface = region.nearestSurfacePoint(2.7, 65.0, 1.5)
        assertEquals(3.0, insideSurface.x, 1.0e-6)
        assertEquals(65.0, insideSurface.y, 1.0e-6)
        assertEquals(1.5, insideSurface.z, 1.0e-6)

        // 非有限値は無限大
        assertEquals(Double.POSITIVE_INFINITY, region.distanceToSurface(Double.POSITIVE_INFINITY, 65.0, 0.0))
    }

    @Test
    fun `intersectsRay handles hit miss range limit reverse direction and zero vector`() {
        val region = HearthRegion(0, 64, 0, 2, 65, 2) // [0..3] x [64..66] x [0..3]

        // 正面命中（距離 2.0）
        val hitDist = region.rayIntersectionDistance(5.0, 65.0, 1.5, -1.0, 0.0, 0.0, 4.5)
        assertNotNull(hitDist)
        assertEquals(2.0, hitDist!!, 1.0e-6)
        assertTrue(region.intersectsRay(5.0, 65.0, 1.5, -1.0, 0.0, 0.0, 4.5))

        // 射程外（距離 6.0 > 4.5）
        assertFalse(region.intersectsRay(9.0, 65.0, 1.5, -1.0, 0.0, 0.0, 4.5))

        // 逆向き
        assertFalse(region.intersectsRay(5.0, 65.0, 1.5, 1.0, 0.0, 0.0, 4.5))

        // ゼロベクトル
        assertNull(region.rayIntersectionDistance(5.0, 65.0, 1.5, 0.0, 0.0, 0.0, 4.5))

        // 領域内からの発射
        assertEquals(0.0, region.rayIntersectionDistance(1.5, 65.0, 1.5, 1.0, 0.0, 0.0, 4.5)!!, 1.0e-6)
    }

    @Test
    fun `defaultFromCenter creates 3x2x3 fallback region and yaml codec round trips`() {
        val center = AnchorPoint(0.5, 65.0, 0.5)
        val fallback = HearthRegion.defaultFromCenter(center)
        assertEquals(HearthRegion(-1, 65, -1, 1, 66, 1), fallback)
        assertEquals(3, fallback.sizeX)
        assertEquals(2, fallback.sizeY)
        assertEquals(3, fallback.sizeZ)

        val customRegion = HearthRegion(-2, 64, -3, 3, 67, 2)
        val anchors = MapAnchorsConfig(
            worlds = SeasonStage.entries.associateWith { it.worldName },
            lobbySpawn = center,
            playerSpawns = listOf(center),
            hearth = center,
            repairDepot = center,
            nabePots = emptyList(),
            gateThermometers = emptyList(),
            futons = emptyList(),
            barricadeRegions = emptyList(),
            zones = mapOf(ZoneId.BASE_TOWN to BoundingBox3i.of(-20, 60, -20, 20, 90, 20)),
            enemySpawns = EnemySpawnAnchors(emptyList(), emptyList(), center, emptyList())
        )
        val yaml = YamlConfiguration()
        MapConfigCodec.writeMapAnchors(yaml, anchors, null, hearthRegion = customRegion)
        val reloaded = YamlConfiguration().apply { loadFromString(yaml.saveToString()) }
        assertEquals(customRegion, MapConfigCodec.readHearthRegion(reloaded))

        // 未設定時は null
        val emptyYaml = YamlConfiguration()
        MapConfigCodec.writeMapAnchors(emptyYaml, anchors, null, hearthRegion = null)
        val reloadedEmpty = YamlConfiguration().apply { loadFromString(emptyYaml.saveToString()) }
        assertNull(MapConfigCodec.readHearthRegion(reloadedEmpty))
    }
}
