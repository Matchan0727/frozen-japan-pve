package jp.contest.winter.combat

import jp.contest.winter.api.EnemyType
import jp.contest.winter.api.ItemId
import jp.contest.winter.core.CoreRuntimeSettings
import jp.contest.winter.core.duePlayer
import jp.contest.winter.ui.hud.actionBarDue
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.UUID

class CombatLimitsTest {
    @Test
    fun lootMergesBeforeInsertAndOnlyExcessFallsAtFeet() {
        val item = ItemId.SCRAP
        val drops = listOf(LootDrop(item, 12), LootDrop(item, 58))
        val attempts = mutableListOf<Int>()
        val ground = mutableListOf<Int>()
        val received = LootDelivery.deliver(drops, { 64 }, { _, n ->
            attempts.add(n)
            if (attempts.size == 1) 4 else n
        }) { _, n -> ground.add(n) }
        assertEquals(listOf(64, 6), attempts)
        assertEquals(60, received)
        assertEquals(listOf(10), ground)
        ground.clear()
        assertEquals(0, LootDelivery.deliver(drops.take(1), { 64 }, { _, n -> n }) { _, n -> ground.add(n) })
        assertEquals(listOf(12), ground)
        val yaml = YamlConfiguration()
        assertTrue(EnemySettings.parse(yaml).directLoot)
        yaml.set("direct-loot", false)
        assertFalse(EnemySettings.parse(yaml).directLoot)
    }

    @Test
    fun refillPreservesWholeWaveAndRetriesMissingChunks() {
        val wave = WaveDirector()
        val limit = PlayerCountScaler().concurrentLimit(8)
        assertEquals(12, limit)
        val living = MutableList(limit) { UUID.randomUUID() }
        val request = WaveDirector.Pending(EnemyType.BANDIT, true)
        wave.start(0, living, List(5) { request })
        wave.refill(40, limit - living.size) { fail("満員") }
        repeat(4) {
            living.removeFirst()
            assertFalse(wave.reconcile(50, 20, living::contains))
            wave.refill(80, limit - living.size) { UUID.randomUUID().also(living::add) }
            assertEquals(12, living.size)
        }
        assertFalse(wave.reconcile(90, 20) { false })
        wave.refill(120, limit) { null }
        assertEquals(1, wave.remaining)
        wave.refill(160, limit) { assertEquals(request, it); UUID.randomUUID() }
        assertEquals(0, wave.waiting)
        assertFalse(wave.reconcile(170, 20) { true })
        assertTrue(wave.reconcile(180, 20) { false })
        assertEquals(WavePhase.INTERMISSION, wave.phase)
    }

    @Test
    fun spectatorAndScalingAreIndependent() {
        val settings = CoreRuntimeSettings()
        assertFalse(settings.spectatorAt(9))
        assertTrue(settings.spectatorAt(10))
        assertFalse(settings.copy(maxActivePlayers = 0).spectatorAt(100))
        assertEquals(8, settings.scaled(100))
        assertEquals(2, settings.scaled(2))
    }

    @Test
    fun updatesAreDistributedAndUnchangedHudIsSuppressed() {
        val ids = List(10) { UUID(0, it.toLong()) }
        for (tick in 0L..1L) assertEquals(5, ids.count { duePlayer(it, tick, 2) })
        assertTrue(duePlayer(UUID(0, 2147483648L), 0, 2))
        assertFalse(actionBarDue("hp", "hp", 20))
        assertTrue(actionBarDue("hp2", "hp", 1))
        assertTrue(actionBarDue("hp", "hp", 50))
    }

    @Test
    fun registryRemovesExpiredProjectileAndDisplayExactlyOnce() {
        var tick = 0
        val removed = mutableListOf<UUID>()
        val registry = ProjectileRegistry({ removed.add(it) }) { tick }
        repeat(24) { assertTrue(registry.reserve()) }
        assertFalse(registry.reserve())
        val projectile = org.mockito.Mockito.mock(org.bukkit.entity.Projectile::class.java)
        val id = UUID.randomUUID()
        val world = org.mockito.Mockito.mock(org.bukkit.World::class.java)
        org.mockito.Mockito.`when`(projectile.world).thenReturn(world)
        org.mockito.Mockito.`when`(projectile.uniqueId).thenReturn(id)
        org.mockito.Mockito.`when`(projectile.location).thenReturn(org.bukkit.Location(world, 0.0, 0.0, 0.0))
        org.mockito.Mockito.`when`(projectile.isValid).thenReturn(true)
        registry.track(projectile, 30, 64.0)
        tick = 29
        assertTrue(registry.reserve())
        registry.sweep()
        assertEquals(1, registry.size)
        tick++
        registry.sweep()
        registry.sweep()
        assertEquals(0, registry.size)
        assertEquals(listOf(id), removed)
        org.mockito.Mockito.verify(projectile).remove()
    }

    @Test
    fun flightsExpireAtTtlOrBeyondRange() {
        for (ttl in listOf(30, 60)) {
            val limit = FlightLimit(10, ttl, 64.0)
            assertFalse(limit.expired(9 + ttl, 4096.0))
            assertTrue(limit.expired(10 + ttl, 0.0))
            assertTrue(limit.expired(11, 4097.0))
        }
    }
}
