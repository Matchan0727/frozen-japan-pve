package jp.contest.winter.combat

import io.papermc.paper.entity.TeleportFlag
import com.destroystokyo.paper.entity.Pathfinder
import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.EnemyType
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.attribute.AttributeInstance
import org.bukkit.entity.Mob
import org.bukkit.util.Vector
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.floor

internal class EnemyPathBudget(val defer: Boolean = false) {
    private val searched = mutableSetOf<UUID>()

    fun canSearch(enemy: UUID) = searched.size < 2 && enemy !in searched

    fun tryAcquire(enemy: UUID) = canSearch(enemy) && searched.add(enemy)
}

internal class EnemyNavigation(private val type: EnemyType) {
    val breach = Breach()
    var pathFailed = false
        private set

    fun openedPassage(now: Long) {
        nextPlanTick = now
        nextCandidate = 0
        pending = null
        pathFailed = false
        replan()
    }

    val stall = EnemyStall()
    private val visited = mutableSetOf<AnchorPoint>()
    private var waypoint: AnchorPoint? = null
    private var lastDestination: Location? = null
    private var nextPlanTick = 0L
    private class Request(val due: Long, val goal: Location, val routes: List<AnchorPoint>,
                          val speed: Double, val range: AttributeInstance?)
    private var pending: Request? = null

    fun flush(mob: Mob, now: Long, budget: EnemyPathBudget) {
        val request = pending ?: return
        if (now < request.due || !budget.canSearch(mob.uniqueId)) return
        pending = null
        steer(mob, request.goal, request.routes, request.speed, now, budget, followRange = request.range)
    }
    private var pathSpeed = 0.0
    private var nextCandidate = 0
    private var directDestination: Location? = null
    private var directSpeed = 0.0
    private var pathRequested = false
    val isSteeringDirectly: Boolean get() = directDestination != null

    fun stop(mob: Mob) {
        pending = null
        directDestination = null
        if (type == EnemyType.SNOW_ONI) {
            mob.velocity = Vector(0.0, mob.velocity.y, 0.0)
        } else {
            mob.pathfinder.stopPathfinding()
        }
        lastDestination = null
        stall.sample(mob.location.toAnchor(), moving = false)
    }

    fun steer(
        mob: Mob,
        destination: Location,
        waypoints: List<AnchorPoint>,
        speed: Double,
        now: Long,
        budget: EnemyPathBudget,
        jump: Boolean = false,
        followRange: AttributeInstance? = null
    ) {
        if (type == EnemyType.SNOW_ONI) {
            directDestination = destination
            directSpeed = speed
            tickDirect(mob, jump)
            return
        }
        if (budget.defer) {
            // 2tick の共有ループで各個体の位相に合わせる。混雑した枠は次回へ持ち越す。
            val earliest = maxOf(now, nextPlanTick)
            val due = pending?.due ?: if (nextPlanTick > 0 && nextPlanTick >= now) nextPlanTick
                else earliest + Math.floorMod(mob.entityId.toLong() - earliest, PLAN_INTERVAL_TICKS)
            pending = Request(due, destination.clone(), waypoints, speed, followRange)
            return
        }
        val origin = mob.location
        val world = mob.world
        if (destination.world != world) return
        if (waypoint !in waypoints) waypoint = null
        waypoint?.let {
            if (origin.distanceSquared(it.toLocation(world)) <= 4.0) {
                visited.add(it)
                waypoint = null
                replan()
            }
        }
        if (pathSpeed != speed) {
            replan()
            pathSpeed = speed
        }
        if (now < nextPlanTick || !budget.canSearch(mob.uniqueId)) return
        val pathfinder = mob.pathfinder
        val previous = lastDestination
        if (previous != null && previous.world == world &&
            previous.distanceSquared(destination) < 2.25 && pathfinder.hasPath()) return

        // Paper 26.3 は目標距離とは別に FOLLOW_RANGE（下限 16）+ 8 の領域を参照する。
        val range = followRange ?: return
        if (range.baseValue > PATH_FOLLOW_RANGE) range.baseValue = PATH_FOLLOW_RANGE
        val radius = floor(maxOf(PATH_FOLLOW_RANGE, range.value)).toInt() + 8
        if (!chunksLoaded(world, (origin.blockX - radius) shr 4, (origin.blockX + radius) shr 4,
                (origin.blockZ - radius) shr 4, (origin.blockZ + radius) shr 4) ||
            !neighborhoodLoaded(world, origin) || !neighborhoodLoaded(world, destination)) return

        val direct = destination.toAnchor()
        val points = listOfNotNull(waypoint) +
            EnemyTactics.waypoints(origin.toAnchor(), direct, waypoints, visited).filter { it != waypoint }.take(2)
        val candidates = points.map { it to 0.0 } + listOf(direct to 0.0, direct to 4.0, direct to -4.0)
        for (offset in candidates.indices) {
            val index = (nextCandidate + offset) % candidates.size
            val (point, lateral) = candidates[index]
            val goal = point.toLocation(world)
            if (lateral != 0.0) {
                val direction = forward(origin, goal) ?: continue
                goal.add(-direction.z * lateral, 0.0, direction.x * lateral)
            }
            val delta = goal.toVector().subtract(origin.toVector())
            val aim = if (delta.lengthSquared() > AIM_DISTANCE * AIM_DISTANCE) {
                origin.clone().add(delta.normalize().multiply(AIM_DISTANCE))
            } else {
                goal
            }
            if (!neighborhoodLoaded(world, aim)) continue
            val land = ground(mob, aim, verticalSearch = 4) ?: continue
            if (origin.distanceSquared(land) > MAX_TARGET_DISTANCE * MAX_TARGET_DISTANCE) continue
            if (!budget.tryAcquire(mob.uniqueId)) return
            val path = reachablePath(pathfinder, land)
            if (path != null && pathfinder.moveTo(path, speed)) {
                pathFailed = false
                waypoint = point.takeIf { it != direct }
                lastDestination = destination.clone()
                nextCandidate = 0
                nextPlanTick = now + PLAN_INTERVAL_TICKS
            } else {
                pathFailed = true
                nextCandidate = index + 1
                nextPlanTick = now + FAILED_PLAN_TICKS
            }
            return
        }
    }

    fun consumePathRequest(): Boolean {
        val requested = pathRequested
        pathRequested = false
        return requested
    }

    private fun reachablePath(pathfinder: Pathfinder, land: Location): Pathfinder.PathResult? {
        pathRequested = true
        val path = try {
            pathfinder.findPath(land, 0)
        } finally {
            pathRequested = false
        } ?: return null
        val end = path.finalPoint ?: return null
        return path.takeIf { end.distanceSquared(land) <= 2.25 }
    }

    fun replan() {
        lastDestination = null
    }

    fun tickDirect(mob: Mob, jump: Boolean = false) {
        val origin = mob.location
        val destination = directDestination?.takeIf { it.world == mob.world } ?: return
        val direction = forward(origin, destination)
        val speed = minOf(directSpeed, kotlin.math.hypot(destination.x - origin.x, destination.z - origin.z) / 2.0)
        if (direction == null || !moveDirect(mob, origin, direction, speed, jump)) {
            mob.velocity = Vector(0.0, mob.velocity.y, 0.0)
        }
    }

    fun detour(mob: Mob, direction: Vector, speed: Double): Boolean {
        if (type == EnemyType.SNOW_ONI) return false
        val origin = mob.location
        val lateral = Vector(-direction.z, 0.0, direction.x)
        for (side in listOf(1.6, -1.6)) {
            val offset = direction.clone().multiply(2.3).add(lateral.clone().multiply(side))
            val candidate = origin.clone().add(offset)
            if (ground(mob, candidate, 2) == null) continue
            if (moveDirect(mob, origin, offset.normalize(), speed, stopPath = true)) {
                replan()
                return true
            }
        }
        return false
    }

    private fun moveDirect(
        mob: Mob, origin: Location, direction: Vector, speed: Double, jump: Boolean = false, stopPath: Boolean = false
    ): Boolean {
        val lookAhead = direction.clone().multiply(maxOf(1.0, speed * 2.0))
        val halfWidth = mob.width * 0.5
        if (!chunksLoaded(mob.world,
                floor(origin.x + minOf(0.0, lookAhead.x) - halfWidth).toInt() shr 4,
                floor(origin.x + maxOf(0.0, lookAhead.x) + halfWidth).toInt() shr 4,
                floor(origin.z + minOf(0.0, lookAhead.z) - halfWidth).toInt() shr 4,
                floor(origin.z + maxOf(0.0, lookAhead.z) + halfWidth).toInt() shr 4)) return false
        if (stopPath) mob.pathfinder.stopPathfinding()
        val y = if (jump && mob.isOnGround) 0.42 else mob.velocity.y
        mob.velocity = Vector(direction.x * speed, y, direction.z * speed)
        return true
    }

    fun relocate(mob: Mob, anchor: Location, allowed: (Location) -> Boolean): Boolean {
        val land = ground(mob, anchor, 3, airOnly = true) ?: return false
        if (!allowed(land) || !mob.teleport(land, TeleportFlag.EntityState.RETAIN_PASSENGERS)) return false
        stop(mob)
        mob.velocity = Vector()
        mob.fallDistance = 0f
        replan()
        return true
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
                if (mob.teleport(land, TeleportFlag.EntityState.RETAIN_PASSENGERS)) {
                    stop(mob)
                    return true
                }
            }
        }
        return false
    }

    companion object {
        private const val PLAN_INTERVAL_TICKS = 20L
        private const val FAILED_PLAN_TICKS = 40L
        private const val PATH_FOLLOW_RANGE = 16.0
        private const val AIM_DISTANCE = 12.0
        private const val MAX_TARGET_DISTANCE = 14.0

        private fun neighborhoodLoaded(world: World, point: Location): Boolean {
            val x = point.blockX shr 4
            val z = point.blockZ shr 4
            return chunksLoaded(world, x - 1, x + 1, z - 1, z + 1)
        }

        private fun chunksLoaded(world: World, minX: Int, maxX: Int, minZ: Int, maxZ: Int): Boolean {
            for (x in minX..maxX) {
                for (z in minZ..maxZ) {
                    if (!world.isChunkLoaded(x, z)) return false
                }
            }
            return true
        }

        fun forward(from: Location, to: Location): Vector? {
            val vector = to.toVector().subtract(from.toVector()).setY(0.0)
            return vector.takeIf { it.lengthSquared() > 1.0e-6 }?.normalize()
        }

        private fun ground(mob: Mob, aim: Location, verticalSearch: Int, airOnly: Boolean = false): Location? {
            val world = mob.world
            val x = aim.blockX
            val z = aim.blockZ
            val halfWidth = mob.width * 0.5
            if (!chunksLoaded(world,
                    floor(x + 0.5 - halfWidth).toInt() shr 4, floor(x + 0.5 + halfWidth).toInt() shr 4,
                    floor(z + 0.5 - halfWidth).toInt() shr 4, floor(z + 0.5 + halfWidth).toInt() shr 4)) return null
            for (depth in 0..verticalSearch) {
                for (offset in if (depth == 0) listOf(0) else listOf(depth, -depth)) {
                    val y = aim.blockY + offset
                    if (y <= world.minHeight || y + ceil(mob.height).toInt() >= world.maxHeight) continue
                    val ground = world.getBlockAt(x, y - 1, z)
                    val feet = world.getBlockAt(x, y, z)
                    val head = world.getBlockAt(x, y + 1, z)
                    if (!ground.isSolid || ground.isPassable || feet.isLiquid || head.isLiquid ||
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
