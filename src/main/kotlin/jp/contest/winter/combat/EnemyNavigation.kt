package jp.contest.winter.combat

import com.destroystokyo.paper.entity.Pathfinder
import jp.contest.winter.api.AnchorPoint
import org.bukkit.Location
import org.bukkit.entity.Mob
import org.bukkit.util.Vector
import kotlin.math.ceil

internal class EnemyNavigation {
    val stall = EnemyStall()
    private val visited = mutableSetOf<AnchorPoint>()
    private var waypoint: AnchorPoint? = null
    private var lastDestination: Location? = null
    private var nextPlanTick = 0L
    private var pathSpeed = 0.0

    fun stop(mob: Mob) {
        mob.pathfinder.stopPathfinding()
        lastDestination = null
        nextPlanTick = 0L
        stall.sample(mob.location.toAnchor(), moving = false)
    }

    fun steer(
        mob: Mob,
        destination: Location,
        waypoints: List<AnchorPoint>,
        speed: Double,
        now: Long,
        allowPartialOrBlockedPath: Boolean = false
    ) {
        val origin = mob.location
        if (waypoint !in waypoints) waypoint = null
        waypoint?.let {
            if (origin.distanceSquared(it.toLocation(mob.world)) <= 4.0) {
                visited.add(it)
                waypoint = null
                nextPlanTick = 0L
            }
        }
        if (pathSpeed != speed) {
            replan()
            pathSpeed = speed
        }
        val previous = lastDestination
        if (previous != null && previous.distanceSquared(destination) <= 6.25 && mob.pathfinder.hasPath()) return
        if (now < nextPlanTick) return
        nextPlanTick = now + 20L

        val direct = destination.toAnchor()
        val candidates = listOfNotNull(waypoint) +
            EnemyTactics.waypoints(origin.toAnchor(), direct, waypoints, visited).filter { it != waypoint }
        var attempts = 10
        for (point in candidates.take(3) + direct) {
            val goal = point.toLocation(mob.world)
            val horizontal = forward(origin, goal) ?: continue
            val lateral = Vector(-horizontal.z, 0.0, horizontal.x)
            val longRoute = origin.clone().apply { y = goal.y }.distanceSquared(goal) >=
                EnemyTactics.ROUTE_SPLIT * EnemyTactics.ROUTE_SPLIT
            val searches = when {
                point != direct -> listOf(22.0 to 0.0)
                longRoute -> listOf(22.0 to 0.0, 22.0 to 4.0, 22.0 to -4.0, 20.0 to 8.0, 20.0 to -8.0,
                    12.0 to 6.0, 12.0 to -6.0)
                else -> listOf(22.0 to 0.0, 22.0 to 4.0, 22.0 to -4.0)
            }
            for ((step, offset) in searches) {
                val aim = EnemyTactics.routeTarget(origin.toAnchor(), point, step).toLocation(mob.world)
                    .add(lateral.clone().multiply(offset))
                val land = ground(mob, aim, verticalSearch = if (longRoute) 8 else 4) ?: continue
                if ((attempts--) <= 0) {
                    if (allowPartialOrBlockedPath) {
                        mob.pathfinder.moveTo(destination, speed)
                        lastDestination = destination
                    }
                    return
                }
                val path = reachablePath(mob, land, allowPartial = allowPartialOrBlockedPath) ?: continue
                if (mob.pathfinder.moveTo(path, speed)) {
                    waypoint = point.takeIf { it != direct }
                    lastDestination = destination
                    return
                }
            }
        }
        if (allowPartialOrBlockedPath) {
            mob.pathfinder.moveTo(destination, speed)
            lastDestination = destination
        }
    }

    fun replan() {
        lastDestination = null
        nextPlanTick = 0L
    }

    fun detour(mob: Mob, direction: Vector, destination: Location, speed: Double): Boolean {
        val origin = mob.location
        val lateral = Vector(-direction.z, 0.0, direction.x)
        for (side in listOf(1.6, -1.6, 0.0)) {
            val candidate = origin.clone().add(direction.clone().multiply(2.3)).add(lateral.clone().multiply(side))
            val land = ground(mob, candidate, 2) ?: continue
            val path = reachablePath(mob, land) ?: continue
            if (mob.pathfinder.moveTo(path, speed)) {
                lastDestination = destination
                pathSpeed = speed
                return true
            }
        }
        return false
    }

    fun warp(mob: Mob, destination: Location, insideTown: (Location) -> Boolean): Boolean {
        val origin = mob.location
        if (insideTown(origin)) return false
        val goal = waypoint?.toLocation(mob.world) ?: destination
        val direction = forward(origin, goal) ?: return false
        val lateral = Vector(-direction.z, 0.0, direction.x)
        for (step in listOf(4.0, 3.0, 5.0, 2.0)) {
            for (side in listOf(0.0, 1.0, -1.0, 2.0, -2.0)) {
                val aim = origin.clone().add(direction.clone().multiply(step)).add(lateral.clone().multiply(side))
                val land = ground(mob, aim, 3, airOnly = true) ?: continue
                val displacement = land.toVector().subtract(origin.toVector())
                val samples = ceil(displacement.length() * 4).toInt()
                if ((1..samples).any { insideTown(origin.clone().add(displacement.clone().multiply(it.toDouble() / samples))) }) continue
                land.yaw = origin.yaw
                land.pitch = origin.pitch
                if (mob.teleport(land)) {
                    stop(mob)
                    return true
                }
            }
        }
        return false
    }

    companion object {
        fun forward(from: Location, to: Location): Vector? {
            val vector = to.toVector().subtract(from.toVector()).setY(0.0)
            return vector.takeIf { it.lengthSquared() > 1.0e-6 }?.normalize()
        }

        private fun reachablePath(mob: Mob, land: Location, allowPartial: Boolean = false): Pathfinder.PathResult? {
            val path = mob.pathfinder.findPath(land, 0) ?: return null
            if (allowPartial && path.points.isNotEmpty()) return path
            val end = path.finalPoint ?: return null
            return path.takeIf { end.distanceSquared(land) <= 2.25 }
        }

        private fun ground(mob: Mob, aim: Location, verticalSearch: Int, airOnly: Boolean = false): Location? {
            val world = mob.world
            val x = aim.blockX
            val z = aim.blockZ
            if (!world.isChunkLoaded(x shr 4, z shr 4)) return null
            for (depth in 0..verticalSearch) {
                for (offset in if (depth == 0) listOf(0) else listOf(depth, -depth)) {
                    val y = aim.blockY + offset
                    if (y <= world.minHeight || y + ceil(mob.height).toInt() >= world.maxHeight) continue
                    val ground = world.getBlockAt(x, y - 1, z)
                    val feet = world.getBlockAt(x, y, z)
                    val head = world.getBlockAt(x, y + 1, z)
                    if (!ground.type.isSolid || ground.isPassable || feet.isLiquid || head.isLiquid ||
                        !feet.isPassable || !head.isPassable) continue
                    if (airOnly && (!feet.type.isAir || !head.type.isAir)) continue
                    val land = Location(world, x + 0.5, y.toDouble(), z + 0.5)
                    if (world.worldBorder.isInside(land) && !mob.collidesAt(land)) return land
                }
            }
            return null
        }
    }
}

internal fun Location.toAnchor() = AnchorPoint(x, y, z)
