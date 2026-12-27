package jp.contest.winter.skill

import jp.contest.winter.api.ItemId
import jp.contest.winter.api.SkillId
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class SkillUnlockTest {
    @Test
    fun `bundled recipes unlock at their configured level and only for their skill`() {
        val stream = requireNotNull(javaClass.classLoader.getResourceAsStream("config/recipes.yml"))
        val yaml = stream.reader(Charsets.UTF_8).use { YamlConfiguration.loadConfiguration(it) }
        val recipes = RecipeConfig.read(yaml.get("cooking-recipes"), SkillId.COOKING, ::error) +
            RecipeConfig.read(yaml.get("tech-recipes"), SkillId.TECH, ::error)
        val tech = RecipeMatcher.newlyUnlocked(recipes, SkillId.TECH, 1, 2)
        assertEquals(setOf(2), tech.keys)
        assertTrue(ItemId.WINTER_COAT_T2.displayName in tech.getValue(2))
        assertFalse(ItemId.MOCHI_LAUNCHER.displayName in tech.getValue(2))
        assertTrue(ItemId.BEAN_MACHINE_GUN.displayName in tech.getValue(2))
        assertFalse(ItemId.HAND_WARMER.displayName in tech.getValue(2))
        assertFalse(ItemId.ODEN.displayName in tech.getValue(2))
        assertTrue(recipes.filter { it.entry.requiredSkill == SkillId.TECH }.all { it.expReward in 25..60 })

        val cooking = RecipeMatcher.newlyUnlocked(recipes, SkillId.COOKING, 0, 3)
        assertEquals(setOf(1, 2, 3), cooking.keys)
        assertTrue(ItemId.ODEN.displayName in cooking.getValue(2))
        assertTrue("節分豆鍋" in cooking.getValue(2))
        assertTrue(ItemId.SUPREME_NABE.displayName in cooking.getValue(3))
        assertTrue(ItemId.ROASTED_SWEET_POTATO.displayName !in cooking.values.flatten())
        assertNotNull(RecipeMatcher.matchCookingRecipe(listOf(ItemId.SNOW_VEGETABLE), recipes, 0))
        assertTrue(RecipeMatcher.newlyUnlocked(recipes, SkillId.TECH, 3, 5).isEmpty())
    }
}
