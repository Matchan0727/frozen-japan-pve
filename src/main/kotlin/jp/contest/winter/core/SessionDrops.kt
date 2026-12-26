package jp.contest.winter.core

import jp.contest.winter.api.PdcKeys
import jp.contest.winter.skill.ItemFactory
import org.bukkit.World
import org.bukkit.entity.Item
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.ItemMergeEvent
import org.bukkit.event.entity.ItemSpawnEvent
import org.bukkit.event.world.EntitiesLoadEvent
import org.bukkit.persistence.PersistentDataType

internal class SessionDrops(
    private val stageWorlds: () -> Collection<World>,
    private val activeSession: () -> String?
) : Listener {
    private val worldsWithDrops = mutableSetOf<World>()

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onSpawn(event: ItemSpawnEvent) {
        val session = activeSession() ?: return
        val world = event.entity.world
        if (world !in stageWorlds()) return
        worldsWithDrops.add(world)
        mark(event.entity, session)
    }

    @EventHandler(ignoreCancelled = true)
    fun onMerge(event: ItemMergeEvent) {
        // セッション外の既存ドロップへ混ざると、終了時に片方だけを回収できない。
        if (sessionOf(event.entity) != sessionOf(event.target)) event.isCancelled = true
    }

    @EventHandler
    fun onLoad(event: EntitiesLoadEvent) {
        if (event.world !in stageWorlds()) return
        val session = activeSession()
        event.entities.filterIsInstance<Item>().forEach {
            val tag = sessionOf(it)
            if ((tag != null && tag != session) || (session == null && isGameItem(it))) it.remove()
        }
    }

    fun cleanup() {
        (worldsWithDrops + stageWorlds()).forEach { world ->
            world.getEntitiesByClass(Item::class.java).forEach(::removeGameDrop)
        }
        worldsWithDrops.clear()
    }

    companion object {
        fun mark(item: Item, session: String) {
            item.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, session)
            // チャンクが終了処理より先にアンロードされてもディスクへ残さない。
            item.isPersistent = false
        }

        fun removeGameDrop(item: Item) {
            if (sessionOf(item) != null || isGameItem(item)) item.remove()
        }

        private fun sessionOf(item: Item) =
            item.persistentDataContainer.get(PdcKeys.SESSION_ID, PersistentDataType.STRING)

        private fun isGameItem(item: Item): Boolean {
            val stack = item.itemStack
            return stack.persistentDataContainer.has(PdcKeys.ITEM_ID) ||
                ItemFactory.isStarterTool(stack) || ItemFactory.isYaminabe(stack)
        }
    }
}
