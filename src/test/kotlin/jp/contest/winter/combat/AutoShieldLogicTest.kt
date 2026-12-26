package jp.contest.winter.combat

import jp.contest.winter.api.ItemId
import org.bukkit.GameMode
import org.bukkit.Material
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AutoShieldLogicTest {

    private companion object {
        const val AUTO = "AUTO_SHIELD"
        const val POTATO = "POTATO"
        const val FILLER = "FILLER"
    }

    @Test
    fun `近接武器のみを自動オフハンド盾の対象とする`() {
        assertTrue(AutoShieldLogic.isMeleeWeapon(ItemId.STARTER_WINTER_BLADE, Material.STONE_SWORD))
        assertTrue(AutoShieldLogic.isMeleeWeapon(null, Material.IRON_SWORD))
        assertTrue(AutoShieldLogic.isMeleeWeapon(null, Material.MACE))

        assertFalse(AutoShieldLogic.isMeleeWeapon(ItemId.MOCHI_LAUNCHER, Material.WARPED_FUNGUS_ON_A_STICK))
        assertFalse(AutoShieldLogic.isMeleeWeapon(ItemId.BEAN_MACHINE_GUN, Material.CARROT_ON_A_STICK))
        assertFalse(AutoShieldLogic.isMeleeWeapon(null, Material.STONE_PICKAXE, isStarterTool = true))
        assertFalse(AutoShieldLogic.isMeleeWeapon(null, Material.STONE_AXE))
        assertFalse(AutoShieldLogic.isMeleeWeapon(null, Material.STONE_SHOVEL))
        assertFalse(AutoShieldLogic.isMeleeWeapon(ItemId.ROASTED_SWEET_POTATO, Material.BAKED_POTATO))
        assertFalse(AutoShieldLogic.isMeleeWeapon(ItemId.FIREWOOD, Material.OAK_LOG))
        assertFalse(AutoShieldLogic.isMeleeWeapon(null, Material.AIR))
        assertFalse(AutoShieldLogic.isMeleeWeapon(null, null))
    }

    @Test
    fun `近接武器へ切替時に自動盾を装備し元オフハンドアイテムを退避する`() {
        val snapshot = AutoShieldSlotSnapshot<String>(offhand = POTATO)

        AutoShieldLogic.simulateSync(
            snapshot = snapshot,
            gameMode = GameMode.SURVIVAL,
            isDead = false,
            mainHandIsMelee = true,
            autoShieldToken = AUTO,
            isAutoShield = { it == AUTO }
        )

        assertEquals(AUTO, snapshot.offhand)
        assertEquals(POTATO, snapshot.mainSlots[0])
        assertTrue(snapshot.droppedItems.isEmpty())
    }

    @Test
    fun `インベントリ満杯時に元オフハンドアイテムを足元ドロップして盾を装備する`() {
        val snapshot = AutoShieldSlotSnapshot<String>(
            mainSlots = MutableList(36) { FILLER },
            offhand = POTATO
        )

        AutoShieldLogic.simulateSync(
            snapshot = snapshot,
            gameMode = GameMode.ADVENTURE,
            isDead = false,
            mainHandIsMelee = true,
            autoShieldToken = AUTO,
            isAutoShield = { it == AUTO }
        )

        assertEquals(AUTO, snapshot.offhand)
        assertEquals(listOf(POTATO), snapshot.droppedItems)
    }

    @Test
    fun `他アイテム切替やクリエイティブ時は全スロットから自動盾を消去する`() {
        val snapshot = AutoShieldSlotSnapshot<String>(
            mainSlots = MutableList(36) { if (it == 3) AUTO else null },
            armorSlots = MutableList(4) { if (it == 1) AUTO else null },
            offhand = AUTO,
            cursor = AUTO
        )

        AutoShieldLogic.simulateSync(
            snapshot = snapshot,
            gameMode = GameMode.SURVIVAL,
            isDead = false,
            mainHandIsMelee = false,
            autoShieldToken = AUTO,
            isAutoShield = { it == AUTO }
        )

        assertNull(snapshot.offhand)
        assertNull(snapshot.cursor)
        assertTrue(snapshot.mainSlots.all { it == null })
        assertTrue(snapshot.armorSlots.all { it == null })

        // クリエイティブ・スペクテイターでは近接武器を持っていても消去される
        for (mode in listOf(GameMode.CREATIVE, GameMode.SPECTATOR)) {
            val creativeSnap = AutoShieldSlotSnapshot<String>(offhand = AUTO, cursor = AUTO)
            AutoShieldLogic.simulateSync(
                snapshot = creativeSnap,
                gameMode = mode,
                isDead = false,
                mainHandIsMelee = true,
                autoShieldToken = AUTO,
                isAutoShield = { it == AUTO }
            )
            assertNull(creativeSnap.offhand)
            assertNull(creativeSnap.cursor)
        }
    }

    @Test
    fun `自動盾のドロップ・移動・Fキー入れ替えをすべてブロックする`() {
        assertTrue(AutoShieldLogic.shouldBlockDrop(droppedIsAutoShield = true))
        assertFalse(AutoShieldLogic.shouldBlockDrop(droppedIsAutoShield = false))

        assertTrue(AutoShieldLogic.shouldBlockSwapHands(mainIncomingIsAutoShield = false, offIncomingIsAutoShield = true))
        assertTrue(AutoShieldLogic.shouldBlockSwapHands(mainIncomingIsAutoShield = true, offIncomingIsAutoShield = false))
        assertFalse(AutoShieldLogic.shouldBlockSwapHands(mainIncomingIsAutoShield = false, offIncomingIsAutoShield = false))

        // 自動盾の移動・Fキークリック・近接武器所持中のオフハンド枠クリックをすべて拒否
        assertTrue(
            AutoShieldLogic.shouldBlockClick(
                currentIsAutoShield = true,
                cursorIsAutoShield = false,
                isSwapOffhandClick = false,
                offhandIsAutoShield = true,
                isPlayerOffhandSlot = false,
                holdsActiveMelee = true
            )
        )
        assertTrue(
            AutoShieldLogic.shouldBlockClick(
                currentIsAutoShield = false,
                cursorIsAutoShield = false,
                isSwapOffhandClick = true,
                offhandIsAutoShield = true,
                isPlayerOffhandSlot = false,
                holdsActiveMelee = true
            )
        )
        assertTrue(
            AutoShieldLogic.shouldBlockDrag(
                oldCursorIsAutoShield = false,
                anyNewItemIsAutoShield = false,
                touchesPlayerOffhandSlot = true,
                offhandIsAutoShield = true,
                holdsActiveMelee = true
            )
        )
        assertFalse(
            AutoShieldLogic.shouldBlockClick(
                currentIsAutoShield = false,
                cursorIsAutoShield = false,
                isSwapOffhandClick = false,
                offhandIsAutoShield = false,
                isPlayerOffhandSlot = false,
                holdsActiveMelee = false
            )
        )
    }
}
