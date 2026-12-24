package jp.contest.winter.setup

import jp.contest.winter.api.BoundingBox3i
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method

/**
 * ゾーン登録時に利用した選択範囲の取得元。
 */
enum class SelectionSource {
    WORLD_EDIT,
    SETUP_WAND
}

/**
 * WorldEdit / FastAsyncWorldEdit からの選択範囲取得結果。
 */
sealed interface WorldEditSelectionResult {
    data class Selected(
        val box: BoundingBox3i,
        val worldName: String,
        val providerName: String
    ) : WorldEditSelectionResult

    data class DifferentWorld(
        val selectionWorld: String,
        val playerWorld: String,
        val providerName: String
    ) : WorldEditSelectionResult

    data object Incomplete : WorldEditSelectionResult
    data object NotSelected : WorldEditSelectionResult
    data object Unavailable : WorldEditSelectionResult
    data class Error(val reason: String) : WorldEditSelectionResult
}

/**
 * WorldEdit とセットアップワンドを統合した最終選択結果。
 */
data class ResolvedSelection(
    val box: BoundingBox3i,
    val source: SelectionSource,
    val providerLabel: String
)

/**
 * WorldEdit / FastAsyncWorldEdit の選択範囲を任意連携（リフレクション）で取得するブリッジ。
 *
 * Paper プラグインのクラスローダー隔離を回避するため、検出した WorldEdit プラグイン自身の
 * ClassLoader から API クラスをロードする。未導入サーバーでもエラーなく動作する。
 */
object WorldEditSelectionBridge {

    private class ReflectionHandles(
        val plugin: Plugin,
        val getInstance: Method,
        val getSessionManager: Method,
        val adaptPlayer: Method,
        val getSessionIfPresent: Method?,
        val getSession: Method,
        val getSelectionWorld: Method,
        val getSelection: Method,
        val getWorldName: Method,
        val getMinimumPoint: Method,
        val getMaximumPoint: Method,
        val blockVectorX: Method,
        val blockVectorY: Method,
        val blockVectorZ: Method,
        val incompleteRegionExceptionClass: Class<*>?
    )

    @Volatile
    private var cachedHandles: ReflectionHandles? = null

    fun isAvailable(): Boolean = findWorldEditPlugin() != null

    /**
     * プレイヤーの現在の WorldEdit / FAWE 選択範囲を [BoundingBox3i] として取得する。
     */
    fun readSelection(player: Player): WorldEditSelectionResult {
        val plugin = findWorldEditPlugin() ?: return WorldEditSelectionResult.Unavailable
        val handles = try {
            getOrCreateHandles(plugin)
        } catch (e: Exception) {
            return WorldEditSelectionResult.Error(e.message ?: e::class.simpleName.orEmpty())
        }

        return try {
            val worldEdit = handles.getInstance.invoke(null) ?: return WorldEditSelectionResult.Unavailable
            val sessionManager = handles.getSessionManager.invoke(worldEdit)
                ?: return WorldEditSelectionResult.Unavailable
            val actor = handles.adaptPlayer.invoke(null, player) ?: return WorldEditSelectionResult.Unavailable
            val localSession = if (handles.getSessionIfPresent != null) {
                handles.getSessionIfPresent.invoke(sessionManager, actor)
            } else {
                handles.getSession.invoke(sessionManager, actor)
            } ?: return WorldEditSelectionResult.NotSelected

            val selectionWorld = handles.getSelectionWorld.invoke(localSession)
                ?: return WorldEditSelectionResult.NotSelected
            val selectionWorldName = handles.getWorldName.invoke(selectionWorld)?.toString().orEmpty()
            val playerWorldName = player.world.name
            if (selectionWorldName.isNotEmpty() && !selectionWorldName.equals(playerWorldName, ignoreCase = true)) {
                return WorldEditSelectionResult.DifferentWorld(
                    selectionWorld = selectionWorldName,
                    playerWorld = playerWorldName,
                    providerName = plugin.name
                )
            }

            val region = handles.getSelection.invoke(localSession, selectionWorld)
                ?: return WorldEditSelectionResult.NotSelected
            val minVec = handles.getMinimumPoint.invoke(region)
                ?: return WorldEditSelectionResult.Error("最小座標を取得できませんでした")
            val maxVec = handles.getMaximumPoint.invoke(region)
                ?: return WorldEditSelectionResult.Error("最大座標を取得できませんでした")

            val (minX, minY, minZ) = readBlockVector3(
                minVec,
                handles.blockVectorX,
                handles.blockVectorY,
                handles.blockVectorZ
            )
            val (maxX, maxY, maxZ) = readBlockVector3(
                maxVec,
                handles.blockVectorX,
                handles.blockVectorY,
                handles.blockVectorZ
            )

            WorldEditSelectionResult.Selected(
                box = BoundingBox3i.of(minX, minY, minZ, maxX, maxY, maxZ),
                worldName = selectionWorldName.ifEmpty { playerWorldName },
                providerName = plugin.name
            )
        } catch (e: InvocationTargetException) {
            val cause = e.targetException
            if (cause != null && handles.incompleteRegionExceptionClass?.isInstance(cause) == true) {
                WorldEditSelectionResult.Incomplete
            } else {
                WorldEditSelectionResult.Error(cause?.message ?: e.message ?: "unknown")
            }
        } catch (e: Exception) {
            WorldEditSelectionResult.Error(e.message ?: e::class.simpleName.orEmpty())
        }
    }

    /**
     * WorldEdit の選択範囲が有効なら優先し、それ以外はセットアップワンドの範囲にフォールバックする。
     */
    fun resolveZoneSelection(
        wandBox: BoundingBox3i?,
        worldEditResult: WorldEditSelectionResult
    ): ResolvedSelection? {
        if (worldEditResult is WorldEditSelectionResult.Selected) {
            return ResolvedSelection(
                box = worldEditResult.box,
                source = SelectionSource.WORLD_EDIT,
                providerLabel = worldEditResult.providerName
            )
        }
        if (wandBox != null) {
            return ResolvedSelection(
                box = wandBox,
                source = SelectionSource.SETUP_WAND,
                providerLabel = "セットアップワンド"
            )
        }
        return null
    }

    /**
     * 選択範囲が取得できなかった場合に表示する日本語エラーメッセージを生成する。
     */
    fun buildMissingSelectionMessage(worldEditResult: WorldEditSelectionResult): String =
        when (worldEditResult) {
            is WorldEditSelectionResult.DifferentWorld ->
                "${worldEditResult.providerName} の選択範囲が別ワールド（${worldEditResult.selectionWorld}）にあります。" +
                    "現在のワールド（${worldEditResult.playerWorld}）で選択し直すか、/winter setup wand で pos1 と pos2 を選択してください。"
            WorldEditSelectionResult.Incomplete ->
                "選択範囲が不完全です。WorldEdit で pos1 と pos2 の両方を指定するか、/winter setup wand で pos1 と pos2 を選択してください。"
            is WorldEditSelectionResult.Error ->
                "WorldEdit の選択範囲を読み取れませんでした（${worldEditResult.reason}）。/winter setup wand で pos1 と pos2 を選択してください。"
            WorldEditSelectionResult.NotSelected ->
                "選択範囲がありません。WorldEdit（//wand / //pos1・//pos2）または /winter setup wand で pos1 と pos2 を選択してください。"
            WorldEditSelectionResult.Unavailable ->
                "先に /winter setup wand で pos1 と pos2 を選択してください。"
            is WorldEditSelectionResult.Selected ->
                "選択範囲の解決に失敗しました。"
        }

    fun formatBox(box: BoundingBox3i): String =
        "(${box.minX}, ${box.minY}, ${box.minZ}) 〜 (${box.maxX}, ${box.maxY}, ${box.maxZ})"

    internal fun findCoordMethod(targetClass: Class<*>, primary: String, legacy: String): Method =
        try {
            targetClass.getMethod(primary)
        } catch (_: NoSuchMethodException) {
            targetClass.getMethod(legacy)
        }

    internal fun readBlockVector3(
        vector: Any,
        xMethod: Method,
        yMethod: Method,
        zMethod: Method
    ): Triple<Int, Int, Int> {
        val x = (xMethod.invoke(vector) as Number).toInt()
        val y = (yMethod.invoke(vector) as Number).toInt()
        val z = (zMethod.invoke(vector) as Number).toInt()
        return Triple(x, y, z)
    }

    private fun findWorldEditPlugin(): Plugin? {
        val pm = Bukkit.getPluginManager()
        return pm.getPlugin("WorldEdit")?.takeIf { it.isEnabled }
            ?: pm.getPlugin("FastAsyncWorldEdit")?.takeIf { it.isEnabled }
    }

    private fun getOrCreateHandles(plugin: Plugin): ReflectionHandles {
        val existing = cachedHandles
        if (existing != null && existing.plugin === plugin) {
            return existing
        }
        synchronized(this) {
            val rechecked = cachedHandles
            if (rechecked != null && rechecked.plugin === plugin) {
                return rechecked
            }
            val loader = plugin.javaClass.classLoader
            val worldEditClass = Class.forName("com.sk89q.worldedit.WorldEdit", true, loader)
            val bukkitAdapterClass = Class.forName("com.sk89q.worldedit.bukkit.BukkitAdapter", true, loader)
            val sessionOwnerClass = Class.forName("com.sk89q.worldedit.session.SessionOwner", true, loader)
            val sessionManagerClass = Class.forName("com.sk89q.worldedit.session.SessionManager", true, loader)
            val localSessionClass = Class.forName("com.sk89q.worldedit.LocalSession", true, loader)
            val weWorldClass = Class.forName("com.sk89q.worldedit.world.World", true, loader)
            val regionClass = Class.forName("com.sk89q.worldedit.regions.Region", true, loader)
            val blockVector3Class = Class.forName("com.sk89q.worldedit.math.BlockVector3", true, loader)
            val incompleteClass = runCatching {
                Class.forName("com.sk89q.worldedit.IncompleteRegionException", true, loader)
            }.getOrNull()

            val handles = ReflectionHandles(
                plugin = plugin,
                getInstance = worldEditClass.getMethod("getInstance"),
                getSessionManager = worldEditClass.getMethod("getSessionManager"),
                adaptPlayer = bukkitAdapterClass.getMethod("adapt", Player::class.java),
                getSessionIfPresent = runCatching {
                    sessionManagerClass.getMethod("getIfPresent", sessionOwnerClass)
                }.getOrNull(),
                getSession = sessionManagerClass.getMethod("get", sessionOwnerClass),
                getSelectionWorld = localSessionClass.getMethod("getSelectionWorld"),
                getSelection = localSessionClass.getMethod("getSelection", weWorldClass),
                getWorldName = weWorldClass.getMethod("getName"),
                getMinimumPoint = regionClass.getMethod("getMinimumPoint"),
                getMaximumPoint = regionClass.getMethod("getMaximumPoint"),
                blockVectorX = findCoordMethod(blockVector3Class, "x", "getX"),
                blockVectorY = findCoordMethod(blockVector3Class, "y", "getY"),
                blockVectorZ = findCoordMethod(blockVector3Class, "z", "getZ"),
                incompleteRegionExceptionClass = incompleteClass
            )
            cachedHandles = handles
            return handles
        }
    }
}
