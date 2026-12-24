package jp.contest.winter.ui.dialog

import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.body.DialogBody
import io.papermc.paper.registry.data.dialog.type.DialogType
import jp.contest.winter.temp.TemperatureServiceImpl
import jp.contest.winter.ui.hud.UiGlyphs
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.entity.Player
import kotlin.math.roundToInt

/**
 * 耐寒診断 Dialog（外気温 vs 防寒内訳・ゲージ・不足温度と推奨アクション）。
 */
object ColdDiagnosisDialog {
    private val mm = MiniMessage.miniMessage()

    fun create(
        player: Player,
        temperature: TemperatureServiceImpl,
        onBackToBase: (Player) -> Unit,
        onOpenRecipe: (Player) -> Unit
    ): Dialog {
        val snap = temperature.diagnose(player)
        val breakdown = temperature.getPlayerResistance(player)
        val tempRatio = (snap.bodyTemp / 100.0).coerceIn(0.0, 1.0)
        val deficit = snap.deficitC.roundToInt()

        val warningLine = if (deficit > 0) {
            val advice = when {
                deficit >= 14 -> "極上鍋 または 防寒着 T2 を急いで用意しよう！"
                deficit >= 8 -> "豚汁・おでん または 防寒着 T1/T2 を用意しよう！"
                else -> "焼き芋のオフハンド所持や大囲炉裏の近くへ戻ろう！"
            }
            "<red><bold>⚠ あと -${deficit}℃ 不足！</bold></red>\n<yellow>推奨: $advice</yellow>"
        } else {
            "<green><bold>✔ 現在の環境に対して十分な耐寒力があります！</bold></green>"
        }

        val header = Component.empty()
            .append(UiGlyphs.glyph(UiGlyphs.ICON_THERMOMETER))
            .append(mm.deserialize(" <aqua><bold>【耐寒診断ボード】</bold></aqua>"))

        val body = Component.empty()
            .append(mm.deserialize("<gray>体温:</gray> <white><bold>${snap.bodyTemp.roundToInt()}%</bold></white> "))
            .append(UiGlyphs.barTemp(tempRatio))
            .append(
                mm.deserialize(
                    "\n\n<gray>外気温（素）:</gray> <aqua>${snap.ambientTempC.roundToInt()}℃</aqua>\n" +
                        "<gray>大囲炉裏の暖かさ:</gray> <gold>+${snap.hearthProximityBonusC.roundToInt()}℃</gold>\n" +
                        "<gray>基礎耐寒:</gray> <white>+${breakdown.baseResistanceC.roundToInt()}℃</white> / " +
                        "<gray>防寒装備:</gray> <aqua>+${breakdown.armorBonusC.roundToInt()}℃</aqua>\n" +
                        "<gray>料理バフ:</gray> <yellow>+${breakdown.foodBuffBonusC.roundToInt()}℃</yellow> " +
                        "<gray>(残${breakdown.foodBuffRemainingSeconds}秒)</gray> / " +
                        "<gray>オフハンド:</gray> <gold>+${breakdown.offhandBonusC.roundToInt()}℃</gold>\n" +
                        "<gray>おしくらまんじゅう:</gray> <light_purple>+${breakdown.huddleBonusC.roundToInt()}℃</light_purple>\n" +
                        "<gray>車内防寒（軽トラ乗車）:</gray> <aqua>+${breakdown.vehicleBonusC.roundToInt()}℃</aqua>\n" +
                        "<white>――――――――――――――</white>\n" +
                        "<gray>実効体感温度:</gray> <white><bold>${snap.effectiveTempC.roundToInt()}℃</bold></white>\n\n" +
                        warningLine
                )
            )

        val recipeBtn = ActionButton.builder(mm.deserialize("<yellow>レシピ＆クラフト</yellow>"))
            .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
            .action(
                DialogAction.customClick(
                    { _, audience ->
                        val p = audience as? Player ?: return@customClick
                        onOpenRecipe(p)
                    },
                    DialogLayout.freshOptions()
                )
            )
            .build()

        val backBtn = ActionButton.builder(mm.deserialize("<gray>拠点管理盤へ</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
            .action(
                DialogAction.customClick(
                    { _, audience ->
                        val p = audience as? Player ?: return@customClick
                        onBackToBase(p)
                    },
                    DialogLayout.freshOptions()
                )
            )
            .build()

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
                    DialogType.multiAction(listOf(recipeBtn, backBtn))
                        .exitAction(closeBtn)
                        .columns(DialogLayout.COLUMNS_TWO)
                        .build()
                )
        }
    }
}
