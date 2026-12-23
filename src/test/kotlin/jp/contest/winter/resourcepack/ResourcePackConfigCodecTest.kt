package jp.contest.winter.resourcepack

import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.StringReader
import java.util.UUID

class ResourcePackConfigCodecTest {

    @Test
    fun `parses multiple packs and flags correctly`() {
        val yamlText = """
            enabled: true
            send-on-join: true
            join-delay-ticks: 15
            replace-existing: false
            required: true
            prompt: "<gold>Test</gold>"
            hash-timeout-seconds: 20
            packs:
              - id: "ui-pack"
                enabled: true
                url: "https://example.com/ui.zip"
                sha1: "ABCDEF0123456789ABCDEF0123456789ABCDEF01"
              - id: "model-pack"
                enabled: false
                url: "https://example.com/models.zip"
                sha1-url: "https://example.com/models.zip.sha1"
                uuid: "123e4567-e89b-12d3-a456-426614174000"
        """.trimIndent()

        val yaml = YamlConfiguration.loadConfiguration(StringReader(yamlText))
        val settings = ResourcePackConfigCodec.parse(yaml)

        assertTrue(settings.enabled)
        assertTrue(settings.sendOnJoin)
        assertEquals(15L, settings.joinDelayTicks)
        assertFalse(settings.replaceExisting)
        assertTrue(settings.required)
        assertEquals(20L, settings.hashTimeoutSeconds)
        assertEquals(2, settings.packs.size)

        assertEquals("ui-pack", settings.packs[0].id)
        assertTrue(settings.packs[0].enabled)
        assertEquals("https://example.com/ui.zip", settings.packs[0].url)

        assertEquals("model-pack", settings.packs[1].id)
        assertFalse(settings.packs[1].enabled)
        assertEquals("https://example.com/models.zip.sha1", settings.packs[1].sha1Url)
        assertEquals("123e4567-e89b-12d3-a456-426614174000", settings.packs[1].uuid)
    }

    @Test
    fun `normalizeSha1 handles plain hex, uppercase, sidecar format, and rejects invalid`() {
        val validUpper = "ABCDEF0123456789ABCDEF0123456789ABCDEF01"
        val validLower = validUpper.lowercase()

        assertEquals(validLower, ResourcePackConfigCodec.normalizeSha1(validUpper))
        assertEquals(validLower, ResourcePackConfigCodec.normalizeSha1("  $validUpper  \n"))
        assertEquals(validLower, ResourcePackConfigCodec.normalizeSha1("$validUpper  frozen-japan-pve-rp.zip\n"))
        assertNull(ResourcePackConfigCodec.normalizeSha1(""))
        assertNull(ResourcePackConfigCodec.normalizeSha1("not-a-hash"))
        assertNull(ResourcePackConfigCodec.normalizeSha1("abcdef0123456789"))
        assertNull(ResourcePackConfigCodec.normalizeSha1("${validUpper}0"))
    }

    @Test
    fun `resolveUuid uses explicit uuid or deterministic fallback`() {
        val explicit = "123e4567-e89b-12d3-a456-426614174000"
        assertEquals(UUID.fromString(explicit), ResourcePackConfigCodec.resolveUuid("ui", explicit))

        val autoA1 = ResourcePackConfigCodec.resolveUuid("ui", "")
        val autoA2 = ResourcePackConfigCodec.resolveUuid("ui", "   ")
        val autoB = ResourcePackConfigCodec.resolveUuid("models", "")
        assertEquals(autoA1, autoA2)
        assertNotEquals(autoA1, autoB)
    }

    @Test
    fun `validateUri allows http and https only`() {
        assertNotNull(ResourcePackConfigCodec.validateUri("https://example.com/pack.zip"))
        assertNotNull(ResourcePackConfigCodec.validateUri("http://192.168.11.25:8080/pack.zip"))
        assertNull(ResourcePackConfigCodec.validateUri("ftp://example.com/pack.zip"))
        assertNull(ResourcePackConfigCodec.validateUri("file:///tmp/pack.zip"))
        assertNull(ResourcePackConfigCodec.validateUri("https://"))
        assertNull(ResourcePackConfigCodec.validateUri("not a url"))
    }

    @Test
    fun `computeSha1Hex matches known vector`() {
        val hash = ResourcePackConfigCodec.computeSha1Hex(ByteArrayInputStream("hello".toByteArray(Charsets.UTF_8)))
        assertEquals("aaf4c61ddcc5e8a2dabede0f3b482cd9aea9434d", hash)
    }

    @Test
    fun `buildRemoveIds returns only removed pack uuids`() {
        val idA = UUID.randomUUID()
        val idB = UUID.randomUUID()
        val idC = UUID.randomUUID()

        assertEquals(listOf(idB), ResourcePackConfigCodec.buildRemoveIds(listOf(idA, idB), listOf(idA, idC)))
        assertEquals(emptyList<UUID>(), ResourcePackConfigCodec.buildRemoveIds(listOf(idA), listOf(idA, idC)))
    }
}
