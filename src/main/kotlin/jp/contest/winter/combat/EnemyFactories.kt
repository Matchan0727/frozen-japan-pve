package jp.contest.winter.combat

import io.papermc.paper.datacomponent.DataComponentTypes
import io.papermc.paper.datacomponent.item.DyedItemColor
import jp.contest.winter.api.EnemyFactory
import jp.contest.winter.api.EnemyType
import jp.contest.winter.api.PdcKeys
import jp.contest.winter.display.bettermodel.EnemyModelDefinition
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Color
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.attribute.Attribute
import org.bukkit.entity.AbstractSkeleton
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Phantom
import org.bukkit.entity.Stray
import org.bukkit.entity.Vindicator
import org.bukkit.entity.Zombie
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import kotlin.math.ceil

/**
 * 敵の頭上ネームプレート（名前＋HP）フォーマットヘルパー。
 * 既存 BossBar #1 / #2 と競合しないよう、バニラ BossBar は増やさずカスタム名で描画する。
 */
object EnemyNameplates {
    private val mm = MiniMessage.miniMessage()

    fun formatMiniMessage(type: EnemyType, hp: Double, maxHp: Double): String {
        val maxInt = ceil(maxHp).toInt().coerceAtLeast(1)
        val hpInt = ceil(hp).toInt().coerceIn(0, maxInt)
        return when (type) {
            EnemyType.BANDIT -> "<!italic><gold>吹雪の野盗</gold> <red>♥ $hpInt/$maxInt</red>"
            EnemyType.ONI_MINION -> "<!italic><aqua>雪鬼の子分</aqua> <red>♥ $hpInt/$maxInt</red>"
            EnemyType.SNOW_ONI -> "<!italic><aqua><bold>【雪鬼】</bold></aqua> <red>♥ $hpInt/$maxInt</red>"
        }
    }

    fun applyIfChanged(entity: LivingEntity, type: EnemyType, lastPlate: String?): String {
        val maxHp = entity.getAttribute(Attribute.MAX_HEALTH)?.value ?: CombatLogic.computeBaseEnemyHp(type)
        val nextPlate = formatMiniMessage(type, entity.health, maxHp)
        if (nextPlate != lastPlate) {
            entity.customName(mm.deserialize(nextPlate))
            entity.isCustomNameVisible = true
        }
        return nextPlate
    }
}

private fun dyedArmor(material: Material, rgb: Int): ItemStack =
    ItemStack.of(material).apply {
        setData(DataComponentTypes.DYED_COLOR, DyedItemColor.dyedItemColor(Color.fromRGB(rgb)))
    }

/**
 * BetterModel 未導入・未設定時のバニラフォールバック装備を付与する。
 */
fun applyVanillaFallbackEquipment(mob: LivingEntity, type: EnemyType) {
    val eq = mob.equipment ?: return
    eq.clear()
    when (type) {
        EnemyType.BANDIT -> eq.apply {
            setItemInMainHand(ItemStack.of(Material.IRON_AXE))
            setHelmet(dyedArmor(Material.LEATHER_HELMET, 0x2C3E50))
            setChestplate(dyedArmor(Material.LEATHER_CHESTPLATE, 0x34495E))
            setBoots(dyedArmor(Material.LEATHER_BOOTS, 0x2C3E50))
            itemInMainHandDropChance = 0f
            helmetDropChance = 0f
            chestplateDropChance = 0f
            bootsDropChance = 0f
        }
        EnemyType.SNOW_ONI -> {
            val kanabo = ItemStack.of(Material.MACE).apply {
                setData(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, true)
            }
            eq.apply {
                setItemInMainHand(kanabo)
                setHelmet(ItemStack.of(Material.BLUE_ICE))
                setChestplate(dyedArmor(Material.LEATHER_CHESTPLATE, 0x38C8E8))
                setLeggings(dyedArmor(Material.LEATHER_LEGGINGS, 0x88E8FF))
                setBoots(dyedArmor(Material.LEATHER_BOOTS, 0x2898C8))
                itemInMainHandDropChance = 0f
                helmetDropChance = 0f
                chestplateDropChance = 0f
                leggingsDropChance = 0f
                bootsDropChance = 0f
            }
        }
        EnemyType.ONI_MINION -> eq.apply {
            setItemInMainHand(ItemStack.of(Material.BLUE_ICE))
            setHelmet(ItemStack.of(Material.SNOW_BLOCK))
            setChestplate(dyedArmor(Material.LEATHER_CHESTPLATE, 0xF0F8FF))
            setBoots(dyedArmor(Material.LEATHER_BOOTS, 0xF0F8FF))
            itemInMainHandDropChance = 0f
            helmetDropChance = 0f
            chestplateDropChance = 0f
            bootsDropChance = 0f
        }
    }
}

/**
 * 吹雪の野盗（`EnemyType.BANDIT`）ファクトリ。
 * 防寒装備を着せた Vindicator ベース。
 */
class BanditEnemyFactory(
    private val preSpawnModelProvider: () -> EnemyModelDefinition? = { null }
) : EnemyFactory {
    override fun spawn(location: Location, sessionId: String, difficultyScale: Double): LivingEntity {
        val world = requireNotNull(location.world) { "Bandit spawn location has no world" }
        val maxHp = (CombatBalance.BANDIT_BASE_HP * difficultyScale).coerceAtLeast(1.0)
        return world.spawn(location, Vindicator::class.java) { mob ->
            mob.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionId)
            mob.persistentDataContainer.set(PdcKeys.ENEMY_TYPE, PersistentDataType.STRING, EnemyType.BANDIT.name)
            mob.removeWhenFarAway = false
            mob.isPersistent = false
            mob.canPickupItems = false
            mob.isPatrolLeader = false
            mob.setCanJoinRaid(false)

            mob.getAttribute(Attribute.MAX_HEALTH)?.baseValue = maxHp
            mob.health = maxHp
            mob.getAttribute(Attribute.ATTACK_DAMAGE)?.baseValue = CombatBalance.BANDIT_ATTACK_DAMAGE
            mob.getAttribute(Attribute.MOVEMENT_SPEED)?.baseValue = CombatBalance.BANDIT_MOVE_SPEED
            mob.getAttribute(Attribute.FOLLOW_RANGE)?.baseValue = 80.0

            val preModel = preSpawnModelProvider()
            if (preModel != null) {
                // 初期スポーンパケット送信前に透明化＆装備空にして元モブのチラつきを防止
                mob.isInvisible = true
                mob.equipment.clear()
                preModel.entityScaleOverride?.let { scale ->
                    mob.getAttribute(Attribute.SCALE)?.baseValue = scale
                }
            } else {
                applyVanillaFallbackEquipment(mob, EnemyType.BANDIT)
            }

            EnemyNameplates.applyIfChanged(mob, EnemyType.BANDIT, null)
        }
    }
}

/**
 * アンデッド系ベースエンティティの日光燃焼を完全に無効化する。
 */
internal fun configureUndeadDaylightImmunity(entity: LivingEntity) {
    when (entity) {
        is Zombie -> entity.setShouldBurnInDay(false)
        is AbstractSkeleton -> entity.setShouldBurnInDay(false)
        is Phantom -> entity.setShouldBurnInDay(false)
    }
}

internal fun configureSnowOniEntity(
    mob: Zombie,
    sessionId: String,
    maxHp: Double,
    preModel: EnemyModelDefinition?,
    tuning: CombatTuning = CombatTuning.DEFAULT
) {
    mob.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionId)
    mob.persistentDataContainer.set(PdcKeys.ENEMY_TYPE, PersistentDataType.STRING, EnemyType.SNOW_ONI.name)
    mob.setAdult()
    mob.isSilent = true
    configureUndeadDaylightImmunity(mob)
    mob.setCanBreakDoors(false)
    mob.removeWhenFarAway = false
    mob.isPersistent = false
    mob.canPickupItems = false

    mob.getAttribute(Attribute.SCALE)?.baseValue = preModel?.entityScaleOverride ?: tuning.snowOniVanillaScale
    mob.getAttribute(Attribute.STEP_HEIGHT)?.baseValue = tuning.snowOniStepHeight
    mob.getAttribute(Attribute.MAX_HEALTH)?.baseValue = maxHp
    mob.health = maxHp
    mob.getAttribute(Attribute.ATTACK_DAMAGE)?.baseValue = tuning.snowOniAttackDamageLeftRight
    mob.getAttribute(Attribute.MOVEMENT_SPEED)?.baseValue = tuning.snowOniMoveSpeedWalk
    mob.getAttribute(Attribute.FOLLOW_RANGE)?.baseValue = 96.0
    mob.getAttribute(Attribute.KNOCKBACK_RESISTANCE)?.baseValue = 0.80

    if (preModel != null) {
        mob.isInvisible = true
        mob.equipment?.clear()
    } else {
        applyVanillaFallbackEquipment(mob, EnemyType.SNOW_ONI)
    }
}

internal fun configureOniMinionEntity(
    mob: Stray,
    sessionId: String,
    maxHp: Double,
    preModel: EnemyModelDefinition?,
    tuning: CombatTuning = CombatTuning.DEFAULT
) {
    mob.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionId)
    mob.persistentDataContainer.set(PdcKeys.ENEMY_TYPE, PersistentDataType.STRING, EnemyType.ONI_MINION.name)
    configureUndeadDaylightImmunity(mob)
    mob.removeWhenFarAway = false
    mob.isPersistent = false
    mob.canPickupItems = false

    mob.getAttribute(Attribute.SCALE)?.baseValue = preModel?.entityScaleOverride ?: 0.78
    mob.getAttribute(Attribute.MAX_HEALTH)?.baseValue = maxHp
    mob.health = maxHp
    mob.getAttribute(Attribute.ATTACK_DAMAGE)?.baseValue = tuning.oniMinionAttackDamage
    mob.getAttribute(Attribute.MOVEMENT_SPEED)?.baseValue = tuning.oniMinionMoveSpeedWalk
    mob.getAttribute(Attribute.FOLLOW_RANGE)?.baseValue = 80.0

    if (preModel != null) {
        mob.isInvisible = true
        mob.equipment?.clear()
    } else {
        applyVanillaFallbackEquipment(mob, EnemyType.ONI_MINION)
    }
}

/**
 * 第3節ボス「雪鬼」（`EnemyType.SNOW_ONI`）ファクトリ。
 * 大型化した Zombie ベース（バニラ音声完全消去・日光燃焼無効）。
 */
class SnowOniEnemyFactory(
    private val preSpawnModelProvider: () -> EnemyModelDefinition? = { null },
    private val tuningProvider: () -> CombatTuning = { CombatTuning.DEFAULT }
) : EnemyFactory {
    override fun spawn(location: Location, sessionId: String, difficultyScale: Double): LivingEntity {
        val world = requireNotNull(location.world) { "SnowOni spawn location has no world" }
        val maxHp = (CombatBalance.SNOW_ONI_BASE_HP * difficultyScale).coerceAtLeast(1.0)
        return world.spawn(location, Zombie::class.java) { mob ->
            configureSnowOniEntity(mob, sessionId, maxHp, preSpawnModelProvider(), tuningProvider())
            EnemyNameplates.applyIfChanged(mob, EnemyType.SNOW_ONI, null)
        }
    }
}

/**
 * 雪鬼の子分（`EnemyType.ONI_MINION`）ファクトリ。
 * 小型・高速の Stray ベース。近接武器（青い氷）を持たせて拠点突撃型にする。
 */
class OniMinionEnemyFactory(
    private val preSpawnModelProvider: () -> EnemyModelDefinition? = { null },
    private val tuningProvider: () -> CombatTuning = { CombatTuning.DEFAULT }
) : EnemyFactory {
    override fun spawn(location: Location, sessionId: String, difficultyScale: Double): LivingEntity {
        val world = requireNotNull(location.world) { "OniMinion spawn location has no world" }
        val maxHp = (CombatBalance.ONI_MINION_BASE_HP * difficultyScale).coerceAtLeast(1.0)
        return world.spawn(location, Stray::class.java) { mob ->
            configureOniMinionEntity(mob, sessionId, maxHp, preSpawnModelProvider(), tuningProvider())
            EnemyNameplates.applyIfChanged(mob, EnemyType.ONI_MINION, null)
        }
    }
}
