package jp.contest.winter.world

import org.bukkit.Bukkit
import org.bukkit.World
import org.bukkit.block.Block
import org.bukkit.block.BlockFace
import org.bukkit.block.BlockState
import org.bukkit.block.TileState
import org.bukkit.block.structure.Mirror
import org.bukkit.block.structure.StructureRotation
import org.bukkit.plugin.Plugin
import org.bukkit.util.BlockVector
import java.io.ByteArrayOutputStream
import java.util.Random
import java.util.UUID

internal interface BlockStorage {
    fun heights(id: UUID): IntRange?
    fun prepareChunks(keys: Collection<WorldBlock>) {}
    fun ready(key: WorldBlock): Boolean = true
    fun releaseChunks() {}
    fun restore(key: WorldBlock, snapshot: BlockSnapshot)
}

internal val World.blockHeights get() = minHeight until maxHeight
internal val Block.inBuildHeight get() = y in world.blockHeights
internal fun Block.relativeInBuildHeight(face: BlockFace): Block? =
    if (y + face.modY in world.blockHeights) getRelative(face) else null

internal class UnrestorableBlockException(val reason: String) : IllegalStateException(reason)

/** ワールドへのアクセスは復旧中もすべてサーバーのメインスレッドに限定する。 */
internal class PaperBlockStorage(private val plugin: Plugin? = null) : BlockStorage {
    companion object {
        fun capture(state: BlockState): BlockSnapshot? {
            if (state.y !in state.world.blockHeights) return null
            val data = state.blockData.asString
            // 設置イベントの置換前状態には、すでに新しいブロックがある座標を使わない。
            if (state !is TileState || state.block.type != state.type) return BlockSnapshot(data)
            val manager = Bukkit.getStructureManager()
            val structure = manager.createStructure()
            structure.fill(state.location, BlockVector(1, 1, 1), false)
            val bytes = ByteArrayOutputStream()
            manager.saveStructure(bytes, structure)
            return BlockSnapshot(data, bytes.toByteArray())
        }
    }

    private data class ChunkRef(val worldId: UUID, val x: Int, val z: Int)

    private val loadingChunks = mutableMapOf<ChunkRef, java.util.concurrent.CompletableFuture<org.bukkit.Chunk>>()
    private val pinnedChunks = mutableSetOf<ChunkRef>()

    /** 復元対象の全チャンクをチケットでピン留めし、未ロード分を並列で非同期プリロードする。 */
    override fun prepareChunks(keys: Collection<WorldBlock>) {
        val unique = linkedSetOf<ChunkRef>()
        val heightsByWorld = keys.mapTo(hashSetOf()) { it.world }.associateWith(::heights)
        for (key in keys) {
            val range = heightsByWorld[key.world] ?: continue
            if (key.pos.y in range) unique.add(ChunkRef(key.world, key.pos.x shr 4, key.pos.z shr 4))
        }
        for (ref in unique) {
            val world = Bukkit.getWorld(ref.worldId) ?: continue
            if (plugin != null && pinnedChunks.add(ref)) {
                world.addPluginChunkTicket(ref.x, ref.z, plugin)
            }
            if (!world.isChunkLoaded(ref.x, ref.z) && ref !in loadingChunks) {
                loadingChunks[ref] = world.getChunkAtAsync(ref.x, ref.z, true)
            }
        }
    }

    // 復旧のカーソルは対象チャンクの非同期ロード完了まで進めない。
    override fun ready(key: WorldBlock): Boolean {
        val world = restoreWorld(key)
        val ref = ChunkRef(key.world, key.pos.x shr 4, key.pos.z shr 4)
        loadingChunks[ref]?.let { pending ->
            if (!pending.isDone) return false
            loadingChunks.remove(ref)
            pending.join()
        }
        if (world.isChunkLoaded(ref.x, ref.z)) return true
        if (plugin != null && pinnedChunks.add(ref)) {
            world.addPluginChunkTicket(ref.x, ref.z, plugin)
        }
        loadingChunks[ref] = world.getChunkAtAsync(ref.x, ref.z, true)
        return false
    }

    override fun releaseChunks() {
        loadingChunks.clear()
        val p = plugin ?: run {
            pinnedChunks.clear()
            return
        }
        for (ref in pinnedChunks) {
            Bukkit.getWorld(ref.worldId)?.removePluginChunkTicket(ref.x, ref.z, p)
        }
        pinnedChunks.clear()
    }

    override fun heights(id: UUID) = Bukkit.getWorld(id)?.blockHeights

    private fun restoreWorld(key: WorldBlock): World {
        val world = Bukkit.getWorld(key.world) ?: throw UnrestorableBlockException("対象ワールドが見つかりません")
        if (key.pos.y !in world.blockHeights) {
            throw UnrestorableBlockException("高さの範囲外 (有効範囲 ${world.blockHeights})")
        }
        return world
    }

    override fun restore(key: WorldBlock, snapshot: BlockSnapshot) {
        val world = restoreWorld(key)
        val pos = key.pos
        val block = world.getBlockAt(pos.x, pos.y, pos.z)
        val data = Bukkit.createBlockData(snapshot.data)
        if (snapshot.tile.isNotEmpty()) {
            val structure = Bukkit.getStructureManager().loadStructure(snapshot.tile.inputStream())
            structure.place(block.location, false, StructureRotation.NONE, Mirror.NONE, 0, 1f, Random(0))
        }
        if (block.blockData != data) block.setBlockData(data, false)
        check(block.blockData == data) { "ブロックの復元に失敗しました $key" }
    }
}
