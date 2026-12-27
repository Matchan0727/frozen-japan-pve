package jp.contest.winter.combat

import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.util.Vector
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.random.Random

class EnemyOpeningsTest {
    private val step = CombatBalance.AI_TICK_INTERVAL
    private val scaler = PlayerCountScaler()
    private val summon = OniSummonRules()
    private val mouth = MouthOpenRules()

    @Test
    fun `雪鬼はHP40パーセントの後半でも召喚を繰り返し上限では抑える`() {
        val timer = OniSummonTimer()
        var alive = 0
        val times = mutableListOf<Long>()
        for (now in step..2_000L step step) {
            timer.advance(step, 0.40, summon)
            val count = timer.due(alive, 1, summon, scaler)
            if (count == 0) continue
            times += now
            timer.restart(0.40, summon)
            alive = 0 // 召喚した子分は次の周期までに倒される
        }
        // 前半の残り時間が最初の判定で440tickへ縮み、以後は440tickごと
        assertEquals(listOf(450L, 890L, 1_330L, 1_770L), times)

        repeat(200) { timer.advance(step, 0.40, summon) }
        assertEquals(0, timer.due(2, 1, summon, scaler))
        assertEquals(1, timer.due(1, 1, summon, scaler), "上限から1体減ればすぐに補充する")
    }

    @Test
    fun `召喚間隔は前半32秒で後半へ入ると22秒以内に縮む`() {
        val timer = OniSummonTimer()
        timer.advance(step, 0.51, summon)
        assertEquals(630L, timer.remaining)
        timer.advance(step, 0.50, summon)
        assertEquals(440L, timer.remaining)
        timer.restart(1.0, summon)
        assertEquals(640L, timer.remaining)
        timer.retrySoon()
        assertEquals(OniSummonTimer.RETRY_TICKS, timer.remaining)
    }

    @Test
    fun `子分の上限は2人ごとに1体増え6体で止まる`() {
        fun cap(players: Int) = (0..20).first { OniSummonTimer.count(it, players, summon, scaler) == 0 }
        assertEquals(listOf(2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 6, 6), (1..12).map(::cap))
        assertEquals(1, OniSummonTimer.count(3, 6, summon, scaler), "1回の召喚数も残り枠を超えない")
    }

    private fun openings(launcherNearby: Boolean, seconds: Int, random: Random): Int {
        val timer = MouthOpenTimer(mouth.cooldown(false, random), 420L)
        var opened = 0
        for (now in step..seconds * 20L step step) {
            timer.advance(step, launcherNearby)
            if (timer.rollLauncher(launcherNearby, mouth, random::nextDouble)) {
                opened++
                timer.reset(mouth.cooldown(false, random), 420L)
            }
        }
        return opened
    }

    @Test
    fun `ランチャー所持者が近くにいるときだけ待ち時間が明けるたびに口を開く`() {
        repeat(50) { seed ->
            // 待ち時間 10～14秒 ＋ 天井 4秒なので、180秒なら最低10回は開く
            assertTrue(openings(true, 180, Random(seed)) >= 10)
            assertEquals(0, openings(false, 180, Random(seed)))
        }
    }

    @Test
    fun `口開きは待ち時間中は開かず抽選に外れ続けても天井で必ず開く`() {
        val timer = MouthOpenTimer(200L, 420L)
        timer.advance(190L, true)
        assertFalse(timer.rollLauncher(true, mouth) { 0.0 })
        timer.advance(10L, true)
        assertTrue(timer.rollLauncher(true, mouth) { 0.39 })

        timer.reset(0L, 420L)
        var waited = 0L
        while (!timer.rollLauncher(true, mouth) { 0.99 }) {
            timer.advance(step, true)
            waited += step
        }
        assertEquals(mouth.guaranteeTicks, waited)
        timer.reset(200L, 420L)
        assertFalse(timer.rollLauncher(true, mouth) { 0.0 })
    }

    @Test
    fun `抽選は判定間隔ごとに1回だけ行う`() {
        val timer = MouthOpenTimer(0L, 420L)
        var rolls = 0
        repeat(6) {
            timer.rollLauncher(true, mouth) { rolls++; 0.99 }
            timer.advance(step, true)
        }
        assertEquals(3, rolls)
    }

    @Test
    fun `口開き中は怯まず吹き飛ばしと餅詰まりへは移れる`() {
        for (boss in listOf(false, true)) {
            val clock = EnemyActionClock(boss)
            clock.set(EnemyActionState.MOUTH_OPEN)
            assertFalse(clock.impact(0, blownAway = false))
            repeat(40) { assertFalse(clock.beanImpact(it.toLong())) }
            assertEquals(EnemyActionState.MOUTH_OPEN, clock.state)
            clock.stuffMouth()
            assertEquals(EnemyActionState.MOUTH_STUFFED_STUN, clock.state)
            clock.set(EnemyActionState.MOUTH_OPEN)
            assertTrue(clock.impact(50, blownAway = true))
        }
    }

    @Test
    fun `お餅ランチャーの弾は銃口がずれていても照準の先を通る`() {
        val eye = Vector(0.0, 1.62, 0.0)
        val forward = Vector(0.0, 0.0, 1.0)
        val muzzle = Vector(-0.28, 1.46, 0.95)
        for (distance in listOf(2.5, 4.0, 10.0)) {
            val velocity = CombatLogic.aimedVelocity(muzzle, eye, forward, distance, 2.0)
            assertEquals(2.0, velocity.length(), 1e-9)
            val hit = muzzle.clone().add(velocity.clone().multiply((distance - muzzle.z) / velocity.z))
            assertEquals(0.0, hit.distance(Vector(0.0, 1.62, distance)), 1e-9)
        }
        assertTrue(CombatLogic.aimedVelocity(muzzle, eye, forward, 0.5, 2.0).z > 1.9)
    }

    @Test
    fun `同梱設定は既定値と一致し旧設定ファイルでも新しい間隔を使う`() {
        val shipped = CombatTuning.fromYaml(YamlConfiguration.loadConfiguration(File("src/main/resources/config/combat.yml")))
        assertEquals(mouth, shipped.mouthOpen)
        assertEquals(summon, shipped.snowOniSummon)
        val legacy = YamlConfiguration().apply {
            set("snow-oni.summon-cooldown-ticks", 150)
            set("bandit.mouth-open-duration-ticks", 30)
        }
        assertEquals(summon, CombatTuning.fromYaml(legacy).snowOniSummon)
        assertEquals(mouth, CombatTuning.fromYaml(legacy).mouthOpen)
        assertEquals(50L..70L, mouth.durationTicks)
        assertEquals(14.0, mouth.launcherRange)
    }
}
