package jp.contest.winter.combat

import jp.contest.winter.api.ItemId

/** 両手持ち武器の判定。該当アイテムを利き手に持つ間はオフハンドを使えない。 */
object TwoHandedLogic {
    fun isTwoHanded(itemId: ItemId?): Boolean = itemId == ItemId.MOCHI_LAUNCHER
}

