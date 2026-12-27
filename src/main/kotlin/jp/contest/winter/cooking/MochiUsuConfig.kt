package jp.contest.winter.cooking

import jp.contest.winter.api.ItemId
import org.bukkit.Material
import org.bukkit.configuration.ConfigurationSection
import org.bukkit.configuration.file.YamlConfiguration

/** 臼に入れられる材料。[item] はゲーム内アイテム、[material] はバニラアイテム。 */
internal data class MochiUsuInput(val item: ItemId? = null, val material: Material? = null) {
    val name: String get() = item?.displayName ?: vanillaNames[material] ?: material?.name?.lowercase().orEmpty()

    private companion object {
        val vanillaNames = mapOf(
            Material.WHEAT to "小麦", Material.BREAD to "パン", Material.POTATO to "ジャガイモ",
            Material.HAY_BLOCK to "干草の俵", Material.COCOA_BEANS to "カカオ豆",
            Material.PUMPKIN_SEEDS to "カボチャの種", Material.MELON_SEEDS to "スイカの種",
            Material.BEETROOT_SEEDS to "ビートの種", Material.SUGAR to "砂糖",
            Material.HONEY_BOTTLE to "ハチミツ入りの瓶", Material.SWEET_BERRIES to "スイートベリー",
            Material.GLOW_BERRIES to "グロウベリー", Material.APPLE to "リンゴ",
            Material.COOKIE to "クッキー", Material.PUMPKIN_PIE to "パンプキンパイ"
        )
    }
}

/** つき始めたときに決まる完成品。途中で設定を再読み込みしても、進行中の一臼には影響しない。 */
data class MochiUsuProduct(
    val item: ItemId = ItemId.FRESH_MOCHI,
    val amount: IntRange = MochiUsuState.BASE_AMOUNT..MochiUsuState.MAX_AMOUNT,
    val expReward: Int = 18
)

internal data class MochiUsuRecipe(
    val inputs: List<MochiUsuInput>,
    val count: Int,
    val roast: Boolean,
    val product: MochiUsuProduct
) {
    val guide: String
        get() = inputs.joinToString("・") { it.name } + (if (count > 1) " ×$count" else "") +
            " → ${product.item.displayName} ×${product.amount.first}〜${product.amount.last}"
}

internal object MochiUsuLogic {
    /**
     * 手持ちの材料に合うレシピを探す。バニラアイテムは指定そのものを優先し、
     * なければ大鍋と同じ読み替え（ニンジン→雪中野菜 など）で [resolved] として探す。
     */
    fun find(
        recipes: List<MochiUsuRecipe>, custom: ItemId?, material: Material, resolved: ItemId?, roast: Boolean
    ): MochiUsuRecipe? {
        fun match(input: MochiUsuInput) = recipes.firstOrNull { it.roast == roast && input in it.inputs }
        if (custom != null) return match(MochiUsuInput(item = custom))
        return match(MochiUsuInput(material = material)) ?: resolved?.let { match(MochiUsuInput(item = it)) }
    }

    fun shortGuide(recipes: List<MochiUsuRecipe>): String {
        val names = recipes.filter { !it.roast }.flatMap { it.inputs }.mapNotNull { it.item?.displayName }.distinct()
        return "臼の材料：" + names.joinToString("・")
    }

    fun fullGuide(recipes: List<MochiUsuRecipe>): List<String> = buildList {
        add("右クリックでつく")
        recipes.filter { !it.roast }.forEach { add("・${it.guide}") }
        val roast = recipes.filter { it.roast }
        if (roast.isNotEmpty()) {
            add("スニーク＋右クリックで焼く・炒る（薪か備長炭を1個使用）")
            roast.forEach { add("・${it.guide}") }
        }
    }
}

internal object MochiUsuConfig {
    /**
     * recipes のない旧設定では、指定されていた材料を最優先にしたうえで同梱の一覧を使う。
     */
    fun read(yaml: YamlConfiguration, bundled: YamlConfiguration?, warn: (String) -> Unit): List<MochiUsuRecipe> {
        val section = yaml.getConfigurationSection("mochi-usu")
        val shipped = bundled?.getConfigurationSection("mochi-usu")
        val raw = (section?.takeIf { it.contains("exp-reward") } ?: shipped)?.getInt("exp-reward", 18)?.coerceAtLeast(0) ?: 18
        val legacyXp = section?.contains("exp-reward") == true && !yaml.getBoolean("rebalanced-xp")
        val exp = if (legacyXp) (raw + 1) / 2 else raw
        if (section?.contains("recipes") == true) {
            val own = parse(section, exp, warn)
            if (own.isNotEmpty()) return own
            warn("餅つき臼の recipes に有効なレシピがないため、標準の一覧を使います。")
        }
        val standard = shipped?.let { parse(it, exp, warn) }.orEmpty()
        val legacy = section?.getString("ingredient")?.let(::itemId) ?: return standard.ifEmpty { fallback(exp) }
        return listOf(MochiUsuRecipe(listOf(MochiUsuInput(legacy)), 1, false, MochiUsuProduct(expReward = exp))) + standard
    }

    private fun fallback(exp: Int) = listOf(
        MochiUsuRecipe(listOf(MochiUsuInput(ItemId.SNOW_VEGETABLE)), 1, false, MochiUsuProduct(expReward = exp))
    )

    private fun parse(section: ConfigurationSection, exp: Int, warn: (String) -> Unit): List<MochiUsuRecipe> =
        section.getMapList("recipes").mapIndexedNotNull { index, row ->
            val label = "餅つき臼レシピ #${index + 1}"
            val names = when (val input = row["input"]) {
                is List<*> -> input
                null -> emptyList()
                else -> listOf(input)
            }
            val inputs = names.mapNotNull { name -> input(name as? String).also { if (it == null) warn("$label の材料 $name を無視しました。") } }
            val count = row["count"]?.let { (it as? Number)?.toInt() } ?: 1
            val result = (row["result"] as? String)?.let(::itemId)
            val amount = range(row["amount"])
            if (inputs.isEmpty() || count !in 1..64 || result == null || amount == null) {
                warn("$label をスキップしました。input / count / result / amount を確認してください。")
                return@mapIndexedNotNull null
            }
            MochiUsuRecipe(inputs, count, row["roast"] == true, MochiUsuProduct(result, amount, exp))
        }

    private fun input(raw: String?): MochiUsuInput? {
        val name = raw?.trim() ?: return null
        if (!name.startsWith("minecraft:")) return itemId(name)?.let { MochiUsuInput(item = it) }
        return Material.getMaterial(name.removePrefix("minecraft:").uppercase())?.let { MochiUsuInput(material = it) }
    }

    private fun itemId(raw: String): ItemId? = ItemId.fromKey(raw.trim().lowercase())

    private fun range(raw: Any?): IntRange? {
        val parts = raw?.toString()?.split('-')?.map { it.trim().toIntOrNull() ?: return null } ?: return null
        if (parts.size !in 1..2) return null
        return (parts.first()..parts.last()).takeIf { it.first >= 1 && it.last <= 64 && !it.isEmpty() }
    }
}
