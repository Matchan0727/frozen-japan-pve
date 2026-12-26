package jp.contest.winter.combat

import jp.contest.winter.display.bettermodel.ModelBridge
import org.bukkit.entity.LivingEntity

internal fun tryAttachEnemyModel(bridge: ModelBridge, mob: LivingEntity, modelId: String, scale: Float): Boolean {
    if (bridge.isAvailable && bridge.isModelLoaded(modelId) &&
        bridge.attachEntityModel(mob, modelId, scale) && bridge.hasEntityModel(mob.uniqueId)
    ) return true
    bridge.detachModel(mob)
    mob.isInvisible = false
    return false
}
