package jp.contest.winter.combat

import kr.toxicity.model.api.BetterModel
import kr.toxicity.model.api.animation.AnimationIterator
import kr.toxicity.model.api.animation.AnimationModifier
import kr.toxicity.model.api.bukkit.platform.BukkitAdapter
import kr.toxicity.model.api.data.ModelAsset
import kr.toxicity.model.api.data.renderer.ModelRenderer
import kr.toxicity.model.api.event.ModelAssetsEvent
import kr.toxicity.model.api.event.ModelEventApplication
import kr.toxicity.model.api.tracker.EntityTracker
import kr.toxicity.model.api.tracker.TrackerModifier
import org.bukkit.entity.Player
import org.bukkit.plugin.java.JavaPlugin
import java.util.UUID

/**
 * BetterModel のプレイヤーアニメーションで、お餅ランチャーを右肩に担いで両手で構える。
 * このクラスは BetterModel が有効なときだけ読み込むこと（無い環境ではクラス解決に失敗する）。
 *
 * モデル `bettermodel/winter_launcher.bbmodel` の待機・歩行は BetterModel が自動再生し、
 * しゃがみと発射の反動はここから再生する。上半身の上下の向きは `hi_` ボーンが視線に追従する。
 */
class BetterModelPose(
    private val plugin: JavaPlugin,
    private val showToSelf: Boolean
) : TwoHandedPose {

    private val trackers = mutableMapOf<UUID, EntityTracker>()

    /** しゃがみ姿勢を再生中のプレイヤー。切り替わった時だけ BetterModel へ指示する。 */
    private val sneaking = mutableSetOf<UUID>()

    init {
        val bytes = checkNotNull(plugin.getResource(RESOURCE_PATH)) { "$RESOURCE_PATH がJAR内にありません" }
            .use { it.readBytes() }
        BetterModel.eventBus().subscribe(
            ModelEventApplication { plugin.isEnabled },
            ModelAssetsEvent::class.java
        ) { event ->
            if (event.type() == ModelRenderer.Type.PLAYER) {
                // 同名ファイルを players フォルダーへ手動で置いた場合は、そちらを優先する
                runCatching { event.addAsset(ModelAsset.of(MODEL_NAME, bytes)) }
            }
        }
        // BetterModel の初回読み込みが登録より先に終わっていた場合は、一度だけ読み直す
        plugin.server.scheduler.runTaskLater(plugin, Runnable {
            if (BetterModel.limbOrNull(MODEL_NAME) == null) {
                plugin.logger.info("[Launcher] 構えのモデルを読み込むため BetterModel を再読み込みします。")
                plugin.server.scheduler.runTaskAsynchronously(plugin, Runnable { BetterModel.platform().reload() })
            }
        }, RELOAD_CHECK_DELAY_TICKS)
    }

    override fun show(player: Player) {
        val current = trackers[player.uniqueId]
        if (current != null && !current.isClosed) {
            syncSneak(player, current)
            return
        }
        sneaking.remove(player.uniqueId)
        val renderer = BetterModel.limbOrNull(MODEL_NAME) ?: return
        trackers[player.uniqueId] = renderer.getOrCreate(BukkitAdapter.adapt(player), TrackerModifier.DEFAULT) { tracker ->
            if (!showToSelf) tracker.hide(BukkitAdapter.adapt(player))
        }
    }

    private fun syncSneak(player: Player, tracker: EntityTracker) {
        val id = player.uniqueId
        if (player.isSneaking) {
            if (id !in sneaking && tracker.animate("sneak", SNEAK_MODIFIER)) sneaking.add(id)
        } else if (sneaking.remove(id)) {
            tracker.stopAnimation("sneak")
        }
    }

    override fun hide(playerId: UUID) {
        sneaking.remove(playerId)
        trackers.remove(playerId)?.close()
    }

    override fun fire(player: Player) {
        trackers[player.uniqueId]?.animate("fire", AnimationModifier.DEFAULT_WITH_PLAY_ONCE) {}
    }

    override fun close() {
        trackers.values.forEach { it.close() }
        trackers.clear()
        sneaking.clear()
    }

    private companion object {
        const val MODEL_NAME = "winter_launcher"
        const val RESOURCE_PATH = "bettermodel/$MODEL_NAME.bbmodel"
        const val RELOAD_CHECK_DELAY_TICKS = 100L
        val SNEAK_MODIFIER = AnimationModifier(3, 3, AnimationIterator.Type.LOOP)
    }
}
