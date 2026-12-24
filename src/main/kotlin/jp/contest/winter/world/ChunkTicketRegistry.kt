package jp.contest.winter.world

import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.plugin.Plugin
import kotlin.math.floor

/**
 * フォースロード範囲外（市街地・橋など）に置かれた設置物（雪上軽トラ・魔性のこたつ・味方NPC）の
 * チャンクがアンロードされて非永続 Display / Interaction / Mob が破棄され「見えない幽霊状態」になるのを防ぐため、
 * 所有者キーごとに Plugin Chunk Ticket を参照カウント付きで保持するレジストリ。
 *
 * - 同一チャンクを複数の所有者が共有しても、最後の所有者が解放するまでチケットを維持する。
 * - 所有者が移動した場合は [hold] を再呼び出しするだけで差分（追加/解放）のみ反映する。
 * - プラグイン無効化時は Bukkit がプラグインチケットを自動解除するが、明示的に [releaseAll] も行う。
 */
class ChunkTicketRegistry(private val plugin: Plugin) {

    private data class ChunkKey(val worldName: String, val x: Int, val z: Int)

    private val ownerChunks = mutableMapOf<String, Set<ChunkKey>>()
    private val refCounts = mutableMapOf<ChunkKey, Int>()

    /**
     * [ownerId] が [location] を中心とする半径 [radius] ブロックの矩形にかかるチャンクを保持する。
     */
    fun hold(ownerId: String, location: Location, radius: Double = 2.5) {
        val world = location.world ?: return
        hold(ownerId, world, location.x, location.z, radius)
    }

    fun hold(ownerId: String, world: World, x: Double, z: Double, radius: Double = 2.5) {
        val minCx = floor(x - radius).toInt() shr 4
        val maxCx = floor(x + radius).toInt() shr 4
        val minCz = floor(z - radius).toInt() shr 4
        val maxCz = floor(z + radius).toInt() shr 4
        val next = HashSet<ChunkKey>(4)
        for (cx in minCx..maxCx) {
            for (cz in minCz..maxCz) {
                next.add(ChunkKey(world.name, cx, cz))
            }
        }
        val previous = ownerChunks[ownerId] ?: emptySet()
        if (previous == next) return

        for (key in next) {
            if (key !in previous) acquire(key)
        }
        for (key in previous) {
            if (key !in next) releaseKey(key)
        }
        ownerChunks[ownerId] = next
    }

    fun release(ownerId: String) {
        val previous = ownerChunks.remove(ownerId) ?: return
        previous.forEach(::releaseKey)
    }

    fun releaseAll() {
        for (key in refCounts.keys.toList()) {
            Bukkit.getWorld(key.worldName)?.removePluginChunkTicket(key.x, key.z, plugin)
        }
        refCounts.clear()
        ownerChunks.clear()
    }

    fun heldChunkCount(): Int = refCounts.size

    private fun acquire(key: ChunkKey) {
        val count = refCounts[key] ?: 0
        if (count == 0) {
            Bukkit.getWorld(key.worldName)?.addPluginChunkTicket(key.x, key.z, plugin)
        }
        refCounts[key] = count + 1
    }

    private fun releaseKey(key: ChunkKey) {
        val count = refCounts[key] ?: return
        if (count <= 1) {
            refCounts.remove(key)
            Bukkit.getWorld(key.worldName)?.removePluginChunkTicket(key.x, key.z, plugin)
        } else {
            refCounts[key] = count - 1
        }
    }
}
