package jp.contest.winter.resourcepack

import com.sun.net.httpserver.HttpServer
import net.kyori.adventure.resource.ResourcePackRequest
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.scheduler.BukkitScheduler
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.*
import org.mockito.Mockito.`when` as whenever
import java.net.InetSocketAddress
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.logging.Logger

class ResourcePackJoinTest {
    @TempDir lateinit var dir: Path

    @Test fun `参加前に配布元の更新を反映し失敗時は旧値を維持して手動再読込を優先する`() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val hash = AtomicReference("a".repeat(40))
        val calls = AtomicInteger()
        server.createContext("/pack.sha1") { exchange ->
            calls.incrementAndGet()
            val bytes = hash.get().toByteArray()
            exchange.sendResponseHeaders(if (bytes.isEmpty()) 503 else 200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        val url = "http://127.0.0.1:${server.address.port}/pack"
        dir.resolve(ResourcePackService.CONFIG_RESOURCE_PATH).toFile().apply {
            parentFile.mkdirs()
            writeText("""
                join-delay-ticks: 0
                packs:
                  - id: main
                    enabled: true
                    url: "$url"
                    sha1-url: "$url.sha1"
            """.trimIndent())
        }
        val plugin = mock(JavaPlugin::class.java)
        whenever(plugin.isEnabled).thenReturn(true)
        whenever(plugin.dataFolder).thenReturn(dir.toFile())
        whenever(plugin.logger).thenReturn(Logger.getAnonymousLogger())
        val main = LinkedBlockingQueue<Runnable>()
        val delayed = LinkedBlockingQueue<Runnable>()
        val task = mock(org.bukkit.scheduler.BukkitTask::class.java)
        val scheduler = mock(BukkitScheduler::class.java) { call ->
            if (call.method.name == "runTask") main.add(call.getArgument(1))
            if (call.method.name == "runTaskLater") delayed.add(call.getArgument(1))
            task
        }
        fun next() = requireNotNull(main.poll(5, TimeUnit.SECONDS)).run()
        val sent = mutableListOf<String>()
        val id = UUID.randomUUID()
        val player = mock(Player::class.java) { call ->
            if (call.method.name == "sendResourcePacks") {
                val request = call.getArgument<ResourcePackRequest>(0)
                sent += request.packs().single().hash()
            }
            RETURNS_DEFAULTS.answer(call)
        }
        whenever(player.uniqueId).thenReturn(id)
        whenever(player.isOnline).thenReturn(true)
        val event = mock(PlayerJoinEvent::class.java)
        whenever(event.player).thenReturn(player)
        val service = ResourcePackService(plugin)
        try {
            mockStatic(Bukkit::class.java).use { bukkit ->
                bukkit.`when`<BukkitScheduler> { Bukkit.getScheduler() }.thenReturn(scheduler)
                bukkit.`when`<Player> { Bukkit.getPlayer(id) }.thenReturn(player)
                bukkit.`when`<Collection<Player>> { Bukkit.getOnlinePlayers() }.thenReturn(listOf(player))
                service.onEnable()
                service.onPlayerJoin(event)
                delayed.remove().run()
                assertTrue(sent.isEmpty())
                next()
                assertEquals(listOf("a".repeat(40)), sent)
                sent.clear()
                hash.set("")
                service.onPlayerJoin(event)
                next()
                assertEquals(listOf("a".repeat(40)), sent)
                assertTrue(service.getStatusSnapshot().lastErrors.isNotEmpty())
                hash.set("b".repeat(40))
                service.onPlayerJoin(event)
                next()
                assertEquals("b".repeat(40), sent.last())
                service.onPlayerJoin(event)
                assertEquals(3, calls.get())
                assertEquals(3, sent.size)
                val reload = service.reloadAsync(false)
                next()
                assertTrue(reload.isDone)
                service.onPlayerJoin(event)
                val stale = requireNotNull(main.poll(5, TimeUnit.SECONDS))
                hash.set("c".repeat(40))
                val manual = service.reloadAsync(true)
                stale.run()
                assertEquals(3, sent.size)
                next()
                assertEquals(1, manual.join().pushedPlayerCount)
                assertEquals(4, sent.size)
                assertEquals("c".repeat(40), sent.last())

                val file = dir.resolve(ResourcePackService.CONFIG_RESOURCE_PATH).toFile()
                val fixed = "d".repeat(40)
                file.writeText(file.readText().replace("sha1-url: \"$url.sha1\"", "sha1: \"$fixed\""))
                val before = calls.get()
                service.reloadAsync(false)
                next()
                service.onPlayerJoin(event)
                assertEquals(fixed, sent.last())
                assertEquals(before, calls.get())

                file.writeText(file.readText() + "\nsend-on-join: false\n")
                service.reloadAsync(false)
                next()
                service.onPlayerJoin(event)
                assertEquals(5, sent.size)
            }
        } finally {
            service.onDisable()
            server.stop(0)
        }
    }
}
