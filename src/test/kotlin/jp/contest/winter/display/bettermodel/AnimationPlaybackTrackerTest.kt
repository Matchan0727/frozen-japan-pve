package jp.contest.winter.display.bettermodel

import jp.contest.winter.combat.CombatLogic
import jp.contest.winter.combat.MochiShooterType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AnimationPlaybackTrackerTest {

    @Test
    fun `prevents restarting identical loop animation unless forced`() {
        val tracker = AnimationPlaybackTracker()
        val key = "entity:bandit-1"

        val d1 = tracker.recordPlayAttempt(key, "walk", PlaybackLoopMode.LOOP)
        assertTrue(d1.shouldPlay)
        assertNull(d1.previousAnimationToStop)

        val d2 = tracker.recordPlayAttempt(key, "walk", PlaybackLoopMode.LOOP)
        assertFalse(d2.shouldPlay)

        val d3 = tracker.recordPlayAttempt(key, "walk", PlaybackLoopMode.LOOP, forceRestart = true)
        assertTrue(d3.shouldPlay)
        assertNull(d3.previousAnimationToStop)

        val d4 = tracker.recordPlayAttempt(key, "run", PlaybackLoopMode.LOOP)
        assertTrue(d4.shouldPlay)
        assertEquals("walk", d4.previousAnimationToStop)
        assertEquals("run", tracker.getActiveAnimation(key))
    }

    @Test
    fun `hold to loop to once to idle transition stops previous custom animation cleanly`() {
        val tracker = AnimationPlaybackTracker()
        val key = "entity:oni-1"

        // mouth_open_start (HOLD)
        val openStart = tracker.recordPlayAttempt(key, "mouth_open_start", PlaybackLoopMode.HOLD)
        assertTrue(openStart.shouldPlay)
        assertNull(openStart.previousAnimationToStop)

        // Duplicate HOLD ignored
        assertFalse(tracker.recordPlayAttempt(key, "mouth_open_start", PlaybackLoopMode.HOLD).shouldPlay)

        // mouth_open_loop (LOOP) stops mouth_open_start
        val openLoop = tracker.recordPlayAttempt(key, "mouth_open_loop", PlaybackLoopMode.LOOP)
        assertTrue(openLoop.shouldPlay)
        assertEquals("mouth_open_start", openLoop.previousAnimationToStop)

        // mouth_open_end (ONCE) stops mouth_open_loop
        val openEnd = tracker.recordPlayAttempt(key, "mouth_open_end", PlaybackLoopMode.ONCE)
        assertTrue(openEnd.shouldPlay)
        assertEquals("mouth_open_loop", openEnd.previousAnimationToStop)

        // When ONCE finishes, idle (LOOP) can play cleanly
        tracker.onOneShotFinished(key, "mouth_open_end")
        val backToIdle = tracker.recordPlayAttempt(key, "idle", PlaybackLoopMode.LOOP)
        assertTrue(backToIdle.shouldPlay)
        assertNull(backToIdle.previousAnimationToStop)
    }

    @Test
    fun `deduplicates missing animation warnings per model and name`() {
        val tracker = AnimationPlaybackTracker()
        assertTrue(tracker.shouldWarnMissing("yukioni", "no_such_anim"))
        assertFalse(tracker.shouldWarnMissing("yukioni", "no_such_anim"))
        assertTrue(tracker.shouldWarnMissing("winter_bandit", "no_such_anim"))
    }

    @Test
    fun `mouth bone crit detection validates distance, protruding boss mouth, and frontal direction`() {
        assertTrue(
            CombatLogic.isMouthStuffCritHitAtBone(
                isMouthOpen = true,
                shooterType = MochiShooterType.PLAYER,
                boneX = 0.0, boneY = 66.0, boneZ = -1.0,
                hitRadius = 0.85,
                impactX = 0.0, impactY = 66.1, impactZ = -1.2,
                entityLookX = 0.0, entityLookZ = -1.0,
                projectileVelX = 0.0, projectileVelY = 0.0, projectileVelZ = 1.0
            )
        )
        // Protruding Snow Oni mouth bone (z = -2.64) ahead of base mob hitbox impact (z = -1.02)
        assertTrue(
            CombatLogic.isMouthStuffCritHitAtBone(
                isMouthOpen = true,
                shooterType = MochiShooterType.PLAYER,
                boneX = 0.0, boneY = 67.0, boneZ = -2.64,
                hitRadius = 1.85,
                impactX = 0.0, impactY = 67.0, impactZ = -1.02,
                entityLookX = 0.0, entityLookZ = -1.0,
                projectileVelX = 0.0, projectileVelY = 0.0, projectileVelZ = 1.5
            )
        )
        // Too far from mouth bone
        assertFalse(
            CombatLogic.isMouthStuffCritHitAtBone(
                isMouthOpen = true,
                shooterType = MochiShooterType.PLAYER,
                boneX = 0.0, boneY = 66.0, boneZ = -1.0,
                hitRadius = 0.5,
                impactX = 0.0, impactY = 64.0, impactZ = -1.0,
                entityLookX = 0.0, entityLookZ = -1.0,
                projectileVelX = 0.0, projectileVelY = 0.0, projectileVelZ = 1.0
            )
        )
        // Hit from behind
        assertFalse(
            CombatLogic.isMouthStuffCritHitAtBone(
                isMouthOpen = true,
                shooterType = MochiShooterType.PLAYER,
                boneX = 0.0, boneY = 66.0, boneZ = -1.0,
                hitRadius = 0.5,
                impactX = 0.0, impactY = 66.0, impactZ = -1.0,
                entityLookX = 0.0, entityLookZ = -1.0,
                projectileVelX = 0.0, projectileVelY = 0.0, projectileVelZ = -1.0
            )
        )
    }
}
