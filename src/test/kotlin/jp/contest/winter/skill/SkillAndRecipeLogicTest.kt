package jp.contest.winter.skill

import jp.contest.winter.api.ItemId
import jp.contest.winter.api.RecipeEntry
import jp.contest.winter.api.SkillId
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.assertArrayEquals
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
    fun `skill exp handles single and multiple level ups independently per skill`() {
        val tables = mapOf(
            SkillId.COOKING to listOf(0, 20, 55, 110, 190, 300),
            SkillId.TECH to listOf(0, 100, 280, 550, 950, 1500)
        )
        for ((skill, thresholds) in tables) {
            val initial = SkillExpLogic.defaultProgress(skill)
            assertEquals(0, initial.level)
            assertEquals(thresholds[1], initial.nextLevelExp)
            assertEquals(initial, SkillExpLogic.addExp(initial, -1).first)
            for (level in 1..5) {
                val threshold = thresholds[level]
                val interval = threshold - thresholds[level - 1]
                val before = SkillExpLogic.addExp(initial, threshold - 1).first
                assertEquals(level - 1, before.level)
                assertEquals(interval - 1, before.currentExp)
                assertEquals(interval, before.nextLevelExp)
                assertEquals((interval - 1.0) / interval, SkillExpLogic.progressRatio(before), 1e-9)
                val (after, gained) = SkillExpLogic.addExp(before, 1)
                assertEquals(level, after.level)
                assertEquals(0, after.currentExp)
                assertEquals(1, gained)
            }
        }

        // 同じXP付与でも料理と技術で独立したテーブルが適用されること
        val (cookingAt100, cookingLevels) = SkillExpLogic.addExp(SkillExpLogic.defaultProgress(SkillId.COOKING), 100)
        val (techAt100, techLevels) = SkillExpLogic.addExp(SkillExpLogic.defaultProgress(SkillId.TECH), 100)
        assertEquals(2, cookingLevels)
        assertEquals(2, cookingAt100.level)
        assertEquals(45, cookingAt100.currentExp)
        assertEquals(55, cookingAt100.nextLevelExp)

        assertEquals(1, techLevels)
        assertEquals(1, techAt100.level)
        assertEquals(0, techAt100.currentExp)
        assertEquals(180, techAt100.nextLevelExp)

        val (techJump, techJumpLevels) = SkillExpLogic.addExp(SkillExpLogic.defaultProgress(SkillId.TECH), 600)
        assertEquals(3, techJumpLevels)
        assertEquals(50, techJump.currentExp)
        assertEquals(400, techJump.nextLevelExp)
        assertEquals(50.0 / 400.0, SkillExpLogic.progressRatio(techJump), 1e-9)
    }

    @Test
    fun `large configured experience cannot wrap the current experience below zero`() {
        val cookingInit = SkillExpLogic.defaultProgress(SkillId.COOKING)
        val cookingBefore = SkillExpLogic.addExp(cookingInit, 298).first
        val (cookingMax, cookingGained) = SkillExpLogic.addExp(cookingBefore, Int.MAX_VALUE)
        assertEquals(1, cookingGained)
        assertEquals(5, cookingMax.level)
        assertEquals(0, cookingMax.currentExp)
        assertEquals(0, cookingMax.nextLevelExp)
        assertEquals(1.0, SkillExpLogic.progressRatio(cookingMax))
        assertEquals(2, SkillExpLogic.gainedExp(cookingBefore, cookingMax))
        assertEquals(cookingMax to 0, SkillExpLogic.addExp(cookingMax, 30))

        val techInit = SkillExpLogic.defaultProgress(SkillId.TECH)
        val techBefore = SkillExpLogic.addExp(techInit, 1495).first
        val (techMax, techGained) = SkillExpLogic.addExp(techBefore, Int.MAX_VALUE)
        assertEquals(1, techGained)
        assertEquals(5, techMax.level)
        assertEquals(0, techMax.currentExp)
        assertEquals(0, techMax.nextLevelExp)
        assertEquals(1.0, SkillExpLogic.progressRatio(techMax))
        assertEquals(5, SkillExpLogic.gainedExp(techBefore, techMax))
    }

    @Test
    fun `skill xp yaml config parses custom tables and falls back on invalid values`() {
        val yaml = YamlConfiguration()
        yaml.set("level-thresholds.cooking", listOf(15, 40, 90))
        yaml.set("level-thresholds.tech", listOf(120, 300, 600, 1000, 1600))
        yaml.set("tech-xp.harvest.log", 2)
        yaml.set("tech-xp.harvest.coal-ore", 3)
        yaml.set("tech-xp.harvest.iron-ore", 4)
        yaml.set("tech-xp.harvest.yunohana", 7)
        yaml.set("tech-xp.supply.firewood", 6)
        yaml.set("tech-xp.supply.hearth-upgrade-bonus", 40)
        yaml.set("tech-xp.defense-placement", 12)

        val warnings = mutableListOf<String>()
        val config = SkillXpConfig.fromYaml(yaml, warnings::add)
        assertTrue(warnings.isEmpty())
        assertArrayEquals(intArrayOf(0, 15, 40, 90), config.cookingCumulativeExp)
        assertArrayEquals(intArrayOf(0, 120, 300, 600, 1000, 1600), config.techCumulativeExp)
        assertEquals(HarvestTechXpConfig(log = 2, coalOre = 3, ironOre = 4, yunohana = 7), config.harvest)
        assertEquals(6, config.supply.firewood)
        assertEquals(40, config.supply.hearthUpgradeBonus)
        assertEquals(12, config.defensePlacement)

        val invalid = YamlConfiguration()
        invalid.set("level-thresholds.tech", listOf(100, 90, 200))
        invalid.set("tech-xp.harvest.log", -5)
        val invalidWarnings = mutableListOf<String>()
        val fallback = SkillXpConfig.fromYaml(invalid, invalidWarnings::add)
        assertEquals(2, invalidWarnings.size)
        assertArrayEquals(SkillXpConfig.DEFAULT_TECH_CUMULATIVE_EXP, fallback.techCumulativeExp)
        assertEquals(SkillXpConfig.DEFAULT.harvest.log, fallback.harvest.log)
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
