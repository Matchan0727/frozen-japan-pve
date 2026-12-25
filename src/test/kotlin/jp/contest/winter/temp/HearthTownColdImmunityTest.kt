package jp.contest.winter.temp

import jp.contest.winter.api.PlayerScalingConfig
import jp.contest.winter.api.PresetEntry
import jp.contest.winter.api.PresetsConfig
import jp.contest.winter.api.SeasonStage
import jp.contest.winter.api.TimePreset
import jp.contest.winter.api.ZoneId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HearthTownColdImmunityTest {

    private val presets = PresetsConfig(
        defaultPreset = TimePreset.STANDARD,
        presets = mapOf(
            TimePreset.STANDARD to PresetEntry(480, 600, 90, 1000.0, 1.0, 1.0)
        ),
        stageBaseTemperatures = mapOf(
            SeasonStage.SHIWASU to -5.0,
            SeasonStage.SHOGATSU to -15.0,
            SeasonStage.SETSUBUN to -28.0,
            SeasonStage.RISSHUN to 12.0
        ),
        zoneTemperatureOffsets = mapOf(
            ZoneId.MOUNTAIN to -6.0,
            ZoneId.BASE_TOWN to 0.0,
            ZoneId.BRIDGE_RIVER to -4.0,
            ZoneId.CITY to -2.0
        ),
        playerScaling = PlayerScalingConfig(1, 5, 0.2, 0.25, 0.35, 0.15, 1.0)
    )

    @Test
    fun `lv4 town-wide cold immunity guarantees minimum temp and zero body temp drop even far inside BASE_TOWN`() {
        val farAmbient = TemperatureLogic.calculateAmbientWithoutHearth(ZoneId.BASE_TOWN, SeasonStage.SETSUBUN, presets)
        val hearthBonusFar = TemperatureLogic.calculateHearthHeatBonus(
            distanceToHearth = 40.0,
            hearthHpRatio = 1.0,
            extraRadius = 10.0,
            heatRadiusResistBonus = 6.0
        )
        assertEquals(0.0, hearthBonusFar, 1.0e-6)

        val effectiveInTown = TemperatureLogic.calculateEffectiveTempWithHearth(
            zone = ZoneId.BASE_TOWN,
            ambientWithHearthC = farAmbient + hearthBonusFar,
            totalResistanceC = TemperatureLogic.BASE_RESISTANCE_C,
            hearthAlive = true,
            townWideResistBonus = 6.0,
            townWideColdImmunity = true,
            townWideMinEffectiveTemp = 15.0
        )
        assertTrue(effectiveInTown >= 15.0, "BASE_TOWN Lv.4 must guarantee >= 15.0C, got $effectiveInTown")

        val deltaInTown = TemperatureLogic.calculateBodyTempDelta(
            effectiveTempC = effectiveInTown,
            stage = SeasonStage.SETSUBUN,
            coldSeverityMultiplier = 1.5,
            intervalSeconds = 0.5,
            townWideImmunityActive = true
        )
        assertTrue(deltaInTown >= 0.0, "Body temperature must never drop in BASE_TOWN under Lv.4 immunity")
    }

    @Test
    fun `outside BASE_TOWN stays cold even at lv4 with town-wide immunity enabled`() {
        for (outsideZone in listOf(ZoneId.CITY, ZoneId.BRIDGE_RIVER, ZoneId.MOUNTAIN)) {
            val ambient = TemperatureLogic.calculateAmbientWithoutHearth(outsideZone, SeasonStage.SETSUBUN, presets)
            val effective = TemperatureLogic.calculateEffectiveTempWithHearth(
                zone = outsideZone,
                ambientWithHearthC = ambient,
                totalResistanceC = TemperatureLogic.BASE_RESISTANCE_C,
                hearthAlive = true,
                townWideResistBonus = 6.0,
                townWideColdImmunity = true,
                townWideMinEffectiveTemp = 15.0
            )
            assertTrue(effective < 0.0, "$outsideZone should stay freezing at night, got $effective")

            val delta = TemperatureLogic.calculateBodyTempDelta(
                effectiveTempC = effective,
                stage = SeasonStage.SETSUBUN,
                coldSeverityMultiplier = 1.0,
                intervalSeconds = 0.5,
                townWideImmunityActive = false
            )
            assertTrue(delta < 0.0, "$outsideZone should drop body temperature")
        }
    }

    @Test
    fun `lv2 and lv3 stack radius resist bonus and town-wide resist bonus`() {
        val baseNear = TemperatureLogic.calculateHearthHeatBonus(5.0, 1.0, extraRadius = 0.0, heatRadiusResistBonus = 0.0)
        val lv3Near = TemperatureLogic.calculateHearthHeatBonus(5.0, 1.0, extraRadius = 6.0, heatRadiusResistBonus = 4.0)
        assertTrue(lv3Near > baseNear + 4.0)

        val effectiveInTownLv3 = TemperatureLogic.calculateEffectiveTempWithHearth(
            zone = ZoneId.BASE_TOWN,
            ambientWithHearthC = -15.0,
            totalResistanceC = 5.0,
            hearthAlive = true,
            townWideResistBonus = 4.0,
            townWideColdImmunity = false,
            townWideMinEffectiveTemp = 15.0
        )
        assertEquals(-6.0, effectiveInTownLv3, 1.0e-6)
    }
}
