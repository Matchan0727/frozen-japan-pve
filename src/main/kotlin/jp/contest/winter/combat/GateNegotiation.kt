package jp.contest.winter.combat

internal enum class GateChoice {
    OFFER_FOOD,
    INTIMIDATE,
    THROW_MOCHI
}

internal enum class GateStatus(val label: String) {
    NOT_STARTED("未発生"),
    WAITING("発生待ち"),
    OPEN("交渉中"),
    RESOLVED("交渉成立"),
    TIMED_OUT("時間切れ"),
    CANCELLED("中止"),
    SKIPPED("無効設定で通過")
}

internal enum class GateSelection { ACCEPTED, CLOSED, MISSING_ITEMS }

/** 正月の襲撃ループと交渉 Dialog が共有する、セッション単位の状態。 */
internal class GateNegotiation(enabled: Boolean) {
    companion object {
        const val START_DELAY = 80L
        const val TIME_LIMIT = 500L
        const val FOOD_RAID_DELAY = 700L
        const val FOOD_FENCE_DURATION = 1200L
    }

    var enabled = enabled
        private set
    var status = GateStatus.NOT_STARTED
        private set
    var choice: GateChoice? = null
        private set

    private var sessionId: String? = null
    private var generation = 0L
    private var startAt = 0L
    private var deadline = 0L
    private var raidAt = 0L
    private var weakFencesUntil = 0L
    private var effectsActive = false
    private var ambushPending = false

    val openRound: Long? get() = generation.takeIf { status == GateStatus.OPEN }
    val bonusBandits: Boolean get() = effectsActive && choice == GateChoice.INTIMIDATE
    val firstWaveAmbush: Boolean get() = effectsActive && ambushPending

    fun syncSession(id: String) {
        if (sessionId == id) return
        sessionId = id
        reset()
    }

    fun enterShogatsu(tick: Long) {
        if (status != GateStatus.NOT_STARTED) return
        if (enabled) {
            generation++
            startAt = tick + START_DELAY
            status = GateStatus.WAITING
        } else {
            status = GateStatus.SKIPPED
        }
    }

    fun leaveStage() {
        if (status == GateStatus.WAITING || status == GateStatus.OPEN) status = GateStatus.CANCELLED
        effectsActive = false
        raidAt = 0
    }

    fun reset() {
        leaveStage()
        status = GateStatus.NOT_STARTED
        choice = null
        ambushPending = false
        weakFencesUntil = 0
    }

    fun setEnabled(value: Boolean): Boolean {
        enabled = value
        if (value || (status != GateStatus.WAITING && status != GateStatus.OPEN)) return false
        val wasOpen = status == GateStatus.OPEN
        status = GateStatus.CANCELLED
        return wasOpen
    }

    fun advance(tick: Long): GateStatus? {
        if (status == GateStatus.WAITING && tick >= startAt) {
            status = GateStatus.OPEN
            deadline = tick + TIME_LIMIT
            return status
        }
        if (status == GateStatus.OPEN && tick >= deadline) {
            status = GateStatus.TIMED_OUT
            return status
        }
        return null
    }

    fun delaySeconds(tick: Long) = ((raidAt - tick + 19) / 20).coerceAtLeast(0)

    fun allowsWave(tick: Long): Boolean =
        status != GateStatus.WAITING && status != GateStatus.OPEN && tick >= raidAt

    fun weakFenceAttacks(tick: Long): Boolean =
        effectsActive && choice == GateChoice.OFFER_FOOD && tick < weakFencesUntil

    fun markFirstWaveSpawned() {
        ambushPending = false
    }

    // 在庫確認・消費・確定を同じ排他区間で処理する。
    @Synchronized
    fun select(round: Long, selection: GateChoice, tick: Long, consume: () -> Boolean): GateSelection {
        if (openRound != round || tick >= deadline) return GateSelection.CLOSED
        if (selection != GateChoice.INTIMIDATE && !consume()) return GateSelection.MISSING_ITEMS

        choice = selection
        status = GateStatus.RESOLVED
        effectsActive = true
        when (selection) {
            GateChoice.OFFER_FOOD -> {
                raidAt = tick + FOOD_RAID_DELAY
                weakFencesUntil = raidAt + FOOD_FENCE_DURATION
            }
            GateChoice.INTIMIDATE -> Unit
            GateChoice.THROW_MOCHI -> ambushPending = true
        }
        return GateSelection.ACCEPTED
    }
}
