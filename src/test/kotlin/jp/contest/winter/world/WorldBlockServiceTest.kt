package jp.contest.winter.world

import jp.contest.winter.api.BlockPos
import jp.contest.winter.api.BoundingBox3i
import jp.contest.winter.api.GamePhase
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.ZoneId
import jp.contest.winter.core.RecoveryLockCoordinator
import org.bukkit.GameMode
import org.bukkit.Material
import org.bukkit.event.block.Action
import org.mockito.Mockito.mock
import org.mockito.Mockito.`when` as whenever
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit.SECONDS
import java.time.Duration

internal fun WorldBlockRollbackService.awaitRecovery(
    onRestoreStart: () -> Unit = {},
    afterTick: () -> Unit = {}
): Int {
    if (!pendingRecovery) return 0
    beginRecovery()
    val deadline = System.nanoTime() + SECONDS.toNanos(5)
    while (System.nanoTime() < deadline) {
        val count = tickRecovery(onRestoreStart)
        afterTick()
        if (count != null) return count
        Thread.sleep(1)
    }
    error("ブロック復旧が時間内に完了しませんでした")
}

internal fun WorldBlockRollbackService.finishAndRecover() {
    finish()
    awaitRecovery()
}

class WorldBlockServiceTest {
    @TempDir lateinit var dir: Path
    private val file get() = dir.resolve("block-rollback.wal")
    private val blocks = mutableMapOf<WorldBlock, String>()
    private var unavailable: UUID? = null
    private var failRestore: WorldBlock? = null
    private val games = mutableListOf<WorldBlockRollbackService>()
    private val storage = object : BlockStorage {
        override fun heights(id: UUID) = if (id == unavailable) null else -64 until 320
        override fun restore(key: WorldBlock, snapshot: BlockSnapshot) {
            check(Files.exists(file))
            check(key != failRestore)
            blocks[key] = snapshot.data
        }
    }

    private fun service(warn: (String) -> Unit = {}, nanoTime: () -> Long = { 0L }) =
        WorldBlockRollbackService(BlockRollbackJournal(file), storage, nanoTime, warn).also(games::add)

    @AfterEach
    fun closeJournals() = games.forEach { it.shutdown() }

    @Test
    fun `一段と二段の柵を共同破壊し記録から復旧する`() {
        val game = service()
        game.awaitRecovery()
        val id = UUID.randomUUID()
        game.include(id)
        val world = mock(org.bukkit.World::class.java)
        whenever(world.uid).thenReturn(id)
        whenever(world.minHeight).thenReturn(-64)
        whenever(world.maxHeight).thenReturn(320)
        val hits = jp.contest.winter.combat.SiegeHits()
        val expected = mutableMapOf<WorldBlock, String>()
        for (height in 1..2) {
            val from = jp.contest.winter.api.AnchorPoint(-0.1, 65.0, height + 0.5)
            val goal = from.copy(x = 9.0)
            val fence = (0 until height).map { BlockPos(2, 65 + it, height) }.toMutableSet()
            fun next() = jp.contest.winter.combat.SiegeCombat.obstruction(from, goal, fence::contains)
            repeat(height) { level ->
                val pos = requireNotNull(next())
                assertEquals(65 + level, pos.y)
                val key = WorldBlock(id, pos)
                expected[key] = "minecraft:oak_fence"
                val threshold = height + 1
                repeat(threshold - 1) {
                    assertTrue(hits.hit(pos, threshold) { error("破壊が早い") } > 0f)
                }
                assertEquals(0f, hits.hit(pos, threshold) {
                    val block = mock(org.bukkit.block.Block::class.java)
                    val state = mock(org.bukkit.block.BlockState::class.java)
                    val data = mock(org.bukkit.block.data.BlockData::class.java)
                    whenever(block.world).thenReturn(world)
                    whenever(block.x).thenReturn(pos.x)
                    whenever(block.y).thenReturn(pos.y)
                    whenever(block.z).thenReturn(pos.z)
                    whenever(block.state).thenReturn(state)
                    whenever(state.world).thenReturn(world)
                    whenever(state.y).thenReturn(pos.y)
                    whenever(state.blockData).thenReturn(data)
                    whenever(data.asString).thenReturn(expected.getValue(key))
                    assertTrue(game.recordDestruction(listOf(block)))
                    blocks[key] = "minecraft:air"
                    fence.remove(pos)
                })
            }
            assertNull(next())
        }
        game.finishAndRecover()
        assertEquals(expected, blocks)
    }

    @Test
    fun restoresAllStageChangesInOneWorld() {
        val game = service()
        game.awaitRecovery()
        val id = UUID.randomUUID()
        game.include(id)
        val expected = mutableMapOf<WorldBlock, String>()
        for (stage in 0..3) {
            val placement = StagePlacement("winter", stage * 1000)
            for ((index, change) in listOf("破壊", "設置", "除雪", "採取", "積雪").withIndex()) {
                val key = WorldBlock(id, placement.shift(BlockPos(-3, 65, index)))
                expected[key] = "$stage-$index"
                game.remember(key) { BlockSnapshot(expected.getValue(key)) }
                blocks[key] = change
                game.remember(key) { error("初回状態の上書き") }
            }
        }
        game.finishAndRecover()
        assertEquals(20, blocks.size)
        assertEquals(expected, blocks)
    }

    private val key = WorldBlock(UUID.randomUUID(), BlockPos(-3, 65, 4))

    @Test
    fun successiveBreaksLeaveOneRepairDepotDisplayUpdateForTheSharedTick() {
        val queue = RepairQueueModel<String>()
        queue.consumeDisplayDirty()
        val positions = List(10) { BlockPos(it, 65, 4) }
        val renderedCounts = mutableListOf<Int>()
        fun displayTick() {
            if (queue.consumeDisplayDirty()) renderedCounts.add(queue.brokenCount)
        }
        positions.forEach {
            queue.register(it, "stone")
            queue.breakBlock(it)
        }
        assertTrue(renderedCounts.isEmpty())
        displayTick()
        displayTick()
        assertEquals(listOf(10), renderedCounts)
    }

    @Test
    fun restartRestoresFourWorldsEvenIfRecoveryItselfIsInterrupted() {
        val keys = List(4) { key.copy(world = UUID.randomUUID()) }
        val journal = BlockRollbackJournal(file)
        val game = WorldBlockRollbackService(journal, storage)
        assertEquals(0, game.awaitRecovery())
        keys.forEachIndexed { index, at ->
            game.include(at.world)
            game.remember(at) { BlockSnapshot("original$index") }
            game.remember(at) { error("同一座標は再記録しない") }
            blocks[at] = "air"
        }
        // ワールド復元前にプラグインが停止した状態を模擬する。
        journal.close()
        val restart = service()
        assertThrows(IllegalStateException::class.java) { restart.include(key.world) }
        assertTrue(restart.pendingRecovery)
        failRestore = keys[1]
        assertThrows(IllegalStateException::class.java) { restart.awaitRecovery() }
        assertEquals("original0", blocks[keys.first()])
        assertEquals("air", blocks[keys[1]])
        failRestore = null
        assertTrue(Files.exists(file))
        assertEquals(4, restart.awaitRecovery())
        keys.forEachIndexed { index, at -> assertEquals("original$index", blocks[at]) }
        assertFalse(Files.exists(file))
        assertEquals(0, restart.awaitRecovery())
    }

    @Test
    fun 高度範囲外の変更を記録せず連続警告を抑制する() {
        val warnings = mutableListOf<String>()
        val game = service(warn = { warnings.add(it) })
        game.awaitRecovery()
        game.include(key.world)
        for (y in listOf(-65, 320)) {
            game.remember(key.copy(pos = key.pos.copy(y = y))) {
                error("範囲外のブロックを読み取った")
            }
        }
        assertEquals(1, warnings.size)
        assertTrue(warnings.single().contains("y=-65"))
        game.finish()
        assertEquals(0, game.awaitRecovery())
        assertFalse(Files.exists(file))
    }

    @Test
    fun 起動時に不正座標と欠落ワールドをスキップし正常座標を復元してロックを解除する() {
        val low = key.copy(pos = key.pos.copy(y = -65))
        val floor = key.copy(pos = key.pos.copy(y = -64))
        val ceiling = key.copy(pos = key.pos.copy(y = 319))
        val missing = key.copy(world = UUID.randomUUID())
        unavailable = missing.world
        BlockRollbackJournal(file).use {
            it.append(low, BlockSnapshot("invalid"))
            it.append(floor, BlockSnapshot("bedrock"))
            it.append(missing, BlockSnapshot("missing"))
            it.append(ceiling, BlockSnapshot("stone"))
        }
        val warnings = mutableListOf<String>()
        val game = service(warn = { warnings.add(it) })
        val lock = RecoveryLockCoordinator { game.isRecovering }
        lock.onRecoveryStarted(notifyWhenDone = false)
        var completed: Int? = null
        game.onRecoveryCompleted = {
            completed = it
            lock.onRecoveryCompleted(it, notify = { _, _ -> }, executeDeferredLobbyReturn = {})
        }
        assertNotNull(lock.checkStartAllowed())

        assertEquals(2, game.awaitRecovery())
        assertEquals(mapOf(floor to "bedrock", ceiling to "stone"), blocks)
        assertEquals(2, completed)
        assertEquals(2, warnings.size)
        assertTrue(warnings.any { "y=-65" in it && "高さの範囲外" in it })
        assertTrue(warnings.any { missing.world.toString() in it && "ワールドが見つかりません" in it })
        assertFalse(Files.exists(file))
        assertFalse(game.pendingRecovery)
        assertFalse(game.isRecovering)
        assertNull(lock.checkStartAllowed())
        game.include(key.world)
    }

    @Test
    fun 強制解除は保留中のWALを退避し新しい記録を受け付ける() {
        BlockRollbackJournal(file).use { it.append(key, BlockSnapshot("stone")) }
        val saved = Files.readAllBytes(file)
        val game = service()
        failRestore = key
        assertThrows(IllegalStateException::class.java) { game.awaitRecovery() }
        assertTrue(game.recoveryStatus().contains("保留件数 1 件"))
        assertTrue(game.beginForceClear())
        assertEquals(0, game.awaitRecovery())
        assertFalse(game.pendingRecovery)
        assertFalse(Files.exists(file))
        Files.newDirectoryStream(dir, "block-rollback.wal.discarded-*").use {
            assertArrayEquals(saved, Files.readAllBytes(it.single()))
        }
        failRestore = null
        game.include(key.world)
        assertFalse(game.beginForceClear())
        game.remember(key) { BlockSnapshot("dirt") }
        game.finishAndRecover()
        assertEquals("dirt", blocks[key])
    }

    @Test
    fun partialTailDoesNotLoseEarlierSnapshots() {
        val journal = BlockRollbackJournal(file)
        val tile = byteArrayOf(1, 2, 3)
        journal.use {
            it.append(key, BlockSnapshot("minecraft:chest[facing=north]", tile))
            it.append(key.copy(pos = BlockPos(1, 2, 3)), BlockSnapshot("minecraft:stone"))
        }
        Files.newByteChannel(file, StandardOpenOption.WRITE).use { it.truncate(it.size() - 2) }
        BlockRollbackJournal(file).use {
            assertArrayEquals(tile, it.prepareRecovery().get(5, SECONDS).blocks.getValue(key).tile)
        }
        assertEquals(1, service().awaitRecovery())
        assertEquals("minecraft:chest[facing=north]", blocks[key])
    }

    @Test
    fun corruptionIsReportedWithoutOverwritingOrDeletingFile() {
        BlockRollbackJournal(file).use { it.append(key, BlockSnapshot("stone")) }
        val bytes = Files.readAllBytes(file)
        bytes[bytes.lastIndex] = 0
        Files.write(file, bytes)
        assertThrows(IllegalStateException::class.java) { service().awaitRecovery() }
        assertArrayEquals(bytes, Files.readAllBytes(file))
        assertTrue(blocks.isEmpty())
    }

    @Test
    fun failedAsyncWriteRetainsAcceptedEntryAndRejectsNewEntriesUntilRetry() {
        val path = dir.resolve("missing/rollback.wal")
        val failed = CountDownLatch(1)
        val journal = BlockRollbackJournal(path) { failed.countDown() }
        val game = WorldBlockRollbackService(journal, storage)
        game.awaitRecovery()
        val harvest = HarvestableBlockService(listOf(HarvestableBlockRule.logs()))
        game.include(key.world)
        game.remember(key) { BlockSnapshot("minecraft:oak_log[axis=x]") }
        assertTrue(failed.await(5, SECONDS))
        val other = key.copy(pos = BlockPos(2, 65, 4))
        var block = Material.OAK_LOG
        assertThrows(IllegalStateException::class.java) {
            harvest.harvest(other, block, {}, {
                game.remember(other) { BlockSnapshot("minecraft:oak_log[axis=x]") }
                block = it
            }, { _, _ -> error("保存失敗時に薪を付与しない") })
        }
        assertEquals(Material.OAK_LOG, block)
        assertFalse(harvest.waiting(other))
        Files.createDirectory(path.parent)
        journal.close()
        BlockRollbackJournal(path).use {
            val records = it.prepareRecovery().get(5, SECONDS).blocks
            assertEquals(setOf(key), records.keys)
            assertEquals("minecraft:oak_log[axis=x]", records.getValue(key).data)
        }
    }

    @Test
    fun enqueueDoesNotWaitForWriterAndFlushAndClosePersistEveryEntry() {
        val writerReady = CountDownLatch(1)
        val allowWrite = CountDownLatch(1)
        val factory = ThreadFactory { task ->
            Thread {
                writerReady.countDown()
                allowWrite.await()
                task.run()
            }.apply { isDaemon = true }
        }
        val journal = BlockRollbackJournal(file, factory)
        val count = 3000
        val keys = List(count) { key.copy(pos = BlockPos(it, 65, 4)) }
        try {
            assertTrue(writerReady.await(5, SECONDS))
            assertTimeoutPreemptively(Duration.ofSeconds(2)) {
                keys.forEachIndexed { index, at -> journal.append(at, BlockSnapshot("original$index")) }
            }
            assertFalse(Files.exists(file))
            val flush = journal.prepareRecovery()
            assertFalse(flush.isDone)
            allowWrite.countDown()
            assertEquals(count, flush.get(5, SECONDS).blocks.size)
        } finally {
            allowWrite.countDown()
            journal.close()
        }
        BlockRollbackJournal(file).use {
            val records = it.prepareRecovery().get(5, SECONDS).blocks
            assertEquals(count, records.size)
            keys.forEachIndexed { index, at -> assertEquals("original$index", records.getValue(at).data) }
        }
    }

    @Test
    fun recoveryAppliesAtMostTwoHundredBlocksPerTickAndDeletesJournalAfterLastBatch() {
        val game = service()
        var startNotices = 0
        assertEquals(0, game.awaitRecovery(onRestoreStart = { startNotices++ }))
        assertEquals(0, startNotices)
        game.include(key.world)
        repeat(451) { index -> game.remember(key.copy(pos = BlockPos(index, 65, 4))) { BlockSnapshot("stone") } }
        game.finish()
        val batchSizes = mutableListOf<Int>()
        var previousSize = 0
        assertEquals(451, game.awaitRecovery(onRestoreStart = {
            assertTrue(blocks.isEmpty())
            startNotices++
        }) {
            if (blocks.size != previousSize) batchSizes.add(blocks.size - previousSize)
            previousSize = blocks.size
            if (blocks.size in 1 until 451) assertTrue(Files.exists(file))
        })
        assertEquals(listOf(200, 200, 51), batchSizes)
        assertEquals(1, startNotices)
        assertFalse(Files.exists(file))
    }

    @Test
    fun consecutiveRecoveriesCanRecordTheSameBlockAgain() {
        val game = service()
        game.awaitRecovery()
        game.include(key.world)
        game.remember(key) { BlockSnapshot("minecraft:oak_log[axis=z]") }
        game.finishAndRecover()
        assertEquals("minecraft:oak_log[axis=z]", blocks[key])
        game.include(key.world)
        game.remember(key) { BlockSnapshot("minecraft:stone") }
        game.finishAndRecover()
        assertEquals("minecraft:stone", blocks[key])
    }

    @Test
    fun firstChangeSurvivesBlackoutAndRepeatedWrites() {
        val rollback = service()
        rollback.awaitRecovery()
        val other = key.copy(world = UUID.randomUUID())
        blocks.putAll(mapOf(key to "oak_log[axis=x]", other to "snow[layers=3]"))
        var captures = 0
        fun write(at: WorldBlock, value: String) {
            rollback.remember(at) {
                captures++
                BlockSnapshot(blocks.getValue(at))
            }
            blocks[at] = value
        }
        rollback.include(key.world)
        rollback.playerPlacedBlocks.add(key)
        write(key, "air")
        write(key, "oak_log[axis=x]")
        write(key, "air")
        rollback.include(other.world)
        write(other, "snow[layers=4]")
        write(other, "stone")
        assertEquals(2, captures)
        assertEquals("air", blocks[key])
        rollback.finishAndRecover()
        assertTrue(rollback.playerPlacedBlocks.isEmpty())
        assertEquals("oak_log[axis=x]", blocks[key])
        assertEquals("snow[layers=3]", blocks[other])
        blocks[key] = "new"
        rollback.finishAndRecover()
        assertEquals("new", blocks[key])
    }

    @Test
    fun mountainAndUnzonedTerrainAllowMiningWhileTownBridgeAndCityStayProtected() {
        val mountain = BoundingBox3i(72, 12, 148, 179, 154, 305)
        val zones = linkedMapOf(
            ZoneId.MOUNTAIN to mountain,
            ZoneId.BASE_TOWN to BoundingBox3i(0, 2, 201, 76, 55, 372),
            ZoneId.BRIDGE_RIVER to BoundingBox3i(29, 3, 373, 39, 18, 496),
            ZoneId.CITY to BoundingBox3i(-120, 3, 485, 179, 156, 612)
        )
        for (pos in listOf(BlockPos(100, 30, 220), BlockPos(179, 154, 305), BlockPos(180, 30, 220))) {
            assertTrue(WorldBlockRules.canBreak(zones, pos, placed = false, locked = false))
            assertFalse(WorldBlockRules.canBreak(zones, pos, placed = false, locked = true))
        }
        // 雪山と町の重複地点、橋、市街地。
        for (pos in listOf(BlockPos(74, 30, 220), BlockPos(34, 15, 400), BlockPos(40, 20, 550))) {
            assertFalse(WorldBlockRules.canBreak(zones, pos, placed = false, locked = false))
            assertTrue(WorldBlockRules.canBreak(zones, pos, placed = true, locked = false))
            assertFalse(WorldBlockRules.canBreak(zones, pos, placed = true, locked = true))
        }
        assertTrue(WorldBlockRules.canPlace(false))
        assertFalse(WorldBlockRules.canPlace(true))
    }

    @Test
    fun townLogsAreProtectedOnlyInsideTheConfiguredBounds() {
        val town = BoundingBox3i(-3, 65, 4, 3, 70, 9)
        val outside = key.pos.copy(x = -4)
        for (log in listOf(Material.OAK_LOG, Material.BIRCH_WOOD, Material.STRIPPED_OAK_LOG, Material.STRIPPED_BIRCH_WOOD)) {
            assertTrue(WorldBlockRules.protectedLog(town, key.pos, log))
            assertFalse(WorldBlockRules.protectedLog(town, outside, log))
            assertFalse(WorldBlockRules.protectedLog(null, key.pos, log))
        }
        assertFalse(WorldBlockRules.protectedLog(town, key.pos, Material.STONE))
    }

    @Test
    fun unzonedBreakIsAllowedAndRestoredAtGameEnd() {
        val rollback = service()
        rollback.awaitRecovery()
        rollback.include(key.world)
        blocks[key] = "stone"
        assertTrue(WorldBlockRules.canBreak(emptyMap(), key.pos, placed = false, locked = false))
        rollback.remember(key) { BlockSnapshot(blocks.getValue(key)) }
        blocks[key] = "air"
        assertEquals("air", blocks[key])
        rollback.finishAndRecover()
        assertEquals("stone", blocks[key])
        assertFalse(Files.exists(file))
    }

    @Test
    fun logsGiveFirewoodOnceUntilRegrowthAndStopRestoresImmediately() {
        val harvest = HarvestableBlockService(listOf(HarvestableBlockRule.logs()))
        var block = Material.STRIPPED_BIRCH_WOOD
        val rewards = mutableListOf<Pair<ItemId, Int>>()
        fun cut() = harvest.harvest(key, block, { block = Material.STRIPPED_BIRCH_WOOD },
            { block = it }, { item, amount -> rewards.add(item to amount) })
        assertTrue(cut())
        assertEquals(Material.AIR, block)
        assertFalse(cut())
        assertEquals(listOf(ItemId.FIREWOOD to 1), rewards)
        harvest.tick(490)
        assertEquals(Material.AIR, block)
        assertTrue(harvest.waiting(key))
        harvest.tick(10)
        assertEquals(Material.STRIPPED_BIRCH_WOOD, block)
        assertTrue(cut())
        harvest.restoreAll()
        assertEquals(Material.STRIPPED_BIRCH_WOOD, block)
        assertFalse(harvest.waiting(key))
        block = Material.STONE
        harvest.tick(500)
        assertEquals(Material.STONE, block)
        assertFalse(cut())
        val rule = HarvestableBlockRule.logs(3)
        assertTrue(listOf(Material.OAK_LOG, Material.OAK_WOOD, Material.STRIPPED_OAK_LOG).all(rule.matches))
    }

    @Test
    fun mountainMushroomsDropOnlyFromLogsBelowTheQuarterChance() {
        assertTrue(WorldBlockRules.dropsMountainMushroom(ZoneId.MOUNTAIN, Material.OAK_LOG, 0.0))
        assertTrue(WorldBlockRules.dropsMountainMushroom(ZoneId.MOUNTAIN, Material.STRIPPED_BIRCH_WOOD, 0.249))
        assertFalse(WorldBlockRules.dropsMountainMushroom(ZoneId.MOUNTAIN, Material.OAK_LOG, 0.25))
        assertFalse(WorldBlockRules.dropsMountainMushroom(ZoneId.MOUNTAIN, Material.STONE, 0.0))
        assertFalse(WorldBlockRules.dropsMountainMushroom(ZoneId.CITY, Material.OAK_LOG, 0.0))
        assertFalse(WorldBlockRules.dropsMountainMushroom(null, Material.OAK_LOG, 0.0))
    }

    @Test
    fun snowIsBlockedInTownCityAndBridgeAndAboveAllIce() {
        val zones = mapOf(
            ZoneId.MOUNTAIN to BoundingBox3i(72, 12, 148, 179, 154, 305),
            ZoneId.BASE_TOWN to BoundingBox3i(0, 2, 201, 76, 55, 372),
            ZoneId.BRIDGE_RIVER to BoundingBox3i(29, 3, 373, 39, 18, 496),
            ZoneId.CITY to BoundingBox3i(-120, 3, 485, 179, 156, 612)
        )
        for ((x, z) in listOf(0 to 201, 76 to 305, 29 to 373, 39 to 484, -120 to 485, 179 to 612)) {
            assertTrue(WorldBlockRules.snowFreeColumn(zones, x, z))
            assertTrue(WorldBlockRules.snowFreeChunk(zones, x shr 4, z shr 4))
        }
        for ((x, z) in listOf(100 to 220, 28 to 373, 40 to 484, -121 to 485, 179 to 613)) {
            assertFalse(WorldBlockRules.snowFreeColumn(zones, x, z))
        }
        assertFalse(WorldBlockRules.snowFreeChunk(zones, -9, 32))
        assertFalse(WorldBlockRules.iceBelow(Material.STONE))
        for (ice in listOf(Material.ICE, Material.PACKED_ICE, Material.BLUE_ICE, Material.FROSTED_ICE)) {
            assertTrue(WorldBlockRules.iceBelow(ice))
        }
    }

    @Test
    fun batchedSnowAndSnowyGrassAreRestoredAfterRestart() {
        val ground = key.copy(pos = key.pos.copy(y = key.pos.y - 1))
        BlockRollbackJournal(file).use {
            it.append(key, BlockSnapshot("snow[layers=3]"))
            it.append(ground, BlockSnapshot("grass_block[snowy=true]"))
        }
        assertEquals(2, service().awaitRecovery())
        assertEquals("snow[layers=3]", blocks[key])
        assertEquals("grass_block[snowy=true]", blocks[ground])
    }

    @Test
    fun waitingAndNonActiveStatesBlockSurvivalAndAdventureWhileCreativeRemainsAllowed() {
        for (phase in listOf(GamePhase.LOBBY, GamePhase.TRANSITIONING, GamePhase.CLEAR, GamePhase.FAILED)) {
            assertFalse(WorldBlockRules.canActivelyModifyWorld(GameMode.SURVIVAL, phase, false, true, true))
            assertFalse(WorldBlockRules.canActivelyModifyWorld(GameMode.ADVENTURE, phase, false, true, true))
            assertFalse(WorldBlockRules.canActivelyModifyWorld(GameMode.SPECTATOR, phase, false, true, true))
            assertTrue(WorldBlockRules.canActivelyModifyWorld(GameMode.CREATIVE, phase, false, false, false))
        }
        // ACTIVE でも修復中・非参加者・非追跡ワールドなら不可
        assertFalse(WorldBlockRules.canActivelyModifyWorld(GameMode.SURVIVAL, GamePhase.ACTIVE, true, true, true))
        assertFalse(WorldBlockRules.canActivelyModifyWorld(GameMode.SURVIVAL, GamePhase.ACTIVE, false, false, true))
        assertFalse(WorldBlockRules.canActivelyModifyWorld(GameMode.SURVIVAL, GamePhase.ACTIVE, false, true, false))
        assertTrue(WorldBlockRules.canActivelyModifyWorld(GameMode.SURVIVAL, GamePhase.ACTIVE, false, true, true))
        assertTrue(WorldBlockRules.canActivelyModifyWorld(GameMode.ADVENTURE, GamePhase.ACTIVE, false, true, true))
    }

    @Test
    fun protectedColumnsAndLogsCoverFullHeightAndCityBridgeAndCaveWhileMountainStaysHarvestable() {
        val zones = linkedMapOf(
            ZoneId.MOUNTAIN to BoundingBox3i(72, 12, 148, 179, 154, 305),
            ZoneId.BASE_TOWN to BoundingBox3i(0, 2, 201, 76, 55, 372),
            ZoneId.BRIDGE_RIVER to BoundingBox3i(29, 3, 373, 39, 18, 496),
            ZoneId.CITY to BoundingBox3i(-120, 3, 485, 179, 156, 612)
        )
        // BASE_TOWN / BRIDGE_RIVER の選択箱 Y 範囲外（屋根・橋面・地下基礎）も保護
        for (pos in listOf(
            BlockPos(20, 80, 250),
            BlockPos(20, 1, 250),
            BlockPos(34, 25, 420),
            BlockPos(40, 20, 550)
        )) {
            assertFalse(WorldBlockRules.canBreak(zones, pos, placed = false, locked = false))
            assertTrue(WorldBlockRules.canBreak(zones, pos, placed = true, locked = false))
            assertTrue(WorldBlockRules.protectedLog(zones, pos, Material.SPRUCE_LOG))
            assertTrue(WorldBlockRules.protectedLog(zones, pos, Material.STRIPPED_SPRUCE_WOOD))
        }
        // 裏山の原木は引き続き伐採可能
        val mountainLog = BlockPos(100, 30, 220)
        assertFalse(WorldBlockRules.protectedLog(zones, mountainLog, Material.OAK_LOG, ZoneId.MOUNTAIN))
        assertTrue(WorldBlockRules.canBreak(zones, mountainLog, placed = false, locked = false, zone = ZoneId.MOUNTAIN))
        // 洞窟は壁・支柱保護を維持しつつ鉱石採取を許可
        val cavePos = BlockPos(100, 25, 220)
        assertFalse(WorldBlockRules.canBreak(zones, cavePos, placed = false, locked = false, zone = ZoneId.CAVE))
        assertTrue(WorldBlockRules.protectedLog(zones, cavePos, Material.SPRUCE_LOG, ZoneId.CAVE))
        val oreService = HarvestableBlockService(HarvestableBlockRule.ores())
        assertEquals(
            HarvestBreak.HARVEST,
            oreService.breakDecision(Material.IRON_ORE, ZoneId.CAVE, waterAbove = false, protected = true)
        )
    }

    @Test
    fun mutatingAndWaitingInteractionsAreBlockedWhileDoorsRemainUsable() {
        assertTrue(WorldBlockRules.isBlockMutatingInteraction(Action.RIGHT_CLICK_BLOCK, Material.SPRUCE_LOG, Material.STONE_AXE))
        assertTrue(WorldBlockRules.isBlockMutatingInteraction(Action.RIGHT_CLICK_BLOCK, Material.GRASS_BLOCK, Material.STONE_SHOVEL))
        assertTrue(WorldBlockRules.isBlockMutatingInteraction(Action.RIGHT_CLICK_BLOCK, Material.CAMPFIRE, Material.STONE_SHOVEL))
        assertTrue(WorldBlockRules.isBlockMutatingInteraction(Action.RIGHT_CLICK_BLOCK, Material.DIRT, Material.STONE_HOE))
        assertTrue(WorldBlockRules.isBlockMutatingInteraction(Action.RIGHT_CLICK_BLOCK, Material.FLOWER_POT, null))
        assertTrue(WorldBlockRules.isBlockMutatingInteraction(Action.RIGHT_CLICK_BLOCK, Material.OAK_SIGN, null))
        assertTrue(WorldBlockRules.isBlockMutatingInteraction(Action.PHYSICAL, Material.FARMLAND, null))
        assertFalse(WorldBlockRules.isBlockMutatingInteraction(Action.RIGHT_CLICK_BLOCK, Material.OAK_DOOR, null))

        assertTrue(WorldBlockRules.shouldCancelWaitingInteract(Action.RIGHT_CLICK_BLOCK, Material.CHEST, null, isInventoryHolder = true))
        assertTrue(WorldBlockRules.shouldCancelWaitingInteract(Action.RIGHT_CLICK_BLOCK, Material.OAK_TRAPDOOR, null, isInventoryHolder = false))
        assertTrue(WorldBlockRules.shouldCancelWaitingInteract(Action.RIGHT_CLICK_BLOCK, Material.RED_BED, null, isInventoryHolder = false))
        assertFalse(WorldBlockRules.shouldCancelWaitingInteract(Action.RIGHT_CLICK_BLOCK, Material.OAK_DOOR, null, isInventoryHolder = false))
    }
}
