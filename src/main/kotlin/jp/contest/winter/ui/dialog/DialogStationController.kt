package jp.contest.winter.ui.dialog

import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.BaseDefenseService
import jp.contest.winter.api.GameConfig
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.MapStageService
import jp.contest.winter.api.PdcKeys
import jp.contest.winter.api.SessionService
import jp.contest.winter.api.StationType
import jp.contest.winter.api.TemperatureService
import jp.contest.winter.api.WinterService
import jp.contest.winter.skill.SkillServiceImpl
import jp.contest.winter.ui.hud.UiGlyphs
import jp.contest.winter.ui.hud.HudLayout
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Bukkit
import org.bukkit.Color
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.World
import org.bukkit.entity.Display
import org.bukkit.entity.Entity
import org.bukkit.entity.Interaction
import org.bukkit.entity.Player
import org.bukkit.entity.TextDisplay
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.player.PlayerToggleSneakEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.scheduler.BukkitTask
import java.util.UUID
import kotlin.math.roundToInt

/**
 * 大囲炉裏・拠点管理盤・ゲート温度計の Interaction + 頭上 TextDisplay および
 * 氷漬けスニーク（SOS）の Dialog 起動導線を管理するコントローラ。
 */
class DialogStationController(
    private val plugin: JavaPlugin,
    private val configProvider: () -> GameConfig,
    private val dashboardAnchorProvider: () -> AnchorPoint?,
    private val sessionProvider: () -> SessionService,
    private val baseDefenseProvider: () -> BaseDefenseService,
    private val mapStageService: MapStageService,
    private val temperatureService: TemperatureService,
    private val skillService: SkillServiceImpl,
    private val dialogService: DialogService
) : WinterService, Listener {

    private val config: GameConfig get() = configProvider()
    private val mm = MiniMessage.miniMessage()
    private val dashboardOnlyKey = NamespacedKey(PdcKeys.NAMESPACE, "winter_dashboard_only")

    private val spawnedEntities = mutableListOf<Entity>()
    private val spawnedEntityIds = mutableListOf<UUID>()

    private var hearthTextRef: TextDisplay? = null
    private var hearthTextId: UUID? = null
    private var lastHearthKey: String = ""

    private data class ThermometerLabel(
        val id: String,
        val location: Location,
        var ref: TextDisplay?,
        val entityId: UUID,
        var lastKey: String = ""
    )

    private val thermometerLabels = mutableListOf<ThermometerLabel>()
    private val lastSosOpenMillis = mutableMapOf<UUID, Long>()
    private var updateTask: BukkitTask? = null

    override fun onEnable() {
        mapStageService.registerBlackoutHook(
            id = "winter_dialog_stations",
            priority = 55
        ) { _, _, targetWorld ->
            spawnAll(targetWorld, sessionProvider().sessionId)
        }
        updateTask = Bukkit.getScheduler().runTaskTimer(
            plugin,
            Runnable { updateDisplaysIfDirty() },
            10L,
            10L
        )
    }

    override fun onDisable() {
        updateTask?.cancel()
        updateTask = null
        mapStageService.unregisterBlackoutHook("winter_dialog_stations")
        despawnAll()
    }

    fun spawnAll(world: World, sessionId: String) {
        despawnAll()

        // 1. 大囲炉裏（Interaction + 頭上ステータス TextDisplay）
        val hearthLoc = config.mapAnchors.hearth.toLocation(world)
        hearthLoc.chunk.load(true)
        val hearthEntity = world.spawn(hearthLoc, Interaction::class.java) { entity ->
            entity.interactionWidth = 1.8f
            entity.interactionHeight = 1.6f
            entity.isResponsive = true
            entity.isPersistent = false
            entity.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionId)
            entity.persistentDataContainer.set(PdcKeys.STATION_TYPE, PersistentDataType.STRING, StationType.HEARTH.name)
            entity.persistentDataContainer.set(PdcKeys.STATION_ID, PersistentDataType.STRING, "hearth_main")
        }
        track(hearthEntity)

        val (hearthComp, hearthKey) = buildHearthComponent()
        val hearthTd = world.spawn(hearthLoc.clone().add(0.0, 2.25, 0.0), TextDisplay::class.java) { td ->
            td.text(hearthComp)
            td.backgroundColor = Color.fromARGB(0, 0, 0, 0)
            td.billboard = Display.Billboard.VERTICAL
            td.viewRange = 1.8f
            td.isShadowed = true
            td.isPersistent = false
            td.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionId)
        }
        track(hearthTd)
        hearthTextRef = hearthTd
        hearthTextId = hearthTd.uniqueId
        lastHearthKey = hearthKey

        // 2. 専用の拠点管理盤（設置されている場合）
        val dashAnchor = dashboardAnchorProvider()
        if (dashAnchor != null) {
            val dashLoc = dashAnchor.toLocation(world)
            dashLoc.chunk.load(true)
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
            track(dashEntity)

            val dashComp = Component.empty()
                .append(UiGlyphs.glyph(UiGlyphs.ICON_SHIELD))
                .append(mm.deserialize(" <aqua><bold>拠点管理・技術クラフト</bold></aqua>\n<yellow>右クリックで管理画面を開く</yellow>"))
            val dashTd = world.spawn(dashLoc.clone().add(0.0, 2.05, 0.0), TextDisplay::class.java) { td ->
                td.text(dashComp)
                td.backgroundColor = Color.fromARGB(0, 0, 0, 0)
                td.billboard = Display.Billboard.VERTICAL
                td.viewRange = 1.25f
                td.isShadowed = true
                td.isPersistent = false
                td.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionId)
            }
            track(dashTd)
        }

        // 3. ゲート温度計（耐寒診断 Interaction + 気温表示 TextDisplay）
        val stage = sessionProvider().currentStage
        for (anchor in config.mapAnchors.gateThermometers) {
            val loc = anchor.point.toLocation(world)
            loc.chunk.load(true)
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
            track(entity)

            val tempC = temperatureService.getAmbientTemperature(loc, stage).roundToInt()
            val (thermoComp, thermoKey) = buildThermometerComponent(tempC)
            val thermoTd = world.spawn(loc.clone().add(0.0, 2.15, 0.0), TextDisplay::class.java) { td ->
                td.text(thermoComp)
                td.backgroundColor = Color.fromARGB(0, 0, 0, 0)
                td.billboard = Display.Billboard.VERTICAL
                td.viewRange = 1.25f
                td.isShadowed = true
                td.isPersistent = false
                td.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionId)
            }
            track(thermoTd)
            thermometerLabels.add(
                ThermometerLabel(
                    id = anchor.id,
                    location = loc,
                    ref = thermoTd,
                    entityId = thermoTd.uniqueId,
                    lastKey = thermoKey
                )
            )
        }
    }

    fun updateDisplaysIfDirty() {
        val hearthTd = hearthTextRef?.takeIf { it.isValid }
            ?: hearthTextId?.let { Bukkit.getEntity(it) as? TextDisplay }
        if (hearthTd != null) {
            hearthTextRef = hearthTd
            val (comp, key) = buildHearthComponent()
            if (key != lastHearthKey) {
                lastHearthKey = key
                hearthTd.text(comp)
            }
        }

        if (thermometerLabels.isNotEmpty()) {
            val stage = sessionProvider().currentStage
            for (label in thermometerLabels) {
                val td = label.ref?.takeIf { it.isValid }
                    ?: (Bukkit.getEntity(label.entityId) as? TextDisplay)
                    ?: continue
                label.ref = td
                val tempC = temperatureService.getAmbientTemperature(label.location, stage).roundToInt()
                val (comp, key) = buildThermometerComponent(tempC)
                if (key != label.lastKey) {
                    label.lastKey = key
                    td.text(comp)
                }
            }
        }
    }

    private fun buildHearthComponent(): Pair<Component, String> {
        val bd = baseDefenseProvider()
        val hp = bd.hearthHp.roundToInt()
        val maxHp = bd.hearthMaxHp.roundToInt().coerceAtLeast(1)
        val ratio = (bd.hearthHp / bd.hearthMaxHp.coerceAtLeast(1.0)).coerceIn(0.0, 1.0)
        val danger = bd.hearthHp > 0.0 && ratio < 0.30
        val key = "$hp/$maxHp|$danger"
        val dangerBadge = if (danger) mm.deserialize(" <red><bold>[! 危険]</bold></red>") else Component.empty()
        val comp = Component.empty()
            .append(UiGlyphs.glyph(UiGlyphs.ICON_FLAME))
            .append(mm.deserialize(" <gold><bold>【大囲炉裏】</bold></gold> <white>$hp/$maxHp</white>\n"))
            .append(UiGlyphs.barHearth(ratio))
            .append(dangerBadge)
            .append(mm.deserialize("\n<yellow>右クリック: 拠点管理 / 薪をくべる</yellow>"))
        return comp to key
    }

    private fun buildThermometerComponent(tempC: Int): Pair<Component, String> {
        val tempColor = when {
            tempC >= 5 -> "<gold>"
            tempC >= 0 -> "<green>"
            tempC >= -12 -> "<aqua>"
            else -> "<blue>"
        }
        val closeColor = tempColor.replace("<", "</")
        val comp = Component.empty()
            .append(UiGlyphs.glyph(UiGlyphs.ICON_THERMOMETER))
            .append(mm.deserialize(" <aqua><bold>【ゲート温度計】</bold></aqua> ${tempColor}${tempC}℃${closeColor}\n").font(HudLayout.textFont))
            .append(mm.deserialize("<gray>右クリックで耐寒診断</gray>"))
        return comp to "temp:$tempC"
    }

    private fun track(entity: Entity) {
        spawnedEntities.add(entity)
        spawnedEntityIds.add(entity.uniqueId)
    }

    fun despawnAll() {
        spawnedEntities.forEach { it.remove() }
        spawnedEntities.clear()
        spawnedEntityIds.forEach { Bukkit.getEntity(it)?.remove() }
        spawnedEntityIds.clear()
        hearthTextRef = null
        hearthTextId = null
        lastHearthKey = ""
        thermometerLabels.clear()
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
