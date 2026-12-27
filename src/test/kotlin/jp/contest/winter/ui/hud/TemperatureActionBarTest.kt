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
import java.io.File
import java.util.UUID
import javax.imageio.ImageIO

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

    private fun gaugeColors(percent: Int, badge: String = "safe"): Set<Int?> {
        val heat = hudParts.filterKeys { it.startsWith("heat_") || it.startsWith("thaw_") }.values.flatten().map { it.first }.toSet()
        return TemperatureActionBar.build(percent, badge, "×1").children().map { it as TextComponent }
            .filter { it.content().singleOrNull()?.code in heat }.map { it.color()?.value() }.toSet()
    }

    @Test
    fun gaugeIsPaintedInOneColorThatCoolsWithTemperature() {
        assertEquals(
            listOf(0xFF6B35, 0xFF8C42, 0xFFD166, 0x4CC9F0, 0x3A86FF, 0x4361EE).map { setOf<Int?>(it) },
            listOf(100, 80, 60, 35, 10, 5).map { gaugeColors(it) }
        )
        fun red(color: Int) = color shr 16
        fun blue(color: Int) = color and 255
        val colors = (0..100).map { percent -> gaugeColors(percent).single()!! }
        for ((percent, color) in colors.withIndex()) assertEquals(percent >= 50, red(color) > blue(color), "$percent%")
        assertEquals(setOf<Int?>(null), gaugeColors(50, "frozen"), "解凍ゲージは体温の色で染めない")
    }

    @Test
    fun heatImagesCarryNoColorOfTheirOwn() {
        for (step in 0..20) for (font in listOf("hud", "actionbar")) for (strip in 0..1) {
            val file = File("resourcepack/assets/winter/textures/ui/generated/${font}_heat_${step}_$strip.png")
            val image = ImageIO.read(file)
            for (y in 0 until image.height) for (x in 0 until image.width) {
                val argb = image.getRGB(x, y)
                if (argb ushr 24 == 0) continue
                assertTrue(argb shr 16 and 255 == argb shr 8 and 255 && argb shr 8 and 255 == argb and 255, "$file ($x, $y)")
            }
        }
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
