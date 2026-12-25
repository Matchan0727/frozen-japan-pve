package jp.contest.winter.display.bettermodel

import org.bukkit.Location
import org.bukkit.entity.Entity
import org.bukkit.entity.Player
import java.util.UUID

/**
 * BetterModel 未導入環境（または初期化失敗時）に使用する安全フォールバック実装。
 */
object NoOpModelBridge : ModelBridge {
    override val isAvailable: Boolean = false

    override fun isModelLoaded(modelId: String): Boolean = false
    override fun getLoadedModelIds(): Set<String> = emptySet()
    override fun getModelAnimationNames(modelId: String): Set<String> = emptySet()

    override fun attachEntityModel(entity: Entity, modelId: String, scale: Float): Boolean = false
    override fun hasEntityModel(entityId: UUID): Boolean = false
    override fun getAttachedModelId(entityId: UUID): String? = null

    override fun spawnPropModel(key: String, location: Location, modelId: String, yaw: Float): Boolean = false
    override fun movePropModel(key: String, location: Location, yaw: Float) = Unit
    override fun removePropModel(key: String): Boolean = false
    override fun hasPropModel(key: String): Boolean = false
    override fun getPropModelId(propKey: String): String? = null
    override fun getActivePropKeys(): Set<String> = emptySet()
    override fun syncPropsForPlayer(player: Player) = Unit

    override fun playAnimation(
        entity: Entity,
        animationName: String,
        loop: Boolean?,
        forceRestart: Boolean,
        speed: Float
    ): Boolean = false

    override fun playAnimation(
        propKey: String,
        animationName: String,
        loop: Boolean?,
        forceRestart: Boolean
    ): Boolean = false

    override fun stopAnimation(entity: Entity, animationName: String): Boolean = false
    override fun stopAnimation(propKey: String, animationName: String): Boolean = false

    override fun getBoneWorldLocation(entity: Entity, boneName: String): Location? = null

    override fun detachModel(entity: Entity): Boolean = false
    override fun detachModel(entityId: UUID): Boolean = false

    override fun purgeWorldTrackers(worldName: String) = Unit
    override fun clearAll() = Unit
}
