package jp.contest.winter.combat

import kotlin.math.min
import kotlin.random.Random

/** 口開き（餅詰まりチャンス）の抽選条件。`config/combat.yml` の `mouth-open`。 */
data class MouthOpenRules(
    val launcherRange: Double = 14.0,
    val chance: Double = 0.40,
    val checkIntervalTicks: Long = 20L,
    /** 抽選可能になってからこの時間開かなければ、次の判定で必ず開く。 */
    val guaranteeTicks: Long = 80L,
    val smallCooldownTicks: LongRange = 200L..280L,
    val bossCooldownTicks: LongRange = 240L..320L,
    val durationTicks: LongRange = 50L..70L
) {
    fun cooldown(boss: Boolean, random: Random = Random.Default): Long =
        (if (boss) bossCooldownTicks else smallCooldownTicks).random(random)

    fun duration(random: Random = Random.Default): Long = durationTicks.random(random)
}

/**
 * 敵1体ぶんの口開き待ち時間。
 * お餅ランチャー所持者が近くにいるときの短い待ち時間と、いないときの長い待ち時間を別々に数える。
 * 攻撃中や怯み中も進み、怯んでも引き直さない。
 */
internal class MouthOpenTimer(launcherCooldown: Long, idleCooldown: Long) {
    var launcherCooldown = launcherCooldown
        private set
    var idleCooldown = idleCooldown
        private set
    private var waited = 0L
    private var untilRoll = 0L

    val idleReady get() = idleCooldown <= 0L

    fun advance(ticks: Long, launcherNearby: Boolean) {
        idleCooldown = (idleCooldown - ticks).coerceAtLeast(0L)
        if (launcherCooldown > 0L) {
            launcherCooldown = (launcherCooldown - ticks).coerceAtLeast(0L)
        } else if (launcherNearby) {
            waited += ticks
            untilRoll = (untilRoll - ticks).coerceAtLeast(0L)
        }
    }

    /** 行動可能なときだけ呼ぶ。[roll] は 0 以上 1 未満の乱数。 */
    fun rollLauncher(launcherNearby: Boolean, rules: MouthOpenRules, roll: () -> Double): Boolean {
        if (!launcherNearby || launcherCooldown > 0L) return false
        if (waited >= rules.guaranteeTicks) return true
        if (untilRoll > 0L) return false
        untilRoll = rules.checkIntervalTicks
        return roll() < rules.chance
    }

    fun reset(launcherCooldown: Long, idleCooldown: Long) {
        this.launcherCooldown = launcherCooldown
        this.idleCooldown = idleCooldown
        waited = 0L
        untilRoll = 0L
    }
}

/** 雪鬼の定期召喚。`config/combat.yml` の `snow-oni.summon-*`。 */
data class OniSummonRules(
    val intervalTicks: Long = 640L,
    val lateIntervalTicks: Long = 440L,
    val lateHpRatio: Double = 0.5,
    val aliveBase: Int = 2,
    val aliveMax: Int = 6
) {
    fun interval(hpRatio: Double): Long = if (hpRatio <= lateHpRatio) lateIntervalTicks else intervalTicks
}

internal class OniSummonTimer(remaining: Long = OniSummonRules().intervalTicks) {
    var remaining = remaining
        private set

    /** 後半に入ったら、残り時間も後半の間隔まで縮める。 */
    fun advance(ticks: Long, hpRatio: Double, rules: OniSummonRules) {
        remaining = min(remaining - ticks, rules.interval(hpRatio)).coerceAtLeast(0L)
    }

    /** 今すぐ召喚する数。上限に達している間は 0 を返し、空きができた時点で召喚できる。 */
    fun due(alive: Int, players: Int, rules: OniSummonRules, scaler: PlayerCountScaler): Int =
        if (remaining > 0L) 0 else count(alive, players, rules, scaler)

    fun restart(hpRatio: Double, rules: OniSummonRules) {
        remaining = rules.interval(hpRatio)
    }

    /** 召喚できなかったときは、次の間隔を待たずにやり直す。 */
    fun retrySoon() {
        remaining = RETRY_TICKS
    }

    companion object {
        const val RETRY_TICKS = 40L

        fun count(alive: Int, players: Int, rules: OniSummonRules, scaler: PlayerCountScaler): Int {
            val cap = min(scaler.summonCount(rules.aliveBase, players), rules.aliveMax)
            return min(scaler.summonCount(1, players), cap - alive).coerceAtLeast(0)
        }
    }
}
