package jp.contest.winter.core

import io.papermc.paper.command.brigadier.CommandSourceStack
import org.bukkit.permissions.Permissible

/**
 * プラグインのコマンド・機能で使用するパーミッションノード定数。
 * paper-plugin.yml の permissions 定義と同期して管理する。
 */
object WinterPermissions {
    const val UI = "winter.ui"
    const val RESULT = "winter.result"
    const val LOBBY = "winter.lobby"
    const val RP_APPLY = "winter.rp.apply"
    const val ADMIN = "winter.admin"

    fun hasAdmin(sender: Permissible): Boolean = sender.hasPermission(ADMIN)
    fun hasAdmin(source: CommandSourceStack): Boolean = hasAdmin(source.sender)
}
