package jp.contest.winter.temp

import org.bukkit.GameMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import java.util.UUID

class ReviveProtectionTest {
    @Test
    fun `救助から80tickは通常ダメージも致死ダメージも無効になる`() {
        var now = 1000L
        val protection = ReviveProtection { now }
        val rescued = UUID.randomUUID()
        fun damage(amount: Double) = DownedLogic.shouldInterceptLethalDamage(
            isSessionActive = true,
            isParticipant = true,
            gameMode = GameMode.SURVIVAL,
            isAlreadyDowned = false,
            isInvulnerable = protection.isProtected(rescued),
            currentHealth = 6.0,
            finalDamage = amount
        )

        protection.grant(rescued)
        repeat(80) {
            assertEquals(DamageInterceptDecision.CANCEL_INVULNERABLE, damage(1.0))
            assertEquals(DamageInterceptDecision.CANCEL_INVULNERABLE, damage(10.0))
            now++
        }
        assertEquals(DamageInterceptDecision.ALLOW_NORMAL, damage(1.0))
        assertEquals(DamageInterceptDecision.ENTER_DOWNED, damage(10.0))
    }

    @Test
    fun `離脱とセッション終了で保護が解除される`() {
        val protection = ReviveProtection { 1000L }
        val first = UUID.randomUUID()
        val second = UUID.randomUUID()
        protection.grant(first)
        protection.grant(second)
        protection.remove(first)
        assertFalse(protection.isProtected(first))
        protection.clear()
        assertFalse(protection.isProtected(second))
    }
}
