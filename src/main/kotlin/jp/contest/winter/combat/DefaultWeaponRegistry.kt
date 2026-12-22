package jp.contest.winter.combat

import jp.contest.winter.api.ItemId
import jp.contest.winter.api.SkillService
import jp.contest.winter.api.WeaponHandler
import jp.contest.winter.api.WeaponRegistry
import org.bukkit.entity.Player

/**
 * 武器ハンドラ登録・解決レジストリ。
 * 新しい武器を追加する際は [WeaponHandler] を実装し `register(...)` で登録する。
 */
class DefaultWeaponRegistry(
    private val skillService: SkillService
) : WeaponRegistry {

    private val handlers = linkedMapOf<ItemId, WeaponHandler>()

    override fun register(handler: WeaponHandler) {
        handlers[handler.weaponItemId] = handler
    }

    override fun unregister(weaponItemId: ItemId) {
        handlers.remove(weaponItemId)
    }

    override fun getHandler(weaponItemId: ItemId): WeaponHandler? = handlers[weaponItemId]

    override fun resolveHeldWeapon(player: Player): WeaponHandler? {
        val heldItem = player.inventory.itemInMainHand
        val itemId = skillService.identifyItem(heldItem) ?: return null
        return handlers[itemId]
    }

    override fun getAll(): Collection<WeaponHandler> = handlers.values.toList()
}
