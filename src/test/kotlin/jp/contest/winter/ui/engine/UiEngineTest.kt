package jp.contest.winter.ui.engine

import jp.contest.winter.api.ItemId
import jp.contest.winter.api.TimePreset
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.text.event.ClickEvent
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class UiEngineTest {
    @Test fun signedSpaceRoundTrip() {
        for (n in (-2048..2048).toList() + listOf(Int.MIN_VALUE, Int.MAX_VALUE)) {
            val code = SpaceEncoder.encode(n)
            val actual = code.sumOf {
                val i = it.code - SPACE_START
                require(i in 0..19)
                (if (i < 10) 1L else -1L) shl (i % 10)
            }
            assertEquals(n.toLong(), actual)
        }
        assertEquals(2, SpaceEncoder.encode(511).length)
        assertEquals(0, SpaceEncoder.encode(0).length)
    }

    @Test fun shortestEncoding() {
        val distance = mutableMapOf(0 to 0)
        val queue = ArrayDeque(listOf(0))
        while (queue.isNotEmpty()) {
            val n = queue.removeFirst()
            for (i in 0..9) for (sign in listOf(-1, 1)) {
                val next = n + (sign shl i)
                if (next in -2048..2048 && next !in distance) {
                    distance[next] = distance.getValue(n) + 1
                    queue.add(next)
                }
            }
        }
        for (n in -1024..1024) assertEquals(distance[n], SpaceEncoder.encode(n).length, "px=$n")
    }

    @Test fun requiresLiveParticipantAndPermission() {
        for (mask in 0..15) {
            assertEquals(mask == 7, UiClickRouter.allowed(mask and 1 != 0, mask and 2 != 0,
                mask and 4 != 0, mask and 8 != 0))
        }
    }

    @Test fun checksEachIngredient() {
        val cost = mapOf(ItemId.SCRAP to 3, ItemId.FIREWOOD to 2)
        assertTrue(UiClickRouter.enough(cost, cost))
        assertFalse(UiClickRouter.enough(mapOf(ItemId.FIREWOOD to 8), cost))
        assertFalse(UiClickRouter.enough(cost + (ItemId.SCRAP to 2), cost))
    }

    @Test fun noIntermediateWrap() {
        for (px in -512..512) {
            var width = 0
            for (c in SpaceEncoder.encode(px)) {
                width += advance(c)
                assertTrue(width <= maxOf(px, 0), "送り $px の途中で $width に到達")
            }
            assertEquals(px, width)
        }
    }

    private fun advance(c: Char): Int {
        val index = c.code - SPACE_START
        return (if (index < 10) 1 else -1) shl (index % 10)
    }

    @Test fun actualCanvasHasNoWrapAndEachButtonHasOneMatchingRectangle() {
        val variants = screens.values.flatMap { screen ->
            when (screen.id) {
                "craft" -> screen.buttons.filter { it.hover != null }.map { screen.withSelection(it.id) to it.label }
                "lobby" -> TimePreset.entries.map { screen.withSelection(it.name.lowercase()) to it.displayName }
                else -> listOf(screen to "")
            }
        }
        for ((screen, label) in variants) {
            val fields = when (screen.id) {
                "craft" -> listOf(Overlay(5, 17, label), Overlay(8, 17, "薪"), Overlay(8, 90, "24/3"))
                "lobby" -> listOf(Overlay(9, 20, "選択中  $label    参加予定 1人"),
                    Overlay(11, 20, "師走 08:00    正月 10:00    節分 無制限"))
                "result", "defeat" -> listOf(Overlay(5, 108, "MVP   Matchaan"), Overlay(6, 35, "  惜敗"),
                    Overlay(11, 108, "大囲炉裏 0/100"), Overlay(11, 20, "サクッと  1人"))
                else -> listOf(Overlay(6, 11, part = "heat_13"), Overlay(9, 20, "10.1m"),
                    Overlay(11, 108, "01:21　-23℃"))
            }
            val canvas = CanvasDialogBuilder.canvas(screen, fields, emptyMap(), false)
            var x = 0
            var y = 0
            val found = mutableListOf<UiButton>()
            for (part in canvas.children()) {
                val text = (part as TextComponent).content()
                for (c in text) {
                    when (part.font()?.value()) {
                        "ui_slices" -> {
                            assertEquals(screen.rows[y / 9][x / 100], c.code)
                            assertEquals(0, x % 100)
                            x += 101
                        }
                        "ui_space" -> x += advance(c)
                        "ui_gauge" -> x += hudParts.getValue("heat_13").single { it.first == c.code }.second + 1
                        "ui_hitbox" -> {
                            val button = screen.buttons.single { b ->
                                part.clickEvent() == ClickEvent.runCommand("/winter ui click ${screen.id} ${b.id}")
                            }
                            assertEquals(button.x, x)
                            assertEquals(button.y, y)
                            assertEquals(button.glyph, c.code)
                            found.add(button)
                            x += button.w
                        }
                        else -> if (c == '\n') {
                            assertEquals(CANVAS_WIDTH, x)
                            x = 0
                            y += 9
                        } else x += when {
                            // 旧 ui_text で半角空白が 1px になる場合にも行幅を保つ。
                            c == ' ' -> 1
                            c == '　' -> error("全角空白の送り幅がフォントに依存しています")
                            c == '.' || c == ':' -> 2
                            c == 't' -> 4
                            c == '℃' -> 11
                            c.code > 127 -> 9
                            else -> 6
                        }
                    }
                    assertTrue(x <= 320 - 8, "${screen.id} で折り返し x=$x y=$y")
                }
            }
            assertEquals(135, y)
            assertEquals(CANVAS_WIDTH, x)
            assertEquals(screen.buttons, found)
            for (a in found) for (b in found) {
                if (a != b) assertTrue(a.x + a.w <= b.x || b.x + b.w <= a.x ||
                    a.y + a.h <= b.y || b.y + b.h <= a.y)
            }
        }
    }

    @Test fun hudAndDialogActions() {
        for (step in 0..20) {
            assertEquals(84, hudParts.getValue("hp_$step").sumOf { it.second })
            assertEquals(116, hudParts.getValue("heat_$step").sumOf { it.second })
        }
        assertEquals(288, hudParts.getValue("top").sumOf { it.second })
        assertEquals(256, hudParts.getValue("action").sumOf { it.second })
        val actions = mapOf(
            "lobby" to "quick standard long custom start",
            "negotiate" to "food threat throw",
            "frozen_sos" to "sos0 sos1 sos2 rescue",
            "vehicle_cargo" to "prev next load withdraw deposit vehicle",
            "result" to "lobby replay visit",
            "defeat" to "lobby replay visit"
        )
        for ((id, expected) in actions) {
            assertEquals(expected.split(" "), screens.getValue(id).buttons.map { it.id })
        }
        assertEquals(3, screens.getValue("negotiate").buttons.count { it.panel != null })
    }

    @Test fun selectionsOnlyChangeSlicesIntersectingTheActiveButton() {
        val choices = mapOf(
            "craft" to screens.getValue("craft").buttons.filter { it.hover != null }.map { it.id },
            "lobby" to TimePreset.entries.map { it.name.lowercase() }
        )
        for ((id, actions) in choices) {
            val screen = screens.getValue(id)
            val variants = actions.map { action ->
                val button = screen.buttons.single { it.id == action }
                val pressed = screen.withSelection(action)
                assertSame(screen.buttons, pressed.buttons)
                assertNotEquals(screen.rows, pressed.rows)
                pressed.rows.forEachIndexed { y, row ->
                    row.forEachIndexed { x, code ->
                        if (screen.rows[y][x] != code) {
                            assertTrue(y * 9 in button.y until button.y + button.h)
                            assertTrue(x * 100 < button.x + button.w && (x + 1) * 100 > button.x)
                        }
                    }
                }
                pressed.rows
            }
            assertEquals(actions.size, variants.distinct().size)
        }
    }

    @Test fun generatedLayout() {
        assertEquals(setOf("base", "craft", "cold", "ally", "custom", "lobby", "gallery", "frozen_sos",
            "negotiate", "vehicle_cargo", "result", "defeat"), screens.keys)
        for (screen in screens.values) {
            assertEquals(16, screen.rows.size)
            assertTrue(screen.rows.all { it.size == 3 })
            assertEquals(screen.buttons.size, screen.buttons.distinctBy { it.id }.size)
            for (b in screen.buttons) {
                assertTrue(b.x >= 0 && b.x + b.w <= CANVAS_WIDTH)
                assertTrue(b.y >= 0 && b.y + b.h <= screen.rows.size * 9)
                assertEquals(b.hover == null, b.panel == null)
            }
        }
        assertEquals(9, screens.getValue("craft").buttons.count { it.panel != null })
    }
}
