package jp.contest.winter.ui.hud

import jp.contest.winter.combat.MochiAmmoType
import jp.contest.winter.temp.HandWarmerEffects
import jp.contest.winter.ui.engine.SPACE_START
import jp.contest.winter.ui.engine.hudParts
import net.kyori.adventure.key.Key
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

class TemperatureActionBarTest {
    @Test
    fun warmerCountdownChangesWithinPillAndRestoresNormalPlateOnExpiry() {
        val effects = HandWarmerEffects()
        val player = UUID.randomUUID()
        fun draw(now: Int) = TemperatureActionBar.build(
            100, "safe", "×2496 装填0.7s", ammo = MochiAmmoType.ROASTED,
            warmerSeconds = effects.secondsRemaining(player, now)
        )

        val normal = draw(0)
        val normalText = listOf("体温", "100%", "焼き餅", "×2496", "装填0.7s")
        assertEquals(normalText, checkLayout(normal, "action"))
        effects.refresh(player, 0)
        for ((tick, seconds) in listOf(0 to 60, 300 to 45, 319 to 45, 320 to 44, 1199 to 1)) {
            assertEquals(normalText + "${seconds}s", checkLayout(draw(tick), "action_warm", "${seconds}s"))
        }
        assertEquals(normal, draw(1200))
    }

    @Test
    fun frozenHudSuppressesWarmerAndKeepsSosLayout() {
        fun draw(seconds: Int) = TemperatureActionBar.build(
            18, "frozen", "しゃがんでSOS", flash = true, warmerSeconds = seconds
        )
        assertEquals(draw(0), draw(45))
        assertEquals(listOf("解凍", "18%", "しゃがんでSOS"), checkLayout(draw(45), "action"))
    }

    private fun checkLayout(component: Component, plate: String, seconds: String? = null): List<String> {
        val glyphs = hudParts.values.flatten().toMap()
        val plateParts = hudParts.getValue(plate)
        val width = plateParts.sumOf { it.second }
        val children = component.children().map { it as TextComponent }
        val actionFont = Key.key("winter:ui_actionbar")
        val spaceFont = Key.key("winter:ui_space")
        val drawnCodes = children.filter { it.font() == actionFont && it.content().singleOrNull()?.code in glyphs }
            .map { it.content().single().code }
        assertEquals(plateParts.map { it.first }, drawnCodes.take(plateParts.size))
        assertEquals(seconds != null, hudParts.getValue("warmer").single().first in drawnCodes)
        val texts = mutableListOf<String>()
        var cursor = 0
        for (child in children) {
            val value = child.content()
            if (child.font() == spaceFont) {
                cursor += value.sumOf {
                    val digit = it.code - SPACE_START
                    if (digit < 10) 1 shl digit else -(1 shl (digit - 10))
                }
                continue
            }
            assertEquals(actionFont, child.font())
            val glyphWidth = value.singleOrNull()?.code?.let(glyphs::get)
            if (glyphWidth != null) {
                assertTrue(cursor >= 0 && cursor + glyphWidth <= width)
                cursor += glyphWidth + 1
                continue
            }
            val end = cursor + HudLayout.estimateTextWidthPx(value)
            val limit = if (seconds != null) 274 else width - 1
            if (value == seconds) assertTrue(cursor >= 286 && end <= 308)
            else assertTrue(cursor >= 0 && end <= limit, "$value at $cursor..${end}")
            texts += value
            cursor = end
        }
        assertEquals(width, cursor)
        return texts
    }
}
