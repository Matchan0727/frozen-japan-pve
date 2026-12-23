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
import org.bukkit.Bukkit
import org.bukkit.Sound
import org.bukkit.World
import org.bukkit.entity.Player
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.scheduler.BukkitTask
import java.util.UUID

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
) : SessionService {

    private val config: GameConfig get() = configProvider()

    private val mm = MiniMessage.miniMessage()

    var sleepController: SleepController? = null
    var onSessionStarted: ((World, String) -> Unit)? = null
    var onSessionStopped: (() -> Unit)? = null
    var onSessionEnded: ((GamePhase) -> Unit)? = null
    var onLobbyStationsRespawn: ((World, String) -> Unit)? = null

    private var runtimeSettings: CoreRuntimeSettings = CoreRuntimeSettings()
    private var tickTask: BukkitTask? = null
    private var halfSecondCounter: Int = 0
    private var sleepNoticeSent: Boolean = false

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

    override val activePresetEntry: PresetEntry
        get() = if (selectedPreset == TimePreset.CUSTOM) {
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
        stopSession()
        mapStageService.unregisterBlackoutHook("winter_core_sync")
        mapStageService.preTeleportHook = null
        baseDefenseService.onHearthDefeated = null
    }

    override fun selectPreset(preset: TimePreset) {
        selectedPreset = preset
    }

    override fun applyCustomSettings(entry: PresetEntry) {
        customEntry = entry
        selectedPreset = TimePreset.CUSTOM
    }

    override fun startSession(initiator: Player?): Boolean {
        if (phase == GamePhase.ACTIVE || phase == GamePhase.TRANSITIONING) {
            return false
        }
        if (phase == GamePhase.CLEAR || phase == GamePhase.FAILED) {
            stopSession()
        }

        sessionId = newSessionId()
        phase = GamePhase.ACTIVE
        currentStage = SeasonStage.SHIWASU
        remainingSeconds = StageProgressionLogic.initialRemainingSeconds(SeasonStage.SHIWASU, activePresetEntry)
        halfSecondCounter = 0
        sleepNoticeSent = false
        sleepingPlayers.clear()
        participants.clear()

        val onlinePlayers = Bukkit.getOnlinePlayers().toList()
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
            }
        }

        baseDefenseService.startAutoRepairTask()
        combatService.startStageSpawning(SeasonStage.SHIWASU, participants.size.coerceAtLeast(1))
        startTickScheduler()

        broadcast("<gold><bold>[極寒ニッポン防衛記]</bold></gold> <yellow>${currentStage.displayName}</yellow> が開始されました！（プリセット: ${selectedPreset.displayName}）")
        return true
    }

    fun stopSession() {
        stopTickScheduler()
        combatService.stopSpawning()
        combatService.despawnAllEnemies(sessionId)
        sleepController?.wakeAll()
        sleepController?.despawnFutonInteractions()
        onSessionStopped?.invoke()
        baseDefenseService.reset()
        displayFacade.cleanupSessionEntities(sessionId)
        hudService.clearAll()
        mapStageService.stopCherryParticles()
        mapStageService.clearAllWorldsWeather()
        mapStageService.releaseAllForceLoadedChunks()

        participants.clear()
        sleepingPlayers.clear()
        remainingSeconds = null
        sleepNoticeSent = false
        currentStage = SeasonStage.SHIWASU
        phase = GamePhase.LOBBY
        sessionId = newSessionId()
        mapStageService.getWorld(SeasonStage.SHIWASU)?.let { lobbyWorld ->
            onLobbyStationsRespawn?.invoke(lobbyWorld, sessionId)
        }
    }

    override fun endSession(resultPhase: GamePhase) {
        if (phase == resultPhase) return
        phase = resultPhase
        remainingSeconds = null
        sleepNoticeSent = false
        sleepController?.wakeAll()
        combatService.stopSpawning()
        baseDefenseService.stopAutoRepairTask()
        baseDefenseService.restoreAllDestructiblesAcrossWorlds()
        mapStageService.clearAllWorldsWeather()
        onSessionEnded?.invoke(resultPhase)
        if (resultPhase == GamePhase.FAILED) {
            stopTickScheduler()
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
        val onlineIds = Bukkit.getOnlinePlayers().map { it.uniqueId }.toSet()
        val frozenIds = participants.filter { temperatureService.isFrozen(it) }.toSet()
        return StageProgressionLogic.computeSleepStatus(
            participants = participants,
            onlineIds = onlineIds,
            frozenIds = frozenIds,
            sleepingIds = sleepingPlayers,
            scaling = config.presets.playerScaling
        )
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
                currentStage = targetStage
                sleepingPlayers.clear()
                sleepNoticeSent = false
                remainingSeconds = StageProgressionLogic.initialRemainingSeconds(targetStage, activePresetEntry)
            },
            onComplete = {
                if (targetStage == SeasonStage.RISSHUN) {
                    combatService.stopSpawning()
                    combatService.despawnAllEnemies(sessionId)
                    baseDefenseService.stopAutoRepairTask()
                    endSession(GamePhase.CLEAR)
                    hudService.pushToast(
                        mm.deserialize("<gold><bold>立春到来！雪鬼を討伐し、春を迎えました！</bold></gold>"),
                        ToastPriority.CRITICAL,
                        80L
                    )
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
        hudService.tickUpdate()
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

    private fun newSessionId(): String = "session-${UUID.randomUUID().toString().take(8)}"
}
