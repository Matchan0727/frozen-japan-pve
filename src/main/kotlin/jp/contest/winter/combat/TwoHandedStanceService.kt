package jp.contest.winter.combat

import jp.contest.winter.api.SessionService
import jp.contest.winter.api.SkillService
import jp.contest.winter.api.TemperatureService
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.GameMode
import org.bukkit.entity.Player
import org.bukkit.event.Event
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.entity.PlayerDeathEvent
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.player.PlayerInteractAtEntityEvent
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.player.PlayerSwapHandItemsEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.PlayerInventory
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.potion.PotionEffectType
import org.bukkit.scheduler.BukkitTask

/**
 * 両手持ち武器を利き手に持っている間の扱い。
 *  - オフハンドの道具は持ち物へ移す（空きが無ければ残すが、使えない）
 *  - F キーの持ち替え、インベントリ操作、オフハンドでの右クリックを止める
 *  - [pose] があれば、構えの見た目を付け外しする
 */
class TwoHandedStanceService(
    private val plugin: JavaPlugin,
    private val skillService: SkillService,
    private val temperatureService: TemperatureService,
    private val sessionService: SessionService,
    private val pose: TwoHandedPose?
) : Listener {

    private val mm = MiniMessage.miniMessage()
    private var task: BukkitTask? = null

    fun onEnable() {
        task = plugin.server.scheduler.runTaskTimer(plugin, Runnable {
            plugin.server.onlinePlayers.forEach(::sync)
        }, 1L, SYNC_PERIOD_TICKS)
    }

    fun onDisable() {
        task?.cancel()
        task = null
        pose?.close()
    }

    fun fire(player: Player) {
        pose?.fire(player)
    }

    private fun sync(player: Player) {
        val holding = holdsTwoHanded(player)
        if (holding) stowOffHand(player)
        if (holding && canPose(player)) pose?.show(player) else pose?.hide(player.uniqueId)
    }

    private fun isTwoHanded(item: ItemStack?): Boolean = TwoHandedLogic.isTwoHanded(skillService.identifyItem(item))

    private fun holdsTwoHanded(player: Player): Boolean = isTwoHanded(player.inventory.itemInMainHand)

    /** 寝ている・凍っている・乗り物の中などは、体を置き換えずに通常の姿を見せる。 */
    private fun canPose(player: Player): Boolean =
        !player.isDead &&
            player.gameMode != GameMode.SPECTATOR &&
            !player.isSleeping && !sessionService.isSleeping(player.uniqueId) &&
            !temperatureService.isFrozen(player.uniqueId) &&
            !player.isInsideVehicle && !player.isGliding && !player.isSwimming &&
            !player.hasPotionEffect(PotionEffectType.INVISIBILITY)

    private fun stowOffHand(player: Player) {
        val inventory = player.inventory
        val offHand = inventory.itemInOffHand
        if (offHand.isEmpty) return
        val slot = inventory.firstEmpty()
        if (slot < 0) return
        inventory.setItem(slot, offHand)
        inventory.setItemInOffHand(null)
        player.sendActionBar(mm.deserialize("<gray>両手持ちのため、オフハンドの道具を持ち物へ移しました</gray>"))
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onSwapHands(event: PlayerSwapHandItemsEvent) {
        if (isTwoHanded(event.mainHandItem) || isTwoHanded(event.offHandItem)) event.isCancelled = true
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onOffHandInteract(event: PlayerInteractEvent) {
        if (event.hand != EquipmentSlot.OFF_HAND || !holdsTwoHanded(event.player)) return
        event.setUseItemInHand(Event.Result.DENY)
        event.setUseInteractedBlock(Event.Result.DENY)
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onOffHandEntity(event: PlayerInteractEntityEvent) {
        if (event.hand == EquipmentSlot.OFF_HAND && holdsTwoHanded(event.player)) event.isCancelled = true
    }

    @EventHandler(priority = EventPriority.LOWEST)
    fun onOffHandEntityAt(event: PlayerInteractAtEntityEvent) {
        if (event.hand == EquipmentSlot.OFF_HAND && holdsTwoHanded(event.player)) event.isCancelled = true
    }

    @EventHandler(ignoreCancelled = true)
    fun onInventoryClick(event: InventoryClickEvent) {
        val player = event.whoClicked as? Player ?: return
        val holding = holdsTwoHanded(player)
        if (event.click == ClickType.SWAP_OFFHAND) {
            if (holding || isTwoHanded(event.currentItem)) event.isCancelled = true
            return
        }
        if (event.clickedInventory !is PlayerInventory || event.slot != OFF_HAND_SLOT) return
        val incoming = if (event.click == ClickType.NUMBER_KEY) {
            player.inventory.getItem(event.hotbarButton)
        } else {
            event.cursor
        }
        if (incoming == null || incoming.isEmpty) return
        if (holding || isTwoHanded(incoming)) event.isCancelled = true
    }

    @EventHandler(ignoreCancelled = true)
    fun onInventoryDrag(event: InventoryDragEvent) {
        val player = event.whoClicked as? Player ?: return
        val intoOffHand = event.rawSlots.any {
            event.view.getInventory(it) is PlayerInventory && event.view.convertSlot(it) == OFF_HAND_SLOT
        }
        if (intoOffHand && (holdsTwoHanded(player) || isTwoHanded(event.oldCursor))) event.isCancelled = true
    }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        pose?.hide(event.player.uniqueId)
    }

    @EventHandler
    fun onDeath(event: PlayerDeathEvent) {
        pose?.hide(event.player.uniqueId)
    }

    private companion object {
        const val OFF_HAND_SLOT = 40
        const val SYNC_PERIOD_TICKS = 2L
    }
}
