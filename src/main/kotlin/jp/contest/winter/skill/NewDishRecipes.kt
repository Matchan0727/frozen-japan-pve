package jp.contest.winter.skill

import jp.contest.winter.api.ItemId
import jp.contest.winter.api.RecipeEntry
import jp.contest.winter.api.SkillId

internal object NewDishRecipes {
    val defaults: List<ExtendedRecipeEntry> = listOf(
        recipe(ItemId.NANAKUSA_GAYU, 1, 4, 10, "体温+20・耐寒+7℃・体力回復・短時間の再生能力",
            ItemId.RICE to 1, ItemId.SNOW_VEGETABLE to 1),
        recipe(ItemId.GRILLED_FISH, 0, 4, 10, "体温+20・耐寒+5℃・採掘速度上昇60秒",
            ItemId.RIVER_FISH to 1, ItemId.FIREWOOD to 1),
        recipe(ItemId.KINOKO_JIRU, 1, 4, 13, "体温+25・耐寒+9℃・暗視120秒・仲間の即時解凍",
            ItemId.WILD_MUSHROOM to 2, ItemId.FIREWOOD to 1),
        recipe(ItemId.YAMA_ONIGIRI, 1, 6, 15, "すばやく食べられ、体温+10・耐寒+4℃・体力小回復",
            ItemId.RICE to 2, ItemId.WILD_MUSHROOM to 1),
        recipe(ItemId.OZONI, 2, 5, 20, "体温+35・耐寒+11℃・衝撃吸収・仲間の即時解凍",
            ItemId.FRESH_MOCHI to 1, ItemId.SNOW_VEGETABLE to 1, ItemId.WILD_MUSHROOM to 1),
        recipe(ItemId.KUMA_KUSHI, 1, 4, 15, "体温+15・耐寒+5℃・攻撃力上昇30秒",
            ItemId.BEAR_MEAT to 1, ItemId.FIREWOOD to 1),
        recipe(ItemId.ISHIKARI_NABE, 2, 5, 21, "体温+45・耐寒+14℃・体力回復・くしゃみ解除・仲間の即時解凍",
            ItemId.RIVER_FISH to 2, ItemId.SNOW_VEGETABLE to 1, ItemId.FIREWOOD to 1),
        recipe(ItemId.KUMA_NABE, 2, 5, 23, "体温+50・耐寒+15℃・体力回復・攻撃力上昇90秒・くしゃみ解除・仲間の即時解凍",
            ItemId.BEAR_MEAT to 2, ItemId.SNOW_VEGETABLE to 1, ItemId.FIREWOOD to 1),
        recipe(ItemId.YOSENABE, 3, 5, 28, "自分と8ブロック以内の行動可能な仲間に体温+60・耐寒+16℃。仲間の即時解凍にも使える",
            ItemId.RIVER_FISH to 1, ItemId.WILD_MUSHROOM to 1, ItemId.SNOW_VEGETABLE to 1, ItemId.RICE to 1),
    )

    private fun recipe(
        result: ItemId, level: Int, amount: Int, exp: Int, description: String,
        vararg ingredients: Pair<ItemId, Int>
    ): ExtendedRecipeEntry = ExtendedRecipeEntry(
        RecipeEntry(result.key, result, amount, SkillId.COOKING, level, mapOf(*ingredients), description),
        exp
    )
}
