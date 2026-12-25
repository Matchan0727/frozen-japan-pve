package jp.contest.winter

import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents
import jp.contest.winter.api.BaseDefenseService
import jp.contest.winter.api.CombatService
import jp.contest.winter.api.DisplayFacade
import jp.contest.winter.api.GameConfig
import jp.contest.winter.api.HudService
import jp.contest.winter.api.MapStageService
import jp.contest.winter.api.SessionService
import jp.contest.winter.api.SkillService
import jp.contest.winter.api.TemperatureService
import jp.contest.winter.api.WeaponRegistry
import jp.contest.winter.api.WinterService
import jp.contest.winter.api.WinterServices
import jp.contest.winter.combat.AllySummonService
import jp.contest.winter.combat.CombatServiceImpl
import jp.contest.winter.combat.DefaultWeaponRegistry
import jp.contest.winter.combat.KotatsuTrapService
import jp.contest.winter.combat.MochiLauncherHandler
import jp.contest.winter.combat.WeaponUseListener
import jp.contest.winter.cooking.MochiUsuStation
import jp.contest.winter.cooking.NabeStationService
import jp.contest.winter.core.SessionServiceImpl
import jp.contest.winter.core.SleepController
import jp.contest.winter.core.WinterCommand
import jp.contest.winter.display.DefaultDisplayFacade
import jp.contest.winter.display.HearthVisualService
import jp.contest.winter.display.bettermodel.BetterModelAssetDeployer
import jp.contest.winter.display.bettermodel.ModelBridge
import jp.contest.winter.display.bettermodel.ModelBridgeFactory
import jp.contest.winter.display.bettermodel.ModelConfig
import jp.contest.winter.display.bettermodel.ModelConfigLoader
import jp.contest.winter.display.bettermodel.NoOpModelBridge
import jp.contest.winter.resourcepack.ResourcePackService
import jp.contest.winter.setup.LobbyItemController
import jp.contest.winter.setup.MapConfigManager
import jp.contest.winter.setup.SetupDialog
import jp.contest.winter.setup.SetupWandController
import jp.contest.winter.skill.ItemUseListener
import jp.contest.winter.skill.SkillServiceImpl
import jp.contest.winter.temp.TemperatureServiceImpl
import jp.contest.winter.ui.dialog.DialogService
import jp.contest.winter.ui.dialog.DialogStationController
import jp.contest.winter.ui.hud.HudServiceImpl
import jp.contest.winter.world.BaseDefenseServiceImpl
import jp.contest.winter.world.ChunkTicketRegistry
import jp.contest.winter.world.HearthTemplateManager
import jp.contest.winter.world.MapStageServiceImpl
import jp.contest.winter.world.SnowVehicleService
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Bukkit
import org.bukkit.World
import org.bukkit.plugin.java.JavaPlugin

class DefaultWinterServices(
    private val configProvider: () -> GameConfig,
    override val session: SessionService,
    override val mapStage: MapStageService,
    override val baseDefense: BaseDefenseService,
    override val temperature: TemperatureService,
    override val skill: SkillService,
    override val weaponRegistry: WeaponRegistry,
    override val combat: CombatService,
    override val hud: HudService,
    override val display: DisplayFacade
) : WinterServices {
    override val config: GameConfig
        get() = configProvider()
    fun orderedServices(): List<WinterService> = listOf(
        hud,
        display,
        skill,
        weaponRegistry,
        mapStage,
        baseDefense,
        temperature,
        combat,
        session
    )
}

class WinterPlugin : JavaPlugin() {

    lateinit var services: WinterServices
        private set

    private lateinit var serviceContainer: DefaultWinterServices
    private lateinit var sessionImpl: SessionServiceImpl
    private lateinit var baseDefenseImpl: BaseDefenseServiceImpl
    private lateinit var temperatureImpl: TemperatureServiceImpl
    private lateinit var hudImpl: HudServiceImpl
    private lateinit var skillImpl: SkillServiceImpl
    private lateinit var nabeStationService: NabeStationService
    private lateinit var mochiUsuStation: MochiUsuStation
    private lateinit var dialogService: DialogService
    private lateinit var dialogStationController: DialogStationController
    private lateinit var sleepController: SleepController
    private lateinit var mapConfigManager: MapConfigManager
    private lateinit var setupWandController: SetupWandController
    private lateinit var setupDialog: SetupDialog
    private lateinit var lobbyItemController: LobbyItemController
    private lateinit var resourcePackService: ResourcePackService
    private lateinit var kotatsuTrapService: KotatsuTrapService
    private lateinit var allySummonService: AllySummonService
    private lateinit var snowVehicleService: SnowVehicleService
    private lateinit var hearthTemplateManager: HearthTemplateManager
    private lateinit var hearthVisualService: HearthVisualService
    private lateinit var chunkTickets: ChunkTicketRegistry
    private lateinit var modelAssetDeployer: BetterModelAssetDeployer
    private var startupChangedModelIds: Set<String> = emptySet()
    private var modelBridge: ModelBridge = NoOpModelBridge
    private var modelConfig: ModelConfig = ModelConfig.EMPTY
    private var disabling: Boolean = false

    override fun onLoad() {
        modelAssetDeployer = BetterModelAssetDeployer(this)
        startupChangedModelIds = modelAssetDeployer.deploy().changedModelIds
    }

    override fun onEnable() {
        val mm = MiniMessage.miniMessage()
        mapConfigManager = MapConfigManager(this)
        val configProvider: () -> GameConfig = { mapConfigManager.currentConfig }

        lateinit var sessionRef: SessionServiceImpl
        lateinit var temperatureRef: TemperatureServiceImpl
        val sessionProxy = object : SessionService {
            override val sessionId: String get() = sessionRef.sessionId
            override val phase get() = sessionRef.phase
            override val currentStage get() = sessionRef.currentStage
            override val selectedPreset get() = sessionRef.selectedPreset
            override val activePresetEntry get() = sessionRef.activePresetEntry
            override val remainingSeconds get() = sessionRef.remainingSeconds
            override fun selectPreset(preset: jp.contest.winter.api.TimePreset) = sessionRef.selectPreset(preset)
            override fun applyCustomSettings(entry: jp.contest.winter.api.PresetEntry) = sessionRef.applyCustomSettings(entry)
            override fun startSession(initiator: org.bukkit.entity.Player?) = sessionRef.startSession(initiator)
            override fun endSession(resultPhase: jp.contest.winter.api.GamePhase) = sessionRef.endSession(resultPhase)
            override fun resetToLobby() = sessionRef.resetToLobby()
            override fun getParticipants() = sessionRef.getParticipants()
            override fun setSleeping(playerId: java.util.UUID, sleeping: Boolean) = sessionRef.setSleeping(playerId, sleeping)
            override fun isSleeping(playerId: java.util.UUID) = sessionRef.isSleeping(playerId)
            override fun getSleepStatus() = sessionRef.getSleepStatus()
            override fun forceAdvanceStage() = sessionRef.forceAdvanceStage()
        }

        modelConfig = ModelConfigLoader.load(this)
        modelBridge = ModelBridgeFactory.create(this)
        logger.info(
            "Loaded models.yml: enemies=${modelConfig.enemies.size}, props=${modelConfig.props.size}, " +
                "betterModelAvailable=${modelBridge.isAvailable}"
        )

        val displayFacade = DefaultDisplayFacade(this)
        displayFacade.defaultSessionIdProvider = { sessionRef.sessionId }
        displayFacade.modelBridge = modelBridge
        displayFacade.modelConfig = modelConfig
        chunkTickets = ChunkTicketRegistry(this)
        lateinit var hudRef: HudServiceImpl
        lateinit var allySummonRef: AllySummonService
        val skillService = SkillServiceImpl(this) { hudRef }
        skillImpl = skillService
        val weaponRegistry = DefaultWeaponRegistry(skillService)
        lateinit var baseDefenseRef: BaseDefenseServiceImpl
        val hudService = HudServiceImpl(
            plugin = this,
            configProvider = configProvider,
            sessionProvider = { sessionRef },
            baseDefenseProvider = { baseDefenseRef },
            temperatureProvider = { temperatureRef },
            weaponRegistry = weaponRegistry,
            skillService = skillService,
            allyCountProvider = { allySummonRef.getActiveCounts() }
        )
        hudRef = hudService
        val mapStageService = MapStageServiceImpl(this, configProvider, hudService) {
            mapConfigManager.spawns.run { bandits + oni }
        }
        mapStageService.onWorldLeaving = { oldWorldName ->
            if (::setupWandController.isInitialized) setupWandController.stopPreviews()
            modelBridge.purgeWorldTrackers(oldWorldName)
        }
        val baseDefenseService = BaseDefenseServiceImpl(this, configProvider, mapStageService, skillService)
        baseDefenseService.modelBridge = modelBridge
        baseDefenseService.modelConfig = modelConfig
        baseDefenseService.hearthRegionProvider = { mapConfigManager.hearthRegion }
        baseDefenseService.presetProvider = { sessionRef.selectedPreset }
        baseDefenseService.participantCountProvider = {
            sessionRef.getParticipants().size.takeIf { it > 0 } ?: Bukkit.getOnlinePlayers().size.coerceAtLeast(1)
        }
        baseDefenseRef = baseDefenseService
        hearthTemplateManager = HearthTemplateManager(this)
        hearthVisualService = HearthVisualService(
            plugin = this,
            sessionProvider = { sessionRef },
            mapStageService = mapStageService,
            baseDefenseService = baseDefenseService,
            hudService = hudService,
            templateManager = hearthTemplateManager
        )

        val temperatureService = TemperatureServiceImpl(
            plugin = this,
            configProvider = configProvider,
            sessionService = sessionProxy,
            mapStageService = mapStageService,
            baseDefenseService = baseDefenseService,
            skillService = skillService,
            hudService = hudService
        )
        temperatureRef = temperatureService
        val combatService = CombatServiceImpl(
            spawnPoints = { mapConfigManager.spawns },
            plugin = this,
            configProvider = configProvider,
            sessionService = sessionProxy,
            mapStageService = mapStageService,
            baseDefenseService = baseDefenseService,
            temperatureService = temperatureService,
            skillService = skillService,
            hudService = hudService,
            displayFacade = displayFacade,
            onSnowOniDefeated = { sessionRef.onSnowOniDefeated() }
        )
        kotatsuTrapService = KotatsuTrapService(
            sessionProvider = { sessionRef },
            mapStageService = mapStageService,
            temperatureService = temperatureService,
            skillService = skillService,
            hudService = hudService,
            displayFacade = displayFacade
        )
        combatService.setGateNegotiationEnabled(mapConfigManager.gateNegotiationEnabled)
        mapConfigManager.onGateNegotiationChanged = combatService::setGateNegotiationEnabled
        combatService.modelBridge = modelBridge
        combatService.modelConfig = modelConfig
        combatService.hearthRegionProvider = { mapConfigManager.hearthRegion }
        allySummonService = AllySummonService(
            configProvider = configProvider,
            sessionProvider = { sessionRef },
            mapStageService = mapStageService,
            baseDefenseService = baseDefenseService,
            temperatureService = temperatureService,
            skillService = skillService,
            hudService = hudService,
            displayFacade = displayFacade
        )
        allySummonRef = allySummonService
        allySummonService.isSleepingInKotatsuProvider = { enemyId -> kotatsuTrapService.isEnemySleeping(enemyId) }
        combatService.kotatsuTrapService = kotatsuTrapService
        combatService.allySummonService = allySummonService
        kotatsuTrapService.chunkTickets = chunkTickets
        allySummonService.chunkTickets = chunkTickets
        temperatureService.extraHeatProvider = { loc -> kotatsuTrapService.getWarmthBonusAt(loc) }

        snowVehicleService = SnowVehicleService(
            plugin = this,
            configProvider = configProvider,
            garageAnchorProvider = { mapConfigManager.garageAnchor },
            sessionProvider = { sessionRef },
            mapStageService = mapStageService,
            baseDefenseService = baseDefenseService,
            temperatureService = temperatureService,
            skillService = skillService,
            hudService = hudService
        )
        temperatureService.extraPlayerResistanceProvider = { player ->
            snowVehicleService.getWarmthBonusForPlayer(player.uniqueId)
        }
        snowVehicleService.chunkTickets = chunkTickets

        sessionImpl = SessionServiceImpl(
            plugin = this,
            configProvider = configProvider,
            mapStageService = mapStageService,
            baseDefenseService = baseDefenseService,
            temperatureService = temperatureService,
            combatService = combatService,
            hudService = hudService,
            displayFacade = displayFacade
        )
        sessionRef = sessionImpl
        baseDefenseService.stats = sessionImpl.stats
        temperatureService.stats = sessionImpl.stats
        combatService.stats = sessionImpl.stats
        baseDefenseImpl = baseDefenseService
        temperatureImpl = temperatureService
        hudImpl = hudService
        sleepController = SleepController(configProvider, sessionImpl, temperatureService)
        sessionImpl.sleepController = sleepController

        mochiUsuStation = MochiUsuStation(
            anchorProvider = { mapConfigManager.mochiUsuAnchor },
            sessionProvider = { sessionImpl },
            mapStageService = mapStageService,
            skillService = skillService,
            chunkTickets = chunkTickets
        )
        nabeStationService = NabeStationService(
            plugin = this,
            configProvider = configProvider,
            sessionProvider = { sessionImpl },
            mapStageService = mapStageService,
            baseDefenseService = baseDefenseService,
            skillService = skillService,
            mochiUsuStation = mochiUsuStation
        )
        mochiUsuStation.stats = sessionImpl.stats
        nabeStationService.stats = sessionImpl.stats
        dialogService = DialogService(
            plugin = this,
            combat = combatService,
            configManager = mapConfigManager,
            sessionProvider = { sessionImpl },
            baseDefenseProvider = { baseDefenseService },
            temperatureProvider = { temperatureService },
            skillProvider = { skillService },
            allySummonProvider = { allySummonService },
            snowVehicleProvider = { snowVehicleService },
            setupValidator = { mapConfigManager.validate() }
        )
        sessionImpl.onShowResult = { player, result -> dialogService.openResult(player, result) }
        snowVehicleService.openCargoDialogCallback = { player, vehicleId ->
            dialogService.openVehicleCargo(player, vehicleId)
        }
        dialogStationController = DialogStationController(
            plugin = this,
            configProvider = configProvider,
            dashboardAnchorProvider = { mapConfigManager.dashboardAnchor },
            sessionProvider = { sessionImpl },
            baseDefenseProvider = { baseDefenseService },
            mapStageService = mapStageService,
            temperatureService = temperatureService,
            skillService = skillService,
            dialogService = dialogService
        )
        setupWandController = SetupWandController(this, mapConfigManager) {
            sessionImpl.phase == jp.contest.winter.api.GamePhase.LOBBY
        }
        setupDialog = SetupDialog(mapConfigManager, setupWandController)
        lobbyItemController = LobbyItemController({ sessionImpl }, dialogService)
        resourcePackService = ResourcePackService(this)

        mapConfigManager.onSpawnsChanged = setupWandController.visualizer::refresh
        mapConfigManager.onConfigChanged = { targetWorld ->
            setupWandController.visualizer.refresh()
            mapStageService.onConfigReloaded()
            baseDefenseService.reloadDestructibles()
            val world = targetWorld ?: mapStageService.getWorld(sessionImpl.currentStage)
            if (world != null) {
                nabeStationService.syncAnchorsAndRespawn(world, sessionImpl.sessionId)
                mochiUsuStation.spawn(world, sessionImpl.sessionId)
                dialogStationController.spawnAll(world, sessionImpl.sessionId)
                baseDefenseService.spawnRepairDepotInteraction(world)
                sleepController.spawnFutonInteractions(world, sessionImpl.sessionId)
                snowVehicleService.spawnGarageStation(world, sessionImpl.sessionId)
                hearthVisualService.rebuildInWorld(world, sessionImpl.sessionId, applyTemplate = false)
            }
        }

        val itemUseListener = ItemUseListener(
            skillService = skillService,
            temperatureService = temperatureService,
            baseDefenseService = baseDefenseService
        )

        val mochiLauncherHandler = MochiLauncherHandler(
            sessionService = sessionProxy,
            skillService = skillService,
            temperatureService = temperatureService,
            hudService = hudService,
            displayFacade = displayFacade
        )
        val weaponUseListener = WeaponUseListener(weaponRegistry, skillService)

        fun spawnAllBaseStations(world: World, sid: String) {
            baseDefenseService.bindSessionContext(sid) { mapStageService.getWorld(sessionImpl.currentStage) }
            nabeStationService.syncAnchorsAndRespawn(world, sid)
            mochiUsuStation.spawn(world, sid)
            dialogStationController.spawnAll(world, sid)
            baseDefenseService.spawnRepairDepotInteraction(world)
            sleepController.spawnFutonInteractions(world, sid)
            snowVehicleService.spawnGarageStation(world, sid)
            hearthVisualService.rebuildInWorld(world, sid, applyTemplate = true)
        }

        sessionImpl.beforeSessionStart = {
            setupWandController.stopPreviews()
            val warnings = mapConfigManager.spawns.warnings(mapConfigManager.currentConfig.mapAnchors)
            for (warning in warnings) {
                logger.warning(warning)
                server.onlinePlayers.filter { it.isOp || it.hasPermission("winter.admin") }.forEach {
                    it.sendMessage(net.kyori.adventure.text.Component.text("⚠ $warning", net.kyori.adventure.text.format.NamedTextColor.RED))
                }
            }
        }
        sessionImpl.onSessionStarted = { startWorld, sid ->
            lobbyItemController.removeFromAllOnline()
            // 前試合の大鍋の具材・完成品、料理/技術スキル Lv を持ち越さない
            nabeStationService.resetAll()
            mochiUsuStation.reset()
            skillService.resetAllSkills()
            nabeStationService.syncAnchorsAndRespawn(startWorld, sid)
            mochiUsuStation.spawn(startWorld, sid)
            dialogStationController.spawnAll(startWorld, sid)
            snowVehicleService.spawnGarageStation(startWorld, sid)
            hearthVisualService.rebuildInWorld(startWorld, sid, applyTemplate = true)
        }
        sessionImpl.onSessionStopped = {
            mochiLauncherHandler.resetAll()
            kotatsuTrapService.clearAll()
            allySummonService.clearAll()
            snowVehicleService.clearAll()
            combatService.clearAllCombatEntities()
            nabeStationService.resetAll()
            nabeStationService.despawnAll()
            mochiUsuStation.reset()
            mochiUsuStation.despawn()
            skillService.resetAllSkills()
            dialogStationController.despawnAll()
            modelBridge.clearAll()
            chunkTickets.releaseAll()
            if (!disabling) {
                // 前試合で作成したカスタム装備・武器・車両・設置キット等を整理してからロビーアイテムを配布
                Bukkit.getOnlinePlayers().forEach { skillService.removeSessionItems(it) }
                lobbyItemController.giveToAllOnline()
            }
        }
        sessionImpl.onSessionEnded = {
            // 敗北・クリア後は味方NPC・こたつ・車両も撤去し、試合外でのトースト継続を防ぐ
            kotatsuTrapService.clearAll()
            allySummonService.clearAll()
            snowVehicleService.clearAll()
            combatService.clearAllCombatEntities()
            mochiUsuStation.despawn()
            modelBridge.clearAll()
            chunkTickets.releaseAll()
        }
        sessionImpl.onLobbyStationsRespawn = { lobbyWorld, sid ->
            spawnAllBaseStations(lobbyWorld, sid)
        }

        baseDefenseImpl.onBarricadeBroken = { brokenCount ->
            hudImpl.pushToast(
                mm.deserialize("<yellow>柵が破壊された！（破損箇所: ${brokenCount}）</yellow>"),
                jp.contest.winter.api.ToastPriority.EVENT,
                60L
            )
        }
        baseDefenseImpl.onHearthDanger = { hp, maxHp ->
            hudImpl.pushToast(
                mm.deserialize("<red><bold>大囲炉裏が危険！（残り ${hp.toInt()}/${maxHp.toInt()}）</bold></red>"),
                jp.contest.winter.api.ToastPriority.CRITICAL,
                80L
            )
        }
        baseDefenseImpl.onHearthLevelUp = { newLevel, spec, isDebug ->
            if (!isDebug && spec.upgradeBlessingDurationSec > 0 && spec.upgradeBlessingResistBonus > 0.0) {
                temperatureImpl.grantHearthBlessingToAll(
                    bonusResistanceC = spec.upgradeBlessingResistBonus,
                    durationSeconds = spec.upgradeBlessingDurationSec
                )
            }
            val activeWorld = mapStageService.getWorld(sessionImpl.currentStage)
            if (activeWorld != null) {
                hearthVisualService.playLevelUpBurst(activeWorld, newLevel, spec, isDebug)
            }
        }
        baseDefenseImpl.onHearthUpgradesReloaded = {
            hearthVisualService.updateOverheadTextIfDirty()
            hudImpl.tickUpdate()
        }

        // 第1号武器: お餅ランチャーをデフォルト登録
        weaponRegistry.register(mochiLauncherHandler)

        serviceContainer = DefaultWinterServices(
            configProvider = configProvider,
            session = sessionImpl,
            mapStage = mapStageService,
            baseDefense = baseDefenseService,
            temperature = temperatureService,
            skill = skillService,
            weaponRegistry = weaponRegistry,
            combat = combatService,
            hud = hudService,
            display = displayFacade
        )
        services = serviceContainer

        serviceContainer.orderedServices().forEach { it.onEnable() }
        kotatsuTrapService.onEnable()
        allySummonService.onEnable()
        snowVehicleService.onEnable()
        nabeStationService.onEnable()
        mochiUsuStation.onEnable()
        dialogStationController.onEnable()
        hearthVisualService.onEnable()
        setupWandController.onEnable()
        resourcePackService.onEnable()

        server.pluginManager.registerEvents(displayFacade, this)
        server.pluginManager.registerEvents(sessionImpl, this)
        server.pluginManager.registerEvents(baseDefenseImpl, this)
        server.pluginManager.registerEvents(sleepController, this)
        server.pluginManager.registerEvents(temperatureImpl, this)
        server.pluginManager.registerEvents(hudImpl, this)
        server.pluginManager.registerEvents(dialogService, this)
        server.pluginManager.registerEvents(itemUseListener, this)
        server.pluginManager.registerEvents(weaponUseListener, this)
        server.pluginManager.registerEvents(combatService, this)
        server.pluginManager.registerEvents(kotatsuTrapService, this)
        server.pluginManager.registerEvents(allySummonService, this)
        server.pluginManager.registerEvents(snowVehicleService, this)
        server.pluginManager.registerEvents(nabeStationService, this)
        server.pluginManager.registerEvents(mochiUsuStation, this)
        server.pluginManager.registerEvents(dialogStationController, this)
        server.pluginManager.registerEvents(setupWandController, this)
        server.pluginManager.registerEvents(lobbyItemController, this)
        server.pluginManager.registerEvents(resourcePackService, this)

        lifecycleManager.registerEventHandler(LifecycleEvents.COMMANDS) { event ->
            WinterCommand.register(
                event.registrar(),
                services,
                sessionImpl,
                baseDefenseImpl,
                temperatureImpl,
                hudImpl,
                sleepController,
                skillImpl,
                nabeStationService,
                mochiUsuStation,
                dialogService,
                mapConfigManager,
                setupWandController,
                setupDialog,
                combatService,
                resourcePackService,
                kotatsuTrapService,
                allySummonService,
                snowVehicleService,
                modelBridge,
                modelConfig,
                modelAssetDeployer,
                ::requestBetterModelReload,
                hearthVisualService,
                hearthTemplateManager
            )
        }

        // 起動直後に残留エンティティを掃除し、ロビー状態でも拠点ステーションと TextDisplay を即表示
        Bukkit.getScheduler().runTask(
            this,
            Runnable {
                displayFacade.cleanupSessionEntities()
                combatService.despawnAllEnemies()
                val initialWorld = mapStageService.getWorld(sessionImpl.currentStage)
                if (initialWorld != null) {
                    spawnAllBaseStations(initialWorld, sessionImpl.sessionId)
                }
            }
        )

        val changedModelIds = startupChangedModelIds
        startupChangedModelIds = emptySet()
        if (changedModelIds.isNotEmpty() && server.pluginManager.isPluginEnabled("BetterModel")) {
            server.scheduler.runTaskLater(this, Runnable {
                val missingIds = changedModelIds - modelBridge.getLoadedModelIds()
                if (missingIds.isNotEmpty()) {
                    logger.info("BetterModel の起動時読み込みを再試行します。未ロード: ${missingIds.joinToString()}")
                    requestBetterModelReload()
                }
            }, 40L)
        }

        logger.info("FrozenJapanPvE enabled. (preset=${mapConfigManager.currentConfig.presets.defaultPreset})")
    }

    private fun requestBetterModelReload(): Boolean {
        if (!server.pluginManager.isPluginEnabled("BetterModel")) return false
        return try {
            server.dispatchCommand(server.consoleSender, "bm reload").also { dispatched ->
                if (!dispatched) logger.warning("BetterModel の再読み込みコマンドを実行できませんでした。")
            }
        } catch (e: Exception) {
            logger.warning("BetterModel の再読み込みコマンドを実行できませんでした: ${e.message}")
            false
        }
    }

    override fun onDisable() {
        if (!::serviceContainer.isInitialized) return
        disabling = true
        // 1. 他サービスがまだ有効なうちにセッションを停止（ロビー用ステーションの再生成は行わない）
        if (::sessionImpl.isInitialized) sessionImpl.shutdownForDisable()
        // 2. 拡張サービスを停止
        if (::setupWandController.isInitialized) setupWandController.onDisable()
        if (::nabeStationService.isInitialized) nabeStationService.onDisable()
        if (::mochiUsuStation.isInitialized) mochiUsuStation.onDisable()
        if (::dialogStationController.isInitialized) dialogStationController.onDisable()
        if (::hearthVisualService.isInitialized) hearthVisualService.onDisable()
        if (::resourcePackService.isInitialized) resourcePackService.onDisable()
        if (::kotatsuTrapService.isInitialized) kotatsuTrapService.onDisable()
        if (::allySummonService.isInitialized) allySummonService.onDisable()
        if (::snowVehicleService.isInitialized) snowVehicleService.onDisable()
        if (::sleepController.isInitialized) sleepController.despawnFutonInteractions()
        if (::baseDefenseImpl.isInitialized) baseDefenseImpl.despawnRepairDepot()
        // 3. コアサービスを逆順停止した後、最後に残留エンティティを一括掃除
        val ordered = serviceContainer.orderedServices()
        for (i in ordered.lastIndex downTo 0) {
            ordered[i].onDisable()
        }
        serviceContainer.display.cleanupSessionEntities()
        serviceContainer.combat.despawnAllEnemies()
        modelBridge.clearAll()
        if (::chunkTickets.isInitialized) chunkTickets.releaseAll()
        logger.info("FrozenJapanPvE disabled.")
    }
}
