package jp.contest.winter.display.bettermodel

import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.plugin.java.JavaPlugin
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.logging.Level
import java.util.logging.Logger

class BetterModelAssetDeployer internal constructor(
    private val pluginsDirectory: File,
    private val modelsConfigFile: File,
    private val resource: (String) -> InputStream?,
    private val logger: Logger
) {
    constructor(plugin: JavaPlugin) : this(
        plugin.dataFolder.absoluteFile.parentFile,
        plugin.dataFolder.resolve(ModelConfig.RESOURCE_PATH),
        plugin::getResource,
        plugin.logger
    )

    data class Result(
        val newFiles: Int = 0,
        val updatedFiles: Int = 0,
        val skippedFiles: Int = 0,
        val failedFiles: Int = 0,
        val changedModelIds: Set<String> = emptySet(),
        val disabled: Boolean = false,
        val error: Boolean = false
    ) {
        fun summary(): String = when {
            disabled -> "BetterModel のモデル自動同期は無効です。"
            error -> "BetterModel のモデル同期を開始できませんでした。詳細はサーバーログを確認してください。"
            else -> "BetterModel モデル同期: 新規 ${newFiles} 件、更新 ${updatedFiles} 件、" +
                "スキップ ${skippedFiles} 件、失敗 ${failedFiles} 件"
        }
    }

    @Synchronized
    fun deploy(force: Boolean = false): Result {
        val result = try {
            syncModels(force)
        } catch (e: Exception) {
            logger.log(Level.WARNING, "BetterModel のモデル同期を開始できませんでした。", e)
            Result(error = true)
        }
        logger.info(result.summary())
        return result
    }

    /** モデルの配置先（models.yml の model-deploy-path）。 */
    fun modelsDirectory(): File {
        val config = YamlConfiguration.loadConfiguration(modelsConfigFile)
        val configuredPath = config.getString("model-deploy-path")?.trim().orEmpty()
        return pluginsDirectory.resolve(configuredPath.ifEmpty { "BetterModel/models" })
    }

    private fun syncModels(force: Boolean): Result {
        val config = YamlConfiguration()
        if (modelsConfigFile.exists()) config.load(modelsConfigFile)
        if (!force && !config.getBoolean("auto-deploy-models", true)) return Result(disabled = true)

        val configuredPath = config.getString("model-deploy-path")?.trim().orEmpty()
        val targetDirectory = pluginsDirectory.resolve(configuredPath.ifEmpty { "BetterModel/models" }).toPath()
        val names = openResource("bettermodel/manifest.txt").bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.filter { it.isNotBlank() }.distinct().toList()
        }
        Files.createDirectories(targetDirectory)

        var newFiles = 0
        var updatedFiles = 0
        var skippedFiles = 0
        var failedFiles = 0
        val changedModelIds = linkedSetOf<String>()
        for (name in names) {
            try {
                if (!name.endsWith(".bbmodel", ignoreCase = true) || name.length <= ".bbmodel".length ||
                    name.any { it == '/' || it == '\\' || it == ':' || it.isISOControl() }
                ) {
                    throw IOException("manifest.txt のモデルファイル名が不正です。")
                }
                val target = targetDirectory.resolve(name)
                val bundled = openResource("bettermodel/models/$name").use { it.readAllBytes() }
                val exists = Files.exists(target)
                if (exists && sha256(target).contentEquals(MessageDigest.getInstance("SHA-256").digest(bundled))) {
                    skippedFiles++
                    continue
                }

                replaceFile(target, bundled)
                if (exists) updatedFiles++ else newFiles++
                changedModelIds.add(name.substringBeforeLast('.'))
            } catch (e: IOException) {
                failedFiles++
                logger.log(Level.WARNING, "BetterModel のモデル ${name} を同期できませんでした。", e)
            }
        }
        return Result(newFiles, updatedFiles, skippedFiles, failedFiles, changedModelIds)
    }

    private fun openResource(name: String): InputStream =
        resource(name) ?: throw IOException("JAR 内に $name が見つかりません。")

    private fun sha256(path: Path): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        DigestInputStream(Files.newInputStream(path), digest).use { it.transferTo(OutputStream.nullOutputStream()) }
        return digest.digest()
    }

    private fun replaceFile(target: Path, bytes: ByteArray) {
        val temporary = Files.createTempFile(target.parent, ".winter-model-", ".tmp")
        try {
            Files.write(temporary, bytes)
            try {
                Files.move(temporary, target, ATOMIC_MOVE, REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, target, REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
    }
}
