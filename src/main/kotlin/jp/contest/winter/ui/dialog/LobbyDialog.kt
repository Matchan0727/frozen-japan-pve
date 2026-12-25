package jp.contest.winter.ui.dialog

import jp.contest.winter.ui.engine.Overlay
import jp.contest.winter.ui.engine.UiClickRouter
import org.bukkit.entity.Player
import jp.contest.winter.api.GamePhase
import jp.contest.winter.api.SessionService
import jp.contest.winter.api.TimePreset
import jp.contest.winter.setup.SetupValidationReport
import org.bukkit.Bukkit

internal object LobbyDialog {
    fun show(
        router: UiClickRouter, player: Player, session: SessionService,
        gateEnabled: Boolean, onToggleGate: (Player) -> Unit,
        validateBeforeStart: () -> SetupValidationReport,
        onOpenCustom: (Player) -> Unit, onReopen: (Player) -> Unit
    ) {
        val entry = session.activePresetEntry
        fun duration(seconds: Int) = "%02d:%02d".format(seconds / 60, seconds % 60)
        val fields = listOf(
            Overlay(9, 20, "選択中  ${session.selectedPreset.displayName}    参加予定 ${Bukkit.getOnlinePlayers().size}人"),
            Overlay(9, 207, "門前交渉  ${if (gateEnabled) "ON" else "OFF"}",
                color = if (gateEnabled) 0x166847 else 0x94391d),
            Overlay(11, 20, "師走 ${duration(entry.shiwasuSeconds)}    正月 ${duration(entry.shogatsuSeconds)}    節分 無制限")
        )
        router.show(player, "lobby", "極寒ニッポン防衛記", fields,
            selectedAction = session.selectedPreset.name.lowercase()) { actor, action ->
            if (session.phase != GamePhase.LOBBY) {
                actor.sendMessage("試合中はロビー設定を変更できません。")
            } else when (action) {
                "gate" -> {
                    onToggleGate(actor)
                    onReopen(actor)
                }
                "custom" -> onOpenCustom(actor)
                "start" -> {
                    val report = validateBeforeStart()
                    if (!report.isReady) actor.sendMessage("開始不可 /winter setup で設定してください。 " + report.errors.joinToString(" / "))
                    else if (!session.startSession(actor)) actor.sendMessage("セッションを開始できませんでした。")
                }
                else -> {
                    session.selectPreset(TimePreset.valueOf(action.uppercase()))
                    onReopen(actor)
                }
            }
        }
    }
}
