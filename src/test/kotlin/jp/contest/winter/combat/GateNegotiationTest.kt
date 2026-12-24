package jp.contest.winter.combat

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class GateNegotiationTest {
    private val openedAt = GateNegotiation.START_DELAY

    private fun openGate(): GateNegotiation = GateNegotiation(enabled = true).apply {
        syncSession("session-1")
        enterShogatsu(0)
        assertNull(advance(openedAt - 1))
        assertFalse(allowsWave(openedAt - 1))
        assertEquals(GateStatus.OPEN, advance(openedAt))
    }

    @Test
    fun disabledInShogatsuAllowsNormalRaidWithoutAnEvent() {
        val gate = GateNegotiation(enabled = false)
        gate.enterShogatsu(0)

        assertEquals(GateStatus.SKIPPED, gate.status)
        assertTrue(gate.allowsWave(30))
        assertNull(gate.advance(openedAt))
        assertNull(gate.openRound)
        assertFalse(gate.bonusBandits)
        assertFalse(gate.firstWaveAmbush)
    }

    @Test
    fun disablingAnOpenGateReleasesNormalRaidAndRejectsOldDialogs() {
        val gate = openGate()
        val round = requireNotNull(gate.openRound)
        assertTrue(gate.setEnabled(false))
        assertEquals(GateStatus.CANCELLED, gate.status)
        assertTrue(gate.allowsWave(openedAt))
        assertEquals(GateSelection.CLOSED, gate.select(round, GateChoice.OFFER_FOOD, openedAt) {
            error("中止済みの交渉でアイテムを消費しました")
        })
        gate.setEnabled(true)
        gate.enterShogatsu(openedAt)
        assertNull(gate.advance(openedAt + openedAt))
    }

    @Test
    fun onlyOneConcurrentSelectionConsumesAndAppliesTheOutcome() {
        val gate = openGate()
        val round = requireNotNull(gate.openRound)
        val workers = Executors.newFixedThreadPool(2)
        val ready = CountDownLatch(2)
        val start = CountDownLatch(1)
        val consumptions = AtomicInteger()
        try {
            val attempts = List(2) {
                workers.submit<GateSelection> {
                    ready.countDown()
                    check(start.await(5, TimeUnit.SECONDS))
                    gate.select(round, GateChoice.OFFER_FOOD, openedAt) {
                        consumptions.incrementAndGet()
                        true
                    }
                }
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS))
            start.countDown()
            assertEquals(
                setOf(GateSelection.ACCEPTED, GateSelection.CLOSED),
                attempts.map { it.get(5, TimeUnit.SECONDS) }.toSet()
            )
            assertEquals(1, consumptions.get())
            assertEquals(GateChoice.OFFER_FOOD, gate.choice)
        } finally {
            workers.shutdownNow()
        }
    }

    @Test
    fun missingItemsLeaveTheRoundOpenForAnotherPlayer() {
        val gate = openGate()
        val round = requireNotNull(gate.openRound)
        for (choice in listOf(GateChoice.OFFER_FOOD, GateChoice.THROW_MOCHI)) {
            assertEquals(GateSelection.MISSING_ITEMS, gate.select(round, choice, openedAt) { false })
        }
        assertEquals(round, gate.openRound)
        assertFalse(gate.allowsWave(openedAt))
        assertNull(gate.choice)
        assertEquals(GateSelection.ACCEPTED, gate.select(round, GateChoice.INTIMIDATE, openedAt) {
            error("威嚇にはアイテムが不要です")
        })
    }

    @Test
    fun timeoutReleasesRaidWithoutApplyingAnyEffect() {
        val gate = openGate()
        val round = requireNotNull(gate.openRound)
        val deadline = openedAt + GateNegotiation.TIME_LIMIT
        assertNull(gate.advance(deadline - 1))
        assertFalse(gate.allowsWave(deadline - 1))
        assertEquals(GateSelection.CLOSED, gate.select(round, GateChoice.INTIMIDATE, deadline) { true })
        assertEquals(GateStatus.TIMED_OUT, gate.advance(deadline))
        assertTrue(gate.allowsWave(deadline))
        assertFalse(gate.weakFenceAttacks(deadline))
        assertFalse(gate.bonusBandits)
        assertFalse(gate.firstWaveAmbush)
    }

    @Test
    fun foodDelaysFirstRaidAndWeakensFenceAttacksForOneMinute() {
        val gate = openGate()
        val raidAt = openedAt + 35 * 20
        assertEquals(GateSelection.ACCEPTED, gate.select(requireNotNull(gate.openRound), GateChoice.OFFER_FOOD, openedAt) { true })
        assertFalse(gate.allowsWave(raidAt - 1))
        assertTrue(gate.allowsWave(raidAt))
        assertTrue(gate.weakFenceAttacks(raidAt + 60 * 20 - 1))
        assertFalse(gate.weakFenceAttacks(raidAt + 60 * 20))
        assertFalse(gate.bonusBandits)
        assertFalse(gate.firstWaveAmbush)
    }

    @Test
    fun intimidationReleasesRaidAndEnablesBanditBonusUntilStageExit() {
        val gate = openGate()
        assertEquals(GateSelection.ACCEPTED, gate.select(requireNotNull(gate.openRound), GateChoice.INTIMIDATE, openedAt) { true })
        assertTrue(gate.allowsWave(openedAt))
        assertTrue(gate.bonusBandits)
        assertFalse(gate.weakFenceAttacks(openedAt))
        assertFalse(gate.firstWaveAmbush)
        gate.leaveStage()
        assertFalse(gate.bonusBandits)
    }

    @Test
    fun mochiEffectAppliesToTheFirstSuccessfulWaveOnly() {
        val gate = openGate()
        assertEquals(GateSelection.ACCEPTED, gate.select(requireNotNull(gate.openRound), GateChoice.THROW_MOCHI, openedAt) { true })
        assertTrue(gate.allowsWave(openedAt))
        assertTrue(gate.firstWaveAmbush)
        assertFalse(gate.bonusBandits)
        assertFalse(gate.weakFenceAttacks(openedAt))
        gate.markFirstWaveSpawned()
        assertFalse(gate.firstWaveAmbush)
    }

    @Test
    fun stageExitAndResetCannotReuseAnOldRound() {
        val gate = openGate()
        val oldRound = requireNotNull(gate.openRound)
        gate.leaveStage()
        gate.enterShogatsu(0)
        assertNull(gate.advance(openedAt))
        assertTrue(gate.allowsWave(openedAt))

        gate.reset()
        gate.enterShogatsu(0)
        assertEquals(GateStatus.OPEN, gate.advance(openedAt))
        assertNotNull(gate.openRound)
        assertEquals(GateSelection.CLOSED, gate.select(oldRound, GateChoice.INTIMIDATE, openedAt) { true })
        gate.syncSession("session-2")
        assertEquals(GateStatus.NOT_STARTED, gate.status)
        assertNull(gate.openRound)
    }
}
