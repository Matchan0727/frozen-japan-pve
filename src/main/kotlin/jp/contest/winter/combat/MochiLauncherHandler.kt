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
import jp.contest.winter.ui.hud.HudServiceImpl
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
    private val preferRoastedByPlayer = mutableMapOf<UUID, Boolean>()

    override fun onPrimaryUse(player: Player, itemStack: ItemStack): Boolean {
        val id = player.uniqueId
        if (temperatureService.isFrozen(id) || sessionService.isSleeping(id)) {
            return true
        }

        // スニーク右クリックで通常餅／焼き餅弾の優先切替
        if (player.isSneaking) {
            val current = preferRoastedByPlayer[id] ?: true
            val next = !current
            preferRoastedByPlayer[id] = next
            player.playSound(player.location, Sound.UI_BUTTON_CLICK, 0.8f, if (next) 1.35f else 0.95f)
            val msg = if (next) {
                "<gold>[弾種切替]</gold> <yellow>焼き餅弾を優先</yellow>"
            } else {
                "<white>[弾種切替]</white> <gray>つきたて餅を優先</gray>"
            }
            player.sendActionBar(mm.deserialize(msg))
            refreshShooterHud(player)
            return true
        }

        val now = System.currentTimeMillis()
        if (!CombatLogic.canFireWeapon(now, lastFiredMillis[id])) {
            return true
        }

        val preferRoasted = preferRoastedByPlayer[id] ?: true
        val roastedCount = skillService.countItem(player, ItemId.ROASTED_MOCHI)
        val freshCount = skillService.countItem(player, ItemId.FRESH_MOCHI)
        val selection = CombatLogic.selectMochiAmmo(
            isCreative = player.gameMode == GameMode.CREATIVE,
            preferRoasted = preferRoasted,
            roastedCount = roastedCount,
            freshCount = freshCount
        )
        if (selection.check == AmmoCheckResult.OUT_OF_AMMO || selection.ammoType == null) {
            player.playSound(player.location, Sound.BLOCK_DISPENSER_FAIL, 0.9f, 1.35f)
            player.playSound(player.location, Sound.UI_BUTTON_CLICK, 0.7f, 0.8f)
            val lastNotice = lastDryFireNoticeMillis[id] ?: 0L
            if (now - lastNotice >= CombatBalance.DRY_FIRE_MESSAGE_COOLDOWN_MILLIS) {
                lastDryFireNoticeMillis[id] = now
                player.sendMessage(
                    mm.deserialize("<red>[弾切れ]</red> <gray>つきたて餅・焼き餅弾がありません！大鍋で補充しよう。</gray>")
                )
            }
            refreshShooterHud(player)
            return true
        }

        val ammoType = selection.ammoType
        if (selection.check == AmmoCheckResult.FIRE_CONSUME_ONE) {
            if (!skillService.consumeItem(player, ammoType.itemId, 1)) {
                return true
            }
        }

        lastFiredMillis[id] = now
        player.setCooldown(itemStack.type, CombatBalance.MOCHI_COOLDOWN_TICKS)

        val eye = player.eyeLocation
        val velocity = eye.direction.normalize().multiply(CombatBalance.MOCHI_PROJECTILE_SPEED)
        val launchLoc = eye.clone().subtract(0.0, 0.1, 0.0)
        // クライアントにバニラ雪玉／アイテム餅を出さずモデル表示のみにするため、スポーン前から非表示に設定する
        val snowball = player.world.spawn(launchLoc, Snowball::class.java) { proj ->
            proj.shooter = player
            proj.velocity = velocity
            proj.isVisibleByDefault = false
            proj.persistentDataContainer.set(
                PdcKeys.SESSION_ID,
                PersistentDataType.STRING,
                sessionService.sessionId
            )
            proj.persistentDataContainer.set(
                PdcKeys.PROJECTILE_ID,
                PersistentDataType.STRING,
                CombatBalance.PROJECTILE_MOCHI
            )
            proj.persistentDataContainer.set(
                PdcKeys.WEAPON_ID,
                PersistentDataType.STRING,
                weaponItemId.key
            )
            proj.persistentDataContainer.set(
                CombatBalance.KEY_MOCHI_SHOOTER_TYPE,
                PersistentDataType.STRING,
                MochiShooterType.PLAYER.name
            )
            proj.persistentDataContainer.set(
                CombatBalance.KEY_MOCHI_AMMO_TYPE,
                PersistentDataType.STRING,
                ammoType.name
            )
        }

        if (ammoType == MochiAmmoType.ROASTED) {
            displayFacade.attachProjectileDisplay(
                projectile = snowball,
                blockData = Material.SHROOMLIGHT.createBlockData(),
                scale = 0.30f,
                sessionId = sessionService.sessionId,
                trailSnow = false,
                trailFlame = true,
                modelBindingKey = "mochi_projectile_roasted"
            )
        } else {
            displayFacade.attachProjectileDisplay(
                projectile = snowball,
                blockData = Material.WHITE_CONCRETE.createBlockData(),
                scale = 0.28f,
                sessionId = sessionService.sessionId,
                trailSnow = true,
                trailFlame = false,
                modelBindingKey = "mochi_projectile_fresh"
            )
        }

        // 「ポンッ！」発射SEとマズルエフェクト
        val muzzleLoc = player.eyeLocation.clone().add(player.eyeLocation.direction.multiply(0.6))
        player.world.playSound(player.location, Sound.ENTITY_CHICKEN_EGG, 1.0f, 0.78f)
        player.world.playSound(player.location, Sound.ENTITY_SNOWBALL_THROW, 0.85f, 1.15f)
        if (ammoType == MochiAmmoType.ROASTED) {
            player.world.playSound(player.location, Sound.ENTITY_BLAZE_SHOOT, 0.45f, 1.5f)
            player.world.spawnParticle(Particle.FLAME, muzzleLoc, 5, 0.1, 0.1, 0.1, 0.02)
            player.world.spawnParticle(Particle.SMOKE, muzzleLoc, 3, 0.08, 0.08, 0.08, 0.01)
        } else {
            player.world.spawnParticle(Particle.CLOUD, muzzleLoc, 4, 0.1, 0.1, 0.1, 0.02)
        }

        refreshShooterHud(player)
        return true
    }

    private fun refreshShooterHud(player: Player) {
        val impl = hudService as? HudServiceImpl
        if (impl != null) {
            impl.updatePlayerActionBar(player)
        } else {
            hudService.tickUpdate()
        }
    }

    override fun onSecondaryUse(player: Player, itemStack: ItemStack): Boolean = false

    internal fun selectedAmmo(player: Player, roasted: Int, fresh: Int): MochiAmmoType? =
        CombatLogic.selectMochiAmmo(player.gameMode == GameMode.CREATIVE,
            preferRoastedByPlayer[player.uniqueId] ?: true, roasted, fresh).ammoType

    internal fun remainingMillis(player: Player): Long =
        CombatLogic.computeCooldownRemainingMillis(System.currentTimeMillis(), lastFiredMillis[player.uniqueId])

    override fun getHudState(player: Player, itemStack: ItemStack): WeaponHudState {
        val ammoCount = skillService.countItem(player, ItemId.FRESH_MOCHI) +
            skillService.countItem(player, ItemId.ROASTED_MOCHI)
        val remaining = remainingMillis(player)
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
        preferRoastedByPlayer.remove(playerId)
    }

    fun resetAll() {
        lastFiredMillis.clear()
        lastDryFireNoticeMillis.clear()
        preferRoastedByPlayer.clear()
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
