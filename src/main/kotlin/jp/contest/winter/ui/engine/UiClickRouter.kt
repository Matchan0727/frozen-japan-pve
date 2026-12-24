package jp.contest.winter.ui.engine

import jp.contest.winter.api.GamePhase
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.SkillId
import jp.contest.winter.combat.AllySummonBalance
import jp.contest.winter.combat.AllySummonService
import jp.contest.winter.combat.AllyType
import jp.contest.winter.core.SessionServiceImpl
import jp.contest.winter.skill.SkillServiceImpl
import jp.contest.winter.temp.TemperatureServiceImpl
import jp.contest.winter.world.BaseDefenseServiceImpl
import net.kyori.adventure.text.Component
import org.bukkit.GameMode
import org.bukkit.Sound
import org.bukkit.entity.Player
import java.util.WeakHashMap
import kotlin.time.Duration.Companion.minutes
import kotlin.math.roundToInt

internal class UiClickRouter(
    private val session: () -> SessionServiceImpl,
    private val base: () -> BaseDefenseServiceImpl,
    private val temp: () -> TemperatureServiceImpl,
    private val skill: () -> SkillServiceImpl,
    private val allies: () -> AllySummonService,
    private val details: (Player, String) -> Unit
) {
    private data class View(val screen: String, val session: String, val selected: String, val expires: Long,
        val commandId: String = screen, val handle: ((Player, String) -> Unit)? = null)
    private val views = WeakHashMap<Player, View>()
    private val shaders = WeakHashMap<Player, Boolean>()

    companion object {
        fun allowed(permission: Boolean, active: Boolean, participant: Boolean, frozen: Boolean) =
            permission && active && participant && !frozen

        fun enough(counts: Map<ItemId, Int>, cost: Map<ItemId, Int>) =
            cost.all { (id, n) -> n > 0 && (counts[id] ?: 0) >= n }

        private val points = mapOf(ItemId.FIREWOOD to 2, ItemId.SCRAP to 2, ItemId.REPAIR_KIT to 5)
    }

    fun forget(player: Player) {
        views.remove(player)
        shaders.remove(player)
    }

    fun show(player: Player, id: String, title: String, fields: List<Overlay>,
             tips: Map<String, String> = emptyMap(), selectedAction: String? = null,
             handle: (Player, String) -> Unit) {
        if (!player.isOnline || !player.hasPermission("winter.ui")) return
        val commandId = id + "_" + java.util.UUID.randomUUID()
        val screen = screens.getValue(id).withSelection(selectedAction).copy(id = commandId)
        views[player] = View(id, session().sessionId, "", System.nanoTime() + 5.minutes.inWholeNanoseconds,
            commandId, handle)
        player.showDialog(CanvasDialogBuilder.build(screen, fields, tips, shaders[player] != false, title))
    }

    fun shader(player: Player, enabled: Boolean) {
        shaders[player] = enabled
        player.sendMessage("固定ホバーを" + if (enabled) "有効にしました。" else "無効にしました。")
    }

    fun open(p: Player, id: String, selected: String = "repair_kit", feedback: String = "", notifyChat: Boolean = true) {
        if (!p.isOnline || !p.hasPermission("winter.ui")) return
        val screen = screens.getValue(id).withSelection(if (id == "craft") "pick_$selected" else null)
        val counts = skill().buildInventoryItemCounts(p)
        fun count(item: ItemId) = counts[item] ?: 0
        val fields = mutableListOf<Overlay>()
        val tips = mutableMapOf<String, String>()
        fun stats(vararg values: Number) {
            values.forEachIndexed { i, n -> fields += Overlay(5 + i * 2, 84, n.toString()) }
        }
        when (id) {
            "base" -> with(base()) {
                stats(hearthHp.roundToInt(), hearthMaxHp.roundToInt(), repairMaterialPool,
                    getBrokenBlocks().size, hearthUpgradeLevel)
            }
            "cold" -> with(temp().diagnose(p)) {
                stats(bodyTemp.roundToInt(), ambientTempC.roundToInt(), effectiveTempC.roundToInt(),
                    deficitC.roundToInt(), temp().getPlayerResistance(p).armorBonusC.roundToInt())
            }
            "ally" -> {
                val (snow, dog) = allies().getActiveCounts()
                stats(snow, dog, count(ItemId.FIREWOOD), count(ItemId.SCRAP), count(ItemId.FRESH_MOCHI))
                for ((key, type) in mapOf("snow" to AllyType.SNOWMAN, "dog" to AllyType.DOG)) {
                    tips[key] = AllySummonBalance.costFor(type).entries.joinToString("  ") { (item, need) ->
                        "${item.displayName} ${count(item)}/$need"
                    }
                }
            }
            "craft" -> {
                val recipes = skill().getRecipes().associateBy { it.id }
                for (b in screen.buttons.filter { it.hover != null }) {
                    val r = recipes[b.hover] ?: continue
                    tips[b.id] = b.label + "\n" + r.description + "\n" +
                        r.ingredients.entries.joinToString("  ") { (item, n) -> "${item.displayName} ×$n" }
                    if (b.hover != selected) continue
                    fields += Overlay(5, 17, b.label)
                    fields += Overlay(7, 17, if (r.requiredSkill == SkillId.TECH) "技術${r.requiredLevel}" else "鍋で調理")
                    r.ingredients.entries.take(3).forEachIndexed { i, (item, n) ->
                        fields += Overlay(8 + i * 2, 17, item.displayName)
                        fields += Overlay(8 + i * 2, 90, "${count(item)}/$n")
                    }
                }
                fields += Overlay(14, 38, skill().getSkillLevel(p.uniqueId, SkillId.TECH).toString())
                fields += Overlay(14, 57, count(ItemId.FIREWOOD).toString())
                fields += Overlay(14, 108, count(ItemId.SCRAP).toString())
            }
        }
        views[p] = View(id, session().sessionId, selected, System.nanoTime() + 5.minutes.inWholeNanoseconds)
        if (notifyChat && feedback.isNotBlank()) p.sendMessage(Component.text(feedback))
        p.showDialog(CanvasDialogBuilder.build(screen, fields, tips, shaders[p] != false,
            feedback.ifBlank { "冬囲い工房　❄　クラフトと拠点管理" }))
    }

    // Brigadier のプレイヤーコマンドからメインスレッドで呼び出す。
    fun click(p: Player, id: String, action: String) {
        val view = views[p] ?: return
        val game = session()
        if (!p.isOnline || !p.hasPermission("winter.ui") || id != view.commandId ||
            game.sessionId != view.session || System.nanoTime() > view.expires) return
        val button = screens[view.screen]?.buttons?.singleOrNull { it.id == action } ?: return
        views.remove(p)
        p.playSound(p.location, Sound.UI_BUTTON_CLICK, 0.5f, 1.2f)
        view.handle?.let { return it(p, action) }
        when {
            action in screens -> return open(p, action, view.selected)
            button.hover != null -> return open(p, id, button.hover)
            action == "refresh" -> return open(p, id, view.selected)
            action == "details" && id == "cold" -> return details(p, id)
        }
        if (!allowed(p.hasPermission("winter.ui") && !p.isDead && p.gameMode != GameMode.SPECTATOR,
                game.phase == GamePhase.ACTIVE, p.uniqueId in game.getParticipants(), temp().isFrozen(p.uniqueId))) {
            return open(p, id, view.selected, "試合中の氷漬けでない参加者のみ操作できます")
        }
        val service = skill()
        val counts = service.buildInventoryItemCounts(p)
        var notifyChat = true
        val message = when (action) {
            "details", "recipes" -> return details(p, if (action == "recipes") "craft" else id)
            "execute" -> {
                val recipe = service.getRecipes(SkillId.TECH).singleOrNull { it.id == view.selected }
                when {
                    view.selected == "roasted_mochi" -> return details(p, "craft")
                    recipe == null -> "レシピが見つかりません"
                    !enough(counts, recipe.ingredients) -> "必要素材が不足しています"
                    else -> service.craftTechRecipe(p, recipe.id).message
                }
            }
            "deposit" -> {
                val materials = counts.filterKeys { it in points }
                if (materials.isEmpty()) "納品できる資材がありません"
                else {
                    var delivered = 0
                    for ((item, n) in materials) {
                        if (service.consumeItem(p, item, n)) delivered += points.getValue(item) * n
                    }
                    if (delivered > 0) base().addRepairMaterial(delivered, p.uniqueId)
                    "修復資材 ＋$delivered"
                }
            }
            "snow", "dog" -> {
                val type = if (action == "snow") AllyType.SNOWMAN else AllyType.DOG
                if (!enough(counts, AllySummonBalance.costFor(type))) "召喚素材が不足しています"
                else {
                    // AllySummonService 側で詳細メッセージをチャット送信するため重複を避ける
                    notifyChat = false
                    if (allies().trySummonWithMaterials(p, type, p.location)) "召喚しました"
                    else "召喚できませんでした"
                }
            }
            else -> return
        }
        open(p, id, view.selected, message, notifyChat)
    }
}
