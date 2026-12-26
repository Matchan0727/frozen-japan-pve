package jp.contest.winter.skill

import jp.contest.winter.api.ItemId
import jp.contest.winter.api.RecipeEntry
import jp.contest.winter.api.SkillId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SkillAndRecipeLogicTest {

    private val sampleRecipes = listOf(
        ExtendedRecipeEntry(
            RecipeEntry(
                id = "tonjiru",
                resultItem = ItemId.TONJIRU,
                resultAmount = 1,
                requiredSkill = SkillId.COOKING,
                requiredLevel = 1,
                ingredients = mapOf(ItemId.SNOW_VEGETABLE to 2, ItemId.FIREWOOD to 1),
                description = "豚汁"
            ),
            expReward = 45
        ),
        ExtendedRecipeEntry(
            RecipeEntry(
                id = "supreme_nabe",
                resultItem = ItemId.SUPREME_NABE,
                resultAmount = 1,
                requiredSkill = SkillId.COOKING,
                requiredLevel = 3,
                ingredients = mapOf(ItemId.SNOW_VEGETABLE to 2, ItemId.FIREWOOD to 1, ItemId.SCRAP to 1),
                description = "極上鍋"
            ),
            expReward = 90
        ),
        ExtendedRecipeEntry(
            RecipeEntry(
                id = "roasted_mochi",
                resultItem = ItemId.ROASTED_MOCHI,
                resultAmount = 6,
                requiredSkill = SkillId.COOKING,
                requiredLevel = 1,
                ingredients = mapOf(ItemId.FRESH_MOCHI to 1, ItemId.FIREWOOD to 1),
                description = "焼き餅弾"
            ),
            expReward = 45
        ),
        ExtendedRecipeEntry(
            RecipeEntry(
                id = "zunda_mochi",
                resultItem = ItemId.ZUNDA_MOCHI,
                resultAmount = 3,
                requiredSkill = SkillId.COOKING,
                requiredLevel = 1,
                ingredients = mapOf(ItemId.FRESH_MOCHI to 2, ItemId.SNOW_VEGETABLE to 1),
                description = "ずんだ餅弾"
            ),
            expReward = 45
        ),
        ExtendedRecipeEntry(
            RecipeEntry(
                id = "mochi_launcher",
                resultItem = ItemId.MOCHI_LAUNCHER,
                resultAmount = 1,
                requiredSkill = SkillId.TECH,
                requiredLevel = 2,
                ingredients = mapOf(ItemId.FIREWOOD to 2, ItemId.SCRAP to 4),
                description = "お餅ランチャー"
            ),
            expReward = 70
        )
    )

    @Test
    fun `cooking recipe matches regardless of ingredient order`() {
        val matched = RecipeMatcher.matchCookingRecipe(
            listOf(ItemId.FIREWOOD, ItemId.SNOW_VEGETABLE, ItemId.SNOW_VEGETABLE),
            sampleRecipes
        )
        assertNotNull(matched)
        assertEquals("tonjiru", matched?.entry?.id)
        assertEquals(ItemId.TONJIRU, matched?.entry?.resultItem)
    }

    @Test
    fun `unmatched cooking combination returns null for yaminabe fallback`() {
        val matched = RecipeMatcher.matchCookingRecipe(
            listOf(ItemId.SCRAP, ItemId.SCRAP, ItemId.SCRAP),
            sampleRecipes
        )
        assertNull(matched)
    }

    @Test
    fun `skill exp handles single and multiple level ups`() {
        val thresholds = listOf(0, 20, 55, 110, 190, 300)
        for (skill in SkillId.entries) {
            val initial = SkillExpLogic.defaultProgress(skill)
            assertEquals(0, initial.level)
            assertEquals(initial, SkillExpLogic.addExp(initial, -1).first)
            for (level in 1..5) {
                val threshold = thresholds[level]
                val interval = threshold - thresholds[level - 1]
                val before = SkillExpLogic.addExp(initial, threshold - 1).first
                assertEquals(level - 1, before.level)
                assertEquals(interval - 1, before.currentExp)
                assertEquals(interval, before.nextLevelExp)
                assertEquals((interval - 1.0) / interval, SkillExpLogic.progressRatio(before))
                val (after, gained) = SkillExpLogic.addExp(before, 1)
                assertEquals(level, after.level)
                assertEquals(0, after.currentExp)
                assertEquals(1, gained)
            }
            val (updated, gained) = SkillExpLogic.addExp(initial, 135)
            assertEquals(3, gained)
            assertEquals(25, updated.currentExp)
            assertEquals(80, updated.nextLevelExp)
        }
    }

    @Test
    fun `large configured experience cannot wrap the current experience below zero`() {
        val initial = SkillExpLogic.defaultProgress(SkillId.COOKING)
        val before = SkillExpLogic.addExp(initial, 298).first
        val (updated, gained) = SkillExpLogic.addExp(before, Int.MAX_VALUE)
        assertEquals(1, gained)
        assertEquals(5, updated.level)
        assertEquals(0, updated.currentExp)
        assertEquals(0, updated.nextLevelExp)
        assertEquals(1.0, SkillExpLogic.progressRatio(updated))
        assertEquals(2, SkillExpLogic.gainedExp(before, updated))
        assertEquals(updated to 0, SkillExpLogic.addExp(updated, 30))
    }

    @Test
    fun `tech craft checks level and material shortages`() {
        val launcher = sampleRecipes.first { it.entry.id == "mochi_launcher" }.entry

        assertEquals(
            CraftCheckResult.INSUFFICIENT_LEVEL,
            CraftingLogic.checkCraft(1, mapOf(ItemId.FIREWOOD to 5, ItemId.SCRAP to 5), launcher)
        )
        assertEquals(
            CraftCheckResult.MISSING_INGREDIENTS,
            CraftingLogic.checkCraft(2, mapOf(ItemId.FIREWOOD to 2, ItemId.SCRAP to 3), launcher)
        )
        assertEquals(
            CraftCheckResult.OK,
            CraftingLogic.checkCraft(2, mapOf(ItemId.FIREWOOD to 2, ItemId.SCRAP to 5), launcher)
        )
    }

    @Test
    fun `tech craft consumes exact ingredients or returns null`() {
        val launcher = sampleRecipes.first { it.entry.id == "mochi_launcher" }.entry

        val after = CraftingLogic.consumeFromCounts(
            mapOf(ItemId.FIREWOOD to 2, ItemId.SCRAP to 6),
            launcher
        )
        assertEquals(mapOf(ItemId.SCRAP to 2), after)

        assertNull(
            CraftingLogic.consumeFromCounts(
                mapOf(ItemId.FIREWOOD to 1, ItemId.SCRAP to 6),
                launcher
            )
        )
    }

    @Test
    fun `roasted mochi cooking recipe matches fresh mochi and firewood`() {
        val matched = RecipeMatcher.matchCookingRecipe(
            listOf(ItemId.FIREWOOD, ItemId.FRESH_MOCHI),
            sampleRecipes
        )
        assertNotNull(matched)
        assertEquals("roasted_mochi", matched?.entry?.id)
        assertEquals(ItemId.ROASTED_MOCHI, matched?.entry?.resultItem)
    }

    @Test
    fun `zunda mochi cooking recipe matches two fresh mochi and one snow vegetable`() {
        val matched = RecipeMatcher.matchCookingRecipe(
            listOf(ItemId.FRESH_MOCHI, ItemId.SNOW_VEGETABLE, ItemId.FRESH_MOCHI),
            sampleRecipes
        )
        assertNotNull(matched)
        assertEquals("zunda_mochi", matched?.entry?.id)
        assertEquals(ItemId.ZUNDA_MOCHI, matched?.entry?.resultItem)
    }

    @Test
    fun `merge missing default recipes appends kotatsu trap and keeps existing overrides`() {
        val customLauncher = ExtendedRecipeEntry(
            RecipeEntry(
                id = "mochi_launcher",
                resultItem = ItemId.MOCHI_LAUNCHER,
                resultAmount = 1,
                requiredSkill = SkillId.TECH,
                requiredLevel = 3,
                ingredients = mapOf(ItemId.FIREWOOD to 4, ItemId.SCRAP to 6),
                description = "カスタムお餅ランチャー"
            ),
            expReward = 120
        )
        val kotatsuDefault = ExtendedRecipeEntry(
            RecipeEntry(
                id = "kotatsu_trap",
                resultItem = ItemId.KOTATSU_TRAP,
                resultAmount = 1,
                requiredSkill = SkillId.TECH,
                requiredLevel = 2,
                ingredients = mapOf(ItemId.FIREWOOD to 3, ItemId.SCRAP to 2, ItemId.WINTER_COAT_T1 to 1),
                description = "魔性のこたつ"
            ),
            expReward = 65
        )
        val (merged, addedIds) = RecipeMatcher.mergeMissingDefaultRecipes(
            loaded = listOf(customLauncher),
            defaults = listOf(
                sampleRecipes.first { it.entry.id == "mochi_launcher" },
                kotatsuDefault
            )
        )

        assertEquals(listOf("kotatsu_trap"), addedIds)
        assertEquals(2, merged.size)
        assertEquals(3, merged.first { it.entry.id == "mochi_launcher" }.entry.requiredLevel)
        assertEquals(ItemId.KOTATSU_TRAP, merged.first { it.entry.id == "kotatsu_trap" }.entry.resultItem)
    }
}
