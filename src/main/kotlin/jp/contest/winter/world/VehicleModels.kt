package jp.contest.winter.world

import jp.contest.winter.api.BlockPos
import jp.contest.winter.api.EnemyType
import jp.contest.winter.api.ItemId
import org.bukkit.Material
import org.bukkit.block.Block
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryHolder
import java.util.UUID
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 雪上軽トラ／除雪バギーのバランス・物理・操作調整用定数。
 * 実機テスト時の速度・旋回・段差高さ・防寒ボーナスの微調整はこの1箇所で行う。
 */
object VehicleBalance {
    const val MAX_ACTIVE_VEHICLES: Int = 2

    // ---- 速度・加減速（単位: blocks/tick, 徒歩≒0.21585、現行比 約1.5倍へ引き上げ） ----
    const val MAX_FORWARD_SPEED: Double = 0.78 // 約15.6 m/s（旧0.52の1.5倍）
    const val MAX_REVERSE_SPEED: Double = -0.32 // 約-6.4 m/s（旧-0.22の約1.45倍）
    const val FORWARD_ACCEL: Double = 0.048 // 旧0.032の1.5倍
    const val REVERSE_ACCEL: Double = 0.034 // 旧0.024の約1.42倍
    const val NATURAL_FRICTION_DECEL: Double = 0.022
    const val BRAKE_DECEL: Double = 0.095

    // ---- 旋回（単位: deg/tick） ----
    const val MAX_TURN_DEG_PER_TICK: Float = 6.5f // 幅5〜7mの橋・大通りで快適に曲がれる旋回上限
    const val PIVOT_TURN_DEG_PER_TICK: Float = 3.0f // 低速・停止直後の微調整旋回
    const val STEER_MIN_SPEED_FOR_FULL_TURN: Double = 0.18

    // ---- 段差乗り越え・衝突・重力 ----
    const val MAX_STEP_HEIGHT: Double = 1.05 // 高速走行時も1ブロック未満段差・スロープを安定して登る
    const val VEHICLE_CLEARANCE_HEIGHT: Double = 1.75
    const val GRAVITY_PER_TICK: Double = 0.08
    const val MAX_FALL_SPEED: Double = 0.65
    const val COLLISION_SOUND_MIN_SPEED: Double = 0.12
    const val COLLISION_SOUND_COOLDOWN_TICKS: Int = 12

    // ---- 薄い雪の除雪走行 ----
    const val PLOW_MIN_SPEED: Double = 0.04
    const val PLOW_SOUND_COOLDOWN_TICKS: Int = 6

    // ---- 除雪バンパー接触（野盗・子分向け） ----
    const val BUMPER_MIN_SPEED: Double = 0.24
    const val BUMPER_DAMAGE: Double = 5.0
    const val BUMPER_HIT_COOLDOWN_TICKS: Long = 30L
    const val BUMPER_REACH_FORWARD: Double = 1.35
    const val BUMPER_HIT_RADIUS: Double = 1.35

    // ---- 防寒・荷台インベントリ・車庫 ----
    const val CABIN_WARMTH_BONUS_C: Double = 9.0
    const val CARGO_INVENTORY_SIZE: Int = 27
    const val MOUNT_GRACE_TICKS: Int = 12
    const val GARAGE_TECH_REQUIRED_LEVEL: Int = 2
    val GARAGE_SUMMON_COST: Map<ItemId, Int> = mapOf(
        ItemId.FIREWOOD to 3,
        ItemId.SCRAP to 5
    )
}

/**
 * 軽トラの座席種別（運転席＋助手席の二人乗り）。
 */
enum class VehicleSeat {
    DRIVER,
    PASSENGER
}

/**
 * 搭乗試行時の座席割当結果。
 */
sealed interface SeatAssignmentResult {
    data class Assigned(val seat: VehicleSeat) : SeatAssignmentResult
    data class AlreadySeated(val seat: VehicleSeat) : SeatAssignmentResult
    data object Full : SeatAssignmentResult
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
 * 荷台インベントリの抽象化（JUnit 5 単体テストで Paper ItemStack の静的初期化を回避するため）。
 */
interface VehicleCargoStorage {
    val size: Int
    fun usedSlots(): Int
    fun totalItemCount(): Int
    fun closeViewersAndClear()
}

class BukkitVehicleCargoStorage(val inventory: Inventory) : VehicleCargoStorage {
    override val size: Int get() = inventory.size

    override fun usedSlots(): Int =
        inventory.contents.count { it != null && !it.type.isAir && it.amount > 0 }

    override fun totalItemCount(): Int =
        inventory.contents.sumOf { if (it != null && !it.type.isAir && it.amount > 0) it.amount else 0 }

    override fun closeViewersAndClear() {
        inventory.viewers.toList().forEach { it.closeInventory() }
        inventory.clear()
    }
}

/**
 * 軽トラ専用荷台インベントリのホルダー。
 * ユーザー明示仕様として標準インベントリ（チェスト同等）で自由に出し入れする。
 */
class VehicleCargoHolder(val vehicleId: String) : InventoryHolder {
    var backingInventory: Inventory? = null
        private set

    fun attach(inventory: Inventory) {
        backingInventory = inventory
    }

    override fun getInventory(): Inventory =
        checkNotNull(backingInventory) { "荷台インベントリが未初期化です: $vehicleId" }
}

/**
 * メモリ上で管理する雪上軽トラの状態データ。
 * 4ワールド切替時もこの状態と荷台インベントリの中身をそのまま保持し、新ワールドの同一座標へ再生成する。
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
    var passengerId: UUID? = null,
    var mountGraceTicks: Int = 0,
    var passengerMountGraceTicks: Int = 0,
    var plowSoundCooldownTicks: Int = 0,
    var collisionSoundCooldownTicks: Int = 0,
    var wheelSpinRad: Float = 0f,
    var cargoInventory: Inventory? = null,
    var cargoStorage: VehicleCargoStorage? = null,
    val bumperCooldowns: MutableMap<UUID, Long> = mutableMapOf()
) {
    fun seatOf(playerId: UUID): VehicleSeat? = when (playerId) {
        driverId -> VehicleSeat.DRIVER
        passengerId -> VehicleSeat.PASSENGER
        else -> null
    }

    fun occupantCount(): Int =
        (if (driverId != null) 1 else 0) + (if (passengerId != null) 1 else 0)

    fun hasOccupants(): Boolean = occupantCount() > 0

    fun cargoUsedSlots(): Int {
        cargoStorage?.let { return it.usedSlots() }
        val inv = cargoInventory ?: return 0
        return inv.contents.count { it != null && !it.type.isAir && it.amount > 0 }
    }

    fun totalCargoItemCount(): Int {
        cargoStorage?.let { return it.totalItemCount() }
        val inv = cargoInventory ?: return 0
        return inv.contents.sumOf { if (it != null && !it.type.isAir && it.amount > 0) it.amount else 0 }
    }

    fun hasCargo(): Boolean = cargoUsedSlots() > 0

    fun clearCargo() {
        val storage = cargoStorage
        if (storage != null) {
            storage.closeViewersAndClear()
            return
        }
        val inv = cargoInventory ?: return
        inv.viewers.toList().forEach { it.closeInventory() }
        inv.clear()
    }

    /**
     * HUD / 頭上プレート表示用の km/h 換算（軽トラ体感寄りのスケールで表示）。
     */
    fun speedKmh(): Int = (abs(speed) * 75.0).roundToInt()

    fun renderDirtyKey(): String =
        "${occupantCount()}|${speedKmh()}|${cargoUsedSlots()}|${totalCargoItemCount()}"
}

/**
 * 二人乗り座席割当・降車の純粋ロジック（JUnit 5 単体テスト対象）。
 */
object VehicleSeatLogic {

    fun assignSeat(driverId: UUID?, passengerId: UUID?, candidateId: UUID): SeatAssignmentResult = when {
        driverId == candidateId -> SeatAssignmentResult.AlreadySeated(VehicleSeat.DRIVER)
        passengerId == candidateId -> SeatAssignmentResult.AlreadySeated(VehicleSeat.PASSENGER)
        driverId == null -> SeatAssignmentResult.Assigned(VehicleSeat.DRIVER)
        passengerId == null -> SeatAssignmentResult.Assigned(VehicleSeat.PASSENGER)
        else -> SeatAssignmentResult.Full
    }

    fun mount(state: VehicleState, playerId: UUID): SeatAssignmentResult {
        val result = assignSeat(state.driverId, state.passengerId, playerId)
        if (result is SeatAssignmentResult.Assigned) {
            when (result.seat) {
                VehicleSeat.DRIVER -> {
                    state.driverId = playerId
                    state.mountGraceTicks = VehicleBalance.MOUNT_GRACE_TICKS
                }
                VehicleSeat.PASSENGER -> {
                    state.passengerId = playerId
                    state.passengerMountGraceTicks = VehicleBalance.MOUNT_GRACE_TICKS
                }
            }
        }
        return result
    }

    fun dismount(state: VehicleState, playerId: UUID): VehicleSeat? = when (playerId) {
        state.driverId -> {
            state.driverId = null
            state.speed = 0.0
            state.mountGraceTicks = 0
            VehicleSeat.DRIVER
        }
        state.passengerId -> {
            state.passengerId = null
            state.passengerMountGraceTicks = 0
            VehicleSeat.PASSENGER
        }
        else -> null
    }
}

/**
 * 薄い雪（Material.SNOW）のみの除雪走行ロジック（JUnit 5 単体テスト対象）。
 */
object SnowPlowLogic {
    private val forwardOffsets = listOf(0.55, 1.10, 1.65)
    private val lateralOffsets = listOf(-0.80, 0.0, 0.80)

    /** Material.SNOW（雪の層・薄い雪）のみ true。SNOW_BLOCK 等は絶対に壊さない。 */
    fun isPlowable(material: Material): Boolean = material == Material.SNOW

    fun computeScanPositions(x: Double, y: Double, z: Double, yaw: Float): Set<BlockPos> {
        val (fx, fz) = VehiclePhysicsLogic.forwardVectorXZ(yaw)
        val rx = -fz
        val rz = fx
        val baseY = floor(y).toInt()
        val positions = linkedSetOf<BlockPos>()
        for (fwd in forwardOffsets) {
            for (lat in lateralOffsets) {
                val bx = floor(x + fx * fwd + rx * lat).toInt()
                val bz = floor(z + fz * fwd + rz * lat).toInt()
                positions.add(BlockPos(bx, baseY, bz))
                positions.add(BlockPos(bx, baseY + 1, bz))
            }
        }
        return positions
    }

    fun tryPlowBlock(block: Block, rollback: WorldBlockRollbackService): Boolean {
        if (!isPlowable(block.type)) return false
        rollback.recordBeforeChange(block)
        block.setType(Material.AIR, false)
        return true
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
        if (enemyType == null) return false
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
