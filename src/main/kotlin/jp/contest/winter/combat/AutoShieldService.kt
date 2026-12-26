package jp.contest.winter.combat

import io.papermc.paper.datacomponent.DataComponentTypes
import jp.contest.winter.api.ItemCategory
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.PdcKeys
import jp.contest.winter.skill.ItemFactory
import jp.contest.winter.skill.SkillServiceImpl
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Bukkit
import org.bukkit.GameMode
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.EntityPickupItemEvent
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.inventory.InventoryPickupItemEvent
import org.bukkit.event.player.PlayerDropItemEvent
import org.bukkit.event.player.PlayerGameModeChangeEvent
import org.bukkit.event.player.PlayerItemHeldEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.player.PlayerRespawnEvent
import org.bukkit.event.player.PlayerSwapHandItemsEvent
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.PlayerInventory
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.java.JavaPlugin
import java.util.UUID

internal enum class AutoShieldOffhandKind {
    EMPTY,
    AUTO_SHIELD,
    NORMAL_ITEM
}

internal data class AutoShieldSyncPlan(
    val equipAutoShield: Boolean,
    val evacuateOffhandItem: Boolean,
    val clearOffhand: Boolean,
    val mainSlotsToClear: Set<Int>,
    val armorSlotsToClear: Set<Int>,
    val clearCursor: Boolean
)

internal class AutoShieldSlotSnapshot<T : Any>(
    val mainSlots: MutableList<T?> = MutableList(36) { null },
    val armorSlots: MutableList<T?> = MutableList(4) { null },
    var offhand: T? = null,
    var cursor: T? = null,
    val droppedItems: MutableList<T> = mutableListOf()
)

/**
 * 自動オフハンド盾の純粋ロジック（JUnit 5 単体テスト対象）。
 */
internal object AutoShieldLogic {

    fun isEligibleGameMode(gameMode: GameMode?): Boolean =
        gameMode == GameMode.SURVIVAL || gameMode == GameMode.ADVENTURE

    fun isMeleeWeapon(
        itemId: ItemId?,
        material: Material?,
        isStarterTool: Boolean = false,
        isYaminabe: Boolean = false
    ): Boolean {
        if (material == null ||
            material == Material.AIR ||
            material == Material.CAVE_AIR ||
            material == Material.VOID_AIR ||
            isStarterTool ||
            isYaminabe
        ) return false
        if (itemId != null) {
            return itemId.category == ItemCategory.WEAPON &&
                itemId != ItemId.MOCHI_LAUNCHER &&
                itemId != ItemId.BEAN_MACHINE_GUN
        }
        return material.name.endsWith("_SWORD") || material == Material.MACE
    }

    fun planSync(
        gameMode: GameMode,
        isDead: Boolean,
        mainHandIsMelee: Boolean,
        offhandKind: AutoShieldOffhandKind,
        autoShieldMainSlots: Set<Int>,
        autoShieldArmorSlots: Set<Int>,
        cursorIsAutoShield: Boolean
    ): AutoShieldSyncPlan {
        val shouldEquip = !isDead && isEligibleGameMode(gameMode) && mainHandIsMelee
        return if (shouldEquip) {
            AutoShieldSyncPlan(
                equipAutoShield = offhandKind != AutoShieldOffhandKind.AUTO_SHIELD,
                evacuateOffhandItem = offhandKind == AutoShieldOffhandKind.NORMAL_ITEM,
                clearOffhand = false,
                mainSlotsToClear = autoShieldMainSlots,
                armorSlotsToClear = autoShieldArmorSlots,
                clearCursor = cursorIsAutoShield
            )
        } else {
            AutoShieldSyncPlan(
                equipAutoShield = false,
                evacuateOffhandItem = false,
                clearOffhand = offhandKind == AutoShieldOffhandKind.AUTO_SHIELD,
                mainSlotsToClear = autoShieldMainSlots,
                armorSlotsToClear = autoShieldArmorSlots,
                clearCursor = cursorIsAutoShield
            )
        }
    }

    fun <T : Any> simulateSync(
        snapshot: AutoShieldSlotSnapshot<T>,
        gameMode: GameMode,
        isDead: Boolean,
        mainHandIsMelee: Boolean,
        autoShieldToken: T,
        isAutoShield: (T?) -> Boolean
    ): AutoShieldSyncPlan {
        val offhandKind = when {
            snapshot.offhand == null -> AutoShieldOffhandKind.EMPTY
            isAutoShield(snapshot.offhand) -> AutoShieldOffhandKind.AUTO_SHIELD
            else -> AutoShieldOffhandKind.NORMAL_ITEM
        }
        val mainAutoSlots = snapshot.mainSlots.indices.filter { isAutoShield(snapshot.mainSlots[it]) }.toSet()
        val armorAutoSlots = snapshot.armorSlots.indices.filter { isAutoShield(snapshot.armorSlots[it]) }.toSet()
        val plan = planSync(
            gameMode = gameMode,
            isDead = isDead,
            mainHandIsMelee = mainHandIsMelee,
            offhandKind = offhandKind,
            autoShieldMainSlots = mainAutoSlots,
            autoShieldArmorSlots = armorAutoSlots,
            cursorIsAutoShield = isAutoShield(snapshot.cursor)
        )

        plan.mainSlotsToClear.forEach { snapshot.mainSlots[it] = null }
        plan.armorSlotsToClear.forEach { snapshot.armorSlots[it] = null }
        if (plan.clearCursor) snapshot.cursor = null
        if (plan.clearOffhand) snapshot.offhand = null

        if (plan.evacuateOffhandItem) {
            val displaced = snapshot.offhand
            snapshot.offhand = null
            if (displaced != null) {
                val emptySlot = snapshot.mainSlots.indexOfFirst { it == null }
                if (emptySlot >= 0) {
                    snapshot.mainSlots[emptySlot] = displaced
                } else {
                    snapshot.droppedItems.add(displaced)
                }
            }
        }
        if (plan.equipAutoShield) {
            snapshot.offhand = autoShieldToken
        }
        return plan
    }

    fun shouldBlockSwapHands(mainIncomingIsAutoShield: Boolean, offIncomingIsAutoShield: Boolean): Boolean =
        mainIncomingIsAutoShield || offIncomingIsAutoShield

    fun shouldBlockDrop(droppedIsAutoShield: Boolean): Boolean = droppedIsAutoShield

    fun shouldBlockClick(
        currentIsAutoShield: Boolean,
        cursorIsAutoShield: Boolean,
        isSwapOffhandClick: Boolean,
        offhandIsAutoShield: Boolean,
        isPlayerOffhandSlot: Boolean,
        holdsActiveMelee: Boolean
    ): Boolean = currentIsAutoShield ||
        cursorIsAutoShield ||
        (isSwapOffhandClick && offhandIsAutoShield) ||
        (isPlayerOffhandSlot && (offhandIsAutoShield || holdsActiveMelee))

    fun shouldBlockDrag(
        oldCursorIsAutoShield: Boolean,
        anyNewItemIsAutoShield: Boolean,
        touchesPlayerOffhandSlot: Boolean,
        offhandIsAutoShield: Boolean,
        holdsActiveMelee: Boolean
    ): Boolean = oldCursorIsAutoShield ||
        anyNewItemIsAutoShield ||
        (touchesPlayerOffhandSlot && (offhandIsAutoShield || holdsActiveMelee))
}

/**
 * 近接武器をメインハンドに持っている間だけオフハンドに専用盾を自動装備し、
 * それ以外のアイテム・ゲームモードでは確実に消去するサービス。
 */
class AutoShieldService(
    private val plugin: JavaPlugin,
    private val skillService: SkillServiceImpl
) : Listener {

    companion object {
        const val OFF_HAND_SLOT = 40
        val AUTO_SHIELD_KEY: NamespacedKey = NamespacedKey(PdcKeys.NAMESPACE, "winter_auto_shield")
        private val mm = MiniMessage.miniMessage()

        fun createAutoShield(): ItemStack =
            ItemStack.of(Material.SHIELD).apply {
                setData(DataComponentTypes.UNBREAKABLE)
                setData(DataComponentTypes.CUSTOM_NAME, mm.deserialize("<!italic><aqua>護身の盾</aqua>"))
                editPersistentDataContainer { pdc ->
                    pdc.set(AUTO_SHIELD_KEY, PersistentDataType.BYTE, 1.toByte())
                }
            }

        fun isAutoShield(itemStack: ItemStack?): Boolean {
            if (itemStack == null || itemStack.type.isAir) return false
            return itemStack.persistentDataContainer.get(AUTO_SHIELD_KEY, PersistentDataType.BYTE) == 1.toByte()
        }
    }

    private val syncingPlayers = mutableSetOf<UUID>()
    private val pendingSyncIds = mutableSetOf<UUID>()

    fun isMeleeWeapon(itemStack: ItemStack?): Boolean {
        val itemId = skillService.identifyItem(itemStack) ?: ItemFactory.identifyItem(itemStack)
        return AutoShieldLogic.isMeleeWeapon(
            itemId = itemId,
            material = itemStack?.type,
            isStarterTool = ItemFactory.isStarterTool(itemStack),
            isYaminabe = ItemFactory.isYaminabe(itemStack)
        )
    }

    fun sync(player: Player, heldSlotOverride: Int? = null) {
        if (!player.isOnline) return
        val id = player.uniqueId
        if (!syncingPlayers.add(id)) return
        try {
            val inv = player.inventory
            val mainHand = heldSlotOverride?.let { inv.getItem(it) } ?: inv.itemInMainHand
            val offhand = inv.itemInOffHand
            val offhandKind = when {
                offhand.type.isAir -> AutoShieldOffhandKind.EMPTY
                isAutoShield(offhand) -> AutoShieldOffhandKind.AUTO_SHIELD
                else -> AutoShieldOffhandKind.NORMAL_ITEM
            }
            val mainAutoSlots = (0 until 36).filter { isAutoShield(inv.getItem(it)) }.toSet()
            val armorAutoSlots = (36 until 40).filter { isAutoShield(inv.getItem(it)) }.toSet()
            val plan = AutoShieldLogic.planSync(
                gameMode = player.gameMode,
                isDead = player.isDead,
                mainHandIsMelee = isMeleeWeapon(mainHand),
                offhandKind = offhandKind,
                autoShieldMainSlots = mainAutoSlots,
                autoShieldArmorSlots = armorAutoSlots,
                cursorIsAutoShield = isAutoShield(player.itemOnCursor)
            )

            plan.mainSlotsToClear.forEach { inv.setItem(it, null) }
            plan.armorSlotsToClear.forEach { inv.setItem(it, null) }
            if (plan.clearCursor) player.setItemOnCursor(null)
            if (plan.clearOffhand) inv.setItemInOffHand(null)

            if (plan.evacuateOffhandItem) {
                val displaced = offhand.clone()
                inv.setItemInOffHand(null)
                val leftovers = inv.addItem(displaced)
                leftovers.values.forEach { player.world.dropItemNaturally(player.location, it) }
            }
            if (plan.equipAutoShield) {
                inv.setItemInOffHand(createAutoShield())
            }
        } finally {
            syncingPlayers.remove(id)
        }
    }

    fun scheduleSync(player: Player) {
        val id = player.uniqueId
        if (!pendingSyncIds.add(id)) return
        plugin.server.scheduler.runTask(plugin, Runnable {
            pendingSyncIds.remove(id)
            val online = Bukkit.getPlayer(id) ?: return@Runnable
            sync(online)
        })
    }

    fun syncAllOnline() {
        Bukkit.getOnlinePlayers().forEach { sync(it) }
    }

    fun clearAllOnline() {
        pendingSyncIds.clear()
        for (player in Bukkit.getOnlinePlayers()) {
            val inv = player.inventory
            for (slot in 0 until inv.size) {
                if (isAutoShield(inv.getItem(slot))) {
                    inv.setItem(slot, null)
                }
            }
            if (isAutoShield(player.itemOnCursor)) {
                player.setItemOnCursor(null)
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    fun onItemHeld(event: PlayerItemHeldEvent) {
        sync(event.player, heldSlotOverride = event.newSlot)
        scheduleSync(event.player)
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onSwapHands(event: PlayerSwapHandItemsEvent) {
        if (AutoShieldLogic.shouldBlockSwapHands(isAutoShield(event.mainHandItem), isAutoShield(event.offHandItem))) {
            event.isCancelled = true
        } else {
            scheduleSync(event.player)
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onInventoryClick(event: InventoryClickEvent) {
        val player = event.whoClicked as? Player ?: return
        val holdsActiveMelee = AutoShieldLogic.isEligibleGameMode(player.gameMode) &&
            !player.isDead &&
            isMeleeWeapon(player.inventory.itemInMainHand)
        val numberKeyAutoShield = event.click == ClickType.NUMBER_KEY &&
            event.hotbarButton in 0..8 &&
            isAutoShield(player.inventory.getItem(event.hotbarButton))
        val blocked = numberKeyAutoShield || AutoShieldLogic.shouldBlockClick(
            currentIsAutoShield = isAutoShield(event.currentItem),
            cursorIsAutoShield = isAutoShield(event.cursor),
            isSwapOffhandClick = event.click == ClickType.SWAP_OFFHAND,
            offhandIsAutoShield = isAutoShield(player.inventory.itemInOffHand),
            isPlayerOffhandSlot = event.clickedInventory is PlayerInventory && event.slot == OFF_HAND_SLOT,
            holdsActiveMelee = holdsActiveMelee
        )
        if (blocked) {
            if (isAutoShield(event.cursor)) player.setItemOnCursor(null)
            event.isCancelled = true
            scheduleSync(player)
        } else {
            scheduleSync(player)
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onInventoryDrag(event: InventoryDragEvent) {
        val player = event.whoClicked as? Player ?: return
        val holdsActiveMelee = AutoShieldLogic.isEligibleGameMode(player.gameMode) &&
            !player.isDead &&
            isMeleeWeapon(player.inventory.itemInMainHand)
        val touchesOffhand = event.rawSlots.any {
            event.view.getInventory(it) is PlayerInventory && event.view.convertSlot(it) == OFF_HAND_SLOT
        }
        val blocked = AutoShieldLogic.shouldBlockDrag(
            oldCursorIsAutoShield = isAutoShield(event.oldCursor),
            anyNewItemIsAutoShield = event.newItems.values.any(::isAutoShield),
            touchesPlayerOffhandSlot = touchesOffhand,
            offhandIsAutoShield = isAutoShield(player.inventory.itemInOffHand),
            holdsActiveMelee = holdsActiveMelee
        )
        if (blocked) {
            event.isCancelled = true
            scheduleSync(player)
        } else {
            scheduleSync(player)
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onDrop(event: PlayerDropItemEvent) {
        if (AutoShieldLogic.shouldBlockDrop(isAutoShield(event.itemDrop.itemStack))) {
            event.isCancelled = true
        }
        scheduleSync(event.player)
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onEntityPickup(event: EntityPickupItemEvent) {
        if (isAutoShield(event.item.itemStack)) {
            event.isCancelled = true
            event.item.remove()
            return
        }
        val player = event.entity as? Player ?: return
        scheduleSync(player)
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    fun onInventoryPickup(event: InventoryPickupItemEvent) {
        if (isAutoShield(event.item.itemStack)) {
            event.isCancelled = true
            event.item.remove()
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onDeath(event: PlayerDeathEvent) {
        event.drops.removeIf(::isAutoShield)
    }

    @EventHandler
    fun onRespawn(event: PlayerRespawnEvent) {
        sync(event.player)
        scheduleSync(event.player)
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    fun onGameModeChange(event: PlayerGameModeChangeEvent) {
        scheduleSync(event.player)
    }

    @EventHandler
    fun onJoin(event: PlayerJoinEvent) {
        scheduleSync(event.player)
    }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        pendingSyncIds.remove(event.player.uniqueId)
    }
}
