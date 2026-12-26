package jp.contest.winter.world

import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.BoundingBox3i
import jp.contest.winter.api.ZoneId
import org.bukkit.Location
import java.util.UUID

internal enum class CaveLayer(val displayName: String) {
    ENTRANCE("入口"),
    MIDDLE("中層"),
    GEOTHERMAL("地熱ドーム")
}

internal data class CaveClimate(val layer: CaveLayer, val ambientC: Double)

internal data class CaveArea(
    val bounds: BoundingBox3i,
    val entrance: AnchorPoint?,
    val core: AnchorPoint?,
    val radius: Double,
    val worlds: Set<UUID>
) {
    fun appliesTo(world: UUID?) = worlds.isEmpty() || world in worlds

    fun contains(location: Location) = appliesTo(location.world?.uid) && bounds.contains(location)

    fun climateAt(location: Location): CaveClimate? {
        if (!contains(location)) return null
        if (isGeothermal(location)) return CaveClimate(CaveLayer.GEOTHERMAL, GEOTHERMAL_C)

        val progress = progressAt(location)
        val layer = if (progress <= ENTRANCE_PROGRESS) CaveLayer.ENTRANCE else CaveLayer.MIDDLE
        return CaveClimate(layer, ENTRANCE_C + (DEEP_C - ENTRANCE_C) * progress)
    }

    fun isGeothermal(location: Location): Boolean {
        val center = core ?: return false
        if (radius <= 0.0 || !contains(location)) return false
        val dx = location.x - center.x
        val dy = location.y - center.y
        val dz = location.z - center.z
        return dx * dx + dy * dy + dz * dz <= radius * radius
    }

    private fun progressAt(location: Location): Double {
        val start = entrance ?: return 0.0
        val end = core ?: return 0.0
        val dx = end.x - start.x
        val dy = end.y - start.y
        val dz = end.z - start.z
        val lengthSquared = dx * dx + dy * dy + dz * dz
        if (lengthSquared == 0.0) return 0.0
        return (((location.x - start.x) * dx + (location.y - start.y) * dy +
            (location.z - start.z) * dz) / lengthSquared).coerceIn(0.0, 1.0)
    }

    companion object {
        const val ENTRANCE_C = -6.0
        const val DEEP_C = -16.0
        const val GEOTHERMAL_C = 12.0
        private const val ENTRANCE_PROGRESS = 0.15
    }
}

internal fun resolveMapZone(zones: Map<ZoneId, BoundingBox3i>, location: Location, cave: CaveArea?): ZoneId? {
    if (cave?.contains(location) == true || zones[ZoneId.CAVE]?.contains(location) == true) return ZoneId.CAVE
    return zones.entries.firstOrNull { it.value.contains(location) }?.key
}
