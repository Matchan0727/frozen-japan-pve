package jp.contest.winter.skill

import io.papermc.paper.datacomponent.DataComponentTypes
import io.papermc.paper.datacomponent.item.CustomModelData
import net.kyori.adventure.key.Key
import org.bukkit.inventory.ItemStack

/**
 * 独自アイテムの見た目の指定。
 * リソースパックは custom_model_data の文字列 "winter:<id>" で専用モデルに切り替える。
 * パックを適用していないプレイヤーには、元のバニラアイテムの見た目がそのまま表示される。
 */
object ItemLooks {

    fun apply(stack: ItemStack, id: String) {
        stack.setData(
            DataComponentTypes.CUSTOM_MODEL_DATA,
            CustomModelData.customModelData().addString("winter:$id").build()
        )
    }

    /** 装備したときの見た目（assets/winter/equipment/<asset>.json）。装備枠や装備音は元のまま。 */
    fun applyWornAsset(stack: ItemStack, asset: String) {
        val equippable = stack.getData(DataComponentTypes.EQUIPPABLE) ?: return
        stack.setData(
            DataComponentTypes.EQUIPPABLE,
            equippable.toBuilder().assetId(Key.key("winter", asset)).build()
        )
    }
}
