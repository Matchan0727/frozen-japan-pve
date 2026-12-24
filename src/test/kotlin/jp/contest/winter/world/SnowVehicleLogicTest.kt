package jp.contest.winter.world

import jp.contest.winter.api.EnemyType
import jp.contest.winter.api.ItemId
import org.bukkit.Material
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

class SnowVehicleLogicTest {

    @Test
    fun `forward acceleration clamps to max speed and coasts smoothly to zero`() {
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
    fun `vertical step evaluation climbs snow and curbs up to 1 block and blocks fences or walls`() {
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
    fun `bumper hit requires speed, targets bandit and minion only, and obeys cooldown`() {
        val banditId = UUID.randomUUID()
        val minionId = UUID.randomUUID()
        val oniId = UUID.randomUUID()
        val cooldowns = mutableMapOf<UUID, Long>()

        assertFalse(VehiclePhysicsLogic.canTriggerBumperHit(0.10, EnemyType.BANDIT, banditId, cooldowns))
        assertTrue(VehiclePhysicsLogic.canTriggerBumperHit(0.30, EnemyType.BANDIT, banditId, cooldowns))
        assertTrue(VehiclePhysicsLogic.canTriggerBumperHit(0.30, EnemyType.ONI_MINION, minionId, cooldowns))
        assertFalse(VehiclePhysicsLogic.canTriggerBumperHit(0.50, EnemyType.SNOW_ONI, oniId, cooldowns))

        cooldowns[banditId] = 10L
        assertFalse(VehiclePhysicsLogic.canTriggerBumperHit(0.40, EnemyType.BANDIT, banditId, cooldowns))
        VehiclePhysicsLogic.tickCooldowns(cooldowns, 6L)
        assertFalse(VehiclePhysicsLogic.canTriggerBumperHit(0.40, EnemyType.BANDIT, banditId, cooldowns))
        VehiclePhysicsLogic.tickCooldowns(cooldowns, 4L)
        assertTrue(VehiclePhysicsLogic.canTriggerBumperHit(0.40, EnemyType.BANDIT, banditId, cooldowns))
    }

    @Test
    fun `cargo loading enforces capacity cap and returns exact leftovers`() {
        val cargo = linkedMapOf<CargoEntryKey, Int>()
        val firewood = CargoEntryKey.custom(ItemId.FIREWOOD)
        val scrap = CargoEntryKey.custom(ItemId.SCRAP)
        val veggie = CargoEntryKey.custom(ItemId.SNOW_VEGETABLE)

        val result = VehicleCargoLogic.loadIntoCargo(
            cargo = cargo,
            offered = listOf(firewood to 100, scrap to 80, veggie to 30),
            maxCapacity = 192
        )
        assertEquals(192, result.loadedCount)
        assertEquals(100, cargo[firewood])
        assertEquals(80, cargo[scrap])
        assertEquals(12, cargo[veggie])
        assertEquals(listOf(veggie to 18), result.remainingOffers)
    }

    @Test
    fun `cargo withdrawal supports full and partial withdraw`() {
        val cargo = linkedMapOf(
            CargoEntryKey.custom(ItemId.FIREWOOD) to 10,
            CargoEntryKey.custom(ItemId.SCRAP) to 6
        )

        val partial = VehicleCargoLogic.withdrawFromCargo(cargo, maxItemsToWithdraw = 12)
        assertEquals(10, partial[CargoEntryKey.custom(ItemId.FIREWOOD)])
        assertEquals(2, partial[CargoEntryKey.custom(ItemId.SCRAP)])
        assertEquals(4, cargo[CargoEntryKey.custom(ItemId.SCRAP)])

        val rest = VehicleCargoLogic.withdrawFromCargo(cargo)
        assertEquals(4, rest[CargoEntryKey.custom(ItemId.SCRAP)])
        assertTrue(cargo.isEmpty())
    }

    @Test
    fun `cargo direct repair deposit converts repair items and keeps non-repair items`() {
        val firewood = CargoEntryKey.custom(ItemId.FIREWOOD)
        val kit = CargoEntryKey.custom(ItemId.REPAIR_KIT)
        val oakLog = CargoEntryKey.vanilla(Material.OAK_LOG)
        val veggie = CargoEntryKey.custom(ItemId.SNOW_VEGETABLE)
        val mochi = CargoEntryKey.custom(ItemId.FRESH_MOCHI)

        val cargo = linkedMapOf(
            firewood to 3, // 6pt
            kit to 1,      // 5pt
            oakLog to 2,   // 4pt
            veggie to 4,   // keep
            mochi to 8     // keep
        )

        val deposit = VehicleCargoLogic.depositRepairMaterialsFromCargo(cargo)
        assertEquals(6, deposit.depositedItemCount)
        assertEquals(15, deposit.gainedRepairPoints)
        assertEquals(mapOf(veggie to 4, mochi to 8), cargo)

        assertTrue(VehicleCargoLogic.isParkedInBaseArea(0.0, true, 5.0, 5.0))
        assertFalse(VehicleCargoLogic.isParkedInBaseArea(0.20, true, 5.0, 5.0))
        assertFalse(VehicleCargoLogic.isParkedInBaseArea(0.0, false, 45.0, 40.0))
        assertTrue(VehicleCargoLogic.isParkedInBaseArea(0.0, null, 20.0, 30.0))
    }
}
