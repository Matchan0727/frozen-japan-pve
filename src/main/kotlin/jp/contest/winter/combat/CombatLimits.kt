package jp.contest.winter.combat

import jp.contest.winter.api.ItemId
import org.bukkit.Bukkit
import org.bukkit.entity.Projectile
import java.util.UUID

internal object LootDelivery {
    fun deliver(
        drops: List<LootDrop>,
        stackSize: (ItemId) -> Int,
        insert: (ItemId, Int) -> Int,
        overflow: (ItemId, Int) -> Unit
    ): Int {
        var received = 0
        val totals = linkedMapOf<ItemId, Int>()
        for (drop in drops) totals.merge(drop.item, drop.amount, Int::plus)
        for ((item, total) in totals) {
            val limit = stackSize(item).coerceAtLeast(1)
            var remainder = 0
            var left = total
            while (left > 0) {
                val count = minOf(left, limit)
                val rest = insert(item, count)
                remainder += rest
                received += count - rest
                left -= count
            }
            while (remainder > 0) {
                val count = minOf(remainder, limit)
                overflow(item, count)
                remainder -= count
            }
        }
        return received
    }
}

internal data class FlightLimit(val start: Int, val ttl: Int, val range: Double) {
    fun expired(now: Int, distanceSquared: Double) = now - start >= ttl || distanceSquared > range * range
}

internal class ProjectileRegistry(
    private val removeDisplay: (UUID) -> Unit,
    private val clock: () -> Int = Bukkit::getCurrentTick
) {
    private class Flight(val entity: Projectile, val limit: FlightLimit) {
        val origin = entity.location
        val position = origin.clone()
    }
    private val flights = mutableMapOf<UUID, Flight>()
    private var tick = -1
    private var created = 0
    val size get() = flights.size
    operator fun contains(id: UUID) = id in flights

    fun reserve(): Boolean {
        val now = clock()
        if (tick != now) {
            tick = now
            created = 0
        }
        if (created >= 24 || size >= 192) return false
        created++
        return true
    }

    fun track(entity: Projectile, ttl: Int, range: Double) {
        entity.isPersistent = false
        flights[entity.uniqueId] = Flight(entity, FlightLimit(clock(), ttl, range))
    }

    fun forget(id: UUID) { flights.remove(id) }

    fun sweep(clear: Boolean = false) {
        val now = clock()
        val iterator = flights.values.iterator()
        while (iterator.hasNext()) {
            val flight = iterator.next()
            val p = flight.entity
            if (!clear && p.isValid && !p.isDead && p.world == flight.origin.world) {
                p.getLocation(flight.position)
                if (!flight.limit.expired(now, flight.position.distanceSquared(flight.origin))) continue
            }
            iterator.remove()
            removeDisplay(p.uniqueId)
            if (p.isValid) p.remove()
        }
    }
}
