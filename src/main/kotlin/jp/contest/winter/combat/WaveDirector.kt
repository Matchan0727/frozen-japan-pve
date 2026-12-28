package jp.contest.winter.combat

import jp.contest.winter.api.SeasonStage
import java.util.UUID
import jp.contest.winter.api.EnemyType
import kotlin.math.ceil

internal data class WaveRules(val grace: Int, val rest: Int, val minimum: Int, val maximum: Int, val step: Double) {
    fun sizes(players: Int): IntRange {
        val extra = ceil((players.coerceAtLeast(1) - 1) * step).toInt()
        return (minimum + extra)..(maximum + extra)
    }

    companion object {
        val defaults = mapOf(
            SeasonStage.SHIWASU to WaveRules(45, 30, 2, 4, 1.0),
            SeasonStage.SHOGATSU to WaveRules(30, 25, 4, 6, 1.25),
            SeasonStage.SETSUBUN to WaveRules(25, 25, 5, 7, 1.5)
        )
    }
}

internal enum class WavePhase { INITIAL_GRACE, WAVE_ACTIVE, INTERMISSION }

internal class WaveDirector {
    private data class Progress(var since: Long, var best: Double = Double.POSITIVE_INFINITY)
    private val members = mutableMapOf<UUID, Progress>()
    private var due = 0L
    private var lastHit = 0L
    var number = 0
        private set
    var phase = WavePhase.INITIAL_GRACE
        private set
    data class Pending(val type: EnemyType, val ambush: Boolean)
    private val pendingSpawns = ArrayDeque<Pending>()
    val waiting get() = pendingSpawns.size
    val remaining get() = members.size + waiting

    fun refill(now: Long, slots: Int, spawn: (Pending) -> UUID?) {
        repeat(minOf(waiting, slots.coerceAtLeast(0))) {
            val id = spawn(pendingSpawns.first()) ?: return
            pendingSpawns.removeFirst()
            members[id] = Progress(now)
        }
    }
    operator fun contains(id: UUID) = id in members

    fun reset(graceSeconds: Int) {
        members.clear()
        pendingSpawns.clear()
        number = 0
        phase = WavePhase.INITIAL_GRACE
        due = graceSeconds * 20L
    }

    fun ready(now: Long) = phase != WavePhase.WAVE_ACTIVE && now >= due
    fun secondsLeft(now: Long) = ((due - now + 19) / 20).coerceAtLeast(0)

    fun start(now: Long, ids: Collection<UUID>, pending: Collection<Pending> = emptyList()) {
        check(ready(now) && ids.isNotEmpty())
        pendingSpawns.addAll(pending)
        number++
        phase = WavePhase.WAVE_ACTIVE
        lastHit = now
        ids.forEach { members[it] = Progress(now) }
    }

    fun summon(owner: UUID, id: UUID, now: Long) {
        if (owner in members) members[id] = Progress(now)
    }

    fun hit(id: UUID, now: Long) {
        if (id in members) lastHit = now
    }

    fun highlight(now: Long) = remaining <= 3 || now - lastHit >= 900

    fun stuck(id: UUID, now: Long, distance: Double): Boolean {
        val progress = members[id] ?: return false
        if (distance <= 4 || distance + 1 <= progress.best) {
            progress.best = distance
            progress.since = now
        }
        return now - progress.since >= 1800
    }

    fun relocated(id: UUID, now: Long) {
        if (id in members) members[id] = Progress(now)
    }

    fun reconcile(now: Long, restSeconds: Int, alive: (UUID) -> Boolean): Boolean {
        if (phase != WavePhase.WAVE_ACTIVE) return false
        members.keys.removeIf { !alive(it) }
        if (remaining != 0) return false
        phase = WavePhase.INTERMISSION
        due = now + restSeconds * 20L
        return true
    }
}
