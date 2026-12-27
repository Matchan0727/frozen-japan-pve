package jp.contest.winter.skill

import jp.contest.winter.api.ItemId
import jp.contest.winter.api.ItemCategory
import org.bukkit.Material

internal object NabeIngredients {
    private val rawIngredients = setOf(ItemId.RIVER_FISH, ItemId.RICE, ItemId.WILD_MUSHROOM, ItemId.BEAR_MEAT)
    private val customIngredients = rawIngredients + setOf(
        ItemId.SNOW_VEGETABLE, ItemId.FIREWOOD, ItemId.SCRAP, ItemId.FRESH_MOCHI,
        ItemId.ROASTED_MOCHI, ItemId.ZUNDA_MOCHI, ItemId.ROASTED_BEANS,
        // 手軽な料理は具材としても使える。鍋料理の入れ直しは受け付けない。
        ItemId.ROASTED_SWEET_POTATO, ItemId.GRILLED_FISH, ItemId.YAMA_ONIGIRI, ItemId.KUMA_KUSHI, ItemId.AMAZAKE
    )

    /** 大鍋に手持ちで投入できるゲーム内アイテムの一覧（案内文用）。 */
    val guide: String = "大鍋の材料：肉・魚・米・雪中野菜・山きのこ・餅・福豆・焼き芋などの軽食・薪"

    /** 燃料や鉄くずを除いた、具として数える材料。 */
    fun isEdible(itemId: ItemId): Boolean = accepts(itemId) && itemId != ItemId.FIREWOOD && itemId != ItemId.SCRAP

    fun isProtectedRaw(itemId: ItemId?): Boolean = itemId != null && itemId in rawIngredients

    fun protectsVanillaUse(itemId: ItemId?): Boolean =
        isProtectedRaw(itemId) || itemId?.category == ItemCategory.FOOD || when (itemId) {
            ItemId.HAND_WARMER, ItemId.YUNOHANA, ItemId.BINCHOTAN,
            ItemId.OLD_COIN, ItemId.OMAMORI, ItemId.FUKUBUKURO,
            ItemId.FRESH_MOCHI, ItemId.ROASTED_MOCHI, ItemId.ZUNDA_MOCHI -> true
            else -> false
        }

    fun accepts(itemId: ItemId): Boolean = itemId in customIngredients

    fun resolve(custom: ItemId?, material: Material): ItemId? {
        if (custom != null) return custom.takeIf(::accepts)
        return when (material) {
            Material.CARROT, Material.GOLDEN_CARROT, Material.POTATO, Material.BAKED_POTATO,
            Material.BEETROOT, Material.SWEET_BERRIES, Material.GLOW_BERRIES, Material.APPLE,
            Material.PUMPKIN, Material.CARVED_PUMPKIN, Material.MELON_SLICE, Material.MELON,
            Material.KELP, Material.DRIED_KELP, Material.SEA_PICKLE, Material.BAMBOO -> ItemId.SNOW_VEGETABLE
            Material.OAK_LOG, Material.SPRUCE_LOG, Material.BIRCH_LOG, Material.STICK -> ItemId.FIREWOOD
            Material.IRON_NUGGET, Material.IRON_INGOT -> ItemId.SCRAP
            Material.COD, Material.SALMON, Material.TROPICAL_FISH,
            Material.COOKED_COD, Material.COOKED_SALMON -> ItemId.RIVER_FISH
            Material.BEEF, Material.COOKED_BEEF, Material.PORKCHOP, Material.COOKED_PORKCHOP,
            Material.CHICKEN, Material.COOKED_CHICKEN, Material.MUTTON, Material.COOKED_MUTTON,
            Material.RABBIT, Material.COOKED_RABBIT, Material.EGG -> ItemId.BEAR_MEAT
            Material.BROWN_MUSHROOM, Material.RED_MUSHROOM,
            Material.CRIMSON_FUNGUS, Material.WARPED_FUNGUS -> ItemId.WILD_MUSHROOM
            Material.WHEAT_SEEDS, Material.WHEAT, Material.BREAD -> ItemId.RICE
            Material.COCOA_BEANS, Material.PUMPKIN_SEEDS, Material.MELON_SEEDS,
            Material.BEETROOT_SEEDS -> ItemId.ROASTED_BEANS
            else -> null
        }
    }
}
