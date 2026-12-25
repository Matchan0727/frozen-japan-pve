package jp.contest.winter.world

import jp.contest.winter.api.BlockPos
import jp.contest.winter.api.BoundingBox3i
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.ZoneId
import org.bukkit.Material
import org.bukkit.block.Block
import org.bukkit.block.BlockState
import org.bukkit.block.TileState
import java.util.UUID

internal data class WorldBlock(val world: UUID, val pos: BlockPos) {
    constructor(block: Block) : this(block.world.uid, BlockPos(block.x, block.y, block.z))
}

/** 変更前の状態を座標ごとに一度だけ永続化する。暗転では記録を閉じない。 */
class WorldBlockRollbackService internal constructor(
    private val journal: BlockRollbackJournal,
    private val storage: BlockStorage = PaperBlockStorage()
) {
    private val recorded = mutableSetOf<WorldBlock>()
    private val liveTiles = mutableMapOf<WorldBlock, BlockState>()
    internal val playerPlacedBlocks = mutableSetOf<WorldBlock>()
    private val worlds = mutableSetOf<UUID>()
    internal val active get() = worlds.isNotEmpty()
    internal var pendingRecovery = journal.pending
        private set
    private var restoring = false

    internal fun include(world: UUID) {
        check(!pendingRecovery && !restoring && (active || !journal.pending)) { "未復旧のブロック記録が残っています" }
        worlds.add(world)
    }

    internal fun tracks(world: UUID) = world in worlds
    internal fun tracks(block: Block) = active && tracks(block.world.uid)

    internal fun remember(key: WorldBlock, capture: () -> BlockSnapshot) {
        if (!tracks(key.world) || key in recorded) return
        journal.append(key, capture())
        recorded.add(key)
    }

    /** 除雪前に雪層と地面をまとめて同期し、雪の量に比例したディスク同期待ちを避ける。 */
    internal fun recordSnowSurface(blocks: Collection<Block>) {
        val batch = linkedMapOf<WorldBlock, BlockSnapshot>()
        for (block in blocks) {
            check(tracks(block))
            val key = WorldBlock(block)
            if (key !in recorded) batch[key] = BlockSnapshot(block.blockData.asString)
        }
        journal.appendAll(batch)
        recorded.addAll(batch.keys)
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
        pendingRecovery = journal.pending
        worlds.clear()
        playerPlacedBlocks.clear()
        recorded.clear()
        try {
            journal.close()
            recover()
        } finally {
            liveTiles.clear()
        }
    }

    /** 復旧途中で停止した場合も、同じ初期状態を全件再適用できる。 */
    internal fun recover(): Int {
        check(!active && !restoring)
        pendingRecovery = journal.pending
        if (!pendingRecovery) return 0
        restoring = true
        try {
            val records = journal.read()
            val targets = records.keys.mapTo(linkedSetOf()) { it.world }
            val missing = targets.filterNot(storage::loaded)
            check(missing.isEmpty()) { "復元対象のワールドが未ロードです $missing" }
            val failures = mutableListOf<Exception>()
            for ((key, snapshot) in records) {
                try {
                    val live = liveTiles[key]
                    if (live == null) storage.restore(key, snapshot)
                    else check(live.update(true, false)) { "ブロックエンティティ復元失敗 $key" }
                } catch (e: Exception) {
                    failures.add(IllegalStateException("ブロック復元失敗 $key", e))
                }
            }
            if (failures.isNotEmpty()) {
                val error = IllegalStateException("ブロックを ${failures.size} 件復元できませんでした")
                failures.forEach(error::addSuppressed)
                throw error
            }
            // チャンクの保存完了までは、全ワールド分の記録を残す。
            targets.forEach(storage::save)
            journal.complete()
            pendingRecovery = false
            return records.size
        } finally {
            restoring = false
        }
    }
}

data class HarvestableBlockRule(
    val matches: (Material) -> Boolean,
    val item: ItemId,
    val amount: Int,
    val temporary: Material,
    val respawnSeconds: Int
) {
    companion object {
        fun isLog(material: Material) = material.name.endsWith("_LOG") || material.name.endsWith("_WOOD")

        fun logs(seconds: Int = 25) = HarvestableBlockRule(
            ::isLog,
            ItemId.FIREWOOD, 1, Material.AIR, seconds
        )
    }
}

internal class HarvestableBlockService(private val rules: List<HarvestableBlockRule>) {
    private data class Pending(val deadline: Long, val restore: () -> Unit)
    private val pending = mutableMapOf<WorldBlock, Pending>()
    private var now = 0L

    fun waiting(key: WorldBlock) = key in pending

    fun harvest(key: WorldBlock, material: Material, restore: () -> Unit,
                replace: (Material) -> Unit, give: (ItemId, Int) -> Unit): Boolean {
        if (waiting(key)) return false
        val rule = rules.firstOrNull { it.matches(material) } ?: return false
        replace(rule.temporary)
        pending[key] = Pending(now + rule.respawnSeconds * 20L, restore)
        give(rule.item, rule.amount)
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

    fun clear() = pending.clear()
}

internal object WorldBlockRules {
    // 他のエリアと重なっていても拠点の原木保護を優先する。
    fun protectedLog(town: BoundingBox3i?, pos: BlockPos, material: Material) =
        town?.contains(pos.x, pos.y, pos.z) == true && HarvestableBlockRule.isLog(material)

    // 気温・HUD 用の雪山は採掘可能。範囲が重なる場合は町・橋・市街地の保護を優先する。
    private val protectedZones = setOf(ZoneId.BASE_TOWN, ZoneId.BRIDGE_RIVER, ZoneId.CITY)

    fun canBreak(zones: Map<ZoneId, BoundingBox3i>, pos: BlockPos, placed: Boolean, locked: Boolean) =
        !locked && (placed || protectedZones.none { zones[it]?.contains(pos.x, pos.y, pos.z) == true })
    fun canPlace(locked: Boolean) = !locked

    // 雪は地面の上に生成される。設定の高さを超える屋根・橋面も水平範囲で保護する。
    fun snowFreeColumn(zones: Map<ZoneId, BoundingBox3i>, x: Int, z: Int) =
        protectedZones.any { zone ->
            val box = zones[zone] ?: return@any false
            x in box.minX..box.maxX && z in box.minZ..box.maxZ
        }

    fun snowFreeChunk(zones: Map<ZoneId, BoundingBox3i>, cx: Int, cz: Int) =
        protectedZones.any { zone ->
            val box = zones[zone] ?: return@any false
            cx in (box.minX shr 4)..(box.maxX shr 4) && cz in (box.minZ shr 4)..(box.maxZ shr 4)
        }

    fun iceBelow(below: Material) =
            below == Material.ICE || below == Material.PACKED_ICE ||
            below == Material.BLUE_ICE || below == Material.FROSTED_ICE
}
