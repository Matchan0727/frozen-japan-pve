package jp.contest.winter.combat

import jp.contest.winter.api.ItemId
import jp.contest.winter.api.SeasonStage
import jp.contest.winter.core.RestoredVitals
import jp.contest.winter.skill.StarterSupplies
import jp.contest.winter.temp.completeRescue
import jp.contest.winter.world.HearthUpgradeConfig
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.Material
import org.bukkit.util.Vector
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.util.UUID

class WaveDirectorTest {
    @Test
    fun `救助完了への再入と次の周期で通知や演出を重複させない`() {
        val id = UUID.randomUUID()
        val downed = mutableMapOf(id to Unit)
        var notifications = 0
        fun rescue(): Boolean = downed.completeRescue(id) {
            assertFalse(id in downed)
            notifications++
            assertFalse(rescue())
        }
        assertTrue(rescue())
        assertFalse(rescue())
        assertEquals(1, notifications)
        downed[id] = Unit
        assertTrue(rescue())
        assertEquals(2, notifications)
    }

    @Test
    fun `召喚された最後の子分が倒れるまで次波は始まらない`() {
        val wave = WaveDirector()
        val boss = UUID.randomUUID()
        val child = UUID.randomUUID()
        wave.reset(25)
        assertFalse(wave.ready(499))
        wave.start(500, listOf(boss))
        wave.summon(boss, child, 501)
        wave.summon(UUID.randomUUID(), UUID.randomUUID(), 502)
        assertEquals(2, wave.remaining)
        assertFalse(wave.reconcile(10000, 25) { it == child })
        assertEquals(WavePhase.WAVE_ACTIVE, wave.phase)
        assertFalse(wave.ready(10000))
        assertTrue(wave.reconcile(10010, 25) { false })
        assertFalse(wave.reconcile(10020, 25) { false })
        assertEquals(WavePhase.INTERMISSION, wave.phase)
        assertFalse(wave.ready(10509))
        assertTrue(wave.ready(10510))
        wave.start(10510, listOf(boss))
        assertEquals(2, wave.number)
    }

    @Test
    fun `一人から六人までの波と上限`() {
        val counts = 1..6
        val scaler = PlayerCountScaler()
        val rules = WaveRules.defaults
        fun ranges(stage: SeasonStage) = counts.map { rules.getValue(stage).sizes(it) }
        assertEquals(listOf(2..4,3..5,4..6,5..7,6..8,7..9), ranges(SeasonStage.SHIWASU))
        assertEquals(listOf(4..6,6..8,7..9,8..10,9..11,11..13), ranges(SeasonStage.SHOGATSU))
        assertEquals(listOf(5..7,7..9,8..10,10..12,11..13,13..15), ranges(SeasonStage.SETSUBUN))
        assertEquals(listOf(2,2,3,3,4,4), counts.map { scaler.summonCount(2, it) })
        assertEquals(listOf(8,10,12,14,16,18), counts.map(scaler::concurrentLimit))
        assertEquals(listOf(45,30,25), rules.values.map { it.grace })
        assertEquals(listOf(30,25,25), rules.values.map { it.rest })
    }

    @Test
    fun `無傷時間と移動進捗で発光と再配置を判定する`() {
        val wave = WaveDirector()
        val ids = List(4) { UUID.randomUUID() }
        val id = ids.first()
        wave.start(0, ids)
        wave.hit(id, 200)
        assertFalse(wave.highlight(1099))
        assertTrue(wave.highlight(1100))
        wave.hit(id, 1100)
        wave.reconcile(1100, 30) { it != ids.last() }
        assertTrue(wave.highlight(1100))
        assertFalse(wave.stuck(id, 1100, 40.0))
        assertFalse(wave.stuck(id, 1500, 35.0))
        assertFalse(wave.stuck(id, 3299, 36.0))
        assertTrue(wave.stuck(id, 3300, 35.0))
        wave.relocated(id, 3300)
        assertFalse(wave.stuck(id, 3301, 20.0))
    }

    @Test
    fun `節切替で残敵とゾーンを消し参加者ごとの最大体力と満腹を復元`() {
        val wave = WaveDirector()
        val zones = ZundaZoneTracker(6)
        zones.addZone("world", 0.0, 64.0, 0.0, durationTicks = 140L)
        wave.start(0, List(4) { UUID.randomUUID() })
        wave.reset(30)
        zones.clear()
        assertEquals(WavePhase.INITIAL_GRACE, wave.phase)
        assertEquals(0, wave.remaining)
        assertEquals(0, wave.number)
        assertTrue(zones.isEmpty())
        for (hp in listOf(20.0, 34.0)) {
            val vitals = RestoredVitals(hp)
            assertEquals(hp, vitals.health)
            assertEquals(20, vitals.food)
            assertEquals(10f, vitals.saturation)
            assertEquals(0f, vitals.exhaustion)
        }
    }

    @Test
    fun `初期装備には焼き鮭と焼き餅があり通常盾は配らない`() {
        assertNull(StarterSupplies.vanilla[Material.SHIELD])
        assertEquals(6, StarterSupplies.vanilla[Material.COOKED_SALMON])
        assertEquals(2, StarterSupplies.custom[ItemId.ROASTED_MOCHI])
    }

    @Test
    fun `雪鬼にも通常敵にも豆と餅と衝撃波の順に強くなる`() {
        val dir = Vector(1.0, 0.0, 0.0)
        for (boss in listOf(false, true)) {
            val bean = ProjectileImpulse.BEAN.velocity(dir, boss)
            val mochi = ProjectileImpulse.MOCHI.velocity(dir, boss)
            val shock = MochiShockwave.ROASTED.velocity(dir)
            assertEquals(if (boss) 0.06 else 0.20, bean.x, 1e-6)
            assertEquals(if (boss) 0.015 else 0.05, bean.y, 1e-6)
            assertEquals(if (boss) 0.51 else 0.85, mochi.x, 1e-6)
            assertEquals(if (boss) 0.18 else 0.30, mochi.y, 1e-6)
            assertTrue(bean.x < mochi.x && mochi.x < shock.x)
            assertTrue(bean.y < mochi.y && mochi.y < shock.y)
        }
    }

    @Test
    fun `旧配布値だけを読み替え個別調整は残す`() {
        val yaml = YamlConfiguration()
        yaml.loadFromString("""
            spawning-scaling: {max-concurrent-base: 10, max-concurrent-hard-cap: 22}
            snow_oni: {max-hp: 600, player-count-hp-step: 0.17, attack-damage: 13, hearth-damage: 20}
            winter_bandit: {max-hp: 42}
        """.trimIndent())
        val loaded = EnemySettings.parse(yaml)
        assertEquals(300.0, loaded[EnemyProfile.SNOW_ONI].maxHp)
        assertEquals(42.0, loaded[EnemyProfile.BANDIT].maxHp)
        assertEquals(8, loaded.spawning.concurrentLimit(1))
        assertEquals(18, loaded.spawning.concurrentLimit(8))
        val hearth = YamlConfiguration()
        hearth.loadFromString("""
            levels:
              "1": {max-hp: 1000}
              "2": {max-hp: 1350, cost: {firewood: 8, scrap: 4}}
              "3": {max-hp: 1750, cost: {firewood: 12, scrap: 10, drop_resource: 4, warm_food: 2}}
              "4": {max-hp: 2250, cost: {firewood: 16, scrap: 14, drop_resource: 8, roasted_mochi_or_food: 3}}
        """.trimIndent())
        val migrated = HearthUpgradeConfig.parse(hearth)
        assertEquals(800.0, migrated.levelSpec(1).maxHp)
        assertEquals(HearthUpgradeConfig.DEFAULT_LEVELS.getValue(4).cost, migrated.levelSpec(4).cost)
        hearth.set("levels.1.max-hp", 999)
        assertEquals(999.0, HearthUpgradeConfig.parse(hearth).levelSpec(1).maxHp)
    }
}
