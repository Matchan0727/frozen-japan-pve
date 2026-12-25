package jp.contest.winter.world

import jp.contest.winter.api.BlockPos
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE
import java.util.UUID
import java.util.zip.CRC32

internal class BlockSnapshot(val data: String, val tile: ByteArray = byteArrayOf())

/** 1試合分の追記専用ファイル。未復旧のファイルは決して上書きしない。 */
internal class BlockRollbackJournal(private val path: Path) : AutoCloseable {
    private companion object {
        const val MAGIC = 0x57425231 // WBR1
        const val MAX_BYTES = 16 * 1024 * 1024
        const val HEADER_BYTES = 16
    }

    private var writer: FileChannel? = null
    val pending get() = !Files.notExists(path)

    private fun frame(key: WorldBlock, snapshot: BlockSnapshot): ByteBuffer {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeLong(key.world.mostSignificantBits)
            out.writeLong(key.world.leastSignificantBits)
            out.writeInt(key.pos.x)
            out.writeInt(key.pos.y)
            out.writeInt(key.pos.z)
            out.writeUTF(snapshot.data)
            out.write(snapshot.tile)
        }
        val body = bytes.toByteArray()
        require(body.size <= MAX_BYTES) { "ブロックの記録が上限を超えています $key" }
        return ByteBuffer.allocate(HEADER_BYTES + body.size)
            .putInt(MAGIC).putInt(body.size).putInt(body.size.inv()).putInt(checksum(body)).put(body).flip()
    }

    fun append(key: WorldBlock, snapshot: BlockSnapshot) = write(listOf(frame(key, snapshot)))

    fun appendAll(snapshots: Map<WorldBlock, BlockSnapshot>) {
        if (snapshots.isNotEmpty()) write(snapshots.map { (key, snapshot) -> frame(key, snapshot) })
    }

    private fun write(frames: List<ByteBuffer>) {
        val creating = writer == null
        val channel = writer ?: FileChannel.open(path, CREATE_NEW, WRITE).also { writer = it }
        try {
            for (frame in frames) {
                while (frame.hasRemaining()) channel.write(frame)
            }
            // 変更を許可する前に、追記した内容とファイル長を確定させる。
            channel.force(true)
            if (creating) syncDirectory()
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    // POSIX ではファイル自身の同期だけではディレクトリエントリが保証されない。
    private fun syncDirectory() {
        if (path.fileSystem.supportedFileAttributeViews().contains("posix")) {
            FileChannel.open(path.toAbsolutePath().parent).use { it.force(true) }
        }
    }

    override fun close() {
        val channel = writer
        writer = null
        channel?.close()
    }

    private fun checksum(bytes: ByteArray) = CRC32().apply { update(bytes) }.value.toInt()

    /** 末尾の未完了レコードだけは変更前に停止したもの。破損した完全長レコードは削除しない。 */
    fun read(): Map<WorldBlock, BlockSnapshot> {
        check(writer == null)
        val records = linkedMapOf<WorldBlock, BlockSnapshot>()
        var remaining = Files.size(path)
        DataInputStream(Files.newInputStream(path).buffered()).use { input ->
            while (remaining >= HEADER_BYTES) {
                check(input.readInt() == MAGIC) { "復元ファイルの形式が不正です $path" }
                val size = input.readInt()
                check(size in 30..MAX_BYTES && input.readInt() == size.inv()) { "復元データ長が不正です $path" }
                val expected = input.readInt()
                remaining -= HEADER_BYTES
                if (remaining < size) break
                val body = ByteArray(size)
                input.readFully(body)
                remaining -= size
                check(checksum(body) == expected) { "復元データが破損しています $path" }
                val row = DataInputStream(body.inputStream())
                val world = UUID(row.readLong(), row.readLong())
                val pos = BlockPos(row.readInt(), row.readInt(), row.readInt())
                val snapshot = BlockSnapshot(row.readUTF(), row.readAllBytes())
                records.putIfAbsent(WorldBlock(world, pos), snapshot)
            }
        }
        return records
    }

    fun complete() {
        check(writer == null)
        Files.delete(path)
        syncDirectory()
    }
}
