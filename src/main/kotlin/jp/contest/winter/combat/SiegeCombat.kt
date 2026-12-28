package jp.contest.winter.combat

import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.BlockPos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt

internal object SiegeCombat {
    fun attackers(count: Int) = (count * 0.4).roundToInt()
    fun hearthDamage(base: Double, players: Int) =
        base * if (players < 4) 1.0 else 1.0 + (players - 1).coerceAtMost(8) * 0.10

    // ブロック中心だけでなく、斜めに当たる柵の端も拾う。
    fun obstruction(from: AnchorPoint, goal: AnchorPoint, eligible: (BlockPos) -> Boolean): BlockPos? {
        val length = hypot(goal.x - from.x, goal.z - from.z)
        if (!length.isFinite() || length < 0.001) return null
        val dx = (goal.x - from.x) / length
        val dz = (goal.z - from.z) / length
        val seen = mutableSetOf<BlockPos>()
        val offsets = doubleArrayOf(0.0, -0.32, 0.32)
        for (step in 1..11) {
            val distance = step * 0.2
            if (distance > length + 0.1) break
            for (side in offsets) {
                if (distance * distance + side * side > 2.2 * 2.2) continue
                val x = floor(from.x + dx * distance - dz * side).toInt()
                val z = floor(from.z + dz * distance + dx * side).toInt()
                val foot = BlockPos(x, floor(from.y).toInt(), z)
                if (!seen.add(foot)) continue
                if (eligible(foot)) return foot
                val upper = foot.copy(y = foot.y + 1)
                if (eligible(upper)) return upper
            }
        }
        return null
    }
}

internal class Breach {
    private val samples = ArrayDeque<Pair<Long, AnchorPoint>>()
    private var nextSwing = 0L
    var engaged = false
        private set

    fun blocked(now: Long, point: AnchorPoint, noPath: Boolean): Boolean {
        while (samples.isNotEmpty() && now - samples.first().first > 30) samples.removeFirst()
        samples.addLast(now to point)
        val (at, previous) = samples.first()
        return engaged || noPath || now - at >= 20 && hypot(point.x - previous.x, point.z - previous.z) < 0.45
    }

    fun swing(now: Long, found: Boolean): Boolean {
        engaged = found
        if (!found || now < nextSwing) return false
        nextSwing = now + 20
        return true
    }
}

internal class SiegeHits {
    private val hits = mutableMapOf<BlockPos, Int>()
    fun clear() = hits.clear()
    fun hit(pos: BlockPos, threshold: Int, destroy: () -> Boolean): Float {
        val count = (hits[pos] ?: 0) + 1
        if (count >= threshold && destroy()) {
            hits.remove(pos)
            return 0f
        }
        hits[pos] = count.coerceAtMost(threshold - 1)
        return hits.getValue(pos).toFloat() / threshold
    }
}

internal class OniCounter {
    enum class Event { WARN, STRIKE }
    private val hits = ArrayDeque<Pair<Long, Double>>()
    private var strikeAt: Long? = null
    private var ready = 0L
    private var stuffImmuneUntil = 0L

    fun canStuff(now: Long) = now >= stuffImmuneUntil
    fun stuffed(now: Long) { stuffImmuneUntil = now + 480L }

    fun damage(now: Long, fraction: Double) {
        if (fraction > 0 && now >= ready - 80) hits.addLast(now to fraction)
    }

    fun tick(now: Long, adjacent: Int): Event? {
        strikeAt?.let {
            if (now < it) return null
            strikeAt = null
            return Event.STRIKE
        }
        if (now < ready) return null
        while (hits.isNotEmpty() && now - hits.first().first >= 80) hits.removeFirst()
        if (adjacent < 2 && hits.sumOf { it.second } < 0.08) return null
        hits.clear()
        strikeAt = now + 14
        ready = now + 200
        return Event.WARN
    }
}
