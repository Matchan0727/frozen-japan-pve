package jp.contest.winter.ui.dialog

import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.body.DialogBody
import io.papermc.paper.registry.data.dialog.type.DialogType
import jp.contest.winter.api.GamePhase
import jp.contest.winter.api.SessionService
import jp.contest.winter.api.TimePreset
import jp.contest.winter.setup.SetupValidationReport
import jp.contest.winter.ui.hud.UiGlyphs
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Bukkit
import org.bukkit.entity.Player

/**
 * ロビー設定 Dialog（時間プリセット選択・参加人数・ゲーム開始）。
 */
object LobbyDialog {
    private val mm = MiniMessage.miniMessage()

    fun create(
        session: SessionService,
        validateBeforeStart: () -> SetupValidationReport,
        onOpenCustom: (Player) -> Unit,
        onReopen: (Player) -> Unit
    ): Dialog {
        val currentPreset = session.selectedPreset
        val entry = session.activePresetEntry
        val onlineCount = Bukkit.getOnlinePlayers().size

        val header = Component.empty()
            .append(UiGlyphs.glyph(UiGlyphs.ICON_FLAME))
            .append(mm.deserialize(" <gold><bold>【極寒ニッポン防衛記】出撃ロビー</bold></gold>"))

        val infoText = mm.deserialize(
            "<gray>現在のプリセット:</gray> <yellow><bold>${currentPreset.displayName}</bold></yellow>\n" +
                "<gray>第1節（師走）:</gray> <white>${entry.shiwasuSeconds / 60}分${entry.shiwasuSeconds % 60}秒</white> / " +
                "<gray>第2節（正月）:</gray> <white>${entry.shogatsuSeconds / 60}分${entry.shogatsuSeconds % 60}秒</white>\n" +
                "<gray>参加予定人数:</gray> <aqua>${onlineCount}人</aqua> / " +
                "<gray>状態:</gray> <white>${session.phase}</white>"
        )

        fun presetButton(preset: TimePreset, label: String, tooltip: String): ActionButton {
            val selected = currentPreset == preset
            val prefix = if (selected) "<green>✔ </green>" else ""
            return ActionButton.builder(mm.deserialize("$prefix$label"))
                .tooltip(mm.deserialize(tooltip))
                .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
                .action(
                    DialogAction.customClick(
                        { _, audience ->
                            val player = audience as? Player ?: return@customClick
                            if (session.phase != GamePhase.LOBBY) {
                                player.sendMessage(mm.deserialize("<red>試合進行中のためプリセットを変更できません。</red>"))
                                return@customClick
                            }
                            if (preset == TimePreset.CUSTOM) {
                                onOpenCustom(player)
                            } else {
                                session.selectPreset(preset)
                                player.sendMessage(mm.deserialize("<aqua>[ロビー]</aqua> プリセットを <yellow>${preset.displayName}</yellow> に変更しました。"))
                                onReopen(player)
                            }
                        },
                        DialogLayout.freshOptions()
                    )
                )
                .build()
        }

        val quickBtn = presetButton(TimePreset.QUICK, "<aqua>サクッと (約8分)</aqua>", "<gray>短時間テスト向け</gray>")
        val stdBtn = presetButton(TimePreset.STANDARD, "<yellow>標準 (約15分)</yellow>", "<gray>MVP推奨バランス</gray>")
        val longBtn = presetButton(TimePreset.LONG, "<gold>じっくり (約25分)</gold>", "<gray>長期防衛向け</gray>")
        val customBtn = presetButton(TimePreset.CUSTOM, "<light_purple>カスタム設定</light_purple>", "<gray>時間・倍率をスライダー調整</gray>")

        val startBtn = ActionButton.builder(mm.deserialize("<green><bold>▶ ゲーム開始</bold></green>"))
            .tooltip(mm.deserialize("<gray>第1節【師走】から開始します</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
            .action(
                DialogAction.customClick(
                    { _, audience ->
                        val player = audience as? Player ?: return@customClick
                        if (session.phase == GamePhase.ACTIVE || session.phase == GamePhase.TRANSITIONING) {
                            player.sendMessage(mm.deserialize("<red>既にセッション進行中です。</red>"))
                            return@customClick
                        }
                        val report = validateBeforeStart()
                        if (!report.isReady) {
                            val missing = report.errors.joinToString(" / ")
                            player.sendMessage(
                                mm.deserialize(
                                    "<red><bold>[開始不可]</bold></red> 未設定の必須項目があります: <white>$missing</white>\n" +
                                        "<yellow>/winter setup</yellow> <gray>から設定してください。</gray>"
                                )
                            )
                            return@customClick
                        }
                        if (!session.startSession(player)) {
                            player.sendMessage(mm.deserialize("<red>セッションを開始できませんでした。</red>"))
                        }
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
                        .body(listOf(DialogBody.plainMessage(infoText)))
                        .build()
                )
                .type(
                    DialogType.multiAction(listOf(quickBtn, stdBtn, longBtn, customBtn, startBtn))
                        .exitAction(closeBtn)
                        .columns(DialogLayout.COLUMNS_TWO)
                        .build()
                )
        }
    }
}
