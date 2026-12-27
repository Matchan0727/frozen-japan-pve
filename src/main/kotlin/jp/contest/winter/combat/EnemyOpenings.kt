package jp.contest.winter.combat

import kotlin.math.min
import kotlin.random.Random

/** 口開き（餅詰まりチャンス）の抽選条件。`config/combat.yml` の `mouth-open`。 */
data class MouthOpenRules(
    val launcherRange: Double = 14.0,
    val chance: Double = 0.18,
    val checkIntervalTicks: Long = 20L,
    val smallCooldownTicks: LongRange = 440L..600L,
    val bossCooldownTicks: LongRange = 520L..700L,
    val smallDurationTicks: Long = 30L,
    val bossDurationTicks: Long = 36L
) {
    fun cooldown(boss: Boolean, random: Random = Random.Default): Long =
        (if (boss) bossCooldownTicks else smallCooldownTicks).random(random)

    fun duration(boss: Boolean): Long = if (boss) bossDurationTicks else smallDurationTicks
}

/** 敵1体の開口と次の抽選までの待ち時間。ランチャーの有無でクールダウンを共有する。 */
internal class MouthOpenTimer(private var readyAtTick: Long) {
    private var openUntilTick: Long? = null

    fun roll(now: Long, rules: MouthOpenRules, roll: () -> Double, eligible: () -> Boolean): Boolean {
        if (openUntilTick != null || now < readyAtTick || !eligible()) return false
        readyAtTick = now + rules.checkIntervalTicks
        return roll() < rules.chance
    }

    fun open(now: Long, durationTicks: Long) {
        openUntilTick = now + durationTicks
    }

    fun isOpen(now: Long): Boolean = openUntilTick?.let { now < it } ?: false

    fun reset(readyAtTick: Long) {
        this.readyAtTick = readyAtTick
        openUntilTick = null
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
