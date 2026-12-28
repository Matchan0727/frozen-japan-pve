package jp.contest.winter.combat

import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PlayerCountScalerTest {
    @Test
    fun `参加者1人から10人までのウェーブと雪鬼の召喚を計算する`() {
        val scaler = PlayerCountScaler()
        val counts = listOf(1, 3, 5, 10)
        assertEquals(listOf(8, 12, 12, 12), counts.map(scaler::concurrentLimit))
        assertEquals(listOf(1, 2, 3, 5), counts.map { scaler.summonCount(1, it) })
        assertEquals(8, scaler.concurrentLimit(0))
        assertEquals(3.25, EnemyProfile.BANDIT.defaults.hpMultiplier(scaler.extraPlayers(10)))
    }

    @Test
    fun `敵設定の再読込と同じパーサーで人数倍率を反映する`() {
        val yaml = YamlConfiguration()
        yaml.loadFromString(
            """
            spawning-scaling:
              max-concurrent-base: 6
              max-concurrent-per-extra-player: 3
              max-concurrent-hard-cap: 9
              snow-oni-minion-extra-per-two-players: 2
            """.trimIndent()
        )
        val scaler = EnemySettings.parse(yaml).spawning
        assertEquals(9, scaler.concurrentLimit(3))
        assertEquals(3, scaler.summonCount(1, 3))
    }
}
