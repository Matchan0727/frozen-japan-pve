package jp.contest.winter.ui.dialog

import jp.contest.winter.ui.engine.Overlay
import jp.contest.winter.ui.engine.UiClickRouter
import org.bukkit.entity.Player
import jp.contest.winter.api.ItemId
import jp.contest.winter.combat.GateChoice
import jp.contest.winter.skill.SkillServiceImpl

internal object GateNegotiationDialog {
    private val dishes = listOf(ItemId.TONJIRU, ItemId.ODEN, ItemId.ROASTED_SWEET_POTATO, ItemId.AMAZAKE)

    private data class Option(val choice: GateChoice, val title: String, val cost: String, val effect: String)

    private val options = listOf(
        Option(GateChoice.OFFER_FOOD, "温かい汁物を差し出す（懐柔）", "料理×1（豚汁・おでん・焼き芋・甘酒のいずれか）",
            "襲撃を35秒遅らせ、襲撃開始から60秒間、野盗が柵を壊すのに必要な攻撃回数が2倍。"),
        Option(GateChoice.INTIMIDATE, "堂々と門前で威嚇する（正面突破）", "消費なし",
            "襲撃が始まり、各ウェーブに野盗が1体増加。正月の野盗からスクラップと薪をより多く入手。"),
        Option(GateChoice.THROW_MOCHI, "つきたて餅をぶん投げて挑発する（先制奇襲）", "つきたて餅・焼き餅を合計3個",
            "最初の一団は短時間スロウになり、口を開けた状態で出現。")
    )

    private fun cost(player: Player, skill: SkillServiceImpl, choice: GateChoice): Map<ItemId, Int>? = when (choice) {
        GateChoice.OFFER_FOOD -> dishes.firstOrNull { skill.countItem(player, it) >= 1 }?.let { mapOf(it to 1) }
        GateChoice.INTIMIDATE -> emptyMap()
        GateChoice.THROW_MOCHI -> {
            val fresh = skill.countItem(player, ItemId.FRESH_MOCHI).coerceAtMost(3)
            val roasted = 3 - fresh
            if (skill.countItem(player, ItemId.ROASTED_MOCHI) < roasted) {
                null
            } else {
                mapOf(ItemId.FRESH_MOCHI to fresh, ItemId.ROASTED_MOCHI to roasted).filterValues { it > 0 }
            }
        }
    }

    fun consume(player: Player, skill: SkillServiceImpl, choice: GateChoice): Boolean {
        val required = cost(player, skill, choice) ?: return false
        return required.all { (item, amount) -> skill.consumeItem(player, item, amount) }
    }

    fun show(
        router: UiClickRouter, player: Player, skill: SkillServiceImpl, preview: Boolean,
        onSelect: (Player, GateChoice) -> Unit
    ) {
        val choices = listOf("food", "threat", "throw").zip(options).toMap()
        val fields = options.mapIndexed { index, option ->
            Overlay(7, 151 + index * 52, if (cost(player, skill, option.choice) == null) "不足" else "可能")
        }
        val tips = choices.mapValues { (_, o) -> "${o.title}\n${o.cost}\n${o.effect}" }
        router.show(player, "negotiate", if (preview) "門前交渉・体験表示" else "正月の襲撃", fields, tips) { actor, action ->
            onSelect(actor, choices.getValue(action).choice)
        }
    }
}
