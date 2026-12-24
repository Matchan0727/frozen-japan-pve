package jp.contest.winter.ui.dialog

import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.body.DialogBody
import io.papermc.paper.registry.data.dialog.type.DialogType
import jp.contest.winter.api.ItemId
import jp.contest.winter.combat.GateChoice
import jp.contest.winter.skill.SkillServiceImpl
import jp.contest.winter.ui.hud.UiGlyphs
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.entity.Player

internal object GateNegotiationDialog {
    private val mm = MiniMessage.miniMessage()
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

    fun create(
        player: Player,
        skill: SkillServiceImpl,
        preview: Boolean,
        onSelect: (Player, GateChoice) -> Unit
    ): Dialog {
        val header = UiGlyphs.glyph(UiGlyphs.ICON_MOCHI)
            .append(mm.deserialize(" <gold><bold>【正月】門前交渉</bold></gold>"))
        val description = if (preview) {
            "<yellow>デバッグ表示。選択しても襲撃や所持品に影響しません。</yellow>"
        } else {
            "<aqua>吹雪の中、野盗の頭目が門前に姿を現した。</aqua>\n" +
                "<gray>制限時間は出現から25秒。仲間の最初の選択で決着します。</gray>"
        }
        val body = mutableListOf<DialogBody>(DialogBody.plainMessage(mm.deserialize(description)))
        val buttons = options.map { option ->
            val available = cost(player, skill, option.choice) != null
            body += DialogBody.plainMessage(mm.deserialize(
                "<gold>${option.title}</gold>\n<white>${option.cost}</white>" +
                    (if (available) "" else " <red>（不足）</red>") + "\n<gray>${option.effect}</gray>"
            ))
            val button = ActionButton.builder(mm.deserialize(
                if (available) "<yellow>${option.title}</yellow>" else "<gray>${option.title}（不足）</gray>"
            )).width(280)
            if (available) {
                button.action(DialogAction.customClick(
                    { _, audience -> (audience as? Player)?.let { onSelect(it, option.choice) } },
                    DialogLayout.freshOptions()
                ))
            }
            button.build()
        }
        val close = ActionButton.builder(mm.deserialize("<gray>閉じる</gray>")).width(DialogLayout.BUTTON_WIDTH_SMALL).build()
        return Dialog.create { builder ->
            builder.empty()
                .base(DialogBase.builder(header)
                    .canCloseWithEscape(true)
                    .pause(false)
                    .afterAction(DialogBase.DialogAfterAction.CLOSE)
                    .body(body)
                    .build())
                .type(DialogType.multiAction(buttons).exitAction(close).columns(1).build())
        }
    }
}
