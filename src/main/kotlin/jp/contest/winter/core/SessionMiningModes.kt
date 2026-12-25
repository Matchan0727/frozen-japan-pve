package jp.contest.winter.core

import org.bukkit.GameMode
import java.util.UUID

/** アドベンチャーでは通常の採掘が BlockBreakEvent に届かないため、試合中だけ切り替える。 */
internal class SessionMiningModes {
    private val switched = mutableSetOf<UUID>()

    fun sync(id: UUID, current: GameMode, playing: Boolean, change: (GameMode) -> Boolean): Boolean {
        if (playing) {
            if (current != GameMode.ADVENTURE) return true
            if (!change(GameMode.SURVIVAL)) return false
            switched.add(id)
            return true
        }
        return !switched.remove(id) || current != GameMode.SURVIVAL || change(GameMode.ADVENTURE)
    }
}
