package jp.contest.winter.temp

import jp.contest.winter.api.GameConfig
import org.bukkit.GameMode
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.plugin.java.JavaPlugin
import java.io.File
import java.util.UUID
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * HP 0 時のダウン状態（DOWNED）および救助・救急搬送の調整定数。
 */
object DownedBalance {
    const val DOWNED_FIXED_HP: Double = 1.0
    const val REVIVE_HP_RATIO: Double = 0.65
    const val EMERGENCY_REVIVE_HP_RATIO: Double = 0.60
    const val POST_REVIVE_INVULNERABLE_TICKS: Long = 80L // 4.0秒
    const val REVIVE_SNEAK_RADIUS: Double = 3.0
    const val SNEAK_REVIVE_PER_10TICKS: Double = 14.5 // 約 3.5秒で100%
    const val INTERACT_REVIVE_AMOUNT: Double = 7.5
    const val INTERACT_COOLDOWN_MILLIS: Long = 250L
    const val DOG_REVIVE_PER_10TICKS: Double = 15.0 // 約 3.5秒で100%
    const val DEFAULT_EMERGENCY_COUNTDOWN_SECONDS: Int = 10
    const val DEFAULT_EMERGENCY_COUNTDOWN_TICKS: Long = DEFAULT_EMERGENCY_COUNTDOWN_SECONDS * 20L
}

/**
 * `config/presets.yml` の `downed-rescue:` から読み込むダウン復帰設定。
 */
data class DownedRuntimeSettings(
    val emergencyCountdownSeconds: Int = DownedBalance.DEFAULT_EMERGENCY_COUNTDOWN_SECONDS,
    val emergencyHearthHpPenalty: Double = 0.0,
    val emergencyTimePenaltySeconds: Int = 0
) {
    val emergencyCountdownTicks: Long
        get() = (emergencyCountdownSeconds.coerceAtLeast(1) * 20L)

    companion object {
        fun load(plugin: JavaPlugin): DownedRuntimeSettings {
            val file = File(plugin.dataFolder, GameConfig.PRESETS_RESOURCE_PATH)
            if (!file.exists()) return DownedRuntimeSettings()
            val yaml = YamlConfiguration.loadConfiguration(file)
            val sec = yaml.getConfigurationSection("downed-rescue") ?: return DownedRuntimeSettings()
            return DownedRuntimeSettings(
                emergencyCountdownSeconds = sec.getInt(
                    "emergency-countdown-seconds",
                    DownedBalance.DEFAULT_EMERGENCY_COUNTDOWN_SECONDS
                ).coerceAtLeast(1),
                emergencyHearthHpPenalty = sec.getDouble("emergency-hearth-hp-penalty", 0.0).coerceAtLeast(0.0),
                emergencyTimePenaltySeconds = sec.getInt("emergency-time-penalty-seconds", 0).coerceAtLeast(0)
            )
        }
    }
}

/**
 * 致死ダメージ判定結果。
 */
enum class DamageInterceptDecision {
    ALLOW_NORMAL,
    CANCEL_INVULNERABLE,
    CANCEL_ALREADY_DOWNED,
    ENTER_DOWNED
}

/**
 * ダウン状態からの復活要因。
 */
enum class ReviveSource {
    ALLY_INTERACT,
    ALLY_SNEAK,
    ALLY_DOG,
    EMERGENCY_TRANSPORT,
    STAGE_TRANSITION,
    ADMIN_FORCE
}

/**
 * メモリ上で管理するプレイヤーのダウン進行状態。
 */
data class DownedState(
    var reviveProgress: Double = 0.0,
    var downedElapsedTicks: Long = 0L,
    var emergencyElapsedTicks: Long = 0L,
    var lastHelperId: UUID? = null,
    var lastInteractMillis: Long = 0L
)

/**
 * HUD ActionBar 表示用のダウンスナップショット。
 */
data class DownedHudSnapshot(
    val isDowned: Boolean,
    val reviveProgressPercent: Int,
    val emergencyCountdownSecondsRemaining: Int?
)

/**
 * ダウン状態遷移・救助進捗・救急搬送カウント・方位通知の純粋ロジック（JUnit 5 単体テスト対象）。
 */
object DownedLogic {

    private val DIRECTIONS_8 = arrayOf("北", "北東", "東", "南東", "南", "南西", "西", "北西")

    fun shouldInterceptLethalDamage(
        isSessionActive: Boolean,
        isParticipant: Boolean,
        gameMode: GameMode,
        isAlreadyDowned: Boolean,
        isInvulnerable: Boolean,
        currentHealth: Double,
        finalDamage: Double
    ): DamageInterceptDecision {
        if (!isSessionActive || !isParticipant) return DamageInterceptDecision.ALLOW_NORMAL
        if (gameMode == GameMode.CREATIVE || gameMode == GameMode.SPECTATOR) {
            return DamageInterceptDecision.ALLOW_NORMAL
        }
        if (isAlreadyDowned) return DamageInterceptDecision.CANCEL_ALREADY_DOWNED
        if (isInvulnerable) return DamageInterceptDecision.CANCEL_INVULNERABLE
        if (currentHealth - finalDamage <= 0.0) return DamageInterceptDecision.ENTER_DOWNED
        return DamageInterceptDecision.ALLOW_NORMAL
    }

    /**
     * 救助ゲージを前進させ、100%に到達したら true を返す。
     */
    fun advanceReviveProgress(state: DownedState, amount: Double, helperId: UUID?): Boolean {
        if (amount <= 0.0) return false
        state.reviveProgress = (state.reviveProgress + amount).coerceAtMost(100.0)
        if (helperId != null) {
            state.lastHelperId = helperId
        }
        return state.reviveProgress >= 100.0
    }

    /**
     * 行動可能な生存仲間が 0 人の間だけ救急搬送カウントを進め、到達したら true を返す。
     * 途中で行動可能な仲間が復帰した場合はカウントを 0 にリセットする。
     */
    fun tickEmergencyCountdown(
        state: DownedState,
        capableResponderCount: Int,
        deltaTicks: Long,
        requiredTicks: Long = DownedBalance.DEFAULT_EMERGENCY_COUNTDOWN_TICKS
    ): Boolean {
        state.downedElapsedTicks += deltaTicks.coerceAtLeast(0L)
        if (capableResponderCount > 0) {
            state.emergencyElapsedTicks = 0L
            return false
        }
        state.emergencyElapsedTicks += deltaTicks.coerceAtLeast(0L)
        return state.emergencyElapsedTicks >= requiredTicks.coerceAtLeast(1L)
    }

    fun computeRevivedHealth(maxHealth: Double, source: ReviveSource): Double {
        val ratio = when (source) {
            ReviveSource.EMERGENCY_TRANSPORT -> DownedBalance.EMERGENCY_REVIVE_HP_RATIO
            else -> DownedBalance.REVIVE_HP_RATIO
        }
        val safeMax = maxHealth.coerceAtLeast(1.0)
        return (safeMax * ratio).coerceIn(DownedBalance.DOWNED_FIXED_HP, safeMax)
    }

    fun buildProgressBar(progressPercent: Int, segments: Int = 10): String {
        val clamped = progressPercent.coerceIn(0, 100)
        val filled = ((clamped / 100.0) * segments).roundToInt().coerceIn(0, segments)
        val empty = (segments - filled).coerceAtLeast(0)
        return "<green>${"■".repeat(filled)}</green><dark_gray>${"□".repeat(empty)}</dark_gray>"
    }

    /**
     * Minecraft 座標系（-Z が北, +X が東, +Z が南, -X が西）で8方位と距離メートルを返す。
     */
    fun formatDirectionAndDistance(
        fromX: Double,
        fromZ: Double,
        toX: Double,
        toZ: Double
    ): Pair<String, Int> {
        val dx = toX - fromX
        val dz = toZ - fromZ
        val dist = sqrt(dx * dx + dz * dz).roundToInt()
        if (dx == 0.0 && dz == 0.0) return "その場" to 0
        val angleDeg = (Math.toDegrees(atan2(dx, -dz)) + 360.0) % 360.0
        val index = (((angleDeg + 22.5) / 45.0).toInt()) % 8
        return DIRECTIONS_8[index] to dist
    }
}

/** 救助から一定 tick だけ有効な、プレイヤーごとの保護状態。 */
internal class ReviveProtection(private val currentTick: () -> Long) {
    private val invulnerableUntilTick = mutableMapOf<UUID, Long>()

    fun grant(playerId: UUID) {
        invulnerableUntilTick[playerId] = currentTick() + DownedBalance.POST_REVIVE_INVULNERABLE_TICKS
    }

    fun isProtected(playerId: UUID): Boolean =
        invulnerableUntilTick[playerId]?.let { currentTick() < it } ?: false

    fun expire() {
        if (invulnerableUntilTick.isEmpty()) return
        val now = currentTick()
        invulnerableUntilTick.values.removeIf { it <= now }
    }

    fun remove(playerId: UUID) {
        invulnerableUntilTick.remove(playerId)
    }

    fun clear() = invulnerableUntilTick.clear()
}
