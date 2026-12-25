package jp.contest.winter.combat

import com.destroystokyo.paper.entity.Pathfinder
import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.BlockPos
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
                replan()
            }
        }
        if (pathSpeed != speed) {
            replan()
            pathSpeed = speed
        }
        val previous = lastDestination
        if (now < nextPlanTick) return
        // 共有 AI ループの実行フレームを敵ごとにずらす。
        val frame = now / CombatBalance.AI_TICK_INTERVAL
        if (Math.floorMod(frame, PLAN_FRAMES) != Math.floorMod(mob.uniqueId.hashCode().toLong(), PLAN_FRAMES)) return
        val pathfinder = mob.pathfinder
        if (previous != null && previous.world == destination.world &&
            previous.distanceSquared(destination) < 4.0 && pathfinder.hasPath()) return
        nextPlanTick = now + PLAN_INTERVAL_TICKS

        val direct = destination.toAnchor()
        val candidates = listOfNotNull(waypoint) +
            EnemyTactics.waypoints(origin.toAnchor(), direct, waypoints, visited).filter { it != waypoint }
        val searched = mutableSetOf<BlockPos>()
        route@ for (point in candidates.take(3) + direct) {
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
                if (!searched.add(BlockPos(land.blockX, land.blockY, land.blockZ))) continue
                val path = reachablePath(pathfinder, land, allowPartial = allowPartialOrBlockedPath)
                if (path != null && pathfinder.moveTo(path, speed)) {
                    waypoint = point.takeIf { it != direct }
                    lastDestination = destination.clone()
                    return
                }
                if (searched.size >= 10) break@route
            }
        }
        if (allowPartialOrBlockedPath && BlockPos(destination.blockX, destination.blockY, destination.blockZ) !in searched) {
            val path = pathfinder.findPath(destination, 0)
            if (path != null && pathfinder.moveTo(path, speed)) lastDestination = destination.clone()
        }
    }

    fun replan() {
        lastDestination = null
    }

    fun detour(mob: Mob, direction: Vector, destination: Location, speed: Double): Boolean {
        val origin = mob.location
        val pathfinder = mob.pathfinder
        val lateral = Vector(-direction.z, 0.0, direction.x)
        for (side in listOf(1.6, -1.6, 0.0)) {
            val candidate = origin.clone().add(direction.clone().multiply(2.3)).add(lateral.clone().multiply(side))
            val land = ground(mob, candidate, 2) ?: continue
            val path = reachablePath(pathfinder, land) ?: continue
            if (pathfinder.moveTo(path, speed)) {
                lastDestination = destination.clone()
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
        private const val PLAN_INTERVAL_TICKS = 20L
        private const val PLAN_FRAMES = PLAN_INTERVAL_TICKS / CombatBalance.AI_TICK_INTERVAL

        fun forward(from: Location, to: Location): Vector? {
            val vector = to.toVector().subtract(from.toVector()).setY(0.0)
            return vector.takeIf { it.lengthSquared() > 1.0e-6 }?.normalize()
        }

        private fun reachablePath(pathfinder: Pathfinder, land: Location, allowPartial: Boolean = false): Pathfinder.PathResult? {
            val path = pathfinder.findPath(land, 0) ?: return null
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
