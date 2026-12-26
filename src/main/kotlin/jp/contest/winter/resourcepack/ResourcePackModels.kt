package jp.contest.winter.resourcepack

import net.kyori.adventure.resource.ResourcePackInfo
import net.kyori.adventure.resource.ResourcePackStatus
import org.bukkit.configuration.ConfigurationSection
import java.io.InputStream
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.UUID

/**
 * 単一リソースパックの定義設定。
 */
data class ResourcePackEntryConfig(
    val id: String,
    val enabled: Boolean,
    val url: String,
    val sha1: String = "",
    val sha1Url: String = "",
    val uuid: String = ""
)

/**
 * リソースパック配信機能全体の設定。
 */
data class ResourcePackSettings(
    val enabled: Boolean = true,
    val sendOnJoin: Boolean = true,
    val joinDelayTicks: Long = 10L,
    val replaceExisting: Boolean = false,
    val required: Boolean = false,
    val prompt: String = DEFAULT_PROMPT,
    val hashTimeoutSeconds: Long = 15L,
    val packs: List<ResourcePackEntryConfig> = emptyList()
) {
    companion object {
        const val DEFAULT_PROMPT =
            "<gold><bold>DEMON BUSTERS</bold></gold>\n<gray>専用UI・演出用リソースパックを適用しますか？</gray>"
    }
}

/**
 * URI・UUID・SHA-1の解決が完了した配信対象パック。
 */
data class ResolvedResourcePack(
    val id: String,
    val uuid: UUID,
    val uri: URI,
    val sha1: String,
    val hashSource: HashSource
) {
    val info: ResourcePackInfo by lazy {
        ResourcePackInfo.resourcePackInfo(uuid, uri, sha1)
    }
}

/**
 * SHA-1値の取得元。
 */
enum class HashSource(val label: String) {
    CONFIG("設定値"),
    SHA1_URL("SHA-1 URL"),
    DOWNLOAD("ZIP計算")
}

/**
 * リロード処理の結果サマリ。
 */
data class ResourcePackReloadResult(
    val loadedCount: Int,
    val skippedCount: Int,
    val errors: List<String>,
    val removedPackIds: List<UUID>,
    val pushedPlayerCount: Int
)

/**
 * `/winter rp status` 向けの診断スナップショット。
 */
data class ResourcePackStatusSnapshot(
    val enabled: Boolean,
    val sendOnJoin: Boolean,
    val replaceExisting: Boolean,
    val required: Boolean,
    val isReloading: Boolean,
    val activePacks: List<ResolvedResourcePack>,
    val lastErrors: List<String>,
    val statusCounts: Map<ResourcePackStatus, Int>
)

/**
 * resourcepacks.yml の解析・検証・補助計算ロジック（純粋関数中心）。
 */
object ResourcePackConfigCodec {

    private val SHA1_HEX_REGEX = Regex("^[0-9a-fA-F]{40}$")
    private val SHA1_PREFIX_REGEX = Regex("^([0-9a-fA-F]{40})(?:\\s|$)")

    fun parse(section: ConfigurationSection): ResourcePackSettings {
        val enabled = section.getBoolean("enabled", true)
        val sendOnJoin = section.getBoolean("send-on-join", true)
        val joinDelayTicks = section.getLong("join-delay-ticks", 10L).coerceIn(0L, 200L)
        val replaceExisting = section.getBoolean("replace-existing", false)
        val required = section.getBoolean("required", false)
        val prompt = section.getString("prompt")
            ?.takeIf { it.isNotBlank() }
            ?: ResourcePackSettings.DEFAULT_PROMPT
        val hashTimeoutSeconds = section.getLong("hash-timeout-seconds", 15L).coerceIn(3L, 120L)

        val rawList = section.getMapList("packs")
        val packs = rawList.mapIndexedNotNull { index, raw ->
            val id = (raw["id"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: "pack_${index + 1}"
            val packEnabled = when (val value = raw["enabled"]) {
                is Boolean -> value
                is String -> value.equals("true", ignoreCase = true)
                null -> true
                else -> false
            }
            val url = (raw["url"] as? String)?.trim().orEmpty()
            val sha1 = (raw["sha1"] as? String)?.trim().orEmpty()
            val sha1Url = (raw["sha1-url"] as? String)?.trim().orEmpty()
            val uuid = (raw["uuid"] as? String)?.trim().orEmpty()

            ResourcePackEntryConfig(
                id = id,
                enabled = packEnabled,
                url = url,
                sha1 = sha1,
                sha1Url = sha1Url,
                uuid = uuid
            )
        }

        return ResourcePackSettings(
            enabled = enabled,
            sendOnJoin = sendOnJoin,
            joinDelayTicks = joinDelayTicks,
            replaceExisting = replaceExisting,
            required = required,
            prompt = prompt,
            hashTimeoutSeconds = hashTimeoutSeconds,
            packs = packs
        )
    }

    /**
     * 40桁のSHA-1文字列（または `.sha1` サイドカー形式 `hash  filename`）を正規化する。
     */
    fun normalizeSha1(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        if (SHA1_HEX_REGEX.matches(trimmed)) {
            return trimmed.lowercase()
        }
        val match = SHA1_PREFIX_REGEX.find(trimmed) ?: return null
        return match.groupValues[1].lowercase()
    }

    /**
     * 明示UUIDがあれば検証して返し、未指定ならパックIDから決定的なUUIDを生成する。
     */
    fun resolveUuid(id: String, rawUuid: String?): UUID {
        if (!rawUuid.isNullOrBlank()) {
            val parsed = runCatching { UUID.fromString(rawUuid.trim()) }.getOrNull()
            if (parsed != null) return parsed
        }
        return UUID.nameUUIDFromBytes("frozen-japan-pve:resourcepack:$id".toByteArray(StandardCharsets.UTF_8))
    }

    /**
     * 配信URLが有効な http/https URI であることを検証する。
     */
    fun validateUri(raw: String): URI? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (uri.host.isNullOrBlank()) return null
        return uri
    }

    /**
     * 入力ストリームからSHA-1（40桁小文字16進）をストリーミング計算する。
     */
    fun computeSha1Hex(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-1")
        val buffer = ByteArray(8192)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * 更新前のパックUUID集合から、今回の更新で削除・無効化されたUUIDを抽出する。
     */
    fun buildRemoveIds(previousIds: Collection<UUID>, currentIds: Collection<UUID>): List<UUID> {
        val currentSet = currentIds.toSet()
        return previousIds.filter { it !in currentSet }
    }
}
