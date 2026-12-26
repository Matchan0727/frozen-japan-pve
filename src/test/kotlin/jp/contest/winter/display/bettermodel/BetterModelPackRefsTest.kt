package jp.contest.winter.display.bettermodel

import com.google.gson.JsonParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class BetterModelPackRefsTest {
    @Test
    fun `writes the hashes and item ids merge_rp compares against`(@TempDir dir: File) {
        val zip = dir.resolve("build.zip").apply { writeText("abc") }
        val models = dir.resolve("models").apply { mkdirs() }
        models.resolve("firewood_bundle.bbmodel").writeText("abc")
        val target = dir.resolve("data/${BetterModelPackRefs.FILE_NAME}")

        BetterModelPackRefs.write(
            target,
            GeneratedPack(
                "3.9.0", zip,
                mapOf("firewood_bundle" to setOf("bettermodel:b/z", "bettermodel:a/a"), "other" to emptySet())
            ),
            models
        )

        val json = JsonParser.parseString(target.readText()).asJsonObject
        assertEquals("3.9.0", json["betterModelVersion"].asString)
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", json["packSha1"].asString)
        val bundle = json["models"].asJsonObject["firewood_bundle"].asJsonObject
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", bundle["sourceSha256"].asString
        )
        assertEquals(listOf("bettermodel:a/a", "bettermodel:b/z"), bundle["items"].asJsonArray.map { it.asString })
        assertTrue(json["models"].asJsonObject["other"].asJsonObject["sourceSha256"].isJsonNull)
    }
}
