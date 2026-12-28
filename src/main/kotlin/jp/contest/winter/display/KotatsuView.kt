package jp.contest.winter.display

import jp.contest.winter.core.nearParticle

import jp.contest.winter.api.PdcKeys
import jp.contest.winter.combat.KotatsuTrapBalance
import jp.contest.winter.combat.KotatsuTrapState
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Bukkit
import org.bukkit.Color
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.Particle
import org.bukkit.Sound
import org.bukkit.World
import org.bukkit.entity.BlockDisplay
import org.bukkit.entity.Display
import org.bukkit.entity.Interaction
import org.bukkit.entity.ItemDisplay
import org.bukkit.entity.TextDisplay
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import org.bukkit.util.Transformation
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.UUID

/**
 * 魔性のこたつトラップの見た目（和風こたつ + みかん + Interaction + 頭上 TextDisplay）。
 * 状態は [KotatsuTrapState] に分離し、4ワールド切替時は despawn → spawn で再描画する。
 */
class KotatsuView(
    val trapId: String
) {
    companion object {
        val KEY_KOTATSU_TRAP_ID: NamespacedKey = NamespacedKey(PdcKeys.NAMESPACE, "winter_kotatsu_trap_id")
    }

    private val mm = MiniMessage.miniMessage()

    private val entityIds = mutableListOf<UUID>()
    private var textDisplayId: UUID? = null
    private var textDisplayRef: TextDisplay? = null
    private var lastRenderedKey: String = ""

    fun spawn(world: World, sessionId: String, state: KotatsuTrapState) {
        despawn()
        val baseLoc = state.anchor.toLocation(world)
        baseLoc.chunk.load(true)

        if (PropModels.enabled) {
            // 布団・天板・お盆のみかんと湯のみまで1つのモデル
            val model = PropModels.spawn(baseLoc, "kotatsu", sessionId) { tagEntity(it, sessionId) }
            entityIds.add(model.uniqueId)
        } else {
            // 1. 赤い掛け布団
            val futon = world.spawn(baseLoc, BlockDisplay::class.java) { display ->
                display.block = Material.RED_WOOL.createBlockData()
                display.transformation = Transformation(
                    Vector3f(-0.775f, 0.0f, -0.775f),
                    Quaternionf(),
                    Vector3f(1.55f, 0.42f, 1.55f),
                    Quaternionf()
                )
                display.isPersistent = false
                tagEntity(display, sessionId)
            }
            entityIds.add(futon.uniqueId)

            // 2. 木製天板
            val tabletop = world.spawn(baseLoc, BlockDisplay::class.java) { display ->
                display.block = Material.OAK_PLANKS.createBlockData()
                display.transformation = Transformation(
                    Vector3f(-0.64f, 0.42f, -0.64f),
                    Quaternionf(),
                    Vector3f(1.28f, 0.14f, 1.28f),
                    Quaternionf()
                )
                display.isPersistent = false
                tagEntity(display, sessionId)
            }
            entityIds.add(tabletop.uniqueId)

            // 3. お盆
            val tray = world.spawn(baseLoc, BlockDisplay::class.java) { display ->
                display.block = Material.DARK_OAK_SLAB.createBlockData()
                display.transformation = Transformation(
                    Vector3f(-0.21f, 0.56f, -0.21f),
                    Quaternionf(),
                    Vector3f(0.42f, 0.05f, 0.42f),
                    Quaternionf()
                )
                display.isPersistent = false
                tagEntity(display, sessionId)
            }
            entityIds.add(tray.uniqueId)

            // 4. 天板上の「みかん」
            val mikan = world.spawn(baseLoc.clone().add(0.0, 0.68, 0.0), ItemDisplay::class.java) { display ->
                display.setItemStack(ItemStack.of(Material.PUMPKIN))
                display.transformation = Transformation(
                    Vector3f(0f, 0f, 0f),
                    Quaternionf(),
                    Vector3f(0.26f, 0.26f, 0.26f),
                    Quaternionf()
                )
                display.isPersistent = false
                tagEntity(display, sessionId)
            }
            entityIds.add(mikan.uniqueId)
        }

        // 5. 操作・当たり判定
        val interaction = world.spawn(baseLoc, Interaction::class.java) { entity ->
            entity.interactionWidth = 1.6f
            entity.interactionHeight = 0.8f
            entity.isResponsive = true
            entity.isPersistent = false
            tagEntity(entity, sessionId)
        }
        entityIds.add(interaction.uniqueId)

        // 6. 頭上ステータスプレート（背景透過・VERTICAL・ダーティ更新）
        val textLoc = baseLoc.clone().add(0.0, 1.45, 0.0)
        val initialComp = buildPlateComponent(state)
        val textDisplay = world.spawn(textLoc, TextDisplay::class.java) { display ->
            display.text(initialComp)
            display.backgroundColor = Color.fromARGB(0, 0, 0, 0)
            display.billboard = Display.Billboard.VERTICAL
            display.viewRange = 1.2f
            display.isShadowed = true
            display.isPersistent = false
            tagEntity(display, sessionId)
        }
        textDisplayId = textDisplay.uniqueId
        textDisplayRef = textDisplay
        entityIds.add(textDisplay.uniqueId)
        lastRenderedKey = state.renderDirtyKey()
    }

    fun updateStatusIfDirty(state: KotatsuTrapState) {
        val nextKey = state.renderDirtyKey()
        if (nextKey == lastRenderedKey) return
        val display = textDisplayRef?.takeIf { it.isValid }
            ?: textDisplayId?.let { Bukkit.getEntity(it) as? TextDisplay }
            ?: return
        textDisplayRef = display
        lastRenderedKey = nextKey
        display.text(buildPlateComponent(state))
    }

    fun spawnWarmthParticles(world: World, state: KotatsuTrapState) {
        val loc = state.anchor.toLocation(world).add(0.0, 0.55, 0.0)
        world.nearParticle(Particle.CAMPFIRE_COSY_SMOKE, loc, 1, 0.35, 0.12, 0.35, 0.008)
        world.nearParticle(Particle.FLAME, loc, 2, 0.45, 0.15, 0.45, 0.005)
    }

    fun playExpireEffects(world: World, state: KotatsuTrapState, destroyedByOni: Boolean) {
        val loc = state.anchor.toLocation(world).add(0.0, 0.45, 0.0)
        if (destroyedByOni) {
            world.nearParticle(
                Particle.BLOCK,
                loc,
                28,
                0.7,
                0.5,
                0.7,
                0.15,
                Material.RED_WOOL.createBlockData()
            )
            world.nearParticle(
                Particle.BLOCK,
                loc,
                18,
                0.6,
                0.5,
                0.6,
                0.12,
                Material.OAK_PLANKS.createBlockData()
            )
            world.nearParticle(Particle.EXPLOSION, loc, 1, 0.1, 0.1, 0.1, 0.0)
            world.playSound(loc, Sound.ENTITY_ZOMBIE_BREAK_WOODEN_DOOR, 1.0f, 0.75f)
            world.playSound(loc, Sound.BLOCK_WOOL_BREAK, 1.0f, 0.8f)
        } else {
            world.nearParticle(
                Particle.BLOCK,
                loc,
                18,
                0.55,
                0.35,
                0.55,
                0.08,
                Material.RED_WOOL.createBlockData()
            )
            world.nearParticle(Particle.CLOUD, loc, 8, 0.45, 0.25, 0.45, 0.02)
            world.playSound(loc, Sound.BLOCK_WOOL_BREAK, 0.9f, 1.0f)
        }
    }

    fun despawn() {
        textDisplayRef?.remove()
        textDisplayRef = null
        textDisplayId = null
        for (id in entityIds) {
            Bukkit.getEntity(id)?.remove()
        }
        entityIds.clear()
        lastRenderedKey = ""
    }

    private fun tagEntity(entity: org.bukkit.entity.Entity, sessionId: String) {
        entity.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionId)
        entity.persistentDataContainer.set(KEY_KOTATSU_TRAP_ID, PersistentDataType.STRING, trapId)
    }

    private fun buildPlateComponent(state: KotatsuTrapState): Component =
        Component.empty()
            .append(mm.deserialize("<red><bold>【魔性のこたつ】</bold></red>\n"))
            .append(
                mm.deserialize(
                    "<gold>残り <white>${state.remainingSeconds()}秒</white> / " +
                        "耐久 <yellow>${state.remainingDurability}/${KotatsuTrapBalance.MAX_TOTAL_CAPTURES}</yellow></gold>\n"
                )
            )
            .append(
                mm.deserialize(
                    "<aqua>寝落ち中: <white>${state.sleepingEnemies.size}/${KotatsuTrapBalance.MAX_SLEEPING_PER_TRAP}体</white></aqua>"
                )
            )
}
