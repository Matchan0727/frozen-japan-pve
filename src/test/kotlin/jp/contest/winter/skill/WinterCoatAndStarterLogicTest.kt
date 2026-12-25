package jp.contest.winter.skill

import jp.contest.winter.api.ItemId
import jp.contest.winter.temp.ColdItemValues
import jp.contest.winter.world.HearthWeaponGuard
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WinterCoatAndStarterLogicTest {

    @Test
    fun `full set armor resistance does not quadruple bonus`() {
        val t1Full = listOf(
            ItemId.WINTER_COAT_T1_HEAD,
            ItemId.WINTER_COAT_T1,
            ItemId.WINTER_COAT_T1_LEGS,
            ItemId.WINTER_COAT_T1_FEET
        )
        assertEquals(8.0, ColdItemValues.calculateEquippedArmorResistance(t1Full), 0.001)

        val t2Full = listOf(
            ItemId.WINTER_COAT_T2_HEAD,
            ItemId.WINTER_COAT_T2,
            ItemId.WINTER_COAT_T2_LEGS,
            ItemId.WINTER_COAT_T2_FEET
        )
        assertEquals(16.0, ColdItemValues.calculateEquippedArmorResistance(t2Full), 0.001)
    }

    @Test
    fun `partial unequip scales resistance cleanly and deduplicates slots`() {
        val t1Three = listOf(
            ItemId.WINTER_COAT_T1_HEAD,
            ItemId.WINTER_COAT_T1,
            ItemId.WINTER_COAT_T1_LEGS
        )
        assertEquals(6.0, ColdItemValues.calculateEquippedArmorResistance(t1Three), 0.001)

        val t2Two = listOf(
            ItemId.WINTER_COAT_T2_HEAD,
            ItemId.WINTER_COAT_T2
        )
        assertEquals(8.0, ColdItemValues.calculateEquippedArmorResistance(t2Two), 0.001)

        // 同一スロット重複は最大値のみ採用
        val duplicateChest = listOf(ItemId.WINTER_COAT_T1, ItemId.WINTER_COAT_T2)
        assertEquals(4.0, ColdItemValues.calculateEquippedArmorResistance(duplicateChest), 0.001)

        assertEquals(0.0, ColdItemValues.calculateEquippedArmorResistance(emptyList()), 0.001)
    }

    @Test
    fun `upgrading from T1 full set to T2 returns only main T1 chest and discards sub parts`() {
        val current = mapOf(
            ArmorSlotKind.HEAD to ItemId.WINTER_COAT_T1_HEAD,
            ArmorSlotKind.CHEST to ItemId.WINTER_COAT_T1,
            ArmorSlotKind.LEGS to ItemId.WINTER_COAT_T1_LEGS,
            ArmorSlotKind.FEET to ItemId.WINTER_COAT_T1_FEET
        )
        val plan = WinterCoatLogic.planFullEquip(targetTier = 2, currentArmor = current)
        assertFalse(plan.alreadyEquipped)
        assertEquals(setOf(ArmorSlotKind.CHEST), plan.slotsToReturn)
        assertEquals(
            setOf(ArmorSlotKind.HEAD, ArmorSlotKind.LEGS, ArmorSlotKind.FEET),
            plan.slotsToDiscardSubParts
        )
        assertEquals(ItemId.WINTER_COAT_T2_HEAD, plan.piecesToEquip[ArmorSlotKind.HEAD])
        assertEquals(ItemId.WINTER_COAT_T2, plan.piecesToEquip[ArmorSlotKind.CHEST])
        assertEquals(ItemId.WINTER_COAT_T2_LEGS, plan.piecesToEquip[ArmorSlotKind.LEGS])
        assertEquals(ItemId.WINTER_COAT_T2_FEET, plan.piecesToEquip[ArmorSlotKind.FEET])
    }

    @Test
    fun `already equipped same tier skips replacement and non-coat armor is returned`() {
        val alreadyT2 = mapOf(
            ArmorSlotKind.HEAD to ItemId.WINTER_COAT_T2_HEAD,
            ArmorSlotKind.CHEST to ItemId.WINTER_COAT_T2,
            ArmorSlotKind.LEGS to ItemId.WINTER_COAT_T2_LEGS,
            ArmorSlotKind.FEET to ItemId.WINTER_COAT_T2_FEET
        )
        assertTrue(WinterCoatLogic.planFullEquip(2, alreadyT2).alreadyEquipped)

        val mixedVanilla = mapOf<ArmorSlotKind, ItemId?>(
            ArmorSlotKind.HEAD to null,
            ArmorSlotKind.CHEST to ItemId.WINTER_COAT_T1,
            ArmorSlotKind.LEGS to null,
            ArmorSlotKind.FEET to null
        )
        val plan = WinterCoatLogic.planFullEquip(1, mixedVanilla)
        assertFalse(plan.alreadyEquipped)
        assertEquals(setOf(ArmorSlotKind.CHEST), plan.slotsToReturn)
    }

    @Test
    fun `starter blade and winter coats are ignored by hearth right click guard`() {
        assertTrue(HearthWeaponGuard.shouldIgnoreRightClick(ItemId.STARTER_WINTER_BLADE, ItemId.STARTER_WINTER_BLADE.baseMaterial))
        assertTrue(HearthWeaponGuard.shouldIgnoreRightClick(ItemId.WINTER_COAT_T1, ItemId.WINTER_COAT_T1.baseMaterial))
        assertTrue(HearthWeaponGuard.shouldIgnoreRightClick(ItemId.WINTER_COAT_T2, ItemId.WINTER_COAT_T2.baseMaterial))
    }
}
