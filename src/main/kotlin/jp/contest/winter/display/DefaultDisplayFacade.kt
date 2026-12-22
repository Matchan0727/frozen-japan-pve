package jp.contest.winter.display

import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.DisplayFacade
import jp.contest.winter.api.EnemyType
import jp.contest.winter.api.PdcKeys
import jp.contest.winter.api.StationStateSnapshot
import jp.contest.winter.api.StationType
import jp.contest.winter.api.StationView
import net.kyori.adventure.text.Component
import org.bukkit.Bukkit
import org.bukkit.Color
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.Particle
import org.bukkit.Sound
import org.bukkit.World
import org.bukkit.block.data.BlockData
import org.bukkit.entity.BlockDisplay
import org.bukkit.entity.Display
import org.bukkit.entity.Entity
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.entity.TextDisplay
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.potion.PotionEffect
import org.bukkit.potion.PotionEffectType
import org.bukkit.scheduler.BukkitTask
import org.bukkit.util.Transformation
import org.bukkit.util.Vector
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.UUID

/**
 * DisplayEntity / InteractionEntity / 頭上 TextDisplay 統合ファサード。
 * 伸びるお餅拘束と飛び道具追従 BlockDisplay の補間を単一の 2tick 共有タスクで駆動する。
 */
class DefaultDisplayFacade(
    private val plugin: JavaPlugin
) : DisplayFacade {

    companion object {
        const val KEY_COMBAT_DISPLAY_RAW = "winter_combat_display"
        val KEY_COMBAT_DISPLAY: NamespacedKey = NamespacedKey(PdcKeys.NAMESPACE, KEY_COMBAT_DISPLAY_RAW)
    }

    private class RealStationView(
        override val stationId: String,
        override val type: StationType
    ) : StationView {
        var lastAnchor: AnchorPoint? = null
        var lastState: StationStateSnapshot? = null
        private var textDisplayId: UUID? = null
        private var textDisplayRef: TextDisplay? = null

        override fun spawn(world: World, anchor: AnchorPoint, sessionId: String, state: StationStateSnapshot) {
            despawn()
            lastAnchor = anchor
            lastState = state
            val loc = anchor.toLocation(world)
            loc.chunk.load(true)
            val textLoc = loc.clone().add(0.0, 2.05, 0.0)
            val comp = buildComponent(state)
            val display = world.spawn(textLoc, TextDisplay::class.java) { td ->
                td.text(comp)
                td.backgroundColor = Color.fromARGB(0, 0, 0, 0)
                td.billboard = Display.Billboard.VERTICAL
                td.viewRange = if (type == StationType.HEARTH) 1.8f else 1.25f
                td.isShadowed = true
                td.isPersistent = false
                td.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionId)
            }
            textDisplayId = display.uniqueId
            textDisplayRef = display
        }

        override fun updateStatus(state: StationStateSnapshot) {
            if (state == lastState) return
            lastState = state
            val td = textDisplayRef?.takeIf { it.isValid }
                ?: textDisplayId?.let { Bukkit.getEntity(it) as? TextDisplay }
                ?: return
            textDisplayRef = td
            td.text(buildComponent(state))
        }

        override fun despawn() {
            textDisplayRef?.remove()
            textDisplayId?.let { Bukkit.getEntity(it)?.remove() }
            textDisplayRef = null
            textDisplayId = null
        }

        private fun buildComponent(state: StationStateSnapshot): Component {
            var comp = Component.empty()
                .append(state.title)
                .append(Component.newline())
                .append(state.statusLine)
            if (state.warningBadge != null) {
                comp = comp.append(Component.newline()).append(state.warningBadge)
            }
            return comp
        }
    }

    private data class ActiveMochiTether(
        val targetId: UUID,
        val displayId: UUID,
        val anchor: Location,
        var remainingTicks: Int,
        val isBoss: Boolean,
        val sessionId: String,
        var ticksElapsed: Int = 0
    )

    private data class ProjectileVisual(
        val displayId: UUID,
        val halfScale: Float,
        val trailSnow: Boolean
    )

    private val stations = linkedMapOf<String, RealStationView>()
    private val overheadPlates = linkedMapOf<UUID, Component>()
    private val activeMochis = linkedMapOf<UUID, ActiveMochiTether>()
    private val bossLastTetherMillis = mutableMapOf<UUID, Long>()
    private val projectileVisuals = linkedMapOf<UUID, ProjectileVisual>()

    private var interpTask: BukkitTask? = null

    override fun onEnable() {
        startInterpolationTask()
    }

    override fun onDisable() {
        stopInterpolationTask()
        clearCombatDisplays()
        despawnAllStations()
        overheadPlates.clear()
    }

    private fun startInterpolationTask() {
        stopInterpolationTask()
        interpTask = Bukkit.getScheduler().runTaskTimer(
            plugin,
            Runnable { tickTwoTickLoop() },
            2L,
            2L
        )
    }

    private fun stopInterpolationTask() {
        interpTask?.cancel()
        interpTask = null
    }

    override fun spawnOrUpdateStation(
        world: World,
        anchor: AnchorPoint,
        state: StationStateSnapshot
    ): StationView {
        val view = stations.getOrPut(state.stationId) {
            RealStationView(state.stationId, state.type)
        }
        if (view.lastAnchor != anchor) {
            view.spawn(world, anchor, "station", state)
        } else {
            view.updateStatus(state)
        }
        return view
    }

    override fun getStation(stationId: String): StationView? = stations[stationId]

    override fun respawnAllStationsInWorld(targetWorld: World, sessionId: String) {
        stations.values.forEach { view ->
            val anchor = view.lastAnchor ?: return@forEach
            val state = view.lastState ?: return@forEach
            view.spawn(targetWorld, anchor, sessionId, state)
        }
    }

    override fun despawnAllStations() {
        stations.values.forEach { it.despawn() }
        stations.clear()
    }

    override fun updateOverheadPlate(targetEntityId: UUID, text: Component) {
        overheadPlates[targetEntityId] = text
    }

    override fun removeOverheadPlate(targetEntityId: UUID) {
        overheadPlates.remove(targetEntityId)
    }

    fun canApplyMochiToBoss(bossId: UUID, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val last = bossLastTetherMillis[bossId] ?: return true
        return (nowMillis - last) >= MochiStretchMath.BOSS_IMMUNITY_MILLIS
    }

    fun recordBossMochiApplied(bossId: UUID, nowMillis: Long = System.currentTimeMillis()) {
        bossLastTetherMillis[bossId] = nowMillis
    }

    fun getActiveStretchingMochiCount(): Int = activeMochis.size

    override fun spawnStretchingMochi(origin: Location, targetEntity: Entity, durationTicks: Int, sessionId: String) {
        val world = origin.world ?: return
        if (durationTicks <= 0 || !targetEntity.isValid || targetEntity.isDead) return

        // 同じ敵に既存の餅アンカーがあれば即差し替え（二重表示防止）
        activeMochis.remove(targetEntity.uniqueId)?.let { old ->
            Bukkit.getEntity(old.displayId)?.remove()
        }

        val isBoss = targetEntity.persistentDataContainer.get(PdcKeys.ENEMY_TYPE, PersistentDataType.STRING) ==
            EnemyType.SNOW_ONI.name

        val anchorLoc = Location(world, origin.x, origin.y, origin.z, 0f, 0f)
        val attachOffsetY = (targetEntity.height * 0.45).coerceAtMost(2.4)
        val dx = targetEntity.location.x - anchorLoc.x
        val dy = (targetEntity.location.y + attachOffsetY) - anchorLoc.y
        val dz = targetEntity.location.z - anchorLoc.z
        val initialTf = MochiStretchMath.computeStretchTransform(dx, dy, dz)

        val display = world.spawn(anchorLoc, BlockDisplay::class.java) { entity ->
            entity.block = Material.WHITE_CONCRETE.createBlockData()
            entity.isPersistent = false
            entity.interpolationDelay = 0
            entity.interpolationDuration = 2
            entity.transformation = Transformation(
                initialTf.translation,
                initialTf.leftRotation,
                initialTf.scale,
                Quaternionf()
            )
            entity.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionId)
            entity.persistentDataContainer.set(KEY_COMBAT_DISPLAY, PersistentDataType.STRING, "mochi_tether")
        }

        activeMochis[targetEntity.uniqueId] = ActiveMochiTether(
            targetId = targetEntity.uniqueId,
            displayId = display.uniqueId,
            anchor = anchorLoc,
            remainingTicks = durationTicks,
            isBoss = isBoss,
            sessionId = sessionId,
            ticksElapsed = 0
        )

        world.playSound(anchorLoc, Sound.ENTITY_SLIME_JUMP, 0.8f, 1.25f)
        world.spawnParticle(Particle.SNOWFLAKE, anchorLoc.clone().add(0.0, 0.25, 0.0), 6, 0.18, 0.15, 0.18, 0.02)
    }

    /**
     * 飛び道具に追従する BlockDisplay（餅弾・雪鬼の大型雪塊）をアタッチする。
     */
    fun attachProjectileDisplay(
        projectile: Entity,
        blockData: BlockData,
        scale: Float,
        sessionId: String,
        trailSnow: Boolean = true
    ) {
        val world = projectile.world
        val half = (scale * 0.5f).coerceAtLeast(0.05f)
        val spawnLoc = Location(world, projectile.location.x, projectile.location.y, projectile.location.z, 0f, 0f)
        val display = world.spawn(spawnLoc, BlockDisplay::class.java) { entity ->
            entity.block = blockData
            entity.isPersistent = false
            entity.interpolationDelay = 0
            entity.interpolationDuration = 2
            entity.transformation = Transformation(
                Vector3f(-half, -half, -half),
                Quaternionf(),
                Vector3f(scale, scale, scale),
                Quaternionf()
            )
            entity.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionId)
            entity.persistentDataContainer.set(KEY_COMBAT_DISPLAY, PersistentDataType.STRING, "projectile_visual")
        }
        projectileVisuals[projectile.uniqueId] = ProjectileVisual(
            displayId = display.uniqueId,
            halfScale = half,
            trailSnow = trailSnow
        )
    }

    fun removeProjectileDisplay(projectileId: UUID) {
        val visual = projectileVisuals.remove(projectileId) ?: return
        Bukkit.getEntity(visual.displayId)?.remove()
    }

    private fun tickTwoTickLoop() {
        updateStretchingMochis()
        updateProjectileVisuals()
    }

    private fun updateStretchingMochis() {
        if (activeMochis.isEmpty()) return
        val iterator = activeMochis.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next().value
            entry.remainingTicks -= 2
            entry.ticksElapsed += 2

            val target = Bukkit.getEntity(entry.targetId)
            val display = Bukkit.getEntity(entry.displayId) as? BlockDisplay
            if (
                entry.remainingTicks <= 0 ||
                target == null ||
                !target.isValid ||
                target.isDead ||
                target.world != entry.anchor.world ||
                display == null ||
                !display.isValid
            ) {
                display?.remove()
                iterator.remove()
                continue
            }

            val attachOffsetY = (target.height * 0.45).coerceAtMost(2.4)
            val tx = target.location.x
            val ty = target.location.y + attachOffsetY
            val tz = target.location.z
            val tf = MochiStretchMath.computeStretchTransform(
                dx = tx - entry.anchor.x,
                dy = ty - entry.anchor.y,
                dz = tz - entry.anchor.z
            )

            display.interpolationDelay = 0
            display.interpolationDuration = 2
            display.transformation = Transformation(
                tf.translation,
                tf.leftRotation,
                tf.scale,
                Quaternionf()
            )

            if (target is LivingEntity) {
                target.addPotionEffect(
                    PotionEffect(
                        PotionEffectType.SLOWNESS,
                        10,
                        if (entry.isBoss) 0 else 1,
                        false,
                        false,
                        false
                    )
                )
            }

            val pullVel = MochiStretchMath.computeRubberPullVelocity(
                dxToTarget = target.location.x - entry.anchor.x,
                dyToTarget = target.location.y - entry.anchor.y,
                dzToTarget = target.location.z - entry.anchor.z,
                currentVx = target.velocity.x,
                currentVy = target.velocity.y,
                currentVz = target.velocity.z,
                isBoss = entry.isBoss
            )
            if (pullVel != null) {
                target.velocity = Vector(pullVel.x.toDouble(), pullVel.y.toDouble(), pullVel.z.toDouble())
                if (entry.ticksElapsed % 8 == 0) {
                    val world = entry.anchor.world
                    val mid = Location(
                        world,
                        (entry.anchor.x + tx) * 0.5,
                        (entry.anchor.y + ty) * 0.5,
                        (entry.anchor.z + tz) * 0.5
                    )
                    val pitch = (1.2f + ((tf.distance - 2.2) * 0.15).toFloat()).coerceIn(1.15f, 1.7f)
                    world.playSound(mid, Sound.ENTITY_SLIME_JUMP, 0.75f, pitch)
                    world.spawnParticle(Particle.CLOUD, mid, 2, 0.12, 0.12, 0.12, 0.01)
                    world.spawnParticle(Particle.SNOWFLAKE, mid, 3, 0.15, 0.15, 0.15, 0.02)
                }
            }
        }
    }

    private fun updateProjectileVisuals() {
        if (projectileVisuals.isEmpty()) return
        val iterator = projectileVisuals.entries.iterator()
        while (iterator.hasNext()) {
            val (projId, vis) = iterator.next()
            val proj = Bukkit.getEntity(projId)
            val display = Bukkit.getEntity(vis.displayId) as? BlockDisplay
            if (
                proj == null ||
                !proj.isValid ||
                proj.isDead ||
                display == null ||
                !display.isValid ||
                proj.world != display.world
            ) {
                display?.remove()
                iterator.remove()
                continue
            }

            display.teleport(
                Location(proj.world, proj.location.x, proj.location.y, proj.location.z, 0f, 0f)
            )
            if (vis.trailSnow) {
                proj.world.spawnParticle(Particle.SNOWFLAKE, proj.location, 2, 0.08, 0.08, 0.08, 0.01)
                proj.world.spawnParticle(Particle.CLOUD, proj.location, 1, 0.04, 0.04, 0.04, 0.005)
            }
        }
    }

    /**
     * 設置物（鍋・布団・修復資材置き場等）を残したまま、戦闘用の伸びるお餅・飛び道具 Display のみを一括削除する。
     */
    fun clearCombatDisplays(sessionId: String? = null): Int {
        var removed = 0

        val mochiIter = activeMochis.entries.iterator()
        while (mochiIter.hasNext()) {
            val tether = mochiIter.next().value
            if (sessionId == null || tether.sessionId == sessionId) {
                Bukkit.getEntity(tether.displayId)?.let {
                    it.remove()
                    removed++
                }
                mochiIter.remove()
            }
        }

        val projIter = projectileVisuals.entries.iterator()
        while (projIter.hasNext()) {
            val vis = projIter.next().value
            val display = Bukkit.getEntity(vis.displayId)
            if (display != null) {
                val tagged = display.persistentDataContainer.get(PdcKeys.SESSION_ID, PersistentDataType.STRING)
                if (sessionId == null || tagged == sessionId) {
                    display.remove()
                    removed++
                    projIter.remove()
                }
            } else {
                projIter.remove()
            }
        }

        if (sessionId == null) {
            bossLastTetherMillis.clear()
        } else {
            bossLastTetherMillis.keys.removeIf { Bukkit.getEntity(it) == null }
        }

        for (world in Bukkit.getWorlds()) {
            for (entity in world.entities) {
                if (entity is Player) continue
                val pdc = entity.persistentDataContainer
                if (!pdc.has(KEY_COMBAT_DISPLAY, PersistentDataType.STRING)) continue
                val taggedSession = pdc.get(PdcKeys.SESSION_ID, PersistentDataType.STRING)
                if (sessionId == null || taggedSession == sessionId) {
                    entity.remove()
                    removed++
                }
            }
        }
        return removed
    }

    override fun cleanupSessionEntities(sessionId: String?): Int {
        activeMochis.values.forEach { Bukkit.getEntity(it.displayId)?.remove() }
        activeMochis.clear()
        projectileVisuals.values.forEach { Bukkit.getEntity(it.displayId)?.remove() }
        projectileVisuals.clear()
        bossLastTetherMillis.clear()

        var removed = 0
        for (world in Bukkit.getWorlds()) {
            for (entity in world.entities) {
                if (entity is Player) continue
                val pdc = entity.persistentDataContainer
                val taggedSession = pdc.get(PdcKeys.SESSION_ID, PersistentDataType.STRING) ?: continue
                if (sessionId == null || taggedSession == sessionId) {
                    entity.remove()
                    removed++
                }
            }
        }
        overheadPlates.clear()
        return removed
    }
}
