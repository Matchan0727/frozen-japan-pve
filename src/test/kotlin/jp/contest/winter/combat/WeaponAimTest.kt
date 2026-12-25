package jp.contest.winter.combat

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WeaponAimTest {
    @Test
    fun `menu only stations let the weapon fire`() {
        assertTrue(WeaponAim.yieldsToWeapon("HEARTH"))
        assertTrue(WeaponAim.yieldsToWeapon("GATE_THERMOMETER"))
    }

    @Test
    fun `rescue and other operable targets keep priority`() {
        assertFalse(WeaponAim.yieldsToWeapon(null))
        assertFalse(WeaponAim.yieldsToWeapon("NABE"))
    }
}
