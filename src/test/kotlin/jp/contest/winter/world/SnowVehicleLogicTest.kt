package jp.contest.winter.world

import jp.contest.winter.api.BlockPos
import jp.contest.winter.api.EnemyType
import org.bukkit.Material
import org.bukkit.World
import org.bukkit.block.Block
import org.bukkit.block.BlockState
import org.bukkit.block.data.BlockData
import org.bukkit.entity.HumanEntity
import org.bukkit.inventory.Inventory
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.lang.reflect.Proxy
import java.nio.file.Path
import java.util.UUID

class SnowVehicleLogicTest {

    @TempDir
    lateinit var dir: Path

    @Test
    fun `forward acceleration clamps to raised max speed and coasts smoothly to zero`() {
        assertTrue(VehicleBalance.MAX_FORWARD_SPEED > 0.70)
        var speed = 0.0
        val gas = VehicleInputSnapshot(forward = true)
        repeat(40) {
            speed = VehiclePhysicsLogic.computeNextSpeed(speed, gas)
        }
        assertEquals(VehicleBalance.MAX_FORWARD_SPEED, speed, 1.0e-6)

        val coast = VehicleInputSnapshot()
        repeat(60) {
            speed = VehiclePhysicsLogic.computeNextSpeed(speed, coast)
        }
        assertEquals(0.0, speed, 1.0e-6)
    }

    @Test
    fun `reverse acceleration clamps to max reverse and jump brakes hard`() {
        var speed = 0.0
        val reverse = VehicleInputSnapshot(backward = true)
        repeat(25) {
            speed = VehiclePhysicsLogic.computeNextSpeed(speed, reverse)
        }
        assertEquals(VehicleBalance.MAX_REVERSE_SPEED, speed, 1.0e-6)

        val brake = VehicleInputSnapshot(jump = true)
        val afterOneTick = VehiclePhysicsLogic.computeNextSpeed(speed, brake)
        assertTrue(afterOneTick > speed)
        assertEquals(speed + VehicleBalance.BRAKE_DECEL, afterOneTick, 1.0e-6)

        repeat(10) {
            speed = VehiclePhysicsLogic.computeNextSpeed(speed, brake)
        }
        assertEquals(0.0, speed, 1.0e-6)
    }

    @Test
    fun `steering clamps turn rate, respects minecraft yaw sign, inverts in reverse, and wraps`() {
        val leftDelta = VehiclePhysicsLogic.computeYawDelta(
            currentSpeed = VehicleBalance.MAX_FORWARD_SPEED,
            input = VehicleInputSnapshot(left = true)
        )
        assertEquals(-VehicleBalance.MAX_TURN_DEG_PER_TICK, leftDelta, 1.0e-5f)

        val rightDelta = VehiclePhysicsLogic.computeYawDelta(
            currentSpeed = VehicleBalance.MAX_FORWARD_SPEED,
            input = VehicleInputSnapshot(right = true)
        )
        assertEquals(VehicleBalance.MAX_TURN_DEG_PER_TICK, rightDelta, 1.0e-5f)

        val reverseLeftDelta = VehiclePhysicsLogic.computeYawDelta(
            currentSpeed = -0.15,
            input = VehicleInputSnapshot(left = true)
        )
        assertTrue(reverseLeftDelta > 0f)

        val pivotDelta = VehiclePhysicsLogic.computeYawDelta(
            currentSpeed = 0.0,
            input = VehicleInputSnapshot(right = true)
        )
        assertEquals(VehicleBalance.PIVOT_TURN_DEG_PER_TICK, pivotDelta, 1.0e-5f)

        // Wrap-around check
        val wrapped = VehiclePhysicsLogic.applySteering(
            currentYaw = 178f,
            currentSpeed = VehicleBalance.MAX_FORWARD_SPEED,
            input = VehicleInputSnapshot(right = true)
        )
        assertTrue(wrapped in -180f..180f)
        assertEquals(-175.5f, wrapped, 1.0e-4f)
    }

    @Test
    fun `vertical step evaluation climbs snow and curbs up to max step height and blocks walls`() {
        assertEquals(
            StepOutcome.ClearAtCurrentY,
            VehiclePhysicsLogic.evaluateVerticalStep(65.0, null, headroomClear = true)
        )
        assertEquals(
            StepOutcome.Climb(65.5),
            VehiclePhysicsLogic.evaluateVerticalStep(65.0, 65.5, headroomClear = true)
        )
        assertEquals(
            StepOutcome.Climb(66.0),
            VehiclePhysicsLogic.evaluateVerticalStep(65.0, 66.0, headroomClear = true)
        )
        assertEquals(
            StepOutcome.Blocked,
            VehiclePhysicsLogic.evaluateVerticalStep(65.0, 66.5, headroomClear = true)
        )
        assertEquals(
            StepOutcome.Blocked,
            VehiclePhysicsLogic.evaluateVerticalStep(65.0, 67.0, headroomClear = true)
        )
        assertEquals(
            StepOutcome.Blocked,
            VehiclePhysicsLogic.evaluateVerticalStep(65.0, 65.5, headroomClear = false)
        )
    }

    @Test
    fun `bumper hit requires speed, targets enemies only, and obeys cooldown`() {
        val banditId = UUID.randomUUID()
        val minionId = UUID.randomUUID()
        val oniId = UUID.randomUUID()
        val cooldowns = mutableMapOf<UUID, Long>()

        assertFalse(VehiclePhysicsLogic.canTriggerBumperHit(0.10, EnemyType.BANDIT, banditId, cooldowns))
        assertTrue(VehiclePhysicsLogic.canTriggerBumperHit(0.30, EnemyType.BANDIT, banditId, cooldowns))
        assertTrue(VehiclePhysicsLogic.canTriggerBumperHit(0.30, EnemyType.ONI_MINION, minionId, cooldowns))
        assertTrue(VehiclePhysicsLogic.canTriggerBumperHit(0.50, EnemyType.SNOW_ONI, oniId, cooldowns))

        cooldowns[banditId] = 10L
        assertFalse(VehiclePhysicsLogic.canTriggerBumperHit(0.40, EnemyType.BANDIT, banditId, cooldowns))
        VehiclePhysicsLogic.tickCooldowns(cooldowns, 6L)
        assertFalse(VehiclePhysicsLogic.canTriggerBumperHit(0.40, EnemyType.BANDIT, banditId, cooldowns))
        VehiclePhysicsLogic.tickCooldowns(cooldowns, 4L)
        assertTrue(VehiclePhysicsLogic.canTriggerBumperHit(0.40, EnemyType.BANDIT, banditId, cooldowns))
    }

    @Test
    fun `two seater seat assignment assigns driver, passenger, rejects third, and handles dismount`() {
        val state = VehicleState("v1", 0.0, 64.0, 0.0, 0f, "world_shiwasu")
        val p1 = UUID.randomUUID()
        val p2 = UUID.randomUUID()
        val p3 = UUID.randomUUID()

        assertEquals(SeatAssignmentResult.Assigned(VehicleSeat.DRIVER), VehicleSeatLogic.mount(state, p1))
        assertEquals(SeatAssignmentResult.AlreadySeated(VehicleSeat.DRIVER), VehicleSeatLogic.mount(state, p1))
        assertEquals(SeatAssignmentResult.Assigned(VehicleSeat.PASSENGER), VehicleSeatLogic.mount(state, p2))
        assertEquals(SeatAssignmentResult.AlreadySeated(VehicleSeat.PASSENGER), VehicleSeatLogic.mount(state, p2))
        assertEquals(SeatAssignmentResult.Full, VehicleSeatLogic.mount(state, p3))
        assertEquals(2, state.occupantCount())

        // 運転手降車時は速度が0になり、助手席は維持されたまま3人目が運転席へ再搭乗可能
        state.speed = 0.60
        assertEquals(VehicleSeat.DRIVER, VehicleSeatLogic.dismount(state, p1))
        assertNull(state.driverId)
        assertEquals(p2, state.passengerId)
        assertEquals(0.0, state.speed, 1.0e-6)
        assertEquals(SeatAssignmentResult.Assigned(VehicleSeat.DRIVER), VehicleSeatLogic.mount(state, p3))
        assertEquals(p3, state.driverId)
        assertEquals(p2, state.passengerId)

        // 助手席降車時は運転席と速度が維持される
        state.speed = 0.55
        assertEquals(VehicleSeat.PASSENGER, VehicleSeatLogic.dismount(state, p2))
        assertNull(state.passengerId)
        assertEquals(p3, state.driverId)
        assertEquals(0.55, state.speed, 1.0e-6)
    }

    @Test
    fun `snow plow clears only Material SNOW and records before change in rollback service`() {
        assertTrue(SnowPlowLogic.isPlowable(Material.SNOW))
        assertFalse(SnowPlowLogic.isPlowable(Material.SNOW_BLOCK))
        assertFalse(SnowPlowLogic.isPlowable(Material.PACKED_ICE))
        assertFalse(SnowPlowLogic.isPlowable(Material.ICE))
        assertFalse(SnowPlowLogic.isPlowable(Material.POWDER_SNOW))
        assertFalse(SnowPlowLogic.isPlowable(Material.STONE))
        assertFalse(SnowPlowLogic.isPlowable(Material.AIR))

        val worldId = UUID.randomUUID()
        val stored = mutableMapOf<WorldBlock, String>()
        val storage = object : BlockStorage {
            override fun heights(id: UUID) = if (id == worldId) -64 until 320 else null
            override fun restore(key: WorldBlock, snapshot: BlockSnapshot) {
                stored[key] = snapshot.data
            }
        }
        val rollback = WorldBlockRollbackService(BlockRollbackJournal(dir.resolve("plow.wal")), storage)
        rollback.awaitRecovery()
        rollback.include(worldId)

        val snowBlock = fakeBlock(worldId, BlockPos(1, 65, 2), Material.SNOW, "minecraft:snow[layers=2]", stored)
        val solidSnow = fakeBlock(worldId, BlockPos(2, 65, 2), Material.SNOW_BLOCK, "minecraft:snow_block", stored)
        val packedIce = fakeBlock(worldId, BlockPos(3, 65, 2), Material.PACKED_ICE, "minecraft:packed_ice", stored)

        assertTrue(SnowPlowLogic.tryPlowBlock(snowBlock, rollback))
        assertEquals(Material.AIR, snowBlock.type)
        assertTrue(stored.isEmpty())

        assertFalse(SnowPlowLogic.tryPlowBlock(solidSnow, rollback))
        assertEquals(Material.SNOW_BLOCK, solidSnow.type)

        assertFalse(SnowPlowLogic.tryPlowBlock(packedIce, rollback))
        assertEquals(Material.PACKED_ICE, packedIce.type)

        rollback.finishAndRecover()
        rollback.shutdown()
        assertEquals(1, stored.size)
        assertEquals("minecraft:snow[layers=2]", stored[WorldBlock(worldId, BlockPos(1, 65, 2))])
        assertFalse(WorldBlock(worldId, BlockPos(2, 65, 2)) in stored)
        assertFalse(WorldBlock(worldId, BlockPos(3, 65, 2)) in stored)
    }

    @Test
    fun `cargo inventory keeps items across world change and clears viewers on session end`() {
        var viewerClosed = false
        var clearedInv = false
        val viewer = Proxy.newProxyInstance(
            HumanEntity::class.java.classLoader,
            arrayOf(HumanEntity::class.java)
        ) { _, method, _ ->
            when (method.name) {
                "closeInventory" -> {
                    viewerClosed = true
                    null
                }
                else -> defaultValue(method.returnType)
            }
        } as HumanEntity

        val fakeInv = Proxy.newProxyInstance(
            Inventory::class.java.classLoader,
            arrayOf(Inventory::class.java)
        ) { proxy, method, args ->
            when (method.name) {
                "equals" -> proxy === args?.get(0)
                "hashCode" -> System.identityHashCode(proxy)
                "getSize" -> VehicleBalance.CARGO_INVENTORY_SIZE
                "getViewers" -> listOf(viewer)
                "clear" -> {
                    clearedInv = true
                    null
                }
                else -> defaultValue(method.returnType)
            }
        } as Inventory

        val holder = VehicleCargoHolder("v_cargo")
        holder.attach(fakeInv)
        assertEquals(fakeInv, holder.inventory)

        val slots = arrayOfNulls<Pair<Material, Int>>(VehicleBalance.CARGO_INVENTORY_SIZE)
        val storage = object : VehicleCargoStorage {
            override val size: Int get() = slots.size
            override fun usedSlots(): Int = slots.count { it != null && it.first != Material.AIR && it.second > 0 }
            override fun totalItemCount(): Int = slots.sumOf { if (it != null && it.first != Material.AIR && it.second > 0) it.second else 0 }
            override fun closeViewersAndClear() {
                viewerClosed = true
                slots.fill(null)
                fakeInv.clear()
            }
        }

        val state = VehicleState(
            vehicleId = "v_cargo",
            x = 0.0,
            y = 64.0,
            z = 0.0,
            yaw = 0f,
            worldName = "world_shiwasu",
            cargoInventory = fakeInv,
            cargoStorage = storage
        )
        assertFalse(state.hasCargo())

        slots[0] = Material.OAK_LOG to 12
        slots[5] = Material.CARROT to 4
        assertTrue(state.hasCargo())
        assertEquals(2, state.cargoUsedSlots())
        assertEquals(16, state.totalCargoItemCount())

        // 4ワールド切替時も中身を保持
        state.worldName = "world_shogatsu"
        assertEquals(2, state.cargoUsedSlots())
        assertEquals(16, state.totalCargoItemCount())

        // 取り出し操作の反映
        slots[5] = null
        assertEquals(1, state.cargoUsedSlots())
        assertEquals(12, state.totalCargoItemCount())

        // セッション終了時のクリアで閲覧者を閉じて全スロットを空にする
        state.clearCargo()
        assertTrue(viewerClosed)
        assertTrue(clearedInv)
        assertFalse(state.hasCargo())
        assertEquals(0, state.cargoUsedSlots())
        assertEquals(0, state.totalCargoItemCount())
    }

    private fun fakeBlock(
        worldId: UUID,
        pos: BlockPos,
        initialMaterial: Material,
        initialDataString: String,
        stored: MutableMap<WorldBlock, String>
    ): Block {
        var currentMaterial = initialMaterial
        var currentDataString = initialDataString
        val world = Proxy.newProxyInstance(
            World::class.java.classLoader,
            arrayOf(World::class.java)
        ) { _, method, _ ->
            when (method.name) {
                "getUID" -> worldId
                "getMinHeight" -> -64
                "getMaxHeight" -> 320
                else -> defaultValue(method.returnType)
            }
        } as World

        fun blockData() = Proxy.newProxyInstance(
            BlockData::class.java.classLoader,
            arrayOf(BlockData::class.java)
        ) { _, method, _ ->
            when (method.name) {
                "getAsString" -> currentDataString
                "getMaterial" -> currentMaterial
                else -> defaultValue(method.returnType)
            }
        } as BlockData

        val blockState = Proxy.newProxyInstance(
            BlockState::class.java.classLoader,
            arrayOf(BlockState::class.java)
        ) { _, method, _ ->
            when (method.name) {
                "getBlockData" -> blockData()
                "getType" -> currentMaterial
                "getWorld" -> world
                "getX" -> pos.x
                "getY" -> pos.y
                "getZ" -> pos.z
                else -> defaultValue(method.returnType)
            }
        } as BlockState

        return Proxy.newProxyInstance(
            Block::class.java.classLoader,
            arrayOf(Block::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getWorld" -> world
                "getX" -> pos.x
                "getY" -> pos.y
                "getZ" -> pos.z
                "getType" -> currentMaterial
                "getBlockData" -> blockData()
                "getState" -> blockState
                "setType" -> {
                    val mat = args[0] as Material
                    currentMaterial = mat
                    currentDataString = "minecraft:${mat.name.lowercase()}"
                    null
                }
                else -> defaultValue(method.returnType)
            }
        } as Block
    }

    private fun defaultValue(type: Class<*>): Any? = when (type) {
        Boolean::class.javaPrimitiveType -> false
        Int::class.javaPrimitiveType -> 0
        Long::class.javaPrimitiveType -> 0L
        Double::class.javaPrimitiveType -> 0.0
        Float::class.javaPrimitiveType -> 0f
        else -> null
    }
}
