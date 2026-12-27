package jp.contest.winter.core

import io.papermc.paper.datacomponent.DataComponentTypes
import io.papermc.paper.datacomponent.item.ItemLore
import io.papermc.paper.event.player.PlayerInventorySlotChangeEvent
import jp.contest.winter.api.PdcKeys
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.format.TextDecoration
import org.bukkit.GameMode
import org.bukkit.Material
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryAction
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryCloseEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.player.*
import org.bukkit.inventory.CraftingInventory
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.java.JavaPlugin
import java.util.UUID

internal object RuleBookPolicy {
    fun tagged(value: Byte?) = value == 1.toByte()

    // 既存の本は移動先に残し、新しく配るときだけ通常の空き枠を探す。
    fun reconcile(mode: GameMode, books: List<Int>, empty: (Int) -> Boolean, set: (Int, Boolean) -> Unit) {
        if (!SessionParticipationPolicy.isEligibleForStart(mode)) return
        val keep = books.firstOrNull() ?: (0..35).firstOrNull(empty) ?: return
        books.filter { it != keep }.forEach { set(it, false) }
        set(keep, true)
    }

    fun allowsMove(action: InventoryAction, personalView: Boolean) = when (action) {
        InventoryAction.NOTHING,
        InventoryAction.PICKUP_ALL, InventoryAction.PICKUP_SOME,
        InventoryAction.PICKUP_HALF, InventoryAction.PICKUP_ONE,
        InventoryAction.PLACE_ALL, InventoryAction.PLACE_SOME, InventoryAction.PLACE_ONE,
        InventoryAction.SWAP_WITH_CURSOR,
        InventoryAction.HOTBAR_SWAP, InventoryAction.HOTBAR_MOVE_AND_READD -> true
        InventoryAction.MOVE_TO_OTHER_INVENTORY -> personalView
        else -> false
    }

    fun isPersonalSlot(slot: Int) = slot in 0..35 || slot == 40
}

internal class RuleBookService(
    private val plugin: JavaPlugin,
    private val newBook: () -> ItemStack = { create() },
    private val distributionEnabled: () -> Boolean = { true },
    private val open: (Player) -> Unit
) : Listener {
    companion object {
        fun isRuleBook(item: ItemStack?): Boolean = item != null && item.type != Material.AIR &&
            RuleBookPolicy.tagged(item.persistentDataContainer.get(PdcKeys.RULE_BOOK, PersistentDataType.BYTE))

        private fun create() = ItemStack.of(Material.BOOK).apply {
            setData(DataComponentTypes.CUSTOM_NAME, Component.text("冬の防衛 ルールブック（右クリックで開く）",
                NamedTextColor.GOLD).decoration(TextDecoration.ITALIC, false))
            setData(DataComponentTypes.LORE, ItemLore.lore(listOf(
                Component.text("遊び方・救助・調理・戦闘の手引き", NamedTextColor.AQUA),
                Component.text("/winter guide でも開けます", NamedTextColor.GRAY)
            )))
            setData(DataComponentTypes.MAX_STACK_SIZE, 1)
            editPersistentDataContainer { it.set(PdcKeys.RULE_BOOK, PersistentDataType.BYTE, 1) }
        }
    }

    private val pending = mutableSetOf<UUID>()
    private val full = mutableSetOf<UUID>()

    fun ensure(player: Player) {
        full.remove(player.uniqueId)
        if (!distributionEnabled() || !SessionParticipationPolicy.isEligibleForStart(player.gameMode) ||
            player.isDead || isRuleBook(player.itemOnCursor)) return
        val inv = player.inventory
        val books = inv.contents.mapIndexedNotNull { index, item -> index.takeIf { isRuleBook(item) } }
        if (books.isEmpty() && inv.firstEmpty() < 0) {
            full.add(player.uniqueId)
            return
        }
        RuleBookPolicy.reconcile(player.gameMode, books, { (inv.getItem(it)?.type ?: Material.AIR) == Material.AIR }) { slot, keep ->
            val item = inv.getItem(slot)
            if (!keep) inv.setItem(slot, null)
            else if (!isRuleBook(item) || item?.amount != 1) inv.setItem(slot, newBook())
        }
    }

    // インベントリ取引の確定後に再検査。同じ tick の変更はまとめる。
    private fun defer(player: Player) {
        if (!distributionEnabled()) return
        if (!pending.add(player.uniqueId)) return
        plugin.server.scheduler.runTask(plugin, Runnable {
            pending.remove(player.uniqueId)
            if (player.isOnline) ensure(player)
        })
    }

    @EventHandler(priority = EventPriority.MONITOR)
    fun join(event: PlayerJoinEvent) = ensure(event.player)

    @EventHandler(priority = EventPriority.MONITOR)
    fun respawn(event: PlayerRespawnEvent) = defer(event.player)

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun mode(event: PlayerGameModeChangeEvent) = defer(event.player)

    @EventHandler
    fun quit(event: PlayerQuitEvent) { full.remove(event.player.uniqueId) }

    @EventHandler(priority = EventPriority.MONITOR)
    fun changed(event: PlayerInventorySlotChangeEvent) {
        if (event.player.uniqueId in full || isRuleBook(event.oldItemStack) || isRuleBook(event.newItemStack))
            defer(event.player)
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    fun death(event: PlayerDeathEvent) { event.drops.removeIf(::isRuleBook) }

    @EventHandler(priority = EventPriority.HIGHEST)
    fun drop(event: PlayerDropItemEvent) {
        if (isRuleBook(event.itemDrop.itemStack)) event.isCancelled = true
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun click(event: InventoryClickEvent) {
        val player = event.whoClicked as? Player ?: return
        val inv = player.inventory
        val incoming = when (event.click) {
            ClickType.NUMBER_KEY -> event.hotbarButton.takeIf { it in 0..8 }?.let { inv.getItem(it) }
            ClickType.SWAP_OFFHAND -> inv.itemInOffHand
            else -> null
        }
        if (!isRuleBook(event.currentItem) && !isRuleBook(event.cursor) && !isRuleBook(incoming)) return
        val personalSlot = event.clickedInventory == inv && RuleBookPolicy.isPersonalSlot(event.slot)
        val personalCrafting = event.action == InventoryAction.MOVE_TO_OTHER_INVENTORY &&
            (event.view.topInventory as? CraftingInventory)?.matrix?.size == 4
        if (!personalSlot || !RuleBookPolicy.allowsMove(event.action, personalCrafting)) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun drag(event: InventoryDragEvent) {
        if (!isRuleBook(event.oldCursor) && event.newItems.values.none(::isRuleBook)) return
        val player = event.whoClicked as? Player ?: return
        val view = event.view
        if (event.rawSlots.any {
                view.getInventory(it) != player.inventory || !RuleBookPolicy.isPersonalSlot(view.convertSlot(it))
            }) event.isCancelled = true
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    fun close(event: InventoryCloseEvent) {
        val player = event.player as? Player ?: return
        val cursor = event.view.cursor
        if (!isRuleBook(cursor)) return
        // 所持枠が満杯でも、閉じたときにカーソルの本を落とさない。
        event.view.setCursor(null)
        val inventory = player.inventory
        val empty = inventory.firstEmpty()
        if (empty >= 0) inventory.setItem(empty, cursor)
        else if (!inventory.contents.any(::isRuleBook)) ensure(player)
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun use(event: PlayerInteractEvent) {
        if (!event.action.isRightClick || !isRuleBook(event.item)) return
        event.isCancelled = true
        open(event.player)
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun entity(event: PlayerInteractEntityEvent) {
        if (!isRuleBook(event.player.inventory.getItem(event.hand))) return
        event.isCancelled = true
        open(event.player)
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun atEntity(event: PlayerInteractAtEntityEvent) = entity(event)
}
