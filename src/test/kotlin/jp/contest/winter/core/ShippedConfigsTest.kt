package jp.contest.winter.core

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class ShippedConfigsTest {
    @Test
    fun `同梱中の最新版は更新対象に含まれない`() {
        for (path in ShippedConfigs.previous.keys) {
            val text = requireNotNull(javaClass.classLoader.getResourceAsStream(path)).reader(Charsets.UTF_8).readText()
            assertFalse(ShippedConfigs.isUneditedPrevious(path, text), path)
        }
    }

    @Test
    fun `改行の違いは同じ内容とみなし、編集した内容や未知のファイルは対象外にする`() {
        assertEquals(ShippedConfigs.hash("a\nb\n"), ShippedConfigs.hash("a\r\nb\r\n"))
        assertNotEquals(ShippedConfigs.hash("a\nb\n"), ShippedConfigs.hash("a\nc\n"))
        assertFalse(ShippedConfigs.isUneditedPrevious("config/unknown.yml", "a"))
        assertTrue(ShippedConfigs.previous.values.flatten().all { it.matches(Regex("[0-9a-f]{64}")) })
    }
}
