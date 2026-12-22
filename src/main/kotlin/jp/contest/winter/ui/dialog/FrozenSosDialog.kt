package jp.contest.winter.ui.dialog

import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.body.DialogBody
import io.papermc.paper.registry.data.dialog.type.DialogType
import jp.contest.winter.api.TemperatureService
import jp.contest.winter.temp.TemperatureLogic
import jp.contest.winter.ui.hud.UiGlyphs
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.entity.Player
import kotlin.math.roundToInt

/**
 * 氷漬けダウン中 SOS メニュー Dialog（解凍度・味方距離・文言切替・町内会レスキュー）。
 */
object FrozenSosDialog {
    private val mm = MiniMessage.miniMessage()

    fun create(
        player: Player,
        temperature: TemperatureService,
        onReopen: (Player) -> Unit
    ): Dialog {
        val snap = temperature.getFrozenSnapshot(player)
        val pct = (snap.thawProgress * 100.0).roundToInt().coerceIn(0, 100)
        val nearestText = snap.nearestAllyDistance?.let { "${"%.1f".format(it)}m" } ?: "周囲に味方なし"
        val currentPhrase = TemperatureLogic.SOS_MESSAGES[
            snap.sosMessageIndex.coerceIn(0, TemperatureLogic.SOS_MESSAGES.lastIndex)
        ]

        val header = Component.empty()
            .append(UiGlyphs.glyph(UiGlyphs.ICON_WARNING))
            .append(mm.deserialize(" <aqua><bold>【SOS】氷漬けダウン中</bold></aqua>"))

        val body = Component.empty()
            .append(mm.deserialize("<gray>解凍進行度:</gray> <yellow><bold>${pct}%</bold></yellow> "))
            .append(UiGlyphs.barTemp(snap.thawProgress))
            .append(
                mm.deserialize(
                    "\n<gray>最寄りの味方:</gray> <white>$nearestText</white>\n" +
                        "<gray>現在のSOS吹き出し:</gray> <aqua>「$currentPhrase」</aqua>\n" +
                        "<gray>自動レスキューまで:</gray> <white>${snap.townRescueCooldownSeconds}秒</white>"
                )
            )

        val buttons = mutableListOf<ActionButton>()
        TemperatureLogic.SOS_MESSAGES.forEachIndexed { idx, phrase ->
            val selected = snap.sosMessageIndex == idx
            val prefix = if (selected) "<green>✔ </green>" else ""
            buttons.add(
                ActionButton.builder(mm.deserialize("${prefix}「$phrase」"))
                    .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
                    .action(
                        DialogAction.customClick(
                            { _, audience ->
                                val p = audience as? Player ?: return@customClick
                                if (!temperature.isFrozen(p.uniqueId)) {
                                    p.sendMessage(mm.deserialize("<green>すでに解凍されています。</green>"))
                                    return@customClick
                                }
                                temperature.setSosMessageIndex(p.uniqueId, idx)
                                p.sendMessage(mm.deserialize("<aqua>[SOS]</aqua> 吹き出しを「$phrase」に変更しました。"))
                                onReopen(p)
                            },
                            DialogLayout.freshOptions()
                        )
                    )
                    .build()
            )
        }

        buttons.add(
            ActionButton.builder(mm.deserialize("<yellow><bold>町内会レスキュー要請</bold></yellow>"))
                .tooltip(mm.deserialize("<gray>大囲炉裏前へ救助されます（くしゃみデバフ付き）</gray>"))
                .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
                .action(
                    DialogAction.customClick(
                        { _, audience ->
                            val p = audience as? Player ?: return@customClick
                            if (!temperature.isFrozen(p.uniqueId)) {
                                p.sendMessage(mm.deserialize("<green>すでに解凍されています。</green>"))
                                return@customClick
                            }
                            temperature.requestTownAssociationRescue(p)
                        },
                        DialogLayout.freshOptions()
                    )
                )
                .build()
        )

        val closeBtn = ActionButton.builder(mm.deserialize("<gray>閉じる</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_SMALL)
            .build()

        return Dialog.create { builder ->
            builder.empty()
                .base(
                    DialogBase.builder(header)
                        .canCloseWithEscape(true)
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(listOf(DialogBody.plainMessage(body)))
                        .build()
                )
                .type(
                    DialogType.multiAction(buttons)
                        .exitAction(closeBtn)
                        .columns(DialogLayout.COLUMNS_TWO)
                        .build()
                )
        }
    }
}
