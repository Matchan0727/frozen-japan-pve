package jp.contest.winter.ui.hud

import jp.contest.winter.api.HudToast
import jp.contest.winter.api.ToastPriority
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ToastQueueTest {

    private val plain = PlainTextComponentSerializer.plainText()

    private fun toast(text: String, priority: ToastPriority, durationTicks: Long = 60L) =
        HudToast(message = Component.text(text), priority = priority, durationTicks = durationTicks)

    private fun textOf(active: ToastQueue.ActiveToast?): String? =
        active?.toast?.message?.let(plain::serialize)

    @Test
    fun `first toast activates immediately and clears after expiration`() {
        val queue = ToastQueue()
        assertNull(queue.current())

        val outcome = queue.push(toast("情報", ToastPriority.INFO, durationTicks = 20L))
        assertEquals(ToastQueue.PushOutcome.ACTIVATED_IMMEDIATELY, outcome)
        assertEquals("情報", textOf(queue.current()))

        val (stillActive, newlyActivated1) = queue.tick(10L)
        assertEquals("情報", textOf(stillActive))
        assertFalse(newlyActivated1)

        val (expired, newlyActivated2) = queue.tick(10L)
        assertNull(expired)
        assertFalse(newlyActivated2)
    }

    @Test
    fun `higher priority toast preempts active lower priority toast and requeues it`() {
        val queue = ToastQueue()
        queue.push(toast("通常通知", ToastPriority.INFO, durationTicks = 60L))

        val outcome = queue.push(toast("緊急警告", ToastPriority.CRITICAL, durationTicks = 30L))
        assertEquals(ToastQueue.PushOutcome.PREEMPTED_ACTIVE, outcome)
        assertEquals("緊急警告", textOf(queue.current()))
        assertEquals(1, queue.pendingCount())

        // 緊急警告が終了すると退避していた通常通知が復帰
        val (resumed, newlyActivated) = queue.tick(30L)
        assertNotNull(resumed)
        assertTrue(newlyActivated)
        assertEquals("通常通知", textOf(resumed))
        assertEquals(60L, resumed?.remainingTicks)
    }

    @Test
    fun `queued toasts are consumed by priority then FIFO`() {
        val queue = ToastQueue()
        queue.push(toast("最初のイベント", ToastPriority.EVENT, durationTicks = 20L))
        queue.push(toast("情報1", ToastPriority.INFO, durationTicks = 20L))
        queue.push(toast("イベント2", ToastPriority.EVENT, durationTicks = 20L))
        queue.push(toast("情報2", ToastPriority.INFO, durationTicks = 20L))

        assertEquals("最初のイベント", textOf(queue.current()))

        val (second, activated2) = queue.tick(20L)
        assertTrue(activated2)
        assertEquals("イベント2", textOf(second))

        val (third, activated3) = queue.tick(20L)
        assertTrue(activated3)
        assertEquals("情報1", textOf(third))

        val (fourth, activated4) = queue.tick(20L)
        assertTrue(activated4)
        assertEquals("情報2", textOf(fourth))

        val (done, activated5) = queue.tick(20L)
        assertNull(done)
        assertFalse(activated5)
    }
}
