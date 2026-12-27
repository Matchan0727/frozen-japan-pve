package jp.contest.winter.shrine

import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.GamePhase
import jp.contest.winter.api.SeasonStage
import jp.contest.winter.world.StageCoordinateMapper
import jp.contest.winter.world.StagePlacement
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ShrineSpringAccessTest {
    private fun allows(phase: GamePhase, stage: SeasonStage, participant: Boolean = true, admin: Boolean = false) =
        ShrineOfferingLogic.phaseAllows(phase, stage, participant, admin)

    @Test
    fun `立春のクリア後はロビーへ戻るまで参加者が賽銭箱を使え景品も受け取れる`() {
        assertTrue(allows(GamePhase.CLEAR, SeasonStage.RISSHUN))
        assertTrue(ShrineOfferingLogic.grantsPrize(GamePhase.CLEAR, SeasonStage.RISSHUN))
        assertFalse(allows(GamePhase.CLEAR, SeasonStage.RISSHUN, participant = false, admin = true))
        assertFalse(allows(GamePhase.LOBBY, SeasonStage.SHIWASU))
    }

    @Test
    fun `試合中の利用は変わらず遷移中と敗北後は使えない`() {
        for (stage in SeasonStage.entries) {
            assertTrue(allows(GamePhase.ACTIVE, stage))
            assertFalse(allows(GamePhase.TRANSITIONING, stage))
            assertFalse(allows(GamePhase.FAILED, stage))
            assertFalse(ShrineOfferingLogic.grantsPrize(GamePhase.FAILED, stage))
            assertTrue(ShrineOfferingLogic.grantsPrize(GamePhase.TRANSITIONING, stage))
        }
        assertFalse(allows(GamePhase.CLEAR, SeasonStage.SETSUBUN))
        assertFalse(ShrineOfferingLogic.grantsPrize(GamePhase.CLEAR, SeasonStage.SETSUBUN))
        assertTrue(allows(GamePhase.LOBBY, SeasonStage.SHIWASU, participant = false, admin = true))
    }

    @Test
    fun `賽銭箱の座標は立春の配置へ平行移動し向きを保つ`() {
        val placements = SeasonStage.entries.associateWith { StagePlacement("winter", it.ordinal * 1000, it.ordinal * 2, -500) }
        val box = AnchorPoint(12.5, 66.0, -8.5, 90f, 0f)
        assertEquals(
            AnchorPoint(3012.5, 72.0, -508.5, 90f, 0f),
            StageCoordinateMapper(placements) { null }.toStagePoint(box, SeasonStage.RISSHUN)
        )
    }
}
