package jp.contest.winter.core

import jp.contest.winter.api.PdcKeys
import org.bukkit.GameMode
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryAction
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.player.PlayerDropItemEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerRespawnEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.block.Action
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.CraftingInventory
import org.bukkit.inventory.Inventory
import org.bukkit.inventory.InventoryView
import org.bukkit.inventory.PlayerInventory
import java.util.UUID
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.java.JavaPlugin
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.mockito.Mockito.*
import org.mockito.Mockito.`when` as whenever

class RuleBookServiceTest {
    private fun book(tag: Byte?): ItemStack {
        val item = mock(ItemStack::class.java, RETURNS_DEEP_STUBS)
        whenever(item.type).thenReturn(Material.BOOK)
        whenever(item.persistentDataContainer.get(PdcKeys.RULE_BOOK, PersistentDataType.BYTE)).thenReturn(tag)
        return item
    }

    @Test fun onlyDedicatedByteOne() {
        assertFalse(RuleBookService.isRuleBook(null))
        assertFalse(RuleBookService.isRuleBook(book(null)))
        assertFalse(RuleBookService.isRuleBook(book(2)))
        assertTrue(RuleBookService.isRuleBook(book(1)))
    }

    @Test fun dropAndDeathPreserveOtherBooks() {
        val service = RuleBookService(mock(JavaPlugin::class.java)) {}
        val guide = book(1)
        val ordinary = book(null)
        val drop = mock(PlayerDropItemEvent::class.java, RETURNS_DEEP_STUBS)
        whenever(drop.itemDrop.itemStack).thenReturn(guide)
        service.drop(drop)
        verify(drop).isCancelled = true
        val death = mock(PlayerDeathEvent::class.java)
        val drops = mutableListOf(guide, ordinary, guide)
        whenever(death.drops).thenReturn(drops)
        service.death(death)
        assertEquals(listOf(ordinary), drops)
    }

    @Test fun rightClickCancelsAirBlockAndStationInteraction() {
        val player = mock(Player::class.java, RETURNS_DEEP_STUBS)
        val guide = book(1)
        val viewers = mutableListOf<Player>()
        val service = RuleBookService(mock(JavaPlugin::class.java)) { viewers.add(it) }
        for (action in listOf(Action.RIGHT_CLICK_AIR, Action.RIGHT_CLICK_BLOCK)) {
            val event = mock(PlayerInteractEvent::class.java)
            whenever(event.player).thenReturn(player)
            whenever(event.action).thenReturn(action)
            whenever(event.item).thenReturn(guide)
            service.use(event)
            verify(event).isCancelled = true
        }
        val station = mock(PlayerInteractEntityEvent::class.java)
        whenever(station.player).thenReturn(player)
        whenever(station.hand).thenReturn(EquipmentSlot.HAND)
        whenever(player.inventory.getItem(EquipmentSlot.HAND)).thenReturn(guide)
        service.entity(station)
        verify(station).isCancelled = true
        assertEquals(listOf(player, player, player), viewers)
    }

    @Test fun storageShiftNumberAndDrag() {
        val service = RuleBookService(mock(JavaPlugin::class.java)) {}
        val guide = book(1)
        val player = mock(Player::class.java, RETURNS_DEEP_STUBS)
        whenever(player.inventory.getItem(8)).thenReturn(guide)
        val external = mock(Inventory::class.java)
        val personalCrafting = mock(CraftingInventory::class.java)
        whenever(personalCrafting.matrix).thenReturn(arrayOfNulls(4))
        fun click(
            action: InventoryAction,
            target: Inventory?,
            blocked: Boolean,
            type: ClickType = ClickType.LEFT,
            current: ItemStack? = guide,
            cursor: ItemStack? = null,
            top: Inventory = external
        ) {
            val event = mock(InventoryClickEvent::class.java)
            val view = mock(InventoryView::class.java)
            whenever(event.whoClicked).thenReturn(player)
            whenever(event.click).thenReturn(type)
            whenever(event.action).thenReturn(action)
            whenever(event.clickedInventory).thenReturn(target)
            whenever(event.view).thenReturn(view)
            whenever(view.topInventory).thenReturn(top)
            whenever(event.hotbarButton).thenReturn(8)
            whenever(event.currentItem).thenReturn(current)
            whenever(event.cursor).thenReturn(cursor)
            service.click(event)
            verify(event, times(if (blocked) 1 else 0)).isCancelled = true
        }
        val own = player.inventory
        click(InventoryAction.PICKUP_ALL, own, blocked = false)
        click(InventoryAction.PLACE_ONE, own, blocked = false, type = ClickType.RIGHT, current = null, cursor = guide)
        click(InventoryAction.SWAP_WITH_CURSOR, own, blocked = false, cursor = guide)
        click(InventoryAction.HOTBAR_SWAP, own, blocked = false, type = ClickType.NUMBER_KEY, current = null)
        click(InventoryAction.HOTBAR_SWAP, external, blocked = true, type = ClickType.NUMBER_KEY, current = null)
        click(InventoryAction.PLACE_ALL, external, blocked = true, current = null, cursor = guide)
        click(InventoryAction.PLACE_ALL, personalCrafting, blocked = true, current = null, cursor = guide, top = personalCrafting)
        click(InventoryAction.MOVE_TO_OTHER_INVENTORY, own, blocked = true, type = ClickType.SHIFT_LEFT)
        click(InventoryAction.MOVE_TO_OTHER_INVENTORY, own, blocked = false, type = ClickType.SHIFT_LEFT, top = personalCrafting)
        click(InventoryAction.DROP_ALL_CURSOR, null, blocked = true, current = null, cursor = guide)
        click(InventoryAction.DROP_ONE_SLOT, own, blocked = true, type = ClickType.DROP)
        click(InventoryAction.PLACE_ALL_INTO_BUNDLE, own, blocked = true, current = null, cursor = guide)

        for (slots in listOf(setOf(30), setOf(30, 1))) {
            val drag = mock(InventoryDragEvent::class.java, RETURNS_DEEP_STUBS)
            whenever(drag.whoClicked).thenReturn(player)
            whenever(drag.oldCursor).thenReturn(guide)
            whenever(drag.rawSlots).thenReturn(slots)
            whenever(drag.view.getInventory(30)).thenReturn(own)
            whenever(drag.view.getInventory(1)).thenReturn(external)
            service.drag(drag)
            verify(drag, times(if (1 in slots) 1 else 0)).isCancelled = true
        }
    }

    @Test fun lobbyStartJoinRespawnAndReturn() {
        val plugin = mock(JavaPlugin::class.java, RETURNS_DEEP_STUBS)
        val guide = book(1)
        whenever(guide.amount).thenReturn(1)
        val other = book(null)
        val slots = arrayOfNulls<ItemStack>(41)
        val player = mock(Player::class.java)
        val inv = mock(PlayerInventory::class.java)
        whenever(player.uniqueId).thenReturn(UUID.randomUUID())
        whenever(player.inventory).thenReturn(inv)
        whenever(player.isOnline).thenReturn(true)
        whenever(inv.contents).thenReturn(slots)
        whenever(inv.firstEmpty()).thenAnswer { slots.take(36).indexOf(null) }
        whenever(inv.getItem(anyInt())).thenAnswer { slots[it.getArgument<Int>(0)] }
        doAnswer {
            slots[it.getArgument<Int>(0)] = it.getArgument(1)
            null
        }.`when`(inv).setItem(anyInt(), nullable(ItemStack::class.java))
        var distribution = true
        val service = RuleBookService(plugin, { guide }, { distribution }) {}
        val join = mock(PlayerJoinEvent::class.java)
        whenever(join.player).thenReturn(player)
        val respawn = mock(PlayerRespawnEvent::class.java)
        whenever(respawn.player).thenReturn(player)
        val scheduler = plugin.server.scheduler
        doAnswer {
            it.getArgument<Runnable>(1).run()
            null
        }.`when`(scheduler).runTask(eq(plugin), any(Runnable::class.java))

        for (mode in listOf(GameMode.SURVIVAL, GameMode.ADVENTURE)) {
            whenever(player.gameMode).thenReturn(mode)
            slots.fill(null)
            service.join(join)
            assertSame(guide, slots[0])
            for (phase in listOf("初期装備", "師走合流", "正月合流", "帰還")) {
                slots.fill(null)
                slots[8] = other
                service.ensure(player)
                assertSame(other, slots[8], phase)
                assertSame(guide, slots[0], phase)
                slots[4] = guide
                slots[40] = guide
                service.ensure(player)
                assertSame(guide, slots[0], phase)
                assertEquals(1, slots.count { it === guide }, phase)
            }
            slots.fill(null)
            service.respawn(respawn)
            assertSame(guide, slots[0])
            slots.fill(other)
            service.ensure(player)
            assertTrue(slots.all { it === other })
        }

        slots.fill(null)
        distribution = false
        service.join(join)
        service.respawn(respawn)
        service.ensure(player)
        assertTrue(slots.all { it == null })
        distribution = true
        slots[40] = guide
        service.ensure(player)
        assertSame(guide, slots[40])
        assertEquals(1, slots.count { it === guide })

        slots.fill(null)
        whenever(player.itemOnCursor).thenReturn(guide)
        service.ensure(player)
        assertTrue(slots.all { it == null })
        val close = mock(InventoryCloseEvent::class.java, RETURNS_DEEP_STUBS)
        whenever(close.player).thenReturn(player)
        whenever(close.view.cursor).thenReturn(guide)
        val view = close.view
        service.close(close)
        verify(view).setCursor(null)
        assertSame(guide, slots[0])
        whenever(player.itemOnCursor).thenReturn(null)

        for (mode in listOf(GameMode.CREATIVE, GameMode.SPECTATOR)) {
            whenever(player.gameMode).thenReturn(mode)
            slots.fill(null)
            service.join(join)
            assertTrue(slots.all { it == null })
            slots[2] = guide
            slots[8] = guide
            service.ensure(player)
            service.respawn(respawn)
            assertEquals(2, slots.count { it === guide })
        }
    }
}
