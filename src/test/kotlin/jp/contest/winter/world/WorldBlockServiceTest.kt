package jp.contest.winter.world

import jp.contest.winter.api.BlockPos
import jp.contest.winter.api.BoundingBox3i
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.ZoneId
import org.bukkit.Material
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.UUID

class WorldBlockServiceTest {
    @TempDir lateinit var dir: Path
    private val file get() = dir.resolve("block-rollback.wal")
    private val blocks = mutableMapOf<WorldBlock, String>()
    private val saved = mutableListOf<UUID>()
    private var unavailable: UUID? = null
    private var failSave: UUID? = null
    private var failRestore: WorldBlock? = null
    private val storage = object : BlockStorage {
        override fun loaded(id: UUID) = id != unavailable
        override fun restore(key: WorldBlock, snapshot: BlockSnapshot) {
            check(Files.exists(file))
            check(key != failRestore)
            blocks[key] = snapshot.data
        }
        override fun save(id: UUID) {
            check(Files.exists(file))
            check(id != failSave)
            saved.add(id)
        }
    }

    private fun service() = WorldBlockRollbackService(BlockRollbackJournal(file), storage)

    private val key = WorldBlock(UUID.randomUUID(), BlockPos(-3, 65, 4))

    @Test
    fun restartRestoresFourWorldsEvenIfRecoveryItselfIsInterrupted() {
        val keys = List(4) { key.copy(world = UUID.randomUUID()) }
        val journal = BlockRollbackJournal(file)
        val game = WorldBlockRollbackService(journal, storage)
        keys.forEachIndexed { index, at ->
            game.include(at.world)
            game.remember(at) { BlockSnapshot("original$index") }
            game.remember(at) { error("同一座標は再記録しない") }
            blocks[at] = "air"
        }
        // finish を呼ばずプロセス終了を模擬。
        journal.close()
        unavailable = keys.last().world
        val restart = service()
        assertThrows(IllegalStateException::class.java) { restart.recover() }
        assertThrows(IllegalStateException::class.java) { restart.include(key.world) }
        assertTrue(restart.pendingRecovery)
        unavailable = null
        failRestore = keys[1]
        assertThrows(IllegalStateException::class.java) { restart.recover() }
        assertEquals("original0", blocks[keys.first()])
        assertEquals("air", blocks[keys[1]])
        failRestore = null
        failSave = keys.last().world
        assertThrows(IllegalStateException::class.java) { service().recover() }
        assertTrue(Files.exists(file))
        failSave = null
        saved.clear()
        assertEquals(4, service().recover())
        assertEquals(keys.map { it.world }, saved)
        keys.forEachIndexed { index, at -> assertEquals("original$index", blocks[at]) }
        assertFalse(Files.exists(file))
        assertEquals(0, service().recover())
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
        assertArrayEquals(tile, journal.read().getValue(key).tile)
        assertEquals(1, service().recover())
        assertEquals("minecraft:chest[facing=north]", blocks[key])
    }

    @Test
    fun corruptionIsReportedWithoutOverwritingOrDeletingFile() {
        BlockRollbackJournal(file).use { it.append(key, BlockSnapshot("stone")) }
        val bytes = Files.readAllBytes(file)
        bytes[bytes.lastIndex] = 0
        Files.write(file, bytes)
        assertThrows(IllegalStateException::class.java) { service().recover() }
        assertArrayEquals(bytes, Files.readAllBytes(file))
        assertTrue(saved.isEmpty())
    }

    @Test
    fun failedJournalWriteDoesNotChangeBlockGrantRewardOrReserveRespawn() {
        val journal = BlockRollbackJournal(dir.resolve("missing/rollback.wal"))
        val game = WorldBlockRollbackService(journal, storage)
        val harvest = HarvestableBlockService(listOf(HarvestableBlockRule.logs()))
        game.include(key.world)
        var block = Material.OAK_LOG
        assertThrows(java.io.IOException::class.java) {
            harvest.harvest(key, block, {}, {
                game.remember(key) { BlockSnapshot("minecraft:oak_log[axis=x]") }
                block = it
            }, { _, _ -> error("保存失敗時に薪を付与しない") })
        }
        assertEquals(Material.OAK_LOG, block)
        assertFalse(harvest.waiting(key))
        Files.createDirectory(dir.resolve("missing"))
        game.remember(key) { BlockSnapshot("minecraft:oak_log[axis=x]") }
        journal.close()
        assertEquals("minecraft:oak_log[axis=x]", journal.read().getValue(key).data)
    }

    @Test
    fun cleanFinishWaitsForSaveAndCanRetryAfterFailure() {
        val game = service()
        game.include(key.world)
        game.remember(key) { BlockSnapshot("minecraft:oak_log[axis=z]") }
        failSave = key.world
        assertThrows(IllegalStateException::class.java) { game.finish() }
        assertTrue(game.pendingRecovery)
        failSave = null
        assertEquals(1, game.recover())
        game.include(key.world)
        game.remember(key) { BlockSnapshot("minecraft:stone") }
        game.finish()
        assertEquals("minecraft:stone", blocks[key])
    }

    @Test
    fun firstChangeSurvivesBlackoutAndRepeatedWrites() {
        val rollback = service()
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
        rollback.finish()
        assertTrue(rollback.playerPlacedBlocks.isEmpty())
        assertEquals("oak_log[axis=x]", blocks[key])
        assertEquals("snow[layers=3]", blocks[other])
        blocks[key] = "new"
        rollback.finish()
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
        rollback.include(key.world)
        blocks[key] = "stone"
        assertTrue(WorldBlockRules.canBreak(emptyMap(), key.pos, placed = false, locked = false))
        rollback.remember(key) { BlockSnapshot(blocks.getValue(key)) }
        blocks[key] = "air"
        assertEquals("air", blocks[key])
        rollback.finish()
        assertEquals("stone", blocks[key])
        assertFalse(Files.exists(file))
    }

    @Test
    fun logsGiveFirewoodOnceUntilRegrowthAndStopDiscardsTimers() {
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
        harvest.clear()
        block = Material.STONE
        harvest.tick(500)
        assertEquals(Material.STONE, block)
        assertFalse(cut())
        val rule = HarvestableBlockRule.logs(3)
        assertTrue(listOf(Material.OAK_LOG, Material.OAK_WOOD, Material.STRIPPED_OAK_LOG).all(rule.matches))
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
            it.appendAll(mapOf(key to BlockSnapshot("snow[layers=3]"), ground to BlockSnapshot("grass_block[snowy=true]")))
        }
        assertEquals(2, service().recover())
        assertEquals("snow[layers=3]", blocks[key])
        assertEquals("grass_block[snowy=true]", blocks[ground])
    }
}
