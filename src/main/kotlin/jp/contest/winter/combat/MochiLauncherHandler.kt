package jp.contest.winter.combat

import jp.contest.winter.api.HudService
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.PdcKeys
import jp.contest.winter.api.SessionService
import jp.contest.winter.api.SkillService
import jp.contest.winter.api.TemperatureService
import jp.contest.winter.api.WeaponHandler
import jp.contest.winter.api.WeaponHudState
import jp.contest.winter.api.WeaponRegistry
import jp.contest.winter.display.DefaultDisplayFacade
import jp.contest.winter.skill.SkillServiceImpl
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.GameMode
import org.bukkit.Material
import org.bukkit.Particle
import org.bukkit.Sound
import org.bukkit.entity.Interaction
import org.bukkit.entity.Player
import org.bukkit.entity.Snowball
import org.bukkit.event.Event
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.entity.EntityShootBowEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import java.util.UUID

typealias MochiLauncherWeaponHandler = MochiLauncherHandler

/**
 * 第1号武器「お餅ランチャー」ハンドラ。
 * つきたて餅を消費して白い餅弾を発射し、命中時に伸びる餅アンカーで敵を拘束する。
 */
class MochiLauncherHandler(
    private val sessionService: SessionService,
    private val skillService: SkillServiceImpl,
    private val temperatureService: TemperatureService,
    private val hudService: HudService,
    private val displayFacade: DefaultDisplayFacade
) : WeaponHandler {

    override val weaponItemId: ItemId = ItemId.MOCHI_LAUNCHER

    private val mm = MiniMessage.miniMessage()
    private val lastFiredMillis = mutableMapOf<UUID, Long>()
    private val lastDryFireNoticeMillis = mutableMapOf<UUID, Long>()

    override fun onPrimaryUse(player: Player, itemStack: ItemStack): Boolean {
        val id = player.uniqueId
        if (temperatureService.isFrozen(id) || sessionService.isSleeping(id)) {
            return true
        }

        val now = System.currentTimeMillis()
        if (!CombatLogic.canFireWeapon(now, lastFiredMillis[id])) {
            return true
        }

        val ammoCount = skillService.countItem(player, ItemId.FRESH_MOCHI)
        val ammoCheck = CombatLogic.decideAmmoCheck(player.gameMode == GameMode.CREATIVE, ammoCount)
        if (ammoCheck == AmmoCheckResult.OUT_OF_AMMO) {
            player.playSound(player.location, Sound.BLOCK_DISPENSER_FAIL, 0.9f, 1.35f)
            player.playSound(player.location, Sound.UI_BUTTON_CLICK, 0.7f, 0.8f)
            val lastNotice = lastDryFireNoticeMillis[id] ?: 0L
            if (now - lastNotice >= CombatBalance.DRY_FIRE_MESSAGE_COOLDOWN_MILLIS) {
                lastDryFireNoticeMillis[id] = now
                player.sendMessage(
                    mm.deserialize("<red>[弾切れ]</red> <gray>つきたて餅がありません！大鍋（雪中野菜＋薪）で補充しよう。</gray>")
                )
            }
            hudService.tickUpdate()
            return true
        }

        if (ammoCheck == AmmoCheckResult.FIRE_CONSUME_ONE) {
            if (!skillService.consumeItem(player, ItemId.FRESH_MOCHI, 1)) {
                return true
            }
        }

        lastFiredMillis[id] = now
        player.setCooldown(itemStack.type, CombatBalance.MOCHI_COOLDOWN_TICKS)

        val dir = player.eyeLocation.direction.normalize().multiply(CombatBalance.MOCHI_PROJECTILE_SPEED)
        val snowball = player.launchProjectile(Snowball::class.java, dir)
        snowball.item = ItemStack.of(Material.SNOWBALL)
        snowball.persistentDataContainer.set(
            PdcKeys.SESSION_ID,
            PersistentDataType.STRING,
            sessionService.sessionId
        )
        snowball.persistentDataContainer.set(
            PdcKeys.PROJECTILE_ID,
            PersistentDataType.STRING,
            CombatBalance.PROJECTILE_MOCHI
        )
        snowball.persistentDataContainer.set(
            PdcKeys.WEAPON_ID,
            PersistentDataType.STRING,
            weaponItemId.key
        )

        displayFacade.attachProjectileDisplay(
            projectile = snowball,
            blockData = Material.WHITE_CONCRETE.createBlockData(),
            scale = 0.28f,
            sessionId = sessionService.sessionId,
            trailSnow = true
        )

        // 「ポンッ！」発射SEと白いマズルパフ
        val muzzleLoc = player.eyeLocation.clone().add(player.eyeLocation.direction.multiply(0.6))
        player.world.playSound(player.location, Sound.ENTITY_CHICKEN_EGG, 1.0f, 0.78f)
        player.world.playSound(player.location, Sound.ENTITY_SNOWBALL_THROW, 0.85f, 1.15f)
        player.world.spawnParticle(Particle.CLOUD, muzzleLoc, 4, 0.1, 0.1, 0.1, 0.02)

        hudService.tickUpdate()
        return true
    }

    override fun onSecondaryUse(player: Player, itemStack: ItemStack): Boolean = false

    override fun getHudState(player: Player, itemStack: ItemStack): WeaponHudState {
        val ammoCount = skillService.countItem(player, ItemId.FRESH_MOCHI)
        val remaining = CombatLogic.computeCooldownRemainingMillis(
            nowMillis = System.currentTimeMillis(),
            lastFiredMillis = lastFiredMillis[player.uniqueId]
        )
        return WeaponHudState(
            weaponId = weaponItemId,
            ammoCount = ammoCount,
            cooldownRemainingMillis = remaining,
            cooldownTotalMillis = CombatBalance.MOCHI_COOLDOWN_MILLIS
        )
    }

    override fun resetState(playerId: UUID) {
        lastFiredMillis.remove(playerId)
        lastDryFireNoticeMillis.remove(playerId)
    }

    fun resetAll() {
        lastFiredMillis.clear()
        lastDryFireNoticeMillis.clear()
    }
}

/**
 * 登録済み武器の右クリック/左クリック入力を [WeaponRegistry] へ委譲するリスナー。
 * クロスボウのバニラ装填動作を抑制しつつ、設置物 Interaction への操作は妨げない。
 */
class WeaponUseListener(
    private val weaponRegistry: WeaponRegistry,
    private val skillService: SkillService
) : Listener {

    @EventHandler(priority = EventPriority.HIGH)
    fun onPlayerInteract(event: PlayerInteractEvent) {
        if (event.hand != EquipmentSlot.HAND) return
        val player = event.player
        val handler = weaponRegistry.resolveHeldWeapon(player) ?: return
        val item = player.inventory.itemInMainHand

        when (event.action) {
            Action.RIGHT_CLICK_AIR, Action.RIGHT_CLICK_BLOCK -> {
                event.setUseItemInHand(Event.Result.DENY)
                // 鍋・ダッシュボード・布団・修復資材置き場・氷漬け救助 Interaction への操作を優先
                val lookingAtInteraction = player.world.rayTraceEntities(
                    player.eyeLocation,
                    player.eyeLocation.direction,
                    3.5
                ) { it is Interaction } != null
                if (lookingAtInteraction) return

                if (handler.onPrimaryUse(player, item)) {
                    event.isCancelled = true
                }
            }
            Action.LEFT_CLICK_AIR, Action.LEFT_CLICK_BLOCK -> {
                if (handler.onSecondaryUse(player, item)) {
                    event.isCancelled = true
                }
            }
            else -> Unit
        }
    }

    @EventHandler
    fun onShootBow(event: EntityShootBowEvent) {
        if (skillService.identifyItem(event.bow) == ItemId.MOCHI_LAUNCHER) {
            event.isCancelled = true
        }
    }
}
