package jp.contest.winter.core

import jp.contest.winter.api.PdcKeys
import jp.contest.winter.skill.ItemFactory
import org.bukkit.Location
import org.bukkit.NamespacedKey
import org.bukkit.inventory.ItemStack
import org.bukkit.World
import org.bukkit.entity.Item
import org.bukkit.entity.Player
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
        if (sessionOf(event.entity) != sessionOf(event.target) ||
            isOverflow(event.entity) != isOverflow(event.target) ||
            isEnemyDrop(event.entity) != isEnemyDrop(event.target) ||
            isBossReward(event.entity) != isBossReward(event.target)
        ) event.isCancelled = true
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
        private val overflowKey = NamespacedKey(PdcKeys.NAMESPACE, "item_reward_overflow")

        fun stamp(stack: ItemStack, sessionId: String) {
            stack.editPersistentDataContainer { data ->
                data.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionId)
            }
        }

        fun isCurrent(stack: ItemStack?, sessionId: String?) =
            belongsToSession(stack?.persistentDataContainer?.get(PdcKeys.SESSION_ID, PersistentDataType.STRING), sessionId)

        internal fun belongsToSession(origin: String?, current: String?) = origin == null || origin == current

        fun drop(world: World, location: Location, stack: ItemStack, sessionId: String) {
            world.dropItem(location, stack) { item -> tagOverflow(item, sessionId) }
        }

        fun tagOverflow(item: Item, sessionId: String) {
            mark(item, sessionId)
            item.persistentDataContainer.set(overflowKey, PersistentDataType.BYTE, 1.toByte())
        }

        fun clearOverflow(world: World, sessionId: String) {
            rewardsIn(world, sessionId).forEach(Item::remove)
        }

        fun migrateOverflow(from: World, to: World, fallback: Location, sessionId: String) {
            if (from == to) return
            for (item in rewardsIn(from, sessionId)) {
                val destination = item.location
                destination.world = to
                val usable = destination.blockY in to.minHeight until to.maxHeight &&
                    to.isChunkLoaded(destination.blockX shr 4, destination.blockZ shr 4) &&
                    to.worldBorder.isInside(destination) && destination.block.isPassable
                item.teleport(if (usable) destination else fallback)
            }
        }

        private fun rewardsIn(world: World, sessionId: String) = world.getEntitiesByClass(Item::class.java).filter { item ->
            isOverflow(item) && sessionOf(item) == sessionId
        }

        private fun isOverflow(item: Item) = item.persistentDataContainer.has(overflowKey, PersistentDataType.BYTE)

        // 戦闘終了で消す通常の戦利品と、次の節へ引き継ぐ報酬を区別する。
        private val enemyKey = NamespacedKey(PdcKeys.NAMESPACE, "winter_enemy_drop")
        internal fun isEnemyDrop(item: Item) = item.persistentDataContainer.has(enemyKey, PersistentDataType.BYTE)

        fun dropCarriedLoot(world: World, location: Location, stack: ItemStack, sessionId: String) {
            world.dropItem(location, stack) { item ->
                tagOverflow(item, sessionId)
                item.persistentDataContainer.set(enemyKey, PersistentDataType.BYTE, 1.toByte())
            }
        }

        fun dropEnemyItem(world: World, location: Location, stack: ItemStack, sessionId: String) {
            world.dropItemNaturally(location, stack) { item ->
                mark(item, sessionId)
                item.persistentDataContainer.set(enemyKey, PersistentDataType.BYTE, 1.toByte())
            }
        }

        // 雪鬼の報酬。撃破直後に立春へ移るため、拾い残した分は消さずに参加者へ配る。
        private val bossKey = NamespacedKey(PdcKeys.NAMESPACE, "winter_boss_reward")
        private fun isBossReward(item: Item) = item.persistentDataContainer.has(bossKey, PersistentDataType.BYTE)

        fun dropBossReward(world: World, location: Location, stack: ItemStack, sessionId: String) {
            world.dropItemNaturally(location, stack) { item ->
                mark(item, sessionId)
                item.persistentDataContainer.set(bossKey, PersistentDataType.BYTE, 1.toByte())
            }
        }

        fun takeBossRewards(world: World, sessionId: String): List<ItemStack> =
            world.getEntitiesByClass(Item::class.java)
                .filter { isBossReward(it) && sessionOf(it) == sessionId }
                .map { item -> item.itemStack.clone().also { item.remove() } }

        /** [stacks] を順番に配り、入り切らない分は手持ちに空きがある次の人へ回す。 */
        fun share(stacks: List<ItemStack>, players: List<Player>) {
            if (players.isEmpty()) return
            stacks.forEachIndexed { index, stack ->
                var rest = listOf(stack)
                for (offset in players.indices) {
                    val player = players[(index + offset) % players.size]
                    rest = rest.flatMap { player.inventory.addItem(it).values }
                    if (rest.isEmpty()) break
                }
            }
        }

        fun clearEnemyDrops(world: World, sessionId: String?): Int {
            val drops = world.getEntitiesByClass(Item::class.java).filter {
                isEnemyDrop(it) && !isOverflow(it) && (sessionId == null || sessionOf(it) == sessionId)
            }
            drops.forEach(Item::remove)
            return drops.size
        }

        fun mark(item: Item, session: String) {
            if (sessionOf(item) == session) return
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
