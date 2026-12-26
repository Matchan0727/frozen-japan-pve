package jp.contest.winter.api

import net.kyori.adventure.text.Component
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.entity.Entity
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import java.util.UUID

/**
 * 各サービスの共通ライフサイクル。
 */
interface WinterService {
    fun onEnable() {}
    fun onDisable() {}
}

/**
 * プラグイン全体のDIサービスコンテナ契約。
 */
interface WinterServices {
    val config: GameConfig
    val session: SessionService
    val mapStage: MapStageService
    val baseDefense: BaseDefenseService
    val temperature: TemperatureService
    val skill: SkillService
    val weaponRegistry: WeaponRegistry
    val combat: CombatService
    val hud: HudService
    val display: DisplayFacade
}

/**
 * 就寝遷移の集計スナップショット。
 */
data class SleepStatus(
    val sleepingCount: Int,
    val requiredCount: Int,
    val eligiblePlayers: Set<UUID>
)

/**
 * セッション進行・制限時間・就寝遷移管理サービス。
 */
interface SessionService : WinterService {
    val sessionId: String
    val phase: GamePhase
    val currentStage: SeasonStage
    val selectedPreset: TimePreset
    val activePresetEntry: PresetEntry

    /**
     * 残り時間（秒）。第3節・立春・ロビー等の無制限フェーズでは null。
     */
    val remainingSeconds: Int?

    fun selectPreset(preset: TimePreset)
    fun applyCustomSettings(entry: PresetEntry)
    fun startSession(initiator: Player? = null): Boolean
    fun endSession(resultPhase: GamePhase)
    fun resetToLobby()
    fun getParticipants(): Set<UUID>
    fun setSleeping(playerId: UUID, sleeping: Boolean)
    fun isSleeping(playerId: UUID): Boolean
    fun getSleepStatus(): SleepStatus
    fun forceAdvanceStage()
}

/**
 * 4ワールドシームレス切替・同一座標解決・フェード演出サービス。
 */
interface MapStageService : WinterService {
    fun getWorld(stage: SeasonStage): World?
    fun resolveSameCoordinates(location: Location, targetStage: SeasonStage): Location?
    fun resolveAnchor(anchor: AnchorPoint, stage: SeasonStage): Location?
    fun resolveZone(location: Location): ZoneId
    fun registerBlackoutHook(
        id: String,
        priority: Int = 0,
        hook: (from: SeasonStage, to: SeasonStage, targetWorld: World) -> Unit
    )
    fun unregisterBlackoutHook(id: String)
    fun transitionTo(
        targetStage: SeasonStage,
        fadeStyle: FadeStyle = FadeStyle.BLACKOUT,
        onBlackout: ((World) -> Unit)? = null,
        onComplete: (() -> Unit)? = null
    )
}

/**
 * 拠点防衛（大囲炉裏HP・破壊可能ブロック・修復資材・自動修復）サービス。
 */
interface BaseDefenseService : WinterService {
    val hearthHp: Double
    val hearthMaxHp: Double
    val hearthFuelSeconds: Int
    val repairMaterialPool: Int

    fun damageHearth(amount: Double, cause: String? = null)
    fun healHearth(amount: Double)
    fun addHearthFuel(seconds: Int): Int
    fun registerDestructibleBlock(pos: BlockPos, originalBlockData: String)
    fun isDestructibleBlock(pos: BlockPos): Boolean
    fun markBlockBroken(pos: BlockPos): Boolean
    fun getBrokenBlocks(): Set<BlockPos>
    fun syncBrokenBlocksToWorld(stage: SeasonStage)
    fun depositRepairMaterials(amount: Int): Int
    fun tryAutoRepairTick(): Int
    fun resetForNewSession(maxHp: Double)
}

/**
 * 耐寒診断Dialog表示用スナップショット。
 */
data class ColdDiagnosisSnapshot(
    val ambientTempC: Double,
    val baseResistanceC: Double,
    val armorBonusC: Double,
    val foodBuffBonusC: Double,
    val hearthProximityBonusC: Double,
    val effectiveTempC: Double,
    val bodyTemp: Double,
    val dangerLevel: DangerLevel
) {
    val totalResistanceC: Double
        get() = baseResistanceC + armorBonusC + foodBuffBonusC + hearthProximityBonusC

    val deficitC: Double
        get() = (-effectiveTempC).coerceAtLeast(0.0)
}

/**
 * 氷漬けダウン中のSOS Dialog表示用スナップショット。
 */
data class FrozenStateSnapshot(
    val playerId: UUID,
    val isFrozen: Boolean,
    val thawProgress: Double,
    val sosMessageIndex: Int,
    val nearestAllyDistance: Double?,
    val townRescueAvailable: Boolean,
    val townRescueCooldownSeconds: Int
)

/**
 * 気温・耐寒・体温・氷漬けダウン＆レスキュー管理サービス。
 */
interface TemperatureService : WinterService {
    fun getAmbientTemperature(location: Location, stage: SeasonStage): Double
    fun getEffectiveTemperature(player: Player): Double
    fun getColdResistance(player: Player): Double
    fun getBodyTemperature(playerId: UUID): Double
    fun setBodyTemperature(playerId: UUID, value: Double)
    fun addWarmthBuff(playerId: UUID, bonusResistanceC: Double, durationSeconds: Int, sourceItem: ItemId? = null)
    fun getDangerLevel(playerId: UUID): DangerLevel
    fun diagnose(player: Player): ColdDiagnosisSnapshot
    fun isFrozen(playerId: UUID): Boolean
    fun getFrozenSnapshot(player: Player): FrozenStateSnapshot
    fun freezePlayer(player: Player)
    fun contributeThaw(targetId: UUID, amount: Double, source: ThawSource, helper: Player? = null): Boolean
    fun setSosMessageIndex(playerId: UUID, messageIndex: Int)
    fun requestTownAssociationRescue(player: Player): Boolean
    fun resetPlayerState(playerId: UUID)
}

/**
 * スキル経験値スナップショット。
 */
data class SkillProgress(
    val skillId: SkillId,
    val level: Int,
    val currentExp: Int,
    val nextLevelExp: Int
)

/**
 * レシピ定義データ。
 */
data class RecipeEntry(
    val id: String,
    val resultItem: ItemId,
    val resultAmount: Int,
    val requiredSkill: SkillId,
    val requiredLevel: Int,
    val ingredients: Map<ItemId, Int>,
    val description: String
)

/**
 * 料理/技術スキル・DataComponentアイテム生成/識別・レシピサービス。
 */
interface SkillService : WinterService {
    fun getSkillLevel(playerId: UUID, skillId: SkillId): Int
    fun getSkillProgress(playerId: UUID, skillId: SkillId): SkillProgress
    fun addSkillExp(player: Player, skillId: SkillId, amount: Int): SkillProgress
    fun createItem(itemId: ItemId, amount: Int = 1, qualityTier: Int = 1): ItemStack
    fun identifyItem(itemStack: ItemStack?): ItemId?
    fun getRecipes(skillId: SkillId? = null): List<RecipeEntry>
    fun resetAllSkills()
}

/**
 * ActionBar 表示用の武器状態スナップショット。
 */
data class WeaponHudState(
    val weaponId: ItemId,
    val ammoCount: Int,
    val cooldownRemainingMillis: Long,
    val cooldownTotalMillis: Long
)

/**
 * 武器ハンドラ契約（第1号はお餅ランチャー。後から武器を追加可能）。
 */
interface WeaponHandler {
    val weaponItemId: ItemId
    fun onPrimaryUse(player: Player, itemStack: ItemStack): Boolean
    fun onSecondaryUse(player: Player, itemStack: ItemStack): Boolean
    fun getHudState(player: Player, itemStack: ItemStack): WeaponHudState
    fun resetState(playerId: UUID)
}

/**
 * 武器ハンドラ登録・解決レジストリ。
 */
interface WeaponRegistry : WinterService {
    fun register(handler: WeaponHandler)
    fun unregister(weaponItemId: ItemId)
    fun getHandler(weaponItemId: ItemId): WeaponHandler?
    fun resolveHeldWeapon(player: Player): WeaponHandler?
    fun getAll(): Collection<WeaponHandler>
}

/**
 * 敵エンティティ生成ファクトリ。
 */
fun interface EnemyFactory {
    fun spawn(location: Location, sessionId: String, difficultyScale: Double): LivingEntity
}

/**
 * 敵Factory管理・ステージ別出現制御サービス。
 */
interface CombatService : WinterService {
    fun registerEnemyFactory(type: EnemyType, factory: EnemyFactory)
    fun spawnEnemy(type: EnemyType, location: Location): LivingEntity?
    fun startStageSpawning(stage: SeasonStage, playerCount: Int)
    fun stopSpawning()
    fun isBossAlive(): Boolean
    fun getActiveEnemyCount(type: EnemyType? = null): Int
    fun despawnAllEnemies(sessionId: String? = null): Int
}

/**
 * BossBar #2 警告トースト通知データ。
 */
data class HudToast(
    val message: Component,
    val priority: ToastPriority,
    val durationTicks: Long = 60L,
    val soundKey: String? = null
)

/** 画面上部の雪鬼ボスバーに出す体力。 */
data class BossHud(val health: Double, val maxHealth: Double)

/**
 * HUD統合管理サービス（BossBar #1 / BossBar #2 トーストキュー / ActionBar / Sidebar）。
 */
interface HudService : WinterService {
    fun attachPlayer(player: Player)
    fun detachPlayer(player: Player)
    fun tickUpdate()
    fun pushToast(toast: HudToast, targetPlayers: Collection<Player>? = null)
    fun pushToast(message: Component, priority: ToastPriority, durationTicks: Long = 60L)
    fun playScreenFade(
        players: Collection<Player>,
        style: FadeStyle,
        fadeInTicks: Int,
        stayTicks: Int,
        fadeOutTicks: Int
    )
    fun clearAll()
}

/**
 * 設置物の頭上ステータスプレート描画用スナップショット。
 */
data class StationStateSnapshot(
    val stationId: String,
    val type: StationType,
    val title: Component,
    val statusLine: Component,
    val progressRatio: Double = 0.0,
    val warningBadge: Component? = null
)

/**
 * DisplayEntity / InteractionEntity / 頭上 TextDisplay の3要素セット管理契約。
 */
interface StationView {
    val stationId: String
    val type: StationType
    fun spawn(world: World, anchor: AnchorPoint, sessionId: String, state: StationStateSnapshot)
    fun updateStatus(state: StationStateSnapshot)
    fun despawn()
}

/**
 * 演出・DisplayEntity 統合ファサード。
 */
interface DisplayFacade : WinterService {
    fun spawnOrUpdateStation(world: World, anchor: AnchorPoint, state: StationStateSnapshot): StationView
    fun getStation(stationId: String): StationView?
    fun respawnAllStationsInWorld(targetWorld: World, sessionId: String)
    fun despawnAllStations()
    fun updateOverheadPlate(targetEntityId: UUID, text: Component)
    fun removeOverheadPlate(targetEntityId: UUID)
    fun spawnStretchingMochi(origin: Location, targetEntity: Entity, durationTicks: Int, sessionId: String)
    fun cleanupSessionEntities(sessionId: String? = null): Int
}
