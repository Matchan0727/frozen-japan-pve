package jp.contest.winter.display

import jp.contest.winter.api.BlockPos
import jp.contest.winter.api.PdcKeys
import jp.contest.winter.world.VehicleBalance
import jp.contest.winter.world.VehiclePhysicsLogic
import jp.contest.winter.world.VehicleState
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Bukkit
import org.bukkit.Color
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.World
import org.bukkit.block.data.type.Light
import org.bukkit.entity.BlockDisplay
import org.bukkit.entity.Display
import org.bukkit.entity.Entity
import org.bukkit.entity.Interaction
import org.bukkit.entity.ItemDisplay
import org.bukkit.entity.TextDisplay
import org.bukkit.persistence.PersistentDataType
import org.bukkit.util.Transformation
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.UUID
import kotlin.math.abs

/**
 * 雪上軽トラ／除雪バギー用 PDC キー定数。
 * 全エンティティに PdcKeys.SESSION_ID も必ず付与する。
 */
object VehiclePdcKeys {
    val VEHICLE_ID: NamespacedKey = NamespacedKey(PdcKeys.NAMESPACE, "winter_vehicle_id")
    val VEHICLE_PART: NamespacedKey = NamespacedKey(PdcKeys.NAMESPACE, "winter_vehicle_part")
    const val PART_DRIVER = "DRIVER"
    const val PART_CARGO = "CARGO"
    const val PART_MODEL = "MODEL"
    const val PART_SEAT = "SEAT"
    const val PART_PASSENGER_SEAT = "PASSENGER_SEAT"
    const val PART_LABEL = "LABEL"
}

/**
 * 雪上軽トラ／除雪バギーの複合 DisplayEntity ビュー。
 * - 操縦席用不可視ベースエンティティ（TextDisplay seat）
 * - 軽トラ風複合 BlockDisplay（ローカル静的 Transformation + Display 自体の yaw/teleportDuration 補間）
 * - 運転席・荷台の2つの InteractionEntity
 * - 頭上ステータス TextDisplay（速度・荷台積載数・操作ヒント・ダーティ更新）
 * - 夜間走行用の軽量一時 LIGHT ブロック管理（AIR のみ置換し移動/降車/削除時に必ず戻す）
 *
 * 重要: 静止中のパーツに毎tick `interpolationDelay = 0` を送るとクライアント側で
 * スポーン時補間（Identity -> Target）が再再生され振動・拡大縮小ループを起こすため、
 * 各パーツは `interpolationDuration = 0` の静的ローカル変換で生成し、座標・向き変化時のみ
 * `teleport(poseLoc)`（`teleportDuration = 2`）で同期する。
 */
class VehicleView(
    val vehicleId: String,
    private val rollback: jp.contest.winter.world.WorldBlockRollbackService
) {
    private data class PartSpec(
        val id: String,
        val material: Material,
        val offset: Vector3f,
        val scale: Vector3f,
        val brightness: Display.Brightness? = null
    )

    private val mm = MiniMessage.miniMessage()
    private val allEntityIds = mutableListOf<UUID>()
    private val partEntities = linkedMapOf<String, Display>()
    private var cargoCrateRef: Display? = null
    private var cargoCrateId: UUID? = null
    private var lastSyncedCargoSlots: Int = 0
    private var seatRef: TextDisplay? = null
    private var seatId: UUID? = null
    private var passengerSeatRef: TextDisplay? = null
    private var passengerSeatId: UUID? = null
    private var driverInteractionRef: Interaction? = null
    private var driverInteractionId: UUID? = null
    private var cargoInteractionRef: Interaction? = null
    private var cargoInteractionId: UUID? = null
    private var labelRef: TextDisplay? = null
    private var labelId: UUID? = null
    private var lastRenderedKey: String = ""
    private var activeHeadlightPos: Pair<String, BlockPos>? = null

    private var lastSyncedX: Double = Double.NaN
    private var lastSyncedY: Double = Double.NaN
    private var lastSyncedZ: Double = Double.NaN
    private var lastSyncedYaw: Float = Float.NaN
    private var lastSessionId: String = ""

    private val bodyParts: List<PartSpec> = listOf(
        // 除雪フロントバンパー（ブレード＋警戒帯）
        PartSpec("plow_blade", Material.IRON_BLOCK, Vector3f(0f, 0.34f, 1.38f), Vector3f(1.52f, 0.42f, 0.14f)),
        PartSpec("plow_stripe", Material.YELLOW_CONCRETE, Vector3f(0f, 0.56f, 1.37f), Vector3f(1.50f, 0.10f, 0.12f)),
        PartSpec("plow_arm_l", Material.POLISHED_BLACKSTONE, Vector3f(0.45f, 0.32f, 1.18f), Vector3f(0.14f, 0.14f, 0.34f)),
        PartSpec("plow_arm_r", Material.POLISHED_BLACKSTONE, Vector3f(-0.45f, 0.32f, 1.18f), Vector3f(0.14f, 0.14f, 0.34f)),

        // 車台フレーム
        PartSpec("chassis", Material.POLISHED_BLACKSTONE, Vector3f(0f, 0.36f, 0f), Vector3f(1.24f, 0.22f, 2.28f)),

        // キャビン（軽トラらしい白い角張りボディ）
        PartSpec("hood", Material.WHITE_CONCRETE, Vector3f(0f, 0.66f, 0.80f), Vector3f(1.28f, 0.42f, 0.72f)),
        PartSpec("cab_floor", Material.GRAY_CONCRETE, Vector3f(0f, 0.50f, 0.42f), Vector3f(1.26f, 0.12f, 0.96f)),
        PartSpec("cab_back", Material.WHITE_CONCRETE, Vector3f(0f, 1.05f, 0.02f), Vector3f(1.28f, 0.96f, 0.12f)),
        PartSpec("cab_roof", Material.WHITE_CONCRETE, Vector3f(0f, 1.56f, 0.34f), Vector3f(1.30f, 0.12f, 0.82f)),
        PartSpec("windshield", Material.LIGHT_BLUE_STAINED_GLASS, Vector3f(0f, 1.18f, 0.74f), Vector3f(1.16f, 0.60f, 0.08f)),
        PartSpec("pillar_l", Material.WHITE_CONCRETE, Vector3f(0.60f, 1.18f, 0.72f), Vector3f(0.10f, 0.64f, 0.12f)),
        PartSpec("pillar_r", Material.WHITE_CONCRETE, Vector3f(-0.60f, 1.18f, 0.72f), Vector3f(0.10f, 0.64f, 0.12f)),

        // ヘッドライト（発光）＆テールランプ
        PartSpec(
            "headlight_l",
            Material.OCHRE_FROGLIGHT,
            Vector3f(0.46f, 0.66f, 1.16f),
            Vector3f(0.24f, 0.18f, 0.06f),
            brightness = Display.Brightness(15, 15)
        ),
        PartSpec(
            "headlight_r",
            Material.OCHRE_FROGLIGHT,
            Vector3f(-0.46f, 0.66f, 1.16f),
            Vector3f(0.24f, 0.18f, 0.06f),
            brightness = Display.Brightness(15, 15)
        ),
        PartSpec(
            "taillight_l",
            Material.REDSTONE_BLOCK,
            Vector3f(0.48f, 0.56f, -1.18f),
            Vector3f(0.22f, 0.14f, 0.06f),
            brightness = Display.Brightness(12, 12)
        ),
        PartSpec(
            "taillight_r",
            Material.REDSTONE_BLOCK,
            Vector3f(-0.48f, 0.56f, -1.18f),
            Vector3f(0.22f, 0.14f, 0.06f),
            brightness = Display.Brightness(12, 12)
        ),

        // 荷台（床・左右アオリ・後アオリ）
        PartSpec("bed_floor", Material.SMOOTH_STONE, Vector3f(0f, 0.52f, -0.60f), Vector3f(1.34f, 0.12f, 1.14f)),
        PartSpec("bed_side_l", Material.WHITE_CONCRETE, Vector3f(0.64f, 0.74f, -0.60f), Vector3f(0.10f, 0.34f, 1.14f)),
        PartSpec("bed_side_r", Material.WHITE_CONCRETE, Vector3f(-0.64f, 0.74f, -0.60f), Vector3f(0.10f, 0.34f, 1.14f)),
        PartSpec("bed_back", Material.WHITE_CONCRETE, Vector3f(0f, 0.74f, -1.14f), Vector3f(1.36f, 0.34f, 0.10f)),

        // タイヤ×4＋ホイール×4
        PartSpec("tire_fl", Material.BLACK_CONCRETE, Vector3f(0.64f, 0.28f, 0.72f), Vector3f(0.26f, 0.54f, 0.54f)),
        PartSpec("tire_fr", Material.BLACK_CONCRETE, Vector3f(-0.64f, 0.28f, 0.72f), Vector3f(0.26f, 0.54f, 0.54f)),
        PartSpec("tire_rl", Material.BLACK_CONCRETE, Vector3f(0.64f, 0.28f, -0.68f), Vector3f(0.26f, 0.54f, 0.54f)),
        PartSpec("tire_rr", Material.BLACK_CONCRETE, Vector3f(-0.64f, 0.28f, -0.68f), Vector3f(0.26f, 0.54f, 0.54f)),
        PartSpec("hub_fl", Material.IRON_BLOCK, Vector3f(0.75f, 0.28f, 0.72f), Vector3f(0.08f, 0.24f, 0.24f)),
        PartSpec("hub_fr", Material.IRON_BLOCK, Vector3f(-0.75f, 0.28f, 0.72f), Vector3f(0.08f, 0.24f, 0.24f)),
        PartSpec("hub_rl", Material.IRON_BLOCK, Vector3f(0.75f, 0.28f, -0.68f), Vector3f(0.08f, 0.24f, 0.24f)),
        PartSpec("hub_rr", Material.IRON_BLOCK, Vector3f(-0.75f, 0.28f, -0.68f), Vector3f(0.08f, 0.24f, 0.24f))
    )

    fun spawn(world: World, sessionId: String, state: VehicleState) {
        despawn()
        lastSessionId = sessionId
        val poseLoc = Location(world, state.x, state.y, state.z, state.yaw, 0f)
        poseLoc.chunk.load(true)

        // 1. 運転席（左）・助手席（右）用不可視ベースエンティティ
        val driverSeatLoc = computeSeatLocation(world, state, isPassenger = false)
        val seat = world.spawn(driverSeatLoc, TextDisplay::class.java) { td ->
            td.viewRange = 0.0f
            td.teleportDuration = 2
            td.isPersistent = false
            tagEntity(td, sessionId, VehiclePdcKeys.PART_SEAT)
        }
        seatRef = seat
        seatId = seat.uniqueId
        allEntityIds.add(seat.uniqueId)

        val passengerSeatLoc = computeSeatLocation(world, state, isPassenger = true)
        val passengerSeat = world.spawn(passengerSeatLoc, TextDisplay::class.java) { td ->
            td.viewRange = 0.0f
            td.teleportDuration = 2
            td.isPersistent = false
            tagEntity(td, sessionId, VehiclePdcKeys.PART_PASSENGER_SEAT)
        }
        passengerSeatRef = passengerSeat
        passengerSeatId = passengerSeat.uniqueId
        allEntityIds.add(passengerSeat.uniqueId)

        // 2. 複合 BlockDisplay パーツ（Billboard.FIXED + 静的ローカル Transformation）
        if (PropModels.enabled) {
            // 車体・前面の排雪板・タイヤまで1モデル。灯火だけ自発光の別モデル
            for ((part, model) in listOf("body" to "kei_truck", "lights" to "truck_lights")) {
                val display = PropModels.spawn(poseLoc, model, sessionId) { display ->
                    display.teleportDuration = 2
                    if (part == "lights") display.brightness = Display.Brightness(15, 15)
                    tagEntity(display, sessionId, VehiclePdcKeys.PART_MODEL)
                }
                partEntities[part] = display
                allEntityIds.add(display.uniqueId)
            }
        } else for (spec in bodyParts) {
            val bd = world.spawn(poseLoc, BlockDisplay::class.java) { display ->
                display.block = spec.material.createBlockData()
                display.billboard = Display.Billboard.FIXED
                display.interpolationDuration = 0
                display.teleportDuration = 2
                display.isPersistent = false
                if (spec.brightness != null) {
                    display.brightness = spec.brightness
                }
                display.transformation = staticLocalTransform(spec.offset, spec.scale)
                tagEntity(display, sessionId, VehiclePdcKeys.PART_MODEL)
            }
            partEntities[spec.id] = bd
            allEntityIds.add(bd.uniqueId)
        }

        // 3. 運転席＆荷台 InteractionEntity
        val (fx, fz) = VehiclePhysicsLogic.forwardVectorXZ(state.yaw)
        val driverLoc = Location(world, state.x + fx * 0.48, state.y, state.z + fz * 0.48, 0f, 0f)
        val driverInteraction = world.spawn(driverLoc, Interaction::class.java) { entity ->
            entity.interactionWidth = 1.35f
            entity.interactionHeight = 1.55f
            entity.isResponsive = true
            entity.isPersistent = false
            tagEntity(entity, sessionId, VehiclePdcKeys.PART_DRIVER)
        }
        driverInteractionRef = driverInteraction
        driverInteractionId = driverInteraction.uniqueId
        allEntityIds.add(driverInteraction.uniqueId)

        val cargoLoc = Location(world, state.x - fx * 0.68, state.y, state.z - fz * 0.68, 0f, 0f)
        val cargoInteraction = world.spawn(cargoLoc, Interaction::class.java) { entity ->
            entity.interactionWidth = 1.35f
            entity.interactionHeight = 1.25f
            entity.isResponsive = true
            entity.isPersistent = false
            tagEntity(entity, sessionId, VehiclePdcKeys.PART_CARGO)
        }
        cargoInteractionRef = cargoInteraction
        cargoInteractionId = cargoInteraction.uniqueId
        allEntityIds.add(cargoInteraction.uniqueId)

        // 4. 頭上ステータス TextDisplay
        val initialComp = buildPlateComponent(state)
        val label = world.spawn(Location(world, state.x, state.y + 2.05, state.z, 0f, 0f), TextDisplay::class.java) { td ->
            td.text(initialComp)
            td.backgroundColor = Color.fromARGB(0, 0, 0, 0)
            td.billboard = Display.Billboard.VERTICAL
            td.viewRange = 1.35f
            td.isShadowed = true
            td.teleportDuration = 2
            td.isPersistent = false
            tagEntity(td, sessionId, VehiclePdcKeys.PART_LABEL)
        }
        labelRef = label
        labelId = label.uniqueId
        allEntityIds.add(label.uniqueId)
        lastRenderedKey = state.renderDirtyKey()

        lastSyncedX = state.x
        lastSyncedY = state.y
        lastSyncedZ = state.z
        lastSyncedYaw = state.yaw

        // 5. 荷台積載ボックス（積載がある時のみ生成）
        syncCargoDisplay(world, sessionId, state)
    }

    /**
     * 共有 2tick ループから呼び出し、座標・向きが変化した時のみ全パーツを teleportDuration 補間で同期する。
     */
    fun syncTransform(world: World, state: VehicleState) {
        val posChanged = abs(state.x - lastSyncedX) > 1.0e-5 ||
            abs(state.y - lastSyncedY) > 1.0e-5 ||
            abs(state.z - lastSyncedZ) > 1.0e-5
        val yawChanged = lastSyncedYaw.isNaN() ||
            abs(VehiclePhysicsLogic.normalizeYaw(state.yaw - lastSyncedYaw)) > 1.0e-3f

        if (posChanged || yawChanged) {
            lastSyncedX = state.x
            lastSyncedY = state.y
            lastSyncedZ = state.z
            lastSyncedYaw = state.yaw

            val poseLoc = Location(world, state.x, state.y, state.z, state.yaw, 0f)

            // Paper 26.3 では同一ワールドの teleport はデフォルトで乗客を保持する
            val seat = getSeatEntity()
            if (seat != null && seat.world == world) {
                seat.teleport(computeSeatLocation(world, state, isPassenger = false))
            }
            val passengerSeat = getPassengerSeatEntity()
            if (passengerSeat != null && passengerSeat.world == world) {
                passengerSeat.teleport(computeSeatLocation(world, state, isPassenger = true))
            }

            // 複合 BlockDisplay は位置・向きのみ teleport（interpolationDelay/transformation は触らない）
            for (bd in partEntities.values) {
                if (bd.isValid && bd.world == world) {
                    bd.teleport(poseLoc)
                }
            }

            // 荷台ボックス（積載時のみ存在）
            val crate = cargoCrateRef?.takeIf { it.isValid }
                ?: cargoCrateId?.let { Bukkit.getEntity(it) as? Display }
            if (crate != null && crate.world == world) {
                cargoCrateRef = crate
                crate.teleport(poseLoc)
            }

            // Interaction 同期
            val (fx, fz) = VehiclePhysicsLogic.forwardVectorXZ(state.yaw)
            val driverInt = driverInteractionRef?.takeIf { it.isValid }
                ?: driverInteractionId?.let { Bukkit.getEntity(it) as? Interaction }
            if (driverInt != null && driverInt.world == world) {
                driverInteractionRef = driverInt
                driverInt.teleport(Location(world, state.x + fx * 0.48, state.y, state.z + fz * 0.48, 0f, 0f))
            }

            val cargoInt = cargoInteractionRef?.takeIf { it.isValid }
                ?: cargoInteractionId?.let { Bukkit.getEntity(it) as? Interaction }
            if (cargoInt != null && cargoInt.world == world) {
                cargoInteractionRef = cargoInt
                cargoInt.teleport(Location(world, state.x - fx * 0.68, state.y, state.z - fz * 0.68, 0f, 0f))
            }

            // 頭上 TextDisplay 移動
            if (posChanged) {
                val td = labelRef?.takeIf { it.isValid }
                    ?: labelId?.let { Bukkit.getEntity(it) as? TextDisplay }
                if (td != null && td.world == world) {
                    labelRef = td
                    td.teleport(Location(world, state.x, state.y + 2.05, state.z, 0f, 0f))
                }
            }
        }

        if (state.cargoUsedSlots() != lastSyncedCargoSlots) {
            syncCargoDisplay(world, lastSessionId, state)
        }
        updateLabelIfDirty(state)
    }

    /**
     * 荷台の使用スロット数に応じて荷物ボックスをオンデマンド生成・更新・破棄する（空の時は spawn しない）。
     */
    fun syncCargoDisplay(world: World, sessionId: String, state: VehicleState) {
        updateLabelIfDirty(state)
        val usedSlots = state.cargoUsedSlots()
        if (usedSlots <= 0) {
            cargoCrateRef?.remove()
            cargoCrateId?.let { id ->
                Bukkit.getEntity(id)?.remove()
                allEntityIds.remove(id)
            }
            cargoCrateRef = null
            cargoCrateId = null
            lastSyncedCargoSlots = 0
            return
        }

        val fillRatio = (usedSlots.toFloat() / VehicleBalance.CARGO_INVENTORY_SIZE.toFloat()).coerceIn(0f, 1f)
        val s = 0.45f + fillRatio * 0.40f
        val crateScale = Vector3f(0.85f * s + 0.15f, 0.58f * s + 0.12f, 0.85f * s + 0.15f)
        val yOffset = 0.58f + crateScale.y * 0.5f
        val tf = staticLocalTransform(Vector3f(0f, yOffset, -0.60f), crateScale)

        // 荷台の床(10px)を動かさず、積載量で荷の高さだけを変える
        val loadHeight = 0.6f + 0.4f * fillRatio
        val loadTf = PropModels.transform(
            Vector3f(0f, BED_FLOOR_Y * (1f - loadHeight), 0f), scale = Vector3f(1f, loadHeight, 1f)
        )

        val existing = cargoCrateRef?.takeIf { it.isValid }
            ?: cargoCrateId?.let { Bukkit.getEntity(it) as? Display }
        if (existing == null || existing.world != world) {
            cargoCrateRef?.remove()
            cargoCrateId?.let { allEntityIds.remove(it) }
            val poseLoc = Location(world, state.x, state.y, state.z, state.yaw, 0f)
            val crate: Display = if (PropModels.enabled) {
                // 木箱・薪束・俵袋
                PropModels.spawn(poseLoc, "truck_load", sessionId, loadTf) { display ->
                    display.teleportDuration = 2
                    tagEntity(display, sessionId, VehiclePdcKeys.PART_MODEL)
                }
            } else world.spawn(poseLoc, BlockDisplay::class.java) { display ->
                display.block = Material.BARREL.createBlockData()
                display.billboard = Display.Billboard.FIXED
                display.interpolationDuration = 0
                display.teleportDuration = 2
                display.isPersistent = false
                display.transformation = tf
                tagEntity(display, sessionId, VehiclePdcKeys.PART_MODEL)
            }
            cargoCrateRef = crate
            cargoCrateId = crate.uniqueId
            allEntityIds.add(crate.uniqueId)
            lastSyncedCargoSlots = usedSlots
        } else if (usedSlots != lastSyncedCargoSlots) {
            existing.interpolationDuration = 0
            existing.transformation = if (existing is ItemDisplay) loadTf else tf
            cargoCrateRef = existing
            lastSyncedCargoSlots = usedSlots
        }
    }

    fun updateLabelIfDirty(state: VehicleState) {
        val key = state.renderDirtyKey()
        if (key == lastRenderedKey) return
        val td = labelRef?.takeIf { it.isValid }
            ?: labelId?.let { Bukkit.getEntity(it) as? TextDisplay }
            ?: return
        labelRef = td
        lastRenderedKey = key
        td.text(buildPlateComponent(state))
    }

    /**
     * 夜間視認補助の軽量一時 LIGHT ブロックを更新（AIR のみ置換・移動時に必ず復元）。
     */
    fun updateHeadlight(world: World, state: VehicleState, enabled: Boolean) {
        if (!enabled) {
            clearHeadlight()
            return
        }
        val (fx, fz) = VehiclePhysicsLogic.forwardVectorXZ(state.yaw)
        val targetPos = BlockPos(
            x = kotlin.math.floor(state.x + fx * 3.5).toInt(),
            y = kotlin.math.floor(state.y + 1.0).toInt(),
            z = kotlin.math.floor(state.z + fz * 3.5).toInt()
        )
        val key = world.name to targetPos
        if (activeHeadlightPos == key) return

        clearHeadlight()
        if (targetPos.y !in world.minHeight until world.maxHeight) return
        val block = world.getBlockAt(targetPos.x, targetPos.y, targetPos.z)
        if (block.type != Material.AIR) return
        val lightData = (Material.LIGHT.createBlockData() as Light).apply {
            level = 13
        }
        rollback.beforeReplace(block)
        block.setBlockData(lightData, false)
        activeHeadlightPos = key
    }

    fun clearHeadlight() {
        val (worldName, pos) = activeHeadlightPos ?: return
        activeHeadlightPos = null
        val world = Bukkit.getWorld(worldName) ?: return
        if (pos.y !in world.minHeight until world.maxHeight) return
        val block = world.getBlockAt(pos.x, pos.y, pos.z)
        if (block.type == Material.LIGHT) {
            rollback.beforeReplace(block)
            block.setType(Material.AIR, false)
        }
    }

    fun getSeatEntity(): TextDisplay? =
        seatRef?.takeIf { it.isValid } ?: seatId?.let { Bukkit.getEntity(it) as? TextDisplay }

    fun getPassengerSeatEntity(): TextDisplay? =
        passengerSeatRef?.takeIf { it.isValid } ?: passengerSeatId?.let { Bukkit.getEntity(it) as? TextDisplay }

    fun despawn() {
        clearHeadlight()
        seatRef?.eject()
        seatRef = null
        seatId = null
        passengerSeatRef?.eject()
        passengerSeatRef = null
        passengerSeatId = null
        driverInteractionRef = null
        driverInteractionId = null
        cargoInteractionRef = null
        cargoInteractionId = null
        cargoCrateRef = null
        cargoCrateId = null
        lastSyncedCargoSlots = 0
        labelRef = null
        labelId = null
        partEntities.clear()
        for (id in allEntityIds) {
            Bukkit.getEntity(id)?.remove()
        }
        allEntityIds.clear()
        lastRenderedKey = ""
        lastSyncedX = Double.NaN
        lastSyncedY = Double.NaN
        lastSyncedZ = Double.NaN
        lastSyncedYaw = Float.NaN
        lastSessionId = ""
    }

    private fun computeSeatLocation(world: World, state: VehicleState, isPassenger: Boolean): Location {
        val (fx, fz) = VehiclePhysicsLogic.forwardVectorXZ(state.yaw)
        val rx = -fz
        val rz = fx
        val lat = if (isPassenger) SEAT_LATERAL_OFFSET else -SEAT_LATERAL_OFFSET
        return Location(
            world,
            state.x + fx * SEAT_FORWARD_OFFSET + rx * lat,
            state.y + SEAT_Y_OFFSET,
            state.z + fz * SEAT_FORWARD_OFFSET + rz * lat,
            state.yaw,
            0f
        )
    }

    private fun staticLocalTransform(offset: Vector3f, scale: Vector3f): Transformation =
        Transformation(
            Vector3f(offset.x - scale.x * 0.5f, offset.y - scale.y * 0.5f, offset.z - scale.z * 0.5f),
            Quaternionf(),
            Vector3f(scale),
            Quaternionf()
        )

    private fun tagEntity(entity: Entity, sessionId: String, part: String) {
        entity.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionId)
        entity.persistentDataContainer.set(VehiclePdcKeys.VEHICLE_ID, PersistentDataType.STRING, vehicleId)
        entity.persistentDataContainer.set(VehiclePdcKeys.VEHICLE_PART, PersistentDataType.STRING, part)
    }

    private fun buildPlateComponent(state: VehicleState): Component {
        val usedSlots = state.cargoUsedSlots()
        val statusLine = if (state.hasOccupants()) {
            "<white>${state.speedKmh()} km/h</white> <gray>| 乗車 ${state.occupantCount()}/2 |</gray> <aqua>防寒 +${VehicleBalance.CABIN_WARMTH_BONUS_C.toInt()}℃</aqua>"
        } else {
            "<gray>駐車中 | キャビン:乗車(2人乗り) / 荷台:倉庫</gray>"
        }
        return Component.empty()
            .append(mm.deserialize("<aqua><bold>【雪上軽トラ】</bold></aqua> <yellow>荷台 $usedSlots/${VehicleBalance.CARGO_INVENTORY_SIZE}枠</yellow>\n"))
            .append(mm.deserialize(statusLine))
    }

    companion object {
        private const val SEAT_FORWARD_OFFSET = 0.35
        private const val SEAT_LATERAL_OFFSET = 0.32
        private const val SEAT_Y_OFFSET = 0.52
        private const val BED_FLOOR_Y = 0.625f
    }
}
