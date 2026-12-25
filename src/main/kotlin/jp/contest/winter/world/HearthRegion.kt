package jp.contest.winter.world

import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.BoundingBox3i
import org.bukkit.Location
import org.bukkit.util.Vector
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 大囲炉裏の複数ブロック領域（両端含む整数ブロック座標）。
 * ワールド連続空間上のAABBは `[minX, maxX + 1.0] × [minY, maxY + 1.0] × [minZ, maxZ + 1.0]`。
 */
data class HearthRegion(
    val minX: Int,
    val minY: Int,
    val minZ: Int,
    val maxX: Int,
    val maxY: Int,
    val maxZ: Int
) {
    init {
        require(minX <= maxX) { "minX ($minX) must be <= maxX ($maxX)" }
        require(minY <= maxY) { "minY ($minY) must be <= maxY ($maxY)" }
        require(minZ <= maxZ) { "minZ ($minZ) must be <= maxZ ($maxZ)" }
    }

    val sizeX: Int get() = maxX - minX + 1
    val sizeY: Int get() = maxY - minY + 1
    val sizeZ: Int get() = maxZ - minZ + 1

    val boxMinX: Double get() = minX.toDouble()
    val boxMinY: Double get() = minY.toDouble()
    val boxMinZ: Double get() = minZ.toDouble()
    val boxMaxX: Double get() = maxX + 1.0
    val boxMaxY: Double get() = maxY + 1.0
    val boxMaxZ: Double get() = maxZ + 1.0

    fun isOversized(threshold: Int = OVERSIZE_WARN_THRESHOLD): Boolean =
        sizeX > threshold || sizeY > threshold || sizeZ > threshold

    fun formatSize(): String = "${sizeX}×${sizeY}×${sizeZ}"

    fun formatRange(): String = "($minX, $minY, $minZ) 〜 ($maxX, $maxY, $maxZ)"

    fun containsBlock(bx: Int, by: Int, bz: Int): Boolean =
        bx in minX..maxX && by in minY..maxY && bz in minZ..maxZ

    fun contains(x: Double, y: Double, z: Double): Boolean {
        if (!x.isFinite() || !y.isFinite() || !z.isFinite()) return false
        return x in boxMinX..boxMaxX && y in boxMinY..boxMaxY && z in boxMinZ..boxMaxZ
    }

    fun contains(location: Location): Boolean = contains(location.x, location.y, location.z)

    /**
     * 領域表面までの3次元ユークリッド距離（領域内部・境界上は `0.0`）。
     */
    fun distanceToSurface(x: Double, y: Double, z: Double): Double {
        if (!x.isFinite() || !y.isFinite() || !z.isFinite()) return Double.POSITIVE_INFINITY
        val cx = x.coerceIn(boxMinX, boxMaxX)
        val cy = y.coerceIn(boxMinY, boxMaxY)
        val cz = z.coerceIn(boxMinZ, boxMaxZ)
        val dx = x - cx
        val dy = y - cy
        val dz = z - cz
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    fun distanceToSurface(location: Location): Double = distanceToSurface(location.x, location.y, location.z)

    /**
     * 水平面（XZ平面）での領域表面までの距離（スポーン禁止安全半径判定用）。
     */
    fun horizontalDistanceToSurface(x: Double, z: Double): Double =
        distanceToSurface(x, center().y, z)

    /**
     * 領域表面上の最近傍点を返す。
     * 厳密に領域内部にある場合は、6面のうち最も近い面へスナップした点を返す。
     */
    fun nearestSurfacePoint(x: Double, y: Double, z: Double): AnchorPoint {
        if (!x.isFinite() || !y.isFinite() || !z.isFinite()) return center()
        val cx = x.coerceIn(boxMinX, boxMaxX)
        val cy = y.coerceIn(boxMinY, boxMaxY)
        val cz = z.coerceIn(boxMinZ, boxMaxZ)

        val strictlyInside = x > boxMinX && x < boxMaxX &&
            y > boxMinY && y < boxMaxY &&
            z > boxMinZ && z < boxMaxZ
        if (!strictlyInside) {
            return AnchorPoint(cx, cy, cz)
        }

        val dMinX = x - boxMinX
        val dMaxX = boxMaxX - x
        val dMinY = y - boxMinY
        val dMaxY = boxMaxY - y
        val dMinZ = z - boxMinZ
        val dMaxZ = boxMaxZ - z
        val best = minOf(dMinX, dMaxX, dMinY, dMaxY, dMinZ, dMaxZ)
        return when (best) {
            dMinX -> AnchorPoint(boxMinX, y, z)
            dMaxX -> AnchorPoint(boxMaxX, y, z)
            dMinY -> AnchorPoint(x, boxMinY, z)
            dMaxY -> AnchorPoint(x, boxMaxY, z)
            dMinZ -> AnchorPoint(x, y, boxMinZ)
            else -> AnchorPoint(x, y, boxMaxZ)
        }
    }

    fun nearestSurfacePoint(location: Location): AnchorPoint =
        nearestSurfacePoint(location.x, location.y, location.z)

    /**
     * 敵AIの移動目標用。領域表面の最近傍点から水平方向外側へ [outwardOffset] 押し出した地点を返す。
     */
    fun nearestOuterApproachPoint(
        x: Double,
        y: Double,
        z: Double,
        outwardOffset: Double = 0.75
    ): AnchorPoint {
        val surface = nearestSurfacePoint(x, minY.toDouble(), z)
        val c = center()
        var vx = surface.x - c.x
        var vz = surface.z - c.z
        val len = sqrt(vx * vx + vz * vz)
        if (!len.isFinite() || len < 1.0e-4) {
            vx = 0.0
            vz = 1.0
        } else {
            vx /= len
            vz /= len
        }
        val offset = outwardOffset.coerceAtLeast(0.0)
        return AnchorPoint(
            x = surface.x + vx * offset,
            y = minY.toDouble(),
            z = surface.z + vz * offset
        )
    }

    /**
     * 町内会レスキュー等の安全な帰還テレポート先（領域南側の外側）。
     */
    fun safeRespawnPoint(southOffset: Double = 1.6): AnchorPoint =
        AnchorPoint(center().x, minY.toDouble(), boxMaxZ + southOffset.coerceAtLeast(0.5), 180f, 0f)

    /**
     * 視線レイと領域AABBの交差判定（スラブ法）。交差しない場合は `null`、交差する場合は始点からの距離を返す。
     */
    fun rayIntersectionDistance(
        ox: Double,
        oy: Double,
        oz: Double,
        dx: Double,
        dy: Double,
        dz: Double,
        maxDistance: Double
    ): Double? {
        if (!maxDistance.isFinite() || maxDistance < 0.0) return null
        if (!ox.isFinite() || !oy.isFinite() || !oz.isFinite()) return null
        if (!dx.isFinite() || !dy.isFinite() || !dz.isFinite()) return null

        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (!len.isFinite() || len < 1.0e-9) return null

        val ndx = dx / len
        val ndy = dy / len
        val ndz = dz / len

        var tMin = 0.0
        var tMax = maxDistance

        fun clipAxis(origin: Double, dir: Double, minBound: Double, maxBound: Double): Boolean {
            if (abs(dir) < 1.0e-9) {
                return origin in minBound..maxBound
            }
            val inv = 1.0 / dir
            var t1 = (minBound - origin) * inv
            var t2 = (maxBound - origin) * inv
            if (t1 > t2) {
                val tmp = t1
                t1 = t2
                t2 = tmp
            }
            tMin = max(tMin, t1)
            tMax = min(tMax, t2)
            return tMin <= tMax
        }

        if (!clipAxis(ox, ndx, boxMinX, boxMaxX)) return null
        if (!clipAxis(oy, ndy, boxMinY, boxMaxY)) return null
        if (!clipAxis(oz, ndz, boxMinZ, boxMaxZ)) return null

        return if (tMin in 0.0..maxDistance) tMin else null
    }

    fun intersectsRay(
        ox: Double,
        oy: Double,
        oz: Double,
        dx: Double,
        dy: Double,
        dz: Double,
        maxDistance: Double
    ): Boolean = rayIntersectionDistance(ox, oy, oz, dx, dy, dz, maxDistance) != null

    fun intersectsRay(origin: Location, direction: Vector, maxDistance: Double): Boolean =
        intersectsRay(origin.x, origin.y, origin.z, direction.x, direction.y, direction.z, maxDistance)

    fun rayIntersectionDistance(origin: Location, direction: Vector, maxDistance: Double): Double? =
        rayIntersectionDistance(origin.x, origin.y, origin.z, direction.x, direction.y, direction.z, maxDistance)

    fun center(): AnchorPoint = AnchorPoint(
        x = (minX + maxX + 1) / 2.0,
        y = (minY + maxY + 1) / 2.0,
        z = (minZ + maxZ + 1) / 2.0
    )

    fun bottomCenter(): AnchorPoint = AnchorPoint(
        x = (minX + maxX + 1) / 2.0,
        y = minY.toDouble(),
        z = (minZ + maxZ + 1) / 2.0
    )

    fun toBoundingBox3i(): BoundingBox3i = BoundingBox3i(minX, minY, minZ, maxX, maxY, maxZ)

    companion object {
        const val OVERSIZE_WARN_THRESHOLD: Int = 32

        fun of(x1: Int, y1: Int, z1: Int, x2: Int, y2: Int, z2: Int): HearthRegion = HearthRegion(
            minX = min(x1, x2),
            minY = min(y1, y2),
            minZ = min(z1, z2),
            maxX = max(x1, x2),
            maxY = max(y1, y2),
            maxZ = max(z1, z2)
        )

        fun fromBox(box: BoundingBox3i): HearthRegion =
            of(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ)

        /**
         * `hearth-region` 未設定時の後方互換フォールバック（`hearthCenter` 中心の `3×2×3` 領域）。
         */
        fun defaultFromCenter(hearthCenter: AnchorPoint): HearthRegion {
            val cx = floor(hearthCenter.x).toInt()
            val cy = floor(hearthCenter.y).toInt()
            val cz = floor(hearthCenter.z).toInt()
            return HearthRegion(
                minX = cx - 1,
                minY = cy,
                minZ = cz - 1,
                maxX = cx + 1,
                maxY = cy + 1,
                maxZ = cz + 1
            )
        }
    }
}
