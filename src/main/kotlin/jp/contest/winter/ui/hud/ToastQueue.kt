package jp.contest.winter.ui.hud

import jp.contest.winter.api.HudToast
import java.util.PriorityQueue
import java.util.UUID

/**
 * BossBar #2 警告トーストの優先度付きキュー（CRITICAL > EVENT > INFO）。
 * Bukkit API 非依存のため JUnit 5 で直接テスト可能。
 */
class ToastQueue {

    data class ActiveToast(
        val id: Long,
        val toast: HudToast,
        val targetPlayerIds: Set<UUID>?,
        var remainingTicks: Long
    )

    private data class QueuedEntry(
        val id: Long,
        val toast: HudToast,
        val targetPlayerIds: Set<UUID>?,
        val remainingTicks: Long,
        val sequence: Long
    ) : Comparable<QueuedEntry> {
        override fun compareTo(other: QueuedEntry): Int {
            val priorityDiff = other.toast.priority.weight.compareTo(this.toast.priority.weight)
            return if (priorityDiff != 0) priorityDiff else this.sequence.compareTo(other.sequence)
        }
    }

    enum class PushOutcome {
        ACTIVATED_IMMEDIATELY,
        PREEMPTED_ACTIVE,
        QUEUED
    }

    private val queue = PriorityQueue<QueuedEntry>()
    private var activeToast: ActiveToast? = null
    private var nextId: Long = 1L
    private var nextSequence: Long = 0L

    fun current(): ActiveToast? = activeToast

    fun pendingCount(): Int = queue.size

    fun push(toast: HudToast, targetPlayerIds: Set<UUID>? = null): PushOutcome {
        val duration = toast.durationTicks.coerceAtLeast(1L)
        val current = activeToast
        if (current == null) {
            activeToast = ActiveToast(
                id = nextId++,
                toast = toast,
                targetPlayerIds = targetPlayerIds,
                remainingTicks = duration
            )
            return PushOutcome.ACTIVATED_IMMEDIATELY
        }

        if (toast.priority.weight > current.toast.priority.weight) {
            if (current.remainingTicks >= REQUEUE_MIN_REMAINING_TICKS) {
                queue.offer(
                    QueuedEntry(
                        id = current.id,
                        toast = current.toast,
                        targetPlayerIds = current.targetPlayerIds,
                        remainingTicks = current.remainingTicks,
                        sequence = nextSequence++
                    )
                )
            }
            activeToast = ActiveToast(
                id = nextId++,
                toast = toast,
                targetPlayerIds = targetPlayerIds,
                remainingTicks = duration
            )
            return PushOutcome.PREEMPTED_ACTIVE
        }

        queue.offer(
            QueuedEntry(
                id = nextId++,
                toast = toast,
                targetPlayerIds = targetPlayerIds,
                remainingTicks = duration,
                sequence = nextSequence++
            )
        )
        return PushOutcome.QUEUED
    }

    /**
     * 経過tick数を進め、現在のアクティブトーストと「新規開始フラグ」を返す。
     */
    fun tick(elapsedTicks: Long): Pair<ActiveToast?, Boolean> {
        val step = elapsedTicks.coerceAtLeast(0L)
        val current = activeToast
        if (current != null) {
            current.remainingTicks -= step
            if (current.remainingTicks > 0L) {
                return current to false
            }
            activeToast = null
        }

        val next = queue.poll()
        if (next != null) {
            val activated = ActiveToast(
                id = next.id,
                toast = next.toast,
                targetPlayerIds = next.targetPlayerIds,
                remainingTicks = next.remainingTicks.coerceAtLeast(1L)
            )
            activeToast = activated
            return activated to true
        }
        return null to false
    }

    fun discard(toast: HudToast) {
        queue.removeIf { it.toast === toast }
        if (activeToast?.toast === toast) activeToast = null
    }

    fun clear() {
        queue.clear()
        activeToast = null
    }

    companion object {
        const val REQUEUE_MIN_REMAINING_TICKS: Long = 20L
    }
}
