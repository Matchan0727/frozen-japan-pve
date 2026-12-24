package jp.contest.winter.display.bettermodel

import org.bukkit.Bukkit
import org.bukkit.plugin.java.JavaPlugin
import java.util.logging.Logger

/**
 * BetterModel の導入有無を安全に判定し、[ModelBridge] 実装を生成するファクトリ。
 * `BetterModelBridge` を直接参照せずリフレクションでロードすることで、
 * BetterModel 未導入サーバーでの `NoClassDefFoundError` を完全に防ぐ。
 */
object ModelBridgeFactory {

    private const val PLUGIN_NAME = "BetterModel"
    private const val IMPL_CLASS = "jp.contest.winter.display.bettermodel.BetterModelBridge"

    fun create(plugin: JavaPlugin): ModelBridge {
        val logger = plugin.logger
        val enabled = runCatching {
            Bukkit.getPluginManager().isPluginEnabled(PLUGIN_NAME)
        }.getOrDefault(false)

        if (!enabled) {
            logger.warning("[ModelBridge] BetterModel が未導入のため NoOpModelBridge（バニラ/DisplayEntity表示）で動作します。")
            return NoOpModelBridge
        }

        return try {
            val clazz = Class.forName(IMPL_CLASS)
            val ctor = clazz.getConstructor(Logger::class.java)
            val bridge = ctor.newInstance(logger) as ModelBridge
            logger.info("[ModelBridge] BetterModelBridge を有効化しました（ロード済みモデル: ${bridge.getLoadedModelIds().size}件）。")
            bridge
        } catch (t: Throwable) {
            logger.warning("[ModelBridge] BetterModelBridge の初期化に失敗したため NoOpModelBridge へフォールバックします: ${t.message}")
            NoOpModelBridge
        }
    }
}
