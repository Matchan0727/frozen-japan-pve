package jp.contest.winter.combat

import jp.contest.winter.api.ItemId
import org.bukkit.configuration.ConfigurationSection
import org.bukkit.configuration.file.YamlConfiguration
import kotlin.random.Random

internal data class LootDrop(val item: ItemId, val amount: Int)

internal data class LootAmount(val item: ItemId, val range: IntRange) {
    fun roll(random: Random, generous: Boolean) =
        LootDrop(item, if (generous) range.last else random.nextInt(range.first, range.last + 1))
}

/** 同じ用途のアイテムをまとめた抽選枠。選ばれると [items] から1種類を落とす。 */
internal data class LootPool(val name: String, val weight: Double, val items: List<LootAmount>)

/** 確率で追加される小さなおまけ（古銭など）。通常の枠数には数えない。 */
internal data class LootExtra(val drop: LootAmount, val chance: Double)

/**
 * 敵1種類分のドロップ表。[always] は必ず、[pools] からは [slots] 枠を重複なしで選ぶ。
 */
internal data class EnemyLoot(
    val always: List<LootAmount> = emptyList(),
    val slots: IntRange = 0..0,
    val pools: List<LootPool> = emptyList(),
    val extras: List<LootExtra> = emptyList()
) {
    /** [generous] は門前交渉のおまけ。枠数と個数が最大になり、おまけも必ず付く。 */
    fun roll(random: Random = Random.Default, generous: Boolean = false): List<LootDrop> = buildList {
        always.forEach { add(it.roll(random, generous)) }
        val left = pools.toMutableList()
        repeat(if (generous) slots.last else random.nextInt(slots.first, slots.last + 1)) {
            if (left.isEmpty()) return@repeat
            var ticket = random.nextDouble() * left.sumOf { it.weight }
            val pool = left.firstOrNull { ticket -= it.weight; ticket < 0.0 } ?: left.last()
            left.remove(pool)
            add(pool.items.random(random).roll(random, generous))
        }
        extras.forEach { if (generous || random.nextDouble() < it.chance) add(it.drop.roll(random, generous)) }
    }

    companion object {
        /** jar 同梱の enemies.yml のドロップ表。サーバー側のファイルに drops がないときに使う。 */
        val bundled: Map<EnemyProfile, EnemyLoot> by lazy {
            val stream = checkNotNull(EnemyLoot::class.java.classLoader.getResourceAsStream(EnemySettings.FILE_NAME))
            val yaml = YamlConfiguration()
            yaml.loadFromString(stream.reader(Charsets.UTF_8).use { it.readText() })
            EnemyProfile.entries.mapNotNull { profile -> read(yaml, profile)?.let { profile to it } }.toMap()
        }

        fun read(yaml: YamlConfiguration, profile: EnemyProfile): EnemyLoot? {
            val path = "${profile.key}.drops"
            if (!yaml.contains(path)) return null
            val section = requireNotNull(yaml.getConfigurationSection(path)) { "$path はドロップ表を指定してください。" }
            val pools = section.getConfigurationSection("pools")?.let { root ->
                root.getKeys(false).map { name ->
                    val pool = requireNotNull(root.getConfigurationSection(name)) { "$path.pools.$name の形式が不正です。" }
                    val weight = (pool.get("weight", 1) as? Number)?.toDouble()
                    require(weight != null && weight in 0.001..1000.0) { "$path.pools.$name.weight は 0.001 以上 1000 以下です。" }
                    LootPool(name, weight, amounts(pool.getConfigurationSection("items"), "$path.pools.$name.items"))
                        .also { require(it.items.isNotEmpty()) { "$path.pools.$name.items が空です。" } }
                }
            }.orEmpty()
            val extras = section.getConfigurationSection("extras")?.let { root ->
                root.getKeys(false).map { name ->
                    val extra = requireNotNull(root.getConfigurationSection(name)) { "$path.extras.$name の形式が不正です。" }
                    val chance = (extra.get("chance") as? Number)?.toDouble()
                    require(chance != null && chance in 0.0..1.0) { "$path.extras.$name.chance は 0 以上 1 以下です。" }
                    LootExtra(LootAmount(item(name, "$path.extras"), range(extra.get("amount", 1), 1, "$path.extras.$name")), chance)
                }
            }.orEmpty()
            return EnemyLoot(
                always = amounts(section.getConfigurationSection("always"), "$path.always"),
                slots = range(section.get("slots", 0), 0, "$path.slots"),
                pools = pools,
                extras = extras
            )
        }

        private fun amounts(section: ConfigurationSection?, path: String): List<LootAmount> =
            section?.getKeys(false)?.map { LootAmount(item(it, path), range(section.get(it), 1, "$path.$it")) }.orEmpty()

        private fun item(name: String, path: String): ItemId =
            requireNotNull(ItemId.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }) { "$path の $name は存在しないアイテムです。" }

        private fun range(value: Any?, min: Int, path: String): IntRange {
            val parts = value?.toString()?.split('-')?.map { it.trim().toIntOrNull() }.orEmpty()
            val first = parts.firstOrNull()
            val last = parts.lastOrNull()
            require(parts.size in 1..2 && first != null && last != null && first in min..last && last <= 64) {
                "$path は 2 または 2-4 のように、$min 以上 64 以下で指定してください。"
            }
            return first..last
        }
    }
}
