package jp.contest.winter.world

import jp.contest.winter.api.EnemyType
import jp.contest.winter.api.ItemId
import org.bukkit.Material
import java.util.UUID
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 雪上軽トラ／除雪バギーのバランス・物理・操作調整用定数。
 * 実機テスト時の速度・旋回・段差高さ・防寒ボーナスの微調整はこの1箇所で行う。
 */
object VehicleBalance {
    const val MAX_ACTIVE_VEHICLES: Int = 2

    // ---- 速度・加減速（単位: blocks/tick, 徒歩≒0.21585） ----
    const val MAX_FORWARD_SPEED: Double = 0.52 // 約10.4 m/s（徒歩の約2.41倍）
    const val MAX_REVERSE_SPEED: Double = -0.22 // 約-4.4 m/s
    const val FORWARD_ACCEL: Double = 0.032
    const val REVERSE_ACCEL: Double = 0.024
    const val NATURAL_FRICTION_DECEL: Double = 0.016
    const val BRAKE_DECEL: Double = 0.065

    // ---- 旋回（単位: deg/tick） ----
    const val MAX_TURN_DEG_PER_TICK: Float = 6.5f // 幅5〜7mの橋・大通りで快適に曲がれる旋回上限
    const val PIVOT_TURN_DEG_PER_TICK: Float = 3.0f // 低速・停止直後の微調整旋回
    const val STEER_MIN_SPEED_FOR_FULL_TURN: Double = 0.18

    // ---- 段差乗り越え・衝突・重力 ----
    const val MAX_STEP_HEIGHT: Double = 1.0 // 雪層・ハーフブロック・歩道段差をスムーズに登る
    const val VEHICLE_CLEARANCE_HEIGHT: Double = 1.75
    const val GRAVITY_PER_TICK: Double = 0.08
    const val MAX_FALL_SPEED: Double = 0.65
    const val COLLISION_SOUND_MIN_SPEED: Double = 0.12
    const val COLLISION_SOUND_COOLDOWN_TICKS: Int = 12

    // ---- 除雪バンパー接触（野盗・子分向け） ----
    const val BUMPER_MIN_SPEED: Double = 0.24
    const val BUMPER_DAMAGE: Double = 5.0
    const val BUMPER_KNOCKBACK_HORIZONTAL: Double = 0.85
    const val BUMPER_KNOCKBACK_VERTICAL: Double = 0.38
    const val BUMPER_HIT_COOLDOWN_TICKS: Long = 30L
    const val BUMPER_REACH_FORWARD: Double = 1.35
    const val BUMPER_HIT_RADIUS: Double = 1.35

    // ---- 防寒・荷台倉庫・車庫 ----
    const val CABIN_WARMTH_BONUS_C: Double = 9.0
    const val MAX_CARGO_ITEMS: Int = 192
    const val MOUNT_GRACE_TICKS: Int = 12
    const val BASE_PARKING_RADIUS: Double = 26.0
    const val REPAIR_DEPOT_PARKING_RADIUS: Double = 16.0
    const val PARKED_MAX_SPEED: Double = 0.03
    const val GARAGE_TECH_REQUIRED_LEVEL: Int = 2
    val GARAGE_SUMMON_COST: Map<ItemId, Int> = mapOf(
        ItemId.FIREWOOD to 3,
        ItemId.SCRAP to 5
    )
}

/**
 * 荷台に積載する資源の識別キー（カスタムアイテム優先、バニラ資源も対応）。
 */
data class CargoEntryKey(
    val customItemId: ItemId?,
    val vanillaMaterial: Material
) {
    fun displayName(): String {
        customItemId?.let { return it.displayName }
        return when (vanillaMaterial) {
            Material.OAK_LOG -> "オークの原木"
            Material.SPRUCE_LOG -> "トウヒの原木"
            Material.DARK_OAK_LOG -> "ダークオークの原木"
            Material.BIRCH_LOG -> "シラカバの原木"
            Material.OAK_PLANKS -> "オークの板材"
            Material.SPRUCE_PLANKS -> "トウヒの板材"
            Material.DARK_OAK_PLANKS -> "ダークオークの板材"
            Material.BIRCH_PLANKS -> "シラカバの板材"
            Material.STICK -> "棒"
            Material.CARROT -> "ニンジン"
            Material.POTATO -> "ジャガイモ"
            Material.BROWN_MUSHROOM -> "茶色のキノコ"
            Material.RED_MUSHROOM -> "赤色のキノコ"
            Material.BEETROOT -> "ビートルート"
            Material.SWEET_BERRIES -> "スイートベリー"
            Material.IRON_NUGGET -> "鉄塊"
            Material.IRON_INGOT -> "鉄インゴット"
            else -> vanillaMaterial.name
        }
    }

    /**
     * 拠点の修復資材置き場へ直接納品できる場合の1個あたり換算ポイント。
     * 0 は非修復資源（野菜・餅など）で、納品時は荷台に残す。
     */
    fun repairPoints(): Int {
        if (customItemId != null) {
            return when (customItemId) {
                ItemId.FIREWOOD, ItemId.SCRAP -> 2
                ItemId.REPAIR_KIT -> 5
                else -> 0
            }
        }
        return when (vanillaMaterial) {
            Material.OAK_LOG,
            Material.SPRUCE_LOG,
            Material.DARK_OAK_LOG,
            Material.BIRCH_LOG,
            Material.IRON_NUGGET -> 2
            Material.OAK_PLANKS,
            Material.SPRUCE_PLANKS,
            Material.DARK_OAK_PLANKS,
            Material.BIRCH_PLANKS,
            Material.STICK -> 1
            Material.IRON_INGOT -> 4
            else -> 0
        }
    }

    companion object {
        fun custom(itemId: ItemId): CargoEntryKey = CargoEntryKey(itemId, itemId.baseMaterial)
        fun vanilla(material: Material): CargoEntryKey = CargoEntryKey(null, material)
    }
}

/**
 * 運転入力の純粋スナップショット（Paper PlayerInput から変換）。
 */
data class VehicleInputSnapshot(
    val forward: Boolean = false,
    val backward: Boolean = false,
    val left: Boolean = false,
    val right: Boolean = false,
    val jump: Boolean = false,
    val sneak: Boolean = false
)

/**
 * 前方段差・障害物の評価結果。
 */
sealed interface StepOutcome {
    data object ClearAtCurrentY : StepOutcome
    data class Climb(val targetY: Double) : StepOutcome
    data object Blocked : StepOutcome
}

/**
 * 荷台への積載処理結果。
 */
data class CargoLoadResult(
    val loadedCount: Int,
    val remainingOffers: List<Pair<CargoEntryKey, Int>>
)

/**
 * 荷台から拠点修復資材プールへの直接納品結果。
 */
data class CargoDepositResult(
    val depositedItemCount: Int,
    val gainedRepairPoints: Int
)

/**
 * メモリ上で管理する雪上軽トラの状態データ。
 * 4ワールド切替時もこの状態をそのまま保持し、新ワールドの同一座標へ再生成する。
 */
data class VehicleState(
    val vehicleId: String,
    var x: Double,
    var y: Double,
    var z: Double,
    var yaw: Float,
    var worldName: String,
    var speed: Double = 0.0,
    var verticalSpeed: Double = 0.0,
    var fuelRatio: Double = 1.0,
    var driverId: UUID? = null,
    var mountGraceTicks: Int = 0,
    var collisionSoundCooldownTicks: Int = 0,
    var wheelSpinRad: Float = 0f,
    val cargo: LinkedHashMap<CargoEntryKey, Int> = linkedMapOf(),
    val bumperCooldowns: MutableMap<UUID, Long> = mutableMapOf()
) {
    fun totalCargoCount(): Int = cargo.values.sum()

    fun remainingCargoCapacity(maxCapacity: Int = VehicleBalance.MAX_CARGO_ITEMS): Int =
        (maxCapacity - totalCargoCount()).coerceAtLeast(0)

    fun estimatedRepairPoints(): Int =
        cargo.entries.sumOf { (key, count) -> key.repairPoints() * count.coerceAtLeast(0) }

    /**
     * HUD / 頭上プレート表示用の km/h 換算（1 block/tick = 20 m/s = 72 km/h 換算は速すぎるので
     * 軽トラ体感寄りのスケールで表示）。
     */
    fun speedKmh(): Int = (abs(speed) * 75.0).roundToInt()

    fun renderDirtyKey(): String {
        val occupied = driverId != null
        val kmh = speedKmh()
        val count = totalCargoCount()
        return "$occupied|$kmh|$count"
    }
}

/**
 * 車両の加減速・旋回・段差・バンパー接触判定の純粋ロジック（JUnit 5 単体テスト対象）。
 */
object VehiclePhysicsLogic {

    fun computeNextSpeed(currentSpeed: Double, input: VehicleInputSnapshot): Double {
        val next = when {
            input.jump -> approachZero(currentSpeed, VehicleBalance.BRAKE_DECEL)
            input.forward && !input.backward -> {
                if (currentSpeed < 0.0) {
                    approachZero(currentSpeed, VehicleBalance.BRAKE_DECEL)
                } else {
                    (currentSpeed + VehicleBalance.FORWARD_ACCEL).coerceAtMost(VehicleBalance.MAX_FORWARD_SPEED)
                }
            }
            input.backward && !input.forward -> {
                if (currentSpeed > 0.0) {
                    approachZero(currentSpeed, VehicleBalance.BRAKE_DECEL)
                } else {
                    (currentSpeed - VehicleBalance.REVERSE_ACCEL).coerceAtLeast(VehicleBalance.MAX_REVERSE_SPEED)
                }
            }
            else -> approachZero(currentSpeed, VehicleBalance.NATURAL_FRICTION_DECEL)
        }
        return next.coerceIn(VehicleBalance.MAX_REVERSE_SPEED, VehicleBalance.MAX_FORWARD_SPEED)
    }

    private fun approachZero(value: Double, step: Double): Double = when {
        value > step -> value - step
        value < -step -> value + step
        else -> 0.0
    }

    /**
     * Minecraft の yaw 規約（0°=+Z、左=+Xは負方向、右=-Xは正方向）に従い 1tick あたりの旋回角を返す。
     */
    fun computeYawDelta(currentSpeed: Double, input: VehicleInputSnapshot): Float {
        val steerDir = (if (input.right) 1f else 0f) - (if (input.left) 1f else 0f)
        if (steerDir == 0f) return 0f

        val absSpeed = abs(currentSpeed)
        val turnRate = if (absSpeed < 0.04) {
            VehicleBalance.PIVOT_TURN_DEG_PER_TICK
        } else {
            val factor = (absSpeed / VehicleBalance.STEER_MIN_SPEED_FOR_FULL_TURN).coerceIn(0.0, 1.0).toFloat()
            VehicleBalance.PIVOT_TURN_DEG_PER_TICK +
                (VehicleBalance.MAX_TURN_DEG_PER_TICK - VehicleBalance.PIVOT_TURN_DEG_PER_TICK) * factor
        }
        val reverseSign = if (currentSpeed < -0.02) -1f else 1f
        val delta = steerDir * turnRate * reverseSign
        return delta.coerceIn(-VehicleBalance.MAX_TURN_DEG_PER_TICK, VehicleBalance.MAX_TURN_DEG_PER_TICK)
    }

    fun applySteering(currentYaw: Float, currentSpeed: Double, input: VehicleInputSnapshot): Float =
        normalizeYaw(currentYaw + computeYawDelta(currentSpeed, input))

    fun normalizeYaw(yaw: Float): Float {
        var result = yaw % 360f
        if (result >= 180f) result -= 360f
        if (result < -180f) result += 360f
        return result
    }

    fun forwardVectorXZ(yawDegrees: Float): Pair<Double, Double> {
        val rad = Math.toRadians(yawDegrees.toDouble())
        return (-sin(rad)) to cos(rad)
    }

    /**
     * 進行方向足元の障害物上面 Y と上空間の空き具合から、段差登り／通常進行／衝突停止を判定する。
     */
    fun evaluateVerticalStep(
        currentY: Double,
        obstacleTopY: Double?,
        headroomClear: Boolean,
        maxStepHeight: Double = VehicleBalance.MAX_STEP_HEIGHT
    ): StepOutcome {
        if (!headroomClear) return StepOutcome.Blocked
        if (obstacleTopY == null) return StepOutcome.ClearAtCurrentY
        val delta = obstacleTopY - currentY
        return when {
            delta <= 0.02 -> StepOutcome.ClearAtCurrentY
            delta <= maxStepHeight + 1.0e-6 -> StepOutcome.Climb(obstacleTopY)
            else -> StepOutcome.Blocked
        }
    }

    /**
     * 除雪バンパー接触判定（一定速度以上・野盗/子分のみ・同一対象への連続ヒット防止クールダウン）。
     */
    fun canTriggerBumperHit(
        speed: Double,
        enemyType: EnemyType?,
        targetId: UUID,
        cooldowns: Map<UUID, Long>
    ): Boolean {
        if (speed < VehicleBalance.BUMPER_MIN_SPEED) return false
        if (enemyType != EnemyType.BANDIT && enemyType != EnemyType.ONI_MINION) return false
        return (cooldowns[targetId] ?: 0L) <= 0L
    }

    fun tickCooldowns(cooldowns: MutableMap<UUID, Long>, deltaTicks: Long) {
        if (cooldowns.isEmpty() || deltaTicks <= 0L) return
        val iter = cooldowns.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            val next = entry.value - deltaTicks
            if (next <= 0L) {
                iter.remove()
            } else {
                entry.setValue(next)
            }
        }
    }
}

/**
 * 荷台倉庫（一括積載・全取り出し・上限管理・拠点直接納品）の純粋ロジック（JUnit 5 単体テスト対象）。
 */
object VehicleCargoLogic {

    private val loadableCustomItems: Set<ItemId> = setOf(
        ItemId.FIREWOOD,
        ItemId.SCRAP,
        ItemId.SNOW_VEGETABLE,
        ItemId.FRESH_MOCHI,
        ItemId.ROASTED_MOCHI,
        ItemId.REPAIR_KIT
    )

    private val loadableVanillaMaterials: Set<Material> = setOf(
        Material.OAK_LOG,
        Material.SPRUCE_LOG,
        Material.DARK_OAK_LOG,
        Material.BIRCH_LOG,
        Material.OAK_PLANKS,
        Material.SPRUCE_PLANKS,
        Material.DARK_OAK_PLANKS,
        Material.BIRCH_PLANKS,
        Material.STICK,
        Material.CARROT,
        Material.POTATO,
        Material.BROWN_MUSHROOM,
        Material.RED_MUSHROOM,
        Material.BEETROOT,
        Material.SWEET_BERRIES,
        Material.IRON_NUGGET,
        Material.IRON_INGOT
    )

    fun isLoadableCustomItem(itemId: ItemId?): Boolean = itemId != null && itemId in loadableCustomItems

    fun isLoadableVanillaMaterial(material: Material): Boolean = material in loadableVanillaMaterials

    fun resolveCargoKey(
        customItemId: ItemId?,
        vanillaMaterial: Material,
        isSpecialNonResource: Boolean = false
    ): CargoEntryKey? {
        if (isSpecialNonResource) return null
        if (customItemId != null) {
            return if (isLoadableCustomItem(customItemId)) CargoEntryKey.custom(customItemId) else null
        }
        return if (isLoadableVanillaMaterial(vanillaMaterial)) CargoEntryKey.vanilla(vanillaMaterial) else null
    }

    /**
     * 提供された資源リストを上限 [maxCapacity] まで順番に積載し、積載数と積み残しを返す。
     */
    fun loadIntoCargo(
        cargo: MutableMap<CargoEntryKey, Int>,
        offered: List<Pair<CargoEntryKey, Int>>,
        maxCapacity: Int = VehicleBalance.MAX_CARGO_ITEMS
    ): CargoLoadResult {
        var remaining = (maxCapacity - cargo.values.sum()).coerceAtLeast(0)
        var loaded = 0
        val leftovers = mutableListOf<Pair<CargoEntryKey, Int>>()

        for ((key, amount) in offered) {
            if (amount <= 0) continue
            if (remaining <= 0) {
                leftovers.add(key to amount)
                continue
            }
            val take = amount.coerceAtMost(remaining)
            cargo[key] = (cargo[key] ?: 0) + take
            loaded += take
            remaining -= take
            val left = amount - take
            if (left > 0) {
                leftovers.add(key to left)
            }
        }
        return CargoLoadResult(loadedCount = loaded, remainingOffers = leftovers)
    }

    /**
     * 荷台から最大 [maxItemsToWithdraw] 個を取り出し、取り出し分を返す（超過分は荷台に保持）。
     */
    fun withdrawFromCargo(
        cargo: MutableMap<CargoEntryKey, Int>,
        maxItemsToWithdraw: Int = Int.MAX_VALUE
    ): Map<CargoEntryKey, Int> {
        if (maxItemsToWithdraw <= 0 || cargo.isEmpty()) return emptyMap()
        var budget = maxItemsToWithdraw
        val withdrawn = linkedMapOf<CargoEntryKey, Int>()
        val iter = cargo.entries.iterator()
        while (iter.hasNext() && budget > 0) {
            val entry = iter.next()
            val avail = entry.value.coerceAtLeast(0)
            if (avail <= 0) {
                iter.remove()
                continue
            }
            val take = avail.coerceAtMost(budget)
            withdrawn[entry.key] = (withdrawn[entry.key] ?: 0) + take
            budget -= take
            val left = avail - take
            if (left <= 0) {
                iter.remove()
            } else {
                entry.setValue(left)
            }
        }
        return withdrawn
    }

    /**
     * 修復資材として換算可能な資源のみを荷台から抜き出し、総ポイントを返す。
     * 雪中野菜・餅などの非修復資源は荷台に残す。
     */
    fun depositRepairMaterialsFromCargo(
        cargo: MutableMap<CargoEntryKey, Int>
    ): CargoDepositResult {
        var depositedItems = 0
        var totalPoints = 0
        val iter = cargo.entries.iterator()
        while (iter.hasNext()) {
            val entry = iter.next()
            val unitPts = entry.key.repairPoints()
            if (unitPts <= 0) continue
            val count = entry.value.coerceAtLeast(0)
            depositedItems += count
            totalPoints += count * unitPts
            iter.remove()
        }
        return CargoDepositResult(depositedItemCount = depositedItems, gainedRepairPoints = totalPoints)
    }

    /**
     * 拠点エリア内に駐車中か判定する（荷台からの直接納品可否に使用）。
     */
    fun isParkedInBaseArea(
        speed: Double,
        inExplicitBaseZone: Boolean?,
        distanceToHearth: Double,
        distanceToRepairDepot: Double
    ): Boolean {
        if (abs(speed) > VehicleBalance.PARKED_MAX_SPEED) return false
        val nearAnchor = distanceToHearth <= VehicleBalance.BASE_PARKING_RADIUS ||
            distanceToRepairDepot <= VehicleBalance.REPAIR_DEPOT_PARKING_RADIUS
        return if (inExplicitBaseZone != null) {
            inExplicitBaseZone || nearAnchor
        } else {
            nearAnchor
        }
    }
}
