package jp.contest.winter.resourcepack

import java.util.UUID

/** 同じ接続への二重配信と、古い接続・古い設定の結果の混入を防ぐ。 */
internal class PackJoinQueue {
    enum class Check { START, WAIT, REUSE }

    private val delayed = mutableMapOf<UUID, Long>()
    private val waiting = linkedSetOf<UUID>()
    private var sequence = 0L
    var generation = 0L
        private set
    var checking = false
        private set
    private var checkedAt: Long? = null

    fun register(id: UUID): Long {
        remove(id)
        val ticket = ++sequence
        delayed[id] = ticket
        return ticket
    }

    fun ready(id: UUID, ticket: Long): Boolean {
        if (!delayed.remove(id, ticket)) return false
        return waiting.add(id)
    }

    fun remove(id: UUID) {
        delayed.remove(id)
        waiting.remove(id)
    }

    fun drain() = waiting.toList().also { waiting.clear() }

    fun check(nowNanos: Long): Check {
        if (checking) return Check.WAIT
        // 取得開始から2秒以内に続いた参加だけ、成功した同じ結果を使う。
        if (checkedAt?.let { nowNanos - it < 2_000_000_000L } == true) return Check.REUSE
        checkedAt = nowNanos
        checking = true
        return Check.START
    }

    fun finish(success: Boolean) {
        checking = false
        if (!success) checkedAt = null
    }

    fun invalidate() {
        generation++
        finish(false)
    }

    fun reset() {
        invalidate()
        delayed.clear()
        waiting.clear()
    }
}
