package jp.contest.winter.ui.dialog

import jp.contest.winter.api.ItemId
import jp.contest.winter.api.SkillId
import jp.contest.winter.skill.CraftCheckResult
import jp.contest.winter.skill.CraftingLogic
import jp.contest.winter.skill.ExtendedRecipeEntry
import jp.contest.winter.skill.RecipeConfig
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RecipeCraftDialogTest {

    private val allRecipes: List<ExtendedRecipeEntry> = run {
        val stream = requireNotNull(javaClass.classLoader.getResourceAsStream("config/recipes.yml"))
        val yaml = stream.reader(Charsets.UTF_8).use { YamlConfiguration.loadConfiguration(it) }
        RecipeConfig.read(yaml.get("cooking-recipes"), SkillId.COOKING, ::error) +
            RecipeConfig.read(yaml.get("tech-recipes"), SkillId.TECH, ::error)
    }

    @Test
    fun `全クラフトレシピがページ分割で漏れなく列挙されカテゴリ分類も完全一致する`() {
        val collected = CraftScreenLogic.collectRecipes(allRecipes, CraftCategoryFilter.ALL)
        assertEquals(14, collected.size)
        assertEquals(collected.size, collected.map { it.entry.id }.toSet().size)

        val equipCount = CraftScreenLogic.collectRecipes(allRecipes, CraftCategoryFilter.EQUIPMENT).size
        val consumableCount = CraftScreenLogic.collectRecipes(allRecipes, CraftCategoryFilter.CONSUMABLE).size
        assertEquals(collected.size, equipCount + consumableCount)

        val page0 = CraftScreenLogic.buildPage(allRecipes, CraftCategoryFilter.ALL, 0, 2, 1, emptyMap(), emptyMap())
        val page1 = CraftScreenLogic.buildPage(allRecipes, CraftCategoryFilter.ALL, 1, 2, 1, emptyMap(), emptyMap())
        val page2 = CraftScreenLogic.buildPage(allRecipes, CraftCategoryFilter.ALL, 2, 2, 1, emptyMap(), emptyMap())

        assertEquals(3, page0.totalPages)
        assertEquals(6, page0.cards.size)
        assertEquals(6, page1.cards.size)
        assertEquals(2, page2.cards.size)

        val enumeratedIds = (page0.cards + page1.cards + page2.cards).map { it.extended.entry.id }
        assertEquals(collected.map { it.entry.id }, enumeratedIds)
    }

    @Test
    fun `豆まきマシンガンが一覧に含まれレベル・素材判定と消費が正しく機能する`() {
        val collected = CraftScreenLogic.collectRecipes(allRecipes, CraftCategoryFilter.ALL)
        val beanGunExt = collected.firstOrNull { it.entry.resultItem == ItemId.BEAN_MACHINE_GUN }
        assertNotNull(beanGunExt)
        val beanGun = beanGunExt!!.entry
        assertEquals("bean_machine_gun", beanGun.id)
        assertEquals(SkillId.TECH, beanGun.requiredSkill)
        assertEquals(2, beanGun.requiredLevel)
        assertEquals(60, beanGunExt.expReward)

        val enoughMaterials = mapOf(
            ItemId.FIREWOOD to 4,
            ItemId.SCRAP to 6,
            ItemId.SNOW_VEGETABLE to 2
        )
        val lowLevelSnap = CraftScreenLogic.buildPage(
            allRecipes, CraftCategoryFilter.EQUIPMENT, 0, techLevel = 1, cookingLevel = 0,
            techCounts = enoughMaterials, cookingCounts = emptyMap(), pageSize = 20
        )
        val lowLevelCard = lowLevelSnap.cards.first { it.extended.entry.id == "bean_machine_gun" }
        assertEquals(CraftCheckResult.INSUFFICIENT_LEVEL, lowLevelCard.status)
        assertEquals("レベル不足", lowLevelCard.statusLabel)

        val shortMatSnap = CraftScreenLogic.buildPage(
            allRecipes, CraftCategoryFilter.EQUIPMENT, 0, techLevel = 2, cookingLevel = 0,
            techCounts = mapOf(ItemId.FIREWOOD to 4, ItemId.SCRAP to 5, ItemId.SNOW_VEGETABLE to 2),
            cookingCounts = emptyMap(), pageSize = 20
        )
        val shortMatCard = shortMatSnap.cards.first { it.extended.entry.id == "bean_machine_gun" }
        assertEquals(CraftCheckResult.MISSING_INGREDIENTS, shortMatCard.status)
        assertEquals("素材不足", shortMatCard.statusLabel)

        val okSnap = CraftScreenLogic.buildPage(
            allRecipes, CraftCategoryFilter.EQUIPMENT, 0, techLevel = 2, cookingLevel = 0,
            techCounts = enoughMaterials, cookingCounts = emptyMap(), pageSize = 20
        )
        val okCard = okSnap.cards.first { it.extended.entry.id == "bean_machine_gun" }
        assertEquals(CraftCheckResult.OK, okCard.status)
        assertEquals("クラフト可能", okCard.statusLabel)
        assertTrue(okCard.levelSatisfied)
        assertTrue(okCard.ingredients.all { it.satisfied })

        val afterConsume = CraftingLogic.consumeFromCounts(enoughMaterials, beanGun)
        assertNotNull(afterConsume)
        assertTrue(afterConsume!!.isEmpty())
    }
}
