package jp.contest.winter.display.bettermodel

import java.io.File
import org.bukkit.Location
import org.bukkit.entity.Entity
import org.bukkit.entity.Player
import java.util.UUID

/**
 * BetterModel 連携の共通ファサード。
 * 未導入サーバーでも `NoClassDefFoundError` が発生しないよう、`kr.toxicity.model.*` の型は一切露出しない。
 */
interface ModelBridge {
    val trackerCount: Int get() = 0
    val isAvailable: Boolean

    fun isModelLoaded(modelId: String): Boolean
    fun getLoadedModelIds(): Set<String>
    fun getModelAnimationNames(modelId: String): Set<String>

    /** 配布パックの照合用。未導入・取得できない場合は null。 */
    fun describeGeneratedPack(pluginsDirectory: File): GeneratedPack? = null

    /** BetterModel の再読み込み（パック再生成）が成功するたびに呼ぶ。呼び出しスレッドは不定。 */
    fun onPackReload(action: () -> Unit) {}

    fun attachEntityModel(entity: Entity, modelId: String, scale: Float = 1.0f): Boolean
    fun hasEntityModel(entityId: UUID): Boolean
    fun getAttachedModelId(entityId: UUID): String?
    fun updateEntityScale(entityId: UUID, scale: Float) {}
    fun setEntityModelGlow(entityId: UUID, glowing: Boolean): Boolean = false

    fun spawnPropModel(key: String, location: Location, modelId: String, yaw: Float = location.yaw): Boolean
    fun movePropModel(key: String, location: Location, yaw: Float = location.yaw)
    fun removePropModel(key: String): Boolean
    fun hasPropModel(key: String): Boolean
    fun getPropModelId(propKey: String): String?
    fun getActivePropKeys(): Set<String>
    fun syncPropsForPlayer(player: Player)

    fun playAnimation(
        entity: Entity,
        animationName: String,
        loop: Boolean? = null,
        forceRestart: Boolean = false,
        speed: Float = 1.0f
    ): Boolean

    fun playAnimation(
        propKey: String,
        animationName: String,
        loop: Boolean? = null,
        forceRestart: Boolean = false
    ): Boolean

    /** モデル内のアニメーションの長さ（等速で再生した tick 数）。分からなければ null。 */
    fun animationTicks(entity: Entity, animationName: String): Long? = null

    fun stopAnimation(entity: Entity, animationName: String): Boolean
    fun stopAnimation(propKey: String, animationName: String): Boolean

    fun getBoneWorldLocation(entity: Entity, boneName: String): Location?

    fun detachModel(entity: Entity): Boolean
    fun detachModel(entityId: UUID): Boolean

    fun purgeWorldTrackers(worldName: String)
    fun clearAll()
}
