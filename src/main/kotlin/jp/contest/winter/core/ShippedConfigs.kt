package jp.contest.winter.core

import org.bukkit.plugin.java.JavaPlugin
import java.io.IOException
import java.security.MessageDigest

/**
 * 過去に配布した設定ファイルが未編集のまま残っているサーバーを、新しい既定値へ更新する。
 * 一文字でも編集されたファイルには触れない。配布ファイルを変更したら、変更前のハッシュをここへ追加する
 * （改行を LF にそろえた SHA-256。`git show <commit>:<path> | tr -d '\r' | sha256sum`）。
 */
internal object ShippedConfigs {
    internal val previous: Map<String, Set<String>> = mapOf(
        "config/recipes.yml" to setOf(
            "3991780e4592fff41fe09a503127c9ae1e330c46517d7dce8c20a7f53444fcc5",
            "4df61121994cca7f28c29e941fd8ea32df4e753ae1eb6f4ffddc45f010afba4c",
            "508d26da6cdac732a6f9dfa675e99959189e042b74d274c96742e0ad14033423",
            "97476927a13ceb54f317714b5cb0c16f55a9fb9f60a6a597ebf9ff681f00a3cb",
            "974852f647983f3bc4826a47ab1e635046cc39390c989505cf9575302b46b279",
            "c70123b46896100150b04867c23f934555dff75b8b2dda3d2ed1c5fc192b0141",
            "d76c8069e00c802c51a1486034c64c327ca4c0473659e376af9a4e2f34e09894",
            "d7ab7f8d369445cd020460fa894c47748542a9870df501ec366af988671a876d",
            "e16ff89f8310b79b8bed939d90f2fca1023cac51107d2b9868b818e566fd516c",
            "f298f8c2215a68ee968249465366ecd048dc57c870ac8739916eafce5f6044f5"
        ),
        "config/combat.yml" to setOf(
            "3ed60280e7de94b70e225f47d6306448b4770045d44bc185d3de431774a0bc30",
            "8d7ec3f8cfbad0e294fe31bf6a3b50341154b53e0f1d6197fa2e59bab2adb5ed",
            "9c57ee8b58380a0c552c180ec4780777fa1363951d297b965366d3b7a51ed4c0"
        ),
        "config/shrine.yml" to setOf(
            "9877ee943f774f5079f24e80097d196661a2452800b9896603bc70ca57841989"
        )
    )

    /** 有効化・再読み込みのときだけ呼ぶ。更新した場合は true。 */
    fun refresh(plugin: JavaPlugin, path: String): Boolean {
        val file = plugin.dataFolder.resolve(path)
        return try {
            if (!file.isFile || !isUneditedPrevious(path, file.readText())) return false
            val bundled = plugin.getResource(path) ?: return false
            bundled.use { input -> file.outputStream().use(input::copyTo) }
            plugin.logger.info("$path は以前の配布版から未編集のため、新しい既定値に更新しました。")
            true
        } catch (e: IOException) {
            plugin.logger.warning("$path を新しい既定値に更新できませんでした: ${e.message}")
            false
        }
    }

    internal fun isUneditedPrevious(path: String, text: String): Boolean = hash(text) in previous[path].orEmpty()

    internal fun hash(text: String): String = MessageDigest.getInstance("SHA-256")
        .digest(text.replace("\r", "").toByteArray()).joinToString("") { "%02x".format(it) }
}
