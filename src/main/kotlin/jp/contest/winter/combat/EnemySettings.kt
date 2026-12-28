package jp.contest.winter.combat

import jp.contest.winter.api.EnemyType
import jp.contest.winter.api.SeasonStage
import org.bukkit.attribute.Attribute
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.entity.LivingEntity
import java.nio.file.Files
import java.nio.file.Path

internal data class EnemyStats(
    val maxHp: Double,
    val playerCountHpStep: Double,
    val attackDamage: Double,
    val hearthDamage: Double,
    val walkSpeed: Double,
    val runSpeed: Double,
    val knockbackResistance: Double,
    val scale: Double,
    val fallbackScale: Double = scale
) {
    fun hpMultiplier(extraPlayers: Int) = 1.0 + playerCountHpStep * extraPlayers.coerceAtLeast(0)

    fun healthScale(extraPlayers: Int, actualMaxHp: Double) =
        (maxHp * hpMultiplier(extraPlayers) / actualMaxHp.coerceAtLeast(1.0)).coerceAtLeast(1.0)

    fun applyTo(entity: LivingEntity, multiplier: Double, healthFraction: Double = 1.0) {
        entity.getAttribute(Attribute.MAX_HEALTH)?.let { attribute ->
            attribute.baseValue = maxHp * multiplier
            entity.health = (attribute.value * healthFraction).coerceIn(0.01, attribute.value)
        }
        applyNonHealthAttributes(entity)
    }

    fun applyNonHealthAttributes(entity: LivingEntity) {
        entity.getAttribute(Attribute.ATTACK_DAMAGE)?.baseValue = attackDamage
        entity.getAttribute(Attribute.MOVEMENT_SPEED)?.baseValue = walkSpeed
        entity.getAttribute(Attribute.KNOCKBACK_RESISTANCE)?.baseValue = knockbackResistance
        entity.getAttribute(Attribute.SCALE)?.baseValue = fallbackScale
    }
}

internal enum class EnemyProfile(val key: String, val defaults: EnemyStats) {
    WINTER_BEAR("winter_bear", EnemyStats(70.0, 0.25, 6.0, 0.0,
        kotlin.math.sqrt(0.67 / 43.0), kotlin.math.sqrt(5.0 / 43.0), 0.80, 1.0)),
    BANDIT("winter_bandit", EnemyStats(24.0, 0.25, 4.5, 6.75, 0.31, 0.43, 0.0, 1.0)),
    BANDIT_FIREWOOD("winter_bandit_firewood", EnemyStats(30.0, 0.25, 5.0, 7.5, 0.29, 0.40, 0.12, 1.0)),
    BANDIT_FOOD("winter_bandit_food", EnemyStats(20.0, 0.25, 4.0, 6.0, 0.33, 0.45, 0.0, 1.0)),
    ONI_MINION("oni_minion", EnemyStats(16.0, 0.25, 3.5, 6.0, 0.39, 0.46, 0.0, 0.85, 0.78)),
    SNOW_ONI("snow_oni", EnemyStats(320.0, 0.90, 15.0, 24.0, 0.29, 0.38, 0.90, 1.5, 9.0));

    companion object {
        fun resolve(type: EnemyType, modelId: String?) = when (type) {
            EnemyType.BANDIT -> when (modelId) {
                BANDIT_FIREWOOD.key -> BANDIT_FIREWOOD
                BANDIT_FOOD.key -> BANDIT_FOOD
                else -> BANDIT
            }
            EnemyType.WINTER_BEAR -> WINTER_BEAR
            EnemyType.ONI_MINION -> ONI_MINION
            EnemyType.SNOW_ONI -> SNOW_ONI
        }
    }
}

internal class EnemySettings(
    private val profiles: Map<EnemyProfile, EnemyStats> = emptyMap(),
    val spawning: PlayerCountScaler = PlayerCountScaler(),
    val waves: Map<SeasonStage, WaveRules> = WaveRules.defaults,
    private val loot: Map<EnemyProfile, EnemyLoot> = emptyMap(),
    val directLoot: Boolean = true
) {
    operator fun get(profile: EnemyProfile) = profiles[profile] ?: profile.defaults

    fun loot(profile: EnemyProfile): EnemyLoot = loot[profile] ?: EnemyLoot.bundled[profile] ?: EnemyLoot()

    companion object {
        const val FILE_NAME = "enemies.yml"

        fun read(file: Path, resources: ClassLoader): String {
            if (Files.notExists(file)) {
                Files.createDirectories(file.parent)
                checkNotNull(resources.getResourceAsStream(FILE_NAME)).use { Files.copy(it, file) }
            }
            return Files.readString(file)
        }

        // 旧配布版の数値が一式そのまま残っている場合だけ、新しい既定値で読み込む。
        private fun previousBalance(yaml: YamlConfiguration, profile: EnemyProfile): Boolean {
            val values = balanceKeys.map { yaml.getDouble(profile.key + "." + it) }
            val previous = when (profile) {
                EnemyProfile.BANDIT -> listOf(24.0, 0.25, 4.5, 4.5)
                EnemyProfile.BANDIT_FIREWOOD -> listOf(30.0, 0.25, 5.0, 5.0)
                EnemyProfile.BANDIT_FOOD -> listOf(20.0, 0.25, 4.0, 4.0)
                EnemyProfile.ONI_MINION -> listOf(16.0, 0.25, 3.5, 4.0)
                EnemyProfile.SNOW_ONI -> listOf(300.0, 0.45, 10.0, 16.0)
                EnemyProfile.WINTER_BEAR -> return false
            }
            if (values == previous) return true
            if (yaml.contains("spawning-scaling.waves")) return false
            val old = when (profile) {
                EnemyProfile.BANDIT -> listOf(28.0, 0.25, 5.5, 5.5)
                EnemyProfile.BANDIT_FIREWOOD -> listOf(34.0, 0.25, 6.0, 6.0)
                EnemyProfile.BANDIT_FOOD -> listOf(24.0, 0.25, 5.0, 5.0)
                EnemyProfile.ONI_MINION -> listOf(18.0, 0.25, 3.8, 4.5)
                EnemyProfile.SNOW_ONI -> listOf(600.0, 0.17, 13.0, 20.0)
                EnemyProfile.WINTER_BEAR -> return false
            }
            return values == old
        }

        private val balanceKeys = listOf("max-hp", "player-count-hp-step", "attack-damage", "hearth-damage")

        fun parse(yaml: YamlConfiguration) = EnemySettings(EnemyProfile.entries.associateWith { profile ->
            val defaults = profile.defaults
            val legacy = previousBalance(yaml, profile)
            fun number(key: String, fallback: Double, min: Double, max: Double): Double {
                val path = "${profile.key}.$key"
                if (!yaml.contains(path) || legacy && key in balanceKeys) return fallback
                val value = (yaml.get(path) as? Number)?.toDouble()
                require(value != null && value in min..max) { "$path は $min 以上 $max 以下の数値を指定してください。" }
                return value
            }
            val scale = number("scale", defaults.scale, 0.0625, 16.0)
            EnemyStats(
                maxHp = number("max-hp", defaults.maxHp, 1.0, 1024.0),
                playerCountHpStep = number("player-count-hp-step", defaults.playerCountHpStep, 0.0, 10.0),
                attackDamage = number("attack-damage", defaults.attackDamage, 0.0, 2048.0),
                hearthDamage = number("hearth-damage", defaults.hearthDamage, 0.0, 2048.0),
                walkSpeed = number("walk-speed", defaults.walkSpeed, 0.0, 2.0),
                runSpeed = number("run-speed", defaults.runSpeed, 0.0, 2.0),
                knockbackResistance = if (legacy && profile == EnemyProfile.SNOW_ONI && yaml.getDouble("snow_oni.knockback-resistance") == 0.8) defaults.knockbackResistance else number("knockback-resistance", defaults.knockbackResistance, 0.0, 1.0),
                scale = scale,
                fallbackScale = number("fallback-scale", defaults.fallbackScale * scale / defaults.scale, 0.0625, 16.0)
                    .coerceIn(0.0625, 16.0)
            )
        }, parseSpawning(yaml), WaveRules.defaults.mapValues { (stage, base) ->
            val path = "spawning-scaling.waves.${stage.name.lowercase()}"
            val rules = WaveRules(
                yaml.getInt("$path.grace-seconds", base.grace),
                yaml.getInt("$path.intermission-seconds", base.rest),
                yaml.getInt("$path.min", base.minimum),
                yaml.getInt("$path.max", base.maximum),
                yaml.getDouble("$path.per-extra-player", base.step)
            )
            require(rules.grace >= 0 && rules.rest > 0 && rules.minimum in 1..rules.maximum &&
                rules.maximum <= 18 && rules.step in 0.0..18.0) { "$path の設定が不正です" }
            rules
        }, EnemyLoot.bundled + EnemyProfile.entries.mapNotNull { profile ->
            EnemyLoot.read(yaml, profile)?.let { profile to it }
        }, yaml.getBoolean("direct-loot", true))

        private fun parseSpawning(yaml: YamlConfiguration): PlayerCountScaler {
            val defaults = PlayerCountScaler()
            fun number(key: String, fallback: Number, min: Double, max: Double): Double {
                val path = "spawning-scaling.$key"
                if (!yaml.contains(path)) return fallback.toDouble()
                val value = (yaml.get(path) as? Number)?.toDouble()
                require(value != null && value in min..max) { "$path は $min 以上 $max 以下の数値を指定してください。" }
                return value
            }
            fun integer(key: String, fallback: Int, min: Int): Int {
                val value = number(key, fallback, min.toDouble(), Int.MAX_VALUE.toDouble())
                require(value == value.toInt().toDouble()) { "spawning-scaling.$key は整数を指定してください。" }
                return value.toInt()
            }
            val legacy = !yaml.contains("spawning-scaling.waves") && yaml.getInt("spawning-scaling.max-concurrent-base") == 10 &&
                yaml.getInt("spawning-scaling.max-concurrent-hard-cap") == 22
            return PlayerCountScaler(
                maxConcurrentBase = if (legacy) defaults.maxConcurrentBase else integer("max-concurrent-base", defaults.maxConcurrentBase, 1),
                maxConcurrentPerExtraPlayer = integer("max-concurrent-per-extra-player", defaults.maxConcurrentPerExtraPlayer, 0),
                maxConcurrentHardCap = integer("max-concurrent-hard-cap", defaults.maxConcurrentHardCap, 1).coerceAtMost(12),
                minionExtraPerTwoPlayers = integer("snow-oni-minion-extra-per-two-players", defaults.minionExtraPerTwoPlayers, 0)
            )
        }
    }
}
