package jp.contest.winter.combat

import jp.contest.winter.api.SkillService
import jp.contest.winter.skill.ItemLooks
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.entity.Player
import org.bukkit.event.Event
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.inventory.ClickType
import org.bukkit.event.inventory.InventoryClickEvent
import org.bukkit.event.inventory.InventoryDragEvent
import org.bukkit.event.player.PlayerInteractAtEntityEvent
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerSwapHandItemsEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.inventory.PlayerInventory
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.scheduler.BukkitTask

/**
 * 両手持ち武器を利き手に持っている間の扱い。
 *  - オフハンドの道具は持ち物へ移す（空きが無ければ残すが、使えない）
 *  - F キーの持ち替え、インベントリ操作、オフハンドでの右クリックを止める
 *  - [showPose] なら、他のプレイヤーには装填済みクロスボウと同じ両手の構えで見せる
 *
 * 本人の持ち物は変えない。構えはクライアントが描画するため視点に遅れず追従し、持ち物や防具も隠れない。
 * BetterModel のプレイヤー追従モデルは使わない（本人の手と防具のスロットが空として送られ、
 * ホットバーから消えて右クリックが届かなくなる）。
 */
class TwoHandedStanceService(
    private val plugin: JavaPlugin,
    private val skillService: SkillService,
    private val showPose: Boolean
) : Listener {

    private val mm = MiniMessage.miniMessage()
    private var task: BukkitTask? = null
    private var ticks = 0
    private val posedLauncher by lazy { ItemLooks.posedLauncher() }

    fun onEnable() {
        task = plugin.server.scheduler.runTaskTimer(plugin, Runnable {
            plugin.server.onlinePlayers.forEach(::sync)
            ticks++
        }, 1L, SYNC_PERIOD_TICKS)
    }

    fun onDisable() {
        task?.cancel()
        task = null
    }

    private fun sync(player: Player) {
        if (!holdsTwoHanded(player)) return
        stowOffHand(player)
        // 本物の装備情報は持ち替えや視界に入った時に届くため、少し間を空けて送り直す
        if (showPose && ticks % POSE_RESEND_PERIOD == 0) {
            player.trackedBy.forEach { viewer ->
                if (viewer != player) viewer.sendEquipmentChange(player, EquipmentSlot.HAND, posedLauncher)
            }
        }
    }

    private fun isTwoHanded(item: ItemStack?): Boolean = TwoHandedLogic.isTwoHanded(skillService.identifyItem(item))

    private fun holdsTwoHanded(player: Player): Boolean = isTwoHanded(player.inventory.itemInMainHand)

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

    private companion object {
        const val OFF_HAND_SLOT = 40
        const val SYNC_PERIOD_TICKS = 2L
        /** [SYNC_PERIOD_TICKS] の何回ごとに構えを送り直すか（5回 = 0.5秒） */
        const val POSE_RESEND_PERIOD = 5
    }
}
