package jp.contest.winter.ui.dialog

import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.GameConfig
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.MapStageService
import jp.contest.winter.api.PdcKeys
import jp.contest.winter.api.SessionService
import jp.contest.winter.api.StationType
import jp.contest.winter.api.TemperatureService
import jp.contest.winter.api.WinterService
import jp.contest.winter.skill.SkillServiceImpl
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.World
import org.bukkit.entity.Interaction
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.player.PlayerToggleSneakEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.persistence.PersistentDataType
import java.util.UUID

/**
 * 大囲炉裏（拠点管理盤）・ゲート温度計（耐寒診断）・氷漬けスニーク（SOS）の
 * Dialog 起動導線を管理するコントローラ。
 */
class DialogStationController(
    private val configProvider: () -> GameConfig,
    private val dashboardAnchorProvider: () -> AnchorPoint?,
    private val sessionProvider: () -> SessionService,
    private val mapStageService: MapStageService,
    private val temperatureService: TemperatureService,
    private val skillService: SkillServiceImpl,
    private val dialogService: DialogService
) : WinterService, Listener {

    private val config: GameConfig get() = configProvider()
    private val dashboardOnlyKey = NamespacedKey(PdcKeys.NAMESPACE, "winter_dashboard_only")
    private val spawnedEntityIds = mutableListOf<UUID>()
    private val lastSosOpenMillis = mutableMapOf<UUID, Long>()

    override fun onEnable() {
        mapStageService.registerBlackoutHook(
            id = "winter_dialog_stations",
            priority = 55
        ) { _, _, targetWorld ->
            spawnAll(targetWorld, sessionProvider().sessionId)
        }
    }

    override fun onDisable() {
        mapStageService.unregisterBlackoutHook("winter_dialog_stations")
        despawnAll()
    }

    fun spawnAll(world: World, sessionId: String) {
        despawnAll()

        // 大囲炉裏（拠点管理盤 Interaction）
        val hearthLoc = config.mapAnchors.hearth.toLocation(world)
        val hearthEntity = world.spawn(hearthLoc, Interaction::class.java) { entity ->
            entity.interactionWidth = 1.8f
            entity.interactionHeight = 1.6f
            entity.isResponsive = true
            entity.isPersistent = false
            entity.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionId)
            entity.persistentDataContainer.set(PdcKeys.STATION_TYPE, PersistentDataType.STRING, StationType.HEARTH.name)
            entity.persistentDataContainer.set(PdcKeys.STATION_ID, PersistentDataType.STRING, "hearth_main")
        }
        spawnedEntityIds.add(hearthEntity.uniqueId)

        // 専用の拠点管理盤（設置されている場合）
        val dashAnchor = dashboardAnchorProvider()
        if (dashAnchor != null) {
            val dashLoc = dashAnchor.toLocation(world)
            val dashEntity = world.spawn(dashLoc, Interaction::class.java) { entity ->
                entity.interactionWidth = 1.4f
                entity.interactionHeight = 1.8f
                entity.isResponsive = true
                entity.isPersistent = false
                entity.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionId)
                entity.persistentDataContainer.set(PdcKeys.STATION_TYPE, PersistentDataType.STRING, StationType.HEARTH.name)
                entity.persistentDataContainer.set(PdcKeys.STATION_ID, PersistentDataType.STRING, "base_dashboard")
                entity.persistentDataContainer.set(dashboardOnlyKey, PersistentDataType.BYTE, 1.toByte())
            }
            spawnedEntityIds.add(dashEntity.uniqueId)
        }

        // ゲート温度計（耐寒診断 Interaction）
        for (anchor in config.mapAnchors.gateThermometers) {
            val loc = anchor.point.toLocation(world)
            val entity = world.spawn(loc, Interaction::class.java) { interaction ->
                interaction.interactionWidth = 1.2f
                interaction.interactionHeight = 2.0f
                interaction.isResponsive = true
                interaction.isPersistent = false
                interaction.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionId)
                interaction.persistentDataContainer.set(
                    PdcKeys.STATION_TYPE,
                    PersistentDataType.STRING,
                    StationType.GATE_THERMOMETER.name
                )
                interaction.persistentDataContainer.set(PdcKeys.STATION_ID, PersistentDataType.STRING, anchor.id)
            }
            spawnedEntityIds.add(entity.uniqueId)
        }
    }

    fun despawnAll() {
        spawnedEntityIds.forEach { Bukkit.getEntity(it)?.remove() }
        spawnedEntityIds.clear()
    }

    @EventHandler(priority = EventPriority.NORMAL)
    fun onStationInteract(event: PlayerInteractEntityEvent) {
        if (event.hand != EquipmentSlot.HAND) return
        val entity = event.rightClicked as? Interaction ?: return
        val typeRaw = entity.persistentDataContainer.get(PdcKeys.STATION_TYPE, PersistentDataType.STRING) ?: return
        val player = event.player

        if (temperatureService.isFrozen(player.uniqueId)) {
            openSosRateLimited(player)
            return
        }

        when (typeRaw) {
            StationType.HEARTH.name -> {
                val isDashboardOnly = entity.persistentDataContainer.get(dashboardOnlyKey, PersistentDataType.BYTE) == 1.toByte()
                if (isDashboardOnly) {
                    event.isCancelled = true
                    dialogService.openBaseDashboard(player)
                    return
                }
                val held = player.inventory.itemInMainHand
                val itemId = skillService.identifyItem(held)
                val holdingFirewood = itemId == ItemId.FIREWOOD ||
                    held.type == Material.OAK_LOG || held.type == Material.SPRUCE_LOG
                if (!holdingFirewood) {
                    event.isCancelled = true
                    dialogService.openBaseDashboard(player)
                }
            }
            StationType.GATE_THERMOMETER.name -> {
                event.isCancelled = true
                dialogService.openColdDiagnosis(player)
            }
        }
    }

    @EventHandler
    fun onFrozenSneak(event: PlayerToggleSneakEvent) {
        if (!event.isSneaking) return
        val player = event.player
        if (!temperatureService.isFrozen(player.uniqueId)) return
        openSosRateLimited(player)
    }

    private fun openSosRateLimited(player: Player) {
        val now = System.currentTimeMillis()
        val last = lastSosOpenMillis[player.uniqueId] ?: 0L
        if (now - last < 800L) return
        lastSosOpenMillis[player.uniqueId] = now
        dialogService.openFrozenSos(player)
    }
}
