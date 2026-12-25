package jp.contest.winter.display

import io.papermc.paper.datacomponent.DataComponentTypes
import jp.contest.winter.api.PdcKeys
import net.kyori.adventure.key.Key
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.entity.Display
import org.bukkit.entity.ItemDisplay
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import org.bukkit.util.Transformation
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * 設置物の立体モデル（リソースパックの `assets/winter/items/prop/<name>.json`）を ItemDisplay 1体で表示する。
 *
 * モデルの原点は床の中心で、正面は Display の向き。大きさと床合わせはモデル側の `fixed` 表示設定に
 * 入っているため、呼び出し側は床の座標へ置くだけでよい。`config/models.yml` の `item-props: false`
 * で各 View は従来の BlockDisplay 表示へ戻る。
 */
object PropModels {
    @Volatile
    var enabled: Boolean = true

    fun key(name: String): Key = Key.key("winter", "prop/$name")

    fun item(name: String): ItemStack = ItemStack.of(Material.PAPER).apply {
        setData(DataComponentTypes.ITEM_MODEL, key(name))
    }

    fun spawn(
        location: Location,
        name: String,
        sessionId: String,
        transformation: Transformation = transform(),
        configure: (ItemDisplay) -> Unit = {}
    ): ItemDisplay {
        val level = location.clone().apply { pitch = 0f }
        return level.world.spawn(level, ItemDisplay::class.java) { display ->
            display.setItemStack(item(name))
            display.itemDisplayTransform = ItemDisplay.ItemDisplayTransform.FIXED
            display.billboard = Display.Billboard.FIXED
            display.transformation = transformation
            display.isPersistent = false
            display.persistentDataContainer.set(PdcKeys.SESSION_ID, PersistentDataType.STRING, sessionId)
            configure(display)
        }
    }

    fun transform(
        offset: Vector3f = Vector3f(),
        rotation: Quaternionf = Quaternionf(),
        scale: Vector3f = Vector3f(1f, 1f, 1f)
    ): Transformation = Transformation(offset, rotation, scale, Quaternionf())
}
