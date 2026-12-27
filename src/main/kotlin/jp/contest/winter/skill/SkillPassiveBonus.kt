package jp.contest.winter.skill

import org.bukkit.NamespacedKey
import org.bukkit.attribute.AttributeInstance
import org.bukkit.attribute.AttributeModifier

internal object SkillPassiveBonus {
    private const val MAX_LEVEL = 5
    private const val MIN_COOKING_TIME_MULTIPLIER = 0.85

    fun miningBonusPercent(level: Int): Int = level.coerceIn(0, MAX_LEVEL) * 4

    fun cookingTimeReductionPercent(level: Int): Int = level.coerceIn(0, MAX_LEVEL) * 3

    fun cookingTimeMultiplier(level: Int): Double =
        (1.0 - cookingTimeReductionPercent(level) / 100.0).coerceAtLeast(MIN_COOKING_TIME_MULTIPLIER)

    fun mochiProgressMultiplier(level: Int): Double = 1.0 + level.coerceIn(0, MAX_LEVEL) * 0.035
}

internal object TechMiningModifier {
    private val key = NamespacedKey("frozenjapanpve", "tech_mining_speed")

    fun apply(attribute: AttributeInstance, level: Int) {
        attribute.removeModifier(key)
        val bonus = SkillPassiveBonus.miningBonusPercent(level) / 100.0
        if (bonus > 0.0) {
            attribute.addTransientModifier(AttributeModifier(key, bonus, AttributeModifier.Operation.ADD_SCALAR))
        }
    }
}
