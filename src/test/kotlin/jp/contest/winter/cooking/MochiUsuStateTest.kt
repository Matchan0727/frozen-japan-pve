package jp.contest.winter.cooking

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

class MochiUsuStateTest {
    private val firstPlayer = UUID(0, 1)
    private val secondPlayer = UUID(0, 2)

    @Test
    fun `ジャスト判定は開始境界を含み終了境界を含まない`() {
        val state = MochiUsuState()
        state.start(100)

        assertFalse(state.isJustWindow(124))
        assertTrue(state.isJustWindow(125))
        assertTrue(state.isJustWindow(134))
        assertFalse(state.isJustWindow(135))
        assertTrue(state.isJustWindow(150))
        assertEquals(MochiUsuHit.JUST, state.operate(firstPlayer, MochiUsuPhase.POUND, 150))
        assertFalse(state.isJustWindow(155))
        assertEquals(MochiUsuHit.IGNORED, state.operate(secondPlayer, MochiUsuPhase.POUND, 155))
        assertEquals(0.1, state.progress)
        assertEquals(firstPlayer, state.lastOperatorId)
    }

    @Test
    fun `二度つくとこね返しに切り替わりソロで完成できる`() {
        val state = MochiUsuState()
        state.start(0)
        assertEquals(MochiUsuHit.JUST, state.operate(firstPlayer, MochiUsuPhase.POUND, 25))
        assertEquals(MochiUsuPhase.POUND, state.phase)
        assertEquals(MochiUsuHit.JUST, state.operate(firstPlayer, MochiUsuPhase.POUND, 50))
        assertEquals(0.2, state.progress)
        assertEquals(MochiUsuPhase.TURN, state.phase)
        assertEquals(MochiUsuHit.JUST, state.operate(firstPlayer, MochiUsuPhase.TURN, 75))
        assertEquals(MochiUsuPhase.POUND, state.phase)

        for (beat in 4L..10L) {
            assertEquals(MochiUsuHit.JUST, state.operate(firstPlayer, state.phase, beat * 25))
        }
        assertEquals(MochiUsuStatus.READY, state.status)
        assertEquals(1.0, state.progress)
        assertEquals(11, state.completedAmount)
    }

    @Test
    fun `交互操作は進行と品質にボーナスが入り完成個数は16個が上限`() {
        val state = MochiUsuState()
        state.start(0)
        assertEquals(8, state.completedAmount)
        state.operate(firstPlayer, MochiUsuPhase.POUND, 25)
        assertEquals(MochiUsuHit.COOPERATIVE_JUST, state.operate(secondPlayer, MochiUsuPhase.POUND, 50))
        assertEquals(0.24, state.progress)
        assertEquals(2, state.combo)
        assertEquals(10, state.completedAmount)
        assertEquals(1.25, state.qualityMultiplier)
        assertTrue(state.isCooperationVisible(50))
        assertFalse(state.isCooperationVisible(75))

        for (beat in 3L..8L) {
            val player = if (beat % 2 == 1L) firstPlayer else secondPlayer
            assertEquals(MochiUsuHit.COOPERATIVE_JUST, state.operate(player, state.phase, beat * 25))
        }
        assertEquals(MochiUsuStatus.READY, state.status)
        assertEquals(1.0, state.progress)
        assertEquals(16, state.completedAmount)
        assertEquals(2.0, state.qualityMultiplier)
    }

    @Test
    fun `操作や拍を外すとコンボが切れ進行と獲得済み品質は残る`() {
        val state = MochiUsuState()
        state.start(0)
        state.operate(firstPlayer, MochiUsuPhase.POUND, 25)
        state.operate(secondPlayer, MochiUsuPhase.POUND, 50)

        assertEquals(MochiUsuHit.MISS, state.operate(firstPlayer, MochiUsuPhase.POUND, 75))
        assertEquals(0.24, state.progress)
        assertEquals(MochiUsuPhase.TURN, state.phase)
        assertEquals(0, state.combo)
        assertEquals(10, state.completedAmount)
        assertEquals(MochiUsuHit.MISS, state.operate(firstPlayer, MochiUsuPhase.TURN, 85))
        assertEquals(MochiUsuHit.JUST, state.operate(secondPlayer, MochiUsuPhase.TURN, 100))
        assertEquals(0.34, state.progress)
        assertEquals(1, state.combo)
        assertEquals(secondPlayer, state.lastOperatorId)
    }

    @Test
    fun `回収後の初期化で次の餅つきに状態を持ち越さない`() {
        val state = MochiUsuState()
        state.start(0)
        state.operate(firstPlayer, MochiUsuPhase.POUND, 25)
        state.operate(secondPlayer, MochiUsuPhase.POUND, 50)
        state.complete()
        state.reset()

        assertEquals(MochiUsuStatus.IDLE, state.status)
        assertEquals(0.0, state.progress)
        assertEquals(MochiUsuPhase.POUND, state.phase)
        assertEquals(0, state.combo)
        assertEquals(8, state.completedAmount)
        assertNull(state.lastOperatorId)
        assertFalse(state.isJustWindow(75))
        assertFalse(state.isCooperationVisible(55))
        state.start(100)
        assertEquals(MochiUsuHit.JUST, state.operate(firstPlayer, MochiUsuPhase.POUND, 125))
    }
}
