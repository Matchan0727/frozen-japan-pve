package jp.contest.winter.core

import jp.contest.winter.api.PlayerScalingConfig
import jp.contest.winter.api.PresetEntry
import jp.contest.winter.api.SeasonStage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

class StageProgressionLogicTest {

    private val defaultScaling = PlayerScalingConfig(
        minPlayers = 1,
        maxPlayers = 5,
        hearthHpPerExtraPlayer = 0.20,
        enemyHpPerExtraPlayer = 0.25,
        enemyCountPerExtraPlayer = 0.35,
        repairCostPerExtraPlayer = 0.15,
        sleepRatioRequired = 1.0
    )

    private val presetEntry = PresetEntry(
        shiwasuSeconds = 480,
        shogatsuSeconds = 600,
        raidGraceSeconds = 90,
        hearthMaxHp = 120.0,
        fuelDecayMultiplier = 1.0,
        coldSeverityMultiplier = 1.0
    )

    @Test
    fun `sleep completion requires all active players to sleep`() {
        val p1 = UUID.randomUUID()
        val p2 = UUID.randomUUID()
        val p3 = UUID.randomUUID()
        val participants = setOf(p1, p2, p3)

        val partialStatus = StageProgressionLogic.computeSleepStatus(
            participants = participants,
            onlineIds = participants,
            frozenIds = emptySet(),
            sleepingIds = setOf(p1, p2),
            scaling = defaultScaling
        )
        assertEquals(2, partialStatus.sleepingCount)
        assertEquals(3, partialStatus.requiredCount)
        assertFalse(StageProgressionLogic.isAllEligibleSleeping(SeasonStage.SHIWASU, partialStatus))

        val fullStatus = StageProgressionLogic.computeSleepStatus(
            participants = participants,
            onlineIds = participants,
            frozenIds = emptySet(),
            sleepingIds = setOf(p1, p2, p3),
            scaling = defaultScaling
        )
        assertEquals(3, fullStatus.sleepingCount)
        assertEquals(3, fullStatus.requiredCount)
        assertTrue(StageProgressionLogic.isAllEligibleSleeping(SeasonStage.SHIWASU, fullStatus))
    }

    @Test
    fun `frozen players are excluded from sleep denominator to prevent soft lock`() {
        val p1 = UUID.randomUUID()
        val p2 = UUID.randomUUID()
        val p3 = UUID.randomUUID()
        val frozenPlayer = UUID.randomUUID()
        val participants = setOf(p1, p2, p3, frozenPlayer)

        val status = StageProgressionLogic.computeSleepStatus(
            participants = participants,
            onlineIds = participants,
            frozenIds = setOf(frozenPlayer),
            sleepingIds = setOf(p1, p2, p3),
            scaling = defaultScaling
        )
        assertEquals(3, status.eligiblePlayers.size)
        assertEquals(3, status.sleepingCount)
        assertEquals(3, status.requiredCount)
        assertTrue(StageProgressionLogic.isAllEligibleSleeping(SeasonStage.SHOGATSU, status))
    }

    @Test
    fun `all players frozen does not accidentally skip stage`() {
        val p1 = UUID.randomUUID()
        val p2 = UUID.randomUUID()
        val participants = setOf(p1, p2)

        val status = StageProgressionLogic.computeSleepStatus(
            participants = participants,
            onlineIds = participants,
            frozenIds = participants,
            sleepingIds = emptySet(),
            scaling = defaultScaling
        )
        assertTrue(status.eligiblePlayers.isEmpty())
        assertFalse(StageProgressionLogic.isAllEligibleSleeping(SeasonStage.SHIWASU, status))
    }

    @Test
    fun `stage 3 setsubun has unlimited time and cannot be skipped by sleeping`() {
        assertNotNull(StageProgressionLogic.initialRemainingSeconds(SeasonStage.SHIWASU, presetEntry))
        assertNotNull(StageProgressionLogic.initialRemainingSeconds(SeasonStage.SHOGATSU, presetEntry))
        assertNull(StageProgressionLogic.initialRemainingSeconds(SeasonStage.SETSUBUN, presetEntry))
        assertNull(StageProgressionLogic.initialRemainingSeconds(SeasonStage.RISSHUN, presetEntry))

        val p1 = UUID.randomUUID()
        val status = StageProgressionLogic.computeSleepStatus(
            participants = setOf(p1),
            onlineIds = setOf(p1),
            frozenIds = emptySet(),
            sleepingIds = setOf(p1),
            scaling = defaultScaling
        )
        assertFalse(StageProgressionLogic.isAllEligibleSleeping(SeasonStage.SETSUBUN, status))
    }

    @Test
    fun `sleep prompt triggers once when remaining time crosses threshold`() {
        assertFalse(StageProgressionLogic.shouldNotifySleepPrompt(SeasonStage.SHIWASU, 45, 40, alreadySent = false))
        assertTrue(StageProgressionLogic.shouldNotifySleepPrompt(SeasonStage.SHIWASU, 40, 40, alreadySent = false))
        assertFalse(StageProgressionLogic.shouldNotifySleepPrompt(SeasonStage.SHIWASU, 35, 40, alreadySent = true))
        assertFalse(StageProgressionLogic.shouldNotifySleepPrompt(SeasonStage.SETSUBUN, null, 40, alreadySent = false))
    }

    @Test
    fun `findUnsleptParticipants returns only online players who are not sleeping`() {
        val slept = UUID.randomUUID()
        val awake = UUID.randomUUID()
        val unslept = StageProgressionLogic.findUnsleptParticipants(setOf(slept, awake), setOf(slept))
        assertEquals(setOf(awake), unslept)
    }
}
