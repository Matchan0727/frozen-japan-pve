package jp.contest.winter.core

import jp.contest.winter.api.CombatService
import jp.contest.winter.api.DisplayFacade
import jp.contest.winter.api.FadeStyle
import jp.contest.winter.api.GameConfig
import jp.contest.winter.api.GamePhase
import jp.contest.winter.api.HudService
import jp.contest.winter.api.PresetEntry
import jp.contest.winter.api.SeasonStage
import jp.contest.winter.api.SessionService
import jp.contest.winter.api.SleepStatus
import jp.contest.winter.api.TemperatureService
import jp.contest.winter.api.TimePreset
import jp.contest.winter.api.ToastPriority
import jp.contest.winter.world.BaseDefenseServiceImpl
import jp.contest.winter.world.MapStageServiceImpl
import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.title.Title
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.Particle
import org.bukkit.Sound
import org.bukkit.World
import org.bukkit.attribute.Attribute
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerChangedWorldEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.scheduler.BukkitTask
import java.util.UUID
import java.time.Duration

/**
 * セッション進行・制限時間・就寝遷移・第3節雪鬼撃破→立春クリア・敗北処理を統括するサービス。
 */
class SessionServiceImpl(
    private val plugin: JavaPlugin,
    private val configProvider: () -> GameConfig,
    private val mapStageService: MapStageServiceImpl,
    private val baseDefenseService: BaseDefenseServiceImpl,
    private val temperatureService: TemperatureService,
    private val combatService: CombatService,
    private val hudService: HudService,
    private val displayFacade: DisplayFacade
) : SessionService, Listener {

    private val config: GameConfig get() = configProvider()

    private val mm = MiniMessage.miniMessage()

    var sleepController: SleepController? = null
    var downedIdsProvider: () -> Set<UUID> = { emptySet() }
    internal var recoverBeforeStart: (() -> Boolean)? = null
    internal var setupInProgress: (() -> Boolean)? = null
    internal var deferReplayUntilRecovered: ((() -> Unit) -> Boolean)? = null
    var beforeSessionStart: (() -> Unit)? = null
    internal var onWorldTick: ((Long) -> Unit)? = null
    var onSessionStarted: ((World, String) -> Unit)? = null
    var onSessionStopped: (() -> Unit)? = null
    var onSessionEnded: ((GamePhase) -> Unit)? = null
    var onLobbyStationsRespawn: ((World, String) -> Unit)? = null
    internal val stats = SessionStatsTracker()
    private val miningModes = SessionMiningModes()
    internal var onShowResult: ((Player, SessionResultSnapshot) -> Unit)? = null
    private val resultLifecycle = ResultLifecycle { ticks, task ->
        val pending = Bukkit.getScheduler().runTaskLater(plugin, Runnable { task() }, ticks)
        pending::cancel
    }
    private val resultShown = mutableSetOf<UUID>()
    private var resultReady = false

    private var runtimeSettings: CoreRuntimeSettings = CoreRuntimeSettings()
    private var tickTask: BukkitTask? = null
    private var halfSecondCounter: Int = 0
    private var sleepNoticeSent: Boolean = false
    internal var sessionDrops: SessionDrops? = null
    private var shutdownCompleted: Boolean = false
    val isSleepNoticeActive: Boolean
        get() = sleepNoticeSent

    override var sessionId: String = newSessionId()
        private set

    override var phase: GamePhase = GamePhase.LOBBY
        private set

    override var currentStage: SeasonStage = SeasonStage.SHIWASU
        private set

    override var selectedPreset: TimePreset = configProvider().presets.defaultPreset
        private set

    private var customEntry: PresetEntry =
        configProvider().presets.presets[TimePreset.CUSTOM] ?: PresetEntry(480, 600, 90, 120.0, 1.0, 1.0)
    private var runningEntry: PresetEntry? = null

    override val activePresetEntry: PresetEntry
        get() = runningEntry ?: if (selectedPreset == TimePreset.CUSTOM) {
            customEntry
        } else {
            config.presets.presets[selectedPreset] ?: customEntry
        }

    override var remainingSeconds: Int? = null
        private set

    private val participants: MutableSet<UUID> = linkedSetOf()
    private val sleepingPlayers: MutableSet<UUID> = linkedSetOf()

    override fun onEnable() {
        runtimeSettings = CoreRuntimeSettings.load(plugin)

        mapStageService.preTeleportHook = {
            sleepController?.wakeAll()
        }
        mapStageService.registerBlackoutHook(id = "winter_core_sync", priority = 100) { _, _, targetWorld ->
            if (baseDefenseService.rollback.active) baseDefenseService.rollback.include(targetWorld.uid)
            targetWorld.players.forEach(::syncMiningMode)
            baseDefenseService.syncBrokenBlocksToActiveWorld(targetWorld)
            baseDefenseService.spawnRepairDepotInteraction(targetWorld)
            sleepController?.spawnFutonInteractions(targetWorld, sessionId)
            displayFacade.respawnAllStationsInWorld(targetWorld, sessionId)
        }
        baseDefenseService.onHearthDefeated = {
            onHearthDestroyed()
        }
    }

    override fun onDisable() {
        // WinterPlugin.onDisable が先に shutdownForDisable() を呼んでいれば二重停止しない
        if (!shutdownCompleted) {
            stopSession(respawnLobbyStations = false)
        }
        mapStageService.unregisterBlackoutHook("winter_core_sync")
        mapStageService.preTeleportHook = null
        baseDefenseService.onHearthDefeated = null
    }

    /**
     * プラグイン無効化時専用の停止処理。他サービスがまだ有効なうちに呼び出し、
     * ロビー用拠点ステーションの再生成（孤児エンティティ化）を行わずに終了する。
     */
    fun shutdownForDisable() {
        if (shutdownCompleted) return
        stopSession(respawnLobbyStations = false)
        shutdownCompleted = true
    }

    override fun selectPreset(preset: TimePreset) {
        selectedPreset = preset
    }

    override fun applyCustomSettings(entry: PresetEntry) {
        customEntry = entry
        selectedPreset = TimePreset.CUSTOM
    }

    override fun startSession(initiator: Player?): Boolean = startSessionWithEntry()

    private fun startSessionWithEntry(entry: PresetEntry? = null): Boolean {
        if (phase == GamePhase.ACTIVE || phase == GamePhase.TRANSITIONING) {
            return false
        }
        if (phase == GamePhase.CLEAR || phase == GamePhase.FAILED) {
            stopSession()
        }

        if (setupInProgress?.invoke() == true) {
            broadcast("<red>マップのセットアップ処理が完了してから試合を開始してください。</red>")
            return false
        }
        if (recoverBeforeStart?.invoke() == false) {
            broadcast("<red>前回のブロック復旧が完了していません。サーバーログを確認してください。</red>")
            return false
        }
        beforeSessionStart?.invoke()
        resultLifecycle.cancelPresentation()
        resultReady = false
        resultShown.clear()
        runningEntry = entry ?: activePresetEntry
        sessionId = newSessionId()
        phase = GamePhase.ACTIVE
        currentStage = SeasonStage.SHIWASU
        remainingSeconds = StageProgressionLogic.initialRemainingSeconds(SeasonStage.SHIWASU, activePresetEntry)
        halfSecondCounter = 0
        sleepNoticeSent = false
        sleepingPlayers.clear()
        participants.clear()

        val onlinePlayers = Bukkit.getOnlinePlayers().toList()
        stats.start(sessionId, selectedPreset, activePresetEntry, onlinePlayers.associate { it.uniqueId to it.name })
        onlinePlayers.forEach { player ->
            participants.add(player.uniqueId)
            temperatureService.resetPlayerState(player.uniqueId)
            hudService.attachPlayer(player)
        }

        val scaledMaxHp = config.presets.playerScaling.scaleHearthHp(
            activePresetEntry.hearthMaxHp,
            participants.size.coerceAtLeast(1)
        )
        baseDefenseService.resetForNewSession(scaledMaxHp)
        baseDefenseService.bindSessionContext(sessionId) { mapStageService.getWorld(currentStage) }

        val startWorld = mapStageService.getWorld(SeasonStage.SHIWASU)
        if (startWorld != null) {
            mapStageService.updateForceLoadedChunks(startWorld)
            mapStageService.applyWorldEnvironment(startWorld, SeasonStage.SHIWASU)
            val scannedCount = baseDefenseService.scanDestructiblesFromWorld(startWorld)
            baseDefenseService.spawnRepairDepotInteraction(startWorld)
            sleepController?.spawnFutonInteractions(startWorld, sessionId)
            onSessionStarted?.invoke(startWorld, sessionId)
            plugin.logger.info("[SessionService] 破壊可能ブロック登録数: $scannedCount")

            onlinePlayers.forEachIndexed { index, player ->
                val spawn = config.mapAnchors.playerSpawns[index % config.mapAnchors.playerSpawns.size]
                if (player.world != startWorld) {
                    player.teleport(spawn.toLocation(startWorld))
                }
                syncMiningMode(player)
            }
        }

        baseDefenseService.startAutoRepairTask()
        combatService.startStageSpawning(SeasonStage.SHIWASU, participants.size.coerceAtLeast(1))
        startTickScheduler()

        broadcast("<gold><bold>[極寒ニッポン防衛記]</bold></gold> <yellow>${currentStage.displayName}</yellow> が開始されました！（プリセット: ${selectedPreset.displayName}）")
        return true
    }

    fun stopSession(respawnLobbyStations: Boolean = true) {
        restoreMiningModes()
        resultLifecycle.cancelPresentation()
        resultReady = false
        resultShown.clear()
        stats.stop()
        runningEntry = null
        mapStageService.cancelPendingTransition()
        stopTickScheduler()
        combatService.stopSpawning()
        combatService.despawnAllEnemies(sessionId)
        sleepController?.wakeAll()
        sleepController?.despawnFutonInteractions()
        // 氷漬け・体温・バフ状態を全員分リセット（ロビーでの透明拘束を防止）
        val resetTargets = linkedSetOf<UUID>()
        resetTargets.addAll(participants)
        Bukkit.getOnlinePlayers().forEach { resetTargets.add(it.uniqueId) }
        resetTargets.forEach { temperatureService.resetPlayerState(it) }
        baseDefenseService.reset()
        try {
            onSessionStopped?.invoke()
        } finally {
            sessionDrops?.cleanup()
        }
        displayFacade.cleanupSessionEntities(sessionId)
        hudService.clearAll()
        mapStageService.stopCherryParticles()
        mapStageService.clearAllWorldsWeather()
        mapStageService.releaseAllForceLoadedChunks()

        val returningParticipants = participants.toSet()
        participants.clear()
        sleepingPlayers.clear()
        remainingSeconds = null
        sleepNoticeSent = false
        currentStage = SeasonStage.SHIWASU
        mapStageService.activeStage = SeasonStage.SHIWASU
        phase = GamePhase.LOBBY
        sessionId = newSessionId()
        if (!respawnLobbyStations) return
        resetAllPlayersVitals()
        mapStageService.getWorld(SeasonStage.SHIWASU)?.let { lobbyWorld ->
            returnPlayersToLobby(lobbyWorld, returningParticipants)
            onLobbyStationsRespawn?.invoke(lobbyWorld, sessionId)
        }
    }

    /**
     * 参加者と第2・第3節・立春ワールドに残っているプレイヤーをロビーの待機所へ戻す。
     */
    private fun returnPlayersToLobby(lobbyWorld: World, returningParticipants: Set<UUID>) {
        val stageWorldNames = SeasonStage.entries
            .mapNotNull { mapStageService.getDedicatedWorld(it)?.name }
            .toSet()
        val lobbyLoc = config.mapAnchors.lobbySpawn.toLocation(lobbyWorld)
        for (player in Bukkit.getOnlinePlayers()) {
            if (player.uniqueId !in returningParticipants && (player.world == lobbyWorld || player.world.name !in stageWorldNames)) continue
            if (player.isInsideVehicle) player.leaveVehicle()
            player.teleport(lobbyLoc)
        }
    }

    override fun endSession(resultPhase: GamePhase) = endSession(resultPhase, 0L)

    private fun endSession(resultPhase: GamePhase, remainingFadeTicks: Long) {
        if (phase == resultPhase) return
        val result = stats.finish(resultPhase, baseDefenseService.hearthHp, baseDefenseService.hearthMaxHp)
        // 暗転フェード待機中の遷移を破棄（敗北後に次ワールドで試合が復活するのを防止）
        mapStageService.cancelPendingTransition()
        phase = resultPhase
        restoreMiningModes()
        remainingSeconds = null
        sleepNoticeSent = false
        sleepController?.wakeAll()
        combatService.stopSpawning()
        baseDefenseService.stopAutoRepairTask()
        baseDefenseService.restoreAllDestructiblesAcrossWorlds()
        mapStageService.clearAllWorldsWeather()
        mapStageService.releaseAllForceLoadedChunks()
        try {
            onSessionEnded?.invoke(resultPhase)
        } finally {
            sessionDrops?.cleanup()
        }
        resetAllPlayersVitals()
        sleepController?.updateFutonDisplaysIfDirty()
        stopTickScheduler()
        if (result != null) {
            resultLifecycle.present(resultPhase, remainingFadeTicks, celebrate = {
                showResultTitle(result)
            }, show = {
                resultReady = true
                for (player in result.players.mapNotNull { Bukkit.getPlayer(it.id) }) {
                    showResultOnce(player, result)
                }
            })
        }
    }

    internal fun isCurrentResult(result: SessionResultSnapshot): Boolean =
        stats.latest === result && sessionId == result.sessionId && phase == result.outcome

    internal fun markResultShown(player: Player, result: SessionResultSnapshot) {
        if (isCurrentResult(result)) resultShown.add(player.uniqueId)
    }

    private fun showResultOnce(player: Player, result: SessionResultSnapshot) {
        if (player.uniqueId !in resultShown && isCurrentResult(result)) onShowResult?.invoke(player, result)
    }

    internal fun actOnResult(result: SessionResultSnapshot, replay: Boolean): Boolean =
        resultLifecycle.runAction(result.sessionId, sessionId.takeIf { isCurrentResult(result) }) {
            stopSession()
            if (replay) {
                val lobbySession = sessionId
                fun restart(): Boolean {
                    selectPreset(result.preset)
                    if (result.preset == TimePreset.CUSTOM) applyCustomSettings(result.presetEntry)
                    return startSessionWithEntry(result.presetEntry)
                }
                deferReplayUntilRecovered?.invoke {
                    if (phase == GamePhase.LOBBY && sessionId == lobbySession) restart()
                } == true || restart()
            } else {
                true
            }
        }

    private fun showResultTitle(result: SessionResultSnapshot) {
        val clear = result.outcome == GamePhase.CLEAR
        val title = if (clear) "<#FFB7C5><bold>立春到来！</bold>" else "<#B5DFFF><bold>大囲炉裏が消えてしまった…</bold>"
        val subtitle = if (clear) "<#EDD08A>冬の町に春が戻った</#EDD08A>" else "<#ADC3E6>防衛失敗</#ADC3E6>"
        val times = Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(2), Duration.ofMillis(500))
        if (!clear) {
            mapStageService.getWorld(currentStage)?.let { world ->
                val hearth = config.mapAnchors.hearth.toLocation(world).add(0.0, 0.8, 0.0)
                world.spawnParticle(Particle.SMOKE, hearth, 30, 0.6, 0.5, 0.6, 0.05)
            }
        }
        for (player in result.players.mapNotNull { Bukkit.getPlayer(it.id) }) {
            val location = player.location
            player.showTitle(Title.title(mm.deserialize(title), mm.deserialize(subtitle), times))
            if (clear) {
                player.playSound(location, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.15f)
                player.world.spawnParticle(Particle.CHERRY_LEAVES, location.add(0.0, 3.0, 0.0), 30, 2.8, 1.4, 2.8, 0.04)
            } else {
                player.playSound(location, Sound.BLOCK_FIRE_EXTINGUISH, 0.9f, 0.8f)
            }
        }
    }

    override fun resetToLobby() {
        stopSession()
    }

    override fun getParticipants(): Set<UUID> = participants.toSet()

    override fun setSleeping(playerId: UUID, sleeping: Boolean) {
        if (sleeping) {
            sleepingPlayers.add(playerId)
        } else {
            sleepingPlayers.remove(playerId)
        }
    }

    override fun isSleeping(playerId: UUID): Boolean = playerId in sleepingPlayers

    override fun getSleepStatus(): SleepStatus {
        // アクティブステージのワールドにいない参加者（旧ワールド取り残し等）は分母から除外する
        val activeWorldName = mapStageService.getWorld(currentStage)?.name
        val onlineIds = Bukkit.getOnlinePlayers()
            .filter { activeWorldName == null || it.world.name == activeWorldName }
            .map { it.uniqueId }
            .toSet()
        val frozenIds = participants.filter { temperatureService.isFrozen(it) }.toSet() + downedIdsProvider()
        return StageProgressionLogic.computeSleepStatus(
            participants = participants,
            onlineIds = onlineIds,
            frozenIds = frozenIds,
            sleepingIds = sleepingPlayers,
            scaling = config.presets.playerScaling
        )
    }

    fun applyRemainingTimePenalty(penaltySeconds: Int) {
        if (penaltySeconds <= 0) return
        val current = remainingSeconds ?: return
        remainingSeconds = (current - penaltySeconds).coerceAtLeast(1)
    }

    override fun forceAdvanceStage() {
        val next = currentStage.nextStage() ?: return
        val style = if (next == SeasonStage.RISSHUN) FadeStyle.WHITEOUT else FadeStyle.BLACKOUT
        transitionToStage(next, style, isTimeoutForced = false)
    }

    fun transitionToStage(
        targetStage: SeasonStage,
        fadeStyle: FadeStyle = if (targetStage == SeasonStage.RISSHUN) FadeStyle.WHITEOUT else FadeStyle.BLACKOUT,
        isTimeoutForced: Boolean = false
    ) {
        if (mapStageService.isTransitioning) return
        phase = GamePhase.TRANSITIONING

        if (isTimeoutForced && runtimeSettings.unsleptTimeoutPolicy == UnsleptTimeoutPolicy.RETURN_TO_BASE) {
            val onlineParticipantIds = Bukkit.getOnlinePlayers()
                .map { it.uniqueId }
                .filter { it in participants }
                .toSet()
            val unsleptIds = StageProgressionLogic.findUnsleptParticipants(onlineParticipantIds, sleepingPlayers)
            if (unsleptIds.isNotEmpty()) {
                val spawns = config.mapAnchors.playerSpawns
                mapStageService.participantTeleportOverride = { player, targetWorld ->
                    if (player.uniqueId in unsleptIds) {
                        val idx = Math.floorMod(player.uniqueId.hashCode(), spawns.size)
                        spawns[idx].toLocation(targetWorld)
                    } else {
                        null
                    }
                }
            }
        }

        mapStageService.transitionTo(
            targetStage = targetStage,
            fadeStyle = fadeStyle,
            onBlackout = {
                if (phase == GamePhase.TRANSITIONING) {
                    currentStage = targetStage
                    sleepingPlayers.clear()
                    sleepNoticeSent = false
                    remainingSeconds = StageProgressionLogic.initialRemainingSeconds(targetStage, activePresetEntry)
                }
            },
            onComplete = {
                if (phase != GamePhase.TRANSITIONING) {
                    // 遷移中に敗北・強制終了した場合は試合を再開しない
                    plugin.logger.info("[SessionService] 遷移完了時に phase=$phase のため試合再開をスキップしました。")
                } else if (targetStage == SeasonStage.RISSHUN && currentStage != targetStage) {
                    phase = GamePhase.ACTIVE
                    combatService.startStageSpawning(currentStage, participants.size.coerceAtLeast(1))
                } else if (targetStage == SeasonStage.RISSHUN) {
                    combatService.stopSpawning()
                    combatService.despawnAllEnemies(sessionId)
                    baseDefenseService.stopAutoRepairTask()
                    val remainingFade = if (fadeStyle == FadeStyle.INSTANT) 0L else mapStageService.fadeTicksAfterBlackout
                    endSession(GamePhase.CLEAR, remainingFade)
                    broadcast("<gold><bold>[クリア]</bold></gold> 暖かい朝が訪れました。<yellow>立春</yellow> です！")
                } else {
                    phase = GamePhase.ACTIVE
                    combatService.startStageSpawning(targetStage, participants.size.coerceAtLeast(1))
                    sleepController?.updateFutonDisplaysIfDirty()
                    when (targetStage) {
                        SeasonStage.SHOGATSU -> hudService.pushToast(
                            mm.deserialize("<yellow>第2節【正月】開始！敵の拠点襲撃に備えよ！</yellow>"),
                            ToastPriority.EVENT,
                            70L
                        )
                        SeasonStage.SETSUBUN -> hudService.pushToast(
                            mm.deserialize("<aqua><bold>第3節【節分】大寒波到来！雪鬼を討伐せよ！</bold></aqua>"),
                            ToastPriority.CRITICAL,
                            80L
                        )
                        else -> Unit
                    }
                    broadcast("<aqua>[ステージ移行]</aqua> <yellow>${targetStage.displayName}</yellow> が始まりました。")
                }
            }
        )
    }

    /**
     * ボス「雪鬼」撃破時に呼び出す。第3節（SETSUBUN）からのみ立春（CLEAR）へ白転移行する。
     */
    fun onSnowOniDefeated() {
        if (phase != GamePhase.ACTIVE) return
        if (currentStage != SeasonStage.SETSUBUN) {
            plugin.logger.warning("[SessionService] 第3節（SETSUBUN）以外で雪鬼撃破通知を受信しました: current=$currentStage")
            return
        }
        broadcast("<gold><bold>[雪鬼撃破]</bold></gold> 冬の災厄を打ち払いました！夜が明けます……")
        playGlobalSound(Sound.BLOCK_BELL_USE, 1.0f, 1.2f)
        transitionToStage(SeasonStage.RISSHUN, FadeStyle.WHITEOUT, isTimeoutForced = false)
    }

    /**
     * 大囲炉裏 HP が 0 に到達した時の敗北処理。
     */
    fun onHearthDestroyed() {
        if (phase != GamePhase.ACTIVE && phase != GamePhase.TRANSITIONING) return
        endSession(GamePhase.FAILED)
        hudService.pushToast(
            mm.deserialize("<red><bold>大囲炉裏の火が消えた… 防衛失敗！</bold></red>"),
            ToastPriority.CRITICAL,
            100L
        )
        broadcast("<red><bold>[敗北]</bold></red> 大囲炉裏の HP が 0 になりました。`/winter stop` でリセットできます。")
        playGlobalSound(Sound.BLOCK_ANVIL_USE, 0.9f, 0.6f)
    }

    /**
     * 試合中に切断した参加者を現在の節へ合流させ、結果の表示時刻を過ぎていれば表示する。
     * （HUD 再表示は HudServiceImpl、氷漬け見た目の再生成は TemperatureServiceImpl の join ハンドラが担当）
     */
    @EventHandler(priority = EventPriority.LOW)
    fun onParticipantRejoin(event: PlayerJoinEvent) {
        val player = event.player
        val isActiveParticipant = player.uniqueId in participants &&
            (phase == GamePhase.ACTIVE || phase == GamePhase.TRANSITIONING)
        if (!isActiveParticipant) {
            resetPlayerVitals(player)
        }
        if (player.uniqueId !in participants) return
        if (phase == GamePhase.ACTIVE || phase == GamePhase.TRANSITIONING || phase == GamePhase.CLEAR) {
            rejoinStage(player)
        }
        syncMiningMode(player)
        if (resultReady) {
            val result = stats.latest
            if (result != null) showResultOnce(player, result)
        }
    }

    private fun syncMiningMode(player: Player) {
        val playing = (phase == GamePhase.ACTIVE || phase == GamePhase.TRANSITIONING) &&
            player.uniqueId in participants && baseDefenseService.rollback.tracks(player.world.uid)
        applyMiningMode(player, playing)
    }

    private fun restoreMiningModes() {
        Bukkit.getOnlinePlayers().forEach { applyMiningMode(it, false) }
    }

    private fun applyMiningMode(player: Player, playing: Boolean) {
        val applied = miningModes.sync(player.uniqueId, player.gameMode, playing) { target ->
            player.gameMode = target
            player.gameMode == target
        }
        if (!applied) plugin.logger.warning("ゲームモード変更が拒否されました ${player.name} 試合参加中=$playing")
    }

    @EventHandler
    fun onMiningWorldChange(event: PlayerChangedWorldEvent) = syncMiningMode(event.player)

    @EventHandler
    fun onMiningQuit(event: PlayerQuitEvent) = applyMiningMode(event.player, false)

    private fun rejoinStage(player: Player) {
        sleepingPlayers.remove(player.uniqueId)
        val activeWorld = mapStageService.getWorld(currentStage) ?: return
        if (player.world == activeWorld) return

        val stageWorldNames = SeasonStage.entries
            .mapNotNull { mapStageService.getDedicatedWorld(it)?.name }
            .toSet()
        val loc = player.location
        val destination = if (player.world.name in stageWorldNames) {
            Location(activeWorld, loc.x, loc.y, loc.z, loc.yaw, loc.pitch)
        } else {
            val spawns = config.mapAnchors.playerSpawns
            if (spawns.isEmpty()) {
                config.mapAnchors.hearth.toLocation(activeWorld).add(0.0, 0.0, 1.8)
            } else {
                spawns[Math.floorMod(player.uniqueId.hashCode(), spawns.size)].toLocation(activeWorld)
            }
        }
        player.teleport(destination)
        player.sendMessage(
            mm.deserialize("<aqua>[再接続]</aqua> 現在の節 <yellow>${currentStage.displayName}</yellow> のワールドへ合流しました。")
        )
    }

    private fun startTickScheduler() {
        stopTickScheduler()
        tickTask = Bukkit.getScheduler().runTaskTimer(
            plugin,
            Runnable { tickLoop() },
            10L,
            10L
        )
    }

    private fun stopTickScheduler() {
        tickTask?.cancel()
        tickTask = null
    }

    private fun tickLoop() {
        onWorldTick?.invoke(10L)
        // HUD は HudServiceImpl の 5tick 単一スケジューラで描画されるため、ここでは呼ばない
        if (phase != GamePhase.ACTIVE) return

        // 全員就寝チェック（10tick ごと）
        if (currentStage.hasTimeLimit) {
            val status = getSleepStatus()
            if (StageProgressionLogic.isAllEligibleSleeping(currentStage, status)) {
                broadcast("<aqua>[就寝完了]</aqua> 行動可能な全員が就寝したため、次の節へ移行します。")
                val next = currentStage.nextStage() ?: return
                transitionToStage(next, FadeStyle.BLACKOUT, isTimeoutForced = false)
                return
            }
        }

        // 秒単位カウント（10tick * 2 = 20tick = 1秒）
        halfSecondCounter++
        if (halfSecondCounter < 2) return
        halfSecondCounter = 0

        val currentRemaining = remainingSeconds ?: return
        val nextRemaining = (currentRemaining - 1).coerceAtLeast(0)
        remainingSeconds = nextRemaining

        if (StageProgressionLogic.shouldNotifySleepPrompt(
                stage = currentStage,
                remainingSeconds = nextRemaining,
                thresholdSeconds = runtimeSettings.sleepNoticeRemainingSeconds,
                alreadySent = sleepNoticeSent
            )
        ) {
            sleepNoticeSent = true
            hudService.pushToast(
                mm.deserialize("<yellow>夜明けまで残り ${nextRemaining}秒！布団で就寝してください！</yellow>"),
                ToastPriority.EVENT,
                80L
            )
            broadcast("<yellow>[就寝指示]</yellow> 残り <white>${nextRemaining}秒</white> です。布団で就寝してください！")
            playGlobalSound(Sound.BLOCK_BELL_USE, 1.0f, 1.0f)
            playGlobalSound(Sound.BLOCK_NOTE_BLOCK_CHIME, 0.8f, 1.25f)
        }

        if (nextRemaining <= 0) {
            val next = currentStage.nextStage() ?: return
            broadcast("<gold>[時間切れ]</gold> 強制暗転して <yellow>${next.displayName}</yellow> へ移行します。")
            transitionToStage(next, FadeStyle.BLACKOUT, isTimeoutForced = true)
        }
    }

    private fun broadcast(miniMessageText: String) {
        val component = mm.deserialize(miniMessageText)
        Bukkit.getOnlinePlayers().forEach { it.sendMessage(component) }
    }

    private fun playGlobalSound(sound: Sound, volume: Float, pitch: Float) {
        Bukkit.getOnlinePlayers().forEach { player ->
            player.playSound(player.location, sound, volume, pitch)
        }
    }

    private fun resetPlayerVitals(player: Player) {
        if (player.isDead) return
        val maxHealth = player.getAttribute(Attribute.MAX_HEALTH)?.value ?: 20.0
        player.health = maxHealth
        player.foodLevel = 20
        player.saturation = 5.0f
        player.exhaustion = 0.0f
    }

    private fun resetAllPlayersVitals() {
        Bukkit.getOnlinePlayers().forEach(::resetPlayerVitals)
    }

    private fun newSessionId(): String = "session-${UUID.randomUUID().toString().take(8)}"
}
