package jp.contest.winter.ui.dialog

import jp.contest.winter.ui.engine.CanvasDialogBuilder
import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.type.DialogType
import jp.contest.winter.temp.TemperatureServiceImpl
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

        val townImmune = temperature.isTownWideColdImmunityActive(player.location)
        val advice = when {
            townImmune -> "大囲炉裏（町全域・完全防寒中）"
            deficit >= 14 -> "極上鍋か防寒着 T2 を用意"
            deficit >= 8 -> "豚汁・おでんか防寒着を用意"
            deficit > 0 -> "焼き芋を左手に持つか囲炉裏へ"
            else -> "耐寒力は十分です"
        }
        val header = Component.text("耐寒診断")
        val cave = temperature.caveClimateAt(player.location)
        val warmer = temperature.handWarmerSeconds(player.uniqueId)
        val locationAndWarmer = listOfNotNull(
            cave?.let { "洞窟・${it.layer.displayName}" },
            "カイロ +${breakdown.handWarmerBonusC.roundToInt()}℃ 残${warmer}秒".takeIf { warmer > 0 }
        ).joinToString("　")
        val extra = if (locationAndWarmer.isBlank()) emptyArray() else arrayOf(locationAndWarmer)
        val body = CanvasDialogBuilder.banner("防寒診断　・　耐寒の内訳",
            "体温 ${snap.bodyTemp.roundToInt()}%　実効 ${snap.effectiveTempC.roundToInt()}℃",
            "外気 ${snap.ambientTempC.roundToInt()}℃　囲炉裏熱源 +${snap.hearthProximityBonusC.roundToInt()}℃",
            "基礎 +${breakdown.baseResistanceC.roundToInt()}℃　装備 +${breakdown.armorBonusC.roundToInt()}℃　車内 +${breakdown.vehicleBonusC.roundToInt()}℃",
            "料理 +${breakdown.foodBuffBonusC.roundToInt()}℃ 残${breakdown.foodBuffRemainingSeconds}秒　左手 +${breakdown.offhandBonusC.roundToInt()}℃",
            "おしくら +${breakdown.huddleBonusC.roundToInt()}℃　御神火 +${breakdown.blessingBonusC.roundToInt()}℃",
            *extra,
            (if (!townImmune && deficit > 0) "不足 $deficit℃　" else "") + advice,
            gauge = "heat_${(tempRatio * 20).roundToInt()}"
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
                        .body(listOf(body))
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
