package jp.contest.winter.combat

import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.EnemyType
import jp.contest.winter.api.PlayerScalingConfig
import jp.contest.winter.api.SeasonStage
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

    // ---- 飛び道具識別PDC値 ----
    const val PROJECTILE_MOCHI: String = "mochi_shot"
    const val PROJECTILE_ONI_BOULDER: String = "oni_snow_boulder"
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
