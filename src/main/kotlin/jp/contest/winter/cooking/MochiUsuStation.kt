package jp.contest.winter.cooking

import jp.contest.winter.core.SessionStatsTracker

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent
import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.GamePhase
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.MapStageService
import jp.contest.winter.api.SessionService
import jp.contest.winter.api.SkillId
import jp.contest.winter.api.WinterService
import jp.contest.winter.skill.SkillServiceImpl
import jp.contest.winter.world.ChunkTicketRegistry
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Sound
import org.bukkit.World
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.inventory.EquipmentSlot
import java.util.UUID

/**
 * 餅つきの操作受付。表示とリズムは大鍋と共通の5 tickループで更新する。
 */
class MochiUsuStation(
    private val anchorProvider: () -> AnchorPoint?,
    private val sessionProvider: () -> SessionService,
    private val mapStageService: MapStageService,
    private val skillService: SkillServiceImpl,
    private val chunkTickets: ChunkTicketRegistry
) : WinterService, Listener {
    private companion object {
        const val BLACKOUT_HOOK = "winter_mochi_usu_sync"
        const val CHUNK_OWNER = "mochi_usu"
    }

    private val mm = MiniMessage.miniMessage()
    internal var stats: SessionStatsTracker? = null
    private val state = MochiUsuState()
    private var view: MochiUsuView? = null
    private var now = 0L
    private val rightClickedPlayers = mutableSetOf<UUID>()

    override fun onEnable() {
        mapStageService.registerBlackoutHook(BLACKOUT_HOOK, priority = 60) { _, _, targetWorld ->
            spawn(targetWorld, sessionProvider().sessionId)
        }
    }

    override fun onDisable() {
        mapStageService.unregisterBlackoutHook(BLACKOUT_HOOK)
        despawn()
    }

    fun spawn(world: World, sessionId: String): Boolean {
        despawn()
        val anchor = anchorProvider() ?: return false
        val newView = MochiUsuView(anchor)
        chunkTickets.hold(CHUNK_OWNER, anchor.toLocation(world), radius = 0.0)
        try {
            newView.spawn(world, sessionId, state, now)
        } catch (e: Exception) {
            newView.despawn()
            chunkTickets.release(CHUNK_OWNER)
            throw e
        }
        view = newView
        return true
    }

    fun despawn() {
        view?.despawn()
        view = null
        rightClickedPlayers.clear()
        chunkTickets.release(CHUNK_OWNER)
    }

    fun reset() {
        state.reset()
        view?.update(state, now)
    }

    fun forceComplete(): Boolean {
        val currentView = view ?: return false
        if (state.status == MochiUsuStatus.READY) return false
        state.complete()
        stats?.completeMochi()
        currentView.update(state, now)
        currentView.playComplete()
        return true
    }

    fun tick(deltaTicks: Long) {
        now += deltaTicks
        rightClickedPlayers.clear()
        view?.update(state, now)
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onUsuInteract(event: PlayerInteractEntityEvent) {
        val currentView = view ?: return
        if (!currentView.owns(event.rightClicked)) return
        event.isCancelled = true
        if (event.hand != EquipmentSlot.HAND || sessionProvider().phase == GamePhase.TRANSITIONING) return
        // 同じクリックで届く座標付きと通常の操作パケットを1入力にまとめる。
        val player = event.player
        if (!rightClickedPlayers.add(player.uniqueId)) return

        when (state.status) {
            MochiUsuStatus.IDLE -> start(player, currentView)
            MochiUsuStatus.POUNDING -> {
                val phase = if (player.isSneaking) MochiUsuPhase.TURN else MochiUsuPhase.POUND
                operate(player, currentView, phase)
            }
            MochiUsuStatus.READY -> collect(player)
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onUsuAttack(event: PrePlayerAttackEntityEvent) {
        val currentView = view ?: return
        if (!currentView.owns(event.attacked) || (event.willAttack() && event.isCancelled)) return
        event.isCancelled = true
        if (sessionProvider().phase != GamePhase.TRANSITIONING) {
            operate(event.player, currentView, MochiUsuPhase.POUND)
        }
    }

    private fun start(player: Player, currentView: MochiUsuView) {
        val recipe = skillService.mochiUsuRecipe
        val held = player.inventory.itemInMainHand
        if (held.type.isAir && recipe.allowEmptyHand) {
            state.start(now)
        } else {
            val ingredient = skillService.identifyItem(held) ?: skillService.resolveNabeIngredient(held)
            if (ingredient != recipe.ingredient) {
                val emptyHand = if (recipe.allowEmptyHand) "か空手で" else "を持って"
                player.sendActionBar(mm.deserialize("<gray>${recipe.ingredient.displayName}${emptyHand}右クリックすると餅つきを始めます</gray>"))
                return
            }
            if (held.amount == 1) {
                player.inventory.setItemInMainHand(null)
            } else {
                held.amount--
            }
            state.start(now)
        }
        stats?.assistCooking(player.uniqueId)
        player.playSound(player.location, Sound.BLOCK_BARREL_OPEN, 0.9f, 1.15f)
        currentView.update(state, now)
    }

    private fun operate(player: Player, currentView: MochiUsuView, phase: MochiUsuPhase) {
        when (state.operate(player.uniqueId, phase, now)) {
            MochiUsuHit.IGNORED -> return
            MochiUsuHit.MISS -> player.playSound(player.location, Sound.BLOCK_NOTE_BLOCK_BASS, 0.45f, 0.8f)
            MochiUsuHit.JUST, MochiUsuHit.COOPERATIVE_JUST -> {
                stats?.assistCooking(player.uniqueId)
                currentView.playHit(now, phase)
                if (state.status == MochiUsuStatus.READY) {
                    stats?.completeMochi()
                    currentView.playComplete()
                }
            }
        }
        currentView.update(state, now)
    }

    private fun collect(player: Player) {
        val amount = state.completedAmount
        val exp = skillService.mochiUsuRecipe.expReward
        val reward = skillService.createItem(ItemId.FRESH_MOCHI, amount)
        player.inventory.addItem(reward).values.forEach { player.world.dropItemNaturally(player.location, it) }
        reset()
        skillService.addSkillExp(player, SkillId.COOKING, exp)
        player.playSound(player.location, Sound.ENTITY_ITEM_PICKUP, 0.9f, 1.15f)
        player.sendActionBar(mm.deserialize("<gold>つきたて餅 ×$amount</gold> <gray>を受け取りました (+$exp EXP)</gray>"))
    }
}
