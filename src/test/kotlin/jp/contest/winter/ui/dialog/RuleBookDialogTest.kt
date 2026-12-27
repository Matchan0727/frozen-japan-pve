package jp.contest.winter.ui.dialog

import jp.contest.winter.combat.WaveRules
import jp.contest.winter.skill.SkillXpConfig
import jp.contest.winter.ui.hud.HudLayout
import jp.contest.winter.ui.hud.UiGlyphs
import jp.contest.winter.world.HearthHealLimit
import net.kyori.adventure.text.format.NamedTextColor
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class RuleBookDialogTest {
    private val settings = GuideSettings(HearthHealLimit(), 4, SkillXpConfig.DEFAULT, WaveRules.defaults)

    @Test fun allTabsRenderCustomHeaderIconAndUniqueSelection() {
        assertEquals(6, GuideTab.entries.size)
        for (tab in GuideTab.entries) {
            val components = tab.components(settings)
            val rows = tab.rows(settings)
            assertTrue(rows.isNotEmpty())
            assertEquals(rows.size + 1, components.size)
            assertTrue(components.first().toString().contains("winter:ui_space"))
            assertTrue(components.drop(1).all { it.children().first() == UiGlyphs.glyph(tab.icon) })
            for ((title, text) in rows) {
                assertTrue(title.isNotBlank() && text.isNotBlank())
                assertFalse(Regex("""[{}$]|[?]{2}""").containsMatchIn(text), text)
                assertTrue(HudLayout.estimateTextWidthPx("  $title  $text") <= 296, "$title $text")
            }
            assertEquals(listOf(tab), GuideTab.entries.filter { it.button(tab).color() == NamedTextColor.GOLD })
        }
    }

    @Test fun updatedSettingsReflectInText() {
        val modified = settings.copy(limit = HearthHealLimit(12, 0.125, 50.0), hearthLevel = 3,
            skills = SkillXpConfig(intArrayOf(0, 10), intArrayOf(0, 10, 50)),
            waves = settings.waves.mapValues { it.value.copy(grace = 11, rest = 9) })
        val base = GuideTab.BASE.rows(modified).toString()
        for (value in listOf("12秒", "12.5%", "50HP", "Lv1～3")) assertTrue(value in base)
        assertTrue("料理Lv0～1・技術Lv0～2" in GuideTab.CRAFT.rows(modified).toString())
        assertTrue("11/9" in GuideTab.FLOW.rows(modified).toString())
    }
}
