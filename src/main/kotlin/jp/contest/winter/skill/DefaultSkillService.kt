package jp.contest.winter.skill

import io.papermc.paper.datacomponent.DataComponentTypes
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.PdcKeys
import jp.contest.winter.api.RecipeEntry
import jp.contest.winter.api.SkillId
import jp.contest.winter.api.SkillProgress
import jp.contest.winter.api.SkillService
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType
import java.util.UUID

/**
 * 料理/技術スキル・DataComponentアイテム生成/識別の最小スタブ。
 */
class DefaultSkillService : SkillService {

    private val mm = MiniMessage.miniMessage()
    private val progressMap = mutableMapOf<Pair<UUID, SkillId>, SkillProgress>()

    override fun getSkillLevel(playerId: UUID, skillId: SkillId): Int =
        getSkillProgress(playerId, skillId).level

    override fun getSkillProgress(playerId: UUID, skillId: SkillId): SkillProgress =
        progressMap[playerId to skillId] ?: SkillExpLogic.defaultProgress(skillId)

    override fun addSkillExp(player: Player, skillId: SkillId, amount: Int): SkillProgress {
        val current = getSkillProgress(player.uniqueId, skillId)
        val (updated, _) = SkillExpLogic.addExp(current, amount)
        progressMap[player.uniqueId to skillId] = updated
        return updated
    }

    override fun createItem(itemId: ItemId, amount: Int, qualityTier: Int): ItemStack {
        val stack = ItemStack.of(itemId.baseMaterial)
        stack.amount = amount.coerceIn(1, 64)
        stack.setData(
            DataComponentTypes.CUSTOM_NAME,
            mm.deserialize("<aqua>${itemId.displayName}</aqua>")
        )
        stack.editPersistentDataContainer { pdc ->
            pdc.set(PdcKeys.ITEM_ID, PersistentDataType.STRING, itemId.key)
        }
        return stack
    }

    override fun identifyItem(itemStack: ItemStack?): ItemId? {
        if (itemStack == null || itemStack.type.isAir) return null
        val key = itemStack.persistentDataContainer.get(PdcKeys.ITEM_ID, PersistentDataType.STRING)
        return ItemId.fromKey(key)
    }

    override fun getRecipes(skillId: SkillId?): List<RecipeEntry> = emptyList()

    override fun resetAllSkills() {
        progressMap.clear()
    }
}
