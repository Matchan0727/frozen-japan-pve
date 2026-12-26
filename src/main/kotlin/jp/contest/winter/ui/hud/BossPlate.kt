package jp.contest.winter.ui.hud

import jp.contest.winter.api.BossHud
import jp.contest.winter.api.HealthText
import jp.contest.winter.ui.engine.SpaceEncoder
import net.kyori.adventure.bossbar.BossBar
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.ShadowColor

/** 雪鬼ボスバーの表示内容。下地の画像は scripts/build_boss_plate.py で作る。 */
internal object BossPlate {
    private const val WIDTH = 186
    private const val TILE = 62
    private val plateFont = Key.key("winter:ui_boss")
    private val spaceFont = Key.key("winter:ui_space")

    /** 残量に応じたゲージの色。75% 超は青、50% 超は緑、25% 超は黄、それ以下は赤。 */
    fun color(ratio: Float): BossBar.Color = when {
        ratio > 0.75f -> BossBar.Color.BLUE
        ratio > 0.5f -> BossBar.Color.GREEN
        ratio > 0.25f -> BossBar.Color.YELLOW
        else -> BossBar.Color.RED
    }

    fun healthLabel(boss: BossHud): String =
        "${HealthText.number(HealthText.current(boss.health, boss.maxHealth))} / " +
            "${HealthText.number(HealthText.max(boss.maxHealth))} HP"

    fun name(boss: BossHud): Component {
        val line = Component.text().shadowColor(ShadowColor.none())
        var cursor = 0
        fun move(x: Int) {
            if (x != cursor) line.append(Component.text(SpaceEncoder.encode(x - cursor)).font(spaceFont))
            cursor = x
        }
        fun text(x: Int, value: String, color: Int) {
            move(x)
            cursor += HudLayout.appendText(line, value, color)
        }
        repeat(WIDTH / TILE) { index ->
            line.append(Component.text((0xE900 + index).toChar().toString()).font(plateFont))
            cursor += TILE + 1
            move(cursor - 1)
        }
        val health = healthLabel(boss)
        val percent = HealthText.percent(boss.health, boss.maxHealth)
        text(19, "雪鬼", 0x173b5e)
        val percentX = WIDTH - 19 - HudLayout.estimateTextWidthPx(percent)
        // 桁が多いと割合に詰まるので左へ寄せ、名前に届く場合は単位を省く
        fun healthX(value: String): Int {
            val width = HudLayout.estimateTextWidthPx(value)
            return minOf((WIDTH - width) / 2, percentX - 7 - width)
        }
        val label = if (healthX(health) >= 41) health else health.removeSuffix(" HP")
        text(healthX(label), label, 0x295574)
        val low = color(HealthText.ratio(boss.health, boss.maxHealth)) == BossBar.Color.RED
        text(percentX, percent, if (low) 0xb3261e else 0x173b5e)
        move(WIDTH)
        return line.build()
    }
}
