package jp.contest.winter.ui.hud

import io.papermc.paper.scoreboard.numbers.NumberFormat
import jp.contest.winter.api.BaseDefenseService
import jp.contest.winter.api.DangerLevel
import jp.contest.winter.api.FadeStyle
import jp.contest.winter.api.GameConfig
import jp.contest.winter.api.GamePhase
import jp.contest.winter.api.HudService
import jp.contest.winter.api.HudToast
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.SeasonStage
import jp.contest.winter.api.SessionService
import jp.contest.winter.api.SkillService
import jp.contest.winter.api.TemperatureService
import jp.contest.winter.api.ToastPriority
import jp.contest.winter.api.WeaponRegistry
import jp.contest.winter.core.SessionServiceImpl
import jp.contest.winter.temp.TemperatureServiceImpl
import net.kyori.adventure.bossbar.BossBar
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import net.kyori.adventure.title.Title
import org.bukkit.Bukkit
import org.bukkit.GameMode
import org.bukkit.Sound
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.scheduler.BukkitTask
import org.bukkit.scoreboard.Criteria
import org.bukkit.scoreboard.DisplaySlot
import org.bukkit.scoreboard.Objective
import org.bukkit.scoreboard.Scoreboard
import java.util.UUID
import kotlin.math.roundToInt

/**
 * カスタムフォント HUD 4スロット統合管理サービス。
 * - BossBar #1: 常時表示トップバー（大囲炉裏HP / 節 / 残り時間 / 現在地気温）
 * - BossBar #2: 優先度付き警告・イベントトースト
 * - ActionBar: 常時体温・状態バッジ・餅弾残量（氷漬け中は専用SOS表示）
 * - Sidebar: NumberFormat.blank() で赤数字を消した拠点状況スコアボード
 */
class HudServiceImpl(
    private val plugin: JavaPlugin,
    private val configProvider: () -> GameConfig,
    private val sessionProvider: () -> SessionService,
    private val baseDefenseProvider: () -> BaseDefenseService,
    private val temperatureProvider: () -> TemperatureService,
    private val weaponRegistry: WeaponRegistry,
    private val skillService: SkillService,
    private val allyCountProvider: () -> Pair<Int, Int> = { 0 to 0 }
) : HudService, Listener {

    private val config: GameConfig get() = configProvider()

    private data class PlayerHudState(
        val topBar: BossBar,
        val toastBar: BossBar,
        val scoreboard: Scoreboard,
        val objective: Objective,
        var lastTopBarKey: String = "",
        var lastToastVisible: Boolean = false,
        var lastToastId: Long = -1L,
        var lastActionBarKey: String = "",
        var lastActionBarSentTick: Long = -999L,
        var lastSidebarKeys: List<String> = emptyList()
    )

    private val mm = MiniMessage.miniMessage()
    private val plainSerializer = PlainTextComponentSerializer.plainText()
    private val playerStates = linkedMapOf<UUID, PlayerHudState>()
    private val toastQueue = ToastQueue()

    private var schedulerTask: BukkitTask? = null
    private var tickCounter: Long = 0L

    override fun onEnable() {
        startScheduler()
    }

    override fun onDisable() {
        stopScheduler()
        clearAll()
    }

    private fun startScheduler() {
        stopScheduler()
        schedulerTask = Bukkit.getScheduler().runTaskTimer(
            plugin,
            Runnable { scheduledTick() },
            HudLayout.HUD_TICK_INTERVAL,
            HudLayout.HUD_TICK_INTERVAL
        )
    }

    private fun stopScheduler() {
        schedulerTask?.cancel()
        schedulerTask = null
    }

    override fun attachPlayer(player: Player) {
        if (player.uniqueId in playerStates) return

        val topBar = BossBar.bossBar(
            Component.empty(),
            HudLayout.BOSSBAR_PROGRESS,
            HudLayout.BOSSBAR_COLOR,
            HudLayout.BOSSBAR_OVERLAY
        )
        val toastBar = BossBar.bossBar(
            Component.empty(),
            HudLayout.BOSSBAR_PROGRESS,
            HudLayout.BOSSBAR_COLOR,
            HudLayout.BOSSBAR_OVERLAY
        )

        val scoreboard = Bukkit.getScoreboardManager().newScoreboard
        val objective = scoreboard.registerNewObjective(
            "winter_hud",
            Criteria.DUMMY,
            mm.deserialize(HudLayout.SIDEBAR_TITLE_MINI)
        )
        objective.displaySlot = DisplaySlot.SIDEBAR
        objective.numberFormat(NumberFormat.blank())

        val state = PlayerHudState(
            topBar = topBar,
            toastBar = toastBar,
            scoreboard = scoreboard,
            objective = objective
        )
        playerStates[player.uniqueId] = state

        player.showBossBar(topBar)
        player.scoreboard = scoreboard
        renderPlayer(player, state)
    }

    override fun detachPlayer(player: Player) {
        val state = playerStates.remove(player.uniqueId) ?: return
        player.hideBossBar(state.topBar)
        player.hideBossBar(state.toastBar)
        player.scoreboard = Bukkit.getScoreboardManager().mainScoreboard
    }

    override fun tickUpdate() {
        // 単一スケジューラで駆動しているため、外部からは即時差分描画のみトリガ
        for ((uuid, state) in playerStates) {
            val player = Bukkit.getPlayer(uuid) ?: continue
            renderPlayer(player, state)
        }
    }

    /**
     * 特定プレイヤー1名のみの ActionBar を即時差分更新する（武器連射時の全プレイヤー走査を回避）。
     */
    fun updatePlayerActionBar(player: Player) {
        val state = playerStates[player.uniqueId] ?: return
        renderActionBar(player, state, temperatureProvider())
    }

    private fun scheduledTick() {
        tickCounter += HudLayout.HUD_TICK_INTERVAL
        val (activeToast, newlyActivated) = toastQueue.tick(HudLayout.HUD_TICK_INTERVAL)

        if (newlyActivated && activeToast != null) {
            playToastSound(activeToast)
        }

        if (playerStates.isEmpty()) return
        for ((uuid, state) in playerStates.toMap()) {
            val player = Bukkit.getPlayer(uuid) ?: continue
            renderPlayer(player, state)
        }
    }

    override fun pushToast(toast: HudToast, targetPlayers: Collection<Player>?) {
        val targets = targetPlayers?.map { it.uniqueId }?.toSet()
        val outcome = toastQueue.push(toast, targets)
        if (outcome == ToastQueue.PushOutcome.ACTIVATED_IMMEDIATELY ||
            outcome == ToastQueue.PushOutcome.PREEMPTED_ACTIVE
        ) {
            toastQueue.current()?.let { playToastSound(it) }
            tickUpdate()
        }
    }

    override fun pushToast(message: Component, priority: ToastPriority, durationTicks: Long) {
        pushToast(HudToast(message = message, priority = priority, durationTicks = durationTicks), null)
    }

    override fun playScreenFade(
        players: Collection<Player>,
        style: FadeStyle,
        fadeInTicks: Int,
        stayTicks: Int,
        fadeOutTicks: Int
    ) {
        if (style == FadeStyle.INSTANT || players.isEmpty()) return
        val fadeGlyph = when (style) {
            FadeStyle.BLACKOUT -> UiGlyphs.glyph(UiGlyphs.FADE_BLACK)
            FadeStyle.WHITEOUT -> UiGlyphs.glyph(UiGlyphs.FADE_WHITE)
            FadeStyle.INSTANT -> return
        }
        val title = Title.title(fadeGlyph, Component.empty(), fadeInTicks, stayTicks, fadeOutTicks)
        for (player in players) {
            player.showTitle(title)
        }
    }

    override fun clearAll() {
        toastQueue.clear()
        val mainScoreboard = Bukkit.getScoreboardManager().mainScoreboard
        for ((uuid, state) in playerStates) {
            val player = Bukkit.getPlayer(uuid) ?: continue
            player.hideBossBar(state.topBar)
            player.hideBossBar(state.toastBar)
            player.scoreboard = mainScoreboard
        }
        playerStates.clear()
    }

    private fun renderPlayer(player: Player, state: PlayerHudState) {
        val session = sessionProvider()
        val baseDefense = baseDefenseProvider()
        val temperature = temperatureProvider()

        renderTopBar(player, state, session, baseDefense, temperature)
        renderToastBar(player, state)
        renderActionBar(player, state, temperature)
        renderSidebar(state, session, baseDefense)
    }

    private fun renderTopBar(
        player: Player,
        state: PlayerHudState,
        session: SessionService,
        baseDefense: BaseDefenseService,
        temperature: TemperatureService
    ) {
        val hp = baseDefense.hearthHp.roundToInt()
        val maxHp = baseDefense.hearthMaxHp.roundToInt().coerceAtLeast(1)
        val hpRatio = (baseDefense.hearthHp / baseDefense.hearthMaxHp.coerceAtLeast(1.0)).coerceIn(0.0, 1.0)
        val stage = session.currentStage
        val remaining = session.remainingSeconds
        val tempC = temperature.getAmbientTemperature(player.location, stage).roundToInt()

        val key = "$hp/$maxHp|${stage.name}|$remaining|$tempC"
        if (key == state.lastTopBarKey) return
        state.lastTopBarKey = key

        val stageBadge = stageBadgeText(stage)
        val timeText = formatStageTime(stage, remaining)
        val hearthText = " 大囲炉裏 $hp/$maxHp "
        val timeLabel = "$timeText "
        val tempLabel = " ${tempC}℃"

        val contentWidthPx =
            HudLayout.ICON_ADVANCE_PX +
                HudLayout.estimateTextWidthPx(hearthText) +
                HudLayout.BAR_ADVANCE_PX +
                HudLayout.TOPBAR_SECTION_GAP_PX +
                HudLayout.estimateTextWidthPx(stageBadge) +
                HudLayout.TOPBAR_RIGHT_GAP_PX +
                HudLayout.estimateTextWidthPx(timeLabel) +
                HudLayout.ICON_ADVANCE_PX +
                HudLayout.estimateTextWidthPx(tempLabel)

        val bgWidth = HudLayout.TOPBAR_TOTAL_WIDTH_PX
        val leftPad = ((bgWidth - contentWidthPx) / 2).coerceAtLeast(HudLayout.TOPBAR_MIN_SIDE_PAD_PX)
        val rightPad = (bgWidth - leftPad - contentWidthPx).coerceAtLeast(0)

        val bg = seamlessPlate(
            UiGlyphs.PLATE_TOPBAR_LEFT,
            UiGlyphs.PLATE_TOPBAR_RIGHT,
            HudLayout.TOPBAR_JOIN_SHIFT_PX
        )

        val title = Component.empty()
            .append(bg)
            .append(UiGlyphs.shift(-bgWidth + leftPad))
            .append(UiGlyphs.glyph(UiGlyphs.ICON_FLAME))
            .append(Component.text(hearthText, NamedTextColor.GOLD))
            .append(UiGlyphs.barHearth(hpRatio))
            .append(UiGlyphs.shift(HudLayout.TOPBAR_SECTION_GAP_PX))
            .append(Component.text(stageBadge, NamedTextColor.YELLOW))
            .append(UiGlyphs.shift(HudLayout.TOPBAR_RIGHT_GAP_PX))
            .append(Component.text(timeLabel, NamedTextColor.WHITE))
            .append(UiGlyphs.glyph(UiGlyphs.ICON_THERMOMETER))
            .append(Component.text(tempLabel, tempColor(tempC)))
            .append(UiGlyphs.shift(rightPad))

        state.topBar.name(title)
    }

    private fun renderToastBar(player: Player, state: PlayerHudState) {
        val active = toastQueue.current()
        if (active == null || (active.targetPlayerIds != null && player.uniqueId !in active.targetPlayerIds)) {
            if (state.lastToastVisible) {
                player.hideBossBar(state.toastBar)
                state.lastToastVisible = false
                state.lastToastId = -1L
            }
            return
        }

        if (state.lastToastId != active.id || !state.lastToastVisible) {
            val icon = when (active.toast.priority) {
                ToastPriority.CRITICAL -> UiGlyphs.ICON_WARNING
                ToastPriority.EVENT -> UiGlyphs.ICON_FLAME
                ToastPriority.INFO -> UiGlyphs.ICON_SHIELD
            }
            val bgWidth = HudLayout.TOAST_TOTAL_WIDTH_PX
            val plainMsg = plainSerializer.serialize(active.toast.message)
            val contentWidthPx = HudLayout.ICON_ADVANCE_PX +
                HudLayout.TOAST_ICON_GAP_PX +
                HudLayout.estimateTextWidthPx(plainMsg)
            val leftPad = ((bgWidth - contentWidthPx) / 2).coerceAtLeast(HudLayout.TOAST_MIN_SIDE_PAD_PX)
            val rightPad = (bgWidth - leftPad - contentWidthPx).coerceAtLeast(0)

            val bg = seamlessPlate(
                UiGlyphs.PLATE_TOAST_LEFT,
                UiGlyphs.PLATE_TOAST_RIGHT,
                HudLayout.TOAST_JOIN_SHIFT_PX
            )
            val component = Component.empty()
                .append(bg)
                .append(UiGlyphs.shift(-bgWidth + leftPad))
                .append(UiGlyphs.glyph(icon))
                .append(UiGlyphs.shift(HudLayout.TOAST_ICON_GAP_PX))
                .append(active.toast.message)
                .append(UiGlyphs.shift(rightPad))

            state.toastBar.name(component)
            if (!state.lastToastVisible) {
                player.showBossBar(state.toastBar)
                state.lastToastVisible = true
            }
            state.lastToastId = active.id
        }
    }

    private fun renderActionBar(
        player: Player,
        state: PlayerHudState,
        temperature: TemperatureService
    ) {
        val isFrozen = temperature.isFrozen(player.uniqueId)
        val blinkOn = (tickCounter / 10L) % 2L == 0L

        val actionBarKey: String
        val component: Component

        if (isFrozen) {
            val pct = if (temperature is TemperatureServiceImpl) {
                temperature.getThawProgressPercent(player.uniqueId).roundToInt()
            } else {
                (temperature.getFrozenSnapshot(player).thawProgress * 100.0).roundToInt()
            }
            actionBarKey = "FROZEN|$pct|$blinkOn"
            val prefix = if (blinkOn) "<aqua><bold>❄ 氷漬け中！</bold></aqua>" else "<white><bold>❄ 氷漬け中！</bold></white>"
            component = mm.deserialize("$prefix <yellow>解凍 ${pct}%</yellow> <gray>（ジャンプでSOS / 仲間を待とう）</gray>")
        } else {
            val bodyTemp = temperature.getBodyTemperature(player.uniqueId)
            val pct = bodyTemp.roundToInt().coerceIn(0, 100)
            val ratio = (bodyTemp / 100.0).coerceIn(0.0, 1.0)
            val danger = temperature.getDangerLevel(player.uniqueId)
            val mochiSnap = resolveMochiHudSnapshot(player)
            val cdTenths = ((mochiSnap.cooldownRemainingMillis + 99L) / 100L)

            actionBarKey = "NORMAL|$pct|${danger.name}|$blinkOn|${mochiSnap.ammo}/${mochiSnap.maxAmmo}|${mochiSnap.holdingWeapon}|$cdTenths"

            val badge = when (danger) {
                DangerLevel.SAFE -> Component.text("[安全]", NamedTextColor.AQUA)
                DangerLevel.CAUTION -> Component.text("[注意]", NamedTextColor.YELLOW)
                DangerLevel.WARNING -> {
                    val color = if (blinkOn) NamedTextColor.RED else NamedTextColor.GOLD
                    Component.text("[警告]", color)
                }
                DangerLevel.CRITICAL, DangerLevel.FROZEN -> {
                    val color = if (blinkOn) NamedTextColor.RED else NamedTextColor.WHITE
                    Component.text("[危険]", color)
                }
            }

            val ammoComponent = when {
                mochiSnap.holdingWeapon && mochiSnap.ammo <= 0 && player.gameMode != GameMode.CREATIVE ->
                    Component.text("餅弾 0/${mochiSnap.maxAmmo} [弾切れ]", NamedTextColor.RED)
                mochiSnap.holdingWeapon && mochiSnap.cooldownRemainingMillis > 0L ->
                    Component.text("餅弾 ${mochiSnap.ammo}/${mochiSnap.maxAmmo}", NamedTextColor.WHITE)
                        .append(Component.text(" [装填 %.1fs]".format(mochiSnap.cooldownRemainingMillis / 1000.0), NamedTextColor.YELLOW))
                mochiSnap.holdingWeapon ->
                    Component.text("餅弾 ${mochiSnap.ammo}/${mochiSnap.maxAmmo}", NamedTextColor.AQUA)
                else ->
                    Component.text("餅弾 ${mochiSnap.ammo}/${mochiSnap.maxAmmo}", NamedTextColor.WHITE)
            }

            component = Component.empty()
                .append(UiGlyphs.glyph(UiGlyphs.ICON_THERMOMETER))
                .append(UiGlyphs.shift(HudLayout.ACTIONBAR_ICON_GAP_PX))
                .append(Component.text("体温 $pct% ", NamedTextColor.WHITE))
                .append(UiGlyphs.barTemp(ratio))
                .append(UiGlyphs.shift(HudLayout.ACTIONBAR_BAR_GAP_PX))
                .append(badge)
                .append(UiGlyphs.shift(HudLayout.ACTIONBAR_SECTION_GAP_PX))
                .append(UiGlyphs.glyph(UiGlyphs.ICON_MOCHI))
                .append(UiGlyphs.shift(HudLayout.ACTIONBAR_ICON_GAP_PX))
                .append(ammoComponent)
        }

        val shouldRefresh = actionBarKey != state.lastActionBarKey ||
            (tickCounter - state.lastActionBarSentTick) >= HudLayout.ACTIONBAR_REFRESH_INTERVAL_TICKS
        if (shouldRefresh) {
            player.sendActionBar(component)
            state.lastActionBarKey = actionBarKey
            state.lastActionBarSentTick = tickCounter
        }
    }

    private fun renderSidebar(
        state: PlayerHudState,
        session: SessionService,
        baseDefense: BaseDefenseService
    ) {
        val pool = baseDefense.repairMaterialPool
        val broken = baseDefense.getBrokenBlocks().size
        val sleep = session.getSleepStatus()
        val sleepNotice = (session as? SessionServiceImpl)?.isSleepNoticeActive == true
        val stage = session.currentStage

        val sleepLine = if (sleepNotice) {
            "<yellow><bold>◆ 就寝状況 ${sleep.sleepingCount}/${sleep.requiredCount}人</bold></yellow>"
        } else {
            "<gray>◆</gray> <white>就寝状況 ${sleep.sleepingCount}/${sleep.requiredCount}人</white>"
        }

        val (snowCount, dogCount) = allyCountProvider()
        val lines = listOf(
            "<gray>◆</gray> <white>味方稼働：</white><aqua>雪だるま ${snowCount}/2</aqua><gray>・</gray><gold>犬 ${dogCount}/1</gold>",
            "<gray>◆</gray> <white>修復資材 ${pool}/${HudLayout.REPAIR_POOL_DISPLAY_CAP}</white> <gray>(破損:${broken})</gray>",
            sleepLine,
            "<gold>★</gold> <yellow>目標：${stageObjectiveText(stage)}</yellow>"
        )

        if (lines == state.lastSidebarKeys) return
        val prevSize = state.lastSidebarKeys.size
        if (prevSize > lines.size) {
            for (idx in lines.size until prevSize) {
                state.scoreboard.resetScores("line_$idx")
            }
        }
        state.lastSidebarKeys = lines

        lines.forEachIndexed { idx, miniText ->
            val scoreValue = lines.size - idx
            val score = state.objective.getScore("line_$idx")
            score.score = scoreValue
            score.customName(mm.deserialize(miniText))
            score.numberFormat(NumberFormat.blank())
        }
    }

    private data class MochiHudSnapshot(
        val ammo: Int,
        val maxAmmo: Int,
        val holdingWeapon: Boolean,
        val cooldownRemainingMillis: Long
    )

    private fun resolveMochiHudSnapshot(player: Player): MochiHudSnapshot {
        val heldHandler = weaponRegistry.resolveHeldWeapon(player)
        if (heldHandler != null) {
            val hudState = heldHandler.getHudState(player, player.inventory.itemInMainHand)
            return MochiHudSnapshot(
                ammo = hudState.ammoCount,
                maxAmmo = maxOf(HudLayout.DEFAULT_MOCHI_AMMO_CAP, hudState.ammoCount),
                holdingWeapon = true,
                cooldownRemainingMillis = hudState.cooldownRemainingMillis
            )
        }
        val mochiCount = player.inventory.contents
            .filterNotNull()
            .filter {
                val id = skillService.identifyItem(it)
                id == ItemId.FRESH_MOCHI || id == ItemId.ROASTED_MOCHI
            }
            .sumOf { it.amount }
        return MochiHudSnapshot(
            ammo = mochiCount,
            maxAmmo = maxOf(HudLayout.DEFAULT_MOCHI_AMMO_CAP, mochiCount),
            holdingWeapon = false,
            cooldownRemainingMillis = 0L
        )
    }

    private fun seamlessPlate(leftGlyphRaw: String, rightGlyphRaw: String, joinShiftPx: Int): Component =
        Component.empty()
            .append(UiGlyphs.glyph(leftGlyphRaw))
            .append(UiGlyphs.shift(joinShiftPx))
            .append(UiGlyphs.glyph(rightGlyphRaw))

    private fun playToastSound(active: ToastQueue.ActiveToast) {
        val recipients = if (active.targetPlayerIds == null) {
            playerStates.keys.mapNotNull { Bukkit.getPlayer(it) }
        } else {
            active.targetPlayerIds.mapNotNull { Bukkit.getPlayer(it) }
        }
        val (sound, pitch) = when (active.toast.priority) {
            ToastPriority.CRITICAL -> Sound.BLOCK_NOTE_BLOCK_BASS to 0.75f
            ToastPriority.EVENT -> Sound.BLOCK_BELL_USE to 1.15f
            ToastPriority.INFO -> Sound.BLOCK_NOTE_BLOCK_CHIME to 1.2f
        }
        recipients.forEach { player ->
            player.playSound(player.location, sound, 0.85f, pitch)
        }
    }

    private fun stageBadgeText(stage: SeasonStage): String = when (stage) {
        SeasonStage.SHIWASU -> "第1節【師走】"
        SeasonStage.SHOGATSU -> "第2節【正月】"
        SeasonStage.SETSUBUN -> "第3節【節分】"
        SeasonStage.RISSHUN -> "【立春】"
    }

    private fun stageObjectiveText(stage: SeasonStage): String = when (stage) {
        SeasonStage.SHIWASU -> "資源調達と強化"
        SeasonStage.SHOGATSU -> "拠点防衛と修復"
        SeasonStage.SETSUBUN -> "雪鬼を討伐せよ"
        SeasonStage.RISSHUN -> "春を取り戻した！"
    }

    private fun formatStageTime(stage: SeasonStage, remainingSeconds: Int?): String {
        if (stage == SeasonStage.RISSHUN) return "春の朝"
        if (!stage.hasTimeLimit || remainingSeconds == null) return "∞ ボス戦"
        val safe = remainingSeconds.coerceAtLeast(0)
        val minutes = safe / 60
        val seconds = safe % 60
        return "%02d:%02d".format(minutes, seconds)
    }

    private fun tempColor(tempC: Int): NamedTextColor = when {
        tempC >= 10 -> NamedTextColor.GOLD
        tempC >= 0 -> NamedTextColor.GREEN
        tempC >= -10 -> NamedTextColor.AQUA
        else -> NamedTextColor.BLUE
    }

    @EventHandler
    fun onJoin(event: PlayerJoinEvent) {
        if (sessionProvider().phase != GamePhase.LOBBY) {
            attachPlayer(event.player)
        }
    }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        detachPlayer(event.player)
    }
}
