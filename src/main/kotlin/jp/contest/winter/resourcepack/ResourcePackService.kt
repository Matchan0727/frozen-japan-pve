package jp.contest.winter.resourcepack

import jp.contest.winter.api.WinterService
import net.kyori.adventure.resource.ResourcePackCallback
import net.kyori.adventure.resource.ResourcePackRequest
import net.kyori.adventure.resource.ResourcePackStatus
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Bukkit
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.plugin.java.JavaPlugin
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 複数リソースパックの同時配信・SHA-1解決・再読込配信を担うサービス。
 */
class ResourcePackService(
    private val plugin: JavaPlugin
) : WinterService, Listener {

    companion object {
        const val CONFIG_RESOURCE_PATH = "config/resourcepacks.yml"
    }

    private val miniMessage = MiniMessage.miniMessage()
    private val reloading = AtomicBoolean(false)

    @Volatile
    private var settings: ResourcePackSettings = ResourcePackSettings()

    @Volatile
    private var activePacks: List<ResolvedResourcePack> = emptyList()

    @Volatile
    private var lastErrors: List<String> = emptyList()

    /**
     * プレイヤーごとのパック適用ステータス（key: playerUUID, value: packUUID -> status）。
     */
    private val playerPackStatuses = ConcurrentHashMap<UUID, ConcurrentHashMap<UUID, ResourcePackStatus>>()

    private var ioExecutor: ExecutorService? = null
    private var httpClient: HttpClient? = null

    override fun onEnable() {
        ensureDefaultConfigExists()
        ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "winter-rp-loader").apply { isDaemon = true }
        }
        httpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build()

        // 起動をブロックせず非同期で設定とSHA-1を解決する
        reloadAsync(broadcastToOnline = false)
    }

    override fun onDisable() {
        playerPackStatuses.clear()
        ioExecutor?.shutdownNow()
        ioExecutor = null
        httpClient = null
    }

    @EventHandler
    fun onPlayerJoin(event: PlayerJoinEvent) {
        val currentSettings = settings
        if (!currentSettings.enabled || !currentSettings.sendOnJoin) return
        if (activePacks.isEmpty()) return

        val playerId = event.player.uniqueId
        val delayTicks = currentSettings.joinDelayTicks
        if (delayTicks <= 0L) {
            sendToPlayer(event.player)
            return
        }
        Bukkit.getScheduler().runTaskLater(
            plugin,
            Runnable {
                val player = Bukkit.getPlayer(playerId) ?: return@Runnable
                if (!player.isOnline) return@Runnable
                sendToPlayer(player)
            },
            delayTicks
        )
    }

    @EventHandler
    fun onPlayerQuit(event: PlayerQuitEvent) {
        playerPackStatuses.remove(event.player.uniqueId)
    }

    /**
     * 設定ファイルを非同期で再読込・SHA-1解決し、必要に応じてオンライン全員へ反映する。
     */
    fun reloadAsync(broadcastToOnline: Boolean): CompletableFuture<ResourcePackReloadResult> {
        val future = CompletableFuture<ResourcePackReloadResult>()
        val executor = ioExecutor
        if (executor == null || executor.isShutdown) {
            future.complete(
                ResourcePackReloadResult(
                    loadedCount = 0,
                    skippedCount = 0,
                    errors = listOf("リソースパックサービスが稼働していません。"),
                    removedPackIds = emptyList(),
                    pushedPlayerCount = 0
                )
            )
            return future
        }

        if (!reloading.compareAndSet(false, true)) {
            future.complete(
                ResourcePackReloadResult(
                    loadedCount = activePacks.size,
                    skippedCount = 0,
                    errors = listOf("既にリソースパックの再読込が実行中です。"),
                    removedPackIds = emptyList(),
                    pushedPlayerCount = 0
                )
            )
            return future
        }

        executor.submit {
            try {
                ensureDefaultConfigExists()
                val loadedSettings = loadSettingsFromDisk()
                val resolution = resolveAllPacks(loadedSettings)

                if (!plugin.isEnabled) {
                    reloading.set(false)
                    future.complete(
                        ResourcePackReloadResult(
                            loadedCount = resolution.resolved.size,
                            skippedCount = resolution.skippedCount,
                            errors = resolution.errors,
                            removedPackIds = emptyList(),
                            pushedPlayerCount = 0
                        )
                    )
                    return@submit
                }

                Bukkit.getScheduler().runTask(
                    plugin,
                    Runnable {
                        try {
                            val previousIds = activePacks.map { it.uuid }
                            val newIds = resolution.resolved.map { it.uuid }
                            val removedIds = ResourcePackConfigCodec.buildRemoveIds(previousIds, newIds)

                            settings = loadedSettings
                            activePacks = resolution.resolved
                            lastErrors = resolution.errors

                            // 削除・無効化されたパックの追跡情報を掃除し、オンラインプレイヤーから解除
                            if (removedIds.isNotEmpty()) {
                                val removedSet = removedIds.toSet()
                                playerPackStatuses.values.forEach { map ->
                                    removedSet.forEach { map.remove(it) }
                                }
                                if (broadcastToOnline) {
                                    Bukkit.getOnlinePlayers().forEach { player ->
                                        player.removeResourcePacks(removedIds)
                                    }
                                }
                            }

                            var pushedCount = 0
                            if (broadcastToOnline && loadedSettings.enabled && resolution.resolved.isNotEmpty()) {
                                pushedCount = sendToAllOnline()
                            }

                            logReloadSummary(loadedSettings, resolution)

                            future.complete(
                                ResourcePackReloadResult(
                                    loadedCount = resolution.resolved.size,
                                    skippedCount = resolution.skippedCount,
                                    errors = resolution.errors,
                                    removedPackIds = removedIds,
                                    pushedPlayerCount = pushedCount
                                )
                            )
                        } finally {
                            reloading.set(false)
                        }
                    }
                )
            } catch (ex: Exception) {
                reloading.set(false)
                plugin.logger.warning("[ResourcePack] 設定の再読込に失敗しました: ${ex.message}")
                future.complete(
                    ResourcePackReloadResult(
                        loadedCount = activePacks.size,
                        skippedCount = 0,
                        errors = listOf("再読込エラー: ${ex.message ?: ex.javaClass.simpleName}"),
                        removedPackIds = emptyList(),
                        pushedPlayerCount = 0
                    )
                )
            }
        }

        return future
    }

    /**
     * 現在有効な全リソースパックを指定プレイヤーへ同時配信する。
     */
    fun sendToPlayer(player: Player): Boolean {
        val currentSettings = settings
        val packs = activePacks
        if (!currentSettings.enabled || packs.isEmpty()) return false

        val request = buildRequest(currentSettings, packs)
        player.sendResourcePacks(request)
        return true
    }

    /**
     * 現在有効な全リソースパックをオンライン全員へ同時配信する。
     */
    fun sendToAllOnline(): Int {
        val currentSettings = settings
        val packs = activePacks
        if (!currentSettings.enabled || packs.isEmpty()) return 0

        val request = buildRequest(currentSettings, packs)
        val players = Bukkit.getOnlinePlayers()
        players.forEach { it.sendResourcePacks(request) }
        return players.size
    }

    /**
     * このプラグインが管理中のリソースパックのみ指定プレイヤーから解除する。
     */
    fun clearFromPlayer(player: Player): Int {
        val ids = activePacks.map { it.uuid }
        if (ids.isEmpty()) return 0
        player.removeResourcePacks(ids)
        playerPackStatuses.remove(player.uniqueId)
        return ids.size
    }

    /**
     * このプラグインが管理中のリソースパックをオンライン全員から解除する。
     */
    fun clearFromAllOnline(): Int {
        val ids = activePacks.map { it.uuid }
        if (ids.isEmpty()) return 0
        val players = Bukkit.getOnlinePlayers()
        players.forEach { it.removeResourcePacks(ids) }
        playerPackStatuses.clear()
        return players.size
    }

    /**
     * 診断スナップショットを返す。
     */
    fun getStatusSnapshot(): ResourcePackStatusSnapshot {
        val currentSettings = settings
        val counts = LinkedHashMap<ResourcePackStatus, Int>()
        for (map in playerPackStatuses.values) {
            for (status in map.values) {
                counts[status] = (counts[status] ?: 0) + 1
            }
        }
        return ResourcePackStatusSnapshot(
            enabled = currentSettings.enabled,
            sendOnJoin = currentSettings.sendOnJoin,
            replaceExisting = currentSettings.replaceExisting,
            required = currentSettings.required,
            isReloading = reloading.get(),
            activePacks = activePacks,
            lastErrors = lastErrors,
            statusCounts = counts
        )
    }

    private fun buildRequest(
        currentSettings: ResourcePackSettings,
        packs: List<ResolvedResourcePack>
    ): ResourcePackRequest {
        val packIdToName = packs.associate { it.uuid to it.id }
        val callback = ResourcePackCallback { packId, status, audience ->
            val player = audience as? Player ?: return@ResourcePackCallback
            val statuses = playerPackStatuses.computeIfAbsent(player.uniqueId) { ConcurrentHashMap() }
            statuses[packId] = status

            if (status == ResourcePackStatus.FAILED_DOWNLOAD ||
                status == ResourcePackStatus.INVALID_URL ||
                status == ResourcePackStatus.FAILED_RELOAD
            ) {
                val packName = packIdToName[packId] ?: packId.toString()
                plugin.logger.warning(
                    "[ResourcePack] ${player.name} へのパック配信に失敗 ($packName): $status"
                )
            }
        }

        return ResourcePackRequest.resourcePackRequest()
            .packs(packs.map { it.info })
            .replace(currentSettings.replaceExisting)
            .required(currentSettings.required)
            .prompt(miniMessage.deserialize(currentSettings.prompt))
            .callback(callback)
            .build()
    }

    private fun ensureDefaultConfigExists() {
        val file = File(plugin.dataFolder, CONFIG_RESOURCE_PATH)
        if (!file.exists()) {
            file.parentFile?.mkdirs()
            if (plugin.getResource(CONFIG_RESOURCE_PATH) != null) {
                plugin.saveResource(CONFIG_RESOURCE_PATH, false)
            }
        }
    }

    private fun loadSettingsFromDisk(): ResourcePackSettings {
        val file = File(plugin.dataFolder, CONFIG_RESOURCE_PATH)
        if (!file.exists()) return ResourcePackSettings()
        val yaml = YamlConfiguration.loadConfiguration(file)
        return ResourcePackConfigCodec.parse(yaml)
    }

    private data class ResolutionResult(
        val resolved: List<ResolvedResourcePack>,
        val skippedCount: Int,
        val errors: List<String>
    )

    private fun resolveAllPacks(loadedSettings: ResourcePackSettings): ResolutionResult {
        if (!loadedSettings.enabled) {
            return ResolutionResult(emptyList(), loadedSettings.packs.size, emptyList())
        }

        val resolved = mutableListOf<ResolvedResourcePack>()
        val errors = mutableListOf<String>()
        val seenUuids = mutableSetOf<UUID>()
        var skipped = 0
        val timeout = Duration.ofSeconds(loadedSettings.hashTimeoutSeconds)

        for (entry in loadedSettings.packs) {
            if (!entry.enabled) {
                skipped++
                continue
            }

            val uri = ResourcePackConfigCodec.validateUri(entry.url)
            if (uri == null) {
                errors += "[${entry.id}] URLが不正です（http/https必須）: '${entry.url}'"
                continue
            }

            val uuid = ResourcePackConfigCodec.resolveUuid(entry.id, entry.uuid)
            if (!seenUuids.add(uuid)) {
                errors += "[${entry.id}] UUIDが他パックと重複しています: $uuid"
                continue
            }

            if (entry.uuid.isNotBlank() && runCatching { UUID.fromString(entry.uuid.trim()) }.isFailure) {
                plugin.logger.warning(
                    "[ResourcePack] [${entry.id}] 指定UUID '${entry.uuid}' が不正なため、IDから自動生成します ($uuid)。"
                )
            }

            val hashOutcome = resolveSha1(entry, uri, timeout)
            if (hashOutcome == null) {
                errors += "[${entry.id}] SHA-1の取得・計算に失敗しました (${uri})"
                continue
            }

            resolved += ResolvedResourcePack(
                id = entry.id,
                uuid = uuid,
                uri = uri,
                sha1 = hashOutcome.first,
                hashSource = hashOutcome.second
            )
        }

        return ResolutionResult(resolved, skipped, errors)
    }

    private fun resolveSha1(
        entry: ResourcePackEntryConfig,
        packUri: URI,
        timeout: Duration
    ): Pair<String, HashSource>? {
        // 1. 設定ファイルの明示SHA-1を最優先
        if (entry.sha1.isNotBlank()) {
            val normalized = ResourcePackConfigCodec.normalizeSha1(entry.sha1)
            if (normalized != null) {
                return normalized to HashSource.CONFIG
            }
            plugin.logger.warning(
                "[ResourcePack] [${entry.id}] sha1 '${entry.sha1}' は40桁16進数ではありません。自動取得を試みます。"
            )
        }

        val client = httpClient ?: return null

        // 2. sha1-url が指定されていればサイドカーファイルから軽量取得
        if (entry.sha1Url.isNotBlank()) {
            val sha1Uri = ResourcePackConfigCodec.validateUri(entry.sha1Url)
            if (sha1Uri != null) {
                try {
                    val req = HttpRequest.newBuilder(sha1Uri)
                        .timeout(timeout)
                        .GET()
                        .build()
                    val res = client.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                    if (res.statusCode() in 200..299) {
                        val normalized = ResourcePackConfigCodec.normalizeSha1(res.body())
                        if (normalized != null) {
                            return normalized to HashSource.SHA1_URL
                        }
                        plugin.logger.warning(
                            "[ResourcePack] [${entry.id}] sha1-url の内容が不正です: $sha1Uri"
                        )
                    } else {
                        plugin.logger.warning(
                            "[ResourcePack] [${entry.id}] sha1-url 取得失敗 (HTTP ${res.statusCode()}): $sha1Uri"
                        )
                    }
                } catch (ex: Exception) {
                    plugin.logger.warning(
                        "[ResourcePack] [${entry.id}] sha1-url 取得例外: ${ex.message}"
                    )
                }
            } else {
                plugin.logger.warning(
                    "[ResourcePack] [${entry.id}] sha1-url が不正です: '${entry.sha1Url}'"
                )
            }
        }

        // 3. パック本体URLからストリーミングでSHA-1を計算
        return try {
            val req = HttpRequest.newBuilder(packUri)
                .timeout(timeout)
                .GET()
                .build()
            val res = client.send(req, HttpResponse.BodyHandlers.ofInputStream())
            if (res.statusCode() !in 200..299) {
                plugin.logger.warning(
                    "[ResourcePack] [${entry.id}] パックダウンロード失敗 (HTTP ${res.statusCode()}): $packUri"
                )
                return null
            }
            val computed = res.body().use { stream ->
                ResourcePackConfigCodec.computeSha1Hex(stream)
            }
            computed to HashSource.DOWNLOAD
        } catch (ex: Exception) {
            plugin.logger.warning(
                "[ResourcePack] [${entry.id}] パックSHA-1計算エラー ($packUri): ${ex.message}"
            )
            null
        }
    }

    private fun logReloadSummary(loadedSettings: ResourcePackSettings, result: ResolutionResult) {
        if (!loadedSettings.enabled) {
            plugin.logger.info("[ResourcePack] リソースパック配信は無効化されています (enabled: false)。")
            return
        }
        if (result.resolved.isEmpty() && result.errors.isEmpty()) {
            plugin.logger.info("[ResourcePack] 有効なリソースパックは0件です。config/resourcepacks.yml で url と enabled: true を設定してください。")
            return
        }
        val names = result.resolved.joinToString(", ") { "${it.id}(${it.sha1.take(8)}:${it.hashSource.label})" }
        plugin.logger.info(
            "[ResourcePack] 読込完了: 有効 ${result.resolved.size}件 / スキップ ${result.skippedCount}件" +
                if (names.isNotEmpty()) " [$names]" else ""
        )
        result.errors.forEach { plugin.logger.warning("[ResourcePack] $it") }
    }
}
