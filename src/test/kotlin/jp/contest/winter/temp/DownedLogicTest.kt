package jp.contest.winter.temp

import org.bukkit.GameMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

class DownedLogicTest {

    @Test
    fun `lethal damage enters downed state and subsequent hits are cancelled`() {
        assertEquals(
            DamageInterceptDecision.ENTER_DOWNED,
            DownedLogic.shouldInterceptLethalDamage(
                isSessionActive = true,
                isParticipant = true,
                gameMode = GameMode.SURVIVAL,
                isAlreadyDowned = false,
                isInvulnerable = false,
                currentHealth = 5.0,
                finalDamage = 6.0
            )
        )

        assertEquals(
            DamageInterceptDecision.CANCEL_ALREADY_DOWNED,
            DownedLogic.shouldInterceptLethalDamage(
                isSessionActive = true,
                isParticipant = true,
                gameMode = GameMode.SURVIVAL,
                isAlreadyDowned = true,
                isInvulnerable = false,
                currentHealth = 1.0,
                finalDamage = 10.0
            )
        )

        assertEquals(
            DamageInterceptDecision.CANCEL_INVULNERABLE,
            DownedLogic.shouldInterceptLethalDamage(
                isSessionActive = true,
                isParticipant = true,
                gameMode = GameMode.SURVIVAL,
                isAlreadyDowned = false,
                isInvulnerable = true,
                currentHealth = 13.0,
                finalDamage = 15.0
            )
        )

        assertEquals(
            DamageInterceptDecision.ALLOW_NORMAL,
            DownedLogic.shouldInterceptLethalDamage(
                isSessionActive = true,
                isParticipant = true,
                gameMode = GameMode.SURVIVAL,
                isAlreadyDowned = false,
                isInvulnerable = false,
                currentHealth = 20.0,
                finalDamage = 4.0
            )
        )
    }

    @Test
    fun `ally revive reaches 100 percent and computes proper revive health`() {
        val state = DownedState()
        val helper = UUID.randomUUID()
        repeat(6) {
            assertFalse(DownedLogic.advanceReviveProgress(state, DownedBalance.SNEAK_REVIVE_PER_10TICKS, helper))
        }
        assertTrue(DownedLogic.advanceReviveProgress(state, DownedBalance.SNEAK_REVIVE_PER_10TICKS, helper))
        assertEquals(100.0, state.reviveProgress, 0.001)
        assertEquals(helper, state.lastHelperId)

        assertEquals(13.0, DownedLogic.computeRevivedHealth(20.0, ReviveSource.ALLY_SNEAK), 0.001)
        assertEquals(12.0, DownedLogic.computeRevivedHealth(20.0, ReviveSource.EMERGENCY_TRANSPORT), 0.001)
    }

    @Test
    fun `emergency transport triggers after 10s with zero capable allies and resets if ally recovers`() {
        val state = DownedState()
        // 5秒間 行動可能仲間 0人
        assertFalse(DownedLogic.tickEmergencyCountdown(state, capableResponderCount = 0, deltaTicks = 100L))
        assertEquals(100L, state.emergencyElapsedTicks)

        // 途中で仲間が復帰 → カウントリセット
        assertFalse(DownedLogic.tickEmergencyCountdown(state, capableResponderCount = 1, deltaTicks = 10L))
        assertEquals(0L, state.emergencyElapsedTicks)

        // 再び全員ダウン → 10秒（200 ticks）で自動復帰発火
        assertFalse(DownedLogic.tickEmergencyCountdown(state, capableResponderCount = 0, deltaTicks = 190L))
        assertTrue(DownedLogic.tickEmergencyCountdown(state, capableResponderCount = 0, deltaTicks = 10L))
    }

    @Test
    fun `direction and distance formatting uses minecraft coordinates`() {
        assertEquals("北" to 10, DownedLogic.formatDirectionAndDistance(0.0, 0.0, 0.0, -10.0))
        assertEquals("東" to 10, DownedLogic.formatDirectionAndDistance(0.0, 0.0, 10.0, 0.0))
        assertEquals("南" to 10, DownedLogic.formatDirectionAndDistance(0.0, 0.0, 0.0, 10.0))
        assertEquals("西" to 10, DownedLogic.formatDirectionAndDistance(0.0, 0.0, -10.0, 0.0))
    }
}
