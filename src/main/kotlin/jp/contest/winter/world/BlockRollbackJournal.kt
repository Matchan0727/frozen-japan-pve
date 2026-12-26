package jp.contest.winter.world

import jp.contest.winter.api.BlockPos
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit.MILLISECONDS
import java.util.zip.CRC32

internal class BlockSnapshot(val data: String, val tile: ByteArray = byteArrayOf())

/** 1試合分の追記専用ファイル。未復旧のファイルは決して上書きしない。 */
internal class BlockRollbackJournal(
    private val path: Path,
    threadFactory: ThreadFactory = ThreadFactory { task ->
        Thread(task, "winter-block-rollback").apply { isDaemon = true }
    },
    private val reportFailure: (Exception) -> Unit = {}
) : AutoCloseable {
    private companion object {
        const val MAGIC = 0x57425231 // WBR1
        const val MAX_BYTES = 16 * 1024 * 1024
        const val HEADER_BYTES = 16
        const val WRITE_INTERVAL_MS = 300L
        const val BATCH_SIZE = 2048
        const val GATHER_FRAMES = 64
        const val GATHER_BYTES = 256 * 1024
    }

    private data class Entry(val key: WorldBlock, val snapshot: BlockSnapshot)

    private val queue = ConcurrentLinkedQueue<Entry>()
    private val executor = Executors.newSingleThreadScheduledExecutor(threadFactory)
    @Volatile private var writeFailure: Exception? = null
    private var closed = false

    // 以下のファイル状態は専用スレッドだけで扱う。
    private var writer: FileChannel? = null
    private var writeOffset = 0L
    private var needsForce = false
    private var needsDirectorySync = false
    private val periodicWrite = executor.scheduleWithFixedDelay({
        try {
            drain(BATCH_SIZE)
            writeFailure = null
        } catch (e: Exception) {
            val firstFailure = writeFailure == null
            writeFailure = e
            if (firstFailure) reportFailure(e)
        }
    }, WRITE_INTERVAL_MS, WRITE_INTERVAL_MS, MILLISECONDS)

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

    // 追加・フラッシュ・クローズの要求は同じ所有スレッドから順に行う。
    fun append(key: WorldBlock, snapshot: BlockSnapshot) {
        check(!closed)
        writeFailure?.let { throw IllegalStateException("ブロック復元記録への追記を保留しています", it) }
        queue.add(Entry(key, snapshot))
    }

    private fun drain(limit: Int = Int.MAX_VALUE) {
        val entries = queue.iterator()
        var remaining = limit
        while (remaining > 0 && entries.hasNext()) {
            val frames = ArrayList<ByteBuffer>(GATHER_FRAMES)
            var bytes = 0
            while (frames.size < GATHER_FRAMES && frames.size < remaining && bytes < GATHER_BYTES && entries.hasNext()) {
                val entry = entries.next()
                val frame = frame(entry.key, entry.snapshot)
                frames.add(frame)
                bytes += frame.remaining()
            }
            val channel = writer ?: FileChannel.open(path, CREATE_NEW, WRITE).also {
                writer = it
                needsDirectorySync = true
            }
            // 部分書き込みからの再試行では同じバッチの先頭から書き直す。
            channel.position(writeOffset)
            val buffers = frames.toTypedArray()
            var written = 0L
            while (written < bytes) written += channel.write(buffers)
            writeOffset = channel.position()
            needsForce = true
            repeat(frames.size) { queue.remove() }
            remaining -= frames.size
        }
        forceBatch()
    }

    private fun forceBatch() {
        if (needsForce) {
            checkNotNull(writer).force(false)
            needsForce = false
        }
        if (needsDirectorySync) {
            syncDirectory()
            needsDirectorySync = false
        }
    }

    fun prepareRecovery(): CompletableFuture<RecoveryRecords> = submit {
        drain()
        closeWriter()
        writeFailure = null
        val exists = !Files.notExists(path)
        val records = if (exists) read() else emptyMap()
        RecoveryRecords(exists, records)
    }

    private fun <T> submit(action: () -> T): CompletableFuture<T> =
        CompletableFuture.supplyAsync(action, executor)

    // POSIX ではファイル自身の同期だけではディレクトリエントリが保証されない。
    private fun syncDirectory() {
        if (path.fileSystem.supportedFileAttributeViews().contains("posix")) {
            FileChannel.open(path.toAbsolutePath().parent).use { it.force(true) }
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        periodicWrite.cancel(false)
        val flush = submit {
            try {
                drain()
            } finally {
                closeWriter()
            }
        }
        executor.shutdown()
        try {
            flush.get()
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }

    private fun closeWriter() {
        val channel = writer
        writer = null
        writeOffset = 0L
        channel?.close()
    }

    private fun checksum(bytes: ByteArray) = CRC32().apply { update(bytes) }.value.toInt()

    /** 末尾の未完了レコードを読み飛ばし、完全長レコードの破損は報告する。 */
    private fun read(): Map<WorldBlock, BlockSnapshot> {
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

    fun complete(): CompletableFuture<Unit> = submit {
        check(writer == null)
        Files.delete(path)
        syncDirectory()
    }

    fun archiveAndDiscard(): CompletableFuture<Path?> = submit {
        val exists = !Files.notExists(path, NOFOLLOW_LINKS)
        check(!exists || Files.isRegularFile(path, NOFOLLOW_LINKS)) { "退避対象が通常の WAL ファイルではありません $path" }
        val wasWriting = writer != null
        val offset = writeOffset
        closeWriter()
        val archive = try {
            if (!exists) null
            else Files.move(path, path.resolveSibling("${path.fileName}.discarded-${UUID.randomUUID()}"))
        } catch (e: Exception) {
            if (wasWriting) {
                try {
                    writer = FileChannel.open(path, WRITE)
                    writeOffset = offset
                } catch (reopenFailure: Exception) {
                    e.addSuppressed(reopenFailure)
                }
            }
            throw e
        }
        queue.clear()
        needsForce = false
        needsDirectorySync = false
        writeFailure = null
        syncDirectory()
        archive
    }
}

internal data class RecoveryRecords(
    val exists: Boolean,
    val blocks: Map<WorldBlock, BlockSnapshot>
)
