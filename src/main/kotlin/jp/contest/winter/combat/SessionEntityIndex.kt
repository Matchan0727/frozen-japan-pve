package jp.contest.winter.combat

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent
import jp.contest.winter.api.PdcKeys
import jp.contest.winter.core.SessionDrops
import jp.contest.winter.display.DefaultDisplayFacade
import org.bukkit.Bukkit
import org.bukkit.entity.*
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.persistence.PersistentDataType
import java.util.UUID

/** 生成コールバックの後でタグを確認する。走査対象はロード済みの自プラグイン製のみ。 */
internal class SessionEntityIndex(private val display: DefaultDisplayFacade) : Listener {
    private val pending = mutableSetOf<Entity>()
    private val tracked = linkedMapOf<UUID, Entity>()
    private val sessionPattern = Regex("session-[0-9a-f]{8}")

    fun bootstrap() {
        for (world in Bukkit.getWorlds()) world.entities.forEach(::observe)
    }

    private fun observe(entity: Entity) {
        if (entity is Display || entity is Interaction || entity is Item || entity is Projectile ||
            entity is Mob) pending.add(entity)
    }

    @EventHandler
    fun added(event: EntityAddToWorldEvent) = observe(event.entity)

    @EventHandler
    fun removed(event: EntityRemoveFromWorldEvent) {
        pending.remove(event.entity)
        tracked.remove(event.entity.uniqueId)
    }

    private fun collect() {
        for (entity in pending) {
            if (entity.isValid && entity.persistentDataContainer.has(PdcKeys.SESSION_ID, PersistentDataType.STRING)) {
                tracked[entity.uniqueId] = entity
            }
        }
        pending.clear()
    }

    fun items(world: org.bukkit.World): List<Item> {
        collect()
        return tracked.values.filterIsInstance<Item>().filter { it.world == world }
    }

    fun counts(): Pair<Int, Int> {
        collect()
        return tracked.values.count { it is Item } to tracked.values.count { it is Display }
    }

    fun sweep(session: String, enemies: Set<UUID>, ending: Boolean = false) {
        collect()
        val owned = display.combatDisplayIds()
        val loot = mutableListOf<Item>()
        val discard = mutableListOf<Entity>()
        for ((id, entity) in tracked) {
            val data = entity.persistentDataContainer
            val sid = data.get(PdcKeys.SESSION_ID, PersistentDataType.STRING) ?: continue
            if (!sessionPattern.matches(sid)) continue
            val orphan = when (entity) {
                is Projectile -> data.has(PdcKeys.PROJECTILE_ID) && id !in display.projectiles
                is Mob -> data.has(PdcKeys.ENEMY_TYPE) && id !in enemies
                is Display -> data.has(DefaultDisplayFacade.KEY_COMBAT_DISPLAY) && id !in owned
                else -> false
            }
            if (entity is Mob && !data.has(PdcKeys.ENEMY_TYPE)) continue
            if (entity is Projectile && !data.has(PdcKeys.PROJECTILE_ID)) continue
            if (ending || sid != session || orphan) discard.add(entity)
            else if (entity is Item && SessionDrops.isEnemyDrop(entity)) {
                if (entity.ticksLived >= 900) discard.add(entity) else loot.add(entity)
            }
        }
        if (loot.size > 80) discard.addAll(loot.sortedByDescending { it.ticksLived }.take(loot.size - 80))
        discard.forEach { it.remove() }
    }
}
