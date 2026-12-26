package jp.contest.winter.api

import org.bukkit.Location
import org.bukkit.World
import org.bukkit.configuration.ConfigurationSection
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.plugin.java.JavaPlugin
import java.io.File
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/**
 * 試合時間プリセット。
 */
enum class TimePreset(val displayName: String) {
    QUICK("サクッと"),
    STANDARD("標準"),
    LONG("じっくり"),
    CUSTOM("カスタム")
}

/**
 * プリセットごとの時間・難易度パラメータ。
 */
data class PresetEntry(
    val shiwasuSeconds: Int,
    val shogatsuSeconds: Int,
    val raidGraceSeconds: Int,
    val hearthMaxHp: Double,
    val fuelDecayMultiplier: Double,
    val coldSeverityMultiplier: Double
)

/**
 * 参加人数に応じたスケーリング設定。
 */
data class PlayerScalingConfig(
    val minPlayers: Int,
    val maxPlayers: Int,
    val hearthHpPerExtraPlayer: Double,
    val enemyHpPerExtraPlayer: Double,
    val enemyCountPerExtraPlayer: Double,
    val repairCostPerExtraPlayer: Double,
    val sleepRatioRequired: Double
) {
    fun extraPlayers(playerCount: Int): Int =
        (playerCount.coerceIn(minPlayers, maxPlayers) - 1).coerceAtLeast(0)

    fun scaleHearthHp(baseHp: Double, playerCount: Int): Double =
        baseHp * (1.0 + hearthHpPerExtraPlayer * extraPlayers(playerCount))

    fun scaleEnemyHp(baseHp: Double, playerCount: Int): Double =
        baseHp * (1.0 + enemyHpPerExtraPlayer * extraPlayers(playerCount))

    fun scaleEnemyCount(baseCount: Int, playerCount: Int): Int =
        round(baseCount * (1.0 + enemyCountPerExtraPlayer * extraPlayers(playerCount)))
            .toInt()
            .coerceAtLeast(1)

    fun requiredSleepingPlayers(eligibleCount: Int): Int =
        if (eligibleCount <= 0) {
            0
        } else {
            ceil(eligibleCount * sleepRatioRequired.coerceIn(0.1, 1.0))
                .toInt()
                .coerceAtLeast(1)
        }
}

/**
 * `config/presets.yml` の読み込み結果。
 */
data class PresetsConfig(
    val defaultPreset: TimePreset,
    val presets: Map<TimePreset, PresetEntry>,
    val stageBaseTemperatures: Map<SeasonStage, Double>,
    val zoneTemperatureOffsets: Map<ZoneId, Double>,
    val playerScaling: PlayerScalingConfig
)

/**
 * ワールド非依存の整数ブロック座標（4ワールド同一座標同期用）。
 */
data class BlockPos(
    val x: Int,
    val y: Int,
    val z: Int
) {
    fun toLocation(world: World): Location = Location(world, x.toDouble(), y.toDouble(), z.toDouble())

    companion object {
        fun from(location: Location): BlockPos = BlockPos(location.blockX, location.blockY, location.blockZ)
    }
}

/**
 * ワールド非依存のアンカー座標（スポーン・設置物位置）。
 */
data class AnchorPoint(
    val x: Double,
    val y: Double,
    val z: Double,
    val yaw: Float = 0f,
    val pitch: Float = 0f
) {
    fun toLocation(world: World): Location = Location(world, x, y, z, yaw, pitch)

    fun toBlockPos(): BlockPos = BlockPos(floor(x).toInt(), floor(y).toInt(), floor(z).toInt())
}

/**
 * ID付き設置物アンカー。
 */
data class StationAnchor(
    val id: String,
    val type: StationType,
    val point: AnchorPoint
)

/**
 * ワールド非依存の軸平行境界ボックス（エリア判定・柵領域）。
 */
data class BoundingBox3i(
    val minX: Int,
    val minY: Int,
    val minZ: Int,
    val maxX: Int,
    val maxY: Int,
    val maxZ: Int
) {
    fun contains(x: Int, y: Int, z: Int): Boolean =
        x in minX..maxX && y in minY..maxY && z in minZ..maxZ

    fun contains(location: Location): Boolean =
        contains(location.blockX, location.blockY, location.blockZ)

    companion object {
        fun of(x1: Int, y1: Int, z1: Int, x2: Int, y2: Int, z2: Int): BoundingBox3i = BoundingBox3i(
            minX = min(x1, x2),
            minY = min(y1, y2),
            minZ = min(z1, z2),
            maxX = max(x1, x2),
            maxY = max(y1, y2),
            maxZ = max(z1, z2)
        )
    }
}

/**
 * 敵出現地点アンカー群。
 */
data class EnemySpawnAnchors(
    val cityBandits: List<AnchorPoint>,
    val raidBandits: List<AnchorPoint>,
    val snowOniBoss: AnchorPoint,
    val oniMinions: List<AnchorPoint>
)

/**
 * `config/map-anchors.yml` の読み込み結果。
 */
data class MapAnchorsConfig(
    val worlds: Map<SeasonStage, String>,
    val lobbySpawn: AnchorPoint,
    val playerSpawns: List<AnchorPoint>,
    val hearth: AnchorPoint,
    val repairDepot: AnchorPoint,
    val nabePots: List<StationAnchor>,
    val gateThermometers: List<StationAnchor>,
    val futons: List<StationAnchor>,
    val barricadeRegions: List<BoundingBox3i>,
    val zones: Map<ZoneId, BoundingBox3i>,
    val enemySpawns: EnemySpawnAnchors
)

/**
 * プラグイン全体の設定ルート。
 */
data class GameConfig(
    val presets: PresetsConfig,
    val mapAnchors: MapAnchorsConfig
) {
    companion object {
        const val PRESETS_RESOURCE_PATH = "config/presets.yml"
        const val MAP_ANCHORS_RESOURCE_PATH = "config/map-anchors.yml"

        fun load(plugin: JavaPlugin): GameConfig {
            val presetsYaml = loadYaml(plugin, PRESETS_RESOURCE_PATH)
            val anchorsYaml = loadYaml(plugin, MAP_ANCHORS_RESOURCE_PATH)
            return GameConfig(
                presets = parsePresets(presetsYaml),
                mapAnchors = parseMapAnchors(anchorsYaml)
            )
        }

        private fun loadYaml(plugin: JavaPlugin, relativePath: String): YamlConfiguration {
            val targetFile = File(plugin.dataFolder, relativePath)
            if (!targetFile.exists()) {
                targetFile.parentFile?.mkdirs()
                if (plugin.getResource(relativePath) != null) {
                    plugin.saveResource(relativePath, false)
                }
            }
            if (targetFile.exists()) {
                return YamlConfiguration.loadConfiguration(targetFile)
            }
            val stream = plugin.getResource(relativePath)
            return if (stream != null) {
                InputStreamReader(stream, StandardCharsets.UTF_8).use { reader ->
                    YamlConfiguration.loadConfiguration(reader)
                }
            } else {
                YamlConfiguration()
            }
        }

        fun parsePresets(section: ConfigurationSection): PresetsConfig {
            val defaultPreset = section.getString("default-preset")
                ?.let { runCatching { TimePreset.valueOf(it.uppercase()) }.getOrNull() }
                ?: TimePreset.STANDARD

            val fallbackEntries = mapOf(
                TimePreset.QUICK to PresetEntry(300, 360, 60, 100.0, 1.0, 0.9),
                TimePreset.STANDARD to PresetEntry(480, 600, 90, 120.0, 1.0, 1.0),
                TimePreset.LONG to PresetEntry(720, 900, 120, 150.0, 0.85, 1.15),
                TimePreset.CUSTOM to PresetEntry(480, 600, 90, 120.0, 1.0, 1.0)
            )

            val presetsSection = section.getConfigurationSection("presets")
            val parsedPresets = TimePreset.entries.associateWith { preset ->
                val sub = presetsSection?.getConfigurationSection(preset.name)
                val fb = fallbackEntries.getValue(preset)
                PresetEntry(
                    shiwasuSeconds = sub?.getInt("shiwasu-seconds", fb.shiwasuSeconds) ?: fb.shiwasuSeconds,
                    shogatsuSeconds = sub?.getInt("shogatsu-seconds", fb.shogatsuSeconds) ?: fb.shogatsuSeconds,
                    raidGraceSeconds = sub?.getInt("raid-grace-seconds", fb.raidGraceSeconds) ?: fb.raidGraceSeconds,
                    hearthMaxHp = sub?.getDouble("hearth-max-hp", fb.hearthMaxHp) ?: fb.hearthMaxHp,
                    fuelDecayMultiplier = sub?.getDouble("fuel-decay-multiplier", fb.fuelDecayMultiplier)
                        ?: fb.fuelDecayMultiplier,
                    coldSeverityMultiplier = sub?.getDouble("cold-severity-multiplier", fb.coldSeverityMultiplier)
                        ?: fb.coldSeverityMultiplier
                )
            }

            val defaultStageTemps = mapOf(
                SeasonStage.SHIWASU to -5.0,
                SeasonStage.SHOGATSU to -15.0,
                SeasonStage.SETSUBUN to -28.0,
                SeasonStage.RISSHUN to 12.0
            )
            val tempSection = section.getConfigurationSection("stage-temperatures")
            val stageTemps = SeasonStage.entries.associateWith { stage ->
                tempSection?.getDouble(stage.name, defaultStageTemps.getValue(stage))
                    ?: defaultStageTemps.getValue(stage)
            }

            val defaultZoneOffsets = mapOf(
                ZoneId.MOUNTAIN to -6.0,
                ZoneId.BASE_TOWN to 0.0,
                ZoneId.BRIDGE_RIVER to -4.0,
                ZoneId.CITY to -2.0,
                ZoneId.CAVE to 0.0
            )
            val zoneSection = section.getConfigurationSection("zone-temperature-offsets")
            val zoneOffsets = ZoneId.entries.associateWith { zone ->
                zoneSection?.getDouble(zone.name, defaultZoneOffsets.getValue(zone))
                    ?: defaultZoneOffsets.getValue(zone)
            }

            val scalingSection = section.getConfigurationSection("player-scaling")
            val playerScaling = PlayerScalingConfig(
                minPlayers = scalingSection?.getInt("min-players", 1) ?: 1,
                maxPlayers = scalingSection?.getInt("max-players", 5) ?: 5,
                hearthHpPerExtraPlayer = scalingSection?.getDouble("hearth-hp-per-extra-player", 0.20) ?: 0.20,
                enemyHpPerExtraPlayer = scalingSection?.getDouble("enemy-hp-per-extra-player", 0.25) ?: 0.25,
                enemyCountPerExtraPlayer = scalingSection?.getDouble("enemy-count-per-extra-player", 0.35) ?: 0.35,
                repairCostPerExtraPlayer = scalingSection?.getDouble("repair-cost-per-extra-player", 0.15) ?: 0.15,
                sleepRatioRequired = scalingSection?.getDouble("sleep-ratio-required", 1.0) ?: 1.0
            )

            return PresetsConfig(
                defaultPreset = defaultPreset,
                presets = parsedPresets,
                stageBaseTemperatures = stageTemps,
                zoneTemperatureOffsets = zoneOffsets,
                playerScaling = playerScaling
            )
        }

        fun parseMapAnchors(section: ConfigurationSection): MapAnchorsConfig {
            val worldsSection = section.getConfigurationSection("worlds")
            val worlds = SeasonStage.entries.associateWith { stage ->
                worldsSection?.getString(stage.name, stage.worldName) ?: stage.worldName
            }

            val lobbySpawn = readAnchor(
                section.getConfigurationSection("lobby-spawn"),
                AnchorPoint(0.5, 80.0, 0.5)
            )
            val playerSpawns = readAnchorList(section, "player-spawns")
                .ifEmpty { listOf(AnchorPoint(0.5, 65.0, 4.5)) }

            val stationsSection = section.getConfigurationSection("stations")
            val hearth = readAnchor(
                stationsSection?.getConfigurationSection("hearth"),
                AnchorPoint(0.5, 65.0, 0.5)
            )
            val repairDepot = readAnchor(
                stationsSection?.getConfigurationSection("repair-depot"),
                AnchorPoint(5.5, 65.0, -3.5, yaw = 90f)
            )
            val nabePots = readStationList(stationsSection, "nabe-pots", StationType.NABE_POT)
            val gateThermometers = readStationList(stationsSection, "gate-thermometers", StationType.GATE_THERMOMETER)
            val futons = readStationList(stationsSection, "futons", StationType.FUTON)

            val barricadeRegions = readBoxList(section, "barricade-regions")

            val zonesSection = section.getConfigurationSection("zones")
            val zones = buildMap {
                ZoneId.entries.forEach { zone ->
                    val box = readBox(zonesSection?.getConfigurationSection(zone.name))
                    if (box != null) {
                        put(zone, box)
                    }
                }
            }

            val enemySection = section.getConfigurationSection("enemy-spawns")
            val enemySpawns = EnemySpawnAnchors(
                cityBandits = readAnchorList(enemySection, "city-bandits"),
                raidBandits = readAnchorList(enemySection, "raid-bandits"),
                snowOniBoss = readAnchor(
                    enemySection?.getConfigurationSection("snow-oni-boss"),
                    AnchorPoint(0.5, 65.0, 50.5, yaw = 180f)
                ),
                oniMinions = readAnchorList(enemySection, "oni-minions")
            )

            return MapAnchorsConfig(
                worlds = worlds,
                lobbySpawn = lobbySpawn,
                playerSpawns = playerSpawns,
                hearth = hearth,
                repairDepot = repairDepot,
                nabePots = nabePots,
                gateThermometers = gateThermometers,
                futons = futons,
                barricadeRegions = barricadeRegions,
                zones = zones,
                enemySpawns = enemySpawns
            )
        }

        private fun readAnchor(section: ConfigurationSection?, fallback: AnchorPoint): AnchorPoint {
            if (section == null) return fallback
            return AnchorPoint(
                x = section.getDouble("x", fallback.x),
                y = section.getDouble("y", fallback.y),
                z = section.getDouble("z", fallback.z),
                yaw = section.getDouble("yaw", fallback.yaw.toDouble()).toFloat(),
                pitch = section.getDouble("pitch", fallback.pitch.toDouble()).toFloat()
            )
        }

        private fun readAnchorFromMap(map: Map<*, *>): AnchorPoint = AnchorPoint(
            x = map.doubleOf("x", 0.0),
            y = map.doubleOf("y", 65.0),
            z = map.doubleOf("z", 0.0),
            yaw = map.doubleOf("yaw", 0.0).toFloat(),
            pitch = map.doubleOf("pitch", 0.0).toFloat()
        )

        private fun readAnchorList(section: ConfigurationSection?, key: String): List<AnchorPoint> {
            if (section == null) return emptyList()
            return section.getMapList(key).map(::readAnchorFromMap)
        }

        private fun readStationList(
            section: ConfigurationSection?,
            key: String,
            type: StationType
        ): List<StationAnchor> {
            if (section == null) return emptyList()
            return section.getMapList(key).mapIndexed { index, map ->
                val id = map["id"]?.toString()?.takeIf { it.isNotBlank() }
                    ?: "${type.name.lowercase()}_${index + 1}"
                StationAnchor(
                    id = id,
                    type = type,
                    point = readAnchorFromMap(map)
                )
            }
        }

        private fun readBox(section: ConfigurationSection?): BoundingBox3i? {
            if (section == null) return null
            return BoundingBox3i.of(
                section.getInt("min-x"),
                section.getInt("min-y"),
                section.getInt("min-z"),
                section.getInt("max-x"),
                section.getInt("max-y"),
                section.getInt("max-z")
            )
        }

        private fun readBoxList(section: ConfigurationSection, key: String): List<BoundingBox3i> =
            section.getMapList(key).map { map ->
                BoundingBox3i.of(
                    map.intOf("min-x", 0),
                    map.intOf("min-y", 0),
                    map.intOf("min-z", 0),
                    map.intOf("max-x", 0),
                    map.intOf("max-y", 0),
                    map.intOf("max-z", 0)
                )
            }

        private fun Map<*, *>.doubleOf(key: String, default: Double): Double =
            (this[key] as? Number)?.toDouble() ?: this[key]?.toString()?.toDoubleOrNull() ?: default

        private fun Map<*, *>.intOf(key: String, default: Int): Int =
            (this[key] as? Number)?.toInt() ?: this[key]?.toString()?.toIntOrNull() ?: default
    }
}
