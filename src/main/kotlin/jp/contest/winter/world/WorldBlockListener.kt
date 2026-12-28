package jp.contest.winter.world

import jp.contest.winter.core.nearParticle

import com.destroystokyo.paper.event.block.BlockDestroyEvent
import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.BlockPos
import jp.contest.winter.api.GamePhase
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.SkillId
import jp.contest.winter.api.ZoneId
import net.kyori.adventure.text.Component
import jp.contest.winter.setup.MapConfigManager
import jp.contest.winter.core.SessionDrops
import jp.contest.winter.skill.SkillServiceImpl
import jp.contest.winter.skill.SkillXpConfig
import org.bukkit.GameMode
import org.bukkit.Material
import org.bukkit.Particle
import org.bukkit.Sound
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.block.BlockState
import org.bukkit.entity.ArmorStand
import org.bukkit.entity.Hanging
import org.bukkit.entity.Player
import org.bukkit.entity.Projectile
import org.bukkit.event.Cancellable
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority.HIGHEST
import org.bukkit.event.EventPriority.MONITOR
import org.bukkit.event.Listener
import org.bukkit.event.block.*
import org.bukkit.event.entity.EntityChangeBlockEvent
import org.bukkit.event.entity.EntityDamageByEntityEvent
import org.bukkit.event.entity.EntityExplodeEvent
import org.bukkit.event.hanging.HangingBreakByEntityEvent
import org.bukkit.event.hanging.HangingPlaceEvent
import org.bukkit.event.player.PlayerArmorStandManipulateEvent
import org.bukkit.event.player.PlayerBucketEmptyEvent
import org.bukkit.event.player.PlayerBucketFillEvent
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.inventory.InventoryHolder
import org.bukkit.block.data.Bisected
import org.bukkit.block.data.Waterlogged
import org.bukkit.block.data.type.Door
import org.bukkit.block.data.type.Bed
import org.bukkit.block.data.type.Piston
import org.bukkit.event.world.StructureGrowEvent
import java.util.UUID
import kotlin.random.Random

internal class WorldBlockListener(
    private val config: MapConfigManager,
    private val rollback: WorldBlockRollbackService,
    private val harvest: HarvestableBlockService,
    private val snowControl: SnowControl,
    private val skills: SkillServiceImpl,
    private val chunkTickets: ChunkTicketRegistry,
    private val canCollectIngredients: (Player) -> Boolean,
    private val sessionPhase: () -> GamePhase = { GamePhase.ACTIVE },
    private val isParticipant: (UUID) -> Boolean = { true },
    private val isDestructibleBarricade: (Block) -> Boolean = { false },
    private val sessionId: () -> String
) : Listener {
    private val placed get() = rollback.playerPlacedBlocks
    private val defensePlacementXp = DefensePlacementXp { skills.skillXpConfig.defensePlacement }

    fun resetDefensePlacementXp() = defensePlacementXp.clear()

    private fun canActivelyModify(player: Player, block: Block): Boolean =
        WorldBlockRules.canActivelyModifyWorld(
            gameMode = player.gameMode,
            phase = sessionPhase(),
            isRecovering = rollback.isRecovering,
            isParticipant = isParticipant(player.uniqueId),
            worldTracked = rollback.tracks(block)
        )

    private fun locked(block: Block): Boolean {
        val key = WorldBlock(block)
        val local = config.base(block.location) ?: return true
        if (harvest.waiting(key) ||
            isDestructibleBarricade(block) ||
            config.hearthRegion.containsBlock(local.blockX, local.blockY, local.blockZ)
        ) return true
        fun supports(point: AnchorPoint): Boolean {
            val pos = point.toBlockPos()
            return local.blockX == pos.x && local.blockZ == pos.z && local.blockY in pos.y - 1..pos.y
        }
        val anchors = config.currentConfig.mapAnchors
        return anchors.nabePots.any { supports(it.point) } ||
            anchors.gateThermometers.any { supports(it.point) } ||
            anchors.futons.any { supports(it.point) } ||
            supports(anchors.repairDepot) ||
            config.dashboardAnchor?.let(::supports) == true ||
            config.garageAnchor?.let(::supports) == true ||
            config.mochiUsus.any(::supports) ||
            config.shrineBoxes.any(::supports)
    }

    private fun canBreakOrMutateActiveBlock(block: Block): Boolean {
        val key = WorldBlock(block)
        val playerPlaced = key in placed
        val pos = config.base(block.location)?.let(BlockPos::from) ?: return false
        val zones = config.currentConfig.mapAnchors.zones
        val zone = config.zoneAt(block.location.add(0.5, 0.5, 0.5))
        return WorldBlockRules.canBreak(zones, pos, playerPlaced, locked(block), zone)
    }

    private fun resolveActingPlayer(damager: Any?): Player? = when (damager) {
        is Player -> damager
        is Projectile -> damager.shooter as? Player
        else -> null
    }

    private fun inZone(block: Block) = config.zoneAt(block.location) != null

    // 記録に失敗した変更をサーバーがそのまま適用しないようにする。
    private inline fun Cancellable.persist(action: () -> Unit) {
        try {
            action()
        } catch (e: Exception) {
            isCancelled = true
            throw e
        }
    }

    private fun checkBreak(event: BlockBreakEvent) {
        val block = event.block
        if (event.player.gameMode == GameMode.CREATIVE) return
        if (!canActivelyModify(event.player, block)) {
            event.isCancelled = true
            return
        }
        val key = WorldBlock(block)
        if (harvest.waiting(key)) {
            event.isCancelled = true
            if (harvest.shouldNotifyWaiting(key)) {
                event.player.sendActionBar(Component.text("この採取ポイントは復活待ちです。"))
            }
            return
        }
        val playerPlaced = key in placed
        val zones = config.currentConfig.mapAnchors.zones
        val pos = config.base(block.location)?.let(BlockPos::from) ?: run {
            event.isCancelled = true
            return
        }
        val zone = config.zoneAt(block.location.add(0.5, 0.5, 0.5))
        val protected = locked(block) || WorldBlockRules.protectedLog(zones, pos, block.type, zone)
        if (!playerPlaced) {
            val waterAbove = block.type == Material.MAGMA_BLOCK && zone == ZoneId.CAVE &&
                block.relativeInBuildHeight(BlockFace.UP)?.type == Material.WATER
            when (harvest.breakDecision(block.type, zone, waterAbove, protected)) {
                HarvestBreak.HARVEST -> if (tryHarvest(event, key, zone)) return
                HarvestBreak.PROTECT -> {
                    event.isCancelled = true
                    return
                }
                HarvestBreak.NORMAL -> Unit
            }
        }
        if (!WorldBlockRules.canBreak(zones, pos, playerPlaced, protected, zone)) event.isCancelled = true
    }

    private fun tryHarvest(event: BlockBreakEvent, key: WorldBlock, zone: ZoneId?): Boolean {
        val block = event.block
        val material = block.type
        val rule = harvest.ruleFor(material) ?: return false
        if (rule.pickaxeRequired && !event.player.inventory.itemInMainHand.type.name.endsWith("_PICKAXE")) {
            event.isCancelled = true
            return true
        }
        val original = block.blockData
        val ticket = "harvest:${key.world}:${key.pos}"
        val harvested = harvest.harvest(key, material,
            restore = {
                block.setBlockData(original, false)
                chunkTickets.release(ticket)
            },
            replace = {
                event.isCancelled = true
                event.isDropItems = false
                event.expToDrop = 0
                rollback.record(block)
                chunkTickets.hold(ticket, block.world, block.x.toDouble(), block.z.toDouble(), 0.0)
                try {
                    block.setType(it, false)
                } catch (e: Exception) {
                    chunkTickets.release(ticket)
                    throw e
                }
            },
            give = { item, count ->
                reward(event.player, item, count)
                if (rule.pickaxeRequired) {
                    val center = block.location.add(0.5, 0.5, 0.5)
                    block.world.playSound(center, Sound.BLOCK_STONE_HIT, 1.0f, 1.0f)
                    block.world.nearParticle(Particle.BLOCK, center, 14, 0.35, 0.35, 0.35, 0.04, original)
                }
            },
            awardTechXp = { xp ->
                if (canCollectIngredients(event.player) && (rule.pickaxeRequired || zone == ZoneId.MOUNTAIN)) {
                    skills.addSkillExp(event.player, SkillId.TECH, xp)
                }
            }
        )
        if (harvested && WorldBlockRules.dropsMountainMushroom(zone, material, Random.nextDouble()) &&
            canCollectIngredients(event.player)) {
            reward(event.player, ItemId.WILD_MUSHROOM, 1)
        }
        if (harvested && canCollectIngredients(event.player)) {
            HarvestBonus.roll(rule.pickaxeRequired)?.let { (item, count) ->
                reward(event.player, item, count)
                event.player.sendActionBar(Component.text("おまけ：${item.displayName} ×$count を見つけた！"))
            }
        }
        return harvested
    }

    private fun reward(player: Player, item: ItemId, count: Int) {
        val location = player.location
        player.inventory.addItem(skills.createItem(item, count)).values.forEach {
            SessionDrops.drop(player.world, player.location, it, sessionId())
        }
        player.playSound(location, Sound.ENTITY_ITEM_PICKUP, 0.75f, 1.05f + Random.nextFloat() * 0.30f)
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun broken(event: BlockBreakEvent) = event.persist {
        checkBreak(event)
        if (event.isCancelled) return@persist
        val block = event.block
        if (!rollback.tracks(block)) return@persist
        changed(block)
        // ドア・ベッドのもう片方は別の破壊イベントが届かないことがある。
        when (val data = block.blockData) {
            is Bed -> block.relativeInBuildHeight(
                if (data.part == Bed.Part.FOOT) data.facing else data.facing.oppositeFace
            )?.let(::changed)
            is Door -> {
                val other = block.relativeInBuildHeight(if (data.half == Bisected.Half.TOP) BlockFace.DOWN else BlockFace.UP)
                if (other != null && other.type == block.type && (other.blockData as? Door)?.half != data.half) changed(other)
            }
        }
    }

    private fun changed(block: Block) {
        rollback.beforeReplace(block)
    }

    private fun BlockPlaceEvent.previous(): List<BlockState> =
        if (this is BlockMultiPlaceEvent) replacedBlockStates else listOf(blockReplacedState)

    private fun checkPlace(event: BlockPlaceEvent) {
        if (event.player.gameMode == GameMode.CREATIVE) return
        if (!canActivelyModify(event.player, event.block)) {
            event.isCancelled = true
            return
        }
        if (event.previous().any { !WorldBlockRules.canPlace(locked(it.block)) }) event.isCancelled = true
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun placed(event: BlockPlaceEvent) = event.persist {
        checkPlace(event)
        if (event.isCancelled) return@persist
        if (!rollback.tracks(event.block) || !event.canBuild()) return@persist
        for (before in event.previous()) {
            val block = before.block
            rollback.record(block, before)
            // 既存の雪層やハーフブロックへの追加で元のブロックを破壊可能にしない。
            if (block.inBuildHeight && before.type != block.type) placed.add(WorldBlock(block))
        }
    }

    @EventHandler(priority = MONITOR, ignoreCancelled = true)
    fun awardDefensePlacement(event: BlockPlaceEvent) {
        val block = event.block
        val player = event.player
        if (!event.canBuild() || !rollback.tracks(block) ||
            (player.gameMode != GameMode.SURVIVAL && player.gameMode != GameMode.ADVENTURE) ||
            !canCollectIngredients(player) || event.blockReplacedState.type == block.type ||
            BaseStructureCategory.classify(block.type) != BaseStructureCategory.BARRICADE
        ) return
        val local = config.base(block.location) ?: return
        val town = config.currentConfig.mapAnchors.zones[ZoneId.BASE_TOWN] ?: return
        if (!town.contains(local)) return
        val xp = defensePlacementXp.claim(player.uniqueId, BlockPos.from(local), System.nanoTime())
        if (xp > 0) skills.addSkillExp(player, SkillId.TECH, xp)
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun form(event: BlockFormEvent) = event.persist {
        if (event.newState.type == Material.SNOW && snowControl.denied(event.block)) {
            event.isCancelled = true
            return@persist
        }
        rollback.record(event.block)
        if (event.newState.type == Material.SNOW && rollback.tracks(event.block)) {
            event.block.relativeInBuildHeight(BlockFace.DOWN)?.let { rollback.record(it) }
        }
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun fade(event: BlockFadeEvent) = event.persist { changed(event.block) }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun burn(event: BlockBurnEvent) = event.persist { changed(event.block) }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun decay(event: LeavesDecayEvent) = event.persist { changed(event.block) }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun destroy(event: BlockDestroyEvent) = event.persist {
        if (harvest.waiting(WorldBlock(event.block))) event.isCancelled = true
        else changed(event.block)
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun grow(event: BlockGrowEvent) = event.persist { rollback.record(event.block) }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun spread(event: BlockSpreadEvent) = form(event)

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun tree(event: StructureGrowEvent) = event.persist { event.blocks.forEach { rollback.record(it.block) } }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun flow(event: BlockFromToEvent) = event.persist {
        rollback.record(event.block)
        val target = event.toBlock
        if (target.inBuildHeight) rollback.record(target)
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun fluid(event: FluidLevelChangeEvent) = event.persist { rollback.record(event.block) }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun empty(event: PlayerBucketEmptyEvent) = event.persist {
        if (event.player.gameMode != GameMode.CREATIVE &&
            (!canActivelyModify(event.player, event.block) ||
                locked(event.block) ||
                (event.block == event.blockClicked && !canBreakOrMutateActiveBlock(event.blockClicked)))
        ) {
            event.isCancelled = true
            return@persist
        }
        rollback.record(event.block)
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun fill(event: PlayerBucketFillEvent) = event.persist {
        if (event.player.gameMode != GameMode.CREATIVE &&
            (!canActivelyModify(event.player, event.block) || !canBreakOrMutateActiveBlock(event.block))
        ) {
            event.isCancelled = true
            return@persist
        }
        changed(event.block)
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun entity(event: EntityChangeBlockEvent) = event.persist {
        if (harvest.waiting(WorldBlock(event.block))) event.isCancelled = true
        else changed(event.block)
    }

    private fun explosion(blocks: MutableList<Block>) {
        blocks.removeIf { rollback.tracks(it) && (!it.inBuildHeight || locked(it) || (inZone(it) && WorldBlock(it) !in placed)) }
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun explode(event: EntityExplodeEvent) = event.persist {
        explosion(event.blockList())
        event.blockList().forEach(::changed)
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun explode(event: BlockExplodeEvent) = event.persist {
        explosion(event.blockList())
        if (rollback.tracks(event.block)) rollback.record(event.block, event.explodedBlockState)
        event.blockList().forEach(::changed)
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun fertilize(event: BlockFertilizeEvent) = event.persist { event.blocks.forEach { rollback.record(it.block) } }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun cauldron(event: CauldronLevelChangeEvent) = event.persist { rollback.record(event.block) }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun interact(event: PlayerInteractEvent) = event.persist {
        val block = event.clickedBlock ?: return@persist
        // 樹皮剥ぎ・耕作・道作りやスイッチの操作は BlockBreakEvent を経由しない。
        if (event.action != Action.RIGHT_CLICK_BLOCK && event.action != Action.PHYSICAL) return@persist
        if (event.player.gameMode != GameMode.CREATIVE) {
            if (!canActivelyModify(event.player, block)) {
                if (WorldBlockRules.shouldCancelWaitingInteract(
                        event.action,
                        block.type,
                        event.item?.type,
                        block.state is InventoryHolder
                    )
                ) {
                    event.isCancelled = true
                }
                return@persist
            }
            if (!canBreakOrMutateActiveBlock(block) &&
                WorldBlockRules.isBlockMutatingInteraction(event.action, block.type, event.item?.type)
            ) {
                event.isCancelled = true
                return@persist
            }
        }
        if (!rollback.tracks(block)) return@persist
        rollback.record(block)
        val door = block.blockData as? Door ?: return@persist
        block.relativeInBuildHeight(if (door.half == Bisected.Half.TOP) BlockFace.DOWN else BlockFace.UP)
            ?.let { rollback.record(it) }
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun hangingBreak(event: HangingBreakByEntityEvent) {
        val player = resolveActingPlayer(event.remover) ?: return
        if (player.gameMode == GameMode.CREATIVE) return
        val block = event.entity.location.block
        if (!canActivelyModify(player, block) || !canBreakOrMutateActiveBlock(block)) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun hangingPlace(event: HangingPlaceEvent) {
        val player = event.player ?: return
        if (player.gameMode == GameMode.CREATIVE) return
        if (!canActivelyModify(player, event.block) || locked(event.block)) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun interactEntity(event: PlayerInteractEntityEvent) {
        val entity = event.rightClicked
        if (entity !is Hanging && entity !is ArmorStand) return
        if (event.player.gameMode == GameMode.CREATIVE) return
        val block = entity.location.block
        if (!canActivelyModify(event.player, block) || !canBreakOrMutateActiveBlock(block)) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun armorStandManipulate(event: PlayerArmorStandManipulateEvent) {
        if (event.player.gameMode == GameMode.CREATIVE) return
        val block = event.rightClicked.location.block
        if (!canActivelyModify(event.player, block) || !canBreakOrMutateActiveBlock(block)) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun entityDamageDecoration(event: EntityDamageByEntityEvent) {
        val target = event.entity
        if (target !is Hanging && target !is ArmorStand) return
        val player = resolveActingPlayer(event.damager) ?: return
        if (player.gameMode == GameMode.CREATIVE) return
        val block = target.location.block
        if (!canActivelyModify(player, block) || !canBreakOrMutateActiveBlock(block)) {
            event.isCancelled = true
        }
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun extend(event: BlockPistonExtendEvent) = checkPiston(event, event.blocks)

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun retract(event: BlockPistonRetractEvent) = checkPiston(event, event.blocks)

    private fun checkPiston(event: BlockPistonEvent, blocks: List<Block>) = event.persist {
        val base = event.block
        if (!rollback.tracks(base)) return@persist
        val head = base.relativeInBuildHeight((base.blockData as? Piston)?.facing ?: event.direction)
        val destinations = blocks.mapNotNull { it.relativeInBuildHeight(event.direction) }
        if (head == null || destinations.size != blocks.size || locked(head) ||
            (blocks + destinations).any { !it.inBuildHeight || locked(it) } ||
            blocks.any { inZone(it) && WorldBlock(it) !in placed }) {
            event.isCancelled = true
            return@persist
        }
        rollback.record(base)
        rollback.record(head)
        val moving = blocks.map { WorldBlock(it) in placed }
        blocks.forEach(::changed)
        destinations.forEachIndexed { index, block ->
            changed(block)
            if (moving[index]) placed.add(WorldBlock(block))
        }
    }
}

internal class DefensePlacementXp(
    private val xpPerPlacement: () -> Int = { SkillXpConfig.DEFAULT.defensePlacement }
) {
    private val creditedPositions = mutableSetOf<BlockPos>()
    private val lastAward = mutableMapOf<UUID, Long>()

    fun claim(playerId: UUID, pos: BlockPos, now: Long): Int {
        val last = lastAward[playerId]
        if (last != null && now - last < 5_000_000_000L) return 0
        // 節をまたいでも、同じ拠点座標への置き直しで経験値を繰り返し得られないようにする。
        if (!creditedPositions.add(pos)) return 0
        lastAward[playerId] = now
        return xpPerPlacement().coerceAtLeast(0)
    }

    fun clear() {
        creditedPositions.clear()
        lastAward.clear()
    }
}
