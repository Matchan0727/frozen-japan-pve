package jp.contest.winter.combat

import jp.contest.winter.api.EnemyType
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.PlayerScalingConfig
import jp.contest.winter.api.RecipeEntry
import jp.contest.winter.api.SeasonStage
import jp.contest.winter.api.SkillId
import jp.contest.winter.api.SkillProgress
import jp.contest.winter.api.SkillService
import jp.contest.winter.api.WeaponHandler
import jp.contest.winter.api.WeaponHudState
import jp.contest.winter.display.MochiStretchMath
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.math.sqrt

class CombatAndMochiLogicTest {

    private val defaultScaling = PlayerScalingConfig(
        minPlayers = 1,
        maxPlayers = 5,
        hearthHpPerExtraPlayer = 0.20,
        enemyHpPerExtraPlayer = 0.25,
        enemyCountPerExtraPlayer = 0.35,
        repairCostPerExtraPlayer = 0.15,
        sleepRatioRequired = 1.0
    )

    private class FakeSkillService : SkillService {
        override fun getSkillLevel(playerId: UUID, skillId: SkillId): Int = 1
        override fun getSkillProgress(playerId: UUID, skillId: SkillId): SkillProgress = SkillProgress(skillId, 1, 0, 100)
        override fun addSkillExp(player: Player, skillId: SkillId, amount: Int): SkillProgress = SkillProgress(skillId, 1, amount, 100)
        override fun createItem(itemId: ItemId, amount: Int, qualityTier: Int): ItemStack =
            throw UnsupportedOperationException("Not needed in unit test")
        override fun identifyItem(itemStack: ItemStack?): ItemId? = null
        override fun getRecipes(skillId: SkillId?): List<RecipeEntry> = emptyList()
        override fun resetAllSkills() = Unit
    }

    private class FakeWeaponHandler(override val weaponItemId: ItemId) : WeaponHandler {
        override fun onPrimaryUse(player: Player, itemStack: ItemStack): Boolean = true
        override fun onSecondaryUse(player: Player, itemStack: ItemStack): Boolean = false
        override fun getHudState(player: Player, itemStack: ItemStack): WeaponHudState =
            WeaponHudState(weaponItemId, 0, 0L, 700L)
        override fun resetState(playerId: UUID) = Unit
    }

    @Test
    fun `weapon registry registers retrieves lists and unregisters handlers`() {
        val registry = DefaultWeaponRegistry(FakeSkillService())
        val launcher = FakeWeaponHandler(ItemId.MOCHI_LAUNCHER)

        assertNull(registry.getHandler(ItemId.MOCHI_LAUNCHER))
        assertTrue(registry.getAll().isEmpty())

        registry.register(launcher)
        assertEquals(launcher, registry.getHandler(ItemId.MOCHI_LAUNCHER))
        assertEquals(1, registry.getAll().size)

        registry.unregister(ItemId.MOCHI_LAUNCHER)
        assertNull(registry.getHandler(ItemId.MOCHI_LAUNCHER))
        assertTrue(registry.getAll().isEmpty())
    }

    @Test
    fun `mochi launcher ammo consumption and cooldown checks work correctly`() {
        assertEquals(AmmoCheckResult.FIRE_CONSUME_ONE, CombatLogic.decideAmmoCheck(isCreative = false, inventoryAmmoCount = 5))
        assertEquals(AmmoCheckResult.OUT_OF_AMMO, CombatLogic.decideAmmoCheck(isCreative = false, inventoryAmmoCount = 0))
        assertEquals(AmmoCheckResult.FIRE_NO_CONSUME, CombatLogic.decideAmmoCheck(isCreative = true, inventoryAmmoCount = 0))

        assertTrue(CombatLogic.canFireWeapon(nowMillis = 1_000L, lastFiredMillis = null))
        assertFalse(CombatLogic.canFireWeapon(nowMillis = 1_200L, lastFiredMillis = 1_000L, cooldownMillis = 700L))
        assertEquals(500L, CombatLogic.computeCooldownRemainingMillis(nowMillis = 1_200L, lastFiredMillis = 1_000L, cooldownMillis = 700L))
        assertTrue(CombatLogic.canFireWeapon(nowMillis = 1_700L, lastFiredMillis = 1_000L, cooldownMillis = 700L))
        assertEquals(0L, CombatLogic.computeCooldownRemainingMillis(nowMillis = 2_000L, lastFiredMillis = 1_000L, cooldownMillis = 700L))
    }

    @Test
    fun `stretching mochi math guards zero vector NaN and infinity safely`() {
        val zero = MochiStretchMath.computeStretchTransform(0.0, 0.0, 0.0)
        assertFiniteTransform(zero)
        assertEquals(MochiStretchMath.MIN_LENGTH, zero.scale.z, 1.0e-5f)

        val tiny = MochiStretchMath.computeStretchTransform(1.0e-7, 0.0, 0.0)
        assertFiniteTransform(tiny)
        assertEquals(MochiStretchMath.MIN_LENGTH, tiny.scale.z, 1.0e-5f)

        val nan = MochiStretchMath.computeStretchTransform(Double.NaN, 1.0, 2.0)
        assertFiniteTransform(nan)

        val inf = MochiStretchMath.computeStretchTransform(Double.POSITIVE_INFINITY, 0.0, 0.0)
        assertFiniteTransform(inf)

        assertNull(MochiStretchMath.computeRubberPullVelocity(Double.NaN, 0.0, 0.0, 0.0, 0.0, 0.0, isBoss = false))
    }

    @Test
    fun `stretching mochi math aligns opposite minus Z vector and thins with length`() {
        val opp = MochiStretchMath.computeStretchTransform(0.0, 0.0, -4.0)
        assertFiniteTransform(opp)
        val rotatedForward = opp.leftRotation.transform(Vector3f(0f, 0f, 1f))
        assertEquals(0f, rotatedForward.x, 1.0e-3f)
        assertEquals(0f, rotatedForward.y, 1.0e-3f)
        assertEquals(-1f, rotatedForward.z, 1.0e-3f)

        val shortBeam = MochiStretchMath.computeStretchTransform(1.0, 0.0, 0.0)
        val longBeam = MochiStretchMath.computeStretchTransform(6.0, 0.0, 0.0)
        assertTrue(longBeam.scale.z > shortBeam.scale.z)
        assertTrue(longBeam.scale.x < shortBeam.scale.x)
        assertTrue(longBeam.scale.y < shortBeam.scale.y)
    }

    @Test
    fun `rubber pull pulls back outside free radius and is gentler on boss`() {
        assertNull(MochiStretchMath.computeRubberPullVelocity(1.5, 0.0, 0.0, 0.0, 0.0, 0.0, isBoss = false))

        val normalPull = MochiStretchMath.computeRubberPullVelocity(4.0, 0.0, 0.0, 0.1, 0.0, 0.0, isBoss = false)
        val bossPull = MochiStretchMath.computeRubberPullVelocity(4.0, 0.0, 0.0, 0.1, 0.0, 0.0, isBoss = true)
        assertNotNull(normalPull)
        assertNotNull(bossPull)
        // ターゲットが +X にいるので引き戻しは -X 向き
        assertTrue(normalPull!!.x < 0f)
        assertTrue(bossPull!!.x < 0f)
        // ボスのほうが引き戻し強度が軽い
        assertTrue(kotlin.math.abs(bossPull.x) < kotlin.math.abs(normalPull.x))
    }

    @Test
    fun `enemy hp and wave spawn plan scale by player count and stage`() {
        val soloOniHp = CombatLogic.computeScaledEnemyMaxHp(EnemyType.SNOW_ONI, 1, defaultScaling)
        val fiveOniHp = CombatLogic.computeScaledEnemyMaxHp(EnemyType.SNOW_ONI, 5, defaultScaling)
        assertEquals(180.0, soloOniHp, 1.0e-6)
        assertEquals(360.0, fiveOniHp, 1.0e-6)

        val stage1Solo = CombatLogic.computeStageSpawnPlan(SeasonStage.SHIWASU, 1, 10, 90, defaultScaling)
        val stage1Party = CombatLogic.computeStageSpawnPlan(SeasonStage.SHIWASU, 5, 10, 90, defaultScaling)
        assertEquals(0, stage1Solo.maxConcurrentMinions)
        assertTrue(stage1Party.maxConcurrentBandits > stage1Solo.maxConcurrentBandits)

        val stage2Grace = CombatLogic.computeStageSpawnPlan(SeasonStage.SHOGATSU, 2, 30, 90, defaultScaling)
        val stage2Raid = CombatLogic.computeStageSpawnPlan(SeasonStage.SHOGATSU, 2, 120, 90, defaultScaling)
        assertEquals(0, stage2Grace.escalationTier)
        assertEquals(1, stage2Raid.escalationTier)
        assertTrue(stage2Raid.waveBanditCount > stage2Grace.waveBanditCount)

        val stage3Early = CombatLogic.computeStageSpawnPlan(SeasonStage.SETSUBUN, 3, 0, 90, defaultScaling)
        val stage3Late = CombatLogic.computeStageSpawnPlan(SeasonStage.SETSUBUN, 3, 180, 90, defaultScaling)
        assertTrue(stage3Late.escalationTier > stage3Early.escalationTier)
        assertTrue(stage3Late.maxConcurrentBandits > stage3Early.maxConcurrentBandits)
        assertTrue(stage3Late.waveIntervalTicks < stage3Early.waveIntervalTicks)

        val risshun = CombatLogic.computeStageSpawnPlan(SeasonStage.RISSHUN, 5, 0, 90, defaultScaling)
        assertEquals(0, risshun.maxConcurrentBandits)
        assertEquals(0, risshun.maxConcurrentMinions)
    }

    @Test
    fun `snow oni uses giant scale`() {
        assertEquals(9.0, CombatBalance.SNOW_ONI_SCALE, 1.0e-6)
    }

    @Test
    fun `friendly enemy pair prevents infighting across all enemy types`() {
        for (a in EnemyType.entries) {
            for (b in EnemyType.entries) {
                assertTrue(CombatLogic.isFriendlyEnemyPair(a, b), "$a vs $b should be friendly")
            }
            assertFalse(CombatLogic.isFriendlyEnemyPair(a, null))
            assertFalse(CombatLogic.isFriendlyEnemyPair(null, a))
        }
        assertFalse(CombatLogic.isFriendlyEnemyPair(null, null))
    }

    @Test
    fun `mouth stuff crit requires open mouth player shooter frontal direction and head height`() {
        val entityY = 64.0
        val entityHeight = 2.0
        val headHitY = entityY + entityHeight * 0.70 // >= 0.58 * 2.0
        val footHitY = entityY + entityHeight * 0.25 // < 0.58 * 2.0

        // 正面頭部・開口中・PLAYER 弾 -> 成立
        assertTrue(
            CombatLogic.isMouthStuffCritHit(
                isMouthOpen = true,
                shooterType = MochiShooterType.PLAYER,
                hitY = headHitY,
                entityY = entityY,
                entityHeight = entityHeight,
                entityLookX = 0.0,
                entityLookZ = 1.0,
                projectileVelX = 0.0,
                projectileVelZ = -1.5
            )
        )

        // 背後からの命中 -> 不成立
        assertFalse(
            CombatLogic.isMouthStuffCritHit(
                isMouthOpen = true,
                shooterType = MochiShooterType.PLAYER,
                hitY = headHitY,
                entityY = entityY,
                entityHeight = entityHeight,
                entityLookX = 0.0,
                entityLookZ = 1.0,
                projectileVelX = 0.0,
                projectileVelZ = 1.5
            )
        )

        // 足元への命中 -> 不成立
        assertFalse(
            CombatLogic.isMouthStuffCritHit(
                isMouthOpen = true,
                shooterType = MochiShooterType.PLAYER,
                hitY = footHitY,
                entityY = entityY,
                entityHeight = entityHeight,
                entityLookX = 0.0,
                entityLookZ = 1.0,
                projectileVelX = 0.0,
                projectileVelZ = -1.5
            )
        )

        // ALLY_TURRET 弾 -> 不成立
        assertFalse(
            CombatLogic.isMouthStuffCritHit(
                isMouthOpen = true,
                shooterType = MochiShooterType.ALLY_TURRET,
                hitY = headHitY,
                entityY = entityY,
                entityHeight = entityHeight,
                entityLookX = 0.0,
                entityLookZ = 1.0,
                projectileVelX = 0.0,
                projectileVelZ = -1.5
            )
        )

        // 開口中でない -> 不成立
        assertFalse(
            CombatLogic.isMouthStuffCritHit(
                isMouthOpen = false,
                shooterType = MochiShooterType.PLAYER,
                hitY = headHitY,
                entityY = entityY,
                entityHeight = entityHeight,
                entityLookX = 0.0,
                entityLookZ = 1.0,
                projectileVelX = 0.0,
                projectileVelZ = -1.5
            )
        )

        // ゼロ速度 / NaN ガード -> 不成立
        assertFalse(
            CombatLogic.isMouthStuffCritHit(
                isMouthOpen = true,
                shooterType = MochiShooterType.PLAYER,
                hitY = headHitY,
                entityY = entityY,
                entityHeight = entityHeight,
                entityLookX = 0.0,
                entityLookZ = 1.0,
                projectileVelX = 0.0,
                projectileVelZ = 0.0
            )
        )
        assertFalse(
            CombatLogic.isMouthStuffCritHit(
                isMouthOpen = true,
                shooterType = MochiShooterType.PLAYER,
                hitY = Double.NaN,
                entityY = entityY,
                entityHeight = entityHeight,
                entityLookX = 0.0,
                entityLookZ = 1.0,
                projectileVelX = 0.0,
                projectileVelZ = -1.5
            )
        )
    }

    @Test
    fun `select mochi ammo respects priority fallback creative and empty states`() {
        assertEquals(
            MochiAmmoSelection(AmmoCheckResult.FIRE_CONSUME_ONE, MochiAmmoType.ROASTED),
            CombatLogic.selectMochiAmmo(isCreative = false, preferRoasted = true, roastedCount = 3, freshCount = 5)
        )
        assertEquals(
            MochiAmmoSelection(AmmoCheckResult.FIRE_CONSUME_ONE, MochiAmmoType.FRESH),
            CombatLogic.selectMochiAmmo(isCreative = false, preferRoasted = true, roastedCount = 0, freshCount = 5)
        )
        assertEquals(
            MochiAmmoSelection(AmmoCheckResult.FIRE_CONSUME_ONE, MochiAmmoType.FRESH),
            CombatLogic.selectMochiAmmo(isCreative = false, preferRoasted = false, roastedCount = 3, freshCount = 5)
        )
        assertEquals(
            MochiAmmoSelection(AmmoCheckResult.FIRE_CONSUME_ONE, MochiAmmoType.ROASTED),
            CombatLogic.selectMochiAmmo(isCreative = false, preferRoasted = false, roastedCount = 3, freshCount = 0)
        )
        assertEquals(
            MochiAmmoSelection(AmmoCheckResult.FIRE_NO_CONSUME, MochiAmmoType.ROASTED),
            CombatLogic.selectMochiAmmo(isCreative = true, preferRoasted = true, roastedCount = 0, freshCount = 0)
        )
        assertEquals(
            MochiAmmoSelection(AmmoCheckResult.OUT_OF_AMMO, null),
            CombatLogic.selectMochiAmmo(isCreative = false, preferRoasted = true, roastedCount = 0, freshCount = 0)
        )
    }

    @Test
    fun `ammo rotation cycles fresh roasted zunda and falls back when out of stock`() {
        assertEquals(MochiAmmoType.ROASTED, CombatLogic.nextAmmoType(MochiAmmoType.FRESH))
        assertEquals(MochiAmmoType.ZUNDA, CombatLogic.nextAmmoType(MochiAmmoType.ROASTED))
        assertEquals(MochiAmmoType.FRESH, CombatLogic.nextAmmoType(MochiAmmoType.ZUNDA))

        // ずんだ優先で残弾あり
        assertEquals(
            MochiAmmoSelection(AmmoCheckResult.FIRE_CONSUME_ONE, MochiAmmoType.ZUNDA),
            CombatLogic.selectMochiAmmo(false, MochiAmmoType.ZUNDA, freshCount = 5, roastedCount = 3, zundaCount = 2)
        )
        // ずんだ優先だが0 → 次のつきたて餅へフォールバック
        assertEquals(
            MochiAmmoSelection(AmmoCheckResult.FIRE_CONSUME_ONE, MochiAmmoType.FRESH),
            CombatLogic.selectMochiAmmo(false, MochiAmmoType.ZUNDA, freshCount = 4, roastedCount = 3, zundaCount = 0)
        )
        // 焼き餅優先で0 → ずんだへフォールバック
        assertEquals(
            MochiAmmoSelection(AmmoCheckResult.FIRE_CONSUME_ONE, MochiAmmoType.ZUNDA),
            CombatLogic.selectMochiAmmo(false, MochiAmmoType.ROASTED, freshCount = 4, roastedCount = 0, zundaCount = 2)
        )
        // クリエイティブ時は残弾0でも優先弾種を消費せず発射
        assertEquals(
            MochiAmmoSelection(AmmoCheckResult.FIRE_NO_CONSUME, MochiAmmoType.ZUNDA),
            CombatLogic.selectMochiAmmo(true, MochiAmmoType.ZUNDA, freshCount = 0, roastedCount = 0, zundaCount = 0)
        )
        // 全弾切れ
        assertEquals(
            MochiAmmoSelection(AmmoCheckResult.OUT_OF_AMMO, null),
            CombatLogic.selectMochiAmmo(false, MochiAmmoType.ZUNDA, freshCount = 0, roastedCount = 0, zundaCount = 0)
        )
    }

    @Test
    fun `zunda mochi never triggers mouth stuff critical`() {
        assertFalse(CombatLogic.canTriggerMouthStuffCrit(MochiAmmoType.ZUNDA))
        assertTrue(CombatLogic.canTriggerMouthStuffCrit(MochiAmmoType.FRESH))
        assertTrue(CombatLogic.canTriggerMouthStuffCrit(MochiAmmoType.ROASTED))

        assertFalse(
            CombatLogic.isMouthStuffCritHit(
                isMouthOpen = true,
                shooterType = MochiShooterType.PLAYER,
                hitY = 65.4,
                entityY = 64.0,
                entityHeight = 2.0,
                entityLookX = 0.0,
                entityLookZ = 1.0,
                projectileVelX = 0.0,
                projectileVelZ = -1.5,
                ammoType = MochiAmmoType.ZUNDA
            )
        )
        assertFalse(
            CombatLogic.isMouthStuffCritHitAtBone(
                isMouthOpen = true,
                shooterType = MochiShooterType.PLAYER,
                boneX = 0.0,
                boneY = 65.5,
                boneZ = 0.5,
                hitRadius = 1.0,
                impactX = 0.0,
                impactY = 65.5,
                impactZ = 0.5,
                entityLookX = 0.0,
                entityLookZ = 1.0,
                projectileVelX = 0.0,
                projectileVelY = 0.0,
                projectileVelZ = -1.0,
                ammoType = MochiAmmoType.ZUNDA
            )
        )
    }

    @Test
    fun `zunda zone checks radius height world expiration and max concurrent eviction`() {
        val tracker = ZundaZoneTracker(maxConcurrent = 6)
        val (z1, evicted1) = tracker.addZone("world_shiwasu", 0.0, 64.0, 0.0, radius = 3.8, maxYDiff = 2.0, durationTicks = 140L)
        assertTrue(evicted1.isEmpty())
        assertTrue(z1.contains("world_shiwasu", 3.5, 64.0, 0.0))
        assertFalse(z1.contains("world_shiwasu", 3.9, 64.0, 0.0))
        assertTrue(z1.contains("world_shiwasu", 0.0, 66.0, 0.0))
        assertFalse(z1.contains("world_shiwasu", 0.0, 66.1, 0.0))
        assertFalse(z1.contains("world_shogatsu", 0.0, 64.0, 0.0))
        assertNotNull(tracker.findContainingZone("world_shiwasu", 1.0, 65.0, 1.0))

        // 上限6まで追加 → 7個目で最古 z1 が破棄される
        repeat(5) { idx ->
            val (_, ev) = tracker.addZone("world_shiwasu", (idx + 1) * 10.0, 64.0, 0.0, durationTicks = 140L)
            assertTrue(ev.isEmpty())
        }
        assertEquals(6, tracker.size)
        val (_, evicted7) = tracker.addZone("world_shiwasu", 100.0, 64.0, 0.0, durationTicks = 140L)
        assertEquals(listOf(z1.id), evicted7.map { it.id })
        assertEquals(6, tracker.size)

        // ワールド切替マイグレーション
        val migrated = tracker.migrateWorld("world_shogatsu")
        assertEquals(6, migrated.size)
        assertTrue(migrated.all { it.worldName == "world_shogatsu" })

        // 寿命経過による自動消滅
        assertTrue(tracker.tick(130L).isEmpty())
        val expired = tracker.tick(10L)
        assertEquals(6, expired.size)
        assertTrue(tracker.isEmpty())
    }

    private fun assertFiniteTransform(tf: jp.contest.winter.display.MochiTransformData) {
        assertTrue(tf.translation.x.isFinite() && tf.translation.y.isFinite() && tf.translation.z.isFinite())
        assertTrue(tf.leftRotation.x.isFinite() && tf.leftRotation.y.isFinite() && tf.leftRotation.z.isFinite() && tf.leftRotation.w.isFinite())
        assertTrue(tf.scale.x.isFinite() && tf.scale.y.isFinite() && tf.scale.z.isFinite())
        val norm = sqrt(
            tf.leftRotation.x * tf.leftRotation.x +
                tf.leftRotation.y * tf.leftRotation.y +
                tf.leftRotation.z * tf.leftRotation.z +
                tf.leftRotation.w * tf.leftRotation.w
        )
        assertEquals(1.0f, norm, 1.0e-3f)
    }
}
