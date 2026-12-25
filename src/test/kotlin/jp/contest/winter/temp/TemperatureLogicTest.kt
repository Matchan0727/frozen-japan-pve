package jp.contest.winter.temp

import jp.contest.winter.api.DangerLevel
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.PlayerScalingConfig
import jp.contest.winter.api.PresetEntry
import jp.contest.winter.api.PresetsConfig
import jp.contest.winter.api.SeasonStage
import jp.contest.winter.api.TimePreset
import jp.contest.winter.api.ZoneId
import org.bukkit.GameMode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TemperatureLogicTest {

    private val presets = PresetsConfig(
        defaultPreset = TimePreset.STANDARD,
        presets = mapOf(
            TimePreset.STANDARD to PresetEntry(480, 600, 90, 120.0, 1.0, 1.0)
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
    fun `location temperature combines stage, zone, hearth decay, and debug override`() {
        // 大囲炉裏中心 (距離0・HP満タン)
        val warmBase = TemperatureLogic.calculateLocationTemp(
            zone = ZoneId.BASE_TOWN,
            stage = SeasonStage.SHIWASU,
            distanceToHearth = 0.0,
            hearthHpRatio = 1.0,
            presets = presets,
            debugOverride = null
        )
        assertEquals(23.0, warmBase, 0.001)

        // 大囲炉裏から半分距離・HP半分
        val midHearth = TemperatureLogic.calculateLocationTemp(
            zone = ZoneId.BASE_TOWN,
            stage = SeasonStage.SHOGATSU,
            distanceToHearth = 7.0,
            hearthHpRatio = 0.5,
            presets = presets,
            debugOverride = null
        )
        assertEquals(-15.0 + 7.0, midHearth, 0.001)

        // 圏外の節分・裏山
        val freezingMountain = TemperatureLogic.calculateLocationTemp(
            zone = ZoneId.MOUNTAIN,
            stage = SeasonStage.SETSUBUN,
            distanceToHearth = 50.0,
            hearthHpRatio = 1.0,
            presets = presets,
            debugOverride = null
        )
        assertEquals(-34.0, freezingMountain, 0.001)

        // 立春は暖かい
        val spring = TemperatureLogic.calculateLocationTemp(
            zone = ZoneId.BASE_TOWN,
            stage = SeasonStage.RISSHUN,
            distanceToHearth = 30.0,
            hearthHpRatio = 0.0,
            presets = presets,
            debugOverride = null
        )
        assertEquals(12.0, spring, 0.001)

        // デバッグ上書きが最優先
        val overridden = TemperatureLogic.calculateLocationTemp(
            zone = ZoneId.MOUNTAIN,
            stage = SeasonStage.SETSUBUN,
            distanceToHearth = 0.0,
            hearthHpRatio = 1.0,
            presets = presets,
            debugOverride = -42.5
        )
        assertEquals(-42.5, overridden, 0.001)
    }

    @Test
    fun `cold resistance breakdown sums armor, food buff, offhand, huddle, and vehicle bonus`() {
        val armor = ColdItemValues.armorResistance(ItemId.WINTER_COAT_T2)
        val offhand = ColdItemValues.offhandResistance(ItemId.ROASTED_SWEET_POTATO)

        val breakdown = TemperatureLogic.calculateResistanceBreakdown(
            armorBonusC = armor,
            foodBuffBonusC = 7.5,
            foodBuffRemainingSeconds = 45,
            offhandBonusC = offhand,
            nearbyUnfrozenCount = 5, // 上限6.0にキャップされる
            vehicleBonusC = 9.0
        )

        assertEquals(5.0, breakdown.baseResistanceC, 0.001)
        assertEquals(16.0, breakdown.armorBonusC, 0.001)
        assertEquals(7.5, breakdown.foodBuffBonusC, 0.001)
        assertEquals(45, breakdown.foodBuffRemainingSeconds)
        assertEquals(5.0, breakdown.offhandBonusC, 0.001)
        assertEquals(6.0, breakdown.huddleBonusC, 0.001)
        assertEquals(9.0, breakdown.vehicleBonusC, 0.001)
        assertEquals(48.5, breakdown.totalResistanceC, 0.001)

        assertTrue(ColdItemValues.isHotSoupForInstantThaw(ItemId.TONJIRU))
        assertFalse(ColdItemValues.isHotSoupForInstantThaw(ItemId.FIREWOOD))
        assertTrue(ColdItemValues.isSneezeCureItem(ItemId.AMAZAKE))
    }

    @Test
    fun `body temperature delta drops in cold and recovers near hearth or in risshun`() {
        val coldDelta = TemperatureLogic.calculateBodyTempDelta(
            effectiveTempC = -10.0,
            stage = SeasonStage.SHOGATSU,
            coldSeverityMultiplier = 1.0,
            intervalSeconds = 0.5
        )
        assertTrue(coldDelta < 0.0)

        val warmDelta = TemperatureLogic.calculateBodyTempDelta(
            effectiveTempC = 10.0,
            stage = SeasonStage.SHIWASU,
            coldSeverityMultiplier = 1.0,
            intervalSeconds = 0.5
        )
        assertTrue(warmDelta > 0.0)

        val risshunDelta = TemperatureLogic.calculateBodyTempDelta(
            effectiveTempC = -5.0,
            stage = SeasonStage.RISSHUN,
            coldSeverityMultiplier = 1.0,
            intervalSeconds = 0.5
        )
        assertEquals(4.0, risshunDelta, 0.001)
    }

    @Test
    fun `danger level thresholds and rescue timers behave correctly`() {
        assertEquals(DangerLevel.SAFE, TemperatureLogic.computeDangerLevel(75.0, false))
        assertEquals(DangerLevel.CAUTION, TemperatureLogic.computeDangerLevel(45.0, false))
        assertEquals(DangerLevel.WARNING, TemperatureLogic.computeDangerLevel(25.0, false))
        assertEquals(DangerLevel.CRITICAL, TemperatureLogic.computeDangerLevel(10.0, false))
        assertEquals(DangerLevel.FROZEN, TemperatureLogic.computeDangerLevel(100.0, true))

        // ソロまたは全員氷漬けは短縮レスキュー
        assertEquals(TemperatureLogic.FAST_RESCUE_TICKS, TemperatureLogic.requiredRescueTicks(1, 1))
        assertEquals(TemperatureLogic.FAST_RESCUE_TICKS, TemperatureLogic.requiredRescueTicks(3, 3))
        assertEquals(TemperatureLogic.NORMAL_RESCUE_TICKS, TemperatureLogic.requiredRescueTicks(3, 1))
    }

    @Test
    fun `creative and spectator modes never lose body temperature even in extreme cold`() {
        assertTrue(TemperatureLogic.isColdExemptGameMode(GameMode.CREATIVE))
        assertTrue(TemperatureLogic.isColdExemptGameMode(GameMode.SPECTATOR))
        assertFalse(TemperatureLogic.isColdExemptGameMode(GameMode.SURVIVAL))

        // 極寒 -34℃ でも CREATIVE / SPECTATOR は低下0・安全値100維持
        val (creativeTemp, creativeDelta) = TemperatureLogic.stepBodyTemperatureForMode(
            currentBodyTemp = 18.0,
            gameMode = GameMode.CREATIVE,
            effectiveTempC = -34.0,
            stage = SeasonStage.SETSUBUN,
            coldSeverityMultiplier = 1.5,
            intervalSeconds = 0.5
        )
        assertEquals(100.0, creativeTemp, 0.001)
        assertEquals(0.0, creativeDelta, 0.001)

        val (spectatorTemp, spectatorDelta) = TemperatureLogic.stepBodyTemperatureForMode(
            currentBodyTemp = 50.0,
            gameMode = GameMode.SPECTATOR,
            effectiveTempC = -34.0,
            stage = SeasonStage.SETSUBUN,
            coldSeverityMultiplier = 1.5,
            intervalSeconds = 0.5
        )
        assertEquals(100.0, spectatorTemp, 0.001)
        assertEquals(0.0, spectatorDelta, 0.001)

        // SURVIVAL では正常に体温低下する
        val (survivalTemp, survivalDelta) = TemperatureLogic.stepBodyTemperatureForMode(
            currentBodyTemp = 50.0,
            gameMode = GameMode.SURVIVAL,
            effectiveTempC = -34.0,
            stage = SeasonStage.SETSUBUN,
            coldSeverityMultiplier = 1.0,
            intervalSeconds = 0.5
        )
        assertTrue(survivalTemp < 50.0)
        assertTrue(survivalDelta < 0.0)
    }
}
