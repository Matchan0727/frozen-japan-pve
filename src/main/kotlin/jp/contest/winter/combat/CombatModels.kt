package jp.contest.winter.combat

import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.EnemyType
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.PdcKeys
import jp.contest.winter.api.PlayerScalingConfig
import jp.contest.winter.api.SeasonStage
import org.bukkit.NamespacedKey
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * 戦闘・武器・湧き・バランス調整定数（調整はこの1箇所で行う）。
 */
object CombatBalance {
    // ---- お餅ランチャー ----
    const val MOCHI_COOLDOWN_MILLIS: Long = 700L
    const val MOCHI_COOLDOWN_TICKS: Int = 14
    const val MOCHI_PROJECTILE_SPEED: Double = 1.65
    const val MOCHI_DAMAGE_NORMAL: Double = 5.0
    const val MOCHI_DAMAGE_BOSS: Double = 6.0
    const val ROASTED_MOCHI_DAMAGE_NORMAL: Double = 8.0
    const val ROASTED_MOCHI_DAMAGE_BOSS: Double = 12.0
    const val DRY_FIRE_MESSAGE_COOLDOWN_MILLIS: Long = 1_200L

    // ---- AI 共有スケジューラ ----
    const val AI_TICK_INTERVAL: Long = 10L

    // ---- 吹雪の野盗（BANDIT） ----
    const val BANDIT_BASE_HP: Double = 22.0
    const val BANDIT_ATTACK_DAMAGE: Double = 4.0
    const val BANDIT_HEARTH_DAMAGE: Double = 4.0
    const val BANDIT_MOVE_SPEED: Double = 0.29
    const val BANDIT_CITY_AGGRO_RANGE: Double = 18.0
    const val BANDIT_BLOCK_HITS_TO_BREAK: Int = 3

    // ---- 雪鬼の子分（ONI_MINION） ----
    const val ONI_MINION_BASE_HP: Double = 12.0
    const val ONI_MINION_ATTACK_DAMAGE: Double = 2.5
    const val ONI_MINION_HEARTH_DAMAGE: Double = 3.0
    const val ONI_MINION_MOVE_SPEED: Double = 0.34
    const val ONI_MINION_BLOCK_HITS_TO_BREAK: Int = 3

    // ---- 雪鬼（SNOW_ONI: 第3節ボス） ----
    const val SNOW_ONI_BASE_HP: Double = 180.0
    const val SNOW_ONI_ATTACK_DAMAGE: Double = 7.0
    const val SNOW_ONI_HEARTH_MELEE_DAMAGE: Double = 9.0
    const val SNOW_ONI_MOVE_SPEED: Double = 0.25
    const val SNOW_ONI_SCALE: Double = 6.0
    const val SNOW_ONI_BOULDER_COOLDOWN_TICKS: Long = 100L
    const val SNOW_ONI_BOULDER_SPEED: Double = 1.25
    const val SNOW_ONI_BOULDER_HEARTH_DAMAGE: Double = 7.0
    const val SNOW_ONI_BOULDER_PLAYER_DAMAGE: Double = 4.0
    const val SNOW_ONI_BOULDER_BODY_TEMP_DROP: Double = 18.0
    const val SNOW_ONI_SUMMON_COOLDOWN_TICKS: Long = 220L

    // ---- 開口予備動作・餅詰まりクリティカル・大技キャンセル ----
    const val BANDIT_MOUTH_OPEN_INTERVAL_MIN_TICKS: Long = 200L
    const val BANDIT_MOUTH_OPEN_INTERVAL_MAX_TICKS: Long = 280L
    const val BANDIT_MOUTH_OPEN_DURATION_TICKS: Long = 50L
    const val BANDIT_STUFFED_STUN_TICKS: Long = 80L
    const val BANDIT_STUFFED_BONUS_DAMAGE: Double = 10.0
    const val SNOW_ONI_WINDUP_DURATION_TICKS: Long = 50L
    const val SNOW_ONI_CANCEL_STUN_TICKS: Long = 50L
    const val SNOW_ONI_CANCEL_BONUS_DAMAGE: Double = 16.0
    const val FORCE_OPEN_DURATION_TICKS: Long = 100L
    const val HEAD_HIT_HEIGHT_RATIO: Double = 0.58
    const val FRONT_HIT_DOT_THRESHOLD: Double = 0.15

    // ---- 飛び道具識別PDC値 ----
    const val PROJECTILE_MOCHI: String = "mochi_shot"
    const val PROJECTILE_ONI_BOULDER: String = "oni_snow_boulder"
    val KEY_MOCHI_SHOOTER_TYPE: NamespacedKey = NamespacedKey(PdcKeys.NAMESPACE, "winter_mochi_shooter_type")
    val KEY_MOCHI_AMMO_TYPE: NamespacedKey = NamespacedKey(PdcKeys.NAMESPACE, "winter_mochi_ammo_type")
    val KEY_ENEMY_DROP: NamespacedKey = NamespacedKey(PdcKeys.NAMESPACE, "winter_enemy_drop")
}

/**
 * お餅弾の射撃主体区分。プレイヤー手動射撃のみ餅詰まりクリティカルを発動可能。
 */
enum class MochiShooterType {
    PLAYER,
    ALLY_TURRET
}

/**
 * お餅ランチャーの弾種区分。
 */
enum class MochiAmmoType(val itemId: ItemId) {
    FRESH(ItemId.FRESH_MOCHI),
    ROASTED(ItemId.ROASTED_MOCHI)
}

/**
 * 敵のアクション状態。
 */
enum class EnemyActionState {
    NORMAL,
    MOUTH_OPEN,
    MOUTH_STUFFED_STUN
}

/**
 * 雪鬼の予備動作付き大技種別。
 */
enum class SnowOniWindupSkill {
    BOULDER,
    SUMMON
}

/**
 * お餅ランチャー発射時の弾薬チェック結果。
 */
enum class AmmoCheckResult {
    FIRE_NO_CONSUME,
    FIRE_CONSUME_ONE,
    OUT_OF_AMMO
}

/**
 * 弾種優先度を加味したお餅弾選択結果。
 */
data class MochiAmmoSelection(
    val check: AmmoCheckResult,
    val ammoType: MochiAmmoType?
)

/**
 * ステージ・経過時間・参加人数に応じた湧き制御プラン。
 */
data class StageSpawnPlan(
    val maxConcurrentBandits: Int,
    val maxConcurrentMinions: Int,
    val waveBanditCount: Int,
    val waveMinionCount: Int,
    val waveIntervalTicks: Long,
    val escalationTier: Int
)

/**
 * `/winter combat status` 出力用の戦闘状態スナップショット。
 */
data class CombatStatusSnapshot(
    val activeStage: SeasonStage,
    val spawningActive: Boolean,
    val escalationTier: Int,
    val totalEnemies: Int,
    val banditCount: Int,
    val snowOniCount: Int,
    val minionCount: Int,
    val snowOniHp: Double?,
    val snowOniMaxHp: Double?,
    val activeStretchingMochiCount: Int
)

/**
 * 戦闘・武器・スケーリング・同士討ち防止の純粋ロジック（JUnit 5 単体テスト対象）。
 */
object CombatLogic {

    val DEFAULT_HEARTH_ANCHOR: AnchorPoint = AnchorPoint(0.5, 65.0, 0.5)

    private val TEMPLATE_DEFAULT_ENEMY_XZ: Set<Pair<Double, Double>> = setOf(
        10.5 to 60.5,
        -12.5 to 72.5,
        4.5 to 36.5,
        -4.5 to 36.5,
        0.5 to 50.5,
        6.5 to 48.5,
        -6.5 to 48.5
    )

    /**
     * 拠点（大囲炉裏）がテンプレート初期値 (0.5, 65.0, 0.5) から別座標へ移設されているにも関わらず、
     * 敵スポーン地点が未編集のテンプレート初期座標のまま残っている場合に true を返す。
     */
    fun isUntouchedTemplateEnemyAnchor(anchor: AnchorPoint, hearth: AnchorPoint): Boolean {
        val dx = hearth.x - DEFAULT_HEARTH_ANCHOR.x
        val dz = hearth.z - DEFAULT_HEARTH_ANCHOR.z
        val hearthMoved = sqrt(dx * dx + dz * dz) > 25.0 || abs(hearth.y - DEFAULT_HEARTH_ANCHOR.y) > 15.0
        if (!hearthMoved) return false
        if (abs(anchor.y - 65.0) > 0.01) return false
        return TEMPLATE_DEFAULT_ENEMY_XZ.any { (tx, tz) ->
            abs(anchor.x - tx) < 0.01 && abs(anchor.z - tz) < 0.01
        }
    }

    /**
     * セッション内の敵同士（BANDIT / SNOW_ONI / ONI_MINION）かどうかを判定する。
     * 第3節での雪鬼・子分・野盗の実質共闘を保証するため true の場合はタゲ・ダメージを無効化する。
     */
    fun isFriendlyEnemyPair(attackerType: EnemyType?, victimType: EnemyType?): Boolean =
        attackerType != null && victimType != null

    fun computeCooldownRemainingMillis(
        nowMillis: Long,
        lastFiredMillis: Long?,
        cooldownMillis: Long = CombatBalance.MOCHI_COOLDOWN_MILLIS
    ): Long {
        if (lastFiredMillis == null || cooldownMillis <= 0L) return 0L
        val elapsed = (nowMillis - lastFiredMillis).coerceAtLeast(0L)
        return (cooldownMillis - elapsed).coerceAtLeast(0L)
    }

    fun canFireWeapon(
        nowMillis: Long,
        lastFiredMillis: Long?,
        cooldownMillis: Long = CombatBalance.MOCHI_COOLDOWN_MILLIS
    ): Boolean = computeCooldownRemainingMillis(nowMillis, lastFiredMillis, cooldownMillis) <= 0L

    fun decideAmmoCheck(isCreative: Boolean, inventoryAmmoCount: Int): AmmoCheckResult = when {
        isCreative -> AmmoCheckResult.FIRE_NO_CONSUME
        inventoryAmmoCount > 0 -> AmmoCheckResult.FIRE_CONSUME_ONE
        else -> AmmoCheckResult.OUT_OF_AMMO
    }

    /**
     * 優先弾種と所持数から実際に発射するお餅弾を決定する。
     */
    fun selectMochiAmmo(
        isCreative: Boolean,
        preferRoasted: Boolean,
        roastedCount: Int,
        freshCount: Int
    ): MochiAmmoSelection {
        if (isCreative) {
            return MochiAmmoSelection(
                check = AmmoCheckResult.FIRE_NO_CONSUME,
                ammoType = if (preferRoasted) MochiAmmoType.ROASTED else MochiAmmoType.FRESH
            )
        }
        return if (preferRoasted) {
            when {
                roastedCount > 0 -> MochiAmmoSelection(AmmoCheckResult.FIRE_CONSUME_ONE, MochiAmmoType.ROASTED)
                freshCount > 0 -> MochiAmmoSelection(AmmoCheckResult.FIRE_CONSUME_ONE, MochiAmmoType.FRESH)
                else -> MochiAmmoSelection(AmmoCheckResult.OUT_OF_AMMO, null)
            }
        } else {
            when {
                freshCount > 0 -> MochiAmmoSelection(AmmoCheckResult.FIRE_CONSUME_ONE, MochiAmmoType.FRESH)
                roastedCount > 0 -> MochiAmmoSelection(AmmoCheckResult.FIRE_CONSUME_ONE, MochiAmmoType.ROASTED)
                else -> MochiAmmoSelection(AmmoCheckResult.OUT_OF_AMMO, null)
            }
        }
    }

    /**
     * 餅詰まりクリティカル（プレイヤー手動射撃・MOUTH_OPEN中・正面・頭部付近）を判定する。
     */
    fun isMouthStuffCritHit(
        isMouthOpen: Boolean,
        shooterType: MochiShooterType,
        hitY: Double,
        entityY: Double,
        entityHeight: Double,
        entityLookX: Double,
        entityLookZ: Double,
        projectileVelX: Double,
        projectileVelZ: Double
    ): Boolean {
        if (!isMouthOpen) return false
        if (shooterType != MochiShooterType.PLAYER) return false
        if (!hitY.isFinite() || !entityY.isFinite() || !entityHeight.isFinite() || entityHeight <= 0.0) return false
        if (!entityLookX.isFinite() || !entityLookZ.isFinite() || !projectileVelX.isFinite() || !projectileVelZ.isFinite()) {
            return false
        }
        if (hitY < entityY + entityHeight * CombatBalance.HEAD_HIT_HEIGHT_RATIO) return false

        val lookLen = sqrt(entityLookX * entityLookX + entityLookZ * entityLookZ)
        val velLen = sqrt(projectileVelX * projectileVelX + projectileVelZ * projectileVelZ)
        if (!lookLen.isFinite() || !velLen.isFinite() || lookLen < 1.0e-6 || velLen < 1.0e-6) {
            return false
        }

        val lx = entityLookX / lookLen
        val lz = entityLookZ / lookLen
        val vx = projectileVelX / velLen
        val vz = projectileVelZ / velLen
        // 弾の飛来方向が敵の視線と逆向き（正面から飛び込む）であれば内積は負、符号反転して判定する。
        val frontalDot = -(lx * vx + lz * vz)
        return frontalDot >= CombatBalance.FRONT_HIT_DOT_THRESHOLD
    }

    /**
     * BetterModel の口元ボーンワールド座標を使った餅詰まりクリティカル判定。
     * 弾道線分 `(impact - vel) .. (impact + vel)` と口ボーン座標の最短距離が `hitRadius` 以下、
     * かつ正面から飛来している場合に true を返す。
     */
    fun isMouthStuffCritHitAtBone(
        isMouthOpen: Boolean,
        shooterType: MochiShooterType,
        boneX: Double,
        boneY: Double,
        boneZ: Double,
        hitRadius: Double,
        impactX: Double,
        impactY: Double,
        impactZ: Double,
        entityLookX: Double,
        entityLookZ: Double,
        projectileVelX: Double,
        projectileVelY: Double,
        projectileVelZ: Double
    ): Boolean {
        if (!isMouthOpen) return false
        if (shooterType != MochiShooterType.PLAYER) return false
        if (!boneX.isFinite() || !boneY.isFinite() || !boneZ.isFinite()) return false
        if (!hitRadius.isFinite() || hitRadius <= 0.0) return false
        if (!impactX.isFinite() || !impactY.isFinite() || !impactZ.isFinite()) return false
        if (!entityLookX.isFinite() || !entityLookZ.isFinite()) return false
        if (!projectileVelX.isFinite() || !projectileVelY.isFinite() || !projectileVelZ.isFinite()) return false

        val lookLen = sqrt(entityLookX * entityLookX + entityLookZ * entityLookZ)
        val velHorizLen = sqrt(projectileVelX * projectileVelX + projectileVelZ * projectileVelZ)
        if (!lookLen.isFinite() || !velHorizLen.isFinite() || lookLen < 1.0e-6 || velHorizLen < 1.0e-6) {
            return false
        }
        val frontalDot = -((entityLookX / lookLen) * (projectileVelX / velHorizLen) +
            (entityLookZ / lookLen) * (projectileVelZ / velHorizLen))
        if (frontalDot < CombatBalance.FRONT_HIT_DOT_THRESHOLD) return false

        // 線分 A = impact - 2.5*vel, B = impact + 1.5*vel と点 P = bone の最短距離
        // （雪鬼のように口ボーンがベースエンティティの当たり判定より前方に突き出ているケースも確実に捕捉）
        val ax = impactX - projectileVelX * 2.5
        val ay = impactY - projectileVelY * 2.5
        val az = impactZ - projectileVelZ * 2.5
        val abx = projectileVelX * 4.0
        val aby = projectileVelY * 4.0
        val abz = projectileVelZ * 4.0
        val abLenSq = abx * abx + aby * aby + abz * abz
        val t = if (abLenSq < 1.0e-8) {
            0.5
        } else {
            (((boneX - ax) * abx + (boneY - ay) * aby + (boneZ - az) * abz) / abLenSq).coerceIn(0.0, 1.0)
        }
        val cx = ax + abx * t
        val cy = ay + aby * t
        val cz = az + abz * t
        val dx = boneX - cx
        val dy = boneY - cy
        val dz = boneZ - cz
        return (dx * dx + dy * dy + dz * dz) <= hitRadius * hitRadius
    }

    fun computeBaseEnemyHp(type: EnemyType): Double = when (type) {
        EnemyType.BANDIT -> CombatBalance.BANDIT_BASE_HP
        EnemyType.SNOW_ONI -> CombatBalance.SNOW_ONI_BASE_HP
        EnemyType.ONI_MINION -> CombatBalance.ONI_MINION_BASE_HP
    }

    fun computeScaledEnemyMaxHp(
        type: EnemyType,
        playerCount: Int,
        scaling: PlayerScalingConfig
    ): Double = scaling.scaleEnemyHp(computeBaseEnemyHp(type), playerCount)

    fun computeStageSpawnPlan(
        stage: SeasonStage,
        playerCount: Int,
        elapsedSeconds: Int,
        raidGraceSeconds: Int,
        scaling: PlayerScalingConfig
    ): StageSpawnPlan {
        val safeElapsed = elapsedSeconds.coerceAtLeast(0)
        return when (stage) {
            SeasonStage.SHIWASU -> StageSpawnPlan(
                maxConcurrentBandits = scaling.scaleEnemyCount(3, playerCount),
                maxConcurrentMinions = 0,
                waveBanditCount = scaling.scaleEnemyCount(2, playerCount),
                waveMinionCount = 0,
                waveIntervalTicks = 160L,
                escalationTier = 0
            )
            SeasonStage.SHOGATSU -> {
                val inGrace = safeElapsed < raidGraceSeconds.coerceAtLeast(0)
                val baseWave = if (inGrace) 2 else 3
                val interval = (500L - scaling.extraPlayers(playerCount) * 35L).coerceAtLeast(320L)
                StageSpawnPlan(
                    maxConcurrentBandits = scaling.scaleEnemyCount(4, playerCount),
                    maxConcurrentMinions = 0,
                    waveBanditCount = scaling.scaleEnemyCount(baseWave, playerCount),
                    waveMinionCount = 0,
                    waveIntervalTicks = interval,
                    escalationTier = if (inGrace) 0 else 1
                )
            }
            SeasonStage.SETSUBUN -> {
                val tier = (safeElapsed / 45).coerceIn(0, 4)
                val interval = (440L - tier * 45L).coerceAtLeast(240L)
                StageSpawnPlan(
                    maxConcurrentBandits = scaling.scaleEnemyCount(3 + tier, playerCount),
                    maxConcurrentMinions = scaling.scaleEnemyCount(3 + (tier / 2), playerCount),
                    waveBanditCount = scaling.scaleEnemyCount(2 + (tier / 2), playerCount),
                    waveMinionCount = scaling.scaleEnemyCount(1 + (tier / 2), playerCount),
                    waveIntervalTicks = interval,
                    escalationTier = tier
                )
            }
            SeasonStage.RISSHUN -> StageSpawnPlan(
                maxConcurrentBandits = 0,
                maxConcurrentMinions = 0,
                waveBanditCount = 0,
                waveMinionCount = 0,
                waveIntervalTicks = 0L,
                escalationTier = 0
            )
        }
    }
}
