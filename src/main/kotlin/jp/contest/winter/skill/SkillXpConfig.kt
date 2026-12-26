package jp.contest.winter.skill

import jp.contest.winter.api.SkillId
import org.bukkit.configuration.file.YamlConfiguration

/**
 * 採取・採掘アクションで得られる技術XP設定。
 */
data class HarvestTechXpConfig(
    val log: Int = 1,
    val coalOre: Int = 2,
    val ironOre: Int = 3,
    val yunohana: Int = 6
)

/**
 * 大囲炉裏・修復資材置き場への納品アクションで得られる技術XP設定。
 */
data class SupplyTechXpConfig(
    val firewood: Int = 5,
    val scrap: Int = 8,
    val binchotan: Int = 12,
    val yunohana: Int = 25,
    val repairKit: Int = 10,
    val hearthUpgradeBonus: Int = 30
)

/**
 * スキル別の累計必要XPテーブルおよび技術XP獲得量の設定モデル。
 */
data class SkillXpConfig(
    val cookingCumulativeExp: IntArray = DEFAULT_COOKING_CUMULATIVE_EXP.copyOf(),
    val techCumulativeExp: IntArray = DEFAULT_TECH_CUMULATIVE_EXP.copyOf(),
    val harvest: HarvestTechXpConfig = HarvestTechXpConfig(),
    val supply: SupplyTechXpConfig = SupplyTechXpConfig(),
    val defensePlacement: Int = 10
) {
    fun cumulativeExp(skillId: SkillId): IntArray = when (skillId) {
        SkillId.COOKING -> cookingCumulativeExp
        SkillId.TECH -> techCumulativeExp
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SkillXpConfig) return false
        return cookingCumulativeExp.contentEquals(other.cookingCumulativeExp) &&
            techCumulativeExp.contentEquals(other.techCumulativeExp) &&
            harvest == other.harvest &&
            supply == other.supply &&
            defensePlacement == other.defensePlacement
    }

    override fun hashCode(): Int {
        var result = cookingCumulativeExp.contentHashCode()
        result = 31 * result + techCumulativeExp.contentHashCode()
        result = 31 * result + harvest.hashCode()
        result = 31 * result + supply.hashCode()
        result = 31 * result + defensePlacement
        return result
    }

    companion object {
        val DEFAULT_COOKING_CUMULATIVE_EXP: IntArray = intArrayOf(0, 20, 55, 110, 190, 300)
        val DEFAULT_TECH_CUMULATIVE_EXP: IntArray = intArrayOf(0, 100, 280, 550, 950, 1500)

        val DEFAULT: SkillXpConfig = SkillXpConfig()

        fun fromYaml(yaml: YamlConfiguration, warn: (String) -> Unit = {}): SkillXpConfig {
            val defaults = DEFAULT
            val cooking = readThresholds(
                yaml.get("level-thresholds.cooking"),
                defaults.cookingCumulativeExp,
                "level-thresholds.cooking",
                warn
            )
            val tech = readThresholds(
                yaml.get("level-thresholds.tech"),
                defaults.techCumulativeExp,
                "level-thresholds.tech",
                warn
            )
            val harvest = HarvestTechXpConfig(
                log = readNonNegativeInt(yaml, "tech-xp.harvest.log", defaults.harvest.log, warn),
                coalOre = readNonNegativeInt(yaml, "tech-xp.harvest.coal-ore", defaults.harvest.coalOre, warn),
                ironOre = readNonNegativeInt(yaml, "tech-xp.harvest.iron-ore", defaults.harvest.ironOre, warn),
                yunohana = readNonNegativeInt(yaml, "tech-xp.harvest.yunohana", defaults.harvest.yunohana, warn)
            )
            val supply = SupplyTechXpConfig(
                firewood = readNonNegativeInt(yaml, "tech-xp.supply.firewood", defaults.supply.firewood, warn),
                scrap = readNonNegativeInt(yaml, "tech-xp.supply.scrap", defaults.supply.scrap, warn),
                binchotan = readNonNegativeInt(yaml, "tech-xp.supply.binchotan", defaults.supply.binchotan, warn),
                yunohana = readNonNegativeInt(yaml, "tech-xp.supply.yunohana", defaults.supply.yunohana, warn),
                repairKit = readNonNegativeInt(yaml, "tech-xp.supply.repair-kit", defaults.supply.repairKit, warn),
                hearthUpgradeBonus = readNonNegativeInt(
                    yaml,
                    "tech-xp.supply.hearth-upgrade-bonus",
                    defaults.supply.hearthUpgradeBonus,
                    warn
                )
            )
            val defensePlacement = readNonNegativeInt(
                yaml,
                "tech-xp.defense-placement",
                defaults.defensePlacement,
                warn
            )
            return SkillXpConfig(
                cookingCumulativeExp = cooking,
                techCumulativeExp = tech,
                harvest = harvest,
                supply = supply,
                defensePlacement = defensePlacement
            )
        }

        internal fun normalizeThresholds(raw: List<Int>): IntArray? {
            if (raw.isEmpty()) return null
            val body = if (raw.first() == 0) raw.drop(1) else raw
            if (body.isEmpty()) return null
            var prev = 0
            for (value in body) {
                if (value <= prev) return null
                prev = value
            }
            return IntArray(body.size + 1) { index -> if (index == 0) 0 else body[index - 1] }
        }

        private fun readThresholds(
            raw: Any?,
            fallback: IntArray,
            path: String,
            warn: (String) -> Unit
        ): IntArray {
            if (raw == null) return fallback.copyOf()
            if (raw !is List<*>) {
                warn("$path は整数のリストで指定してください。標準値を使用します。")
                return fallback.copyOf()
            }
            val parsed = raw.mapNotNull { (it as? Number)?.toInt() }
            if (parsed.size != raw.size) {
                warn("$path に整数以外の値が含まれています。標準値を使用します。")
                return fallback.copyOf()
            }
            val normalized = normalizeThresholds(parsed)
            if (normalized == null) {
                warn("$path は正の昇順リストで指定してください。標準値を使用します。")
                return fallback.copyOf()
            }
            return normalized
        }

        private fun readNonNegativeInt(
            yaml: YamlConfiguration,
            path: String,
            fallback: Int,
            warn: (String) -> Unit
        ): Int {
            if (!yaml.contains(path)) return fallback
            val raw = yaml.get(path)
            val value = (raw as? Number)?.toInt()
            if (value == null || value < 0) {
                warn("$path は 0 以上の整数で指定してください（現在値: $raw）。標準値 $fallback を使用します。")
                return fallback
            }
            return value
        }
    }
}
