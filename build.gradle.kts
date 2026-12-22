import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import java.util.Properties

buildscript {
    repositories {
        mavenCentral()
    }
    dependencies {
        classpath("com.github.mwiede:jsch:0.2.23")
    }
}

plugins {
    kotlin("jvm") version "2.5.0"
}

group = "jp.contest.winter"
version = "0.1.0-SNAPSHOT"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.3.build.+")
    testImplementation("io.papermc.paper:paper-api:26.3.build.+")
    testImplementation("org.junit.jupiter:junit-jupiter:5.12.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher:1.12.2")
}

tasks.test {
    useJUnitPlatform()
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

fun sftpSetting(propKey: String, envKey: String, default: String = ""): String =
    localProps.getProperty(propKey)?.takeIf { it.isNotBlank() }
        ?: System.getenv(envKey)?.takeIf { it.isNotBlank() }
        ?: default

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
                channel.put(jarFile.absolutePath, remotePath, ChannelSftp.OVERWRITE)
                logger.lifecycle("Deploy completed: $remotePath (${jarFile.length()} bytes)")
            } finally {
                channel.disconnect()
            }
        } finally {
            session.disconnect()
        }
    }
}
