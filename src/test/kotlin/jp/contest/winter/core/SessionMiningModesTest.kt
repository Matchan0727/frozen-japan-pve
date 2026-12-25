package jp.contest.winter.core

import org.bukkit.GameMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

class SessionMiningModesTest {
    private val modes = SessionMiningModes()
    private val id = UUID.randomUUID()

    @Test
    fun adventureCanMineDuringPlayAndReturnsOnExitAndAfterRejoin() {
        var mode = GameMode.ADVENTURE
        repeat(2) {
            assertTrue(modes.sync(id, mode, true) { mode = it; true })
            assertEquals(GameMode.SURVIVAL, mode)
            assertTrue(modes.sync(id, mode, true) { error("節の切替で再変更しない") })
            assertTrue(modes.sync(id, mode, false) { mode = it; true })
            assertEquals(GameMode.ADVENTURE, mode)
        }
    }

    @Test
    fun preservesOtherPlayersAndManualGameModeChanges() {
        assertFalse(modes.sync(id, GameMode.ADVENTURE, true) { false })
        assertTrue(modes.sync(id, GameMode.SURVIVAL, false) { error("拒否された変更は戻さない") })
        assertTrue(modes.sync(id, GameMode.ADVENTURE, true) { it == GameMode.SURVIVAL })
        for (mode in listOf(GameMode.SURVIVAL, GameMode.CREATIVE, GameMode.SPECTATOR)) {
            val other = UUID.randomUUID()
            assertTrue(modes.sync(other, mode, true) { error("元のモードを維持する") })
            assertTrue(modes.sync(other, mode, false) { error("別の参加者を変更しない") })
        }
        assertTrue(modes.sync(id, GameMode.CREATIVE, false) { error("管理者の変更を維持する") })
        assertTrue(modes.sync(id, GameMode.SURVIVAL, false) { error("終了後の記録を持ち越さない") })
    }
}
