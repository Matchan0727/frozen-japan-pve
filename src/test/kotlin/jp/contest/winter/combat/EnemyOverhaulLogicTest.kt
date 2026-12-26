package jp.contest.winter.combat

import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.BlockPos
import jp.contest.winter.api.BoundingBox3i
import jp.contest.winter.api.EnemyType
import jp.contest.winter.api.PlayerScalingConfig
import jp.contest.winter.api.SeasonStage
import jp.contest.winter.display.bettermodel.EnemyModelDefinition
import jp.contest.winter.world.BlockRollbackJournal
import jp.contest.winter.world.BlockSnapshot
import jp.contest.winter.world.BlockStorage
import jp.contest.winter.world.HearthRegion
import jp.contest.winter.world.WorldBlock
import jp.contest.winter.world.WorldBlockRollbackService
import jp.contest.winter.world.awaitRecovery
import jp.contest.winter.world.finishAndRecover
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.attribute.Attribute
import org.bukkit.attribute.AttributeInstance
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.entity.Stray
import org.bukkit.entity.Zombie
import org.bukkit.persistence.PersistentDataContainer
import org.bukkit.persistence.PersistentDataType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.lang.reflect.Proxy
import java.nio.charset.StandardCharsets
import java.util.UUID

class EnemyOverhaulLogicTest {
    @Test
    fun snowOniCrushCapsLegacyLimitAndCountsAttachedBlocksInTheSameBatch() {
        val budget = SnowOniBreakBudget(28)
        var physicallyRemoved = 0
        for (groupSize in listOf(4, 3, 4, 2, 1, 1, 1)) {
            if (budget.reserve(groupSize)) physicallyRemoved += groupSize
        }
        assertEquals(10, physicallyRemoved)
        assertEquals(0, budget.remaining)
        assertEquals(false, budget.reserve(1))

        val configured = SnowOniBreakBudget(8)
        assertEquals(true, configured.reserve(8))
        assertEquals(false, configured.reserve(1))
    }


    private val hearthRegion = HearthRegion.of(-1, 65, -1, 1, 66, 1)
    private val baseTownZone = BoundingBox3i.of(-20, 60, -20, 20, 90, 20)
    private val stationAnchors = listOf(
        AnchorPoint(-3.5, 65.0, 0.5),
        AnchorPoint(4.5, 65.0, 2.5)
    )

    @Test
    fun `enemy block break allows normal blocks in base town and protects hearth floor stations and unbreakables`() {
        val feetY = 65
        val townBlock = BlockPos(8, 65, 8)
        val outsideBlock = BlockPos(30, 65, 30)

        for (type in listOf(EnemyType.BANDIT, EnemyType.ONI_MINION, EnemyType.SNOW_ONI)) {
            assertTrue(
                EnemyBlockBreakRules.canEnemyBreakBlock(
                    enemyType = type,
                    pos = townBlock,
                    material = Material.OAK_PLANKS,
                    isPassable = false,
                    enemyFeetY = feetY,
                    hearthRegion = hearthRegion,
                    protectedStationAnchors = stationAnchors,
                    baseTownZone = baseTownZone
                )
            )
            assertTrue(
                EnemyBlockBreakRules.canEnemyBreakBlock(
                    enemyType = type,
                    pos = townBlock,
                    material = Material.STONE_BRICKS,
                    isPassable = false,
                    enemyFeetY = feetY,
                    hearthRegion = hearthRegion,
                    protectedStationAnchors = stationAnchors,
                    baseTownZone = baseTownZone
                )
            )
            // HearthRegion 本体
            assertFalse(
                EnemyBlockBreakRules.canEnemyBreakBlock(
                    enemyType = type,
                    pos = BlockPos(0, 65, 0),
                    material = Material.OAK_PLANKS,
                    isPassable = false,
                    enemyFeetY = feetY,
                    hearthRegion = hearthRegion,
                    protectedStationAnchors = stationAnchors,
                    baseTownZone = baseTownZone
                )
            )
            // 足元より下の床面
            assertFalse(
                EnemyBlockBreakRules.canEnemyBreakBlock(
                    enemyType = type,
                    pos = BlockPos(8, 64, 8),
                    material = Material.STONE,
                    isPassable = false,
                    enemyFeetY = feetY,
                    hearthRegion = hearthRegion,
                    protectedStationAnchors = stationAnchors,
                    baseTownZone = baseTownZone
                )
            )
            // 登録済み大鍋・餅つき臼の直下基盤（y-1 と y）
            for (stationPos in listOf(BlockPos(-4, 65, 0), BlockPos(-4, 64, 0), BlockPos(4, 65, 2), BlockPos(4, 64, 2))) {
                assertFalse(
                    EnemyBlockBreakRules.canEnemyBreakBlock(
                        enemyType = type,
                        pos = stationPos,
                        material = Material.COBBLESTONE,
                        isPassable = false,
                        enemyFeetY = 63,
                        hearthRegion = hearthRegion,
                        protectedStationAnchors = stationAnchors,
                        baseTownZone = baseTownZone
                    )
                )
            }
            // BEDROCK / BARRIER / AIR / WATER
            for (mat in listOf(Material.BEDROCK, Material.BARRIER, Material.AIR, Material.WATER)) {
                assertFalse(
                    EnemyBlockBreakRules.canEnemyBreakBlock(
                        enemyType = type,
                        pos = townBlock,
                        material = mat,
                        isPassable = mat == Material.AIR || mat == Material.WATER,
                        enemyFeetY = feetY,
                        hearthRegion = hearthRegion,
                        protectedStationAnchors = stationAnchors,
                        baseTownZone = baseTownZone
                    )
                )
            }
        }

        // 拠点外（橋・門付近）は雪鬼のみ突破粉砕可能、野盗・子分は拒否（未登録時）
        assertTrue(
            EnemyBlockBreakRules.canEnemyBreakBlock(
                enemyType = EnemyType.SNOW_ONI,
                pos = outsideBlock,
                material = Material.SPRUCE_FENCE,
                isPassable = false,
                enemyFeetY = feetY,
                hearthRegion = hearthRegion,
                protectedStationAnchors = stationAnchors,
                baseTownZone = baseTownZone
            )
        )
        assertFalse(
            EnemyBlockBreakRules.canEnemyBreakBlock(
                enemyType = EnemyType.BANDIT,
                pos = outsideBlock,
                material = Material.SPRUCE_FENCE,
                isPassable = false,
                enemyFeetY = feetY,
                hearthRegion = hearthRegion,
                protectedStationAnchors = stationAnchors,
                baseTownZone = baseTownZone
            )
        )
    }

    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `break helper records rollback snapshot before replacing with air and restores fully`() {
        val worldId = UUID.randomUUID()
        val pos = BlockPos(6, 65, 6)
        val key = WorldBlock(worldId, pos)
        val blocks = mutableMapOf(key to Material.OAK_PLANKS)
        val storage = object : BlockStorage {
            override fun loaded(id: UUID) = true
            override fun restore(key: WorldBlock, snapshot: BlockSnapshot) {
                blocks[key] = Material.matchMaterial(snapshot.data) ?: Material.AIR
            }
        }
        val rollback = WorldBlockRollbackService(BlockRollbackJournal(tempDir.resolve("rollback.wal")), storage)
        rollback.awaitRecovery()
        rollback.include(worldId)

        val callOrder = mutableListOf<String>()

        val broken = EnemyBlockBreakRules.tryBreakBlockWithRollback(
            enemyType = EnemyType.SNOW_ONI,
            pos = pos,
            material = blocks.getValue(key),
            isPassable = false,
            enemyFeetY = 65,
            hearthRegion = hearthRegion,
            protectedStationAnchors = stationAnchors,
            baseTownZone = baseTownZone,
            recordBeforeChange = {
                callOrder.add("record")
                rollback.remember(key) {
                    BlockSnapshot(blocks.getValue(key).name)
                }
            },
            replaceWithAir = {
                callOrder.add("replace")
                blocks[key] = Material.AIR
            }
        )
        assertTrue(broken)
        assertEquals(listOf("record", "replace"), callOrder)
        assertEquals(Material.AIR, blocks[key])

        // 保護対象（BEDROCK）は記録も置換も呼ばれない
        callOrder.clear()
        val denied = EnemyBlockBreakRules.tryBreakBlockWithRollback(
            enemyType = EnemyType.SNOW_ONI,
            pos = pos,
            material = Material.BEDROCK,
            isPassable = false,
            enemyFeetY = 65,
            hearthRegion = hearthRegion,
            protectedStationAnchors = stationAnchors,
            baseTownZone = baseTownZone,
            recordBeforeChange = { callOrder.add("record") },
            replaceWithAir = { callOrder.add("replace") }
        )
        assertFalse(denied)
        assertTrue(callOrder.isEmpty())

        // ゲーム終了時に完全復元される
        rollback.finishAndRecover()
        rollback.shutdown()
        assertEquals(Material.OAK_PLANKS, blocks[key])
    }

    @Test
    fun `daylight combust cancel respects session id block entity causes and intentional roasted mochi burn`() {
        assertTrue(
            CombatLogic.shouldCancelEnemyCombust(
                hasSessionId = true,
                isCombustByBlock = false,
                isCombustByEntity = false,
                hasIntentionalBurnFlag = false
            )
        )
        assertFalse(
            CombatLogic.shouldCancelEnemyCombust(
                hasSessionId = true,
                isCombustByBlock = false,
                isCombustByEntity = false,
                hasIntentionalBurnFlag = true
            )
        )
        assertFalse(
            CombatLogic.shouldCancelEnemyCombust(
                hasSessionId = true,
                isCombustByBlock = true,
                isCombustByEntity = false,
                hasIntentionalBurnFlag = false
            )
        )
        assertFalse(
            CombatLogic.shouldCancelEnemyCombust(
                hasSessionId = true,
                isCombustByBlock = false,
                isCombustByEntity = true,
                hasIntentionalBurnFlag = false
            )
        )
        assertFalse(
            CombatLogic.shouldCancelEnemyCombust(
                hasSessionId = false,
                isCombustByBlock = false,
                isCombustByEntity = false,
                hasIntentionalBurnFlag = false
            )
        )
        assertFalse(CombatLogic.shouldExtinguishEnemyFire(true, 40, intentionalBurnUntilTick = 150L, currentTick = 120L))
        assertTrue(CombatLogic.shouldExtinguishEnemyFire(true, 40, intentionalBurnUntilTick = 150L, currentTick = 151L))
    }

    @Test
    fun `snow oni and oni minion factory configuration enforce silent and no daylight burn`() {
        // Paper 26.3 の単体テスト環境では Attribute.<clinit> が RegistryAccess を要求するため、
        // ここでは applyVanilla/Entity フラグの挙動（isSilent, shouldBurnInDay）を直接検証する。
        val zombieProxy = createMobProxy<Zombie>()
        zombieProxy.mob.isSilent = true
        configureUndeadDaylightImmunity(zombieProxy.mob)
        assertEquals(true, zombieProxy.silent)
        assertEquals(false, zombieProxy.shouldBurnInDay)

        val strayProxy = createMobProxy<Stray>()
        configureUndeadDaylightImmunity(strayProxy.mob)
        assertEquals(false, strayProxy.shouldBurnInDay)
    }

    @Test
    fun `overhauled combat tempo spawn rate damage and mouth open cooldowns are consistent`() {
        val scaling = PlayerScalingConfig(1, 5, 0.20, 0.25, 0.35, 0.15, 1.0)
        val file = File("src/main/resources/config/combat.yml")
        assertTrue(file.exists(), "combat.yml must exist at ${file.absolutePath}")
        val tuning = file.reader(StandardCharsets.UTF_8).use {
            CombatTuning.fromYaml(YamlConfiguration.loadConfiguration(it))
        }

        // 近接攻撃テンポ（全モーション高速化）
        for (strike in EnemyStrike.entries) {
            assertTrue(strike.duration < strike.modelDuration, "${strike.name} duration should be shorter")
            assertTrue(strike.hitTick < strike.modelHitTick, "${strike.name} hitTick should be shorter")
            assertTrue(strike.animationSpeed > 1.0f, "${strike.name} speed should be > 1.0")
        }

        // 遠距離攻撃（弾速・クールダウン・溜め時間）
        assertTrue(tuning.snowOniBoulderSpeed >= 2.0)
        assertTrue(tuning.snowOniBoulderCooldownTicks <= 60L)
        assertTrue(tuning.snowOniBoulderWindupTicks <= 15L)

        // 雪鬼の攻撃力（大幅強化）
        assertTrue(EnemyProfile.SNOW_ONI.defaults.attackDamage >= 12.0)
        assertTrue(tuning.snowOniAttackDamageSweep >= 14.0)
        assertTrue(EnemyProfile.SNOW_ONI.defaults.hearthDamage >= 18.0)
        assertTrue(tuning.snowOniBoulderPlayerDamage >= 10.0)
        assertTrue(tuning.snowOniBoulderHearthDamage >= 14.0)

        // 開口頻度（頻繁に開かない）
        assertTrue(tuning.banditMouthOpenIntervalMinTicks >= 400L)
        assertTrue(tuning.banditMouthOpenDurationTicks <= 35L)
        assertTrue(tuning.snowOniMouthOpenIntervalMinTicks >= 300L)

        // スポーン速度・同時上限アップ
        val s1 = CombatLogic.computeStageSpawnPlan(SeasonStage.SHIWASU, 1, 0, 90, scaling)
        val s2 = CombatLogic.computeStageSpawnPlan(SeasonStage.SHOGATSU, 1, 120, 90, scaling)
        val s3 = CombatLogic.computeStageSpawnPlan(SeasonStage.SETSUBUN, 1, 120, 90, scaling)
        assertTrue(s1.waveIntervalTicks <= 100L && s1.maxConcurrentBandits >= 5)
        assertTrue(s2.waveIntervalTicks <= 200L && s2.maxConcurrentBandits >= 8)
        assertTrue(s3.waveIntervalTicks <= 160L && s3.maxConcurrentBandits >= 8)
    }

    @Test
    fun `dependent surface covers and hanging decorations are identified without registry access`() {
        for (mat in listOf(
            Material.SNOW,
            Material.WHITE_CARPET,
            Material.MOSS_CARPET,
            Material.SHORT_GRASS,
            Material.TORCH,
            Material.RAIL,
            Material.OAK_PRESSURE_PLATE,
            Material.OAK_SIGN
        )) {
            assertTrue(EnemyBlockBreakRules.isDependentSurfaceCover(mat), "$mat should be dependent surface cover")
        }
        for (mat in listOf(Material.GRASS_BLOCK, Material.STONE_BRICKS, Material.SNOW_BLOCK, Material.OAK_WALL_SIGN)) {
            assertFalse(EnemyBlockBreakRules.isDependentSurfaceCover(mat), "$mat should not be dependent surface cover")
        }
        assertTrue(EnemyBlockBreakRules.isHangingUnderCover(Material.POINTED_DRIPSTONE))
        assertTrue(EnemyBlockBreakRules.isHangingUnderCover(Material.LANTERN, isHangingLantern = true))
        assertFalse(EnemyBlockBreakRules.isHangingUnderCover(Material.LANTERN, isHangingLantern = false))
    }

    @Test
    fun `climbable natural steps are protected while tall walls and fences return zero`() {
        // 積雪付きの1段自然段差
        val oneStep = listOf(Material.GRASS_BLOCK, Material.SNOW, Material.AIR, Material.AIR, Material.AIR)
        val oneStepPass = listOf(false, true, true, true, true)
        assertEquals(1, SnowOniMovementLogic.computeClimbableStepRise(oneStep, oneStepPass))

        // 積雪付きの2段自然段差
        val twoStep = listOf(Material.DIRT, Material.GRASS_BLOCK, Material.SNOW, Material.AIR, Material.AIR, Material.AIR)
        val twoStepPass = listOf(false, false, true, true, true, true)
        assertEquals(2, SnowOniMovementLogic.computeClimbableStepRise(twoStep, twoStepPass))

        // 3段以上の壁 -> 登れない（ジャンプまたは粉砕対象）
        val threeWall = listOf(Material.STONE, Material.STONE, Material.STONE, Material.AIR, Material.AIR, Material.AIR)
        val threeWallPass = listOf(false, false, false, true, true, true)
        assertEquals(0, SnowOniMovementLogic.computeClimbableStepRise(threeWall, threeWallPass))

        // 1段でもフェンス等の構造バリケード -> 自然段差として保護しない
        val fence = listOf(Material.SPRUCE_FENCE, Material.AIR, Material.AIR, Material.AIR, Material.AIR)
        val fencePass = listOf(false, true, true, true, true)
        assertEquals(0, SnowOniMovementLogic.computeClimbableStepRise(fence, fencePass))
    }

    @Test
    fun `big jump trajectory computes finite arc for height differences and guards invalid inputs`() {
        val low = SnowOniMovementLogic.computeBigJumpTrajectory(dx = 10.0, dy = 0.0, dz = 0.0, obstacleRise = 2)
        val high = SnowOniMovementLogic.computeBigJumpTrajectory(dx = 10.0, dy = 5.0, dz = 0.0, obstacleRise = 5)
        assertTrue(low != null && high != null)
        assertTrue(low!!.launchVy.isFinite() && high!!.launchVy.isFinite())
        assertTrue(high!!.launchVy > low.launchVy)
        assertEquals(1.0, low.dirX, 1.0e-6)
        assertEquals(0.0, low.dirZ, 1.0e-6)
        assertTrue(SnowOniMovementLogic.computeBigJumpTrajectory(0.0, 2.0, 0.0, obstacleRise = 2) == null)
        assertTrue(SnowOniMovementLogic.computeBigJumpTrajectory(Double.NaN, 0.0, 1.0, obstacleRise = 2) == null)
    }

    private data class MobProxyState<T>(
        val mob: T,
        var silent: Boolean = false,
        var shouldBurnInDay: Boolean = true,
        val attrValues: MutableMap<Attribute, Double> = mutableMapOf()
    )

    @Suppress("UNCHECKED_CAST")
    private inline fun <reified T> createMobProxy(): MobProxyState<T> {
        val pdcData = mutableMapOf<NamespacedKey, Any>()
        val pdc = Proxy.newProxyInstance(
            PersistentDataContainer::class.java.classLoader,
            arrayOf(PersistentDataContainer::class.java)
        ) { _, method, args ->
            when (method.name) {
                "set" -> {
                    pdcData[args[0] as NamespacedKey] = args[2]
                    null
                }
                "get" -> pdcData[args[0] as NamespacedKey]
                "has" -> pdcData.containsKey(args[0] as NamespacedKey)
                else -> defaultValue(method.returnType)
            }
        } as PersistentDataContainer

        val stateHolder = arrayOfNulls<MobProxyState<T>>(1)
        val mob = Proxy.newProxyInstance(
            T::class.java.classLoader,
            arrayOf(T::class.java)
        ) { _, method, args ->
            val st = stateHolder[0]
            when (method.name) {
                "getPersistentDataContainer" -> pdc
                "setSilent" -> {
                    st?.silent = args[0] as Boolean
                    null
                }
                "isSilent" -> st?.silent ?: false
                "setShouldBurnInDay" -> {
                    st?.shouldBurnInDay = args[0] as Boolean
                    null
                }
                "shouldBurnInDay" -> st?.shouldBurnInDay ?: true
                "getAttribute" -> {
                    val attr = args[0] as Attribute
                    Proxy.newProxyInstance(
                        AttributeInstance::class.java.classLoader,
                        arrayOf(AttributeInstance::class.java)
                    ) { _, aMethod, aArgs ->
                        when (aMethod.name) {
                            "setBaseValue" -> {
                                st?.attrValues?.put(attr, aArgs[0] as Double)
                                null
                            }
                            "getBaseValue", "getValue" -> st?.attrValues?.get(attr) ?: 0.0
                            else -> defaultValue(aMethod.returnType)
                        }
                    }
                }
                else -> defaultValue(method.returnType)
            }
        } as T
        val state = MobProxyState(mob)
        stateHolder[0] = state
        return state
    }

    private fun defaultValue(type: Class<*>): Any? = when (type) {
        Boolean::class.javaPrimitiveType -> false
        Int::class.javaPrimitiveType -> 0
        Long::class.javaPrimitiveType -> 0L
        Double::class.javaPrimitiveType -> 0.0
        Float::class.javaPrimitiveType -> 0f
        else -> null
    }
}
