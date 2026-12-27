package jp.contest.winter.ui.dialog

import com.google.gson.JsonParser
import jp.contest.winter.api.ItemCategory
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.RecipeEntry
import jp.contest.winter.api.SkillId
import jp.contest.winter.skill.CraftCheckResult
import jp.contest.winter.skill.CraftingLogic
import jp.contest.winter.skill.ExtendedRecipeEntry
import jp.contest.winter.skill.RecipeConfig
import jp.contest.winter.ui.engine.CanvasDialogBuilder
import jp.contest.winter.ui.engine.RecipeBook
import jp.contest.winter.ui.engine.craftArt
import jp.contest.winter.ui.engine.craftIcons
import jp.contest.winter.ui.engine.screens
import jp.contest.winter.ui.hud.HudLayout
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextComponent
import net.kyori.adventure.text.event.ClickEvent
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class RecipeCraftDialogTest {

    private val allRecipes: List<ExtendedRecipeEntry> = run {
        val stream = requireNotNull(javaClass.classLoader.getResourceAsStream("config/recipes.yml"))
        val yaml = stream.reader(Charsets.UTF_8).use { YamlConfiguration.loadConfiguration(it) }
        RecipeConfig.read(yaml.get("cooking-recipes"), SkillId.COOKING, ::error) +
            RecipeConfig.read(yaml.get("tech-recipes"), SkillId.TECH, ::error)
    }
    private val rich = ItemId.entries.associateWith { 99 }

    private fun page(
        filter: CraftCategoryFilter = CraftCategoryFilter.ALL, number: Int = 0, level: Int = 3,
        counts: Map<ItemId, Int> = rich, recipes: List<ExtendedRecipeEntry> = allRecipes
    ) = CraftScreenLogic.buildPage(recipes, filter, number, level, level, counts, counts)

    private fun render(snapshot: CraftPageSnapshot, selected: String = "") =
        RecipeCraftDialog.render(snapshot, selected, allRecipes, rich)

    // 26.3 と同じ送り幅で全行をたどり、折り返しと行末のずれがないことを確かめる。
    private fun assertLinesFit(view: CraftCanvas) {
        val widths = view.screen.buttons.associate { it.glyph to it.w }
        var x = 0
        for (part in CanvasDialogBuilder.canvas(view.screen, view.fields, view.tips, false).children()) {
            val text = (part as TextComponent).content()
            if (text == "\n") {
                assertEquals(302, x)
                x = 0
                continue
            }
            x += when (part.font()?.value()) {
                "ui_space" -> text.sumOf { c -> (c.code - 0xe800).let { (if (it < 10) 1 else -1) shl (it % 10) } }
                "ui_slices" -> 76
                "ui_tiles" -> CanvasDialogBuilder.tileWidth(text.single().code) + 1
                "ui_hitbox" -> widths.getValue(text.single().code)
                else -> HudLayout.estimateTextWidthPx(text)
            }
            assertTrue(x <= 302, "x=$x $text")
        }
        assertEquals(302, x)
    }

    private fun texts(view: CraftCanvas) = view.fields.map { it.text }

    @Test
    fun `全レシピが9枠のページへ漏れなく分割され分類の合計とも一致する`() {
        val collected = CraftScreenLogic.collectRecipes(allRecipes)
        assertEquals(allRecipes.map { it.entry }.toSet(), collected.map { it.entry }.toSet())
        assertEquals(allRecipes.size, collected.size)
        val filters = CraftCategoryFilter.entries - CraftCategoryFilter.ALL
        assertEquals(allRecipes.size, filters.sumOf { CraftScreenLogic.collectRecipes(allRecipes, it).size })

        for (filter in CraftCategoryFilter.entries) {
            val expected = CraftScreenLogic.collectRecipes(allRecipes, filter)
            val total = page(filter).totalPages
            val listed = (0 until total).flatMap { number ->
                val snapshot = page(filter, number)
                val view = render(snapshot)
                val picks = view.screen.buttons.filter { it.id.startsWith("pick_") }
                assertEquals(snapshot.cards.map { it.extended.entry.id }, picks.map { it.hover })
                assertTrue("${number + 1} / $total" in texts(view))
                snapshot.cards.map { it.extended }
            }
            assertEquals(expected, listed)
        }
        assertEquals(4, page().totalPages)
    }

    @Test
    fun `ページ送りは端で止まり選択と分類の切替も正しい`() {
        val first = page()
        val start = render(first).state
        assertEquals(start, RecipeCraftDialog.navigate(start, first, "prev"))
        val second = requireNotNull(RecipeCraftDialog.navigate(start, first, "next"))
        assertEquals(1, second.page)
        val last = page(number = 99)
        assertEquals(last.totalPages - 1, last.currentPage)
        assertEquals(0, page(number = -5).currentPage)
        val end = render(last).state
        assertEquals(end, RecipeCraftDialog.navigate(end, last, "next"))
        assertEquals(CraftViewState(CraftCategoryFilter.EQUIPMENT),
            RecipeCraftDialog.navigate(end, last, "cat_equipment"))
        assertEquals(last.cards[1].key, RecipeCraftDialog.navigate(end, last, "pick_1")?.selected)
        assertNull(RecipeCraftDialog.navigate(end, last, "execute"))

        // 端のボタンだけ押せない見た目になる。
        val base = screens.getValue("craft")
        val middle = render(page(number = 1))
        assertEquals(base.rows[3][2], middle.screen.rows[3][2])
        assertNotEquals(base.rows[3][2], render(first).screen.rows[3][2])
        assertNotEquals(base.rows[3][3], render(last).screen.rows[3][3])
        assertTrue(CraftCategoryFilter.entries.all { filter -> base.buttons.any { it.id == filter.action } })
    }

    @Test
    fun `元の工房画面の背景と専用フォントと共通タブで組み立てる`() {
        val snapshot = page()
        val view = render(snapshot)
        val base = screens.getValue("craft")
        val shared = listOf("base", "craft", "ally", "cold", "close")
        assertEquals(shared.map { id -> screens.getValue("ally").buttons.single { it.id == id } },
            shared.map { id -> view.screen.buttons.single { it.id == id } })
        assertTrue(listOf("prev", "next", "execute", "recipes").all { id -> view.screen.buttons.any { it.id == id } })
        assertEquals(base.rows.size, view.screen.rows.size)

        val canvas = CanvasDialogBuilder.canvas(view.screen, view.fields, view.tips, false)
        val parts = canvas.children().map { it as TextComponent }
        val fonts = parts.mapNotNull { it.font()?.asString() }.toSet()
        assertTrue(fonts.containsAll(listOf("winter:ui_slices", "winter:ui_space", "winter:ui_hitbox", "winter:ui_tiles")))
        assertEquals(base.rows.sumOf { it.size }, parts.count { it.font()?.value() == "ui_slices" })
        assertEquals(view.screen.buttons.size, parts.count { it.font()?.value() == "ui_hitbox" })
        assertTrue(parts.any { it.clickEvent() == ClickEvent.runCommand("/winter ui click craft execute") })
        // タイル 9 枚と、選択中の大きな絵。
        val tiles = parts.filter { it.font()?.value() == "ui_tiles" }.map { it.content().single().code }
        assertEquals(snapshot.cards.map { craftArt.getValue(it.extended.entry.id).tile }.toSet() +
            craftIcons.getValue("mochi_launcher").large, tiles.toSet())
        assertEquals(10, tiles.size)
        assertEquals(screens.getValue("craft").rows.size - 1, parts.count { it == Component.newline() })
    }

    @Test
    fun `全ページの全品目で行がはみ出さず選択内容が表示される`() {
        for (filter in CraftCategoryFilter.entries) for (number in 0 until page(filter).totalPages) {
            val snapshot = page(filter, number, level = 0, counts = emptyMap())
            for (card in snapshot.cards) {
                val view = render(snapshot, card.key)
                val entry = card.extended.entry
                assertEquals(card, view.card)
                assertEquals(CraftViewState(filter, number, card.key), view.state)
                assertTrue("${card.extended.title} ×${entry.resultAmount}" in texts(view), entry.id)
                for ((item, need) in entry.ingredients) {
                    assertTrue(item.displayName in texts(view), "${entry.id} ${item.name}")
                    assertTrue(view.fields.any { it.text == "0/$need" && it.color == 0xC04021 })
                }
                val level = view.fields.single { it.text.startsWith("${entry.requiredSkill.displayName}Lv.") }
                assertEquals(if (entry.requiredLevel == 0) 0x238452 else 0xA34027, level.color, entry.id)
                val description = view.fields.filter { it.row in 11..14 && it.x < 150 }.joinToString("") { it.text }
                assertTrue(description.endsWith(entry.description), "$description / ${entry.description}")
                assertLinesFit(view)
                for (field in view.fields.filter { it.tile == null }) {
                    assertTrue(field.x + HudLayout.estimateTextWidthPx(field.text) <= 280, field.text)
                }
            }
        }
    }

    @Test
    fun `豆まきマシンガンを含む全レシピのクラフト可否と消費が正しくページを維持する`() {
        for (filter in CraftCategoryFilter.entries) for (number in 0 until page(filter).totalPages) {
            for (card in page(filter, number).cards) {
                val entry = card.extended.entry
                val exact = entry.ingredients
                val ready = page(filter, number, counts = exact)
                val before = render(ready, card.key)
                assertEquals(CraftCheckResult.OK, before.card?.status)
                assertTrue((if (card.dish) "大鍋で作る" else "クラフト実行") in texts(before))
                val rest = requireNotNull(CraftingLogic.consumeFromCounts(exact, entry))
                assertTrue(rest.isEmpty(), entry.id)
                // 作成後は同じ状態のまま、減った所持数で描き直す。
                val state = before.state
                val after = RecipeCraftDialog.render(page(state.filter, state.page, counts = rest), state.selected,
                    allRecipes, rest)
                assertEquals(state, after.state)
                assertEquals(CraftCheckResult.MISSING_INGREDIENTS, after.card?.status)
                assertTrue((if (card.dish) "大鍋で作る" else "素材不足") in texts(after))
            }
        }
        val gun = allRecipes.single { it.entry.resultItem == ItemId.BEAN_MACHINE_GUN }
        assertEquals(CraftCategoryFilter.EQUIPMENT, CraftScreenLogic.categoryOf(gun.entry))
        assertFalse(CraftScreenLogic.isDish(gun.entry))
        val low = render(page(level = 1), CraftScreenLogic.keyOf(gun.entry))
        assertEquals(CraftCheckResult.INSUFFICIENT_LEVEL, low.card?.status)
        assertTrue(texts(low).containsAll(listOf("Lv不足", "技術Lv.2で解放（現Lv.1）")))
        val beans = allRecipes.single { it.entry.resultItem == ItemId.ROASTED_BEANS }
        assertTrue("福豆 ×64" in texts(render(page(), CraftScreenLogic.keyOf(beans.entry))))
    }

    @Test
    fun `料理は分量を満たすチームの料理レベルで判定し弾は自分のレベルで判定する`() {
        val snapshot = (0..3).flatMap {
            CraftScreenLogic.buildPage(allRecipes, CraftCategoryFilter.ALL, it, 3, 0, rich, rich, dishLevel = 3).cards
        }
        assertEquals(CraftCheckResult.OK, snapshot.single { it.extended.entry.id == "yosenabe" }.status)
        assertEquals(CraftCheckResult.INSUFFICIENT_LEVEL, snapshot.single { it.extended.entry.id == "fresh_mochi" }.status)
        // 食べ物はすべて大鍋へ案内し、工房で直接作れるのは技術クラフト 11 件と弾 3 件。
        assertTrue(snapshot.filter { it.extended.entry.resultItem.category == ItemCategory.FOOD }.all { it.dish })
        assertEquals(14, snapshot.count { !it.dish })
        assertTrue(snapshot.filter { it.dish }.all { RecipeBook.pageFor(it.extended.entry.id) != null })
    }

    @Test
    fun `設定で追加変更されたレシピも一覧に出て実際の内容を通常ホバーで表示する`() {
        val custom = ExtendedRecipeEntry(RecipeEntry(
            "festival_set", ItemId.OMAMORI, 2, SkillId.TECH, 1,
            listOf(ItemId.FIREWOOD, ItemId.SCRAP, ItemId.RICE, ItemId.BINCHOTAN, ItemId.OLD_COIN).associateWith { 1 },
            "特製の縁起物"), 10, "祭りの詰め合わせ")
        val changed = allRecipes.map {
            if (it.entry.id == "repair_kit") it.copy(entry = it.entry.copy(resultAmount = 7)) else it
        }
        val recipes = listOf(custom) + changed
        val snapshot = page(recipes = recipes)
        val view = render(snapshot, CraftScreenLogic.keyOf(custom.entry))
        assertTrue(texts(view).containsAll(listOf("祭りの詰め合わせ ×2", "特製の縁起物", "ほか2種類")))
        assertTrue(view.fields.any { it.tile == craftIcons.getValue("omamori").small })
        val slot = snapshot.cards.indexOfFirst { it.extended.entry.id == "repair_kit" }
        assertTrue("pick_$slot" in view.textHover)
        assertTrue("応急修復材 ×7" in view.tips.getValue("pick_$slot"))
        assertFalse("pick_${slot + 1}" in view.textHover)
        assertTrue(craftIcons.keys.containsAll(allRecipes.map { it.entry.resultItem.key }))
    }

    @Test
    fun `レシピ帳から戻ると該当レシピのページが開く`() {
        val current = CraftViewState(CraftCategoryFilter.EQUIPMENT, 0)
        val located = CraftScreenLogic.locate(allRecipes, current, "yosenabe")
        assertEquals(CraftCategoryFilter.ALL, located.filter)
        assertTrue(page(number = located.page).cards.any { it.key == located.selected })
        assertEquals(current, CraftScreenLogic.locate(allRecipes, current, "snow"))
        assertEquals(current, CraftScreenLogic.locate(allRecipes, current, ""))
    }

    @Test
    fun `固定ホバーに焼き込んだ技術レシピが同梱設定と一致する`() {
        val js = File("ui-src/hub.js").readText().replace("\r\n", "\n")
        val rows = JsonParser.parseString(js.substringAfter("const craftInfo=").substringBefore("\n// 標準設定。効果の |"))
            .asJsonArray.map { it.asJsonArray }
        val tech = allRecipes.filter { it.entry.requiredSkill == SkillId.TECH }
        assertEquals(tech.map { it.entry.id }, rows.map { it[0].asString })
        assertEquals(allRecipes.map { it.entry.id }.toSet(), craftArt.keys)
        for ((recipe, row) in tech.zip(rows)) {
            val entry = recipe.entry
            assertEquals(recipe.title, row[1].asString)
            assertEquals(entry.requiredLevel, row[3].asInt)
            assertEquals(entry.resultAmount, row[4].asInt)
            assertEquals(entry.description, row[6].asString.replace("|", ""))
            assertEquals(entry.ingredients.mapKeys { it.key.displayName },
                row[7].asJsonObject.entrySet().associate { it.key to it.value.asInt })
            for (line in row[6].asString.split('|') + row[5].asString) {
                assertTrue(HudLayout.estimateTextWidthPx(line) <= 120, line)
            }
        }
        assertNotNull(craftArt["bean_machine_gun"])
    }
}
