package jp.contest.winter.combat

import jp.contest.winter.core.SessionStatsTracker

import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.BaseDefenseService
import jp.contest.winter.api.BlockPos
import jp.contest.winter.api.CombatService
import jp.contest.winter.api.EnemyFactory
import jp.contest.winter.api.EnemyType
import jp.contest.winter.api.GameConfig
import jp.contest.winter.api.GamePhase
import jp.contest.winter.api.HudService
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.MapStageService
import jp.contest.winter.api.PdcKeys
import jp.contest.winter.api.SeasonStage
import jp.contest.winter.api.SessionService
import jp.contest.winter.api.TemperatureService
import jp.contest.winter.api.ToastPriority
import jp.contest.winter.api.ZoneId
import jp.contest.winter.display.DefaultDisplayFacade
import jp.contest.winter.display.MochiStretchMath
import jp.contest.winter.display.bettermodel.EnemyModelDefinition
import jp.contest.winter.display.bettermodel.ModelBridge
import jp.contest.winter.display.bettermodel.ModelConfig
import jp.contest.winter.display.bettermodel.NoOpModelBridge
import jp.contest.winter.skill.SkillServiceImpl
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Bukkit
import org.bukkit.Difficulty
import org.bukkit.GameMode
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.Particle
import org.bukkit.Sound
import org.bukkit.World
import org.bukkit.attribute.Attribute
import org.bukkit.entity.Entity
import org.bukkit.entity.Item
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Mob
import org.bukkit.entity.Player
import org.bukkit.entity.Projectile
import org.bukkit.entity.Snowball
import org.bukkit.inventory.ItemStack
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.CreatureSpawnEvent
import org.bukkit.event.entity.EntityDamageByEntityEvent
import org.bukkit.event.entity.EntityDeathEvent
import org.bukkit.event.entity.EntityTargetLivingEntityEvent
import org.bukkit.event.entity.ProjectileHitEvent
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.potion.PotionEffect
import org.bukkit.potion.PotionEffectType
import org.bukkit.scheduler.BukkitTask
import org.bukkit.util.Vector
import java.util.UUID
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * 敵Factory管理・ステージ別ウェーブ湧き制御・敵AI・飛び道具命中処理を統括するサービス。
 * AI・湧き処理は単一の 10tick 共有スケジューラへ集約する。
 */
class CombatServiceImpl(
    private val plugin: JavaPlugin,
    private val configProvider: () -> GameConfig,
    private val sessionService: SessionService,
    private val mapStageService: MapStageService,
    private val baseDefenseService: BaseDefenseService,
    private val temperatureService: TemperatureService,
    private val skillService: SkillServiceImpl,
    private val hudService: HudService,
    private val displayFacade: DefaultDisplayFacade,
    private val onSnowOniDefeated: () -> Unit
) : CombatService, Listener {

    private val config: GameConfig get() = configProvider()
    private val mm = MiniMessage.miniMessage()
    internal var stats: SessionStatsTracker? = null
    internal val gateNegotiation = GateNegotiation(enabled = true)

    private data class EnemyRuntimeState(
        val type: EnemyType,
        val homeLocation: Location,
        var lastNameplate: String? = null,
        var hearthAttackCooldownTicks: Long = 0L,
        var boulderCooldownTicks: Long = 60L,
        var summonCooldownTicks: Long = 160L,
        var actionState: EnemyActionState = EnemyActionState.NORMAL,
        var stateRemainingTicks: Long = 0L,
        var mouthOpenCooldownTicks: Long = Random.nextLong(
            CombatBalance.BANDIT_MOUTH_OPEN_INTERVAL_MIN_TICKS,
            CombatBalance.BANDIT_MOUTH_OPEN_INTERVAL_MAX_TICKS + 1L
        ),
        var pendingOniSkill: SnowOniWindupSkill? = null,
        var pendingOniTargetLoc: Location? = null,
        var modelDef: EnemyModelDefinition? = null,
        var oneShotAnimTicks: Long = 0L,
        var droppedSpecialLoot: Boolean = false,
        var mouthOpenElapsedTicks: Long = 0L,
        var mouthStuffedElapsedTicks: Long = 0L
    )

    private fun nextBanditMouthOpenInterval(): Long = Random.nextLong(
        CombatBalance.BANDIT_MOUTH_OPEN_INTERVAL_MIN_TICKS,
        CombatBalance.BANDIT_MOUTH_OPEN_INTERVAL_MAX_TICKS + 1L
    )

    private val factories = linkedMapOf<EnemyType, EnemyFactory>()
    private val enemyRuntimeStates = mutableMapOf<UUID, EnemyRuntimeState>()
    private val blockBreakHits = mutableMapOf<BlockPos, Int>()

    private var aiTask: BukkitTask? = null
    var kotatsuTrapService: KotatsuTrapService? = null
    var allySummonService: AllySummonService? = null
    var modelBridge: ModelBridge = NoOpModelBridge
    var modelConfig: ModelConfig = ModelConfig.EMPTY
    private var spawningActive: Boolean = false
    private var activeSpawningStage: SeasonStage = SeasonStage.SHIWASU
    private var activePlayerCount: Int = 1
    private var stageElapsedTicks: Long = 0L
    private var nextWaveTick: Long = 20L
    private var lastAnnouncedEscalationTier: Int = 0
    private var snowOniSpawnedThisStage: Boolean = false
    private var fallbackNoticeLoggedForStage: SeasonStage? = null
    private var pendingSpawnModelDef: EnemyModelDefinition? = null

    init {
        registerEnemyFactory(EnemyType.BANDIT, BanditEnemyFactory { pendingSpawnModelDef })
        registerEnemyFactory(EnemyType.SNOW_ONI, SnowOniEnemyFactory { pendingSpawnModelDef })
        registerEnemyFactory(EnemyType.ONI_MINION, OniMinionEnemyFactory { pendingSpawnModelDef })
    }

    override fun onEnable() {
        mapStageService.registerBlackoutHook(
            id = "winter_combat_cleanup",
            priority = 120
        ) { _, _, _ ->
            stopSpawning()
            clearAllCombatEntities(sessionService.sessionId)
        }
        startAiScheduler()
    }

    override fun onDisable() {
        stopAiScheduler()
        stopSpawning()
        mapStageService.unregisterBlackoutHook("winter_combat_cleanup")
        clearAllCombatEntities()
    }

    private fun startAiScheduler() {
        stopAiScheduler()
        aiTask = Bukkit.getScheduler().runTaskTimer(
            plugin,
            Runnable { tickCombatLoop() },
            CombatBalance.AI_TICK_INTERVAL,
            CombatBalance.AI_TICK_INTERVAL
        )
    }

    private fun stopAiScheduler() {
        aiTask?.cancel()
        aiTask = null
    }

    override fun registerEnemyFactory(type: EnemyType, factory: EnemyFactory) {
        factories[type] = factory
    }

    override fun spawnEnemy(type: EnemyType, location: Location): LivingEntity? {
        val factory = factories[type] ?: return null
        val world = location.world ?: return null
        if (world.difficulty == Difficulty.PEACEFUL) {
            world.difficulty = Difficulty.NORMAL
            plugin.logger.info("[CombatService] 敵スポーン保護のためワールド '${world.name}' の難易度を NORMAL に変更しました。")
        }
        val spawnLoc = location.clone()
        spawnLoc.chunk.load(true)
        val playerCount = sessionService.getParticipants().size
            .takeIf { it > 0 }
            ?: Bukkit.getOnlinePlayers().size.coerceAtLeast(1)
        val scaling = config.presets.playerScaling
        val difficultyScale = 1.0 + scaling.enemyHpPerExtraPlayer * scaling.extraPlayers(playerCount)

        val preResolvedDef = if (modelBridge.isAvailable) {
            modelConfig.resolveEnemyBinding(type)?.takeIf { modelBridge.isModelLoaded(it.modelId) }
        } else {
            null
        }
        val entity = try {
            pendingSpawnModelDef = preResolvedDef
            factory.spawn(spawnLoc, sessionService.sessionId, difficultyScale)
        } finally {
            pendingSpawnModelDef = null
        }
        entity.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionService.sessionId)
        entity.persistentDataContainer.set(PdcKeys.ENEMY_TYPE, PersistentDataType.STRING, type.name)
        val plate = EnemyNameplates.applyIfChanged(entity, type, null)
        val modelDef = attachConfiguredEnemyModel(entity, type, preResolvedDef)
        enemyRuntimeStates[entity.uniqueId] = EnemyRuntimeState(
            type = type,
            homeLocation = Location(world, spawnLoc.x, spawnLoc.y, spawnLoc.z),
            lastNameplate = plate,
            modelDef = modelDef,
            oneShotAnimTicks = if (modelDef?.animation("spawn") != null) 40L else 0L
        )
        return entity
    }

    private fun attachConfiguredEnemyModel(
        entity: LivingEntity,
        type: EnemyType,
        preResolvedDef: EnemyModelDefinition?
    ): EnemyModelDefinition? {
        if (!modelBridge.isAvailable) return null
        val def = preResolvedDef
            ?: modelConfig.resolveEnemyBinding(type)?.takeIf { modelBridge.isModelLoaded(it.modelId) }
            ?: return null
        if (!modelBridge.attachEntityModel(entity, def.modelId)) {
            // アタッチ失敗時のみバニラ表示へ安全復元
            entity.isInvisible = false
            applyVanillaFallbackEquipment(entity, type)
            if (type == EnemyType.SNOW_ONI) {
                entity.getAttribute(Attribute.SCALE)?.baseValue = CombatBalance.SNOW_ONI_SCALE
            }
            return null
        }

        def.entityScaleOverride?.let { scale ->
            entity.getAttribute(Attribute.SCALE)?.baseValue = scale
        }
        val spawnAnim = def.animation("spawn")
        if (spawnAnim != null) {
            modelBridge.playAnimation(entity, spawnAnim, loop = null)
        } else {
            def.animation("idle")?.let { modelBridge.playAnimation(entity, it, loop = true) }
        }
        return def
    }

    /**
     * `/winter model attach <modelId>` で既存敵のモデルを上書きした際、
     * AIアニメーション・口ボーン判定・スケールを新モデル定義へ同期する。
     */
    fun syncAttachedModelOverride(entity: Entity, modelId: String) {
        val state = enemyRuntimeStates[entity.uniqueId] ?: return
        val newDef = modelConfig.enemies[modelId]
        state.modelDef = newDef
        state.oneShotAnimTicks = 0L
        if (entity is LivingEntity) {
            val scaleAttr = entity.getAttribute(Attribute.SCALE)
            if (newDef?.entityScaleOverride != null) {
                scaleAttr?.baseValue = newDef.entityScaleOverride
            } else {
                scaleAttr?.baseValue = when (state.type) {
                    EnemyType.SNOW_ONI -> CombatBalance.SNOW_ONI_SCALE
                    EnemyType.ONI_MINION -> 0.78
                    EnemyType.BANDIT -> 1.0
                }
            }
            newDef?.animation("idle")?.let { idleAnim ->
                modelBridge.playAnimation(entity, idleAnim, loop = true, forceRestart = true)
            }
        }
    }

    private fun playEnemyStateAnim(
        entity: LivingEntity,
        state: EnemyRuntimeState,
        stateKey: String,
        loop: Boolean? = null,
        forceRestart: Boolean = false,
        protectTicks: Long = 0L
    ) {
        val def = state.modelDef ?: return
        val animName = def.animation(stateKey) ?: return
        if (modelBridge.playAnimation(entity, animName, loop = loop, forceRestart = forceRestart) && protectTicks > 0L) {
            state.oneShotAnimTicks = protectTicks
        }
    }

    private fun resolveMouthFxLocation(mob: Mob, state: EnemyRuntimeState): Location {
        val boneName = state.modelDef?.mouthBone
        if (boneName != null) {
            modelBridge.getBoneWorldLocation(mob, boneName)?.let { return it }
        }
        return mob.eyeLocation.clone().add(mob.eyeLocation.direction.multiply(mob.width * 0.45))
    }

    override fun startStageSpawning(stage: SeasonStage, playerCount: Int) {
        gateNegotiation.syncSession(sessionService.sessionId)
        gateNegotiation.leaveStage()
        stageElapsedTicks = 0L
        lastAnnouncedEscalationTier = 0
        snowOniSpawnedThisStage = false
        blockBreakHits.clear()

        if (stage == SeasonStage.RISSHUN) {
            spawningActive = false
            clearAllCombatEntities(sessionService.sessionId)
            return
        }

        activeSpawningStage = stage
        if (stage == SeasonStage.SHOGATSU) gateNegotiation.enterShogatsu(stageElapsedTicks)
        activePlayerCount = playerCount.coerceAtLeast(1)
        spawningActive = true
        fallbackNoticeLoggedForStage = null
        nextWaveTick = when (stage) {
            SeasonStage.SHIWASU -> 20L
            SeasonStage.SHOGATSU -> 30L
            SeasonStage.SETSUBUN -> 80L
            SeasonStage.RISSHUN -> 0L
        }
    }

    override fun stopSpawning() {
        spawningActive = false
        gateNegotiation.leaveStage()
    }

    private fun isShogatsuRaidActive(): Boolean =
        spawningActive && activeSpawningStage == SeasonStage.SHOGATSU &&
            sessionService.phase == GamePhase.ACTIVE && sessionService.currentStage == SeasonStage.SHOGATSU

    internal fun gateRound(player: Player): Long? =
        gateNegotiation.openRound.takeIf {
            isShogatsuRaidActive() && player.uniqueId in sessionService.getParticipants()
        }

    internal fun gateStatus(): GateStatus {
        gateNegotiation.syncSession(sessionService.sessionId)
        return gateNegotiation.status
    }

    internal fun setGateNegotiationEnabled(enabled: Boolean) {
        val cancelled = gateNegotiation.setEnabled(enabled)
        if (cancelled && isShogatsuRaidActive()) {
            stats?.gateResult(GateStatus.CANCELLED.label)
            announceGate("<yellow>門前交渉は中止。通常通り、野盗の襲撃が始まります。</yellow>")
        }
    }

    internal fun resetGateNegotiation() {
        gateNegotiation.syncSession(sessionService.sessionId)
        gateNegotiation.reset()
        if (isShogatsuRaidActive()) {
            gateNegotiation.enterShogatsu(stageElapsedTicks)
            if (gateNegotiation.enabled) {
                nextWaveTick = min(nextWaveTick, stageElapsedTicks + GateNegotiation.START_DELAY)
            }
        }
    }

    internal fun selectGateChoice(
        player: Player,
        round: Long,
        choice: GateChoice,
        consume: () -> Boolean
    ): GateSelection {
        if (gateRound(player) != round) return GateSelection.CLOSED
        val result = gateNegotiation.select(round, choice, stageElapsedTicks, consume)
        if (result != GateSelection.ACCEPTED) return result
        stats?.gateResult(when (choice) {
            GateChoice.OFFER_FOOD -> "料理を振る舞い、襲撃を遅らせた"
            GateChoice.INTIMIDATE -> "威嚇により野盗が増援を呼んだ"
            GateChoice.THROW_MOCHI -> "頭目に餅が命中し、先陣を足止め"
        })
        when (choice) {
            GateChoice.OFFER_FOOD -> announceGate("<gold>頭目は料理を受け取った。襲撃が35秒遅れ、襲撃開始から60秒間、野盗の柵破壊が弱まります。</gold>")
            GateChoice.INTIMIDATE -> announceGate("<gold>威嚇に応じ、野盗が増員して襲撃開始！ 正月の野盗から強化資材が多く手に入ります。</gold>")
            GateChoice.THROW_MOCHI -> announceGate(
                "<gold>べちっ！ 餅が頭目の顔面に直撃！ 最初の野盗一団は足が鈍り、口を開けた状態で接近します。</gold>",
                Sound.ENTITY_SLIME_SQUISH
            )
        }
        return result
    }

    private fun announceGate(message: String, sound: Sound? = null) {
        hudService.pushToast(mm.deserialize(message), ToastPriority.EVENT, 100L)
        if (sound != null) {
            val participants = sessionService.getParticipants()
            for (player in Bukkit.getOnlinePlayers()) {
                if (player.uniqueId in participants) player.playSound(player.location, sound, 1.0f, 0.85f)
            }
        }
    }

    override fun isBossAlive(): Boolean = getActiveEnemyCount(EnemyType.SNOW_ONI) > 0

    override fun getActiveEnemyCount(type: EnemyType?): Int {
        var count = 0
        for (world in Bukkit.getWorlds()) {
            for (entity in world.livingEntities) {
                if (entity.isDead) continue
                val enemyType = resolveEnemyType(entity) ?: continue
                if (type == null || enemyType == type) {
                    count++
                }
            }
        }
        return count
    }

    override fun despawnAllEnemies(sessionId: String?): Int {
        var removed = 0
        for (world in Bukkit.getWorlds()) {
            for (entity in world.livingEntities) {
                val pdc = entity.persistentDataContainer
                if (!pdc.has(PdcKeys.ENEMY_TYPE, PersistentDataType.STRING)) continue
                if (sessionId != null) {
                    val taggedSession = pdc.get(PdcKeys.SESSION_ID, PersistentDataType.STRING)
                    if (taggedSession != sessionId) continue
                }
                enemyRuntimeStates.remove(entity.uniqueId)
                modelBridge.detachModel(entity.uniqueId)
                entity.remove()
                removed++
            }
        }
        if (sessionId == null) {
            enemyRuntimeStates.clear()
        }
        blockBreakHits.clear()
        return removed
    }

    /**
     * 設置物を残したまま、セッション内の全敵・戦闘飛び道具・伸びるお餅 Display・敵ドロップアイテムを一括削除する。
     */
    fun clearAllCombatEntities(sessionId: String? = null): Int {
        var removed = despawnAllEnemies(sessionId)
        for (world in Bukkit.getWorlds()) {
            for (entity in world.entities) {
                if (entity !is Projectile) continue
                val pdc = entity.persistentDataContainer
                if (!pdc.has(PdcKeys.PROJECTILE_ID, PersistentDataType.STRING)) continue
                if (sessionId != null) {
                    val taggedSession = pdc.get(PdcKeys.SESSION_ID, PersistentDataType.STRING)
                    if (taggedSession != sessionId) continue
                }
                displayFacade.removeProjectileDisplay(entity.uniqueId)
                entity.remove()
                removed++
            }
        }
        removed += clearDroppedEnemyItems(sessionId)
        removed += displayFacade.clearCombatDisplays(sessionId)
        return removed
    }

    /**
     * 敵がドロップしてワールドに残っているアイテムを一括削除する。
     */
    fun clearDroppedEnemyItems(sessionId: String? = null): Int {
        var removed = 0
        for (world in Bukkit.getWorlds()) {
            for (item in world.getEntitiesByClass(Item::class.java)) {
                val pdc = item.persistentDataContainer
                if (!pdc.has(CombatBalance.KEY_ENEMY_DROP, PersistentDataType.BYTE)) continue
                if (sessionId != null) {
                    val taggedSession = pdc.get(PdcKeys.SESSION_ID, PersistentDataType.STRING)
                    if (taggedSession != sessionId) continue
                }
                item.remove()
                removed++
            }
        }
        return removed
    }

    private fun dropEnemyItem(world: World, location: Location, item: ItemStack): Item {
        val dropped = world.dropItemNaturally(location, item)
        dropped.isPersistent = false
        dropped.persistentDataContainer.set(
            PdcKeys.SESSION_ID,
            PersistentDataType.STRING,
            sessionService.sessionId
        )
        dropped.persistentDataContainer.set(
            CombatBalance.KEY_ENEMY_DROP,
            PersistentDataType.BYTE,
            1
        )
        return dropped
    }

    fun getCombatStatusSnapshot(): CombatStatusSnapshot {
        var bandits = 0
        var snowOnis = 0
        var minions = 0
        var bossHp: Double? = null
        var bossMaxHp: Double? = null

        for (world in Bukkit.getWorlds()) {
            for (entity in world.livingEntities) {
                if (entity.isDead) continue
                when (resolveEnemyType(entity)) {
                    EnemyType.BANDIT -> bandits++
                    EnemyType.SNOW_ONI -> {
                        snowOnis++
                        if (bossHp == null) {
                            bossHp = entity.health
                            bossMaxHp = entity.getAttribute(Attribute.MAX_HEALTH)?.value
                                ?: CombatBalance.SNOW_ONI_BASE_HP
                        }
                    }
                    EnemyType.ONI_MINION -> minions++
                    null -> Unit
                }
            }
        }

        val elapsedSeconds = (stageElapsedTicks / 20L).toInt()
        val plan = CombatLogic.computeStageSpawnPlan(
            stage = sessionService.currentStage,
            playerCount = activePlayerCount,
            elapsedSeconds = elapsedSeconds,
            raidGraceSeconds = sessionService.activePresetEntry.raidGraceSeconds,
            scaling = config.presets.playerScaling
        )
        return CombatStatusSnapshot(
            activeStage = sessionService.currentStage,
            spawningActive = spawningActive,
            escalationTier = plan.escalationTier,
            totalEnemies = bandits + snowOnis + minions,
            banditCount = bandits,
            snowOniCount = snowOnis,
            minionCount = minions,
            snowOniHp = bossHp,
            snowOniMaxHp = bossMaxHp,
            activeStretchingMochiCount = displayFacade.getActiveStretchingMochiCount()
        )
    }

    private fun tickCombatLoop() {
        if (sessionService.phase == GamePhase.ACTIVE) {
            val activeWorld = mapStageService.getWorld(sessionService.currentStage)
            val activeEnemies = if (activeWorld != null) {
                activeWorld.livingEntities.filter { !it.isDead && resolveEnemyType(it) != null }
            } else {
                emptyList()
            }
            tickWaveSpawning(activeWorld, activeEnemies)
            kotatsuTrapService?.tickTraps(CombatBalance.AI_TICK_INTERVAL)
            allySummonService?.tickAllies(CombatBalance.AI_TICK_INTERVAL, activeEnemies)
            tickEnemyAi(activeWorld, activeEnemies, allowBaseAttack = true)
            return
        }

        // ロビー等の非ACTIVEフェーズでもデバッグ召喚された敵の状態タイマー（開口5秒・餅詰まり・プレート消去・アニメ）を進める
        val debugEnemies = buildList {
            for (world in Bukkit.getWorlds()) {
                for (entity in world.livingEntities) {
                    if (!entity.isDead && resolveEnemyType(entity) != null) {
                        add(entity)
                    }
                }
            }
        }
        if (debugEnemies.isNotEmpty()) {
            tickEnemyAi(debugEnemies.first().world, debugEnemies, allowBaseAttack = false)
        }
    }

    private fun countInSnapshot(enemies: List<LivingEntity>, type: EnemyType): Int =
        enemies.count { !it.isDead && resolveEnemyType(it) == type }

    private fun tickWaveSpawning(activeWorld: World?, activeEnemies: List<LivingEntity>) {
        if (!spawningActive || sessionService.phase != GamePhase.ACTIVE) return
        val shogatsuRaid = isShogatsuRaidActive()
        val world = mapStageService.getWorld(activeSpawningStage)
        if (world == null && !shogatsuRaid) return
        stageElapsedTicks += CombatBalance.AI_TICK_INTERVAL
        if (shogatsuRaid) {
            when (gateNegotiation.advance(stageElapsedTicks)) {
                GateStatus.OPEN -> {
                    stats?.gateResult("交渉未成立")
                    announceGate(
                        "<gold>門前に吹雪の野盗の頭目が現れた！拠点管理盤または /winter negotiate で交渉せよ！</gold>",
                        Sound.BLOCK_BELL_RESONATE
                    )
                }
                GateStatus.TIMED_OUT -> {
                    stats?.gateResult(GateStatus.TIMED_OUT.label)
                    announceGate("<yellow>交渉時間切れ。通常通り、野盗の襲撃が始まります。</yellow>")
                }
                else -> Unit
            }
            if (!gateNegotiation.allowsWave(stageElapsedTicks)) return
        }
        if (world == null) return
        val useSnapshot = activeWorld == world

        val elapsedSeconds = (stageElapsedTicks / 20L).toInt()
        val plan = CombatLogic.computeStageSpawnPlan(
            stage = activeSpawningStage,
            playerCount = activePlayerCount,
            elapsedSeconds = elapsedSeconds,
            raidGraceSeconds = sessionService.activePresetEntry.raidGraceSeconds,
            scaling = config.presets.playerScaling
        )

        // 第3節: 雪鬼ボス出現（1体のみ）
        if (activeSpawningStage == SeasonStage.SETSUBUN && !snowOniSpawnedThisStage && stageElapsedTicks >= 20L) {
            snowOniSpawnedThisStage = true
            val bossLoc = resolveSafeBossSpawnLocation(world)
            val spawned = spawnEnemy(EnemyType.SNOW_ONI, bossLoc)
            if (spawned != null) {
                plugin.logger.info(
                    "[CombatService] 雪鬼出現: loc=(${bossLoc.blockX},${bossLoc.blockY},${bossLoc.blockZ}) world=${world.name}"
                )
                hudService.pushToast(
                    mm.deserialize("<aqua><bold>極寒の元凶『雪鬼』が現れた！</bold></aqua>"),
                    ToastPriority.CRITICAL,
                    100L
                )
                for (player in Bukkit.getOnlinePlayers()) {
                    player.playSound(player.location, Sound.ENTITY_WARDEN_ROAR, 1.0f, 0.75f)
                    player.playSound(player.location, Sound.ENTITY_WITHER_SPAWN, 0.65f, 0.8f)
                }
            }
        }

        if (stageElapsedTicks < nextWaveTick) return
        nextWaveTick = stageElapsedTicks + plan.waveIntervalTicks.coerceAtLeast(100L)

        when (activeSpawningStage) {
            SeasonStage.SHIWASU -> {
                val safeLocs = resolveEffectiveAnchors(
                    world = world,
                    primary = config.mapAnchors.enemySpawns.cityBandits,
                    secondary = config.mapAnchors.enemySpawns.raidBandits,
                    defaultDistFromHearth = 34.0
                )
                if (safeLocs.isEmpty()) return
                val activeBandits = if (useSnapshot) countInSnapshot(activeEnemies, EnemyType.BANDIT) else getActiveEnemyCount(EnemyType.BANDIT)
                val toSpawn = min(plan.waveBanditCount, (plan.maxConcurrentBandits - activeBandits).coerceAtLeast(0))
                if (toSpawn > 0) {
                    var spawnedCount = 0
                    var lastLoc: Location? = null
                    repeat(toSpawn) {
                        val loc = snapToSafeGround(jitterLocation(safeLocs.random(), 1.4), config.mapAnchors.hearth.y)
                        if (spawnEnemy(EnemyType.BANDIT, loc) != null) {
                            spawnedCount++
                            lastLoc = loc
                        }
                    }
                    lastLoc?.let {
                        plugin.logger.info("[CombatService] ウェーブ出現: stage=SHIWASU type=BANDIT count=$spawnedCount loc=(${it.blockX},${it.blockY},${it.blockZ})")
                    }
                }
            }
            SeasonStage.SHOGATSU -> {
                val safeLocs = resolveEffectiveAnchors(
                    world = world,
                    primary = config.mapAnchors.enemySpawns.raidBandits,
                    secondary = config.mapAnchors.enemySpawns.cityBandits,
                    defaultDistFromHearth = 24.0
                )
                if (safeLocs.isEmpty()) return
                val activeBandits = if (useSnapshot) countInSnapshot(activeEnemies, EnemyType.BANDIT) else getActiveEnemyCount(EnemyType.BANDIT)
                val extraBandits = if (gateNegotiation.bonusBandits) 1 else 0
                val toSpawn = min(plan.waveBanditCount + extraBandits, (plan.maxConcurrentBandits + extraBandits - activeBandits).coerceAtLeast(0))
                val ambush = gateNegotiation.firstWaveAmbush
                if (toSpawn > 0) {
                    var spawnedCount = 0
                    var lastLoc: Location? = null
                    repeat(toSpawn) {
                        val loc = snapToSafeGround(jitterLocation(safeLocs.random(), 1.6), config.mapAnchors.hearth.y)
                        val enemy = spawnEnemy(EnemyType.BANDIT, loc)
                        if (enemy != null) {
                            spawnedCount++
                            lastLoc = loc
                            if (ambush && enemy is Mob) {
                                enemyRuntimeStates[enemy.uniqueId]?.let {
                                    enterMouthOpen(enemy, EnemyType.BANDIT, it, durationTicks = 70L)
                                }
                            }
                        }
                    }
                    lastLoc?.let {
                        plugin.logger.info("[CombatService] ウェーブ出現: stage=SHOGATSU type=BANDIT count=$spawnedCount loc=(${it.blockX},${it.blockY},${it.blockZ})")
                    }
                    if (spawnedCount > 0) {
                        gateNegotiation.markFirstWaveSpawned()
                        hudService.pushToast(
                            mm.deserialize("<yellow>野盗の一団が橋から接近！（${spawnedCount}体）</yellow>"),
                            ToastPriority.EVENT,
                            70L
                        )
                        for (player in world.players) {
                            player.playSound(player.location, Sound.EVENT_RAID_HORN, 0.8f, 1.1f)
                        }
                    }
                }
            }
            SeasonStage.SETSUBUN -> {
                val bossAlive = if (useSnapshot) countInSnapshot(activeEnemies, EnemyType.SNOW_ONI) > 0 else isBossAlive()
                if (!bossAlive) return
                if (plan.escalationTier > lastAnnouncedEscalationTier) {
                    lastAnnouncedEscalationTier = plan.escalationTier
                    hudService.pushToast(
                        mm.deserialize("<gold>吹雪が激化し、敵の攻勢が強まっている！（圧力 Lv.${plan.escalationTier}）</gold>"),
                        ToastPriority.EVENT,
                        70L
                    )
                }

                val banditLocs = resolveEffectiveAnchors(
                    world = world,
                    primary = config.mapAnchors.enemySpawns.raidBandits,
                    secondary = config.mapAnchors.enemySpawns.cityBandits,
                    defaultDistFromHearth = 24.0
                )
                val activeBandits = if (useSnapshot) countInSnapshot(activeEnemies, EnemyType.BANDIT) else getActiveEnemyCount(EnemyType.BANDIT)
                val banditsToSpawn = min(
                    plan.waveBanditCount,
                    (plan.maxConcurrentBandits - activeBandits).coerceAtLeast(0)
                )
                if (banditLocs.isNotEmpty() && banditsToSpawn > 0) {
                    repeat(banditsToSpawn) {
                        val loc = snapToSafeGround(jitterLocation(banditLocs.random(), 1.6), config.mapAnchors.hearth.y)
                        spawnEnemy(EnemyType.BANDIT, loc)
                    }
                    plugin.logger.info("[CombatService] ウェーブ出現: stage=SETSUBUN type=BANDIT count=$banditsToSpawn")
                }

                val minionLocs = resolveEffectiveAnchors(
                    world = world,
                    primary = config.mapAnchors.enemySpawns.oniMinions,
                    secondary = config.mapAnchors.enemySpawns.raidBandits,
                    defaultDistFromHearth = 24.0
                )
                val activeMinions = if (useSnapshot) countInSnapshot(activeEnemies, EnemyType.ONI_MINION) else getActiveEnemyCount(EnemyType.ONI_MINION)
                val minionsToSpawn = min(
                    plan.waveMinionCount,
                    (plan.maxConcurrentMinions - activeMinions).coerceAtLeast(0)
                )
                if (minionLocs.isNotEmpty() && minionsToSpawn > 0) {
                    repeat(minionsToSpawn) {
                        val loc = snapToSafeGround(jitterLocation(minionLocs.random(), 1.8), config.mapAnchors.hearth.y)
                        spawnEnemy(EnemyType.ONI_MINION, loc)
                    }
                    plugin.logger.info("[CombatService] ウェーブ出現: stage=SETSUBUN type=ONI_MINION count=$minionsToSpawn")
                }
            }
            SeasonStage.RISSHUN -> Unit
        }
    }

    private fun tickEnemyAi(
        activeWorld: World?,
        activeEnemies: List<LivingEntity>,
        allowBaseAttack: Boolean = true
    ) {
        // 死去・消滅した敵のランタイム状態を掃除
        enemyRuntimeStates.keys.removeIf { uuid ->
            val entity = Bukkit.getEntity(uuid)
            entity == null || !entity.isValid || entity.isDead
        }

        val currentStage = sessionService.currentStage
        val world = activeWorld ?: return
        val hearthLoc = config.mapAnchors.hearth.toLocation(world)
        for (entity in activeEnemies) {
            if (entity.isDead) continue
            val type = resolveEnemyType(entity) ?: continue
            val state = enemyRuntimeStates.getOrPut(entity.uniqueId) {
                EnemyRuntimeState(type = type, homeLocation = entity.location.clone())
            }

            state.lastNameplate = EnemyNameplates.applyIfChanged(entity, type, state.lastNameplate)
            val mob = entity as? Mob ?: continue
            if (state.oneShotAnimTicks > 0L) {
                state.oneShotAnimTicks = (state.oneShotAnimTicks - CombatBalance.AI_TICK_INTERVAL).coerceAtLeast(0L)
            }

            if (kotatsuTrapService?.isEnemySleeping(mob.uniqueId) == true) {
                playEnemyStateAnim(mob, state, "stun", loop = true)
                continue
            }

                if (state.actionState == EnemyActionState.MOUTH_STUFFED_STUN) {
                    state.stateRemainingTicks -= CombatBalance.AI_TICK_INTERVAL
                    state.mouthStuffedElapsedTicks += CombatBalance.AI_TICK_INTERVAL
                    mob.target = null
                    mob.pathfinder.stopPathfinding()
                    val v = mob.velocity
                    mob.velocity = Vector(0.0, v.y, 0.0)
                    mob.addPotionEffect(PotionEffect(PotionEffectType.SLOWNESS, 15, 6, false, false, false))
                    mob.addPotionEffect(PotionEffect(PotionEffectType.WEAKNESS, 15, 4, false, false, false))

                    if (state.stateRemainingTicks <= 10L) {
                        playEnemyStateAnim(mob, state, "mochi_spit", loop = null)
                    } else if (type == EnemyType.SNOW_ONI && state.mouthStuffedElapsedTicks == 10L && state.modelDef?.animation("mochi_cheeks_expand") != null) {
                        playEnemyStateAnim(mob, state, "mochi_cheeks_expand", loop = null)
                    } else if (state.mouthStuffedElapsedTicks >= (if (type == EnemyType.SNOW_ONI) 20L else 10L)) {
                        playEnemyStateAnim(mob, state, "mochi_choke_loop", loop = true)
                    }

                    val faceLoc = resolveMouthFxLocation(mob, state)
                    mob.world.playSound(faceLoc, Sound.ENTITY_SLIME_SQUISH, 0.55f, 1.4f)
                    mob.world.spawnParticle(Particle.CLOUD, faceLoc, 3, 0.25, 0.18, 0.25, 0.02)
                    mob.world.spawnParticle(Particle.SNOWFLAKE, faceLoc, 4, 0.28, 0.22, 0.28, 0.03)

                    if (state.stateRemainingTicks <= 0L) {
                        state.actionState = EnemyActionState.NORMAL
                        state.stateRemainingTicks = 0L
                        state.mouthStuffedElapsedTicks = 0L
                        state.mouthOpenCooldownTicks = nextBanditMouthOpenInterval()
                        displayFacade.removeMochiCheeks(mob.uniqueId)
                        playEnemyStateAnim(mob, state, "mochi_recover", loop = null, forceRestart = true, protectTicks = 20L)
                    }
                    continue
                }

                if (state.actionState == EnemyActionState.MOUTH_OPEN) {
                    state.stateRemainingTicks -= CombatBalance.AI_TICK_INTERVAL
                    state.mouthOpenElapsedTicks += CombatBalance.AI_TICK_INTERVAL
                    mob.target = null
                    mob.pathfinder.stopPathfinding()
                    findNearestDefender(mob.location, 32.0)?.let { faceLocation(mob, it.location) }
                    val openStartTicks = if (type == EnemyType.SNOW_ONI) 20L else 10L
                    if (state.mouthOpenElapsedTicks >= openStartTicks) {
                        playEnemyStateAnim(mob, state, "mouth_open_loop", loop = true)
                    }
                    val mouthLoc = resolveMouthFxLocation(mob, state)
                    mob.world.spawnParticle(
                        if (type == EnemyType.SNOW_ONI) Particle.SNOWFLAKE else Particle.CLOUD,
                        mouthLoc,
                        4,
                        0.2,
                        0.15,
                        0.2,
                        0.02
                    )

                    if (state.stateRemainingTicks <= 0L) {
                        state.actionState = EnemyActionState.NORMAL
                        state.stateRemainingTicks = 0L
                        state.mouthOpenElapsedTicks = 0L
                        displayFacade.removeEnemyAlertPlate(mob.uniqueId)
                        if (type == EnemyType.SNOW_ONI) {
                            val skill = state.pendingOniSkill
                            val pendingTarget = state.pendingOniTargetLoc
                            state.pendingOniSkill = null
                            state.pendingOniTargetLoc = null
                            when (skill) {
                                SnowOniWindupSkill.BOULDER -> {
                                    playEnemyStateAnim(mob, state, "snowball_throw", loop = null, forceRestart = true, protectTicks = 20L)
                                    val targetLoc = pendingTarget ?: hearthLoc.clone().add(0.0, 1.0, 0.0)
                                    throwSnowBoulder(mob, targetLoc)
                                }
                                SnowOniWindupSkill.SUMMON -> {
                                    playEnemyStateAnim(mob, state, "roar_start", loop = null, forceRestart = true, protectTicks = 20L)
                                    summonOniMinions(mob)
                                }
                                null -> playEnemyStateAnim(mob, state, "mouth_open_end", loop = null, forceRestart = true, protectTicks = 10L)
                            }
                        } else {
                            playEnemyStateAnim(mob, state, "mouth_open_end", loop = null, forceRestart = true, protectTicks = 10L)
                            state.mouthOpenCooldownTicks = nextBanditMouthOpenInterval()
                        }
                    }
                    continue
                }

                // 通常状態のロコモーション／拘束／焼き餅アニメ同期
                if (state.oneShotAnimTicks <= 0L && state.modelDef != null) {
                    val horizSpeedSq = mob.velocity.x * mob.velocity.x + mob.velocity.z * mob.velocity.z
                    when {
                        mob.fireTicks > 0 && state.modelDef?.animation("mochi_hot") != null ->
                            playEnemyStateAnim(mob, state, "mochi_hot", loop = true)
                        mob.hasPotionEffect(PotionEffectType.SLOWNESS) && state.modelDef?.animation("mochi_stuck") != null ->
                            playEnemyStateAnim(mob, state, "mochi_stuck", loop = true)
                        mob.target != null || horizSpeedSq > 0.008 ->
                            playEnemyStateAnim(mob, state, if (horizSpeedSq > 0.03) "run" else "walk", loop = true)
                        else ->
                            playEnemyStateAnim(mob, state, "idle", loop = true)
                    }
                }

                if (!allowBaseAttack) {
                    continue
                }

                when (type) {
                    EnemyType.BANDIT -> {
                        if (kotatsuTrapService?.tryAttractOrCapture(mob, type) == true) {
                            continue
                        }
                        state.mouthOpenCooldownTicks -= CombatBalance.AI_TICK_INTERVAL
                        if (state.mouthOpenCooldownTicks <= 0L && findNearestDefender(mob.location, 24.0) != null) {
                            enterMouthOpen(
                                mob = mob,
                                type = type,
                                state = state,
                                durationTicks = CombatBalance.BANDIT_MOUTH_OPEN_DURATION_TICKS
                            )
                            continue
                        }
                        if (currentStage == SeasonStage.SHIWASU) {
                            tickCityBanditAi(mob, state)
                        } else {
                            advanceAndAttackBase(
                                mob = mob,
                                type = type,
                                state = state,
                                hearthLoc = hearthLoc,
                                hitsToBreak = CombatBalance.BANDIT_BLOCK_HITS_TO_BREAK *
                                    if (currentStage == SeasonStage.SHOGATSU && gateNegotiation.weakFenceAttacks(stageElapsedTicks)) 2 else 1,
                                hearthRange = 3.2,
                                hearthDamage = CombatBalance.BANDIT_HEARTH_DAMAGE,
                                playerAggroRange = 8.5,
                                moveSpeed = 1.05
                            )
                        }
                    }
                    EnemyType.ONI_MINION -> {
                        if (kotatsuTrapService?.tryAttractOrCapture(mob, type) == true) {
                            continue
                        }
                        advanceAndAttackBase(
                            mob = mob,
                            type = type,
                            state = state,
                            hearthLoc = hearthLoc,
                            hitsToBreak = CombatBalance.ONI_MINION_BLOCK_HITS_TO_BREAK,
                            hearthRange = 3.0,
                            hearthDamage = CombatBalance.ONI_MINION_HEARTH_DAMAGE,
                            playerAggroRange = 6.5,
                            moveSpeed = 1.15
                        )
                    }
                    EnemyType.SNOW_ONI -> {
                        kotatsuTrapService?.checkAndSmashBySnowOni(mob)
                        tickSnowOniAi(mob, state, hearthLoc)
                    }
                }
        }
    }

    private fun tickCityBanditAi(mob: Mob, state: EnemyRuntimeState) {
        val rangeSq = CombatBalance.BANDIT_CITY_AGGRO_RANGE * CombatBalance.BANDIT_CITY_AGGRO_RANGE
        val targetPlayer = mob.world.players
            .filter { p ->
                !p.isDead &&
                    p.gameMode != GameMode.CREATIVE &&
                    p.gameMode != GameMode.SPECTATOR &&
                    !temperatureService.isFrozen(p.uniqueId) &&
                    mapStageService.resolveZone(p.location) == ZoneId.CITY &&
                    p.location.distanceSquared(mob.location) <= rangeSq
            }
            .minByOrNull { it.location.distanceSquared(mob.location) }

        if (targetPlayer != null) {
            mob.target = targetPlayer
        } else {
            mob.target = null
            if (mapStageService.resolveZone(mob.location) != ZoneId.CITY) {
                mob.pathfinder.moveTo(state.homeLocation, 1.0)
            }
        }
    }

    private fun tickSnowOniAi(mob: Mob, state: EnemyRuntimeState, hearthLoc: Location) {
        advanceAndAttackBase(
            mob = mob,
            type = EnemyType.SNOW_ONI,
            state = state,
            hearthLoc = hearthLoc,
            hitsToBreak = 1,
            hearthRange = 6.8,
            hearthDamage = CombatBalance.SNOW_ONI_HEARTH_MELEE_DAMAGE,
            playerAggroRange = 14.0,
            moveSpeed = 1.0
        )

        // パターン1: 大囲炉裏・防衛プレイヤーへの大型雪塊投擲（雄叫び予備動作あり）
        state.boulderCooldownTicks -= CombatBalance.AI_TICK_INTERVAL
        if (state.boulderCooldownTicks <= 0L) {
            val hearthDistSq = mob.location.distanceSquared(hearthLoc)
            val nearestDefender = findNearestDefender(mob.location, 28.0)
            if (hearthDistSq <= 42.0 * 42.0 || nearestDefender != null) {
                state.boulderCooldownTicks = CombatBalance.SNOW_ONI_BOULDER_COOLDOWN_TICKS
                val aimDefender = nearestDefender != null &&
                    nearestDefender.location.distanceSquared(mob.location) <= 22.0 * 22.0 &&
                    Random.nextDouble() < 0.45
                val targetLoc = if (aimDefender) {
                    nearestDefender.location.clone().add(0.0, 1.0, 0.0)
                } else {
                    hearthLoc.clone().add(0.0, 1.0, 0.0)
                }
                enterMouthOpen(
                    mob = mob,
                    type = EnemyType.SNOW_ONI,
                    state = state,
                    durationTicks = CombatBalance.SNOW_ONI_WINDUP_DURATION_TICKS,
                    skill = SnowOniWindupSkill.BOULDER,
                    targetLoc = targetLoc
                )
                return
            }
        }

        // パターン3: 一定間隔で子分召喚（雄叫び予備動作あり）
        state.summonCooldownTicks -= CombatBalance.AI_TICK_INTERVAL
        if (state.summonCooldownTicks <= 0L) {
            state.summonCooldownTicks = CombatBalance.SNOW_ONI_SUMMON_COOLDOWN_TICKS
            val minionCap = config.presets.playerScaling.scaleEnemyCount(4, activePlayerCount)
            val currentMinions = getActiveEnemyCount(EnemyType.ONI_MINION)
            val desired = if (activePlayerCount >= 3) 2 else 1
            val summonCount = min(desired, (minionCap - currentMinions).coerceAtLeast(0))
            if (summonCount > 0) {
                enterMouthOpen(
                    mob = mob,
                    type = EnemyType.SNOW_ONI,
                    state = state,
                    durationTicks = CombatBalance.SNOW_ONI_WINDUP_DURATION_TICKS,
                    skill = SnowOniWindupSkill.SUMMON
                )
                return
            }
        }
    }

    private fun summonOniMinions(mob: Mob) {
        val minionCap = config.presets.playerScaling.scaleEnemyCount(4, activePlayerCount)
        val currentMinions = getActiveEnemyCount(EnemyType.ONI_MINION)
        val desired = if (activePlayerCount >= 3) 2 else 1
        val summonCount = min(desired, (minionCap - currentMinions).coerceAtLeast(0))
        if (summonCount <= 0) return
        val world = mob.world
        world.playSound(mob.location, Sound.ENTITY_EVOKER_PREPARE_SUMMON, 0.95f, 1.2f)
        world.spawnParticle(Particle.SNOWFLAKE, mob.location.clone().add(0.0, 1.5, 0.0), 30, 1.2, 0.9, 1.2, 0.05)
        repeat(summonCount) { idx ->
            val offsetX = if (idx % 2 == 0) 2.0 else -2.0
            val spawnLoc = mob.location.clone().add(offsetX, 0.0, 0.5)
            spawnEnemy(EnemyType.ONI_MINION, spawnLoc)
        }
    }

    private fun enterMouthOpen(
        mob: Mob,
        type: EnemyType,
        state: EnemyRuntimeState,
        durationTicks: Long,
        skill: SnowOniWindupSkill? = null,
        targetLoc: Location? = null
    ) {
        state.actionState = EnemyActionState.MOUTH_OPEN
        state.stateRemainingTicks = durationTicks
        state.mouthOpenElapsedTicks = 0L
        state.pendingOniSkill = skill
        state.pendingOniTargetLoc = targetLoc
        mob.target = null
        mob.pathfinder.stopPathfinding()
        mob.addPotionEffect(PotionEffect(PotionEffectType.SLOWNESS, durationTicks.toInt() + 10, 4, false, false, false))
        findNearestDefender(mob.location, 32.0)?.let { faceLocation(mob, it.location) }
        playEnemyStateAnim(mob, state, "mouth_open_start", loop = null, forceRestart = true, protectTicks = 12L)

        val plateText = when (type) {
            EnemyType.BANDIT -> mm.deserialize("<yellow><bold>[あーん！ 今だ口を狙え！]</bold></yellow>")
            EnemyType.SNOW_ONI -> when (skill) {
                SnowOniWindupSkill.BOULDER -> mm.deserialize("<aqua><bold>[咆哮！ 雪塊投擲！ 口を狙って阻止せよ！]</bold></aqua>")
                SnowOniWindupSkill.SUMMON -> mm.deserialize("<aqua><bold>[咆哮！ 子分召喚！ 口を狙って阻止せよ！]</bold></aqua>")
                null -> mm.deserialize("<aqua><bold>[咆哮！ 今だ口を狙え！]</bold></aqua>")
            }
            EnemyType.ONI_MINION -> mm.deserialize("<yellow><bold>[あーん！ 今だ口を狙え！]</bold></yellow>")
        }
        displayFacade.showEnemyAlertPlate(
            target = mob,
            text = plateText,
            sessionId = sessionService.sessionId,
            maxDurationTicks = durationTicks.toInt() + 10
        )

        val mouthLoc = resolveMouthFxLocation(mob, state)
        if (type == EnemyType.SNOW_ONI) {
            mob.world.playSound(mob.location, Sound.ENTITY_WARDEN_ROAR, 1.0f, 0.9f)
            mob.world.spawnParticle(Particle.SNOWFLAKE, mouthLoc, 20, 0.8, 0.5, 0.8, 0.05)
        } else {
            mob.world.playSound(mob.location, Sound.ENTITY_VINDICATOR_CELEBRATE, 0.9f, 1.35f)
            mob.world.spawnParticle(Particle.CLOUD, mouthLoc, 8, 0.25, 0.2, 0.25, 0.03)
        }
    }

    /**
     * 周囲の野盗・雪鬼を強制的に MOUTH_OPEN 状態へ移行させる（デバッグコマンド用）。
     */
    fun forceOpenNearbyEnemies(
        origin: Location,
        radius: Double = 32.0,
        durationTicks: Long = CombatBalance.FORCE_OPEN_DURATION_TICKS
    ): Int {
        val world = origin.world ?: return 0
        val radiusSq = radius * radius
        var count = 0
        for (entity in world.livingEntities) {
            if (entity.isDead) continue
            val type = resolveEnemyType(entity) ?: continue
            if (type != EnemyType.BANDIT && type != EnemyType.SNOW_ONI) continue
            if (entity.location.distanceSquared(origin) > radiusSq) continue
            val mob = entity as? Mob ?: continue
            if (kotatsuTrapService?.isEnemySleeping(mob.uniqueId) == true) continue
            val state = enemyRuntimeStates.getOrPut(entity.uniqueId) {
                EnemyRuntimeState(type = type, homeLocation = entity.location.clone())
            }
            displayFacade.removeMochiCheeks(entity.uniqueId)
            enterMouthOpen(mob, type, state, durationTicks)
            count++
        }
        return count
    }

    private fun throwSnowBoulder(boss: Mob, targetLoc: Location) {
        val startOrigin = boss.location.clone().add(0.0, (boss.height * 0.55).coerceAtLeast(1.5), 0.0)
        val raw = targetLoc.toVector().subtract(startOrigin.toVector())
        val dist = raw.length()
        if (!dist.isFinite() || dist < 0.25) return

        val dir = raw.clone().multiply(1.0 / dist)
        val forwardOffset = boss.width * 0.65 + 1.0
        val launchPos = startOrigin.clone().add(dir.multiply(forwardOffset))
        val aimRaw = targetLoc.toVector().subtract(launchPos.toVector())
        val aimDist = aimRaw.length()
        if (!aimDist.isFinite() || aimDist < 0.25) return
        val horizDist = sqrt(aimRaw.x * aimRaw.x + aimRaw.z * aimRaw.z)
        val velocity = aimRaw.multiply(CombatBalance.SNOW_ONI_BOULDER_SPEED / aimDist)
            .add(Vector(0.0, min(0.25, horizDist * 0.010), 0.0))

        boss.swingMainHand()
        boss.world.playSound(boss.location, Sound.ENTITY_IRON_GOLEM_ATTACK, 1.0f, 0.7f)
        boss.world.playSound(boss.location, Sound.ENTITY_SNOW_GOLEM_SHOOT, 1.0f, 0.55f)

        val boulder = boss.world.spawn(launchPos, Snowball::class.java) { proj ->
            proj.shooter = boss
            proj.item = org.bukkit.inventory.ItemStack.of(Material.PACKED_ICE)
            proj.velocity = velocity
            proj.persistentDataContainer.set(
                PdcKeys.SESSION_ID,
                PersistentDataType.STRING,
                sessionService.sessionId
            )
            proj.persistentDataContainer.set(
                PdcKeys.PROJECTILE_ID,
                PersistentDataType.STRING,
                CombatBalance.PROJECTILE_ONI_BOULDER
            )
        }
        displayFacade.attachProjectileDisplay(
            projectile = boulder,
            blockData = Material.PACKED_ICE.createBlockData(),
            scale = 1.35f,
            sessionId = sessionService.sessionId,
            trailSnow = true,
            modelBindingKey = "oni_snow_boulder"
        )
    }

    private fun advanceAndAttackBase(
        mob: Mob,
        type: EnemyType,
        state: EnemyRuntimeState,
        hearthLoc: Location,
        hitsToBreak: Int,
        hearthRange: Double,
        hearthDamage: Double,
        playerAggroRange: Double,
        moveSpeed: Double
    ) {
        // 1. 進行方向の破壊可能ブロック（柵・バリケード）を攻撃して突破口を開く
        val blockingPos = findBlockingDestructible(mob, hearthLoc, checkUpper = (type == EnemyType.SNOW_ONI))
        if (blockingPos != null) {
            mob.target = null
            mob.pathfinder.stopPathfinding()
            faceLocation(mob, blockingPos.toLocation(mob.world).add(0.5, 0.5, 0.5))
            mob.swingMainHand()
            playEnemyStateAnim(mob, state, "attack", loop = null, forceRestart = true, protectTicks = 20L)

            val hits = (blockBreakHits[blockingPos] ?: 0) + 1
            if (hits >= hitsToBreak) {
                blockBreakHits.remove(blockingPos)
                baseDefenseService.markBlockBroken(blockingPos)
                if (type == EnemyType.SNOW_ONI) {
                    val brokenNow = baseDefenseService.getBrokenBlocks()
                    for (dx in -1..1) {
                        for (dy in 0..2) {
                            for (dz in -1..1) {
                                if (dx == 0 && dy == 0 && dz == 0) continue
                                val neighbor = BlockPos(blockingPos.x + dx, blockingPos.y + dy, blockingPos.z + dz)
                                if (neighbor !in brokenNow && baseDefenseService.isDestructibleBlock(neighbor)) {
                                    baseDefenseService.markBlockBroken(neighbor)
                                }
                            }
                        }
                    }
                }
            } else {
                blockBreakHits[blockingPos] = hits
                val center = blockingPos.toLocation(mob.world).add(0.5, 0.5, 0.5)
                mob.world.playSound(center, Sound.ENTITY_ZOMBIE_ATTACK_WOODEN_DOOR, 0.75f, 1.0f)
                mob.world.spawnParticle(Particle.CRIT, center, 4, 0.2, 0.2, 0.2, 0.05)
            }
            return
        }

        // 2. 大囲炉裏到達時は大囲炉裏へ攻撃
        if (mob.location.distanceSquared(hearthLoc) <= hearthRange * hearthRange) {
            mob.target = null
            state.hearthAttackCooldownTicks -= CombatBalance.AI_TICK_INTERVAL
            if (state.hearthAttackCooldownTicks <= 0L) {
                state.hearthAttackCooldownTicks = if (type == EnemyType.SNOW_ONI) 30L else 20L
                faceLocation(mob, hearthLoc)
                mob.swingMainHand()
                playEnemyStateAnim(mob, state, "attack_heavy", loop = null, forceRestart = true, protectTicks = 25L)
                baseDefenseService.damageHearth(hearthDamage, type.name.lowercase())
                val fxLoc = hearthLoc.clone().add(0.0, 0.8, 0.0)
                mob.world.spawnParticle(Particle.SMOKE, fxLoc, 6, 0.35, 0.25, 0.35, 0.02)
                mob.world.spawnParticle(Particle.CRIT, fxLoc, 5, 0.3, 0.25, 0.3, 0.05)
                mob.world.playSound(fxLoc, Sound.ENTITY_PLAYER_ATTACK_STRONG, 0.85f, 0.8f)
            }
            return
        }

        // 3. 近くの防衛プレイヤーがいれば迎撃、いなければ大囲炉裏へ向かう
        val nearestPlayer = findNearestDefender(mob.location, playerAggroRange)
        if (nearestPlayer != null) {
            mob.target = nearestPlayer
        } else {
            mob.target = null
            val waypoint = computeSteppedWaypoint(mob.location, hearthLoc, maxStep = 18.0)
            mob.pathfinder.moveTo(waypoint, moveSpeed)
        }
    }

    private fun findBlockingDestructible(mob: Mob, hearthLoc: Location, checkUpper: Boolean): BlockPos? {
        val dx = hearthLoc.x - mob.location.x
        val dz = hearthLoc.z - mob.location.z
        val horizLen = sqrt(dx * dx + dz * dz)
        if (!horizLen.isFinite() || horizLen < 1.0e-3) return null

        val dirX = dx / horizLen
        val dirZ = dz / horizLen
        val broken = baseDefenseService.getBrokenBlocks()
        val yLevels = if (checkUpper) listOf(0, 1, 2, 3) else listOf(0, 1)

        val candidates = if (checkUpper) {
            buildList {
                for (fwd in listOf(1.4, 2.4, 3.4)) {
                    for (lat in listOf(0.0, -1.6, 1.6)) {
                        add(Pair(dirX * fwd - dirZ * lat, dirZ * fwd + dirX * lat))
                    }
                }
            }
        } else {
            listOf(
                Pair(dirX * 1.0, dirZ * 1.0),
                Pair(dirX * 1.8, dirZ * 1.8),
                Pair(dirX * 1.0 - dirZ * 0.7, dirZ * 1.0 + dirX * 0.7),
                Pair(dirX * 1.0 + dirZ * 0.7, dirZ * 1.0 - dirX * 0.7)
            )
        }
        for ((ox, oz) in candidates) {
            val bx = kotlin.math.floor(mob.location.x + ox).toInt()
            val bz = kotlin.math.floor(mob.location.z + oz).toInt()
            for (dy in yLevels) {
                val pos = BlockPos(bx, mob.location.blockY + dy, bz)
                if (pos !in broken && baseDefenseService.isDestructibleBlock(pos)) {
                    return pos
                }
            }
        }
        return null
    }

    private fun findNearestDefender(origin: Location, maxRange: Double): Player? {
        val world = origin.world ?: return null
        val maxSq = maxRange * maxRange
        return world.players
            .filter { p ->
                !p.isDead &&
                    p.gameMode != GameMode.CREATIVE &&
                    p.gameMode != GameMode.SPECTATOR &&
                    !temperatureService.isFrozen(p.uniqueId) &&
                    p.location.distanceSquared(origin) <= maxSq
            }
            .minByOrNull { it.location.distanceSquared(origin) }
    }

    private fun computeSteppedWaypoint(from: Location, to: Location, maxStep: Double): Location {
        val dx = to.x - from.x
        val dz = to.z - from.z
        val dist = sqrt(dx * dx + dz * dz)
        if (!dist.isFinite() || dist <= maxStep || dist < 1.0e-3) {
            return to
        }
        val ratio = maxStep / dist
        val wx = from.x + dx * ratio
        val wz = from.z + dz * ratio
        return Location(from.world, wx, from.y, wz)
    }

    private fun faceLocation(mob: Mob, target: Location) {
        val dx = target.x - mob.location.x
        val dz = target.z - mob.location.z
        if (abs(dx) < 1.0e-4 && abs(dz) < 1.0e-4) return
        val yaw = Math.toDegrees(kotlin.math.atan2(-dx, dz)).toFloat()
        mob.setRotation(yaw, mob.location.pitch)
    }

    private fun resolveEffectiveAnchors(
        world: World,
        primary: List<AnchorPoint>,
        secondary: List<AnchorPoint>,
        defaultDistFromHearth: Double
    ): List<Location> {
        val hearth = config.mapAnchors.hearth
        val raw = primary.ifEmpty { secondary }
        val valid = raw.filter { pt ->
            if (CombatLogic.isUntouchedTemplateEnemyAnchor(pt, hearth)) return@filter false
            val dx = pt.x - hearth.x
            val dz = pt.z - hearth.z
            dx * dx + dz * dz <= 220.0 * 220.0
        }

        val nonMountain = valid.filter { mapStageService.resolveZone(it.toLocation(world)) != ZoneId.MOUNTAIN }
        val chosen = when {
            nonMountain.isNotEmpty() -> nonMountain.map { it.toLocation(world) }
            valid.isNotEmpty() -> {
                if (fallbackNoticeLoggedForStage != activeSpawningStage) {
                    fallbackNoticeLoggedForStage = activeSpawningStage
                    plugin.logger.warning("[CombatService] 登録スポーン地点が全て MOUNTAIN ゾーン内のため、座標をそのまま使用します。")
                }
                valid.map { it.toLocation(world) }
            }
            else -> {
                if (fallbackNoticeLoggedForStage != activeSpawningStage) {
                    fallbackNoticeLoggedForStage = activeSpawningStage
                    plugin.logger.info(
                        "[CombatService] 有効な敵スポーン地点が未設定（または拠点から遠すぎる）ため、" +
                            "大囲炉裏から ${defaultDistFromHearth.toInt()}m のフォールバック地点に自動出現させます。"
                    )
                }
                buildFallbackSpawnLocations(world, hearth, defaultDistFromHearth)
            }
        }
        return chosen.map { snapToSafeGround(it, hearth.y) }
    }

    private fun resolveSafeBossSpawnLocation(world: World): Location {
        val hearth = config.mapAnchors.hearth
        val boss = config.mapAnchors.enemySpawns.snowOniBoss
        val dx = boss.x - hearth.x
        val dz = boss.z - hearth.z
        val bossValid = !CombatLogic.isUntouchedTemplateEnemyAnchor(boss, hearth) &&
            (dx * dx + dz * dz <= 220.0 * 220.0) &&
            mapStageService.resolveZone(boss.toLocation(world)) != ZoneId.MOUNTAIN

        if (bossValid) {
            return snapToSafeGround(boss.toLocation(world), hearth.y)
        }
        return resolveEffectiveAnchors(
            world = world,
            primary = config.mapAnchors.enemySpawns.raidBandits,
            secondary = config.mapAnchors.enemySpawns.cityBandits,
            defaultDistFromHearth = 28.0
        ).first()
    }

    private fun buildFallbackSpawnLocations(
        world: World,
        hearth: AnchorPoint,
        dist: Double
    ): List<Location> {
        val gate = config.mapAnchors.gateThermometers.firstOrNull()?.point
        val dirX: Double
        val dirZ: Double
        if (gate != null) {
            val gdx = gate.x - hearth.x
            val gdz = gate.z - hearth.z
            val gLen = sqrt(gdx * gdx + gdz * gdz)
            if (gLen > 1.0) {
                dirX = gdx / gLen
                dirZ = gdz / gLen
            } else {
                dirX = 0.0
                dirZ = 1.0
            }
        } else {
            dirX = 0.0
            dirZ = 1.0
        }
        val perpX = -dirZ
        val perpZ = dirX
        val candidatePairs = listOf(
            Location(world, hearth.x + dirX * dist + perpX * 4.0, hearth.y, hearth.z + dirZ * dist + perpZ * 4.0),
            Location(world, hearth.x + dirX * dist - perpX * 4.0, hearth.y, hearth.z + dirZ * dist - perpZ * 4.0)
        )
        val nonMountain = candidatePairs.filter { mapStageService.resolveZone(it) != ZoneId.MOUNTAIN }
        return if (nonMountain.isNotEmpty()) nonMountain else candidatePairs
    }

    private fun snapToSafeGround(loc: Location, fallbackY: Double): Location {
        val world = loc.world ?: return loc.clone()
        loc.chunk.load(true)
        val bx = loc.blockX
        val bz = loc.blockZ
        val baseY = loc.blockY.coerceIn(world.minHeight + 2, world.maxHeight - 3)
        fun isStandable(y: Int): Boolean {
            val below = world.getBlockAt(bx, y - 1, bz)
            val feet = world.getBlockAt(bx, y, bz)
            val head = world.getBlockAt(bx, y + 1, bz)
            return below.type.isSolid && feet.isPassable && head.isPassable
        }
        if (isStandable(baseY)) return Location(world, loc.x, baseY.toDouble(), loc.z, loc.yaw, loc.pitch)
        for (center in listOf(baseY, fallbackY.toInt().coerceIn(world.minHeight + 2, world.maxHeight - 3))) {
            for (delta in 1..12) {
                val up = center + delta
                if (up < world.maxHeight - 3 && isStandable(up)) {
                    return Location(world, loc.x, up.toDouble(), loc.z, loc.yaw, loc.pitch)
                }
                val down = center - delta
                if (down > world.minHeight + 1 && isStandable(down)) {
                    return Location(world, loc.x, down.toDouble(), loc.z, loc.yaw, loc.pitch)
                }
            }
        }
        return Location(world, loc.x, fallbackY, loc.z, loc.yaw, loc.pitch)
    }

    private fun jitterLocation(base: Location, radius: Double): Location =
        base.clone().add(
            Random.nextDouble(-radius, radius),
            0.0,
            Random.nextDouble(-radius, radius)
        )

    private fun resolveGroundAnchor(loc: Location): Location {
        val world = loc.world ?: return loc.clone()
        val bx = loc.blockX
        val bz = loc.blockZ
        var y = loc.blockY
        val minY = (y - 3).coerceAtLeast(world.minHeight)
        while (y > minY && world.getBlockAt(bx, y - 1, bz).type.isAir) {
            y--
        }
        return Location(world, loc.x, y.toDouble() + 0.08, loc.z, 0f, 0f)
    }

    private fun resolveEnemyType(entity: Entity?): EnemyType? {
        if (entity == null) return null
        val raw = entity.persistentDataContainer.get(PdcKeys.ENEMY_TYPE, PersistentDataType.STRING) ?: return null
        return runCatching { EnemyType.valueOf(raw) }.getOrNull()
    }

    private fun updateNameplate(entity: LivingEntity, type: EnemyType) {
        val state = enemyRuntimeStates[entity.uniqueId]
        val updated = EnemyNameplates.applyIfChanged(entity, type, state?.lastNameplate)
        state?.lastNameplate = updated
    }

    // ---- イベントハンドラ ----

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    fun onCreatureSpawn(event: CreatureSpawnEvent) {
        if (event.entity.persistentDataContainer.has(PdcKeys.ENEMY_TYPE, PersistentDataType.STRING)) {
            event.isCancelled = false
        }
    }

    @EventHandler(ignoreCancelled = true)
    fun onEnemyTarget(event: EntityTargetLivingEntityEvent) {
        val attackerType = resolveEnemyType(event.entity) ?: return
        val target = event.target ?: return
        val victimType = resolveEnemyType(target)

        // 敵同士のターゲットを完全防止
        if (CombatLogic.isFriendlyEnemyPair(attackerType, victimType)) {
            event.isCancelled = true
            event.target = null
            return
        }

        // 寝落ち中はターゲット無効
        if (kotatsuTrapService?.isEnemySleeping(event.entity.uniqueId) == true) {
            event.isCancelled = true
            event.target = null
            return
        }

        if (target is Player) {
            if (temperatureService.isFrozen(target.uniqueId)) {
                event.isCancelled = true
                event.target = null
                return
            }
            if (attackerType == EnemyType.BANDIT &&
                sessionService.currentStage == SeasonStage.SHIWASU &&
                mapStageService.resolveZone(target.location) != ZoneId.CITY
            ) {
                event.isCancelled = true
                event.target = null
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onEntityDamageByEntity(event: EntityDamageByEntityEvent) {
        val damager = event.damager
        val projId = damager.persistentDataContainer.get(PdcKeys.PROJECTILE_ID, PersistentDataType.STRING)
        val attackerEntity = (damager as? Projectile)?.shooter as? Entity ?: damager
        val attackerType = resolveEnemyType(attackerEntity)
        val victimType = resolveEnemyType(event.entity)

        // 敵同士のダメージ・雪塊誤爆を完全防止
        if (CombatLogic.isFriendlyEnemyPair(attackerType, victimType) ||
            (projId == CombatBalance.PROJECTILE_ONI_BOULDER && victimType != null)
        ) {
            event.isCancelled = true
            return
        }

        // カスタム飛び道具は ProjectileHitEvent 側でダメージ＆演出を一元処理
        if (projId == CombatBalance.PROJECTILE_MOCHI || projId == CombatBalance.PROJECTILE_ONI_BOULDER) {
            event.isCancelled = true
            return
        }

        // 開口中・餅詰まりスタン中・寝落ち中の敵による近接攻撃を無効化
        if (attackerType != null) {
            if (kotatsuTrapService?.isEnemySleeping(attackerEntity.uniqueId) == true) {
                event.isCancelled = true
                return
            }
            val attackerState = enemyRuntimeStates[attackerEntity.uniqueId]
            if (attackerState != null && attackerState.actionState != EnemyActionState.NORMAL) {
                event.isCancelled = true
                return
            }
        }

        val livingVictim = event.entity as? LivingEntity
        if (victimType != null && livingVictim != null) {
            if (attackerEntity is Player) {
                kotatsuTrapService?.onEnemyDamagedByPlayer(livingVictim, event.finalDamage)
            }
            Bukkit.getScheduler().runTask(plugin, Runnable {
                if (livingVictim.isValid && !livingVictim.isDead) {
                    updateNameplate(livingVictim, victimType)
                }
            })
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun recordSnowOniDamage(event: EntityDamageByEntityEvent) {
        val boss = event.entity as? LivingEntity ?: return
        if (resolveEnemyType(boss) != EnemyType.SNOW_ONI) return
        val attacker = ((event.damager as? Projectile)?.shooter ?: event.damager) as? Player ?: return
        val sid = boss.persistentDataContainer.get(PdcKeys.SESSION_ID, PersistentDataType.STRING)
        stats?.damageBoss(sid, attacker.uniqueId, event.finalDamage.coerceAtMost(boss.health))
    }

    @EventHandler
    fun onProjectileHit(event: ProjectileHitEvent) {
        val proj = event.entity
        val projId = proj.persistentDataContainer.get(PdcKeys.PROJECTILE_ID, PersistentDataType.STRING) ?: return
        displayFacade.removeProjectileDisplay(proj.uniqueId)

        when (projId) {
            CombatBalance.PROJECTILE_MOCHI -> handleMochiProjectileHit(proj, event.hitEntity)
            CombatBalance.PROJECTILE_ONI_BOULDER -> handleOniBoulderHit(proj, event)
        }
    }

    private fun handleMochiProjectileHit(proj: Projectile, hitEntity: Entity?) {
        val impactLoc = proj.location
        val world = impactLoc.world
        world?.playSound(impactLoc, Sound.ENTITY_SLIME_SQUISH, 0.85f, 1.25f)
        world?.spawnParticle(
            Particle.BLOCK,
            impactLoc,
            12,
            0.22,
            0.22,
            0.22,
            0.06,
            Material.SNOW_BLOCK.createBlockData()
        )

        val target = hitEntity as? LivingEntity
        val targetType = resolveEnemyType(target)
        if (target != null && targetType != null && !target.isDead) {
            val shooter = proj.shooter as? Player
            val shooterRaw = proj.persistentDataContainer.get(
                CombatBalance.KEY_MOCHI_SHOOTER_TYPE,
                PersistentDataType.STRING
            )
            val shooterType = shooterRaw?.let { runCatching { MochiShooterType.valueOf(it) }.getOrNull() }
                ?: if (shooter != null) MochiShooterType.PLAYER else MochiShooterType.ALLY_TURRET

            val ammoRaw = proj.persistentDataContainer.get(
                CombatBalance.KEY_MOCHI_AMMO_TYPE,
                PersistentDataType.STRING
            )
            val ammoType = ammoRaw?.let { runCatching { MochiAmmoType.valueOf(it) }.getOrNull() }
                ?: MochiAmmoType.FRESH

            var damage = if (shooterType == MochiShooterType.ALLY_TURRET) {
                AllySummonBalance.ALLY_TURRET_DAMAGE
            } else {
                when (ammoType) {
                    MochiAmmoType.ROASTED -> if (targetType == EnemyType.SNOW_ONI) {
                        CombatBalance.ROASTED_MOCHI_DAMAGE_BOSS
                    } else {
                        CombatBalance.ROASTED_MOCHI_DAMAGE_NORMAL
                    }
                    MochiAmmoType.FRESH -> if (targetType == EnemyType.SNOW_ONI) {
                        CombatBalance.MOCHI_DAMAGE_BOSS
                    } else {
                        CombatBalance.MOCHI_DAMAGE_NORMAL
                    }
                }
            }

            val sid = proj.persistentDataContainer.get(PdcKeys.SESSION_ID, PersistentDataType.STRING)
                ?: sessionService.sessionId
            val state = enemyRuntimeStates[target.uniqueId]
            val lookDir = target.eyeLocation.direction
            val mouthBoneName = state?.modelDef?.mouthBone
            val mouthBoneLoc = if (mouthBoneName != null) {
                modelBridge.getBoneWorldLocation(target, mouthBoneName)
            } else {
                null
            }
            val isCrit = shooterType == MochiShooterType.PLAYER && (
                (mouthBoneLoc != null && CombatLogic.isMouthStuffCritHitAtBone(
                    isMouthOpen = state?.actionState == EnemyActionState.MOUTH_OPEN,
                    shooterType = shooterType,
                    boneX = mouthBoneLoc.x,
                    boneY = mouthBoneLoc.y,
                    boneZ = mouthBoneLoc.z,
                    hitRadius = state?.modelDef?.mouthHitRadius ?: 0.85,
                    impactX = impactLoc.x,
                    impactY = impactLoc.y,
                    impactZ = impactLoc.z,
                    entityLookX = lookDir.x,
                    entityLookZ = lookDir.z,
                    projectileVelX = proj.velocity.x,
                    projectileVelY = proj.velocity.y,
                    projectileVelZ = proj.velocity.z
                )) || CombatLogic.isMouthStuffCritHit(
                    isMouthOpen = state?.actionState == EnemyActionState.MOUTH_OPEN,
                    shooterType = shooterType,
                    hitY = impactLoc.y,
                    entityY = target.location.y,
                    entityHeight = target.height,
                    entityLookX = lookDir.x,
                    entityLookZ = lookDir.z,
                    projectileVelX = proj.velocity.x,
                    projectileVelZ = proj.velocity.z
                )
            )

            if (isCrit && state != null) {
                displayFacade.removeEnemyAlertPlate(target.uniqueId)
                val faceLoc = mouthBoneLoc ?: target.eyeLocation.clone().add(0.0, -target.height * 0.1, 0.0)
                when (targetType) {
                    EnemyType.BANDIT -> {
                        stats?.mochiCritical(sid, shooter?.uniqueId, cancelled = false)
                        damage += CombatBalance.BANDIT_STUFFED_BONUS_DAMAGE
                        state.actionState = EnemyActionState.MOUTH_STUFFED_STUN
                        state.stateRemainingTicks = CombatBalance.BANDIT_STUFFED_STUN_TICKS
                        state.mouthStuffedElapsedTicks = 0L
                        if (state.modelDef == null) {
                            displayFacade.attachMochiCheeks(target, CombatBalance.BANDIT_STUFFED_STUN_TICKS.toInt(), sid)
                        } else {
                            playEnemyStateAnim(target, state, "mochi_mouth_hit", loop = null, forceRestart = true, protectTicks = 20L)
                        }

                        // 確定で強化用・盗品ボーナスをドロップ
                        val targetWorld = target.world
                        dropEnemyItem(targetWorld, target.location, skillService.createItem(ItemId.SCRAP, 1))
                        val bonusItem = if (Random.nextBoolean()) ItemId.FIREWOOD else ItemId.SNOW_VEGETABLE
                        dropEnemyItem(targetWorld, target.location, skillService.createItem(bonusItem, 1))

                        targetWorld.spawnParticle(Particle.CLOUD, faceLoc, 16, 0.4, 0.3, 0.4, 0.06)
                        targetWorld.spawnParticle(Particle.SNOWFLAKE, faceLoc, 14, 0.4, 0.3, 0.4, 0.08)
                        targetWorld.playSound(faceLoc, Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.0f, 1.15f)
                        targetWorld.playSound(faceLoc, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.9f, 1.35f)
                        shooter?.sendActionBar(
                            mm.deserialize("<gold><bold>【餅詰まりクリティカル！】</bold></gold> <yellow>野盗が4秒スタン＆盗品ドロップ！</yellow>")
                        )
                    }
                    EnemyType.SNOW_ONI -> {
                        stats?.mochiCritical(sid, shooter?.uniqueId, cancelled = state.pendingOniSkill != null)
                        damage += CombatBalance.SNOW_ONI_CANCEL_BONUS_DAMAGE
                        state.pendingOniSkill = null
                        state.pendingOniTargetLoc = null
                        state.actionState = EnemyActionState.MOUTH_STUFFED_STUN
                        state.stateRemainingTicks = CombatBalance.SNOW_ONI_CANCEL_STUN_TICKS
                        state.mouthStuffedElapsedTicks = 0L
                        if (state.modelDef == null) {
                            displayFacade.attachMochiCheeks(target, CombatBalance.SNOW_ONI_CANCEL_STUN_TICKS.toInt(), sid)
                        } else {
                            playEnemyStateAnim(target, state, "mochi_mouth_hit", loop = null, forceRestart = true, protectTicks = 12L)
                        }

                        val targetWorld = target.world
                        targetWorld.spawnParticle(Particle.CLOUD, faceLoc, 28, 0.9, 0.6, 0.9, 0.1)
                        targetWorld.spawnParticle(Particle.TOTEM_OF_UNDYING, faceLoc, 24, 0.9, 0.7, 0.9, 0.18)
                        targetWorld.playSound(faceLoc, Sound.ENTITY_PLAYER_ATTACK_CRIT, 1.0f, 0.85f)
                        targetWorld.playSound(faceLoc, Sound.BLOCK_BELL_USE, 1.0f, 1.25f)
                        hudService.pushToast(
                            mm.deserialize("<gold><bold>雪鬼の口にお餅を詰めた！大技キャンセル！</bold></gold>"),
                            ToastPriority.EVENT,
                            80L
                        )
                        shooter?.sendActionBar(
                            mm.deserialize("<gold><bold>【大技キャンセル！】</bold></gold> <aqua>雪鬼が2.5秒怯んだ！</aqua>")
                        )
                    }
                    EnemyType.ONI_MINION -> Unit
                }
            }

            if (ammoType == MochiAmmoType.ROASTED) {
                val targetWorld = target.world
                val fxLoc = target.location.clone().add(0.0, target.height * 0.5, 0.0)
                targetWorld.spawnParticle(Particle.FLAME, fxLoc, 14, 0.35, 0.35, 0.35, 0.04)
                targetWorld.spawnParticle(Particle.SMOKE, fxLoc, 10, 0.3, 0.3, 0.3, 0.03)
                targetWorld.playSound(fxLoc, Sound.BLOCK_FIRE_EXTINGUISH, 0.75f, 1.3f)
                target.fireTicks = maxOf(target.fireTicks, 40)
                if (targetType == EnemyType.BANDIT) {
                    if (state != null && !state.droppedSpecialLoot && state.modelDef?.animation("drop_special") != null) {
                        state.droppedSpecialLoot = true
                        playEnemyStateAnim(target, state, "drop_special", loop = null, forceRestart = true, protectTicks = 30L)
                    }
                    val droppedMat = listOf(ItemId.SCRAP, ItemId.FIREWOOD, ItemId.SNOW_VEGETABLE).random()
                    dropEnemyItem(targetWorld, target.location, skillService.createItem(droppedMat, 1))
                }
            } else if (state != null && state.actionState == EnemyActionState.NORMAL && state.oneShotAnimTicks <= 0L) {
                playEnemyStateAnim(target, state, "hurt", loop = null, forceRestart = true, protectTicks = 10L)
            }

            if (shooter != null) {
                target.damage(damage, shooter)
                kotatsuTrapService?.onEnemyDamagedByPlayer(target, damage)
            } else {
                target.damage(damage)
            }
            updateNameplate(target, targetType)

            if (!target.isDead && target.health > 0.0 && kotatsuTrapService?.isEnemySleeping(target.uniqueId) != true) {
                val anchor = resolveGroundAnchor(target.location)
                if (targetType == EnemyType.SNOW_ONI) {
                    if (displayFacade.canApplyMochiToBoss(target.uniqueId)) {
                        displayFacade.recordBossMochiApplied(target.uniqueId)
                        displayFacade.spawnStretchingMochi(anchor, target, MochiStretchMath.BOSS_TETHER_TICKS, sid)
                    } else {
                        target.world.playSound(target.location, Sound.BLOCK_SLIME_BLOCK_HIT, 0.7f, 0.65f)
                    }
                } else {
                    displayFacade.spawnStretchingMochi(anchor, target, MochiStretchMath.NORMAL_TETHER_TICKS, sid)
                }
            }
        }
        proj.remove()
    }

    private fun handleOniBoulderHit(proj: Projectile, event: ProjectileHitEvent) {
        val impactLoc = event.hitEntity?.location
            ?: event.hitBlock?.location?.add(0.5, 0.5, 0.5)
            ?: proj.location
        val world = impactLoc.world
        if (world != null) {
            world.spawnParticle(Particle.SNOWFLAKE, impactLoc, 28, 0.8, 0.6, 0.8, 0.06)
            world.spawnParticle(
                Particle.BLOCK,
                impactLoc,
                22,
                0.6,
                0.5,
                0.6,
                0.08,
                Material.PACKED_ICE.createBlockData()
            )
            world.playSound(impactLoc, Sound.BLOCK_GLASS_BREAK, 1.0f, 0.75f)
            world.playSound(impactLoc, Sound.ENTITY_GENERIC_EXPLODE, 0.45f, 1.35f)

            val hearthLoc = config.mapAnchors.hearth.toLocation(world)
            kotatsuTrapService?.checkAndSmashByOniBoulder(impactLoc)
            if (impactLoc.distanceSquared(hearthLoc) <= 3.8 * 3.8) {
                baseDefenseService.damageHearth(CombatBalance.SNOW_ONI_BOULDER_HEARTH_DAMAGE, "snow_oni_boulder")
            }

            val shooter = proj.shooter as? LivingEntity
            for (player in world.players) {
                if (player.isDead ||
                    player.gameMode == GameMode.SPECTATOR ||
                    temperatureService.isFrozen(player.uniqueId)
                ) {
                    continue
                }
                val directHit = player == event.hitEntity
                if (directHit || player.location.distanceSquared(impactLoc) <= 2.6 * 2.6) {
                    if (shooter != null) {
                        player.damage(CombatBalance.SNOW_ONI_BOULDER_PLAYER_DAMAGE, shooter)
                    } else {
                        player.damage(CombatBalance.SNOW_ONI_BOULDER_PLAYER_DAMAGE)
                    }
                    val nextTemp = temperatureService.getBodyTemperature(player.uniqueId) -
                        CombatBalance.SNOW_ONI_BOULDER_BODY_TEMP_DROP
                    temperatureService.setBodyTemperature(player.uniqueId, nextTemp)
                    player.freezeTicks = (player.freezeTicks + 80).coerceAtMost(160)
                    player.sendMessage(
                        mm.deserialize(
                            "<aqua>❄ 雪鬼の極寒雪塊を受けた！</aqua> " +
                                "<red>(体温 -${CombatBalance.SNOW_ONI_BOULDER_BODY_TEMP_DROP.toInt()}%)</red>"
                        )
                    )
                }
            }
        }
        proj.remove()
    }

    @EventHandler
    fun onEntityDeath(event: EntityDeathEvent) {
        val entity = event.entity
        val type = resolveEnemyType(entity) ?: return
        stats?.enemyDefeated(entity.persistentDataContainer.get(PdcKeys.SESSION_ID, PersistentDataType.STRING), type)

        event.drops.clear()
        event.droppedExp = 0
        val deadState = enemyRuntimeStates.remove(entity.uniqueId)
        if (deadState?.modelDef != null || modelBridge.hasEntityModel(entity.uniqueId)) {
            // 死亡モーション（20tick）中に元モブが再表示されないよう透明化を維持し、トラッカーは消滅時(EntityRemoveFromWorldEvent)に破棄する
            entity.isInvisible = true
            entity.equipment?.clear()
            if (deadState?.modelDef != null) {
                playEnemyStateAnim(entity, deadState, "defeat", loop = null, forceRestart = true)
            }
        }
        kotatsuTrapService?.onEnemyRemoved(entity.uniqueId)
        displayFacade.removeEnemyAlertPlate(entity.uniqueId)
        displayFacade.removeMochiCheeks(entity.uniqueId)

        val loc = entity.location
        val world = loc.world ?: return

        when (type) {
            EnemyType.BANDIT -> {
                val bonus = isShogatsuRaidActive() && gateNegotiation.bonusBandits &&
                    entity.persistentDataContainer.get(PdcKeys.SESSION_ID, PersistentDataType.STRING) == sessionService.sessionId &&
                    mapStageService.getWorld(SeasonStage.SHOGATSU) == world
                val scrapCount = if (bonus) {
                    if (Random.nextDouble() < 0.9) 4 else 2
                } else {
                    if (Random.nextDouble() < 0.5) 2 else 1
                }
                dropEnemyItem(world, loc, skillService.createItem(ItemId.SCRAP, scrapCount))
                if (Random.nextDouble() < if (bonus) 0.95 else 0.65) {
                    dropEnemyItem(world, loc, skillService.createItem(ItemId.FIREWOOD, if (bonus) 3 else 1))
                }
                if (Random.nextDouble() < 0.45) {
                    dropEnemyItem(world, loc, skillService.createItem(ItemId.SNOW_VEGETABLE, 1))
                }
                if (Random.nextDouble() < 0.30) {
                    dropEnemyItem(world, loc, skillService.createItem(ItemId.FRESH_MOCHI, 2))
                }
            }
            EnemyType.ONI_MINION -> {
                if (Random.nextDouble() < 0.50) {
                    dropEnemyItem(world, loc, skillService.createItem(ItemId.FRESH_MOCHI, 2))
                }
                if (Random.nextDouble() < 0.40) {
                    dropEnemyItem(world, loc, skillService.createItem(ItemId.FIREWOOD, 1))
                }
            }
            EnemyType.SNOW_ONI -> {
                val burst = loc.clone().add(0.0, 1.5, 0.0)
                world.spawnParticle(Particle.TOTEM_OF_UNDYING, burst, 60, 1.4, 1.2, 1.4, 0.25)
                world.spawnParticle(Particle.SNOWFLAKE, burst, 50, 1.8, 1.4, 1.8, 0.08)
                world.spawnParticle(Particle.END_ROD, burst, 35, 1.2, 1.2, 1.2, 0.12)
                for (player in Bukkit.getOnlinePlayers()) {
                    player.playSound(player.location, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.9f, 1.0f)
                    player.playSound(player.location, Sound.ENTITY_WITHER_DEATH, 0.8f, 1.2f)
                }
                stopSpawning()
                onSnowOniDefeated()
            }
        }
    }
}
