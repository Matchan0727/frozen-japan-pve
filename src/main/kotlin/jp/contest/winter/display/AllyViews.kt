package jp.contest.winter.display

import jp.contest.winter.display.bettermodel.PropModelDefinition
import jp.contest.winter.display.bettermodel.ModelBridge
import com.destroystokyo.paper.entity.ai.VanillaGoal
import jp.contest.winter.api.PdcKeys
import jp.contest.winter.combat.AllyState
import jp.contest.winter.combat.AllyType
import jp.contest.winter.ui.hud.UiGlyphs
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Bukkit
import org.bukkit.Color
import org.bukkit.DyeColor
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.World
import org.bukkit.attribute.Attribute
import org.bukkit.entity.BlockDisplay
import org.bukkit.entity.Display
import org.bukkit.entity.Entity
import org.bukkit.entity.Interaction
import org.bukkit.entity.ItemDisplay
import org.bukkit.entity.Snowman
import org.bukkit.entity.TextDisplay
import org.bukkit.entity.Wolf
import org.bukkit.persistence.PersistentDataType
import org.bukkit.util.Transformation
import org.joml.Quaternionf
import org.joml.Vector3f
import java.util.UUID
import kotlin.math.PI

/**
 * 味方NPC用 PDC キー定数。
 * `ENEMY_TYPE` や `KEY_COMBAT_DISPLAY` は付与せず、敵掃除で誤削除されないようにする。
 */
object AllyPdcKeys {
    val ALLY_ID: NamespacedKey = NamespacedKey(PdcKeys.NAMESPACE, "winter_ally_id")
    val ALLY_TYPE: NamespacedKey = NamespacedKey(PdcKeys.NAMESPACE, "winter_ally_type")
}

/**
 * BlockDisplay のブロック中心 (0.5, 0.5, 0.5) を基準に正確な回転・オフセット配置を行う変換ヘルパー。
 * 全 DisplayEntity は必ず yaw=0, pitch=0 でスポーン／テレポートして二重回転を防ぐ。
 */
object AllyDisplayMath {
    fun centeredRotatedTransform(
        localOffset: Vector3f,
        scale: Vector3f,
        yawDegrees: Float,
        localRollZRad: Float = 0f
    ): Transformation {
        val yawRad = Math.toRadians(-yawDegrees.toDouble()).toFloat()
        val qYaw = Quaternionf().rotateY(yawRad)
        val qTotal = Quaternionf(qYaw).rotateZ(localRollZRad)
        val halfScale = Vector3f(scale.x * 0.5f, scale.y * 0.5f, scale.z * 0.5f)
        val rotatedOffset = qYaw.transform(Vector3f(localOffset))
        val rotatedHalf = qTotal.transform(halfScale)
        val translation = rotatedOffset.sub(rotatedHalf)
        return Transformation(translation, qTotal, Vector3f(scale), Quaternionf())
    }
}

interface AllyView {
    val allyId: String
    val type: AllyType
    fun spawn(world: World, sessionId: String, state: AllyState)
    fun updateStatusIfDirty(state: AllyState)
    fun getBaseEntity(): Entity?
    fun despawn()
}

/**
 * カラクリ雪だるま（固定お餅砲台）の複合 DisplayEntity ビュー。
 * - Snowman 本体（AI停止・無敵・非衝突・かぼちゃ無し）
 * - 和風カラクリ陣笠（つば・胴・頂飾り）
 * - 赤いマフラー（首巻き＋胸脇の垂れ）
 * - コンパクトな黒鉄＋金タガのお餅発射筒
 * - 背面カラクリ歯車×2＋軸ピン（射撃時に回転）
 * - 差し入れ右クリック受け口（Interaction）
 * - 頭上温かさゲージ（TextDisplay / 完全透過 / VERTICAL / ダーティ更新）
 */
class KarakuriSnowmanView(
    override val allyId: String
) : AllyView {
    override val type: AllyType = AllyType.SNOWMAN
    private val mm = MiniMessage.miniMessage()

    private val entityIds = mutableListOf<UUID>()
    private var snowmanId: UUID? = null
    private var hatBrimId: UUID? = null
    private var hatTopId: UUID? = null
    private var hatFinialId: UUID? = null
    private var scarfId: UUID? = null
    private var scarfTailId: UUID? = null
    private var barrelId: UUID? = null
    private var muzzleRingId: UUID? = null
    private var muzzleHoleId: UUID? = null
    private var gearAId: UUID? = null
    private var gearBId: UUID? = null
    private var gearAxleId: UUID? = null
    private var gearBodyId: UUID? = null
    private var cogId: UUID? = null
    private var textDisplayId: UUID? = null
    private var textDisplayRef: TextDisplay? = null
    private var lastRenderedKey: String = ""
    private var lastSyncWorldName: String = ""
    private var lastSyncX: Double = Double.NaN
    private var lastSyncY: Double = Double.NaN
    private var lastSyncZ: Double = Double.NaN
    private var lastSyncYaw: Float = Float.NaN
    private var gearSpinRad: Float = 0f

    override fun spawn(world: World, sessionId: String, state: AllyState) {
        despawn()
        val baseLoc = state.anchor.toLocation(world)
        val origin = Location(world, baseLoc.x, baseLoc.y, baseLoc.z, 0f, 0f)
        baseLoc.chunk.load(true)

        val snowman = world.spawn(baseLoc, Snowman::class.java) { mob ->
            mob.isDerp = true
            mob.setAI(false)
            mob.setGravity(false)
            mob.isInvulnerable = true
            mob.isSilent = true
            mob.isCollidable = false
            mob.removeWhenFarAway = false
            mob.isPersistent = false
            mob.setRotation(baseLoc.yaw, 0f)
            tagEntity(mob, sessionId)
        }
        snowmanId = snowman.uniqueId
        entityIds.add(snowman.uniqueId)

        fun spawnPart(material: Material): UUID {
            val display = world.spawn(origin, BlockDisplay::class.java) { bd ->
                bd.block = material.createBlockData()
                bd.interpolationDelay = 0
                bd.interpolationDuration = 2
                bd.isPersistent = false
                tagEntity(bd, sessionId)
            }
            entityIds.add(display.uniqueId)
            return display.uniqueId
        }

        if (PropModels.enabled) {
            // 陣笠・赤マフラー・竹の餅筒（1モデル）と、背中で回るゼンマイ歯車
            gearBodyId = PropModels.spawn(origin, "snowman_gear", sessionId) { tagEntity(it, sessionId) }.uniqueId
            cogId = PropModels.spawn(origin, "snowman_cog", sessionId) { tagEntity(it, sessionId) }.uniqueId
            entityIds.add(gearBodyId!!)
            entityIds.add(cogId!!)
        } else {
        // カラクリ陣笠・桶帽子
        hatBrimId = spawnPart(Material.DARK_OAK_PLANKS)
        hatTopId = spawnPart(Material.RED_TERRACOTTA)
        hatFinialId = spawnPart(Material.GOLD_BLOCK)

        // 赤いマフラー
        scarfId = spawnPart(Material.RED_WOOL)
        scarfTailId = spawnPart(Material.RED_WOOL)

        // お餅発射筒（黒鉄＋金タガ＋砲口穴）
        barrelId = spawnPart(Material.POLISHED_BLACKSTONE)
        muzzleRingId = spawnPart(Material.GOLD_BLOCK)
        muzzleHoleId = spawnPart(Material.BLACK_CONCRETE)

        // 背面カラクリ歯車＋軸ピン
        gearAId = spawnPart(Material.GOLD_BLOCK)
        gearBId = spawnPart(Material.GOLD_BLOCK)
        gearAxleId = spawnPart(Material.POLISHED_BLACKSTONE)
        }

        applyPartTransforms(baseLoc.yaw, animate = false)

        val interaction = world.spawn(origin, Interaction::class.java) { entity ->
            entity.interactionWidth = 1.15f
            entity.interactionHeight = 2.0f
            entity.isResponsive = true
            entity.isPersistent = false
            tagEntity(entity, sessionId)
        }
        entityIds.add(interaction.uniqueId)

        val textLoc = origin.clone().add(0.0, 2.38, 0.0)
        val initialText = buildPlateComponent(state)
        val textDisplay = world.spawn(textLoc, TextDisplay::class.java) { td ->
            td.text(initialText)
            td.backgroundColor = Color.fromARGB(0, 0, 0, 0)
            td.billboard = Display.Billboard.VERTICAL
            td.viewRange = 1.3f
            td.isShadowed = true
            td.isPersistent = false
            td.transformation = Transformation(
                Vector3f(0f, 0f, 0f),
                Quaternionf(),
                Vector3f(0.85f, 0.85f, 0.85f),
                Quaternionf()
            )
            tagEntity(td, sessionId)
        }
        textDisplayId = textDisplay.uniqueId
        textDisplayRef = textDisplay
        entityIds.add(textDisplay.uniqueId)
        lastRenderedKey = state.renderDirtyKey()
    }

    fun faceYaw(yaw: Float) {
        val snowman = snowmanId?.let { Bukkit.getEntity(it) as? Snowman } ?: return
        snowman.setRotation(yaw, 0f)
        applyPartTransforms(yaw, animate = true)
    }

    fun advanceGearSpin(yaw: Float) {
        gearSpinRad = (gearSpinRad + (PI / 8.0).toFloat()) % (PI * 2.0).toFloat()
        faceYaw(yaw)
    }

    private fun applyPartTransforms(yaw: Float, animate: Boolean) {
        fun update(id: UUID?, offset: Vector3f, scale: Vector3f, rollZ: Float = 0f) {
            val bd = id?.let { Bukkit.getEntity(it) as? BlockDisplay } ?: return
            bd.interpolationDelay = 0
            bd.interpolationDuration = if (animate) 2 else 0
            bd.transformation = AllyDisplayMath.centeredRotatedTransform(offset, scale, yaw, rollZ)
        }

        val turn = Quaternionf().rotateY(Math.toRadians(-yaw.toDouble()).toFloat())
        fun updateModel(id: UUID?, offset: Vector3f, scale: Float, rollZ: Float = 0f) {
            val display = id?.let { Bukkit.getEntity(it) as? ItemDisplay } ?: return
            display.interpolationDelay = 0
            display.interpolationDuration = if (animate) 2 else 0
            display.transformation = PropModels.transform(
                turn.transform(Vector3f(offset)), Quaternionf(turn).rotateZ(rollZ), Vector3f(scale, scale, scale)
            )
        }
        updateModel(gearBodyId, Vector3f(), 1f)
        updateModel(cogId, Vector3f(0f, 1.02f, -0.36f), 0.6f, gearSpinRad)

        // 陣笠・桶帽子（頭頂 y=1.78 にフィット）
        update(hatBrimId, Vector3f(0f, 1.79f, 0f), Vector3f(0.58f, 0.06f, 0.58f))
        update(hatTopId, Vector3f(0f, 1.89f, 0f), Vector3f(0.38f, 0.15f, 0.38f))
        update(hatFinialId, Vector3f(0f, 2.00f, 0f), Vector3f(0.12f, 0.07f, 0.12f))

        // 赤いマフラー（首元の継ぎ目 y=1.29 に密着）
        update(scarfId, Vector3f(0f, 1.29f, 0f), Vector3f(0.56f, 0.10f, 0.56f))
        update(scarfTailId, Vector3f(0.15f, 1.14f, 0.32f), Vector3f(0.11f, 0.24f, 0.07f))

        // お餅発射筒（黒鉄＋金タガ＋砲口）
        update(barrelId, Vector3f(0f, 1.02f, 0.35f), Vector3f(0.18f, 0.18f, 0.20f))
        update(muzzleRingId, Vector3f(0f, 1.02f, 0.45f), Vector3f(0.21f, 0.21f, 0.04f))
        update(muzzleHoleId, Vector3f(0f, 1.02f, 0.465f), Vector3f(0.12f, 0.12f, 0.02f))

        // 背面カラクリ歯車（8枚歯車＋軸ピン）
        update(gearAId, Vector3f(0f, 1.02f, -0.33f), Vector3f(0.32f, 0.32f, 0.05f), gearSpinRad)
        update(gearBId, Vector3f(0f, 1.02f, -0.33f), Vector3f(0.32f, 0.32f, 0.05f), gearSpinRad + (PI / 4.0).toFloat())
        update(gearAxleId, Vector3f(0f, 1.02f, -0.345f), Vector3f(0.10f, 0.10f, 0.08f), 0f)
    }

    override fun updateStatusIfDirty(state: AllyState) {
        val nextKey = state.renderDirtyKey()
        if (nextKey == lastRenderedKey) return
        val td = textDisplayRef?.takeIf { it.isValid }
            ?: textDisplayId?.let { Bukkit.getEntity(it) as? TextDisplay }
            ?: return
        textDisplayRef = td
        lastRenderedKey = nextKey
        td.text(buildPlateComponent(state))
    }

    override fun getBaseEntity(): Entity? = snowmanId?.let { Bukkit.getEntity(it) }

    override fun despawn() {
        textDisplayRef?.remove()
        textDisplayRef = null
        textDisplayId = null
        snowmanId = null
        hatBrimId = null
        hatTopId = null
        hatFinialId = null
        scarfId = null
        scarfTailId = null
        barrelId = null
        muzzleRingId = null
        muzzleHoleId = null
        gearAId = null
        gearBId = null
        gearAxleId = null
        gearBodyId = null
        cogId = null
        for (id in entityIds) {
            Bukkit.getEntity(id)?.remove()
        }
        entityIds.clear()
        lastRenderedKey = ""
        gearSpinRad = 0f
    }

    private fun tagEntity(entity: Entity, sessionId: String) {
        entity.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionId)
        entity.persistentDataContainer.set(AllyPdcKeys.ALLY_ID, PersistentDataType.STRING, allyId)
        entity.persistentDataContainer.set(AllyPdcKeys.ALLY_TYPE, PersistentDataType.STRING, type.name)
    }

    private fun buildPlateComponent(state: AllyState): Component {
        val ratio = state.warmthGaugeRatio()
        val sec = state.remainingSeconds()
        val color = when {
            sec <= 20 -> "<red>"
            sec <= 45 -> "<yellow>"
            else -> "<aqua>"
        }
        val close = color.replace("<", "</")
        return Component.empty()
            .append(mm.deserialize("<aqua><bold>【カラクリ雪だるま】</bold></aqua>\n"))
            .append(UiGlyphs.barHearth(ratio))
            .append(mm.deserialize(" $color${sec}秒$close"))
    }
}

/**
 * 町内会の救助犬（解凍・回収・索敵サポート）のビュー。
 * - Wolf 本体（赤い首輪・owner=null でワープ防止・SitWhenOrderedTo等のバニラAIゴールを除去してお座りチラつき根絶）
 * - 背中の救助樽＋赤い固定帯（BlockDisplay / 中心基準回転で 2tick 追従）
 * - 頭上温かさゲージ（TextDisplay / 完全透過 / VERTICAL / 2tick 追従 / ダーティ更新）
 */
class RescueDogView(
    override val allyId: String,
    private val modelBridge: ModelBridge? = null,
    private val model: PropModelDefinition? = null
) : AllyView {
    override val type: AllyType = AllyType.DOG
    private val mm = MiniMessage.miniMessage()

    private val entityIds = mutableListOf<UUID>()
    private var wolfId: UUID? = null
    private var barrelId: UUID? = null
    private var barrelRef: BlockDisplay? = null
    private var strapId: UUID? = null
    private var strapRef: BlockDisplay? = null
    private var textDisplayId: UUID? = null
    private var textDisplayRef: TextDisplay? = null
    private var lastRenderedKey: String = ""
    private var lastSyncWorldName: String = ""
    private var lastSyncX: Double = Double.NaN
    private var lastSyncY: Double = Double.NaN
    private var lastSyncZ: Double = Double.NaN
    private var lastSyncYaw: Float = Float.NaN
    private var modelled = false
    private var playing = ""
    private var oneShotTicks = 0
    private var gaitX = Double.NaN
    private var gaitZ = Double.NaN

    /** 救助中（氷を掻き出す動作）。救助サービスが 10tick ごとに設定する。 */
    var rescuing = false

    /** 走って向かっている（救助・回収）。false は見回りの歩き。 */
    var hurrying = false

    override fun spawn(world: World, sessionId: String, state: AllyState) {
        despawn()
        val baseLoc = state.anchor.toLocation(world)
        val origin = Location(world, baseLoc.x, baseLoc.y, baseLoc.z, 0f, 0f)
        baseLoc.chunk.load(true)

        val wolf = world.spawn(baseLoc, Wolf::class.java) { mob ->
            mob.setAdult()
            mob.isTamed = true
            mob.collarColor = DyeColor.RED
            mob.isSitting = false
            mob.isInvulnerable = true
            mob.canPickupItems = false
            mob.removeWhenFarAway = false
            mob.isPersistent = false
            mob.getAttribute(Attribute.SCALE)?.baseValue = 1.15
            mob.getAttribute(Attribute.MOVEMENT_SPEED)?.baseValue = 0.36
            tagEntity(mob, sessionId)
        }
        configureRescueWolfAi(wolf)
        wolfId = wolf.uniqueId
        entityIds.add(wolf.uniqueId)
        modelled = model != null && modelBridge?.attachEntityModel(wolf, model.modelId) == true
        playing = ""
        if (modelled) {
            play("idle")
        }

        // 専用モデルは救助袋と首輪を含むため、樽と帯の BlockDisplay はモデルが使えない時だけ出す
        if (!modelled) {

        val barrel = world.spawn(origin, BlockDisplay::class.java) { display ->
            display.block = Material.BARREL.createBlockData()
            display.transformation = AllyDisplayMath.centeredRotatedTransform(
                Vector3f(0f, 0.76f, 0.02f),
                Vector3f(0.26f, 0.22f, 0.22f),
                baseLoc.yaw
            )
            display.interpolationDelay = 0
            display.interpolationDuration = 2
            display.teleportDuration = 2
            display.isPersistent = false
            tagEntity(display, sessionId)
        }
        barrelId = barrel.uniqueId
        barrelRef = barrel
        entityIds.add(barrel.uniqueId)

        val strap = world.spawn(origin, BlockDisplay::class.java) { display ->
            display.block = Material.RED_WOOL.createBlockData()
            display.transformation = AllyDisplayMath.centeredRotatedTransform(
                Vector3f(0f, 0.76f, 0.02f),
                Vector3f(0.07f, 0.24f, 0.24f),
                baseLoc.yaw
            )
            display.interpolationDelay = 0
            display.interpolationDuration = 2
            display.teleportDuration = 2
            display.isPersistent = false
            tagEntity(display, sessionId)
        }
        strapId = strap.uniqueId
        strapRef = strap
        entityIds.add(strap.uniqueId)
        }

        val textLoc = origin.clone().add(0.0, 1.55, 0.0)
        val initialText = buildPlateComponent(state)
        val textDisplay = world.spawn(textLoc, TextDisplay::class.java) { td ->
            td.text(initialText)
            td.backgroundColor = Color.fromARGB(0, 0, 0, 0)
            td.billboard = Display.Billboard.VERTICAL
            td.viewRange = 1.3f
            td.isShadowed = true
            td.teleportDuration = 2
            td.isPersistent = false
            td.transformation = Transformation(
                Vector3f(0f, 0f, 0f),
                Quaternionf(),
                Vector3f(0.85f, 0.85f, 0.85f),
                Quaternionf()
            )
            tagEntity(td, sessionId)
        }
        textDisplayId = textDisplay.uniqueId
        textDisplayRef = textDisplay
        entityIds.add(textDisplay.uniqueId)
        lastRenderedKey = state.renderDirtyKey()
    }

    /**
     * owner=null の飼い慣らし済みオオカミはバニラ SitWhenOrderedToGoal が毎tick座らせるため、
     * 水上浮遊（float）以外の全バニラAIゴールを除去して自前 Pathfinder 制御に一本化する。
     */
    private fun configureRescueWolfAi(wolf: Wolf) {
        val mobGoals = Bukkit.getMobGoals()
        for (goal in mobGoals.getAllGoals(wolf).toList()) {
            if (goal.key.namespacedKey.key != "float") {
                mobGoals.removeGoal(wolf, goal)
            }
        }
        mobGoals.removeGoal(wolf, VanillaGoal.SIT_WHEN_ORDERED_TO)
        wolf.isSitting = false
    }

    /**
     * DefaultDisplayFacade の 2tick 共有ループから呼ばれ、救助樽と頭上 TextDisplay を追従させる。
     */
    fun syncFollowPositions() {
        val wolf = wolfId?.let { Bukkit.getEntity(it) as? Wolf } ?: return
        if (!wolf.isValid || wolf.isDead) return

        val loc = wolf.location
        updateGait(loc)
        val worldName = loc.world?.name.orEmpty()
        val dx = loc.x - lastSyncX
        val dy = loc.y - lastSyncY
        val dz = loc.z - lastSyncZ
        var dyaw = loc.yaw - lastSyncYaw
        if (dyaw > 180f) dyaw -= 360f
        if (dyaw < -180f) dyaw += 360f
        if (
            worldName == lastSyncWorldName &&
            !lastSyncX.isNaN() &&
            (dx * dx + dy * dy + dz * dz) <= 1.0e-4 &&
            kotlin.math.abs(dyaw) < 0.5f
        ) {
            return
        }
        lastSyncWorldName = worldName
        lastSyncX = loc.x
        lastSyncY = loc.y
        lastSyncZ = loc.z
        lastSyncYaw = loc.yaw

        val origin = Location(loc.world, loc.x, loc.y, loc.z, 0f, 0f)
        val barrel = barrelRef?.takeIf { it.isValid }
            ?: barrelId?.let { Bukkit.getEntity(it) as? BlockDisplay }
        if (barrel != null && barrel.world == loc.world) {
            barrelRef = barrel
            barrel.teleport(origin)
            barrel.interpolationDelay = 0
            barrel.interpolationDuration = 2
            barrel.transformation = AllyDisplayMath.centeredRotatedTransform(
                Vector3f(0f, 0.76f, 0.02f),
                Vector3f(0.26f, 0.22f, 0.22f),
                loc.yaw
            )
        }

        val strap = strapRef?.takeIf { it.isValid }
            ?: strapId?.let { Bukkit.getEntity(it) as? BlockDisplay }
        if (strap != null && strap.world == loc.world) {
            strapRef = strap
            strap.teleport(origin)
            strap.interpolationDelay = 0
            strap.interpolationDuration = 2
            strap.transformation = AllyDisplayMath.centeredRotatedTransform(
                Vector3f(0f, 0.76f, 0.02f),
                Vector3f(0.07f, 0.24f, 0.24f),
                loc.yaw
            )
        }

        val td = textDisplayRef?.takeIf { it.isValid }
            ?: textDisplayId?.let { Bukkit.getEntity(it) as? TextDisplay }
        if (td != null && td.world == loc.world) {
            textDisplayRef = td
            td.teleport(Location(loc.world, loc.x, loc.y + 1.55, loc.z, 0f, 0f))
        }
    }

    override fun updateStatusIfDirty(state: AllyState) {
        val nextKey = state.renderDirtyKey()
        if (nextKey == lastRenderedKey) return
        val td = textDisplayRef?.takeIf { it.isValid }
            ?: textDisplayId?.let { Bukkit.getEntity(it) as? TextDisplay }
            ?: return
        textDisplayRef = td
        lastRenderedKey = nextKey
        td.text(buildPlateComponent(state))
    }

    /** 喜び・吠えなどの一回きりの動作。終わるまで歩行アニメーションで上書きしない。 */
    fun playOnce(stateKey: String, ticks: Int) {
        if (play(stateKey, loop = false)) {
            oneShotTicks = ticks
        }
    }

    /** 2tick ごとの移動量から待機・歩き・走り・救助を選ぶ。変わった時だけ再生命令を出す。 */
    private fun updateGait(loc: Location) {
        if (!modelled) return
        val moved = if (gaitX.isNaN()) 0.0 else {
            val dx = loc.x - gaitX
            val dz = loc.z - gaitZ
            dx * dx + dz * dz
        }
        gaitX = loc.x
        gaitZ = loc.z
        if (oneShotTicks > 0) {
            oneShotTicks -= 2
            return
        }
        play(
            when {
                moved > 4.0e-4 -> if (hurrying) "run" else "walk"
                rescuing -> "rescue"
                else -> "idle"
            }
        )
    }

    private fun play(stateKey: String, loop: Boolean = true): Boolean {
        val name = model?.animation(stateKey) ?: return false
        if (loop && name == playing) return true
        val wolf = wolfId?.let { Bukkit.getEntity(it) } ?: return false
        val started = modelBridge?.playAnimation(wolf, name, loop = loop, forceRestart = true) == true
        if (started) playing = name
        return started
    }

    override fun getBaseEntity(): Entity? = wolfId?.let { Bukkit.getEntity(it) }

    override fun despawn() {
        wolfId?.let { modelBridge?.detachModel(it) }
        modelled = false
        playing = ""
        oneShotTicks = 0
        gaitX = Double.NaN
        textDisplayRef?.remove()
        barrelRef?.remove()
        strapRef?.remove()
        textDisplayRef = null
        barrelRef = null
        strapRef = null
        textDisplayId = null
        barrelId = null
        strapId = null
        wolfId = null
        lastSyncWorldName = ""
        lastSyncX = Double.NaN
        lastSyncY = Double.NaN
        lastSyncZ = Double.NaN
        lastSyncYaw = Float.NaN
        for (id in entityIds) {
            Bukkit.getEntity(id)?.remove()
        }
        entityIds.clear()
        lastRenderedKey = ""
    }

    private fun tagEntity(entity: Entity, sessionId: String) {
        entity.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionId)
        entity.persistentDataContainer.set(AllyPdcKeys.ALLY_ID, PersistentDataType.STRING, allyId)
        entity.persistentDataContainer.set(AllyPdcKeys.ALLY_TYPE, PersistentDataType.STRING, type.name)
    }

    private fun buildPlateComponent(state: AllyState): Component {
        val ratio = state.warmthGaugeRatio()
        val sec = state.remainingSeconds()
        val color = when {
            sec <= 20 -> "<red>"
            sec <= 45 -> "<yellow>"
            else -> "<gold>"
        }
        val close = color.replace("<", "</")
        return Component.empty()
            .append(mm.deserialize("<gold><bold>【町内会の救助犬】</bold></gold>\n"))
            .append(UiGlyphs.barHearth(ratio))
            .append(mm.deserialize(" $color${sec}秒$close"))
    }
}
