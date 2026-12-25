package jp.contest.winter.combat

import com.destroystokyo.paper.entity.Pathfinder
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.entity.Mob
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import java.lang.reflect.Proxy
import java.util.UUID

class EnemyNavigationTest {
    @Test
    fun enemiesPlanOnDifferentFramesEvenAfterReplanAndStop() {
        val first = Enemy(0)
        val second = Enemy(1)

        for ((frame, tick) in listOf(103L, 113L, 123L, 133L).withIndex()) {
            for (enemy in listOf(first, second)) {
                enemy.navigation.stop(enemy.mob)
                enemy.navigation.replan()
                enemy.steer(tick)
            }
            assertEquals((frame + 2) / 2, first.searches.size)
            assertEquals((frame + 1) / 2, second.searches.size)
        }
    }

    @Test
    fun fallbackInstallsTheComputedPathAndReusesItUntilTheTargetMovesTwoBlocks() {
        val enemy = Enemy(0)
        enemy.steer(100)
        assertSame(enemy.path, enemy.installed.single())

        enemy.goal.y += 1.5
        enemy.steer(120)
        assertEquals(1, enemy.searches.size)

        enemy.goal.y += 0.5
        enemy.steer(130)
        assertEquals(1, enemy.searches.size)

        enemy.steer(140)
        enemy.steer(140, speed = 1.05)
        assertEquals(2, enemy.searches.size)
        assertEquals(listOf(64.0, 66.0), enemy.searches.map { it.y })
        assertEquals(listOf(0.8, 0.8), enemy.speeds)
    }

    @Test
    fun failedSearchRetriesOnlyOnTheNextAssignedFrame() {
        val enemy = Enemy(1)
        enemy.canFindPath = false
        enemy.steer(110)
        enemy.navigation.replan()
        enemy.steer(110)
        enemy.steer(120)
        assertEquals(1, enemy.searches.size)
        assertEquals(0, enemy.installed.size)

        enemy.canFindPath = true
        enemy.steer(130)
        assertEquals(2, enemy.searches.size)
        assertSame(enemy.path, enemy.installed.single())
    }

    private class Enemy(id: Long) {
        val navigation = EnemyNavigation()
        private val world = stub<World> { method, _ -> error(method) }
        val goal = Location(world, 0.0, 64.0, 0.0)
        val searches = mutableListOf<Location>()
        val installed = mutableListOf<Pathfinder.PathResult>()
        val speeds = mutableListOf<Double>()
        var canFindPath = true
        private var moving = false
        val path = stub<Pathfinder.PathResult> { method, _ -> error(method) }
        private val pathfinder = stub<Pathfinder> { method, args ->
            when (method) {
                "findPath" -> {
                    searches.add((args[0] as Location).clone())
                    path.takeIf { canFindPath }
                }
                "moveTo" -> {
                    installed.add(args[0] as Pathfinder.PathResult)
                    speeds.add(args[1] as Double)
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
        val mob = stub<Mob> { method, _ ->
            when (method) {
                "getLocation" -> Location(world, 0.0, 65.0, 0.0)
                "getWorld" -> world
                "getPathfinder" -> pathfinder
                "getUniqueId" -> UUID(0, id)
                else -> error(method)
            }
        }

        fun steer(tick: Long, speed: Double = 0.8) =
            navigation.steer(mob, goal, emptyList(), speed, tick, allowPartialOrBlockedPath = true)
    }
}

private inline fun <reified T> stub(crossinline handler: (String, Array<out Any?>) -> Any?): T =
    T::class.java.cast(Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { proxy, method, args ->
        if (method.name == "equals") proxy === args?.get(0) else handler(method.name, args ?: emptyArray())
    })
