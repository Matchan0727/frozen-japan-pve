package jp.contest.winter.world

import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.EnemyType
import jp.contest.winter.api.GameConfig
import jp.contest.winter.api.HudService
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.PdcKeys
import jp.contest.winter.api.SessionService
import jp.contest.winter.api.SkillId
import jp.contest.winter.api.TemperatureService
import jp.contest.winter.api.ToastPriority
import jp.contest.winter.api.WinterService
import jp.contest.winter.api.ZoneId
import jp.contest.winter.display.VehiclePdcKeys
import jp.contest.winter.display.VehicleView
import jp.contest.winter.skill.ItemFactory
import jp.contest.winter.skill.SkillServiceImpl
import jp.contest.winter.temp.TemperatureServiceImpl
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Bukkit
import org.bukkit.Color
import org.bukkit.GameMode
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.Particle
import org.bukkit.Sound
import org.bukkit.World
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.entity.Display
import org.bukkit.entity.Interaction
import org.bukkit.entity.LivingEntity
import org.bukkit.entity.Player
import org.bukkit.entity.TextDisplay
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockPlaceEvent
import org.bukkit.event.entity.EntityDamageByEntityEvent
import org.bukkit.event.entity.EntityDismountEvent
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.inventory.EquipmentSlot
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.scheduler.BukkitTask
import org.bukkit.util.Vector
import java.util.UUID
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sqrt

/**
 * 雪上軽トラ／除雪バギーの統括サービス。
 * - 全車両の物理演算・旋回・段差乗り越え・除雪バンパー接触を単一の 2tick 共有タスクで駆動
 * - 荷台倉庫の積載・取り出し・拠点直接納品を提供（UI は Paper Dialog API の VehicleCargoDialog）
 * - 4ワールド遷移時は preTeleportHook / blackoutHook で車両状態・荷台・乗客を安全に引き継ぐ
 */
class SnowVehicleService(
    private val plugin: JavaPlugin,
    private val configProvider: () -> GameConfig,
    private val garageAnchorProvider: () -> AnchorPoint?,
    private val sessionProvider: () -> SessionService,
    private val mapStageService: MapStageServiceImpl,
    private val baseDefenseService: BaseDefenseServiceImpl,
    private val temperatureService: TemperatureService,
    private val skillService: SkillServiceImpl,
    private val hudService: HudService
) : WinterService, Listener {

    private val mm = MiniMessage.miniMessage()
    private val states = linkedMapOf<String, VehicleState>()
    private val views = linkedMapOf<String, VehicleView>()
    private val pendingRemounts = linkedMapOf<String, UUID>() // vehicleId -> driverId

    private var driveTask: BukkitTask? = null
    private var vehicleCounter: Int = 0
    private var fxTickCounter: Long = 0L
    private var transitionInProgress: Boolean = false

    private var garageInteractionId: UUID? = null
    private var garageLabelId: UUID? = null
    private var garageLabelRef: TextDisplay? = null

    var openCargoDialogCallback: ((Player, String) -> Unit)? = null
    var chunkTickets: ChunkTicketRegistry? = null

    override fun onEnable() {
        mapStageService.registerPreTeleportHook("winter_vehicle_pre_tp") {
            handlePreTeleport()
        }
        mapStageService.registerBlackoutHook(
            id = "winter_vehicle_sync",
            priority = 60
        ) { _, _, targetWorld ->
            handleWorldBlackout(targetWorld)
        }
        startScheduler()
    }

    override fun onDisable() {
        stopScheduler()
        mapStageService.unregisterPreTeleportHook("winter_vehicle_pre_tp")
        mapStageService.unregisterBlackoutHook("winter_vehicle_sync")
        despawnGarageStation()
        clearAll()
    }

    private fun startScheduler() {
        stopScheduler()
        driveTask = Bukkit.getScheduler().runTaskTimer(
            plugin,
            Runnable { tickVehicles() },
            2L,
            2L
        )
    }

    private fun stopScheduler() {
        driveTask?.cancel()
        driveTask = null
    }

    // ---- 公開状態取得API ----

    fun getVehicleState(vehicleId: String): VehicleState? = states[vehicleId]

    fun getAllStates(): List<VehicleState> = states.values.toList()

    fun getActiveVehicleCount(): Int = states.size

    fun findVehicleDrivenBy(playerId: UUID): VehicleState? =
        states.values.firstOrNull { it.driverId == playerId }

    fun getWarmthBonusForPlayer(playerId: UUID): Double {
        val driven = findVehicleDrivenBy(playerId) ?: return 0.0
        if (temperatureService.isFrozen(playerId)) return 0.0
        return VehicleBalance.CABIN_WARMTH_BONUS_C
    }

    fun isVehicleParkedInBase(state: VehicleState): Boolean {
        val world = Bukkit.getWorld(state.worldName) ?: mapStageService.getWorld(sessionProvider().currentStage)
            ?: return false
        val loc = Location(world, state.x, state.y, state.z)
        val hasExplicitBaseZone = configProvider().mapAnchors.zones.containsKey(ZoneId.BASE_TOWN)
        val inExplicitBaseZone = if (hasExplicitBaseZone) {
            mapStageService.resolveZone(loc) == ZoneId.BASE_TOWN
        } else {
            null
        }
        val hearthDist = loc.distance(configProvider().mapAnchors.hearth.toLocation(world))
        val depotDist = loc.distance(configProvider().mapAnchors.repairDepot.toLocation(world))
        return VehicleCargoLogic.isParkedInBaseArea(
            speed = state.speed,
            inExplicitBaseZone = inExplicitBaseZone,
            distanceToHearth = hearthDist,
            distanceToRepairDepot = depotDist
        )
    }

    fun resolveGarageSpawnAnchor(): AnchorPoint {
        garageAnchorProvider()?.let { return it }
        val baseSpawn = configProvider().mapAnchors.playerSpawns.firstOrNull()
            ?: configProvider().mapAnchors.hearth
        return baseSpawn.copy(x = baseSpawn.x + 3.5, z = baseSpawn.z + 2.5)
    }

    // ---- 車庫ステーション（garageAnchor 設定時に表示） ----

    fun spawnGarageStation(world: World, sessionId: String) {
        despawnGarageStation()
        val anchor = garageAnchorProvider() ?: return
        val loc = anchor.toLocation(world)
        loc.chunk.load(true)
        val interaction = world.spawn(loc, Interaction::class.java) { entity ->
            entity.interactionWidth = 1.6f
            entity.interactionHeight = 1.8f
            entity.isResponsive = true
            entity.isPersistent = false
            entity.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionId)
            entity.persistentDataContainer.set(VehiclePdcKeys.VEHICLE_PART, PersistentDataType.STRING, "GARAGE")
        }
        garageInteractionId = interaction.uniqueId

        val text = mm.deserialize(
            "<aqua><bold>【雪上軽トラ車庫】</bold></aqua>\n" +
                "<yellow>右クリックで軽トラ配備</yellow>\n" +
                "<gray>(上限 ${VehicleBalance.MAX_ACTIVE_VEHICLES}台 / 技術Lv.${VehicleBalance.GARAGE_TECH_REQUIRED_LEVEL})</gray>"
        )
        val label = world.spawn(loc.clone().add(0.0, 2.15, 0.0), TextDisplay::class.java) { td ->
            td.text(text)
            td.backgroundColor = Color.fromARGB(0, 0, 0, 0)
            td.billboard = Display.Billboard.VERTICAL
            td.viewRange = 1.35f
            td.isShadowed = true
            td.isPersistent = false
            td.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionId)
        }
        garageLabelRef = label
        garageLabelId = label.uniqueId
    }

    fun despawnGarageStation() {
        garageInteractionId?.let { Bukkit.getEntity(it)?.remove() }
        garageInteractionId = null
        garageLabelRef?.remove()
        garageLabelId?.let { Bukkit.getEntity(it)?.remove() }
        garageLabelRef = null
        garageLabelId = null
    }

    // ---- 召喚・回収・全削除 ----

    fun spawnVehicle(location: Location, summoner: Player? = null, ignoreLimit: Boolean = false): VehicleState? {
        if (!ignoreLimit && states.size >= VehicleBalance.MAX_ACTIVE_VEHICLES) {
            summoner?.playSound(summoner.location, Sound.ENTITY_VILLAGER_NO, 0.9f, 0.9f)
            summoner?.sendMessage(
                mm.deserialize("<red>雪上軽トラの同時稼働上限（最大 ${VehicleBalance.MAX_ACTIVE_VEHICLES}台）に達しています。</red>")
            )
            return null
        }

        val world = location.world ?: mapStageService.getWorld(sessionProvider().currentStage) ?: return null
        val safeLoc = snapToSafeGround(location, world)
        val vehicleId = "vehicle_${++vehicleCounter}_${System.currentTimeMillis() % 10000}"
        val state = VehicleState(
            vehicleId = vehicleId,
            x = safeLoc.x,
            y = safeLoc.y,
            z = safeLoc.z,
            yaw = VehiclePhysicsLogic.normalizeYaw(safeLoc.yaw),
            worldName = world.name
        )
        val view = VehicleView(vehicleId)
        states[vehicleId] = state
        views[vehicleId] = view
        chunkTickets?.hold("vehicle:$vehicleId", world, state.x, state.z, 2.5)
        view.spawn(world, sessionProvider().sessionId, state)

        val fxLoc = safeLoc.clone().add(0.0, 0.7, 0.0)
        world.spawnParticle(Particle.CLOUD, fxLoc, 16, 0.8, 0.4, 0.8, 0.03)
        world.spawnParticle(Particle.SNOWFLAKE, fxLoc, 14, 0.8, 0.4, 0.8, 0.04)
        world.playSound(fxLoc, Sound.BLOCK_ANVIL_PLACE, 0.75f, 1.15f)
        world.playSound(fxLoc, Sound.ENTITY_MINECART_RIDING, 0.65f, 0.9f)

        summoner?.sendMessage(
            mm.deserialize(
                "<aqua><bold>[雪上軽トラ]</bold></aqua> <green>配備完了！</green> " +
                    "<gray>(運転席右クリックで乗車 / 荷台右クリックで倉庫)</gray>"
            )
        )
        return state
    }

    fun trySummonAtGarage(player: Player): Boolean {
        if (temperatureService.isFrozen(player.uniqueId)) {
            player.sendMessage(mm.deserialize("<aqua>氷漬け中のため配備できません。</aqua>"))
            return false
        }
        if (states.size >= VehicleBalance.MAX_ACTIVE_VEHICLES) {
            player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 0.9f, 0.9f)
            player.sendMessage(
                mm.deserialize("<red>雪上軽トラの同時稼働上限（最大 ${VehicleBalance.MAX_ACTIVE_VEHICLES}台）に達しています。</red>")
            )
            return false
        }

        val world = mapStageService.getWorld(sessionProvider().currentStage) ?: player.world
        val anchor = resolveGarageSpawnAnchor()
        val spawnLoc = anchor.toLocation(world)

        // 車両アイテムを持っていれば消費して即配備
        if (skillService.countItem(player, ItemId.SNOW_VEHICLE) > 0) {
            val spawned = spawnVehicle(spawnLoc, player) ?: return false
            if (player.gameMode != GameMode.CREATIVE) {
                skillService.consumeItem(player, ItemId.SNOW_VEHICLE, 1)
            }
            return spawned.vehicleId.isNotBlank()
        }

        // 未所持の場合は技術Lv＋素材消費で車庫召喚
        val techLevel = skillService.getSkillLevel(player.uniqueId, SkillId.TECH)
        if (techLevel < VehicleBalance.GARAGE_TECH_REQUIRED_LEVEL) {
            player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 0.9f, 0.95f)
            player.sendMessage(
                mm.deserialize(
                    "<red>雪上軽トラの車庫配備には 技術Lv.${VehicleBalance.GARAGE_TECH_REQUIRED_LEVEL} または車両アイテムが必要です（現在 Lv.$techLevel）。</red>"
                )
            )
            return false
        }

        val missing = VehicleBalance.GARAGE_SUMMON_COST.entries.filter { (item, req) ->
            skillService.countItem(player, item) < req
        }
        if (missing.isNotEmpty()) {
            val text = missing.joinToString("・") { (item, req) -> "${item.displayName}×$req" }
            player.playSound(player.location, Sound.ENTITY_VILLAGER_NO, 0.9f, 1.0f)
            player.sendMessage(mm.deserialize("<red>素材が不足しています（必要: $text）</red>"))
            return false
        }

        for ((item, req) in VehicleBalance.GARAGE_SUMMON_COST) {
            if (!skillService.consumeItem(player, item, req)) {
                player.sendMessage(mm.deserialize("<red>素材の消費に失敗しました。</red>"))
                return false
            }
        }
        return spawnVehicle(spawnLoc, player) != null
    }

    fun packVehicleToItem(player: Player, vehicleId: String): Boolean {
        val state = states[vehicleId] ?: return false
        if (state.driverId != null) {
            player.sendMessage(mm.deserialize("<yellow>乗車中の車両は回収できません。</yellow>"))
            return false
        }
        if (state.totalCargoCount() > 0) {
            player.sendMessage(mm.deserialize("<yellow>荷台に資源が残っています。先にすべて取り出してください。</yellow>"))
            return false
        }
        val view = views.remove(vehicleId)
        view?.despawn()
        states.remove(vehicleId)
        chunkTickets?.release("vehicle:$vehicleId")

        val item = skillService.createItem(ItemId.SNOW_VEHICLE, 1)
        val leftovers = player.inventory.addItem(item)
        leftovers.values.forEach { player.world.dropItemNaturally(player.location, it) }
        player.playSound(player.location, Sound.ENTITY_ITEM_PICKUP, 0.9f, 1.15f)
        player.sendMessage(mm.deserialize("<aqua>[雪上軽トラ]</aqua> <green>車両をアイテムとして回収しました。</green>"))
        return true
    }

    fun clearAll(): Int {
        val count = states.size
        for (vehicleId in states.keys) {
            chunkTickets?.release("vehicle:$vehicleId")
        }
        for (state in states.values) {
            val driverId = state.driverId
            if (driverId != null) {
                state.driverId = null
            }
        }
        pendingRemounts.clear()
        views.values.forEach { it.despawn() }
        views.clear()
        states.clear()
        return count
    }

    // ---- 乗降制御 ----

    fun mountDriver(player: Player, vehicleId: String): Boolean {
        val state = states[vehicleId] ?: return false
        val view = views[vehicleId] ?: return false
        if (temperatureService.isFrozen(player.uniqueId)) {
            player.sendMessage(mm.deserialize("<aqua>氷漬け中のため乗車できません。</aqua>"))
            return false
        }
        if (sessionProvider().isSleeping(player.uniqueId)) {
            player.sendMessage(mm.deserialize("<yellow>就寝中は乗車できません。</yellow>"))
            return false
        }
        if (state.driverId != null && state.driverId != player.uniqueId) {
            player.sendMessage(mm.deserialize("<yellow>すでに他の隊員が運転中です。</yellow>"))
            return false
        }
        findVehicleDrivenBy(player.uniqueId)?.let { existing ->
            if (existing.vehicleId != vehicleId) {
                dismountDriver(existing, safeTeleport = true)
            }
        }

        val seat = view.getSeatEntity() ?: return false
        seat.addPassenger(player)
        state.driverId = player.uniqueId
        state.mountGraceTicks = VehicleBalance.MOUNT_GRACE_TICKS
        view.updateLabelIfDirty(state)

        player.playSound(player.location, Sound.BLOCK_IRON_DOOR_CLOSE, 0.7f, 1.15f)
        player.sendActionBar(
            mm.deserialize(
                "<aqua><bold>雪上軽トラに乗車！</bold></aqua> " +
                    "<gray>WASD:運転 / Space:ブレーキ / Sneak:降車</gray> " +
                    "<gold>(防寒+${VehicleBalance.CABIN_WARMTH_BONUS_C.toInt()}℃)</gold>"
            )
        )
        return true
    }

    fun dismountDriver(state: VehicleState, safeTeleport: Boolean) {
        val driverId = state.driverId ?: return
        state.driverId = null
        state.speed = 0.0
        state.mountGraceTicks = 0

        val view = views[state.vehicleId]
        val seat = view?.getSeatEntity()
        val player = Bukkit.getPlayer(driverId)
        if (seat != null && player != null && seat.passengers.contains(player)) {
            seat.removePassenger(player)
        }
        view?.clearHeadlight()
        view?.updateLabelIfDirty(state)

        if (safeTeleport && player != null && !temperatureService.isFrozen(driverId)) {
            val world = Bukkit.getWorld(state.worldName) ?: player.world
            val safeExit = findSafeDismountLocation(world, state)
            player.teleport(safeExit.apply {
                yaw = player.location.yaw
                pitch = player.location.pitch
            })
            player.playSound(safeExit, Sound.BLOCK_IRON_DOOR_OPEN, 0.65f, 1.1f)
        }
    }

    // ---- 荷台倉庫操作（VehicleCargoDialog から呼ばれる） ----

    fun loadPlayerResources(player: Player, vehicleId: String): Int {
        val state = states[vehicleId] ?: return 0
        val offeredSlots = mutableListOf<Triple<Int, CargoEntryKey, Int>>()
        val inv = player.inventory
        for (slot in 0 until 36) {
            val stack = inv.getItem(slot) ?: continue
            if (stack.type.isAir) continue
            val customId = skillService.identifyItem(stack)
            val isYaminabe = ItemFactory.isYaminabe(stack)
            val key = VehicleCargoLogic.resolveCargoKey(customId, stack.type, isSpecialNonResource = isYaminabe)
                ?: continue
            offeredSlots.add(Triple(slot, key, stack.amount))
        }
        if (offeredSlots.isEmpty()) {
            player.sendMessage(mm.deserialize("<gray>手持ちに積載できる資源（薪・スクラップ・雪中野菜・餅・原木等）がありません。</gray>"))
            return 0
        }

        val maxRemaining = state.remainingCargoCapacity()
        if (maxRemaining <= 0) {
            player.sendMessage(mm.deserialize("<yellow>荷台が満杯です（上限 ${VehicleBalance.MAX_CARGO_ITEMS} 個）。</yellow>"))
            return 0
        }

        val result = VehicleCargoLogic.loadIntoCargo(
            cargo = state.cargo,
            offered = offeredSlots.map { it.second to it.third },
            maxCapacity = VehicleBalance.MAX_CARGO_ITEMS
        )

        var toConsume = result.loadedCount
        for ((slot, _, avail) in offeredSlots) {
            if (toConsume <= 0) break
            val stack = inv.getItem(slot) ?: continue
            val take = avail.coerceAtMost(toConsume)
            if (stack.amount <= take) {
                inv.setItem(slot, null)
            } else {
                stack.amount -= take
            }
            toConsume -= take
        }

        Bukkit.getWorld(state.worldName)?.let { w ->
            views[vehicleId]?.syncCargoDisplay(w, sessionProvider().sessionId, state)
        } ?: views[vehicleId]?.updateLabelIfDirty(state)
        player.playSound(player.location, Sound.BLOCK_CHEST_CLOSE, 0.8f, 1.15f)
        player.sendMessage(
            mm.deserialize(
                "<gold>[荷台積載]</gold> 資源を <white>${result.loadedCount}個</white> 積載しました " +
                    "<gray>(${state.totalCargoCount()}/${VehicleBalance.MAX_CARGO_ITEMS})</gray>"
            )
        )
        return result.loadedCount
    }

    fun withdrawAllCargo(player: Player, vehicleId: String): Int {
        val state = states[vehicleId] ?: return 0
        if (state.cargo.isEmpty()) {
            player.sendMessage(mm.deserialize("<gray>荷台は空です。</gray>"))
            return 0
        }

        val withdrawn = VehicleCargoLogic.withdrawFromCargo(state.cargo)
        var givenCount = 0
        for ((key, amount) in withdrawn) {
            var remaining = amount
            while (remaining > 0) {
                val baseStack = createItemStackForCargo(key, 1)
                val chunk = remaining.coerceAtMost(baseStack.maxStackSize)
                val stack = createItemStackForCargo(key, chunk)
                val leftovers = player.inventory.addItem(stack)
                val leftoverAmount = leftovers.values.sumOf { it.amount }
                givenCount += (chunk - leftoverAmount)
                if (leftoverAmount > 0) {
                    // インベントリに収まらない分は荷台へ安全に戻す
                    state.cargo[key] = (state.cargo[key] ?: 0) + leftoverAmount
                }
                remaining -= chunk
            }
        }

        Bukkit.getWorld(state.worldName)?.let { w ->
            views[vehicleId]?.syncCargoDisplay(w, sessionProvider().sessionId, state)
        } ?: views[vehicleId]?.updateLabelIfDirty(state)
        if (givenCount > 0) {
            player.playSound(player.location, Sound.BLOCK_CHEST_OPEN, 0.8f, 1.15f)
            val remainTotal = state.totalCargoCount()
            val extra = if (remainTotal > 0) "（所持枠満杯のため ${remainTotal}個 は荷台に残留）" else ""
            player.sendMessage(
                mm.deserialize("<aqua>[荷台取出]</aqua> 資源を <white>${givenCount}個</white> 取り出しました$extra")
            )
        } else {
            player.sendMessage(mm.deserialize("<yellow>インベントリに空きがないため取り出せません。</yellow>"))
        }
        return givenCount
    }

    fun depositRepairMaterialsFromCargo(player: Player, vehicleId: String): CargoDepositResult {
        val state = states[vehicleId] ?: return CargoDepositResult(0, 0)
        if (!isVehicleParkedInBase(state)) {
            player.sendMessage(
                mm.deserialize("<red>荷台からの直接納品は、拠点エリア内に駐車中のみ可能です。</red>")
            )
            return CargoDepositResult(0, 0)
        }
        val result = VehicleCargoLogic.depositRepairMaterialsFromCargo(state.cargo)
        if (result.gainedRepairPoints <= 0) {
            player.sendMessage(
                mm.deserialize("<gray>荷台に納品可能な修復資材（薪・スクラップ・応急修復材・原木等）がありません。</gray>")
            )
            return result
        }

        val totalPool = baseDefenseService.addRepairMaterial(result.gainedRepairPoints, player.uniqueId)
        Bukkit.getWorld(state.worldName)?.let { w ->
            views[vehicleId]?.syncCargoDisplay(w, sessionProvider().sessionId, state)
        } ?: views[vehicleId]?.updateLabelIfDirty(state)
        player.playSound(player.location, Sound.BLOCK_WOOD_PLACE, 0.95f, 1.1f)
        player.playSound(player.location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.75f, 1.25f)
        player.sendMessage(
            mm.deserialize(
                "<green>[荷台直接納品]</green> 修復資材 <white>${result.depositedItemCount}個</white> を納品 " +
                    "<gold>(+${result.gainedRepairPoints} / 合計: $totalPool)</gold>"
            )
        )
        return result
    }

    fun createPreviewItem(key: CargoEntryKey, amount: Int = 1): ItemStack =
        createItemStackForCargo(key, amount.coerceIn(1, 64))

    private fun createItemStackForCargo(key: CargoEntryKey, amount: Int): ItemStack =
        if (key.customItemId != null) {
            skillService.createItem(key.customItemId, amount)
        } else {
            ItemStack.of(key.vanillaMaterial).apply { this.amount = amount.coerceIn(1, maxStackSize) }
        }

    // ---- 4ワールド切替フック ----

    private fun handlePreTeleport() {
        transitionInProgress = true
        pendingRemounts.clear()
        for ((vehicleId, state) in states) {
            val driverId = state.driverId
            if (driverId != null) {
                pendingRemounts[vehicleId] = driverId
                val seat = views[vehicleId]?.getSeatEntity()
                val player = Bukkit.getPlayer(driverId)
                if (seat != null && player != null && seat.passengers.contains(player)) {
                    seat.removePassenger(player)
                }
            }
            state.speed = 0.0
            state.verticalSpeed = 0.0
            views[vehicleId]?.despawn()
        }
    }

    private fun handleWorldBlackout(targetWorld: World) {
        val sessionId = sessionProvider().sessionId
        spawnGarageStation(targetWorld, sessionId)

        for ((vehicleId, state) in states) {
            state.worldName = targetWorld.name
            chunkTickets?.hold("vehicle:$vehicleId", targetWorld, state.x, state.z, 2.5)
            val view = views.getOrPut(vehicleId) { VehicleView(vehicleId) }
            view.spawn(targetWorld, sessionId, state)

            val savedDriverId = pendingRemounts[vehicleId]
            val driver = savedDriverId?.let { Bukkit.getPlayer(it) }
            if (
                driver != null &&
                driver.isOnline &&
                !driver.isDead &&
                driver.world == targetWorld &&
                !temperatureService.isFrozen(driver.uniqueId)
            ) {
                val distSq = driver.location.distanceSquared(Location(targetWorld, state.x, state.y, state.z))
                if (distSq <= 36.0) {
                    val seat = view.getSeatEntity()
                    if (seat != null) {
                        seat.addPassenger(driver)
                        state.driverId = driver.uniqueId
                        state.mountGraceTicks = VehicleBalance.MOUNT_GRACE_TICKS + 4
                        view.updateLabelIfDirty(state)
                    } else {
                        state.driverId = null
                    }
                } else {
                    state.driverId = null
                }
            } else {
                state.driverId = null
            }
        }
        pendingRemounts.clear()
        transitionInProgress = false
    }

    // ---- 共有 2tick 物理＆演出ループ ----

    private fun tickVehicles() {
        if (transitionInProgress || states.isEmpty()) return
        fxTickCounter += 2L
        val isNight = sessionProvider().currentStage.isNight

        for ((vehicleId, state) in states.toMap()) {
            val view = views[vehicleId] ?: continue
            val world = Bukkit.getWorld(state.worldName) ?: continue

            VehiclePhysicsLogic.tickCooldowns(state.bumperCooldowns, 2L)
            if (state.collisionSoundCooldownTicks > 0) {
                state.collisionSoundCooldownTicks = (state.collisionSoundCooldownTicks - 2).coerceAtLeast(0)
            }

            // 1tick サブステップを2回回してすり抜け防止＋スムーズ補間
            var shouldBreakLoop = false
            repeat(2) {
                if (!shouldBreakLoop) {
                    shouldBreakLoop = stepVehiclePhysics(world, state, view)
                }
            }

            view.syncTransform(world, state)
            chunkTickets?.hold("vehicle:$vehicleId", world, state.x, state.z, 2.5)

            // 夜間ヘッドライト補助
            val headlightActive = isNight && (state.driverId != null || abs(state.speed) > 0.02)
            view.updateHeadlight(world, state, headlightActive)

            // 走行演出（雪煙・エンジン音・ヘッドライト光粒子）
            if (abs(state.speed) > 0.05) {
                val (fx, fz) = VehiclePhysicsLogic.forwardVectorXZ(state.yaw)
                val rx = -fz
                val rz = fx
                val rearLeft = Location(world, state.x - fx * 0.72 + rx * 0.62, state.y + 0.15, state.z - fz * 0.72 + rz * 0.62)
                val rearRight = Location(world, state.x - fx * 0.72 - rx * 0.62, state.y + 0.15, state.z - fz * 0.72 - rz * 0.62)
                world.spawnParticle(Particle.SNOWFLAKE, rearLeft, 2, 0.12, 0.08, 0.12, 0.03)
                world.spawnParticle(Particle.SNOWFLAKE, rearRight, 2, 0.12, 0.08, 0.12, 0.03)
                world.spawnParticle(Particle.CLOUD, rearLeft, 1, 0.10, 0.05, 0.10, 0.02)
                world.spawnParticle(Particle.CLOUD, rearRight, 1, 0.10, 0.05, 0.10, 0.02)

                if (fxTickCounter % 6L == 0L) {
                    val pitch = (0.70f + (abs(state.speed) / VehicleBalance.MAX_FORWARD_SPEED).toFloat() * 0.75f)
                        .coerceIn(0.65f, 1.55f)
                    world.playSound(Location(world, state.x, state.y + 0.6, state.z), Sound.ENTITY_MINECART_RIDING, 0.35f, pitch)
                }
            }
            if (headlightActive && fxTickCounter % 4L == 0L) {
                val (fx, fz) = VehiclePhysicsLogic.forwardVectorXZ(state.yaw)
                val beamPos = Location(world, state.x + fx * 2.4, state.y + 0.75, state.z + fz * 2.4)
                world.spawnParticle(Particle.END_ROD, beamPos, 1, 0.25, 0.08, 0.25, 0.0)
            }
        }
    }

    /**
     * 1tick 分の物理演算。降車が発生してサブステップを打ち切る場合に true を返す。
     */
    private fun stepVehiclePhysics(world: World, state: VehicleState, view: VehicleView): Boolean {
        val driverId = state.driverId
        val driver = driverId?.let { Bukkit.getPlayer(it) }
        val inputSnapshot: VehicleInputSnapshot

        if (driverId != null) {
            val seat = view.getSeatEntity()
            val invalidDriver = driver == null ||
                !driver.isOnline ||
                driver.isDead ||
                driver.world != world ||
                temperatureService.isFrozen(driverId) ||
                sessionProvider().isSleeping(driverId) ||
                seat == null ||
                !seat.passengers.contains(driver)

            if (invalidDriver) {
                state.driverId = null
                state.speed = 0.0
                state.mountGraceTicks = 0
                view.clearHeadlight()
                view.updateLabelIfDirty(state)
                inputSnapshot = VehicleInputSnapshot()
            } else {
                val rawInput = driver.currentInput
                inputSnapshot = VehicleInputSnapshot(
                    forward = rawInput.isForward,
                    backward = rawInput.isBackward,
                    left = rawInput.isLeft,
                    right = rawInput.isRight,
                    jump = rawInput.isJump,
                    sneak = rawInput.isSneak
                )
                if (state.mountGraceTicks > 0) {
                    state.mountGraceTicks--
                } else if (inputSnapshot.sneak) {
                    dismountDriver(state, safeTeleport = true)
                    return true
                }
            }
        } else {
            inputSnapshot = VehicleInputSnapshot()
        }

        // 加減速＆旋回
        state.speed = VehiclePhysicsLogic.computeNextSpeed(state.speed, inputSnapshot)
        state.yaw = VehiclePhysicsLogic.applySteering(state.yaw, state.speed, inputSnapshot)
        state.wheelSpinRad = (state.wheelSpinRad + (state.speed * 1.4).toFloat())

        // 水平移動＋自動段差乗り越え＋衝突判定
        if (abs(state.speed) > 1.0e-4) {
            val (fx, fz) = VehiclePhysicsLogic.forwardVectorXZ(state.yaw)
            val nextX = state.x + fx * state.speed
            val nextZ = state.z + fz * state.speed
            val probeDir = if (state.speed >= 0.0) 1.0 else -1.0
            val probeX = nextX + fx * probeDir * 0.72
            val probeZ = nextZ + fz * probeDir * 0.72

            when (val outcome = evaluateTerrainStep(world, probeX, probeZ, state.y, fx, fz)) {
                is StepOutcome.ClearAtCurrentY -> {
                    state.x = nextX
                    state.z = nextZ
                }
                is StepOutcome.Climb -> {
                    state.x = nextX
                    state.z = nextZ
                    state.y = outcome.targetY
                    state.verticalSpeed = 0.0
                }
                is StepOutcome.Blocked -> {
                    if (abs(state.speed) >= VehicleBalance.COLLISION_SOUND_MIN_SPEED &&
                        state.collisionSoundCooldownTicks <= 0
                    ) {
                        state.collisionSoundCooldownTicks = VehicleBalance.COLLISION_SOUND_COOLDOWN_TICKS
                        val hitLoc = Location(world, probeX, state.y + 0.6, probeZ)
                        world.playSound(hitLoc, Sound.BLOCK_ANVIL_LAND, 0.55f, 0.85f)
                        world.spawnParticle(Particle.CLOUD, hitLoc, 6, 0.25, 0.2, 0.25, 0.03)
                    }
                    state.speed = 0.0
                }
            }
        }

        // 重力＆着地処理（下り坂・段差降り）
        val groundY = findGroundTopYBelow(world, state.x, state.y, state.z)
        if (groundY != null && state.y - groundY <= 0.12 && state.verticalSpeed <= 0.0) {
            state.y = groundY
            state.verticalSpeed = 0.0
        } else {
            state.verticalSpeed = (state.verticalSpeed - VehicleBalance.GRAVITY_PER_TICK)
                .coerceAtLeast(-VehicleBalance.MAX_FALL_SPEED)
            val nextY = state.y + state.verticalSpeed
            if (groundY != null && nextY <= groundY) {
                state.y = groundY
                state.verticalSpeed = 0.0
            } else if (nextY < world.minHeight + 1.0) {
                state.y = (world.minHeight + 1.0)
                state.verticalSpeed = 0.0
            } else {
                state.y = nextY
            }
        }

        // 除雪バンパー接触（野盗・雪鬼の子分）
        if (state.speed >= VehicleBalance.BUMPER_MIN_SPEED) {
            checkBumperHits(world, state, driver)
        }
        return false
    }

    private fun evaluateTerrainStep(
        world: World,
        probeX: Double,
        probeZ: Double,
        currentY: Double,
        fx: Double,
        fz: Double
    ): StepOutcome {
        val rx = -fz
        val rz = fx
        val samplePoints = listOf(
            probeX to probeZ,
            (probeX + rx * 0.45) to (probeZ + rz * 0.45),
            (probeX - rx * 0.45) to (probeZ - rz * 0.45)
        )

        var highestObstacleY: Double? = null
        val minScanBy = floor(currentY).toInt()
        val maxScanBy = floor(currentY + VehicleBalance.VEHICLE_CLEARANCE_HEIGHT).toInt()
        for ((sx, sz) in samplePoints) {
            val bx = floor(sx).toInt()
            val bz = floor(sz).toInt()

            // 水・溶岩には進入させない
            val feetBlock = world.getBlockAt(bx, minScanBy, bz)
            if (feetBlock.type == Material.WATER || feetBlock.type == Material.LAVA) {
                return StepOutcome.Blocked
            }

            // 車両の高さ範囲と重なる衝突ボックスのみを走査（頭上のアーチ・天井を誤検知しない）
            for (by in minScanBy..maxScanBy) {
                val block = world.getBlockAt(bx, by, bz)
                if (block.type.isAir || (block.isPassable && block.type != Material.SNOW)) continue
                for (box in block.collisionShape.boundingBoxes) {
                    val worldMinY = by + box.minY
                    val worldMaxY = by + box.maxY
                    if (worldMaxY <= currentY + 0.02 || worldMinY >= currentY + VehicleBalance.VEHICLE_CLEARANCE_HEIGHT) {
                        continue
                    }
                    if (worldMaxY - currentY > VehicleBalance.MAX_STEP_HEIGHT + 1.0e-6) {
                        return StepOutcome.Blocked
                    }
                    highestObstacleY = max(highestObstacleY ?: worldMaxY, worldMaxY)
                }
            }
        }

        val targetBaseY = highestObstacleY ?: currentY
        val headroomClear = samplePoints.all { (sx, sz) ->
            isColumnHeadroomClear(world, floor(sx).toInt(), floor(sz).toInt(), targetBaseY)
        }
        return VehiclePhysicsLogic.evaluateVerticalStep(
            currentY = currentY,
            obstacleTopY = highestObstacleY,
            headroomClear = headroomClear,
            maxStepHeight = VehicleBalance.MAX_STEP_HEIGHT
        )
    }

    private fun isColumnHeadroomClear(world: World, bx: Int, bz: Int, baseY: Double): Boolean {
        val startCheck = baseY + 0.05
        val endCheck = baseY + VehicleBalance.VEHICLE_CLEARANCE_HEIGHT
        val minBy = floor(startCheck).toInt()
        val maxBy = floor(endCheck).toInt()
        for (by in minBy..maxBy) {
            val block = world.getBlockAt(bx, by, bz)
            if (block.type.isAir || (block.isPassable && block.type != Material.SNOW)) continue
            val boxes = block.collisionShape.boundingBoxes
            for (box in boxes) {
                val worldMinY = by + box.minY
                val worldMaxY = by + box.maxY
                if (worldMaxY > startCheck && worldMinY < endCheck) {
                    return false
                }
            }
        }
        return true
    }

    private fun maxCollisionTopY(block: Block): Double? {
        if (block.type.isAir || (block.isPassable && block.type != Material.SNOW)) return null
        val boxes = block.collisionShape.boundingBoxes
        if (boxes.isEmpty()) return null
        val maxLocalY = boxes.maxOfOrNull { it.maxY } ?: return null
        return block.y + maxLocalY
    }

    private fun findGroundTopYBelow(world: World, x: Double, currentY: Double, z: Double): Double? {
        val bx = floor(x).toInt()
        val bz = floor(z).toInt()
        val startBy = floor(currentY + 0.25).toInt()
        val minBy = (startBy - 4).coerceAtLeast(world.minHeight)
        var bestTop: Double? = null
        for (by in startBy downTo minBy) {
            val block = world.getBlockAt(bx, by, bz)
            val topY = maxCollisionTopY(block) ?: continue
            if (topY <= currentY + 0.25) {
                if (bestTop == null || topY > bestTop) {
                    bestTop = topY
                }
                break
            }
        }
        return bestTop
    }

    private fun checkBumperHits(world: World, state: VehicleState, driver: Player?) {
        val (fx, fz) = VehiclePhysicsLogic.forwardVectorXZ(state.yaw)
        val bumperCenter = Location(
            world,
            state.x + fx * VehicleBalance.BUMPER_REACH_FORWARD,
            state.y + 0.65,
            state.z + fz * VehicleBalance.BUMPER_REACH_FORWARD
        )
        val radius = VehicleBalance.BUMPER_HIT_RADIUS
        for (entity in world.getNearbyEntities(bumperCenter, radius, 1.2, radius)) {
            val living = entity as? LivingEntity ?: continue
            if (living.isDead) continue
            val enemyType = resolveEnemyType(living) ?: continue
            if (!VehiclePhysicsLogic.canTriggerBumperHit(state.speed, enemyType, living.uniqueId, state.bumperCooldowns)) {
                continue
            }

            state.bumperCooldowns[living.uniqueId] = VehicleBalance.BUMPER_HIT_COOLDOWN_TICKS
            if (driver != null) {
                living.damage(VehicleBalance.BUMPER_DAMAGE, driver)
            } else {
                living.damage(VehicleBalance.BUMPER_DAMAGE)
            }

            // 進行方向へ吹き飛ばし
            val dx = living.location.x - state.x
            val dz = living.location.z - state.z
            val len = sqrt(dx * dx + dz * dz)
            val kx = if (len > 0.05) (fx * 0.7 + (dx / len) * 0.3) else fx
            val kz = if (len > 0.05) (fz * 0.7 + (dz / len) * 0.3) else fz
            living.velocity = Vector(
                kx * VehicleBalance.BUMPER_KNOCKBACK_HORIZONTAL,
                VehicleBalance.BUMPER_KNOCKBACK_VERTICAL,
                kz * VehicleBalance.BUMPER_KNOCKBACK_HORIZONTAL
            )

            state.speed *= 0.82
            val fxLoc = living.location.clone().add(0.0, 0.8, 0.0)
            world.playSound(fxLoc, Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK, 1.0f, 0.9f)
            world.spawnParticle(Particle.CRIT, fxLoc, 10, 0.3, 0.3, 0.3, 0.12)
            world.spawnParticle(Particle.SNOWFLAKE, fxLoc, 12, 0.4, 0.3, 0.4, 0.08)
        }
    }

    private fun resolveEnemyType(entity: LivingEntity): EnemyType? {
        val raw = entity.persistentDataContainer.get(PdcKeys.ENEMY_TYPE, PersistentDataType.STRING) ?: return null
        return runCatching { EnemyType.valueOf(raw) }.getOrNull()
    }

    private fun findSafeDismountLocation(world: World, state: VehicleState): Location {
        val (fx, fz) = VehiclePhysicsLogic.forwardVectorXZ(state.yaw)
        val rx = -fz
        val rz = fx
        val candidates = listOf(
            Location(world, state.x + rx * 1.45, state.y, state.z + rz * 1.45),
            Location(world, state.x - rx * 1.45, state.y, state.z - rz * 1.45),
            Location(world, state.x - fx * 1.75, state.y, state.z - fz * 1.75),
            Location(world, state.x, state.y + 1.85, state.z)
        )
        for (cand in candidates) {
            val bx = cand.blockX
            val bz = cand.blockZ
            val by = floor(cand.y + 0.1).toInt()
            for (dy in 0..1) {
                val below = world.getBlockAt(bx, by + dy - 1, bz)
                val feet = world.getBlockAt(bx, by + dy, bz)
                val head = world.getBlockAt(bx, by + dy + 1, bz)
                if (!below.isPassable && feet.isPassable && head.isPassable) {
                    return Location(world, cand.x, (by + dy).toDouble(), cand.z)
                }
            }
        }
        return Location(world, state.x, state.y + 1.85, state.z)
    }

    private fun snapToSafeGround(loc: Location, world: World): Location {
        val bx = loc.blockX
        val bz = loc.blockZ
        val startY = loc.blockY.coerceIn(world.minHeight + 2, world.maxHeight - 3)
        for (delta in 0..6) {
            for (y in listOf(startY + delta, startY - delta).distinct()) {
                if (y <= world.minHeight + 1 || y >= world.maxHeight - 3) continue
                val below = world.getBlockAt(bx, y - 1, bz)
                val feet = world.getBlockAt(bx, y, bz)
                val head = world.getBlockAt(bx, y + 1, bz)
                val topY = maxCollisionTopY(below) ?: continue
                if (feet.isPassable && head.isPassable) {
                    return Location(world, loc.x, topY, loc.z, loc.yaw, 0f)
                }
            }
        }
        return Location(world, loc.x, loc.y, loc.z, loc.yaw, 0f)
    }

    // ---- イベントハンドラ ----

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    fun onBlockPlace(event: BlockPlaceEvent) {
        if (skillService.identifyItem(event.itemInHand) == ItemId.SNOW_VEHICLE) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onUseVehicleItem(event: PlayerInteractEvent) {
        val hand = event.hand ?: return
        if (hand != EquipmentSlot.HAND && hand != EquipmentSlot.OFF_HAND) return
        if (event.action != Action.RIGHT_CLICK_BLOCK && event.action != Action.RIGHT_CLICK_AIR) return
        val item = event.item ?: return
        if (skillService.identifyItem(item) != ItemId.SNOW_VEHICLE) return

        event.isCancelled = true
        val player = event.player
        if (temperatureService.isFrozen(player.uniqueId)) {
            player.sendMessage(mm.deserialize("<aqua>氷漬け中は召喚できません。</aqua>"))
            return
        }

        val spawnLoc = if (event.action == Action.RIGHT_CLICK_BLOCK && event.clickedBlock != null) {
            val clicked = event.clickedBlock!!
            val targetBlock = if (clicked.isPassable) clicked else clicked.getRelative(event.blockFace)
            val below = targetBlock.getRelative(BlockFace.DOWN)
            if (!below.type.isSolid && below.isPassable) {
                player.location.clone()
            } else {
                Location(
                    targetBlock.world,
                    targetBlock.x + 0.5,
                    targetBlock.y.toDouble(),
                    targetBlock.z + 0.5,
                    player.location.yaw,
                    0f
                )
            }
        } else {
            val (fx, fz) = VehiclePhysicsLogic.forwardVectorXZ(player.location.yaw)
            player.location.clone().add(fx * 2.5, 0.0, fz * 2.5)
        }

        val spawned = spawnVehicle(spawnLoc, player) ?: return
        if (player.gameMode != GameMode.CREATIVE && spawned.vehicleId.isNotBlank()) {
            if (item.amount <= 1) {
                if (hand == EquipmentSlot.HAND) {
                    player.inventory.setItemInMainHand(null)
                } else {
                    player.inventory.setItemInOffHand(null)
                }
            } else {
                item.amount -= 1
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onInteractVehicle(event: PlayerInteractEntityEvent) {
        if (event.hand != EquipmentSlot.HAND) return
        val entity = event.rightClicked as? Interaction ?: return
        val part = entity.persistentDataContainer.get(VehiclePdcKeys.VEHICLE_PART, PersistentDataType.STRING)
            ?: return
        val player = event.player

        if (part == "GARAGE") {
            event.isCancelled = true
            trySummonAtGarage(player)
            return
        }

        val vehicleId = entity.persistentDataContainer.get(VehiclePdcKeys.VEHICLE_ID, PersistentDataType.STRING)
            ?: return
        event.isCancelled = true

        if (temperatureService.isFrozen(player.uniqueId)) {
            player.sendMessage(mm.deserialize("<aqua>氷漬け中のため操作できません。</aqua>"))
            return
        }

        when (part) {
            VehiclePdcKeys.PART_DRIVER -> {
                // 運転席付近で氷漬けの味方がいる場合は乗車より救出操作を優先する
                val rescued = (temperatureService as? TemperatureServiceImpl)
                    ?.tryRescueNear(player, entity.location, isRightClick = true) == true
                if (rescued) return
                if (player.isSneaking) {
                    openCargoDialogCallback?.invoke(player, vehicleId)
                } else {
                    mountDriver(player, vehicleId)
                }
            }
            VehiclePdcKeys.PART_CARGO -> {
                openCargoDialogCallback?.invoke(player, vehicleId)
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    fun onDamageVehicleInteraction(event: EntityDamageByEntityEvent) {
        val helper = event.damager as? Player ?: return
        val entity = event.entity as? Interaction ?: return
        val part = entity.persistentDataContainer.get(VehiclePdcKeys.VEHICLE_PART, PersistentDataType.STRING)
            ?: return
        if (part != VehiclePdcKeys.PART_DRIVER && part != VehiclePdcKeys.PART_CARGO) return
        val rescued = (temperatureService as? TemperatureServiceImpl)
            ?.tryRescueNear(helper, entity.location, isRightClick = false) == true
        if (rescued) {
            event.isCancelled = true
        }
    }

    @EventHandler
    fun onDismount(event: EntityDismountEvent) {
        if (transitionInProgress) return
        val player = event.entity as? Player ?: return
        val vehicleId = event.dismounted.persistentDataContainer.get(VehiclePdcKeys.VEHICLE_ID, PersistentDataType.STRING)
            ?: return
        val state = states[vehicleId] ?: return
        if (state.driverId == player.uniqueId) {
            if (state.mountGraceTicks > 0 && !temperatureService.isFrozen(player.uniqueId)) {
                event.isCancelled = true
                return
            }
            state.driverId = null
            state.speed = 0.0
            state.mountGraceTicks = 0
            views[vehicleId]?.clearHeadlight()
            views[vehicleId]?.updateLabelIfDirty(state)
            if (!temperatureService.isFrozen(player.uniqueId)) {
                val world = Bukkit.getWorld(state.worldName) ?: player.world
                val safeExit = findSafeDismountLocation(world, state)
                Bukkit.getScheduler().runTask(plugin, Runnable {
                    if (player.isOnline && !player.isDead && !temperatureService.isFrozen(player.uniqueId)) {
                        safeExit.yaw = player.location.yaw
                        safeExit.pitch = player.location.pitch
                        player.teleport(safeExit)
                        player.playSound(safeExit, Sound.BLOCK_IRON_DOOR_OPEN, 0.65f, 1.1f)
                    }
                })
            }
        }
    }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        val state = findVehicleDrivenBy(event.player.uniqueId) ?: return
        dismountDriver(state, safeTeleport = false)
    }
}
