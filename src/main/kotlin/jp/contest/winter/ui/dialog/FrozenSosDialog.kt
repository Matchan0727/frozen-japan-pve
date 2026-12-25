package jp.contest.winter.ui.dialog

import jp.contest.winter.ui.engine.Overlay
import jp.contest.winter.ui.engine.UiClickRouter
import org.bukkit.entity.Player
import jp.contest.winter.api.TemperatureService
import jp.contest.winter.temp.TemperatureLogic
import kotlin.math.roundToInt

internal object FrozenSosDialog {
    fun show(router: UiClickRouter, player: Player, temperature: TemperatureService, onReopen: (Player) -> Unit) {
        val snap = temperature.getFrozenSnapshot(player)
        val preview = !temperature.isFrozen(player.uniqueId)
        val pct = if (preview) 65 else (snap.thawProgress * 100).roundToInt().coerceIn(0, 100)
        val nearest = if (preview) "8.5m" else snap.nearestAllyDistance?.let {
            if (it >= 1000) "1km以上" else "%.1fm".format(java.util.Locale.ROOT, it)
        } ?: "味方なし"
        val phrases = TemperatureLogic.SOS_MESSAGES
        val status = if (preview) "体験表示" else "発信中  ${phrases[snap.sosMessageIndex]}"
        val fields = listOf(
            Overlay(4, 81, "$pct%"), Overlay(6, 11, part = "thaw_${(pct + 2) / 5}"),
            Overlay(8, 78, nearest),
            Overlay(11, 91, "${if (preview) 30 else snap.townRescueCooldownSeconds}秒"),
            Overlay(13, 16, status)
        )
        router.show(player, "frozen_sos", "", fields,
            mapOf("rescue" to "大囲炉裏前へ帰還します。くしゃみの効果が付きます。")) { actor, action ->
            when {
                preview || !temperature.isFrozen(actor.uniqueId) -> actor.sendMessage("氷漬け中のみ使用できます。")
                action == "rescue" -> temperature.requestTownAssociationRescue(actor)
                else -> {
                    temperature.setSosMessageIndex(actor.uniqueId, action.removePrefix("sos").toInt())
                    onReopen(actor)
                }
            }
        }
    }
}
