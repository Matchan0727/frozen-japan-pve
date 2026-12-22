package jp.contest.winter.cooking

import jp.contest.winter.api.ItemId
import jp.contest.winter.api.RecipeEntry
import jp.contest.winter.api.SkillId
import jp.contest.winter.skill.ExtendedRecipeEntry
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NabeStateTest {

    private val tonjiru = ExtendedRecipeEntry(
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
    )

    @Test
    fun `max 4 ingredients can be added`() {
        val state = NabeState("nabe_main")
        assertTrue(state.addIngredient(ItemId.SNOW_VEGETABLE))
        assertTrue(state.addIngredient(ItemId.SNOW_VEGETABLE))
        assertTrue(state.addIngredient(ItemId.FIREWOOD))
        assertTrue(state.addIngredient(ItemId.SCRAP))
        assertFalse(state.addIngredient(ItemId.SNOW_VEGETABLE))
        assertEquals(4, state.ingredients.size)
    }

    @Test
    fun `low hearth hp slows cooking progress`() {
        val fullHpState = NabeState("full")
        val lowHpState = NabeState("low")
        fullHpState.addIngredient(ItemId.SNOW_VEGETABLE)
        lowHpState.addIngredient(ItemId.SNOW_VEGETABLE)

        fullHpState.tick(20L, hearthHpRatio = 1.0) { null }
        lowHpState.tick(20L, hearthHpRatio = 0.0) { null }

        assertTrue(fullHpState.progress > lowHpState.progress)
    }

    @Test
    fun `stir window triggers at 35 percent and boosts quality and progress`() {
        val state = NabeState("stir_test")
        state.addIngredient(ItemId.SNOW_VEGETABLE)
        state.addIngredient(ItemId.SNOW_VEGETABLE)
        state.addIngredient(ItemId.FIREWOOD)

        var sawStirWindow = false
        for (i in 0 until 40) {
            val ev = state.tick(5L, hearthHpRatio = 1.0) { tonjiru }
            if (ev == NabeTickEvent.STIR_WINDOW_STARTED) {
                sawStirWindow = true
                assertTrue(state.stirWindowActive)
                val beforeProgress = state.progress
                assertTrue(state.tryStir())
                assertFalse(state.stirWindowActive)
                assertEquals(2, state.qualityTier)
                assertEquals(1, state.stirSuccessCount)
                assertTrue(state.progress > beforeProgress)
                break
            }
        }
        assertTrue(sawStirWindow)
    }

    @Test
    fun `completion resolves recipe and reset clears all state`() {
        val state = NabeState("complete_test")
        state.addIngredient(ItemId.SNOW_VEGETABLE)
        state.addIngredient(ItemId.SNOW_VEGETABLE)
        state.addIngredient(ItemId.FIREWOOD)

        assertTrue(state.forceComplete { tonjiru })
        assertTrue(state.completed)
        assertEquals("tonjiru", state.completedRecipeId)
        assertEquals(ItemId.TONJIRU, state.completedItemId)
        assertEquals(1.0, state.progress)

        state.reset()
        assertFalse(state.completed)
        assertTrue(state.ingredients.isEmpty())
        assertEquals(0.0, state.progress)
        assertEquals(1, state.qualityTier)
        assertEquals(0, state.stirSuccessCount)
        assertNull(state.completedRecipeId)
        assertNull(state.completedItemId)
    }
}
