package jp.contest.winter.ui.dialog

import jp.contest.winter.api.GamePhase
import jp.contest.winter.api.PresetEntry
import jp.contest.winter.ui.engine.CanvasDialogBuilder
import jp.contest.winter.ui.engine.screens
import jp.contest.winter.ui.hud.HudLayout
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class CustomConfigDialogTest {
    private val initial = PresetEntry(480, 600, 30, 120.0, 1.1, 1.15)

    @Test fun allActionsAndValuesAreOnTheSharedCanvas() {
        val view = CustomConfigDialog.render(initial, true)
        val template = screens.getValue("custom_settings")
        assertEquals(template.rows, view.screen.rows)
        assertEquals(listOf("8 分", "10 分", "1.15 倍", "ON"), view.fields.map { it.text })
        for ((slot, field) in template.slots.values.zip(view.fields)) {
            assertEquals(slot.y / 9, field.row)
            assertTrue(field.x >= slot.x && field.x + HudLayout.estimateTextWidthPx(field.text) <= slot.x + slot.maxWidth)
        }
        val canvas = CanvasDialogBuilder.canvas(view.screen, view.fields, emptyMap(), false).toString()
        for (font in listOf("slices", "space", "text", "hitbox")) assertTrue("winter:ui_$font" in canvas)
        val actions = listOf("shiwasu_up", "shiwasu_down", "shogatsu_up", "shogatsu_down",
            "cold_up", "cold_down", "gate", "apply", "back")
        assertEquals(actions.toSet(), view.screen.buttons.map { it.id }.toSet())
        actions.forEach { assertTrue("/winter ui click custom_settings $it" in canvas) }
        assertEquals("OFF", CustomConfigDialog.render(initial, false).fields.last().text)
        val limited = CustomConfigDialog.render(initial.copy(shiwasuSeconds = 120, shogatsuSeconds = 1200,
            coldSeverityMultiplier = 2.0), false)
        assertTrue(limited.screen.buttons.none { it.id in setOf("shiwasu_down", "shogatsu_up", "cold_up") })
        assertNotEquals(template.rows, limited.screen.rows)
    }

    @Test fun adjustmentsRemainInDraftUntilApplyAndGateKeepsDraft() {
        var draft = initial
        val gateVotes = mutableListOf<PresetEntry>()
        val applied = mutableListOf<PresetEntry>()
        val events = mutableListOf<String>()
        fun click(action: String, phase: GamePhase = GamePhase.LOBBY) = CustomConfigDialog.handle(
            action, phase, draft, { draft = it }, { gateVotes += it },
            { applied += it; events += "apply" }, { events += "back" }, { events += "blocked" }
        )
        listOf("shiwasu_up", "shogatsu_down", "cold_up", "gate").forEach { click(it) }
        assertEquals(initial.copy(shiwasuSeconds = 540, shogatsuSeconds = 540, coldSeverityMultiplier = 1.25), draft)
        assertEquals(listOf(draft), gateVotes)
        assertTrue(applied.isEmpty())
        assertTrue(events.isEmpty())
        click("back")
        assertEquals(listOf("back"), events)
        assertTrue(applied.isEmpty())
        events.clear()
        click("apply", GamePhase.ACTIVE)
        click("gate", GamePhase.ACTIVE)
        click("cold_down", GamePhase.ACTIVE)
        assertEquals(listOf("blocked", "blocked", "blocked"), events)
        assertTrue(applied.isEmpty())
        assertEquals(listOf(draft), gateVotes)
        events.clear()
        click("apply")
        assertEquals(listOf(draft), applied)
        assertEquals(listOf("apply", "back"), events)
        draft = initial
        click("apply")
        assertEquals(initial, applied.last())
    }
}
