package jp.contest.winter.world

import com.destroystokyo.paper.event.block.BlockDestroyEvent
import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.ZoneId
import jp.contest.winter.setup.MapConfigManager
import jp.contest.winter.skill.SkillServiceImpl
import org.bukkit.GameMode
import org.bukkit.Material
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.block.BlockState
import org.bukkit.entity.Player
import org.bukkit.event.Cancellable
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority.HIGHEST
import org.bukkit.event.Listener
import org.bukkit.event.block.*
import org.bukkit.event.entity.EntityChangeBlockEvent
import org.bukkit.event.entity.EntityExplodeEvent
import org.bukkit.event.player.PlayerBucketEmptyEvent
import org.bukkit.event.player.PlayerBucketFillEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.block.data.Bisected
import org.bukkit.block.data.type.Door
import org.bukkit.block.data.type.Bed
import org.bukkit.block.data.type.Piston
import org.bukkit.event.world.StructureGrowEvent

internal class WorldBlockListener(
    private val config: MapConfigManager,
    private val rollback: WorldBlockRollbackService,
    private val harvest: HarvestableBlockService,
    private val snowControl: SnowControl,
    private val skills: SkillServiceImpl
) : Listener {
    private val placed get() = rollback.playerPlacedBlocks
    private fun Player.restricted() = gameMode == GameMode.SURVIVAL || gameMode == GameMode.ADVENTURE

    private fun locked(block: Block): Boolean {
        val key = WorldBlock(block)
        if (harvest.waiting(key) || config.hearthRegion.containsBlock(block.x, block.y, block.z)) return true
        fun supports(point: AnchorPoint): Boolean {
            val pos = point.toBlockPos()
            return block.x == pos.x && block.z == pos.z && block.y in pos.y - 1..pos.y
        }
        return config.currentConfig.mapAnchors.nabePots.any { supports(it.point) } || config.mochiUsus.any(::supports)
    }

    private fun inZone(block: Block) = config.currentConfig.zoneAt(block.location) != null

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
        if (!rollback.tracks(block) || !event.player.restricted()) return
        val key = WorldBlock(block)
        val playerPlaced = key in placed
        val zones = config.currentConfig.mapAnchors.zones
        val town = zones[ZoneId.BASE_TOWN]
        val protected = locked(block) || WorldBlockRules.protectedLog(town, key.pos, block.type)
        // 設置した薪を原木として無限に再採取できないよう、設置物は通常破壊する。
        if (!protected && !playerPlaced && tryHarvest(event, key)) return
        if (!WorldBlockRules.canBreak(zones, key.pos, playerPlaced, protected)) event.isCancelled = true
    }

    private fun tryHarvest(event: BlockBreakEvent, key: WorldBlock): Boolean {
        val block = event.block
        val original = block.blockData
        return harvest.harvest(key, block.type,
            restore = { block.setBlockData(original, false) },
            replace = {
                event.isCancelled = true
                event.isDropItems = false
                event.expToDrop = 0
                rollback.record(block)
                block.setType(it, false)
            },
            give = { item, count -> reward(event.player, item, count) }
        )
    }

    private fun reward(player: Player, item: ItemId, count: Int) {
        player.inventory.addItem(skills.createItem(item, count)).values.forEach {
            player.world.dropItem(player.location, it)
        }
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
            is Bed -> changed(block.getRelative(if (data.part == Bed.Part.FOOT) data.facing else data.facing.oppositeFace))
            is Door -> {
                val other = block.getRelative(if (data.half == Bisected.Half.TOP) BlockFace.DOWN else BlockFace.UP)
                if (other.type == block.type && (other.blockData as? Door)?.half != data.half) changed(other)
            }
        }
    }

    private fun changed(block: Block) {
        rollback.beforeReplace(block)
    }

    private fun BlockPlaceEvent.previous(): List<BlockState> =
        if (this is BlockMultiPlaceEvent) replacedBlockStates else listOf(blockReplacedState)

    private fun checkPlace(event: BlockPlaceEvent) {
        if (rollback.tracks(event.block) && event.player.restricted() &&
            event.previous().any { !WorldBlockRules.canPlace(locked(it.block)) }) event.isCancelled = true
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun placed(event: BlockPlaceEvent) = event.persist {
        checkPlace(event)
        if (event.isCancelled) return@persist
        if (!rollback.tracks(event.block) || !event.canBuild()) return@persist
        for (before in event.previous()) {
            rollback.record(before.block, before)
            // 既存の雪層やハーフブロックへの追加で元のブロックを破壊可能にしない。
            if (before.type != before.block.type) placed.add(WorldBlock(before.block))
        }
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun form(event: BlockFormEvent) = event.persist {
        if (event.newState.type == Material.SNOW && snowControl.denied(event.block)) {
            event.isCancelled = true
            return@persist
        }
        rollback.record(event.block)
        if (event.newState.type == Material.SNOW && rollback.tracks(event.block)) {
            rollback.record(event.block.getRelative(BlockFace.DOWN))
        }
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun fade(event: BlockFadeEvent) = event.persist { changed(event.block) }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun burn(event: BlockBurnEvent) = event.persist { changed(event.block) }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun decay(event: LeavesDecayEvent) = event.persist { changed(event.block) }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun destroy(event: BlockDestroyEvent) = event.persist { changed(event.block) }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun grow(event: BlockGrowEvent) = event.persist { rollback.record(event.block) }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun spread(event: BlockSpreadEvent) = form(event)

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun tree(event: StructureGrowEvent) = event.persist { event.blocks.forEach { rollback.record(it.block) } }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun flow(event: BlockFromToEvent) = event.persist {
        rollback.record(event.block)
        rollback.record(event.toBlock)
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun fluid(event: FluidLevelChangeEvent) = event.persist { rollback.record(event.block) }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun empty(event: PlayerBucketEmptyEvent) = event.persist { rollback.record(event.block) }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun fill(event: PlayerBucketFillEvent) = event.persist { changed(event.block) }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun entity(event: EntityChangeBlockEvent) = event.persist { changed(event.block) }

    private fun explosion(blocks: MutableList<Block>) {
        blocks.removeIf { rollback.tracks(it) && (locked(it) || (inZone(it) && WorldBlock(it) !in placed)) }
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
        if (!rollback.tracks(block)) return@persist
        // 樹皮剥ぎ・耕作・道作りやスイッチの操作は BlockBreakEvent を経由しない。
        if (event.action != Action.RIGHT_CLICK_BLOCK && event.action != Action.PHYSICAL) return@persist
        rollback.record(block)
        val door = block.blockData as? Door ?: return@persist
        rollback.record(block.getRelative(if (door.half == Bisected.Half.TOP) BlockFace.DOWN else BlockFace.UP))
    }

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun extend(event: BlockPistonExtendEvent) = checkPiston(event, event.blocks)

    @EventHandler(priority = HIGHEST, ignoreCancelled = true)
    fun retract(event: BlockPistonRetractEvent) = checkPiston(event, event.blocks)

    private fun checkPiston(event: BlockPistonEvent, blocks: List<Block>) = event.persist {
        val base = event.block
        if (!rollback.tracks(base)) return@persist
        val head = base.getRelative((base.blockData as? Piston)?.facing ?: event.direction)
        val destinations = blocks.map { it.getRelative(event.direction) }
        if (locked(head) || (blocks + destinations).any { locked(it) } ||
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
