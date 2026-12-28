package jp.contest.winter.core

import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.Particle
import org.bukkit.World
import org.bukkit.entity.Player
import java.util.UUID

internal fun duePlayer(id: UUID, tick: Long, interval: Int) =
    Math.floorMod(id.hashCode(), interval).toLong() == tick % interval

/** メインスレッド限定。座標は読み取り専用。 */
internal object TickPlayers {
    private var frame = -1
    private val byWorld = mutableMapOf<World, List<Player>>()
    private val positions = mutableMapOf<Player, Location>()
    private fun refresh() {
        val tick = Bukkit.getCurrentTick()
        if (frame == tick) return
        frame = tick
        byWorld.clear()
        positions.clear()
    }
    fun inWorld(world: World): List<Player> {
        refresh()
        return byWorld.getOrPut(world) { world.players }
    }
    fun at(player: Player): Location {
        refresh()
        val last = positions[player]
        if (last != null && last.world == player.world) return last
        return player.location.also { positions[player] = it }
    }
}

internal fun World.nearParticle(particle: Particle, location: Location, count: Int,
    offsetX: Double = 0.0, offsetY: Double = 0.0, offsetZ: Double = 0.0,
    extra: Double = 1.0, data: Any? = null) {
    for (player in TickPlayers.inWorld(this)) {
        val point = TickPlayers.at(player)
        if (point.world == this && point.world == location.world && point.distanceSquared(location) <= 1024.0) {
            player.spawnParticle(particle, location, count, offsetX, offsetY, offsetZ, extra, data)
        }
    }
}

internal fun World.nearParticle(particle: Particle, x: Double, y: Double, z: Double, count: Int,
    dx: Double, dy: Double, dz: Double, speed: Double) =
    nearParticle(particle, Location(this, x, y, z), count, dx, dy, dz, speed)
