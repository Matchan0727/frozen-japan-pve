package jp.contest.winter.core

import jp.contest.winter.api.PdcKeys
import org.bukkit.GameMode
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.player.PlayerDropItemEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerRespawnEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.block.Action
import org.bukkit.inventory.EquipmentSlot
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
        for (click in listOf(ClickType.SHIFT_LEFT, ClickType.NUMBER_KEY, ClickType.LEFT, ClickType.DROP)) {
            val event = mock(InventoryClickEvent::class.java)
            whenever(event.whoClicked).thenReturn(player)
            whenever(event.click).thenReturn(click)
            when (click) {
                ClickType.NUMBER_KEY -> whenever(event.hotbarButton).thenReturn(8)
                ClickType.LEFT -> whenever(event.cursor).thenReturn(guide)
                else -> whenever(event.currentItem).thenReturn(guide)
            }
            service.click(event)
            verify(event).isCancelled = true
        }
        val drag = mock(InventoryDragEvent::class.java)
        whenever(drag.oldCursor).thenReturn(guide)
        service.drag(drag)
        verify(drag).isCancelled = true
        assertFalse(RuleBookPolicy.blockClick(true, false, false, true))
        assertFalse(RuleBookPolicy.blockClick(false, false, false, false))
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
        val service = RuleBookService(plugin, { guide }) {}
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
            assertSame(guide, slots[8])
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
            assertSame(guide, slots[8])
            slots.fill(other)
            service.ensure(player)
            assertTrue(slots.all { it === other })
        }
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
