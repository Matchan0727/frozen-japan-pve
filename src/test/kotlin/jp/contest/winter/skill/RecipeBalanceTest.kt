package jp.contest.winter.skill

import jp.contest.winter.api.ItemCategory
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.SkillId
import jp.contest.winter.combat.EnemyLoot
import jp.contest.winter.combat.EnemyProfile
import jp.contest.winter.cooking.MochiUsuConfig
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import kotlin.random.Random

class RecipeBalanceTest {
    private val yaml = requireNotNull(javaClass.classLoader.getResourceAsStream("config/recipes.yml"))
        .reader(Charsets.UTF_8).use { YamlConfiguration.loadConfiguration(it) }
    private val cooking = RecipeConfig.read(yaml.get("cooking-recipes"), SkillId.COOKING) { error(it) }
    private val tech = RecipeConfig.read(yaml.get("tech-recipes"), SkillId.TECH) { error(it) }
    private val all = cooking + tech
    private fun recipe(id: String) = all.single { it.entry.id == id }.entry

    @Test
    fun `福豆は一度に64個作れる`() {
        assertEquals(ItemId.ROASTED_BEANS, recipe("roasted_beans").resultItem)
        assertEquals(64, recipe("roasted_beans").resultAmount)
        assertEquals(1, recipe("roasted_beans").requiredLevel)
    }

    @Test
    fun `餅は12から24個、料理は3から6個まとめて作れる`() {
        for (extended in cooking) {
            val entry = extended.entry
            val range = if (entry.resultItem.category == ItemCategory.AMMO) 12..24 else 3..6
            assertTrue(entry.resultAmount in range, "${entry.id}: ${entry.resultAmount}")
        }
    }

    @Test
    fun `全レシピの素材・出力・レベルが妥当な範囲にある`() {
        assertEquals(all.size, all.map { it.entry.id }.toSet().size)
        for (extended in all) {
            val entry = extended.entry
            assertTrue(entry.requiredLevel in 0..3, entry.id)
            assertTrue(entry.resultAmount in 1..64, entry.id)
            assertTrue(entry.ingredients.isNotEmpty() && entry.ingredients.values.all { it in 1..8 }, entry.id)
            assertTrue(entry.ingredients.values.sum() <= if (entry.requiredSkill == SkillId.COOKING) 4 else 16, entry.id)
            assertFalse(entry.resultItem in entry.ingredients, entry.id)
            assertTrue(extended.expReward >= 0, entry.id)
            if (entry.requiredSkill == SkillId.COOKING)
                assertTrue(entry.ingredients.keys.all { NabeIngredients.resolve(it, it.baseMaterial) == it }, entry.id)
        }
    }

    @Test
    fun `序盤の装備はLv1、中盤の装備はLv2で、必要数は野盗数体分に収まる`() {
        for (id in listOf("winter_coat_t1", "mochi_launcher", "hand_warmer")) assertEquals(1, recipe(id).requiredLevel, id)
        for (id in listOf("winter_coat_t2", "bean_machine_gun")) assertEquals(2, recipe(id).requiredLevel, id)
        val loot = EnemyLoot.bundled.getValue(EnemyProfile.BANDIT)
        val scrap = (0 until 1_000).map { seed ->
            loot.roll(Random(seed)).filter { it.item == ItemId.SCRAP }.sumOf { it.amount }
        }.average()
        assertTrue(recipe("winter_coat_t1").ingredients.getValue(ItemId.SCRAP) <= scrap * 2)
        assertTrue(recipe("bean_machine_gun").ingredients.getValue(ItemId.SCRAP) <= scrap * 4)
    }

    @Test
    fun `臼・大鍋・工房を往復して素材を増やし続けることはできない`() {
        val usu = MochiUsuConfig.read(yaml, yaml) { error(it) }
        val edges = all.flatMap { r -> r.entry.ingredients.keys.map { it to r.entry.resultItem } } +
            usu.flatMap { r -> r.inputs.mapNotNull { it.item }.map { it to r.product.item } }
        val next = edges.groupBy({ it.first }, { it.second })
        fun reach(from: ItemId, path: Set<ItemId>) {
            assertFalse(from in path, "循環: $path -> $from")
            next[from].orEmpty().toSet().forEach { reach(it, path + from) }
        }
        next.keys.forEach { reach(it, emptySet()) }
    }
}
