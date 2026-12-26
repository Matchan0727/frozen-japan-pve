package jp.contest.winter.ui.dialog

import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.body.DialogBody
import io.papermc.paper.registry.data.dialog.type.DialogType
import jp.contest.winter.api.GamePhase
import jp.contest.winter.api.ItemCategory
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.RecipeEntry
import jp.contest.winter.api.SessionService
import jp.contest.winter.api.SkillId
import jp.contest.winter.api.TemperatureService
import jp.contest.winter.skill.CraftCheckResult
import jp.contest.winter.skill.CraftingLogic
import jp.contest.winter.skill.ExtendedRecipeEntry
import jp.contest.winter.skill.FoodEffects
import jp.contest.winter.skill.SkillServiceImpl
import jp.contest.winter.ui.engine.CanvasDialogBuilder
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.GameMode
import org.bukkit.Sound
import org.bukkit.entity.Player

enum class CraftCategoryFilter(val label: String) {
    ALL("すべて"),
    EQUIPMENT("装備・兵器"),
    CONSUMABLE("消耗品・弾薬")
}

data class CraftIngredientLine(
    val itemId: ItemId,
    val have: Int,
    val required: Int
) {
    val satisfied: Boolean get() = have >= required
}

data class CraftCardView(
    val extended: ExtendedRecipeEntry,
    val playerSkillLevel: Int,
    val levelSatisfied: Boolean,
    val status: CraftCheckResult,
    val statusLabel: String,
    val ingredients: List<CraftIngredientLine>
)

data class CraftPageSnapshot(
    val filter: CraftCategoryFilter,
    val currentPage: Int,
    val totalPages: Int,
    val totalFilteredRecipes: Int,
    val countByFilter: Map<CraftCategoryFilter, Int>,
    val cards: List<CraftCardView>
)

/**
 * クラフト画面のレシピ抽出・カテゴリ分類・ページ分割の純粋ロジック（JUnit 5 単体テスト対象）。
 */
object CraftScreenLogic {
    const val PAGE_SIZE = 6

    private val equipmentTools = setOf(
        ItemId.KOTATSU_TRAP,
        ItemId.KARAKURI_SNOWMAN_KIT,
        ItemId.RESCUE_DOG_WHISTLE,
        ItemId.SNOW_VEHICLE
    )

    fun isWorkshopCraftable(entry: RecipeEntry): Boolean =
        entry.requiredSkill == SkillId.TECH ||
            (entry.resultItem.category != ItemCategory.FOOD && FoodEffects[entry.resultItem] == null)

    fun categoryOf(entry: RecipeEntry): CraftCategoryFilter =
        if (entry.resultItem.category == ItemCategory.WEAPON ||
            entry.resultItem.category == ItemCategory.ARMOR ||
            entry.resultItem in equipmentTools
        ) {
            CraftCategoryFilter.EQUIPMENT
        } else {
            CraftCategoryFilter.CONSUMABLE
        }

    fun collectRecipes(
        allRecipes: List<ExtendedRecipeEntry>,
        filter: CraftCategoryFilter = CraftCategoryFilter.ALL
    ): List<ExtendedRecipeEntry> {
        val craftable = allRecipes.filter { isWorkshopCraftable(it.entry) }
        val ordered = craftable.filter { it.entry.requiredSkill == SkillId.TECH } +
            craftable.filter { it.entry.requiredSkill != SkillId.TECH }
        return if (filter == CraftCategoryFilter.ALL) {
            ordered
        } else {
            ordered.filter { categoryOf(it.entry) == filter }
        }
    }

    fun buildPage(
        allRecipes: List<ExtendedRecipeEntry>,
        filter: CraftCategoryFilter = CraftCategoryFilter.ALL,
        requestedPage: Int = 0,
        techLevel: Int,
        cookingLevel: Int,
        techCounts: Map<ItemId, Int>,
        cookingCounts: Map<ItemId, Int>,
        pageSize: Int = PAGE_SIZE
    ): CraftPageSnapshot {
        val safePageSize = pageSize.coerceAtLeast(1)
        val countByFilter = CraftCategoryFilter.entries.associateWith { f ->
            collectRecipes(allRecipes, f).size
        }
        val filtered = collectRecipes(allRecipes, filter)
        val totalPages = maxOf(1, (filtered.size + safePageSize - 1) / safePageSize)
        val safePage = requestedPage.coerceIn(0, totalPages - 1)
        val pageItems = filtered.drop(safePage * safePageSize).take(safePageSize)

        val cards = pageItems.map { ext ->
            val r = ext.entry
            val playerLevel = if (r.requiredSkill == SkillId.COOKING) cookingLevel else techLevel
            val invCounts = if (r.requiredSkill == SkillId.COOKING) cookingCounts else techCounts
            val status = CraftingLogic.checkCraft(playerLevel, invCounts, r)
            val statusLabel = when (status) {
                CraftCheckResult.OK -> "クラフト可能"
                CraftCheckResult.INSUFFICIENT_LEVEL -> "レベル不足"
                CraftCheckResult.MISSING_INGREDIENTS -> "素材不足"
            }
            val ingredients = r.ingredients.entries.map { (itemId, required) ->
                CraftIngredientLine(
                    itemId = itemId,
                    have = invCounts[itemId] ?: 0,
                    required = required
                )
            }
            CraftCardView(
                extended = ext,
                playerSkillLevel = playerLevel,
                levelSatisfied = playerLevel >= r.requiredLevel,
                status = status,
                statusLabel = statusLabel,
                ingredients = ingredients
            )
        }

        return CraftPageSnapshot(
            filter = filter,
            currentPage = safePage,
            totalPages = totalPages,
            totalFilteredRecipes = filtered.size,
            countByFilter = countByFilter,
            cards = cards
        )
    }
}

/**
 * 複数ページ＆カテゴリフィルタ対応のクラフト画面 Dialog（Paper Dialog API 準拠）。
 * 登録済みの全技術クラフト＋直接クラフト可能な弾薬レシピを漏れなく列挙する。
 */
object RecipeCraftDialog {
    private val mm = MiniMessage.miniMessage()

    fun create(
        player: Player,
        session: SessionService,
        skill: SkillServiceImpl,
        temperature: TemperatureService,
        page: Int = 0,
        filter: CraftCategoryFilter = CraftCategoryFilter.ALL,
        feedbackMessage: String? = null,
        onNavigate: (Player, Int, CraftCategoryFilter, String?) -> Unit,
        onBackToBase: (Player) -> Unit,
        onOpenCookingBook: (Player) -> Unit = {},
        onOpenColdDiagnosis: (Player) -> Unit = {}
    ): Dialog {
        val cookProg = skill.getSkillProgress(player.uniqueId, SkillId.COOKING)
        val techProg = skill.getSkillProgress(player.uniqueId, SkillId.TECH)
        val techCounts = skill.buildInventoryItemCounts(player)
        val cookingCounts = skill.buildInventoryItemCounts(player, SkillId.COOKING)
        val sessionId = session.sessionId

        fun canCraft(p: Player): Boolean = p.isOnline && !p.isDead && p.gameMode != GameMode.SPECTATOR &&
            p.hasPermission("winter.ui") && p.uniqueId == player.uniqueId && session.sessionId == sessionId &&
            p.uniqueId in session.getParticipants()

        val snapshot = CraftScreenLogic.buildPage(
            allRecipes = skill.getExtendedRecipes(),
            filter = filter,
            requestedPage = page,
            techLevel = techProg.level,
            cookingLevel = cookProg.level,
            techCounts = techCounts,
            cookingCounts = cookingCounts
        )

        val bodies = mutableListOf<DialogBody>()
        bodies.add(
            CanvasDialogBuilder.banner(
                "冬囲い工房　・　クラフト (${snapshot.filter.label} ${snapshot.currentPage + 1}/${snapshot.totalPages})",
                "技術 Lv.${techProg.level} (${techProg.currentExp}/${techProg.nextLevelExp} EXP)　料理 Lv.${cookProg.level} (${cookProg.currentExp}/${cookProg.nextLevelExp} EXP)"
            )
        )

        if (!feedbackMessage.isNullOrBlank()) {
            bodies.add(DialogBody.plainMessage(mm.deserialize(feedbackMessage)))
        }

        if (snapshot.cards.isEmpty()) {
            bodies.add(
                DialogBody.plainMessage(
                    mm.deserialize("<gray>該当するクラフトレシピがありません。</gray>")
                )
            )
        } else {
            for (card in snapshot.cards) {
                val r = card.extended.entry
                val statusTag = when (card.status) {
                    CraftCheckResult.OK -> "<green><bold>[${card.statusLabel}]</bold></green>"
                    CraftCheckResult.INSUFFICIENT_LEVEL -> "<red><bold>[${card.statusLabel}]</bold></red>"
                    CraftCheckResult.MISSING_INGREDIENTS -> "<yellow><bold>[${card.statusLabel}]</bold></yellow>"
                }
                val levelTag = if (card.levelSatisfied) {
                    "<green>${r.requiredSkill.displayName} Lv.${r.requiredLevel} ✓</green>"
                } else {
                    "<red>${r.requiredSkill.displayName} Lv.${r.requiredLevel} (現在 Lv.${card.playerSkillLevel})</red>"
                }
                val ingLine = card.ingredients.joinToString("<dark_gray>・</dark_gray>") { ing ->
                    val color = if (ing.satisfied) "<green>" else "<red>"
                    val close = if (ing.satisfied) "</green>" else "</red>"
                    "$color${ing.itemId.displayName} ${ing.have}/${ing.required}$close"
                }
                val descLine = if (r.description.isNotBlank()) "\n<gray>${r.description}</gray>" else ""
                val preview = skill.createItem(r.resultItem, r.resultAmount)

                bodies.add(
                    DialogBody.item(preview)
                        .description(
                            DialogBody.plainMessage(
                                mm.deserialize(
                                    "$statusTag <aqua><bold>${r.resultItem.displayName}</bold></aqua> <white>×${r.resultAmount}</white> " +
                                        "$levelTag <dark_gray>(+${card.extended.expReward} EXP)</dark_gray>\n" +
                                        "<gray>素材: </gray>$ingLine$descLine"
                                )
                            )
                        )
                        .showDecorations(true)
                        .showTooltip(true)
                        .width(16)
                        .height(16)
                        .build()
                )
            }
        }

        val actionButtons = mutableListOf<ActionButton>()

        // Row 1: カテゴリフィルタ
        for (targetFilter in CraftCategoryFilter.entries) {
            val count = snapshot.countByFilter[targetFilter] ?: 0
            val label = if (targetFilter == snapshot.filter) {
                "<gold><bold>【${targetFilter.label} ($count)】</bold></gold>"
            } else {
                "<white>${targetFilter.label} ($count)</white>"
            }
            actionButtons.add(
                ActionButton.builder(mm.deserialize(label))
                    .tooltip(mm.deserialize("<gray>${targetFilter.label}のレシピを表示（1ページ目へ）</gray>"))
                    .width(DialogLayout.BUTTON_WIDTH_SMALL)
                    .action(
                        DialogAction.customClick(
                            { _, audience ->
                                val p = audience as? Player ?: return@customClick
                                onNavigate(p, 0, targetFilter, null)
                            },
                            DialogLayout.freshOptions()
                        )
                    )
                    .build()
            )
        }

        // 各レシピのクラフトボタン
        for (card in snapshot.cards) {
            val r = card.extended.entry
            val btnLabel = when (card.status) {
                CraftCheckResult.OK -> "<green>作成: ${r.resultItem.displayName} ×${r.resultAmount}</green>"
                CraftCheckResult.INSUFFICIENT_LEVEL -> "<red>[Lv不足] ${r.resultItem.displayName}</red>"
                CraftCheckResult.MISSING_INGREDIENTS -> "<gray>[素材不足] ${r.resultItem.displayName}</gray>"
            }
            val ingTooltip = card.ingredients.joinToString("\n") { ing ->
                val color = if (ing.satisfied) "<green>" else "<red>"
                val close = if (ing.satisfied) "</green>" else "</red>"
                "$color${ing.itemId.displayName} ${ing.have}/${ing.required}$close"
            }
            val tooltip = mm.deserialize(
                "<white><bold>${r.resultItem.displayName} ×${r.resultAmount}</bold></white> " +
                    "<gray>(${card.statusLabel})</gray>\n" +
                    "<gray>必要スキル: ${r.requiredSkill.displayName} Lv.${r.requiredLevel} (+${card.extended.expReward} EXP)</gray>\n" +
                    ingTooltip +
                    if (r.description.isNotBlank()) "\n<gray>${r.description}</gray>" else ""
            )
            actionButtons.add(
                ActionButton.builder(mm.deserialize(btnLabel))
                    .tooltip(tooltip)
                    .width(DialogLayout.BUTTON_WIDTH_SMALL)
                    .action(
                        DialogAction.customClick(
                            { _, audience ->
                                val p = audience as? Player ?: return@customClick
                                if (session.phase != GamePhase.ACTIVE) {
                                    val msg = "<gray>試合中のみクラフトできます。</gray>"
                                    p.sendMessage(mm.deserialize(msg))
                                    onNavigate(p, snapshot.currentPage, snapshot.filter, msg)
                                    return@customClick
                                }
                                if (temperature.isFrozen(p.uniqueId)) {
                                    val msg = "<aqua>氷漬け中のためクラフトできません。</aqua>"
                                    p.sendMessage(mm.deserialize(msg))
                                    onNavigate(p, snapshot.currentPage, snapshot.filter, msg)
                                    return@customClick
                                }
                                if (!canCraft(p)) return@customClick

                                val outcome = if (r.requiredSkill == SkillId.COOKING) {
                                    skill.craftCookingRecipe(p, r.id)
                                } else {
                                    skill.craftTechRecipe(p, r.id)
                                }
                                if (!outcome.success) {
                                    p.playSound(p.location, Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f)
                                }
                                val tag = if (outcome.success) "<green>[クラフト成功]</green>" else "<red>[作成不可]</red>"
                                val msg = "$tag ${outcome.message}"
                                p.sendMessage(mm.deserialize(msg))
                                onNavigate(p, snapshot.currentPage, snapshot.filter, msg)
                            },
                            DialogLayout.freshOptions()
                        )
                    )
                    .build()
            )
        }

        // ページ切替行
        val hasPrev = snapshot.currentPage > 0
        val hasNext = snapshot.currentPage < snapshot.totalPages - 1
        actionButtons.add(
            ActionButton.builder(
                mm.deserialize(if (hasPrev) "<yellow>◀ 前のページ</yellow>" else "<dark_gray>◀ 前のページ</dark_gray>")
            )
                .width(DialogLayout.BUTTON_WIDTH_SMALL)
                .action(
                    DialogAction.customClick(
                        { _, audience ->
                            val p = audience as? Player ?: return@customClick
                            val targetPage = if (hasPrev) snapshot.currentPage - 1 else snapshot.currentPage
                            onNavigate(p, targetPage, snapshot.filter, null)
                        },
                        DialogLayout.freshOptions()
                    )
                )
                .build()
        )
        actionButtons.add(
            ActionButton.builder(
                mm.deserialize("<white>ページ ${snapshot.currentPage + 1} / ${snapshot.totalPages}</white>")
            )
                .tooltip(mm.deserialize("<gray>全 ${snapshot.totalFilteredRecipes} 件（更新）</gray>"))
                .width(DialogLayout.BUTTON_WIDTH_SMALL)
                .action(
                    DialogAction.customClick(
                        { _, audience ->
                            val p = audience as? Player ?: return@customClick
                            onNavigate(p, snapshot.currentPage, snapshot.filter, null)
                        },
                        DialogLayout.freshOptions()
                    )
                )
                .build()
        )
        actionButtons.add(
            ActionButton.builder(
                mm.deserialize(if (hasNext) "<yellow>次のページ ▶</yellow>" else "<dark_gray>次のページ ▶</dark_gray>")
            )
                .width(DialogLayout.BUTTON_WIDTH_SMALL)
                .action(
                    DialogAction.customClick(
                        { _, audience ->
                            val p = audience as? Player ?: return@customClick
                            val targetPage = if (hasNext) snapshot.currentPage + 1 else snapshot.currentPage
                            onNavigate(p, targetPage, snapshot.filter, null)
                        },
                        DialogLayout.freshOptions()
                    )
                )
                .build()
        )

        // 画面遷移ナビゲーション行
        actionButtons.add(
            ActionButton.builder(mm.deserialize("<aqua>拠点管理盤へ</aqua>"))
                .width(DialogLayout.BUTTON_WIDTH_SMALL)
                .action(
                    DialogAction.customClick(
                        { _, audience ->
                            val p = audience as? Player ?: return@customClick
                            onBackToBase(p)
                        },
                        DialogLayout.freshOptions()
                    )
                )
                .build()
        )
        actionButtons.add(
            ActionButton.builder(mm.deserialize("<gold>大鍋レシピ帳へ</gold>"))
                .width(DialogLayout.BUTTON_WIDTH_SMALL)
                .action(
                    DialogAction.customClick(
                        { _, audience ->
                            val p = audience as? Player ?: return@customClick
                            onOpenCookingBook(p)
                        },
                        DialogLayout.freshOptions()
                    )
                )
                .build()
        )
        actionButtons.add(
            ActionButton.builder(mm.deserialize("<blue>耐寒診断へ</blue>"))
                .width(DialogLayout.BUTTON_WIDTH_SMALL)
                .action(
                    DialogAction.customClick(
                        { _, audience ->
                            val p = audience as? Player ?: return@customClick
                            onOpenColdDiagnosis(p)
                        },
                        DialogLayout.freshOptions()
                    )
                )
                .build()
        )

        val closeBtn = ActionButton.builder(mm.deserialize("<gray>閉じる</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_SMALL)
            .build()

        return Dialog.create { builder ->
            builder.empty()
                .base(
                    DialogBase.builder(
                        mm.deserialize("<gold><bold>【冬囲い工房・クラフト (${snapshot.currentPage + 1}/${snapshot.totalPages})】</bold></gold>")
                    )
                        .canCloseWithEscape(true)
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .build()
                )
                .type(
                    DialogType.multiAction(actionButtons)
                        .exitAction(closeBtn)
                        .columns(DialogLayout.COLUMNS_THREE)
                        .build()
                )
        }
    }
}
