package jp.contest.winter.cooking

import jp.contest.winter.api.ItemId
import jp.contest.winter.api.SkillId
import jp.contest.winter.skill.NabeIngredients
import jp.contest.winter.skill.RecipeConfig
import jp.contest.winter.skill.RecipeMatcher
import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class NabeVarietyTest {
    private val recipes = requireNotNull(javaClass.classLoader.getResourceAsStream("config/recipes.yml"))
        .reader(Charsets.UTF_8).use { YamlConfiguration.loadConfiguration(it) }
        .let { RecipeConfig.read(it.get("cooking-recipes"), SkillId.COOKING) { warning -> error(warning) } }

    private fun cook(vararg items: ItemId, level: Int = 3): NabeDish {
        val state = NabeState("pot")
        state.addIngredients(items.toList())
        state.forceComplete { RecipeMatcher.matchCookingRecipe(it, recipes, level) }
        return requireNotNull(state.takeDish())
    }

    @Test
    fun `新しい鍋が完成し、チームで分けられる量になる`() {
        val expected = mapOf(
            "力餅雑煮" to listOf(ItemId.FRESH_MOCHI, ItemId.FRESH_MOCHI, ItemId.SNOW_VEGETABLE, ItemId.FIREWOOD),
            "ずんだ汁粉" to listOf(ItemId.ZUNDA_MOCHI, ItemId.ZUNDA_MOCHI, ItemId.FIREWOOD),
            "豆ご飯おにぎり" to listOf(ItemId.RICE, ItemId.ROASTED_BEANS, ItemId.WILD_MUSHROOM),
            "節分豆鍋" to listOf(ItemId.ROASTED_BEANS, ItemId.ROASTED_BEANS, ItemId.SNOW_VEGETABLE, ItemId.FIREWOOD),
            "餅巾着おでん" to listOf(ItemId.ROASTED_MOCHI, ItemId.SNOW_VEGETABLE, ItemId.SNOW_VEGETABLE, ItemId.FIREWOOD),
            "雪見ちゃんこ鍋" to listOf(ItemId.BEAR_MEAT, ItemId.RIVER_FISH, ItemId.SNOW_VEGETABLE, ItemId.FRESH_MOCHI)
        )
        for ((title, items) in expected) {
            val dish = cook(*items.toTypedArray())
            assertEquals(title, dish.title)
            assertTrue(requireNotNull(dish.recipe).entry.resultAmount in 4..6, title)
            assertEquals("→ $title", NabeRecipeLogic.prediction(items, recipes, 3).lineSequence().first())
        }
    }

    @Test
    fun `具が3種類以上の自由な組み合わせは5人前のごった煮鍋になる`() {
        val items = arrayOf(ItemId.ROASTED_SWEET_POTATO, ItemId.BEAR_MEAT, ItemId.ZUNDA_MOCHI, ItemId.SCRAP)
        val dish = cook(*items)
        assertNull(dish.recipe)
        assertEquals("ごった煮鍋", dish.title)
        assertEquals(5, dish.fallback.servings)
        assertEquals("→ ごった煮鍋", NabeRecipeLogic.prediction(items.toList(), recipes, 3).lineSequence().first())
    }

    @Test
    fun `具が少ない闇鍋は少なめで、必ず1人前以上できる`() {
        assertEquals(NabeFallback(false, 1), cook(ItemId.SCRAP).fallback)
        assertEquals(NabeFallback(false, 1), cook(ItemId.SCRAP, ItemId.FIREWOOD, ItemId.RICE).fallback)
        assertEquals(NabeFallback(false, 5), cook(ItemId.RICE, ItemId.RICE, ItemId.RICE, ItemId.RICE).fallback)
        assertEquals("温かい闇鍋", cook(ItemId.SCRAP).title)
    }

    @Test
    fun `敵の食材とバニラの食べ物を広く受け付ける`() {
        for (item in listOf(ItemId.BEAR_MEAT, ItemId.RIVER_FISH, ItemId.SNOW_VEGETABLE, ItemId.WILD_MUSHROOM, ItemId.RICE,
            ItemId.FRESH_MOCHI, ItemId.ROASTED_MOCHI, ItemId.ZUNDA_MOCHI, ItemId.ROASTED_BEANS, ItemId.GRILLED_FISH,
            ItemId.YAMA_ONIGIRI, ItemId.KUMA_KUSHI, ItemId.AMAZAKE)) {
            assertEquals(item, NabeIngredients.resolve(item, item.baseMaterial), item.key)
            assertTrue(NabeIngredients.isEdible(item), item.key)
        }
        for (material in listOf(Material.COOKED_BEEF, Material.COOKED_COD, Material.BAKED_POTATO, Material.CARROT,
            Material.WHEAT, Material.APPLE, Material.MELON_SLICE, Material.KELP, Material.EGG))
            assertNotNull(NabeIngredients.resolve(null, material), material.name)
        assertFalse(NabeIngredients.isEdible(ItemId.FIREWOOD))
        assertFalse(NabeIngredients.isEdible(ItemId.SCRAP))
    }
}
