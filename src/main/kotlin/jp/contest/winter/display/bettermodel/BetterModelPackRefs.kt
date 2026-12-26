package jp.contest.winter.display.bettermodel

import com.google.gson.GsonBuilder
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest

/** 稼働中の BetterModel が生成したパックと、サーバーがクライアントへ送るアイテムモデル ID。 */
data class GeneratedPack(
    val betterModelVersion: String,
    /** 生成 ZIP。pack-type がフォルダーの場合や未生成の場合は null。 */
    val zip: File?,
    /** モデル ID → 各部位の item_model。 */
    val itemModels: Map<String, Set<String>>
)

/**
 * 配布パックの照合用マニフェスト（`bettermodel-refs.json`）を書き出す。
 *
 * BetterModel はバージョンやモデルが変わると item_model の ID を作り直すため、古い生成物を配ると
 * 紫と黒の欠損モデルになる。`scripts/merge_rp.py` はこのファイルで「サーバーが要求する ID が
 * 配布 ZIP に全部あるか」「同じ生成 ZIP・同じ bbmodel から作られたか」を確認する。
 */
object BetterModelPackRefs {
    const val FILE_NAME = "bettermodel-refs.json"

    @Synchronized
    fun write(target: File, pack: GeneratedPack, modelsDirectory: File) {
        val json = GsonBuilder().setPrettyPrinting().serializeNulls().create().toJson(
            linkedMapOf(
                "betterModelVersion" to pack.betterModelVersion,
                "packSha1" to pack.zip?.takeIf(File::isFile)?.let { digest(it, "SHA-1") },
                "models" to pack.itemModels.toSortedMap().mapValues { (id, items) ->
                    val source = modelsDirectory.resolve("$id.bbmodel")
                    linkedMapOf(
                        "sourceSha256" to source.takeIf(File::isFile)?.let { digest(it, "SHA-256") },
                        "items" to items.sorted()
                    )
                }
            )
        )
        target.absoluteFile.parentFile.mkdirs()
        val temporary = File(target.absoluteFile.parentFile, "${target.name}.tmp")
        temporary.writeText(json + "\n", Charsets.UTF_8)
        Files.move(temporary.toPath(), target.toPath(), REPLACE_EXISTING)
    }

    private fun digest(file: File, algorithm: String): String =
        MessageDigest.getInstance(algorithm).digest(file.readBytes()).joinToString("") { "%02x".format(it) }
}
