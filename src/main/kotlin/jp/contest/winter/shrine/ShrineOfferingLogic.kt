package jp.contest.winter.shrine

import jp.contest.winter.api.GamePhase
import jp.contest.winter.api.SeasonStage
import jp.contest.winter.core.springDisplay

internal data class ShrineSlot(val index: Int, val item: ShrineItem, val amount: Int)

internal object ShrineOfferingLogic {
    /** 試合中と、立春のクリア後（ロビーへ戻るまで）は参加者が使える。ロビーは管理者の確認用。 */
    fun phaseAllows(phase: GamePhase, stage: SeasonStage, participant: Boolean, admin: Boolean): Boolean = when (phase) {
        GamePhase.ACTIVE -> participant
        GamePhase.CLEAR -> participant && springDisplay(phase, stage)
        GamePhase.LOBBY -> admin
        GamePhase.TRANSITIONING, GamePhase.FAILED -> false
    }

    /** 抽選が終わった時点で景品を渡せるか。 */
    fun grantsPrize(phase: GamePhase, stage: SeasonStage): Boolean =
        phase != GamePhase.FAILED && (phase != GamePhase.CLEAR || springDisplay(phase, stage))

    fun refusal(
        current: Boolean, eligible: Boolean, frozen: Boolean, downed: Boolean,
        distanceSquared: Double, busy: Boolean, coolingDown: Boolean
    ): String? = when {
        !current -> "賽銭箱が更新されました。もう一度開いてください。"
        !eligible -> "今は賽銭箱を使えません。"
        frozen -> "氷漬けの間はお供えできません。"
        downed -> "ダウン中はお供えできません。"
        distanceSquared !in 0.0..36.0 -> "賽銭箱から6ブロック以内に近づいてください。"
        busy -> "抽選中です。しばらくお待ちください。"
        coolingDown -> "続けてお供えするには少しお待ちください。"
        else -> null
    }

    fun held(slots: List<ShrineSlot>, item: ShrineItem): Int =
        slots.sumOf { if (it.item == item) it.amount else 0 }

    // 必要数が揃うまでは、どのスロットも変更しない。
    fun payment(slots: List<ShrineSlot>, offering: ShrineOffering): Map<Int, Int>? {
        val takes = mutableMapOf<Int, Int>()
        var remaining = offering.amount
        for (slot in slots) {
            if (slot.item != offering.item) continue
            val amount = minOf(remaining, slot.amount)
            takes[slot.index] = amount
            remaining -= amount
            if (remaining == 0) return takes
        }
        return null
    }
}
