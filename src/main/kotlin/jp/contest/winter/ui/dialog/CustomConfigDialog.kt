package jp.contest.winter.ui.dialog

import jp.contest.winter.api.GamePhase
import jp.contest.winter.api.PresetEntry
import jp.contest.winter.api.SessionService
import jp.contest.winter.ui.engine.Overlay
import jp.contest.winter.ui.engine.UiClickRouter
import jp.contest.winter.ui.engine.UiScreen
import jp.contest.winter.ui.engine.field
import jp.contest.winter.ui.engine.screens
import jp.contest.winter.ui.engine.withSelection
import net.kyori.adventure.text.Component
import org.bukkit.entity.Player
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.roundToInt

internal object CustomConfigDialog {
    private const val SCREEN = "custom_settings"
    private const val TITLE = "冬支度 カスタム設定"

    private enum class Setting(val slot: String, min: String, max: String, increment: String) {
        SHIWASU("shiwasu", "2", "15", "1"),
        SHOGATSU("shogatsu", "2", "20", "1"),
        COLD("cold", "0.5", "2", "0.1");

        private val minimum = BigDecimal(min)
        private val maximum = BigDecimal(max)
        private val step = BigDecimal(increment)

        fun value(entry: PresetEntry): BigDecimal = when (this) {
            SHIWASU -> BigDecimal.valueOf((entry.shiwasuSeconds / 60.0).roundToInt().toLong())
            SHOGATSU -> BigDecimal.valueOf((entry.shogatsuSeconds / 60.0).roundToInt().toLong())
            COLD -> BigDecimal.valueOf(entry.coldSeverityMultiplier)
        }.coerceIn(minimum, maximum)

        fun update(entry: PresetEntry, value: BigDecimal = value(entry)): PresetEntry = when (this) {
            SHIWASU -> entry.copy(shiwasuSeconds = value.toInt() * 60)
            SHOGATSU -> entry.copy(shogatsuSeconds = value.toInt() * 60)
            COLD -> entry.copy(coldSeverityMultiplier = value.toDouble())
        }

        fun adjusted(entry: PresetEntry, direction: Int): PresetEntry? {
            val current = value(entry)
            val next = (current + step * BigDecimal.valueOf(direction.toLong())).coerceIn(minimum, maximum)
            return if (next.compareTo(current) == 0) null else update(entry, next)
        }

        fun display(entry: PresetEntry): String {
            val text = value(entry).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
            return text + if (this == COLD) " 倍" else " 分"
        }
    }

    data class View(val screen: UiScreen, val fields: List<Overlay>)

    fun render(entry: PresetEntry, gateEnabled: Boolean): View {
        val template = screens.getValue(SCREEN)
        var screen = template
        val unavailable = mutableSetOf<String>()
        for (setting in Setting.entries) {
            if (setting.adjusted(entry, -1) == null) unavailable += "${setting.slot}_down"
            if (setting.adjusted(entry, 1) == null) unavailable += "${setting.slot}_up"
        }
        for (action in unavailable) screen = screen.withSelection("${action}_off")
        val values = Setting.entries.map { template.field(it.slot, it.display(entry)) }
        val gate = template.field("gate", if (gateEnabled) "ON" else "OFF", if (gateEnabled) 0x166847 else 0x94391D)
        return View(screen.copy(buttons = screen.buttons.filterNot { it.id in unavailable }), values + gate)
    }

    fun show(
        router: UiClickRouter,
        viewer: Player,
        session: SessionService,
        gateEnabled: Boolean,
        draft: PresetEntry?,
        onAdjust: (Player, PresetEntry) -> Unit,
        onToggleGate: (Player, PresetEntry) -> Unit,
        onBackToLobby: (Player) -> Unit,
        onApplyCustom: (Player, PresetEntry) -> Unit
    ) {
        val entry = draft ?: session.activePresetEntry
        val view = render(entry, gateEnabled)
        router.show(viewer, SCREEN, TITLE, view.fields, template = view.screen) { player, action ->
            handle(action, session.phase, entry,
                onAdjust = { onAdjust(player, it) },
                onToggleGate = { onToggleGate(player, it) },
                onApply = {
                    onApplyCustom(player, it)
                    player.sendMessage(Component.text(
                        "[カスタム] 師走 ${Setting.SHIWASU.display(it)} / 正月 ${Setting.SHOGATSU.display(it)} / 寒さ ${Setting.COLD.display(it)}"
                    ))
                },
                onBack = { onBackToLobby(player) },
                onUnavailable = { player.sendMessage(Component.text("試合進行中のため変更できません。")) }
            )
        }
    }

    fun handle(
        action: String,
        phase: GamePhase,
        entry: PresetEntry,
        onAdjust: (PresetEntry) -> Unit,
        onToggleGate: (PresetEntry) -> Unit,
        onApply: (PresetEntry) -> Unit,
        onBack: () -> Unit,
        onUnavailable: () -> Unit
    ) {
        if (action == "back") return onBack()
        if (phase != GamePhase.LOBBY) return onUnavailable()
        when (action) {
            "gate" -> onToggleGate(entry)
            "apply" -> {
                val applied = Setting.entries.fold(entry) { draft, setting -> setting.update(draft) }
                onApply(applied)
                onBack()
            }
            else -> {
                val setting = Setting.entries.firstOrNull { action == "${it.slot}_up" || action == "${it.slot}_down" }
                    ?: return
                val step = if (action.endsWith("_up")) 1 else -1
                setting.adjusted(entry, step)?.let(onAdjust)
            }
        }
    }
}
