import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPReply
import org.apache.commons.net.ftp.FTPSClient
import java.io.File
import java.security.MessageDigest
import java.util.Properties

buildscript {
    repositories {
        mavenCentral()
    }
    dependencies {
        classpath("com.github.mwiede:jsch:0.2.23")
        classpath("commons-net:commons-net:3.11.1")
    }
}

plugins {
    kotlin("jvm") version "2.5.0"
    id("xyz.jpenilla.run-paper") version "3.0.2"
}

group = "jp.contest.winter"
version = "0.1.0-SNAPSHOT"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.3.build.+")
    // ランチャーの両手持ちアニメーション。サーバーに導入されていれば使う（任意）
    compileOnly("io.github.toxicity188:bettermodel-bukkit-api:3.9.0")
    testImplementation("io.papermc.paper:paper-api:26.3.build.+")
    testCompileOnly("io.github.toxicity188:bettermodel-bukkit-api:3.9.0")
    testImplementation("org.junit.jupiter:junit-jupiter:5.12.2")
    testImplementation("org.mockito:mockito-core:5.20.0")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.12.2")
}

tasks.test {
    useJUnitPlatform()
}

val betterModelSources = listOf("enemies", "props").map { category ->
    fileTree("assets/bettermodel/$category") {
        include { it.relativePath.segments.size == 1 && it.name.endsWith(".bbmodel", ignoreCase = true) }
    }
}
val betterModelManifest = layout.buildDirectory.file("generated/bettermodel/manifest.txt")
val generateBetterModelManifest = tasks.register("generateBetterModelManifest") {
    inputs.files(betterModelSources)
    outputs.file(betterModelManifest)

    doLast {
        val sources = betterModelSources.flatMap { it.files }
        val collision = sources.groupBy { it.name.lowercase() }.values.firstOrNull { it.size > 1 }
        if (collision != null) {
            throw GradleException("BetterModel のモデルファイル名が重複しています: ${collision.joinToString()}")
        }
        val names = sources.map { it.name }.sorted()
        val manifest = betterModelManifest.get().asFile
        manifest.parentFile.mkdirs()
        manifest.writeText(names.joinToString(separator = "") { "$it\n" }, Charsets.UTF_8)
    }
}

tasks.processResources {
    from(betterModelSources) {
        into("bettermodel/models")
        duplicatesStrategy = DuplicatesStrategy.FAIL
    }
    from(generateBetterModelManifest) {
        into("bettermodel")
    }
}

val syncBetterModelAssets = tasks.register<Copy>("syncBetterModelAssets") {
    group = "bettermodel"
    description = "Copy bundled .bbmodel files into run/plugins/BetterModel/models/."
    dependsOn(generateBetterModelManifest)
    from(betterModelSources)
    into(layout.projectDirectory.dir("run/plugins/BetterModel/models"))
}

tasks.runServer {
    minecraftVersion("26.3")
    dependsOn(syncBetterModelAssets)
}

kotlin {
    jvmToolchain(25)
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
}

tasks.jar {
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(
        configurations.runtimeClasspath.get().map { file ->
            if (file.isDirectory) file else zipTree(file)
        }
    ) {
        exclude(
            "META-INF/*.SF",
            "META-INF/*.DSA",
            "META-INF/*.RSA",
            "META-INF/MANIFEST.MF",
            "module-info.class",
            "META-INF/versions/*/module-info.class"
        )
    }
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

fun localSetting(propKey: String, envKey: String, default: String = ""): String =
    localProps.getProperty(propKey)?.takeIf { it.isNotBlank() }
        ?: System.getenv(envKey)?.takeIf { it.isNotBlank() }
        ?: default

fun sftpSetting(propKey: String, envKey: String, default: String = ""): String =
    localSetting(propKey, envKey, default)

fun sha1Hex(file: File): String {
    val digest = MessageDigest.getInstance("SHA-1")
    file.inputStream().use { input ->
        val buffer = ByteArray(8192)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

fun ensureFtpDirectory(client: FTPClient, remoteDir: String) {
    val normalized = remoteDir.replace('\\', '/').trim('/')
    if (normalized.isEmpty()) {
        client.changeWorkingDirectory("/")
        return
    }
    client.changeWorkingDirectory("/")
    for (segment in normalized.split('/').filter { it.isNotBlank() }) {
        if (!client.changeWorkingDirectory(segment)) {
            if (!client.makeDirectory(segment) || !client.changeWorkingDirectory(segment)) {
                error("FTPリモートディレクトリの作成または移動に失敗しました: $remoteDir (reply=${client.replyString.trim()})")
            }
        }
    }
}

fun uploadFtpAtomically(client: FTPClient, localFile: File, remoteName: String) {
    val tmpName = "$remoteName.tmp"
    localFile.inputStream().use { input ->
        if (!client.storeFile(tmpName, input)) {
            error("FTPアップロードに失敗しました: $tmpName (reply=${client.replyString.trim()})")
        }
    }
    // 一部FTPサーバーは既存ファイルへの上書きrenameを拒否するため、失敗時のみ削除後にrenameする
    if (!client.rename(tmpName, remoteName)) {
        client.deleteFile(remoteName)
        if (!client.rename(tmpName, remoteName)) {
            client.deleteFile(tmpName)
            error("FTPファイル置換に失敗しました: $remoteName (reply=${client.replyString.trim()})")
        }
    }
}

val rpOutputFileName = localSetting("rp.fileName", "RP_FILE_NAME", "frozen-japan-pve-rp.zip")
val rpZipFile = layout.buildDirectory.file("resourcepack/$rpOutputFileName")
val rpSha1File = layout.buildDirectory.file("resourcepack/$rpOutputFileName.sha1")

val pythonExec: String by lazy {
    listOf("python3", "python").firstOrNull { candidate ->
        runCatching {
            val proc = ProcessBuilder(candidate, "--version")
                .redirectErrorStream(true)
                .start()
            proc.waitFor() == 0
        }.getOrDefault(false)
    } ?: "python3"
}

tasks.register<Exec>("validateResourcePack") {
    group = "resourcepack"
    description = "Validate resourcepack JSON/mcmeta syntax, references, codepoints, PNGs, and UiGlyphs.kt sync."
    workingDir = rootProject.projectDir
    environment("PYTHONDONTWRITEBYTECODE", "1")
    commandLine(pythonExec, rootProject.file("scripts/validate_rp.py").absolutePath)
}

tasks.register<Exec>("testResourcePackScripts") {
    group = "resourcepack"
    description = "Regression tests for the resource pack merge and validation scripts."
    workingDir = rootProject.projectDir
    environment("PYTHONUTF8", "1")
    environment("PYTHONDONTWRITEBYTECODE", "1")
    commandLine(pythonExec, "-m", "unittest", "discover", "-s", "scripts", "-p", "test_*.py")
}

// 前段の検証が失敗しても前回の配布 ZIP が残らないよう、何より先に消す。
tasks.register<Delete>("cleanPackagedResourcePack") {
    delete(rpZipFile, rpSha1File)
}
tasks.named("validateResourcePack") { mustRunAfter("cleanPackagedResourcePack") }
tasks.named("testResourcePackScripts") { mustRunAfter("cleanPackagedResourcePack") }
tasks.check { dependsOn("testResourcePackScripts") }

// BetterModel の生成パックは稼働中のサーバーが作る。場所は -PbettermodelPack=... か
// local.properties の bettermodel.pack で指定する（同じサーバーの bettermodel-refs.json が必要）。
val betterModelPack = providers.gradleProperty("bettermodelPack").orNull
    ?: localSetting("bettermodel.pack", "BETTERMODEL_PACK", "run/plugins/BetterModel/build.zip")
val betterModelRefs = providers.gradleProperty("bettermodelRefs").orNull
    ?: localSetting("bettermodel.refs", "BETTERMODEL_REFS")

val packageResourcePack = tasks.register<Exec>("packageResourcePack") {
    group = "resourcepack"
    description = "Merge resourcepack/ with the server's BetterModel pack, verify every reference, write ZIP and SHA-1."
    dependsOn("cleanPackagedResourcePack", "validateResourcePack", "testResourcePackScripts")
    workingDir = rootProject.projectDir
    environment("PYTHONUTF8", "1")
    environment("PYTHONDONTWRITEBYTECODE", "1")

    val arguments = mutableListOf(
        pythonExec, rootProject.file("scripts/merge_rp.py").absolutePath,
        "--bettermodel-pack", rootProject.file(betterModelPack).absolutePath,
        "--output", rpZipFile.get().asFile.absolutePath
    )
    if (betterModelRefs.isNotBlank()) {
        arguments += listOf("--refs", rootProject.file(betterModelRefs).absolutePath)
    }
    commandLine(arguments)
}

tasks.register<Zip>("packageUiResourcePack") {
    group = "resourcepack"
    description = "Development only: zip resourcepack/ without BetterModel models. Never distribute this."
    dependsOn("validateResourcePack")

    from(rootProject.file("resourcepack")) {
        exclude("glyph-overrides.json")
    }
    destinationDirectory.set(layout.buildDirectory.dir("resourcepack"))
    archiveFileName.set(rpOutputFileName.removeSuffix(".zip") + "-ui-only.zip")
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
}

tasks.register("deployResourcePack") {
    group = "deployment"
    description = "Validate, package, compute SHA-1, and upload the resource pack via FTP/FTPS."
    dependsOn(packageResourcePack)

    doLast {
        val zipFile = rpZipFile.get().asFile
        val sha1Out = rpSha1File.get().asFile
        val sha1 = sha1Out.readText(Charsets.UTF_8).trim()

        val host = localSetting("ftp.host", "FTP_HOST")
        val port = localSetting("ftp.port", "FTP_PORT", "21").toInt()
        val user = localSetting("ftp.user", "FTP_USER")
        val password = localSetting("ftp.password", "FTP_PASSWORD")
        val useTls = localSetting("ftp.tls", "FTP_TLS", "false").toBooleanStrictOrNull() ?: false
        val passive = localSetting("ftp.passive", "FTP_PASSIVE", "true").toBooleanStrictOrNull() ?: true
        val remoteDir = localSetting("ftp.remoteDir", "FTP_REMOTE_DIR", "/").trimEnd('/').ifEmpty { "/" }
        val remoteFileName = localSetting("rp.remoteFileName", "RP_REMOTE_FILE_NAME", zipFile.name)
        val uploadSha1 = localSetting("rp.uploadSha1", "RP_UPLOAD_SHA1", "true").toBooleanStrictOrNull() ?: true
        val publicUrl = localSetting("rp.publicUrl", "RP_PUBLIC_URL")

        require(host.isNotBlank() && user.isNotBlank() && password.isNotBlank()) {
            "FTP接続情報が未設定です。local.properties（ftp.host / ftp.user / ftp.password）または環境変数（FTP_HOST / FTP_USER / FTP_PASSWORD）を設定してください。"
        }

        val scheme = if (useTls) "ftps" else "ftp"
        val remoteZipPath = if (remoteDir == "/") "/$remoteFileName" else "$remoteDir/$remoteFileName"
        logger.lifecycle("Uploading ${zipFile.name} to $scheme://$user@$host:$port$remoteZipPath ...")

        val client: FTPClient = if (useTls) FTPSClient("TLS", false) else FTPClient()
        client.controlEncoding = "UTF-8"
        client.connectTimeout = 15_000
        client.defaultTimeout = 30_000

        try {
            client.connect(host, port)
            val reply = client.replyCode
            if (!FTPReply.isPositiveCompletion(reply)) {
                error("FTP接続に失敗しました: $host:$port (reply=${client.replyString.trim()})")
            }

            if (client is FTPSClient) {
                client.execPBSZ(0)
                client.execPROT("P")
            }

            if (!client.login(user, password)) {
                error("FTPログインに失敗しました: $user@$host (reply=${client.replyString.trim()})")
            }

            if (passive) {
                client.enterLocalPassiveMode()
            } else {
                client.enterLocalActiveMode()
            }

            if (!client.setFileType(FTP.BINARY_FILE_TYPE)) {
                error("FTPバイナリモード切替に失敗しました: (reply=${client.replyString.trim()})")
            }

            ensureFtpDirectory(client, remoteDir)
            uploadFtpAtomically(client, zipFile, remoteFileName)

            if (uploadSha1) {
                val remoteSha1Name = "$remoteFileName.sha1"
                uploadFtpAtomically(client, sha1Out, remoteSha1Name)
                logger.lifecycle("Uploaded SHA-1 sidecar: $remoteDir/$remoteSha1Name")
            }

            client.logout()
            logger.lifecycle("Resource pack deploy completed: $remoteZipPath (${zipFile.length()} bytes)")
            logger.lifecycle("resource-pack-sha1=$sha1")
            if (publicUrl.isNotBlank()) {
                logger.lifecycle("resource-pack=$publicUrl")
            }
        } finally {
            if (client.isConnected) {
                runCatching { client.disconnect() }
            }
        }
    }
}

tasks.register("deploy") {
    group = "deployment"
    description = "Build jar and upload it to the test Minecraft server via SFTP."
    dependsOn(tasks.named("jar"))

    val jarTask = tasks.named<Jar>("jar")
    doLast {
        val jarFile = jarTask.get().archiveFile.get().asFile
        val host = sftpSetting("sftp.host", "SFTP_HOST")
        val port = sftpSetting("sftp.port", "SFTP_PORT", "22").toInt()
        val user = sftpSetting("sftp.user", "SFTP_USER")
        val password = sftpSetting("sftp.password", "SFTP_PASSWORD")
        val keyPath = sftpSetting("sftp.keyPath", "SFTP_KEY_PATH")
        val remoteDir = sftpSetting("sftp.remoteDir", "SFTP_REMOTE_DIR", "/plugins").trimEnd('/')

        require(host.isNotBlank() && user.isNotBlank()) {
            "SFTP接続情報が未設定です。local.properties（または環境変数 SFTP_HOST / SFTP_USER）を設定してください。"
        }
        require(password.isNotBlank() || keyPath.isNotBlank()) {
            "SFTP認証情報が未設定です。local.properties に sftp.password または sftp.keyPath を設定してください。"
        }

        val remotePath = "$remoteDir/${jarFile.name}"
        logger.lifecycle("Uploading ${jarFile.name} to sftp://$user@$host:$port$remotePath ...")

        val jsch = JSch()
        if (keyPath.isNotBlank()) {
            jsch.addIdentity(keyPath)
        }

        val session = jsch.getSession(user, host, port)
        if (password.isNotBlank()) {
            session.setPassword(password)
        }
        session.setConfig("StrictHostKeyChecking", "no")
        session.connect(15_000)

        try {
            val channel = session.openChannel("sftp") as ChannelSftp
            channel.connect(15_000)
            try {
                // 起動中のJVMが開いているJARをインプレース上書きするとZIPオフセットが壊れ
                // onDisable時の遅延クラスロードでNoClassDefFoundErrorが発生するため、
                // 一時ファイルへアップロードしてからアトミック置換（新inodeへ切替）する。
                val tmpPath = "$remotePath.tmp"
                channel.put(jarFile.absolutePath, tmpPath, ChannelSftp.OVERWRITE)
                try {
                    channel.rename(tmpPath, remotePath)
                } catch (_: Exception) {
                    runCatching { channel.rm(remotePath) }
                    channel.rename(tmpPath, remotePath)
                }
                logger.lifecycle("Deploy completed: $remotePath (${jarFile.length()} bytes)")
            } finally {
                channel.disconnect()
            }
        } finally {
            session.disconnect()
        }
    }
}
