package jp.contest.winter.display

import org.joml.Quaternionf
import org.joml.Vector3f
import kotlin.math.max
import kotlin.math.sqrt

/**
 * 伸びるお餅 `BlockDisplay` に適用する変換データ（中心軸がアンカーからターゲット胴体中心を結ぶ）。
 */
data class MochiTransformData(
    val translation: Vector3f,
    val leftRotation: Quaternionf,
    val scale: Vector3f,
    val distance: Double
)

/**
 * 伸びるお餅の補間変換・ゴム引き戻し物理の純粋計算ヘルパー（単体テスト対象）。
 * Bukkit サーバー非依存でゼロベクトル・NaN・真逆ベクトル（-Z）を安全にガードする。
 */
object MochiStretchMath {
    /** 通常敵（野盗・子分）の拘束時間（4.5秒 = 90tick） */
    const val NORMAL_TETHER_TICKS: Int = 90

    /** ボス（雪鬼）の拘束時間（2.0秒 = 40tick） */
    const val BOSS_TETHER_TICKS: Int = 40

    /** ボス連続拘束防止の内部耐性時間（拘束2.0秒 + 耐性2.5秒 = 4.5秒） */
    const val BOSS_IMMUNITY_MILLIS: Long = 4_500L

    /** 伸びるお餅の基本太さ・最小太さ・最小長さ */
    const val BASE_THICKNESS: Float = 0.30f
    const val MIN_THICKNESS: Float = 0.09f
    const val MIN_LENGTH: Float = 0.14f

    /** ゴム引き戻しが発動しない自由移動半径 */
    const val NORMAL_FREE_RADIUS: Double = 2.2
    const val BOSS_FREE_RADIUS: Double = 2.5

    /**
     * アンカーからターゲット胴体中心へのベクトル `(dx, dy, dz)` に対し、
     * 餅 `BlockDisplay` の `Transformation` 要素を計算する。
     */
    fun computeStretchTransform(
        dx: Double,
        dy: Double,
        dz: Double,
        baseThickness: Float = BASE_THICKNESS,
        minThickness: Float = MIN_THICKNESS,
        minLength: Float = MIN_LENGTH
    ): MochiTransformData {
        val safeBase = if (baseThickness.isFinite() && baseThickness > 0f) baseThickness else BASE_THICKNESS
        val safeMinThick = if (minThickness.isFinite() && minThickness > 0f) minThickness else MIN_THICKNESS
        val safeMinLen = if (minLength.isFinite() && minLength > 0f) minLength else MIN_LENGTH

        if (!dx.isFinite() || !dy.isFinite() || !dz.isFinite()) {
            return fallbackTransform(safeBase, safeMinLen)
        }

        val d = sqrt(dx * dx + dy * dy + dz * dz)
        if (!d.isFinite() || d < 1.0e-4) {
            return fallbackTransform(safeBase, safeMinLen)
        }

        val dirX = (dx / d).toFloat()
        val dirY = (dy / d).toFloat()
        val dirZ = (dz / d).toFloat()
        if (!dirX.isFinite() || !dirY.isFinite() || !dirZ.isFinite()) {
            return fallbackTransform(safeBase, safeMinLen)
        }

        val dir = Vector3f(dirX, dirY, dirZ)
        val rot = if (dir.z < -0.9999f) {
            Quaternionf().rotationY(Math.PI.toFloat())
        } else {
            Quaternionf().rotationTo(Vector3f(0f, 0f, 1f), dir)
        }

        val safeRot = if (rot.x.isFinite() && rot.y.isFinite() && rot.z.isFinite() && rot.w.isFinite()) {
            rot
        } else {
            Quaternionf()
        }

        val thickness = (safeBase / sqrt(1.0 + d * 0.45))
            .toFloat()
            .coerceIn(safeMinThick.coerceAtMost(safeBase), safeBase)
        val length = max(d.toFloat(), safeMinLen)

        // BlockDisplay は [0, 1]^3 の原点が角のため、X/Y を半分ずらして回転させ、
        // 餅の中心軸が (0, 0, 0) から (dx, dy, dz) を通るようにする。
        val translation = safeRot.transform(Vector3f(-0.5f * thickness, -0.5f * thickness, 0f))
        if (!translation.x.isFinite() || !translation.y.isFinite() || !translation.z.isFinite()) {
            return fallbackTransform(safeBase, safeMinLen)
        }

        return MochiTransformData(
            translation = translation,
            leftRotation = safeRot,
            scale = Vector3f(thickness, thickness, length),
            distance = d
        )
    }

    /**
     * アンカーからターゲットへの相対座標が自由半径を超えている場合、
     * アンカー方向へゴムのように引き戻す速度ベクトルを返す。
     */
    fun computeRubberPullVelocity(
        dxToTarget: Double,
        dyToTarget: Double,
        dzToTarget: Double,
        currentVx: Double,
        currentVy: Double,
        currentVz: Double,
        isBoss: Boolean
    ): Vector3f? {
        if (!dxToTarget.isFinite() || !dyToTarget.isFinite() || !dzToTarget.isFinite()) {
            return null
        }

        val d = sqrt(dxToTarget * dxToTarget + dyToTarget * dyToTarget + dzToTarget * dzToTarget)
        val freeRadius = if (isBoss) BOSS_FREE_RADIUS else NORMAL_FREE_RADIUS
        if (!d.isFinite() || d <= freeRadius || d < 1.0e-4) {
            return null
        }

        val excess = d - freeRadius
        val basePull: Double
        val springK: Double
        val maxPullSpeed: Double
        val blendKeep: Double
        if (isBoss) {
            basePull = 0.10
            springK = 0.14
            maxPullSpeed = 0.36
            blendKeep = 0.60
        } else {
            basePull = 0.22
            springK = 0.38
            maxPullSpeed = 0.85
            blendKeep = 0.30
        }

        val pullMag = (basePull + excess * springK).coerceAtMost(maxPullSpeed)
        val ux = -dxToTarget / d
        val uy = -dyToTarget / d
        val uz = -dzToTarget / d

        val safeVx = if (currentVx.isFinite()) currentVx else 0.0
        val safeVy = if (currentVy.isFinite()) currentVy else 0.0
        val safeVz = if (currentVz.isFinite()) currentVz else 0.0

        val vx = safeVx * blendKeep + ux * pullMag
        val vz = safeVz * blendKeep + uz * pullMag
        val vy = (safeVy * 0.45 + uy * pullMag * 0.5 + 0.06).coerceIn(-0.35, 0.28)

        if (!vx.isFinite() || !vy.isFinite() || !vz.isFinite()) {
            return null
        }
        return Vector3f(vx.toFloat(), vy.toFloat(), vz.toFloat())
    }

    private fun fallbackTransform(baseThickness: Float, minLength: Float): MochiTransformData =
        MochiTransformData(
            translation = Vector3f(-0.5f * baseThickness, -0.5f * baseThickness, 0f),
            leftRotation = Quaternionf(),
            scale = Vector3f(baseThickness, baseThickness, minLength),
            distance = 0.0
        )
}
