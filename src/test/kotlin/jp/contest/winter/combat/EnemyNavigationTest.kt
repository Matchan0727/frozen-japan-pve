package jp.contest.winter.combat

import com.destroystokyo.paper.entity.Pathfinder
import jp.contest.winter.api.EnemyType
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.WorldBorder
import org.bukkit.attribute.AttributeInstance
import org.bukkit.block.Block
import org.bukkit.entity.Mob
import org.bukkit.util.Vector
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.lang.reflect.Proxy
import java.util.UUID

class EnemyNavigationTest {
    @Test
    fun skipsUnloadedOriginDestinationAndNeighborChunksWithoutSpendingBudget() {
        val enemy = Enemy(1)
        val budget = EnemyPathBudget()

        for (chunk in listOf(0 to 0, -1 to -1, 4 to 0, 5 to 1)) {
            enemy.unloaded += chunk
            enemy.steer(100, budget)
            assertTrue(enemy.searches.isEmpty())
            enemy.unloaded.clear()
        }

        enemy.steer(100, budget)
        assertSame(enemy.path, enemy.installed.single())
        assertTrue(enemy.searches.single().distanceSquared(enemy.origin) <= 14.0 * 14.0)
    }

    @Test
    fun skipsUnloadedPaperSearchAreaBeyondTheEndpointNeighborhoods() {
        val enemy = Enemy(1)
        enemy.origin.x = 15.5
        enemy.goal.x = 12.5
        enemy.unloaded += 2 to 0

        enemy.steer(100)
        assertTrue(enemy.searches.isEmpty())
    }

    @Test
    fun snowOniSteersAndJumpsWithoutAccessingPathfinder() {
        val enemy = Enemy(1, EnemyType.SNOW_ONI)
        val budget = EnemyPathBudget()
        enemy.steer(100, budget, jump = true)

        assertTrue(enemy.navigation.isSteeringDirectly)
        assertEquals(Vector(0.3, 0.42, 0.0), enemy.motion)
        assertFalse(enemy.navigation.detour(enemy.mob, Vector(1.0, 0.0, 0.0), 0.3))
        assertTrue(budget.canSearch(UUID(0, 1)))

        enemy.origin.x = 14.8
        enemy.unloaded += 1 to 0
        enemy.navigation.tickDirect(enemy.mob)
        assertEquals(Vector(0.0, 0.42, 0.0), enemy.motion)
    }

    @Test
    fun budgetAllowsOnlyTwoDistinctEnemiesAndWaitingEnemyCanSearchNextCycle() {
        val first = Enemy(1)
        val second = Enemy(2, EnemyType.ONI_MINION)
        val waiting = Enemy(3)
        val budget = EnemyPathBudget()

        first.steer(100, budget)
        first.navigation.replan()
        first.steer(100, budget)
        second.steer(100, budget)
        waiting.steer(100, budget)

        assertEquals(1, first.searches.size)
        assertEquals(1, second.searches.size)
        assertTrue(waiting.searches.isEmpty())
        waiting.steer(110)
        assertEquals(1, waiting.searches.size)
    }

    @Test
    fun failedSearchWaitsFortyTicksAcrossReplanStopAndDetour() {
        val enemy = Enemy(1)
        enemy.canFindPath = false
        enemy.steer(100)

        enemy.navigation.replan()
        enemy.navigation.stop(enemy.mob)
        assertTrue(enemy.navigation.detour(enemy.mob, Vector(1.0, 0.0, 0.0), 0.3))
        assertTrue(enemy.motion.z > 0.0)
        enemy.canFindPath = true
        for (tick in listOf(100L, 110L, 120L, 130L, 139L)) enemy.steer(tick)
        assertEquals(1, enemy.searches.size)
        assertTrue(enemy.installed.isEmpty())

        enemy.steer(140)
        assertEquals(2, enemy.searches.size)
        assertTrue(enemy.searches.last().z > enemy.searches.first().z)
        assertSame(enemy.path, enemy.installed.single())
    }

    @Test
    fun installsAndReusesPathUntilDestinationMovesOneAndAHalfBlocks() {
        val enemy = Enemy(1)
        enemy.steer(100)
        assertSame(enemy.path, enemy.installed.single())

        enemy.goal.z += 1.0
        enemy.steer(120)
        assertEquals(1, enemy.searches.size)

        enemy.goal.z += 0.5
        enemy.steer(130)
        assertEquals(2, enemy.searches.size)
    }

    @Test
    fun deferredSearchUsesEntityPhaseAndStopCancelsQueuedMovement() {
        val enemy = Enemy(6)
        val queue = EnemyPathBudget(defer = true)
        enemy.steer(100, queue)
        enemy.navigation.flush(enemy.mob, 104, EnemyPathBudget())
        assertTrue(enemy.searches.isEmpty())
        enemy.navigation.flush(enemy.mob, 106, EnemyPathBudget())
        assertEquals(1, enemy.searches.size)
        enemy.goal.z += 3.0
        enemy.steer(110, queue)
        enemy.navigation.stop(enemy.mob)
        enemy.navigation.flush(enemy.mob, 126, EnemyPathBudget())
        assertEquals(1, enemy.searches.size)
    }

    private class Enemy(id: Long, type: EnemyType = EnemyType.BANDIT) {
        val navigation = EnemyNavigation(type)
        val unloaded = mutableSetOf<Pair<Int, Int>>()
        val searches = mutableListOf<Location>()
        val installed = mutableListOf<Pathfinder.PathResult>()
        var canFindPath = true
        var motion = Vector()
        private var moving = false
        private var range = 80.0
        private val followRange = stub<AttributeInstance> { method, args ->
            when (method) {
                "getBaseValue", "getValue" -> range
                "setBaseValue" -> {
                    range = args[0] as Double
                    null
                }
                else -> error(method)
            }
        }
        private val border = stub<WorldBorder> { method, _ -> if (method == "isInside") true else error(method) }
        private val world = stub<World> { method, args ->
            when (method) {
                "isChunkLoaded" -> (args[0] as Int to args[1] as Int) !in unloaded
                "getMinHeight" -> -64
                "getMaxHeight" -> 320
                "getWorldBorder" -> border
                "getBlockAt" -> {
                    check(((args[0] as Int shr 4) to (args[2] as Int shr 4)) !in unloaded)
                    val solid = args[1] == 63
                    stub<Block> { blockMethod, _ ->
                        when (blockMethod) {
                            "isSolid" -> solid
                            "isPassable" -> !solid
                            "isLiquid" -> false
                            else -> error(blockMethod)
                        }
                    }
                }
                else -> error(method)
            }
        }
        val origin = Location(world, 0.5, 64.0, 0.5)
        val goal = Location(world, 65.5, 64.0, 0.5)
        val path = stub<Pathfinder.PathResult> { method, _ ->
            if (method == "getFinalPoint") searches.last() else error(method)
        }
        private val pathfinder = stub<Pathfinder> { method, args ->
            when (method) {
                "findPath" -> {
                    assertTrue(navigation.consumePathRequest())
                    assertFalse(navigation.consumePathRequest())
                    searches.add((args[0] as Location).clone())
                    path.takeIf { canFindPath }
                }
                "moveTo" -> {
                    installed.add(args[0] as Pathfinder.PathResult)
                    moving = true
                    true
                }
                "stopPathfinding" -> {
                    moving = false
                    null
                }
                "hasPath" -> moving
                else -> error(method)
            }
        }
        val mob = stub<Mob> { method, args ->
            when (method) {
                "getLocation" -> origin.clone()
                "getWorld" -> world
                "getPathfinder" -> pathfinder.also { check(type != EnemyType.SNOW_ONI) }
                "getEntityId" -> id.toInt()
                "getUniqueId" -> UUID(0, id)
                "getVelocity" -> motion.clone()
                "setVelocity" -> {
                    motion = args[0] as Vector
                    null
                }
                "isOnGround" -> true
                "getHeight" -> 1.95
                "getWidth" -> 0.6
                "collidesAt" -> false
                else -> error(method)
            }
        }

        fun steer(tick: Long, budget: EnemyPathBudget = EnemyPathBudget(), jump: Boolean = false) =
            navigation.steer(mob, goal, emptyList(), 0.3, tick, budget, jump, followRange)
    }
}

private inline fun <reified T> stub(crossinline handler: (String, Array<out Any?>) -> Any?): T =
    T::class.java.cast(Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { proxy, method, args ->
        if (method.name == "equals") proxy === args?.get(0) else handler(method.name, args ?: emptyArray())
    })
