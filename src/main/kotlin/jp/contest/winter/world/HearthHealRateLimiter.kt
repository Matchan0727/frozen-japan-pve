package jp.contest.winter.world

import kotlin.math.ceil

/**
 * 納品による回復の上限設定。上限は最大HPに対する割合で決まり、[maxAmount] が 0 より大きければ実数でも抑える。
 */
data class HearthHealLimit(
    val windowSeconds: Int = 30,
    val maxHpRatio: Double = 0.25,
    val maxAmount: Double = 0.0
) {
    fun capFor(maxHp: Double): Double {
        val byRatio = maxHp.coerceAtLeast(0.0) * maxHpRatio
        return if (maxAmount > 0.0) minOf(byRatio, maxAmount) else byRatio
    }
}

/**
 * 直近の一定時間に納品で回復したHPを数え、残りの回復枠を返す（スライディングウィンドウ）。
 * 時刻は呼び出し側から渡すため、サーバーを起動せずに検証できる。
 */
class HearthHealRateLimiter {
    private data class Heal(val at: Long, val amount: Double)

    private val heals = ArrayDeque<Heal>()

    fun remaining(limit: HearthHealLimit, maxHp: Double, nowMillis: Long): Double {
        prune(limit, nowMillis)
        val left = limit.capFor(maxHp) - heals.sumOf { it.amount }
        // 端数だけが残った枠で素材を1個消費させない。
        return if (left < MIN_USEFUL_HEAL) 0.0 else left
    }

    /** 実際に回復した量だけを記録する。 */
    fun record(amount: Double, nowMillis: Long) {
        if (amount > 0.0) heals.addLast(Heal(nowMillis, amount))
    }

    /** 次に回復枠が空くまでの秒数（切り上げ）。枠が残っていれば 0。 */
    fun retryAfterSeconds(limit: HearthHealLimit, maxHp: Double, nowMillis: Long): Int {
        if (remaining(limit, maxHp, nowMillis) > 0.0) return 0
        var left = limit.capFor(maxHp) - heals.sumOf { it.amount }
        for (heal in heals) {
            left += heal.amount
            if (left >= MIN_USEFUL_HEAL) {
                val wait = heal.at + limit.windowSeconds * 1000L - nowMillis
                return ceil(wait / 1000.0).toInt().coerceAtLeast(1)
            }
        }
        return limit.windowSeconds
    }

    fun reset() = heals.clear()

    private fun prune(limit: HearthHealLimit, nowMillis: Long) {
        val oldest = nowMillis - limit.windowSeconds * 1000L
        while (heals.isNotEmpty() && heals.first().at <= oldest) heals.removeFirst()
    }

    companion object {
        const val MIN_USEFUL_HEAL = 1.0
    }
}

/** 納品時点の回復枠。[retryAfterSeconds] は枠を使い切っているときだけ 1 以上になる。 */
internal data class HearthHealStatus(val remaining: Double, val retryAfterSeconds: Int) {
    val limited: Boolean get() = remaining <= 0.0

    companion object {
        fun limitedMessage(seconds: Int) = "大囲炉裏の修復上限に達しています（あと ${seconds}秒 で再回復可能）"
    }
}
