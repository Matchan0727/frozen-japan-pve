package jp.contest.winter.core

import jp.contest.winter.api.GamePhase

/** 終了演出の予約と、同じリザルトからの管理操作をメインスレッドで管理する。 */
internal class ResultLifecycle(private val schedule: (Long, () -> Unit) -> (() -> Unit)) {
    private var cancelTask: (() -> Unit)? = null
    private var generation = 0L
    private var applyingAction = false
    private var handledResultId: String? = null

    fun cancelPresentation() {
        generation++
        cancelTask?.invoke()
        cancelTask = null
    }

    fun present(outcome: GamePhase, remainingFadeTicks: Long, celebrate: () -> Unit, show: () -> Unit) {
        cancelPresentation()
        val token = generation
        val afterFade: () -> Unit = {
            if (generation == token) {
                celebrate()
                if (generation == token) {
                    cancelTask = schedule(if (outcome == GamePhase.CLEAR) 75L else 50L) {
                        if (generation == token) {
                            cancelTask = null
                            show()
                        }
                    }
                }
            }
        }
        if (remainingFadeTicks == 0L) afterFade()
        else cancelTask = schedule(remainingFadeTicks, afterFade)
    }

    fun runAction(resultId: String, currentResultId: String?, action: () -> Boolean): Boolean {
        if (applyingAction || resultId != currentResultId || handledResultId == resultId) return false
        applyingAction = true
        return try {
            action().also { if (it) handledResultId = resultId }
        } finally {
            applyingAction = false
        }
    }
}
