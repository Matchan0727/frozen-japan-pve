package jp.contest.winter.resourcepack

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.UUID

class PackJoinQueueTest {
    @Test fun `同時参加は確認を共有し成功時だけ二秒間再利用する`() {
        val queue = PackJoinQueue()
        val players = List(8) { UUID.randomUUID() }
        for ((i, id) in players.withIndex()) {
            assertTrue(queue.ready(id, queue.register(id)))
            assertEquals(if (i == 0) PackJoinQueue.Check.START else PackJoinQueue.Check.WAIT, queue.check(i.toLong()))
        }
        queue.finish(true)
        assertEquals(players, queue.drain())
        assertTrue(queue.drain().isEmpty())
        assertEquals(PackJoinQueue.Check.REUSE, queue.check(1_999_999_999))
        assertEquals(PackJoinQueue.Check.START, queue.check(2_000_000_000))
        queue.finish(false)
        assertEquals(PackJoinQueue.Check.START, queue.check(2_000_000_001))
    }

    @Test fun `退出と再接続と無効化で古い送信予約が残らない`() {
        val queue = PackJoinQueue()
        val id = UUID.randomUUID()
        val first = queue.register(id)
        queue.remove(id)
        val second = queue.register(id)
        assertFalse(queue.ready(id, first))
        assertTrue(queue.ready(id, second))
        queue.remove(id)
        assertTrue(queue.drain().isEmpty())
        val third = queue.register(id)
        val generation = queue.generation
        queue.reset()
        assertNotEquals(generation, queue.generation)
        assertFalse(queue.ready(id, third))
    }
}
