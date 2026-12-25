package jp.contest.winter.combat

import jp.contest.winter.api.ItemId
import org.bukkit.entity.Player
import java.util.UUID

/** 両手持ち武器の判定。該当アイテムを利き手に持つ間はオフハンドを使えない。 */
object TwoHandedLogic {
    fun isTwoHanded(itemId: ItemId?): Boolean = itemId == ItemId.MOCHI_LAUNCHER
}

/** 両手持ちの構えを周囲に見せる表示。モデルプラグインが無い環境では使わない。 */
interface TwoHandedPose {
    fun show(player: Player)
    fun hide(playerId: UUID)
    fun fire(player: Player)
    fun close()
}
