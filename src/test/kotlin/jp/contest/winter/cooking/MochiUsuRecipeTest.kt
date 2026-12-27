package jp.contest.winter.cooking

import jp.contest.winter.api.ItemId
import jp.contest.winter.skill.NabeIngredients
import org.bukkit.Material
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class MochiUsuRecipeTest {
    private val bundled = requireNotNull(javaClass.classLoader.getResourceAsStream("config/recipes.yml"))
        .reader(Charsets.UTF_8).use { YamlConfiguration.loadConfiguration(it) }
    private val recipes = MochiUsuConfig.read(bundled, bundled) { error(it) }

    private fun find(item: ItemId, roast: Boolean = false) =
        MochiUsuLogic.find(recipes, item, item.baseMaterial, NabeIngredients.resolve(item, item.baseMaterial), roast)
    private fun find(material: Material, roast: Boolean = false) =
        MochiUsuLogic.find(recipes, null, material, NabeIngredients.resolve(null, material), roast)

    @Test
    fun `ゲーム内の食材・餅・豆を臼でつける`() {
        val expected = mapOf(
            ItemId.RICE to ItemId.FRESH_MOCHI, ItemId.SNOW_VEGETABLE to ItemId.FRESH_MOCHI,
            ItemId.ROASTED_SWEET_POTATO to ItemId.FRESH_MOCHI, ItemId.YAMA_ONIGIRI to ItemId.ROASTED_MOCHI,
            ItemId.ROASTED_BEANS to ItemId.ZUNDA_MOCHI, ItemId.FRESH_MOCHI to ItemId.ZUNDA_MOCHI,
            ItemId.ROASTED_MOCHI to ItemId.ZUNDA_MOCHI, ItemId.WILD_MUSHROOM to ItemId.OZONI,
            ItemId.RIVER_FISH to ItemId.OZONI, ItemId.BEAR_MEAT to ItemId.OZONI
        )
        for ((input, result) in expected) assertEquals(result, find(input)?.product?.item, input.key)
        for (item in listOf(ItemId.SCRAP, ItemId.OLD_COIN, ItemId.WINTER_COAT_T1)) assertNull(find(item), item.key)
    }

    @Test
    fun `バニラの作物と甘味も使え、具体的な指定を読み替えより優先する`() {
        assertEquals(ItemId.FRESH_MOCHI, find(Material.WHEAT)?.product?.item)
        assertEquals(ItemId.ROASTED_BEANS, find(Material.COCOA_BEANS)?.product?.item)
        assertEquals(ItemId.ZUNDA_MOCHI, find(Material.SUGAR)?.product?.item)
        assertEquals(ItemId.ZUNDA_MOCHI, find(Material.APPLE)?.product?.item)
        assertEquals(ItemId.FRESH_MOCHI, find(Material.CARROT)?.product?.item)
        assertEquals(ItemId.OZONI, find(Material.COD)?.product?.item)
        assertNull(find(Material.DIRT))
    }

    @Test
    fun `スニークすると炒り豆と焼き餅になる`() {
        assertEquals(ItemId.ROASTED_BEANS, find(ItemId.SNOW_VEGETABLE, true)?.product?.item)
        assertEquals(ItemId.ROASTED_MOCHI, find(ItemId.RICE, true)?.product?.item)
        assertEquals(ItemId.ROASTED_MOCHI, find(ItemId.FRESH_MOCHI, true)?.product?.item)
        assertNull(find(ItemId.BEAR_MEAT, true))
    }

    @Test
    fun `餅は8から16個、豆は24から32個にまとまる`() {
        for (recipe in recipes) {
            val range = when (recipe.product.item) {
                ItemId.ROASTED_BEANS -> 24..32
                ItemId.OZONI -> 4..6
                else -> 8..16
            }
            assertTrue(recipe.product.amount.first in range && recipe.product.amount.last in range, recipe.guide)
        }
    }

    @Test
    fun `成績に応じて完成数が最低から最高まで増える`() {
        val state = MochiUsuState()
        state.start(0, MochiUsuProduct(ItemId.ROASTED_BEANS, 24..32, 18))
        assertEquals(24, state.completedAmount)
        assertEquals(ItemId.ROASTED_BEANS, state.product.item)
        state.reset()
        assertEquals(ItemId.FRESH_MOCHI, state.product.item)
        assertEquals(8, state.completedAmount)
    }

    @Test
    fun `一覧には全レシピの材料と完成品が載る`() {
        val guide = MochiUsuLogic.fullGuide(recipes).joinToString("\n")
        for (recipe in recipes) {
            assertTrue(recipe.guide in guide)
            // バニラ素材の名前が英語のまま出ていないこと。
            assertFalse(Regex("[a-z]").containsMatchIn(recipe.guide), recipe.guide)
        }
        assertTrue(ItemId.RICE.displayName in MochiUsuLogic.shortGuide(recipes))
    }

    @Test
    fun `recipesのない旧設定は指定の材料とXP換算を引き継ぐ`() {
        val old = YamlConfiguration().apply {
            set("mochi-usu.ingredient", "OLD_COIN")
            set("mochi-usu.exp-reward", 35)
        }
        val read = MochiUsuConfig.read(old, bundled) { error(it) }
        assertEquals(recipes.size + 1, read.size)
        assertEquals(ItemId.OLD_COIN, read.first().inputs.single().item)
        assertTrue(read.all { it.product.expReward == 18 })
    }

    @Test
    fun `不正な行だけを飛ばし、全滅なら標準の一覧を使う`() {
        fun read(vararg rows: Map<String, Any>): Pair<List<MochiUsuRecipe>, List<String>> {
            val warnings = mutableListOf<String>()
            val yaml = YamlConfiguration().apply { set("mochi-usu.recipes", rows.toList()) }
            return MochiUsuConfig.read(yaml, bundled) { warnings += it } to warnings
        }
        val good = mapOf("input" to listOf("RICE", "NOPE"), "result" to "FRESH_MOCHI", "amount" to "8-16")
        val (kept, warnings) = read(good, good + ("amount" to "9-3"), good + ("result" to "NOPE"), good + ("count" to 0))
        assertEquals(1, kept.size)
        assertEquals(7, warnings.size)
        assertEquals(recipes.map { it.product.item }, read(good + ("amount" to 99)).first.map { it.product.item })
    }
}
