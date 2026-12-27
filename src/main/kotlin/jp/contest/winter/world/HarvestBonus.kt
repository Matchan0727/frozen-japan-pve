package jp.contest.winter.world

import jp.contest.winter.api.ItemId
import kotlin.random.Random

/** 採取・採掘のおまけ。通常の収穫物に加えて、一定の確率で食料・餅・福豆を1種類渡す。 */
internal object HarvestBonus {
    data class Bonus(val item: ItemId, val amount: IntRange, val weight: Int)

    const val CHANCE = 0.35

    /** 原木: 雪に埋もれた野菜や、木の実・山菜を見つける。 */
    val logs = listOf(
        Bonus(ItemId.SNOW_VEGETABLE, 1..3, 5),
        Bonus(ItemId.FRESH_MOCHI, 1..3, 2),
        Bonus(ItemId.ROASTED_BEANS, 4..8, 3)
    )

    /** 洞窟の採掘: 先人の備蓄を掘り当てる。 */
    val cave = listOf(
        Bonus(ItemId.RICE, 1..2, 3),
        Bonus(ItemId.ROASTED_BEANS, 6..12, 4),
        Bonus(ItemId.ROASTED_MOCHI, 1..3, 3)
    )

    fun roll(mining: Boolean, random: Random = Random.Default): Pair<ItemId, Int>? {
        if (random.nextDouble() >= CHANCE) return null
        val table = if (mining) cave else logs
        var ticket = random.nextInt(table.sumOf { it.weight })
        val bonus = table.first { ticket -= it.weight; ticket < 0 }
        return bonus.item to random.nextInt(bonus.amount.first, bonus.amount.last + 1)
    }
}
