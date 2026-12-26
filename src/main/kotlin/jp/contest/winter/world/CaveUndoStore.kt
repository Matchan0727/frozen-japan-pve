package jp.contest.winter.world

import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.BlockPos
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

internal data class CaveUndoSnapshot(val parameters: CaveParameters, val blocks: Map<BlockPos, String>) {
    val bounds get() = jp.contest.winter.api.BoundingBox3i(
        blocks.keys.minOf { it.x }, blocks.keys.minOf { it.y }, blocks.keys.minOf { it.z },
        blocks.keys.maxOf { it.x }, blocks.keys.maxOf { it.y }, blocks.keys.maxOf { it.z }
    )
}

/** 季節ワールドの UUID ごとに、直近の生成前データをアトミックに置き換える。 */
internal class CaveUndoStore(private val directory: Path) {
    private fun file(world: UUID) = directory.resolve("$world.dat.gz")

    fun read(world: UUID): CaveUndoSnapshot? {
        val path = file(world)
        if (Files.notExists(path)) return null
        DataInputStream(GZIPInputStream(Files.newInputStream(path).buffered())).use { input ->
            check(input.readInt() == 1) { "未対応の洞窟 Undo バージョンです" }
            val origin = AnchorPoint(input.readDouble(), input.readDouble(), input.readDouble(), input.readFloat())
            val parameters = CaveParameters(origin, input.readInt(), input.readLong())
            val count = input.readInt()
            check(count in 1..100_000) { "洞窟 Undo の件数が不正です" }
            val blocks = LinkedHashMap<BlockPos, String>(count)
            repeat(count) {
                val pos = BlockPos(input.readInt(), input.readInt(), input.readInt())
                check(blocks.put(pos, input.readUTF()) == null) { "洞窟 Undo の座標が重複しています" }
            }
            check(input.read() == -1) { "洞窟 Undo の末尾が不正です" }
            return CaveUndoSnapshot(parameters, blocks)
        }
    }

    fun write(world: UUID, snapshot: CaveUndoSnapshot) {
        Files.createDirectories(directory)
        val temporary = Files.createTempFile(directory, "cave-", ".tmp")
        try {
            DataOutputStream(GZIPOutputStream(Files.newOutputStream(temporary).buffered())).use { output ->
                output.writeInt(1)
                val (origin, length, seed) = snapshot.parameters
                output.writeDouble(origin.x)
                output.writeDouble(origin.y)
                output.writeDouble(origin.z)
                output.writeFloat(origin.yaw)
                output.writeInt(length)
                output.writeLong(seed)
                output.writeInt(snapshot.blocks.size)
                for ((pos, data) in snapshot.blocks) {
                    output.writeInt(pos.x)
                    output.writeInt(pos.y)
                    output.writeInt(pos.z)
                    output.writeUTF(data)
                }
            }
            FileChannel.open(temporary, StandardOpenOption.WRITE).use { it.force(true) }
            Files.move(temporary, file(world), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    fun remove(world: UUID) {
        Files.deleteIfExists(file(world))
    }
}
