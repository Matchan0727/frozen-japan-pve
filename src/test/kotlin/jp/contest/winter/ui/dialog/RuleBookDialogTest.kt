package jp.contest.winter.ui.dialog

import jp.contest.winter.combat.WaveRules
import jp.contest.winter.skill.SkillXpConfig
import jp.contest.winter.ui.engine.CanvasDialogBuilder
import jp.contest.winter.ui.engine.SPACE_START
import jp.contest.winter.ui.engine.TILE_WIDTH
import jp.contest.winter.ui.engine.UiButton
import jp.contest.winter.ui.engine.guideAdvances
import jp.contest.winter.ui.engine.guideTextWidth
import jp.contest.winter.ui.engine.screens
import jp.contest.winter.ui.engine.withSelection
import jp.contest.winter.world.HearthHealLimit
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class RuleBookDialogTest {
    private val settings = GuideSettings(HearthHealLimit(), 4, SkillXpConfig.DEFAULT, WaveRules.defaults)

    @Test fun allTabsRenderEveryLineInsideCanvasWithNavigation() {
        assertEquals(6, GuideTab.entries.size)
        val template = screens.getValue("rule_book")
        val tip = template.slots.getValue("tip")
        val lines = template.slots.filterKeys { it.startsWith("line_") }.values.toList()
        val bodyRows = lines.map { it.y / 9 }
        assertEquals(listOf(63, 81, 99, 117), lines.map { it.y })
        for (tab in GuideTab.entries) {
            val first = RuleBookDialog.render(tab, settings, 0)
            val visible = buildString {
                repeat(first.total) { index ->
                    val view = RuleBookDialog.render(tab, settings, index)
                    val body = view.fields.filter { it.row in bodyRows }
                    assertTrue(body.isNotEmpty())
                    assertEquals(body.size, body.distinctBy { it.row }.size)
                    assertTrue(body.all { it.x >= tip.x && it.x - tip.x + guideTextWidth(it.text) <= tip.maxWidth })
                    assertTrue(view.fields.all { it.guideFont })
                    val missingGlyphs = view.fields.flatMap { field -> field.text.filterNot(guideAdvances::containsKey).toList() }.toSet()
                    assertTrue(missingGlyphs.isEmpty(), "${tab.label} の ${index + 1} ページ目に未収録の文字: $missingGlyphs")
                    assertEquals(tab.tip, view.fields.single { it.row == tip.y / 9 }.text)
                    assertEquals(template.withSelection(tab.action).rows.take(4), view.screen.rows.take(4))
                    val actions = view.screen.buttons.map { it.id }
                    assertTrue(actions.containsAll(GuideTab.entries.map { it.action } + "close"))
                    assertEquals(index > 0, "prev" in actions)
                    assertEquals(index < first.total - 1, "next" in actions)
                    val canvas = CanvasDialogBuilder.canvas(view.screen, view.fields, emptyMap(), false)
                    for (font in listOf("slices", "space", "guide", "hitbox")) assertTrue("winter:ui_$font" in canvas.toString())
                    assertTrue("/winter ui click rule_book close" in canvas.toString())
                    assertContinuousPanel(canvas, view.screen.buttons, view.screen.rows.size)
                    body.forEach { append(it.text) }
                }
            }
            assertEquals(tab.rows(settings).joinToString("") { (title, text) -> "$title　$text" }, visible)
        }
        val flow = GuideTab.FLOW.rows(settings)
        assertTrue(flow.any { it.first == "途中参加" })
        assertFalse(flow.any { it.first == "初参加" })
    }

    @Test fun inlineLatinTextUsesNaturalAdvancesAndContinuationFollowsDescription() {
        assertEquals(14, guideTextWidth("Lv1"))
        assertEquals(53, guideTextWidth("/winter guide"))
        val template = screens.getValue("rule_book")
        val x = template.slots.getValue("line_0").x
        val first = RuleBookDialog.render(GuideTab.HELP, settings, 0)
        val paragraphs = (0 until first.total).flatMap { RuleBookDialog.render(GuideTab.HELP, settings, it).fields }
            .filter { it.row in 7..13 }
        val opening = paragraphs.single { it.text.startsWith("本を開く　") }
        assertTrue("/winter guide でも開ける" in opening.text)
        val prefix = "場所変更　"
        val location = paragraphs.indexOfFirst { it.text.startsWith(prefix) }
        assertTrue(location >= 0)
        assertEquals(x + guideTextWidth(prefix), paragraphs[location + 1].x)
        assertEquals("クリックや数字キーで操作", paragraphs[location + 1].text)
    }

    private fun assertContinuousPanel(canvas: Component, buttons: List<UiButton>, rowCount: Int) {
        val hitWidths = buttons.associate { it.glyph.toChar() to it.w }
        val rows = mutableListOf<Int>()
        var advance = 0
        for (child in canvas.children().filterIsInstance<TextComponent>()) {
            for (char in child.content()) {
                if (char == '\n') {
                    rows += advance
                    advance = 0
                    continue
                }
                advance += when (child.font()?.value()) {
                    "ui_slices" -> TILE_WIDTH + 1
                    "ui_hitbox" -> hitWidths.getValue(char)
                    "ui_guide" -> guideAdvances.getValue(char)
                    "ui_space" -> (if (char.code - SPACE_START < 10) 1 else -1) shl ((char.code - SPACE_START) % 10)
                    else -> error("予期しないフォント ${child.font()}")
                }
                assertTrue(advance <= 312, "折り返し位置を超える送り幅 $advance")
            }
        }
        rows += advance
        assertEquals(List(rowCount) { 302 }, rows)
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
