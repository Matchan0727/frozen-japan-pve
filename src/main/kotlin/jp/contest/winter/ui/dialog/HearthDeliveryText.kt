package jp.contest.winter.ui.dialog

import jp.contest.winter.world.BaseDefenseServiceImpl
import jp.contest.winter.world.BinchotanDelivery
import jp.contest.winter.world.HearthHealStatus
import kotlin.math.roundToInt

/** 大囲炉裏への納品で、回復量と残りの回復枠を伝える文章。 */
internal object HearthDeliveryText {
    fun healed(amount: Double, defense: BaseDefenseServiceImpl): String {
        if (amount <= 0.0) return ""
        return "　HP +${amount.roundToInt()}（${allowance(defense.deliveryHealStatus())}）"
    }

    fun binchotan(delivery: BinchotanDelivery, defense: BaseDefenseServiceImpl): String = buildString {
        append("備長炭を納品")
        if (delivery.firewood > 0) append("（薪 +${delivery.firewood}）")
        append(healed(delivery.healed, defense))
        delivery.newLevel?.let { append(" 大囲炉裏 Lv.$it に強化！") }
    }

    /** 損傷しているのに回復枠がないときだけ、再開までの秒数を返す。 */
    fun limited(defense: BaseDefenseServiceImpl): String? {
        if (defense.hearthHp >= defense.hearthMaxHp) return null
        val status = defense.deliveryHealStatus()
        return if (status.limited) HearthHealStatus.limitedMessage(status.retryAfterSeconds) else null
    }

    private fun allowance(status: HearthHealStatus): String =
        if (status.limited) "回復枠は あと${status.retryAfterSeconds}秒 で再開" else "残り回復枠 ${status.remaining.roundToInt()}"
}
