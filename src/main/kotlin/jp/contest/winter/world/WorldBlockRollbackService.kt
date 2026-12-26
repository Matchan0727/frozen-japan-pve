package jp.contest.winter.world

import jp.contest.winter.api.BlockPos
import jp.contest.winter.api.BoundingBox3i
import jp.contest.winter.api.GamePhase
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.ZoneId
import org.bukkit.GameMode
import org.bukkit.Material
import org.bukkit.block.Block
import org.bukkit.block.BlockState
import org.bukkit.block.TileState
import org.bukkit.event.block.Action
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import kotlin.random.Random

internal data class WorldBlock(val world: UUID, val pos: BlockPos) {
    constructor(block: Block) : this(block.world.uid, BlockPos(block.x, block.y, block.z))
}

/** ブロック復元の進捗スナップショット。 */
data class RecoveryProgress(
    val restoredBlocks: Int,
    val totalBlocks: Int,
    val preparing: Boolean = false
) {
    val percent: Int
        get() = when {
            preparing || totalBlocks <= 0 -> 0
            restoredBlocks >= totalBlocks -> 99
            else -> ((restoredBlocks * 100) / totalBlocks).coerceIn(0, 99)
        }
}

/** 変更前の状態を座標ごとに一度だけ永続化する。暗転では記録を閉じない。 */
class WorldBlockRollbackService internal constructor(
    private val journal: BlockRollbackJournal,
    private val storage: BlockStorage = PaperBlockStorage(),
    private val nanoTime: () -> Long = System::nanoTime
) {
    private val recorded = mutableSetOf<WorldBlock>()
    private val liveTiles = mutableMapOf<WorldBlock, BlockState>()
    internal val playerPlacedBlocks = mutableSetOf<WorldBlock>()
    private val worlds = mutableSetOf<UUID>()
    internal val active get() = worlds.isNotEmpty()
    internal var pendingRecovery = true
        private set
    private var recovery: Recovery? = null

    val isRecovering: Boolean
        get() = recovery != null

    var onRecoveryCompleted: ((restoredCount: Int) -> Unit)? = null

    fun recoveryProgress(): RecoveryProgress? {
        val work = recovery ?: return null
        return when {
            work.blocks == null -> RecoveryProgress(0, 0, preparing = true)
            work.deletion != null -> RecoveryProgress(work.count, work.count, preparing = false)
            else -> RecoveryProgress(work.restored, work.count, preparing = false)
        }
    }

    private class Recovery(val loading: CompletableFuture<RecoveryRecords>) {
        var blocks: Iterator<Map.Entry<WorldBlock, BlockSnapshot>>? = null
        var waiting: Map.Entry<WorldBlock, BlockSnapshot>? = null
        var count = 0
        var restored = 0
        var deletion: CompletableFuture<Unit>? = null
    }

    internal fun include(world: UUID) {
        check(!pendingRecovery) { "未復旧のブロック記録が残っています" }
        worlds.add(world)
    }

    internal fun tracks(world: UUID) = world in worlds
    internal fun tracks(block: Block) = active && tracks(block.world.uid)

    internal fun remember(key: WorldBlock, capture: () -> BlockSnapshot) {
        if (!tracks(key.world) || key in recorded) return
        journal.append(key, capture())
        recorded.add(key)
    }

    /** 除雪前に雪層と地面を記録する。 */
    internal fun recordSnowSurface(blocks: Collection<Block>) {
        for (block in blocks) {
            check(tracks(block))
            remember(WorldBlock(block)) { BlockSnapshot(block.blockData.asString) }
        }
    }

    fun record(block: Block, replaced: BlockState? = null) {
        if (!tracks(block)) return
        val key = WorldBlock(block)
        remember(key) {
            val state = replaced ?: block.state
            if (state is TileState) liveTiles[key] = state
            PaperBlockStorage.capture(state)
        }
    }

    /** 敵の破壊・修復・除雪で既存のブロックを置き換える直前に呼ぶ。 */
    fun beforeReplace(block: Block) {
        if (!tracks(block)) return
        record(block)
        playerPlacedBlocks.remove(WorldBlock(block))
    }

    /** 変更前スナップショットを必ず記録する（`beforeReplace` と同一管理）。 */
    fun recordBeforeChange(block: Block) = beforeReplace(block)

    internal fun finish() {
        if (!active) return
        pendingRecovery = true
        worlds.clear()
        playerPlacedBlocks.clear()
        recorded.clear()
    }

    internal fun beginRecovery() {
        check(!active)
        if (pendingRecovery && recovery == null) recovery = Recovery(journal.prepareRecovery())
    }

    /** 1 tick に最大 200 ブロックを復元する。チャンクの保存は Paper の自動保存に任せる。 */
    internal fun tickRecovery(onRestoreStart: () -> Unit = {}): Int? {
        val work = recovery ?: return null
        try {
            val deletion = work.deletion
            if (deletion != null) {
                if (!deletion.isDone) return null
                deletion.join()
                return completeRecovery(work.count)
            }
            if (work.blocks == null) {
                if (!work.loading.isDone) return null
                val records = work.loading.join()
                if (!records.exists) return completeRecovery(0)
                val missing = records.worlds.filterNot(storage::loaded)
                check(missing.isEmpty()) { "復元対象のワールドが未ロードです $missing" }
                work.blocks = records.blocks.iterator()
                work.count = records.blocks.size
                if (work.count > 0) {
                    storage.prepareChunks(records.blocks.keys)
                    onRestoreStart()
                }
            }
            val blocks = checkNotNull(work.blocks)
            if (work.waiting != null || blocks.hasNext()) {
                val start = nanoTime()
                repeat(200) { index ->
                    if (index > 0 && nanoTime() - start >= 2_000_000L) return null
                    val next = work.waiting ?: if (blocks.hasNext()) blocks.next() else return null
                    val (key, snapshot) = next
                    if (!storage.ready(key)) {
                        work.waiting = next
                        return null
                    }
                    work.waiting = null
                    val live = liveTiles[key]
                    if (live == null) storage.restore(key, snapshot)
                    else check(live.update(true, false)) { "ブロックエンティティ復元失敗 $key" }
                    work.restored++
                }
                return null
            }
            work.deletion = journal.complete()
            return null
        } catch (e: Exception) {
            storage.releaseChunks()
            recovery = null
            throw if (e is CompletionException) e.cause ?: e else e
        }
    }

    internal fun completeRecovery(count: Int): Int {
        storage.releaseChunks()
        liveTiles.clear()
        recovery = null
        pendingRecovery = false
        onRecoveryCompleted?.invoke(count)
        return count
    }

    internal fun shutdown() {
        storage.releaseChunks()
        finish()
        journal.close()
    }
}

data class HarvestableBlockRule(
    val matches: (Material) -> Boolean,
    val item: ItemId,
    val amount: Int,
    val temporary: Material,
    val respawnSeconds: Int,
    val maxAmount: Int = amount,
    val deepslateTemporary: Material = temporary,
    val pickaxeRequired: Boolean = false,
    val techXp: Int = 0
) {
    fun replacement(material: Material) =
        if (material.name.startsWith("DEEPSLATE_")) deepslateTemporary else temporary
    companion object {
        fun isLog(material: Material) = material.name.endsWith("_LOG") || material.name.endsWith("_WOOD")

        fun ores() = listOf(
            HarvestableBlockRule(
                { it == Material.COAL_ORE || it == Material.DEEPSLATE_COAL_ORE },
                ItemId.BINCHOTAN, 1, Material.COBBLESTONE, 30, 2, Material.COBBLED_DEEPSLATE, true, techXp = 4
            ),
            HarvestableBlockRule(
                { it == Material.IRON_ORE || it == Material.DEEPSLATE_IRON_ORE },
                ItemId.SCRAP, 1, Material.COBBLESTONE, 35, 2, Material.COBBLED_DEEPSLATE, true, techXp = 5
            ),
            HarvestableBlockRule(
                { it == Material.GOLD_ORE || it == Material.DEEPSLATE_GOLD_ORE || it == Material.MAGMA_BLOCK },
                ItemId.YUNOHANA, 1, Material.BASALT, 60, 1, Material.COBBLED_DEEPSLATE, true, techXp = 10
            )
        )

        fun logs(seconds: Int = 25) = HarvestableBlockRule(
            ::isLog,
            ItemId.FIREWOOD, 1, Material.AIR, seconds, techXp = 2
        )
    }
}

internal enum class HarvestBreak { NORMAL, PROTECT, HARVEST }

internal class HarvestableBlockService(private val rules: List<HarvestableBlockRule>) {
    private data class Pending(val deadline: Long, val restore: () -> Unit, var nextNotice: Long = 0)
    private val pending = mutableMapOf<WorldBlock, Pending>()
    private var now = 0L

    fun waiting(key: WorldBlock) = key in pending

    fun shouldNotifyWaiting(key: WorldBlock): Boolean {
        val entry = pending[key] ?: return false
        if (now < entry.nextNotice) return false
        entry.nextNotice = now + 40
        return true
    }

    fun breakDecision(material: Material, zone: ZoneId?, waterAbove: Boolean, protected: Boolean): HarvestBreak {
        val rule = ruleFor(material) ?: return HarvestBreak.NORMAL
        if (!rule.pickaxeRequired) return if (protected) HarvestBreak.NORMAL else HarvestBreak.HARVEST
        if (zone != ZoneId.CAVE) return HarvestBreak.NORMAL
        return if (material == Material.MAGMA_BLOCK && waterAbove) HarvestBreak.PROTECT else HarvestBreak.HARVEST
    }

    fun ruleFor(material: Material) = rules.firstOrNull { it.matches(material) }

    fun harvest(key: WorldBlock, material: Material, restore: () -> Unit, replace: (Material) -> Unit,
                give: (ItemId, Int) -> Unit, awardTechXp: (Int) -> Unit = {}): Boolean {
        if (waiting(key)) return false
        val rule = ruleFor(material) ?: return false
        replace(rule.replacement(material))
        pending[key] = Pending(now + rule.respawnSeconds * 20L, restore)
        give(rule.item, Random.nextInt(rule.amount, rule.maxAmount + 1))
        if (rule.techXp > 0) awardTechXp(rule.techXp)
        return true
    }

    fun tick(ticks: Long) {
        now += ticks
        pending.entries.removeIf { (_, entry) ->
            if (now < entry.deadline) return@removeIf false
            entry.restore()
            true
        }
    }

    fun restoreAll() {
        val entries = pending.values.iterator()
        while (entries.hasNext()) {
            entries.next().restore()
            entries.remove()
        }
    }
}

internal object WorldBlockRules {
    fun canActivelyModifyWorld(
        gameMode: GameMode,
        phase: GamePhase,
        isRecovering: Boolean,
        isParticipant: Boolean,
        worldTracked: Boolean
    ): Boolean {
        if (gameMode == GameMode.CREATIVE) return true
        if (gameMode != GameMode.SURVIVAL && gameMode != GameMode.ADVENTURE) return false
        return phase == GamePhase.ACTIVE && !isRecovering && isParticipant && worldTracked
    }

    fun dropsMountainMushroom(zone: ZoneId?, material: Material, roll: Double): Boolean =
        zone == ZoneId.MOUNTAIN && HarvestableBlockRule.isLog(material) && roll < 0.25

    // 気温・HUD 用の雪山は採掘可能。範囲が重なる場合は町・橋・市街地の保護を優先する。
    private val protectedZones = setOf(ZoneId.BASE_TOWN, ZoneId.BRIDGE_RIVER, ZoneId.CITY)

    fun inProtectedColumn(zones: Map<ZoneId, BoundingBox3i>, x: Int, z: Int): Boolean =
        protectedZones.any { zone ->
            val box = zones[zone] ?: return@any false
            x in box.minX..box.maxX && z in box.minZ..box.maxZ
        }

    fun isProtectedArea(zones: Map<ZoneId, BoundingBox3i>, pos: BlockPos, zone: ZoneId? = null): Boolean =
        inProtectedColumn(zones, pos.x, pos.z) ||
            zone == ZoneId.CAVE ||
            zones[ZoneId.CAVE]?.contains(pos.x, pos.y, pos.z) == true

    // 他のエリアと重なっていても町・橋・市街地（高さ無制限カラム）および洞窟の原木保護を優先する。
    fun protectedLog(
        zones: Map<ZoneId, BoundingBox3i>,
        pos: BlockPos,
        material: Material,
        zone: ZoneId? = null
    ): Boolean = HarvestableBlockRule.isLog(material) && isProtectedArea(zones, pos, zone)

    fun protectedLog(town: BoundingBox3i?, pos: BlockPos, material: Material): Boolean =
        if (town == null) false else protectedLog(mapOf(ZoneId.BASE_TOWN to town), pos, material)

    fun canBreak(
        zones: Map<ZoneId, BoundingBox3i>,
        pos: BlockPos,
        placed: Boolean,
        locked: Boolean,
        zone: ZoneId? = null
    ): Boolean = !locked && (placed || !isProtectedArea(zones, pos, zone))

    fun canPlace(locked: Boolean) = !locked

    private val shovelPathTargets = setOf(
        Material.GRASS_BLOCK,
        Material.DIRT,
        Material.COARSE_DIRT,
        Material.PODZOL,
        Material.MYCELIUM,
        Material.ROOTED_DIRT,
        Material.CAMPFIRE,
        Material.SOUL_CAMPFIRE
    )

    private val hoeTillTargets = setOf(
        Material.GRASS_BLOCK,
        Material.DIRT,
        Material.COARSE_DIRT,
        Material.DIRT_PATH,
        Material.ROOTED_DIRT
    )

    private val mutatingItems = setOf(
        Material.FLINT_AND_STEEL,
        Material.FIRE_CHARGE,
        Material.BONE_MEAL,
        Material.HONEYCOMB,
        Material.BRUSH,
        Material.GLOW_INK_SAC,
        Material.INK_SAC
    )

    private val mutatingBlocks = setOf(
        Material.SWEET_BERRY_BUSH,
        Material.CAVE_VINES,
        Material.CAVE_VINES_PLANT,
        Material.CAKE,
        Material.DRAGON_EGG,
        Material.RESPAWN_ANCHOR,
        Material.TNT,
        Material.COMPOSTER,
        Material.CAULDRON,
        Material.WATER_CAULDRON,
        Material.LAVA_CAULDRON,
        Material.POWDER_SNOW_CAULDRON,
        Material.CHISELED_BOOKSHELF,
        Material.DECORATED_POT,
        Material.JUKEBOX,
        Material.LECTERN,
        Material.REPEATER,
        Material.COMPARATOR,
        Material.DAYLIGHT_DETECTOR,
        Material.NOTE_BLOCK,
        Material.ANVIL,
        Material.CHIPPED_ANVIL,
        Material.DAMAGED_ANVIL
    )

    fun isBlockMutatingInteraction(action: Action, blockType: Material, itemType: Material?): Boolean {
        if (action == Action.PHYSICAL) {
            return blockType == Material.FARMLAND ||
                blockType == Material.TURTLE_EGG ||
                blockType == Material.SNIFFER_EGG
        }
        if (action != Action.RIGHT_CLICK_BLOCK) return false

        val blockName = blockType.name
        if (blockType == Material.FLOWER_POT ||
            blockName.startsWith("POTTED_") ||
            blockName.endsWith("_CANDLE_CAKE") ||
            blockType in mutatingBlocks ||
            isSign(blockType)
        ) {
            return true
        }

        if (itemType == null) return false
        val itemName = itemType.name
        return when {
            itemName.endsWith("_AXE") ->
                HarvestableBlockRule.isLog(blockType) ||
                    blockName.endsWith("_STEM") ||
                    blockName.endsWith("_HYPHAE") ||
                    blockType == Material.BAMBOO_BLOCK ||
                    "COPPER" in blockName
            itemName.endsWith("_SHOVEL") -> blockType in shovelPathTargets
            itemName.endsWith("_HOE") -> blockType in hoeTillTargets
            itemType == Material.SHEARS ->
                blockType == Material.PUMPKIN ||
                    blockType == Material.BEEHIVE ||
                    blockType == Material.BEE_NEST
            itemType in mutatingItems ||
                itemName.endsWith("_DYE") ||
                "BUCKET" in itemName -> true
            else -> false
        }
    }

    private fun isSign(material: Material): Boolean {
        val name = material.name
        return name.endsWith("_SIGN") || name.endsWith("_WALL_SIGN") ||
            name.endsWith("_HANGING_SIGN") || name.endsWith("_WALL_HANGING_SIGN")
    }

    private fun isTrapdoor(material: Material): Boolean = material.name.endsWith("_TRAPDOOR")

    private fun isBed(material: Material): Boolean = material.name.endsWith("_BED")

    fun shouldCancelWaitingInteract(
        action: Action,
        blockType: Material,
        itemType: Material?,
        isInventoryHolder: Boolean
    ): Boolean {
        if (isBlockMutatingInteraction(action, blockType, itemType)) return true
        return action == Action.RIGHT_CLICK_BLOCK && (
            isInventoryHolder ||
                isTrapdoor(blockType) ||
                isBed(blockType)
            )
    }

    // 雪は地面の上に生成される。設定の高さを超える屋根・橋面も水平範囲で保護する。
    fun snowFreeColumn(zones: Map<ZoneId, BoundingBox3i>, x: Int, z: Int) =
        inProtectedColumn(zones, x, z)

    fun snowFreeChunk(zones: Map<ZoneId, BoundingBox3i>, cx: Int, cz: Int) =
        protectedZones.any { zone ->
            val box = zones[zone] ?: return@any false
            cx in (box.minX shr 4)..(box.maxX shr 4) && cz in (box.minZ shr 4)..(box.maxZ shr 4)
        }

    fun iceBelow(below: Material) =
            below == Material.ICE || below == Material.PACKED_ICE ||
            below == Material.BLUE_ICE || below == Material.FROSTED_ICE
}
