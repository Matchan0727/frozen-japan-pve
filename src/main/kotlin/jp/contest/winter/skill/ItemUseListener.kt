package jp.contest.winter.skill

import jp.contest.winter.api.ItemId
import jp.contest.winter.api.PdcKeys
import jp.contest.winter.api.StationType
import jp.contest.winter.temp.TemperatureServiceImpl
import jp.contest.winter.world.BaseDefenseServiceImpl
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Material
import org.bukkit.Particle
import org.bukkit.Sound
import org.bukkit.attribute.Attribute
import org.bukkit.entity.Interaction
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerItemConsumeEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import org.bukkit.potion.PotionEffect
import org.bukkit.potion.PotionEffectType

/**
 * カスタム料理の飲食効果（耐寒バフ・体温回復・くしゃみ解除・移動速度UP）および
 * 薪を大囲炉裏へくべる操作を処理するリスナー。
 */
class ItemUseListener(
    private val skillService: SkillServiceImpl,
    private val temperatureService: TemperatureServiceImpl,
    private val baseDefenseService: BaseDefenseServiceImpl,
    private val isDownedProvider: (java.util.UUID) -> Boolean = { false }
) : Listener {

    private val mm = MiniMessage.miniMessage()

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    fun onConsume(event: PlayerItemConsumeEvent) {
        val player = event.player
        val item = event.item
        val qualityTier = ItemFactory.getQualityTier(item)
        val durationMultiplier = 1.0 + (qualityTier - 1) * 0.25

        if (ItemFactory.isYaminabe(item)) {
            temperatureService.healBodyTemperature(player.uniqueId, 15.0)
            temperatureService.addWarmthBuff(player.uniqueId, 4.0, (60 * durationMultiplier).toInt(), null)
            player.sendActionBar(mm.deserialize("<dark_purple>温かい闇鍋で少し温まった！</dark_purple> <aqua>(耐寒 +4℃)</aqua>"))
            return
        }

        val itemId = skillService.identifyItem(item) ?: return
        when (itemId) {
            ItemId.ROASTED_SWEET_POTATO -> {
                temperatureService.healBodyTemperature(player.uniqueId, 15.0)
                healPlayer(player, 2.0 * qualityTier)
                player.sendActionBar(mm.deserialize("<gold>焼き芋でホクホク温まった！</gold> <aqua>(体温 +15)</aqua>"))
            }
            ItemId.TONJIRU -> {
                temperatureService.healBodyTemperature(player.uniqueId, 30.0)
                temperatureService.addWarmthBuff(player.uniqueId, 10.0, (120 * durationMultiplier).toInt(), itemId)
                temperatureService.cureSneeze(player)
                player.sendActionBar(mm.deserialize("<yellow>豚汁で芯から温まった！</yellow> <aqua>(耐寒 +10℃)</aqua>"))
            }
            ItemId.ODEN -> {
                temperatureService.healBodyTemperature(player.uniqueId, 45.0)
                healPlayer(player, 6.0 * qualityTier)
                temperatureService.addWarmthBuff(player.uniqueId, 12.0, (150 * durationMultiplier).toInt(), itemId)
                temperatureService.cureSneeze(player)
                player.sendActionBar(mm.deserialize("<gold>おでんで体力と体温が回復！</gold> <aqua>(耐寒 +12℃)</aqua>"))
            }
            ItemId.AMAZAKE -> {
                temperatureService.healBodyTemperature(player.uniqueId, 25.0)
                temperatureService.addWarmthBuff(player.uniqueId, 6.0, (90 * durationMultiplier).toInt(), itemId)
                temperatureService.cureSneeze(player)
                player.addPotionEffect(
                    PotionEffect(PotionEffectType.SPEED, (300 * durationMultiplier).toInt(), 0, false, true, true)
                )
                player.sendActionBar(mm.deserialize("<light_purple>甘酒でスッキリ！</light_purple> <green>(くしゃみ解除＆速度UP)</green>"))
            }
            ItemId.SUPREME_NABE -> {
                temperatureService.setBodyTemperature(player.uniqueId, 100.0)
                healPlayer(player, 10.0 * qualityTier)
                temperatureService.addWarmthBuff(player.uniqueId, 18.0, (240 * durationMultiplier).toInt(), itemId)
                temperatureService.cureSneeze(player)
                player.sendActionBar(mm.deserialize("<gold><bold>極上鍋で体温全快！</bold></gold> <aqua>(耐寒 +18℃)</aqua>"))
            }
            else -> Unit
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onUseWinterCoat(event: PlayerInteractEvent) {
        val hand = event.hand ?: return
        if (hand != EquipmentSlot.HAND && hand != EquipmentSlot.OFF_HAND) return
        if (event.action != Action.RIGHT_CLICK_AIR && event.action != Action.RIGHT_CLICK_BLOCK) return
        val held = event.item ?: return
        val itemId = skillService.identifyItem(held) ?: return
        if (!WinterCoatLogic.isMainCoatItem(itemId)) return

        event.isCancelled = true
        val player = event.player
        if (temperatureService.isFrozen(player.uniqueId) || isDownedProvider(player.uniqueId)) {
            player.sendActionBar(mm.deserialize("<red>行動不能中は装備を変更できません</red>"))
            return
        }

        val targetTier = WinterCoatLogic.coatTierOf(itemId) ?: return
        val inv = player.inventory
        val currentStacks = mapOf(
            ArmorSlotKind.HEAD to inv.helmet,
            ArmorSlotKind.CHEST to inv.chestplate,
            ArmorSlotKind.LEGS to inv.leggings,
            ArmorSlotKind.FEET to inv.boots
        )
        val currentIds = currentStacks.mapValues { (_, stack) -> skillService.identifyItem(stack) }
        val plan = WinterCoatLogic.planFullEquip(targetTier, currentIds)
        if (plan.alreadyEquipped) {
            player.sendActionBar(mm.deserialize("<yellow>すでに全身「${itemId.displayName}」を装着しています</yellow>"))
            return
        }

        // 手持ちの防寒着を1個消費
        if (held.amount <= 1) {
            if (hand == EquipmentSlot.HAND) inv.setItemInMainHand(null) else inv.setItemInOffHand(null)
        } else {
            held.amount -= 1
        }

        // インベントリ内に残っている付随サブパーツを整理（増殖防止）
        skillService.cleanupCompanionCoatSubParts(player, 1)
        skillService.cleanupCompanionCoatSubParts(player, 2)

        // 既存スロットの非サブパーツ（バニラ防具や旧代表防寒着）を安全に退避
        val toReturn = mutableListOf<ItemStack>()
        for (slot in plan.slotsToReturn) {
            val existing = currentStacks[slot] ?: continue
            if (!existing.type.isAir) toReturn.add(existing.clone())
        }

        // 全身4部位を装着
        inv.setHelmet(skillService.createItem(plan.piecesToEquip.getValue(ArmorSlotKind.HEAD), 1))
        inv.setChestplate(skillService.createItem(plan.piecesToEquip.getValue(ArmorSlotKind.CHEST), 1))
        inv.setLeggings(skillService.createItem(plan.piecesToEquip.getValue(ArmorSlotKind.LEGS), 1))
        inv.setBoots(skillService.createItem(plan.piecesToEquip.getValue(ArmorSlotKind.FEET), 1))

        if (toReturn.isNotEmpty()) {
            val leftovers = inv.addItem(*toReturn.toTypedArray())
            leftovers.values.forEach { player.world.dropItemNaturally(player.location, it) }
        }

        val bonus = WinterCoatLogic.totalBonusC(targetTier).toInt()
        val equipSound = if (targetTier >= 2) Sound.ITEM_ARMOR_EQUIP_CHAIN else Sound.ITEM_ARMOR_EQUIP_LEATHER
        player.playSound(player.location, equipSound, 1.0f, 1.05f)
        player.sendActionBar(
            mm.deserialize("<aqua><bold>${itemId.displayName}</bold></aqua> <green>を全身に装着しました！</green> <aqua>(耐寒 +${bonus}℃)</aqua>")
        )
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onHearthFirewoodInteract(event: PlayerInteractEntityEvent) {
        // 大囲炉裏は InteractionEntity を廃止し DialogStationController の PlayerInteractEvent（分割納品）へ一本化
        return
    }

    private fun healPlayer(player: org.bukkit.entity.Player, amount: Double) {
        val maxHp = player.getAttribute(Attribute.MAX_HEALTH)?.value ?: 20.0
        player.health = (player.health + amount).coerceAtMost(maxHp)
    }
}
