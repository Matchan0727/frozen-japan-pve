package jp.contest.winter.display.bettermodel

import jp.contest.winter.api.EnemyType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.charset.StandardCharsets

class ModelConfigAndInventoryTest {

    private fun loadProjectModelConfig(): ModelConfig {
        val file = File("src/main/resources/config/models.yml")
        assertTrue(file.exists(), "models.yml must exist at ${file.absolutePath}")
        return file.reader(StandardCharsets.UTF_8).use { ModelConfigLoader.loadFromReader(it) }
    }

    private fun extractJsonArrayStrings(json: String, arrayKey: String): Set<String> {
        val names = mutableSetOf<String>()
        val keyRegex = Regex(""""$arrayKey"\s*:\s*\[""")
        val keyMatch = keyRegex.find(json) ?: return names
        var idx = keyMatch.range.last
        var depth = 0
        val sb = StringBuilder()
        while (idx < json.length) {
            val ch = json[idx]
            if (ch == '[') depth++
            if (ch == ']') {
                depth--
                if (depth == 0) {
                    sb.append(ch)
                    break
                }
            }
            sb.append(ch)
            idx++
        }
        val nameRegex = Regex(""""name"\s*:\s*"([^"]+)"""")
        nameRegex.findAll(sb.toString()).forEach { names.add(it.groupValues[1]) }
        return names
    }

    @Test
    fun `models yml registers all 8 enemy models and 12 prop models`() {
        val cfg = loadProjectModelConfig()
        assertEquals(
            setOf(
                "winter_bandit",
                "winter_bandit_firewood",
                "winter_bandit_food",
                "winter_bandit_sled",
                "bandit_sled",
                "winter_bear",
                "yukioni",
                "oni_minion"
            ),
            cfg.enemies.keys
        )
        assertEquals(
            setOf(
                "giant_snowball",
                "yakimochi",
                "mochi_in_mouth",
                "mochi_foot_splat",
                "mochi_stretched",
                "zunda_splat",
                "firewood_bundle",
                "furoshiki_food",
                "loot_sack",
                "rice_bale",
                "bandit_mallet",
                "rescue_dog"
            ),
            cfg.props.keys
        )
    }

    @Test
    fun `enemy and prop bindings resolve to valid definitions or intentional fallback`() {
        val cfg = loadProjectModelConfig()
        assertNotNull(cfg.resolveEnemyBinding(EnemyType.BANDIT))
        val yukioni = cfg.resolveEnemyBinding(EnemyType.SNOW_ONI)
        assertEquals("yukioni", yukioni?.modelId)
        assertEquals(1.5, yukioni?.scale)
        assertEquals(5.1, yukioni?.entityScaleOverride)
        assertEquals(2.75, yukioni?.mouthHitRadius)
        val minion = cfg.resolveEnemyBinding(EnemyType.ONI_MINION)
        assertEquals("oni_minion", minion?.modelId)
        assertEquals(0.85, minion?.scale)

        assertEquals("giant_snowball", cfg.resolveBoundProp("oni_snow_boulder")?.modelId)
        assertEquals("yakimochi", cfg.resolveBoundProp("mochi_projectile_roasted")?.modelId)
        assertEquals("mochi_in_mouth", cfg.resolveBoundProp("mochi_projectile_fresh")?.modelId)
        assertEquals("mochi_foot_splat", cfg.resolveBoundProp("mochi_tether_splat")?.modelId)
        assertEquals("zunda_splat", cfg.resolveBoundProp("zunda_splat")?.modelId)
        assertEquals("firewood_bundle", cfg.resolveBoundProp("repair_depot")?.modelId)

        listOf("winter_bandit", "winter_bandit_firewood", "winter_bandit_food", "yukioni", "oni_minion").forEach { enemyKey ->
            assertEquals("zunda_stuck", cfg.enemies[enemyKey]?.animation("zunda_stuck"))
        }
    }

    @Test
    fun `all configured animations and mouth bones exist in real bbmodel files`() {
        val cfg = loadProjectModelConfig()

        for ((key, def) in cfg.enemies) {
            val bbFile = File("assets/bettermodel/enemies/${def.modelId}.bbmodel")
            assertTrue(bbFile.exists(), "Missing enemy bbmodel for '$key': ${bbFile.path}")
            val json = bbFile.readText(StandardCharsets.UTF_8)
            val realAnims = extractJsonArrayStrings(json, "animations")
            val realBones = extractJsonArrayStrings(json, "groups")

            def.mouthBone?.let { bone ->
                assertTrue(bone in realBones, "Enemy '$key' mouth-bone '$bone' not found in ${bbFile.name}")
            }
            def.mouthForwardBone?.let { bone ->
                assertTrue(bone in realBones, "Enemy '$key' mouth-forward-bone '$bone' not found in ${bbFile.name}")
            }
            for ((stateKey, animName) in def.animations) {
                assertTrue(
                    animName in realAnims,
                    "Enemy '$key' state '$stateKey' references missing animation '$animName' in ${bbFile.name}"
                )
            }
        }

        for ((key, def) in cfg.props) {
            val bbFile = File("assets/bettermodel/props/${def.modelId}.bbmodel")
            assertTrue(bbFile.exists(), "Missing prop bbmodel for '$key': ${bbFile.path}")
            val json = bbFile.readText(StandardCharsets.UTF_8)
            val realAnims = extractJsonArrayStrings(json, "animations")

            for ((stateKey, animName) in def.animations) {
                assertTrue(
                    animName in realAnims,
                    "Prop '$key' state '$stateKey' references missing animation '$animName' in ${bbFile.name}"
                )
            }
        }
    }
}
