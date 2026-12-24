package jp.contest.winter.display.bettermodel

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.util.logging.Logger

class BetterModelAssetDeployerTest {
    @TempDir
    lateinit var pluginsDirectory: Path

    private val configFile get() = pluginsDirectory.resolve("FrozenJapanPvE/config/models.yml")
    private val target get() = pluginsDirectory.resolve("BetterModel/models/winter_bandit.bbmodel")
    private var bundledModel = "最初のモデル"

    private fun deployer() = BetterModelAssetDeployer(
        pluginsDirectory.toFile(),
        configFile.toFile(),
        { resource ->
            when (resource) {
                "bettermodel/manifest.txt" -> "winter_bandit.bbmodel\n".byteInputStream()
                "bettermodel/models/winter_bandit.bbmodel" -> bundledModel.byteInputStream()
                else -> null
            }
        },
        Logger.getLogger(javaClass.name)
    )

    @Test
    fun copiesModelOnFirstLaunch() {
        val result = deployer().deploy()

        assertEquals(1, result.newFiles)
        assertEquals(setOf("winter_bandit"), result.changedModelIds)
        assertEquals(bundledModel, Files.readString(target))
    }

    @Test
    fun skipsFileWithIdenticalSha256() {
        val deployer = deployer()
        deployer.deploy()
        Files.setLastModifiedTime(target, FileTime.fromMillis(1_700_000_000_000))
        val lastModified = Files.getLastModifiedTime(target)

        val result = deployer.deploy(force = true)

        assertEquals(1, result.skippedFiles)
        assertEquals(emptySet<String>(), result.changedModelIds)
        assertEquals(lastModified, Files.getLastModifiedTime(target))
    }

    @Test
    fun replacesFileWhenBundledContentChanges() {
        val deployer = deployer()
        deployer.deploy()
        bundledModel = "変更後のモデル"

        val result = deployer.deploy()

        assertEquals(1, result.updatedFiles)
        assertEquals(setOf("winter_bandit"), result.changedModelIds)
        assertEquals(bundledModel, Files.readString(target))
    }

    @Test
    fun leavesDirectoryUntouchedWhenAutomaticDeploymentIsDisabled() {
        Files.createDirectories(configFile.parent)
        Files.writeString(configFile, "auto-deploy-models: false\n")

        val result = deployer().deploy()

        assertTrue(result.disabled)
        assertFalse(Files.exists(pluginsDirectory.resolve("BetterModel")))
    }

    @Test
    fun forcedDeploymentUsesConfiguredPathEvenWhenAutomaticDeploymentIsDisabled() {
        Files.createDirectories(configFile.parent)
        Files.writeString(configFile, "auto-deploy-models: false\nmodel-deploy-path: custom/models\n")

        val result = deployer().deploy(force = true)

        assertEquals(1, result.newFiles)
        assertEquals(bundledModel, Files.readString(pluginsDirectory.resolve("custom/models/winter_bandit.bbmodel")))
        assertFalse(Files.exists(target))
    }
}
