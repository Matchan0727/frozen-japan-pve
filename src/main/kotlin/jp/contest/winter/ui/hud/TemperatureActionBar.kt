package jp.contest.winter.ui.hud

import jp.contest.winter.combat.MochiAmmoType
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component

internal object TemperatureActionBar {
    private val font = Key.key("winter:ui_actionbar")

    fun build(
        percent: Int,
        badge: String,
        label: String,
        flash: Boolean = false,
        ammo: MochiAmmoType? = null,
        isBeanGun: Boolean = false,
        warmerSeconds: Int = 0
    ): Component {
        val frozen = badge == "frozen"
        val showWarmer = !frozen && warmerSeconds > 0
        val gauge = if (frozen) "thaw" else "heat"
        val line = HudStrip(if (showWarmer) "action_warm" else "action", font, font)
            .part(10, "${gauge}_${(percent + 2) / 5}", if (frozen) null else HeatGauge.color(percent))
            .part(92, if (flash && !frozen) "critical_flash" else badge)
            .text(10, (if (frozen) "解凍" else "体温") + "  $percent%", if (flash) 0xc22e24 else 0x4a3423)
        if (frozen) return line.text(156, label).build()

        val ammoIcon = when {
            isBeanGun -> "beans"
            ammo == MochiAmmoType.ROASTED -> "roasted"
            else -> "fresh"
        }
        val ammoLabel = when {
            isBeanGun -> "福豆"
            ammo == MochiAmmoType.ZUNDA -> "ずんだ"
            ammo == MochiAmmoType.ROASTED -> "焼き餅"
            else -> "餅弾"
        }
        val color = when {
            isBeanGun -> 0xb86b00
            ammo == MochiAmmoType.ZUNDA -> 0x2f7d32
            else -> 0x4a3423
        }
        line.part(137, ammoIcon).text(156, "$ammoLabel  $label", color)
        if (showWarmer) line.part(274, "warmer").text(286, "${warmerSeconds}s")
        return line.build()
    }
}
