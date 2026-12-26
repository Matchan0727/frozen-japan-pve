package jp.contest.winter.display.bettermodel

import org.bukkit.Location
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

class NoOpModelBridgeTest {

    @Test
    fun `no-op bridge returns safe fallbacks without throwing`() {
        val bridge: ModelBridge = NoOpModelBridge
        val randomId = UUID.randomUUID()
        val loc = Location(null, 0.0, 64.0, 0.0)

        assertFalse(bridge.isAvailable)
        assertFalse(bridge.isModelLoaded("yukioni"))
        assertTrue(bridge.getLoadedModelIds().isEmpty())
        assertTrue(bridge.getModelAnimationNames("yukioni").isEmpty())
        assertFalse(bridge.hasEntityModel(randomId))
        assertNull(bridge.getAttachedModelId(randomId))
        assertFalse(bridge.setEntityModelGlow(randomId, true))
        assertFalse(bridge.spawnPropModel("test", loc, "firewood_bundle", 0f))
        assertDoesNotThrow { bridge.movePropModel("test", loc, 90f) }
        assertFalse(bridge.hasPropModel("test"))
        assertNull(bridge.getPropModelId("test"))
        assertFalse(bridge.removePropModel("test"))
        assertTrue(bridge.getActivePropKeys().isEmpty())
        assertFalse(bridge.playAnimation("test", "idle", loop = true, forceRestart = false))
        assertFalse(bridge.stopAnimation("test", "idle"))
        assertFalse(bridge.detachModel(randomId))
        assertDoesNotThrow { bridge.purgeWorldTrackers("world_shiwasu") }
        assertDoesNotThrow { bridge.clearAll() }
    }
}
