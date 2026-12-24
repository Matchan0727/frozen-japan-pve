package jp.contest.winter.setup

import jp.contest.winter.api.BoundingBox3i
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WorldEditSelectionBridgeTest {

    private class ModernBlockVec(private val xVal: Int, private val yVal: Int, private val zVal: Int) {
        fun x(): Int = xVal
        fun y(): Int = yVal
        fun z(): Int = zVal
    }

    private class LegacyBlockVec(private val xVal: Int, private val yVal: Int, private val zVal: Int) {
        fun getX(): Int = xVal
        fun getY(): Int = yVal
        fun getZ(): Int = zVal
    }

    @Test
    fun `prefers WorldEdit selection over setup wand selection`() {
        val wandBox = BoundingBox3i.of(0, 60, 0, 5, 70, 5)
        val weBox = BoundingBox3i.of(-10, 64, -20, 10, 80, 20)
        val result = WorldEditSelectionBridge.resolveZoneSelection(
            wandBox = wandBox,
            worldEditResult = WorldEditSelectionResult.Selected(weBox, "world_shiwasu", "WorldEdit")
        )
        assertEquals(weBox, result?.box)
        assertEquals(SelectionSource.WORLD_EDIT, result?.source)
        assertEquals("WorldEdit", result?.providerLabel)
    }

    @Test
    fun `falls back to setup wand when WorldEdit is unavailable or unusable`() {
        val wandBox = BoundingBox3i.of(1, 64, 2, 9, 72, 10)
        val fallbackCases = listOf(
            WorldEditSelectionResult.Unavailable,
            WorldEditSelectionResult.NotSelected,
            WorldEditSelectionResult.Incomplete,
            WorldEditSelectionResult.DifferentWorld("other", "world_shiwasu", "WorldEdit"),
            WorldEditSelectionResult.Error("test error")
        )
        for (case in fallbackCases) {
            val resolved = WorldEditSelectionBridge.resolveZoneSelection(wandBox, case)
            assertEquals(wandBox, resolved?.box)
            assertEquals(SelectionSource.SETUP_WAND, resolved?.source)
            assertEquals("セットアップワンド", resolved?.providerLabel)
        }
    }

    @Test
    fun `returns null when neither WorldEdit nor setup wand has selection`() {
        val cases = listOf(
            WorldEditSelectionResult.Unavailable,
            WorldEditSelectionResult.NotSelected,
            WorldEditSelectionResult.Incomplete,
            WorldEditSelectionResult.DifferentWorld("world_a", "world_b", "FastAsyncWorldEdit"),
            WorldEditSelectionResult.Error("boom")
        )
        for (case in cases) {
            assertNull(WorldEditSelectionBridge.resolveZoneSelection(null, case))
        }
    }

    @Test
    fun `missing selection messages describe each WorldEdit state`() {
        assertTrue(
            WorldEditSelectionBridge.buildMissingSelectionMessage(
                WorldEditSelectionResult.DifferentWorld("nether", "world", "WorldEdit")
            ).contains("別ワールド")
        )
        assertTrue(
            WorldEditSelectionBridge.buildMissingSelectionMessage(
                WorldEditSelectionResult.Incomplete
            ).contains("不完全")
        )
        assertTrue(
            WorldEditSelectionBridge.buildMissingSelectionMessage(
                WorldEditSelectionResult.NotSelected
            ).contains("WorldEdit")
        )
        assertTrue(
            WorldEditSelectionBridge.buildMissingSelectionMessage(
                WorldEditSelectionResult.Unavailable
            ).contains("/winter setup wand")
        )
    }

    @Test
    fun `supports both modern x y z and legacy getX getY getZ BlockVector3 methods`() {
        val modern = ModernBlockVec(-3, 64, 12)
        val modernResult = WorldEditSelectionBridge.readBlockVector3(
            modern,
            WorldEditSelectionBridge.findCoordMethod(ModernBlockVec::class.java, "x", "getX"),
            WorldEditSelectionBridge.findCoordMethod(ModernBlockVec::class.java, "y", "getY"),
            WorldEditSelectionBridge.findCoordMethod(ModernBlockVec::class.java, "z", "getZ")
        )
        assertEquals(Triple(-3, 64, 12), modernResult)

        val legacy = LegacyBlockVec(15, 70, -8)
        val legacyResult = WorldEditSelectionBridge.readBlockVector3(
            legacy,
            WorldEditSelectionBridge.findCoordMethod(LegacyBlockVec::class.java, "x", "getX"),
            WorldEditSelectionBridge.findCoordMethod(LegacyBlockVec::class.java, "y", "getY"),
            WorldEditSelectionBridge.findCoordMethod(LegacyBlockVec::class.java, "z", "getZ")
        )
        assertEquals(Triple(15, 70, -8), legacyResult)
    }

    @Test
    fun `formatBox displays min and max coordinates`() {
        assertEquals(
            "(-10, 60, -20) 〜 (10, 90, 20)",
            WorldEditSelectionBridge.formatBox(BoundingBox3i.of(10, 90, 20, -10, 60, -20))
        )
    }
}
