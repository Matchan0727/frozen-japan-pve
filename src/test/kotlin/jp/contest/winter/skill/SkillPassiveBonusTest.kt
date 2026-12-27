package jp.contest.winter.skill

import jp.contest.winter.api.ItemId
import jp.contest.winter.cooking.MochiUsuState
import jp.contest.winter.cooking.MochiUsuStatus
import jp.contest.winter.cooking.NabeState
import jp.contest.winter.cooking.NabeTickEvent
import org.bukkit.NamespacedKey
import org.bukkit.attribute.AttributeInstance
import org.bukkit.attribute.AttributeModifier
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import org.mockito.ArgumentCaptor
import org.mockito.Mockito.inOrder
import org.mockito.Mockito.mock
import java.util.UUID

class SkillPassiveBonusTest {
    @Test
    fun `技術レベルごとの採掘ボーナスと上下限`() {
        assertEquals(listOf(0, 4, 8, 12, 16, 20), (0..5).map(SkillPassiveBonus::miningBonusPercent))
        assertEquals(0, SkillPassiveBonus.miningBonusPercent(-1))
        assertEquals(20, SkillPassiveBonus.miningBonusPercent(6))
    }

    @Test
    fun `採掘速度の再適用は専用キーを先に除去しレベル0で解除する`() {
        val attribute = mock(AttributeInstance::class.java)
        val key = NamespacedKey("frozenjapanpve", "tech_mining_speed")
        val modifiers = ArgumentCaptor.forClass(AttributeModifier::class.java)
        TechMiningModifier.apply(attribute, 2)
        TechMiningModifier.apply(attribute, 5)
        TechMiningModifier.apply(attribute, 0)

        val calls = inOrder(attribute)
        repeat(2) {
            calls.verify(attribute).removeModifier(key)
            calls.verify(attribute).addTransientModifier(modifiers.capture())
        }
        calls.verify(attribute).removeModifier(key)
        calls.verifyNoMoreInteractions()
        assertEquals(listOf(0.08, 0.20), modifiers.allValues.map { it.amount })
        for (modifier in modifiers.allValues) {
            assertEquals(key, modifier.key)
            assertEquals(AttributeModifier.Operation.ADD_SCALAR, modifier.operation)
        }
    }

    @Test
    fun `最初の投入者の料理レベルが大鍋の調理時間を短縮する`() {
        val multipliers = listOf(1.00, 0.97, 0.94, 0.91, 0.88, 0.85)
        for ((level, multiplier) in multipliers.withIndex()) {
            assertEquals(multiplier, SkillPassiveBonus.cookingTimeMultiplier(level), 1e-9)
            val nabe = NabeState("test")
            nabe.addIngredients(listOf(ItemId.SNOW_VEGETABLE), level)
            nabe.addIngredients(listOf(ItemId.SNOW_VEGETABLE), 5 - level)
            val ticks = kotlin.math.ceil(NabeState.BASE_COOK_TICKS * multiplier).toLong()
            nabe.tick(ticks - 1, 1.0) { null }
            assertFalse(nabe.completed)
            assertEquals(NabeTickEvent.COMPLETED, nabe.tick(2, 1.0) { null })
        }
        assertEquals(0.85, SkillPassiveBonus.cookingTimeMultiplier(6), 1e-9)
    }

    @Test
    fun `餅つきの進捗だけが増え最大で成功1回分早く仕上がる`() {
        val operator = UUID.randomUUID()
        for (level in 0..5) {
            val usu = MochiUsuState()
            usu.start(0, cookingLevel = level)
            usu.operate(operator, usu.phase, MochiUsuState.BEAT_TICKS)
            assertEquals(0.1 * (1.0 + level * 0.035), usu.progress, 1e-9)
            var hits = 1
            while (usu.status == MochiUsuStatus.POUNDING && hits < 10) {
                hits++
                usu.operate(operator, usu.phase, MochiUsuState.BEAT_TICKS * hits)
            }
            assertEquals(MochiUsuStatus.READY, usu.status)
            assertEquals(if (level >= 4) 9 else 10, hits)
        }
    }
}
