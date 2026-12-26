package jp.contest.winter.ui.engine

import jp.contest.winter.api.GamePhase
import jp.contest.winter.ui.dialog.DialogLayout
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
    private val heights = WeakHashMap<Player, Int>()
    private val shaders = WeakHashMap<Player, Boolean>()

    companion object {
        fun allowed(permission: Boolean, active: Boolean, participant: Boolean, frozen: Boolean) =
            permission && active && participant && !frozen

        fun enough(counts: Map<ItemId, Int>, cost: Map<ItemId, Int>) =
            cost.all { (id, n) -> n > 0 && (counts[id] ?: 0) >= n }

        internal val upgradeCost = mapOf(
            ItemId.FIREWOOD to DialogLayout.HEARTH_UPGRADE_FIREWOOD_COST,
            ItemId.SCRAP to DialogLayout.HEARTH_UPGRADE_SCRAP_COST
        )

        internal fun upgradeMaterials(counts: Map<ItemId, Int>): String =
            "強化素材 (所持/必要)　" + upgradeCost.entries.joinToString("　") { (item, need) ->
                "${item.displayName} ${counts[item] ?: 0}/$need"
            }

        // 全素材を確認してから同一メインスレッドで消費する。
        internal fun payUpgrade(counts: Map<ItemId, Int>, consume: (ItemId, Int) -> Boolean): Boolean =
            enough(counts, upgradeCost) && upgradeCost.all { (item, n) -> consume(item, n) }

        private val points = mapOf(ItemId.FIREWOOD to 2, ItemId.SCRAP to 2, ItemId.REPAIR_KIT to 5)
    }

    private fun plainHearthDelivery(player: Player, binchotanOnly: Boolean = false): String {
        val message = jp.contest.winter.ui.dialog.BaseDashboardDialog
            .deliverAllMatchingFromInventory(player, base(), skill(), binchotanOnly)
        return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
            .serialize(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(message))
    }

    fun forget(player: Player) {
        views.remove(player)
        shaders.remove(player)
        heights.remove(player)
    }

    fun show(player: Player, id: String, title: String, fields: List<Overlay>,
             tips: Map<String, String> = emptyMap(), selectedAction: String? = null,
             handle: (Player, String) -> Unit) {
        if (!player.isOnline || !player.hasPermission("winter.ui")) return
        val commandId = id + "_" + java.util.UUID.randomUUID()
        val screen = screens.getValue(id).withSelection(selectedAction).copy(id = commandId)
        views[player] = View(id, session().sessionId, "", System.nanoTime() + 5.minutes.inWholeNanoseconds,
            commandId, handle)
        player.showDialog(CanvasDialogBuilder.build(screen, fields, tips, shaders[player] != false, title,
            heights[player] ?: 480, keepOpen = id in setOf("lobby", "frozen_sos", "gallery")))
    }

    fun height(player: Player, pixels: Int) {
        heights[player] = pixels
        player.sendMessage("次に開くメニューから GUI 高さ ${pixels}px に合わせます。")
    }

    fun shader(player: Player, enabled: Boolean) {
        shaders[player] = enabled
        player.sendMessage("固定ホバーを" + if (enabled) "有効にしました。" else "無効にしました。")
    }

    fun open(p: Player, id: String, selected: String = "", feedback: String = "", notifyChat: Boolean = true) {
        if (!p.isOnline || !p.hasPermission("winter.ui")) return
        val template = screens.getValue(id)
        val choice = template.buttons.firstOrNull { it.hover == selected }
            ?: template.buttons.firstOrNull { it.hover == "mochi_launcher" }
            ?: template.buttons.firstOrNull { it.hover != null }
        val screen = template.withSelection(choice?.id)
        val counts = skill().buildInventoryItemCounts(p)
        fun count(item: ItemId) = counts[item] ?: 0
        val fields = mutableListOf<Overlay>()
        val tips = mutableMapOf<String, String>()
        fun materials(cost: Map<ItemId, Int>) {
            cost.entries.take(3).forEachIndexed { i, (item, need) ->
                val have = count(item)
                val ok = have >= need
                fields += screen.field("material$i", item.displayName)
                val check = if (ok) "✓" else ""
                fields += screen.field("count$i", "$check$have/$need", if (ok) 0x238452 else 0xC04021)
            }
            fields += screen.field("stock", "${count(ItemId.FIREWOOD)}/${count(ItemId.SCRAP)}")
        }
        when (id) {
            "base" -> with(base()) {
                val sleep = session().getSleepStatus()
                val levelSpec = currentLevelSpec
                val nextCosts = getRequiredCostsForNextLevel()
                val progressText = if (nextCosts.isEmpty()) {
                    if (levelSpec.townWideColdImmunity) "Lv.${levelSpec.level} 町全域・完全防寒中"
                    else "Lv.${levelSpec.level} 最大強化"
                } else {
                    val done = hearthUpgradeTracker.getDeliveredSnapshot()
                    "次Lv.${levelSpec.level + 1} " + nextCosts.entries.joinToString(" ") { (cat, req) ->
                        "${cat.displayName}${done[cat] ?: 0}/$req"
                    }
                }
                fields += screen.field("hp", "${hearthHp.roundToInt()}/${hearthMaxHp.roundToInt()}")
                fields += screen.field("ambient", "${temp().diagnose(p).ambientTempC.roundToInt()}℃")
                fields += screen.field("pool", repairMaterialPool.toString())
                fields += screen.field("sleep", "${sleep.sleepingCount}/${sleep.requiredCount}")
                fields += screen.field("upgradeCost", progressText)
                tips["upgrade"] = "大囲炉裏 Lv.${levelSpec.level} ${levelSpec.displayName}\n$progressText"
                tips["deposit"] = "薪・スクラップ・応急修復材を修復資材へ納品。備長炭は大囲炉裏へ納品"
            }
            "cold" -> with(temp().diagnose(p)) {
                val r = temp().getPlayerResistance(p)
                val townImmune = temp().isTownWideColdImmunityActive(p.location)
                val hearthLv = base().currentHearthLevel
                val values = listOf(effectiveTempC, r.baseResistanceC, r.armorBonusC, r.foodBuffBonusC,
                    r.offhandBonusC + r.huddleBonusC + r.vehicleBonusC + r.blessingBonusC)
                val caveLayer = temp().caveClimateAt(p.location)?.layer?.displayName
                val warmerSeconds = temp().handWarmerSeconds(p.uniqueId)
                val status = listOfNotNull(
                    caveLayer?.let { "洞窟・$it" },
                    "カイロ +${r.handWarmerBonusC.roundToInt()}℃ 残${warmerSeconds}秒".takeIf { warmerSeconds > 0 }
                ).joinToString("　")
                if (status.isNotBlank()) {
                    val line = screen.field("advice", status, 0x693C89)
                    fields += line.copy(row = line.row - 1)
                }
                values.forEachIndexed { i, value ->
                    val bar = screen.slots.getValue("bar$i")
                    val step = (kotlin.math.abs(value) / 2.0).roundToInt().coerceIn(0, 20)
                    fields += Overlay(bar.y / 9, bar.x, part = "heat_$step")
                    fields += screen.field("stat$i", "${value.roundToInt()}℃")
                }
                val advice = when {
                    townImmune -> "大囲炉裏 Lv.$hearthLv（町全域・完全防寒中）"
                    deficitC >= 14 -> "極上鍋か防寒着 T2 を用意"
                    deficitC >= 8 -> "豚汁かおでんを食べよう"
                    deficitC > 0 -> "囲炉裏で暖まろう"
                    else -> "耐寒力は十分です（囲炉裏Lv.$hearthLv）"
                }
                fields += if (!townImmune && deficitC > 0) screen.field("advice",
                    "${kotlin.math.ceil(deficitC).toInt()}℃不足　$advice", 0xC04021)
                else screen.field("advice", advice, 0x238452)
            }
            "ally" -> {
                val (snow, dog) = allies().getActiveCounts()
                fields += screen.field("active", "雪 $snow/${AllySummonBalance.MAX_SNOWMEN} 犬 $dog/${AllySummonBalance.MAX_DOGS}")
                for ((key, type) in mapOf("snow" to AllyType.SNOWMAN, "dog" to AllyType.DOG)) {
                    val cost = AllySummonBalance.costFor(type)
                    tips["select_$key"] = cost.entries.joinToString("  ") { (item, need) ->
                        "${item.displayName} ${count(item)}/$need"
                    }
                    if (key == choice?.hover) materials(cost)
                }
                tips["details"] = "必要素材・キット作成"
            }
            "craft" -> {
                tips["recipes"] = "全レシピ・携帯カイロ・応急修復材・雪上軽トラ"
                val recipes = skill().getRecipes().associateBy { it.id }
                for (b in screen.buttons.filter { it.hover != null }) {
                    val r = recipes[b.hover] ?: continue
                    tips[b.id] = b.label + "\n" + r.description + "\n" +
                        r.ingredients.entries.joinToString("  ") { (item, n) -> "${item.displayName} ×$n" }
                    if (b != choice) continue
                    fields += screen.field("level", "Lv${skill().getSkillLevel(p.uniqueId, r.requiredSkill)}/${r.requiredLevel}")
                    materials(r.ingredients)
                    if (r.requiredSkill == SkillId.COOKING) tips["execute"] = "大鍋の調理レシピを開く"
                }
            }
        }
        views[p] = View(id, session().sessionId, choice?.hover ?: selected, System.nanoTime() + 5.minutes.inWholeNanoseconds)
        if (notifyChat && feedback.isNotBlank()) p.sendMessage(Component.text(feedback))
        p.showDialog(CanvasDialogBuilder.build(screen, fields, tips, shaders[p] != false,
            feedback.ifBlank { "冬囲い工房" }, heights[p] ?: 480, keepOpen = true))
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
        view.handle?.let { handle ->
            handle(p, action)
            // 次画面のない操作だけ閉じる。設定入力は標準 Dialog に引き継ぐ。
            if (view.screen in setOf("lobby", "frozen_sos") &&
                action != "custom" && p !in views) p.closeDialog()
            return
        }
        when {
            action == "close" -> return p.closeDialog()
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
                val recipe = service.getRecipes().singleOrNull { it.id == view.selected }
                when {
                    recipe?.requiredSkill == SkillId.COOKING -> return details(p, "craft")
                    recipe == null -> "レシピが見つかりません"
                    !enough(counts, recipe.ingredients) -> "必要素材が不足しています"
                    else -> service.craftTechRecipe(p, recipe.id).message
                }
            }
            "deposit" -> {
                val materials = counts.filterKeys { it in points }
                var delivered = 0
                for ((item, n) in materials) {
                    if (service.consumeItem(p, item, n)) delivered += points.getValue(item) * n
                }
                if (delivered > 0) base().addRepairMaterial(delivered, p.uniqueId)
                val charcoal = plainHearthDelivery(p, binchotanOnly = true)
                listOfNotNull("修復資材 ＋$delivered".takeIf { delivered > 0 }, charcoal.takeIf { it.isNotBlank() })
                    .joinToString("　").ifBlank { "納品できる資材がありません" }
            }
            "upgrade" -> plainHearthDelivery(p)
            "summon" -> {
                val type = if (view.selected == "snow") AllyType.SNOWMAN else AllyType.DOG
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
