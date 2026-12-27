package jp.contest.winter.ui.dialog

import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.action.DialogAction
import jp.contest.winter.api.ItemCategory
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.RecipeEntry
import jp.contest.winter.api.SkillId
import jp.contest.winter.api.SkillProgress
import jp.contest.winter.cooking.MochiUsuStation
import jp.contest.winter.skill.CraftCheckResult
import jp.contest.winter.skill.CraftingLogic
import jp.contest.winter.skill.ExtendedRecipeEntry
import jp.contest.winter.skill.FoodEffects
import jp.contest.winter.skill.SkillServiceImpl
import jp.contest.winter.ui.engine.Overlay
import jp.contest.winter.ui.engine.RecipeBook
import jp.contest.winter.ui.engine.RecipeDescription
import jp.contest.winter.ui.engine.UiScreen
import jp.contest.winter.ui.engine.craftArt
import jp.contest.winter.ui.engine.craftIcons
import jp.contest.winter.ui.engine.field
import jp.contest.winter.ui.engine.screens
import jp.contest.winter.ui.engine.withSelection
import net.kyori.adventure.text.Component
import org.bukkit.entity.Player

enum class CraftCategoryFilter(val label: String) {
    ALL("すべて"),
    EQUIPMENT("装備・兵器"),
    CONSUMABLE("消耗品・弾薬"),
    DISH("料理");

    /** 画面の分類ボタンの識別子。 */
    val action: String get() = "cat_" + name.lowercase()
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
    val ingredients: List<CraftIngredientLine>,
    /** 大鍋で作る料理。工房からはレシピ帳へ案内する。 */
    val dish: Boolean = false
) {
    val key: String get() = CraftScreenLogic.keyOf(extended.entry)
}

/** 開いている分類・ページ・選択中のレシピ（[CraftScreenLogic.keyOf]）。 */
internal data class CraftViewState(
    val filter: CraftCategoryFilter = CraftCategoryFilter.ALL,
    val page: Int = 0,
    val selected: String = ""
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
    const val PAGE_SIZE = 9

    private val equipmentTools = setOf(
        ItemId.KOTATSU_TRAP,
        ItemId.KARAKURI_SNOWMAN_KIT,
        ItemId.RESCUE_DOG_WHISTLE,
        ItemId.SNOW_VEHICLE
    )

    fun keyOf(entry: RecipeEntry): String = "${entry.requiredSkill}:${entry.id.lowercase()}"

    /** 大鍋で作る料理か。料理スキルのうち、弾などの食べ物以外は工房で直接作れる。 */
    fun isDish(entry: RecipeEntry): Boolean = entry.requiredSkill == SkillId.COOKING &&
        (entry.resultItem.category == ItemCategory.FOOD || FoodEffects[entry.resultItem] != null)

    fun categoryOf(entry: RecipeEntry): CraftCategoryFilter =
        if (isDish(entry)) {
            CraftCategoryFilter.DISH
        } else if (entry.resultItem.category == ItemCategory.WEAPON ||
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
        // 技術クラフト、工房で作れる弾、大鍋の料理の順。登録済みのレシピは 1 件も除外しない。
        val ordered = allRecipes.sortedBy {
            when {
                it.entry.requiredSkill == SkillId.TECH -> 0
                isDish(it.entry) -> 2
                else -> 1
            }
        }
        return if (filter == CraftCategoryFilter.ALL) {
            ordered
        } else {
            ordered.filter { categoryOf(it.entry) == filter }
        }
    }

    /** [recipeId] のレシピがあるページを返す。見つからなければ [current] のまま。 */
    internal fun locate(
        allRecipes: List<ExtendedRecipeEntry>, current: CraftViewState, recipeId: String
    ): CraftViewState {
        if (recipeId.isBlank()) return current
        for (filter in listOf(current.filter, CraftCategoryFilter.ALL)) {
            val recipes = collectRecipes(allRecipes, filter)
            val index = recipes.indexOfFirst { it.entry.id.equals(recipeId, ignoreCase = true) }
            if (index >= 0) return CraftViewState(filter, index / PAGE_SIZE, keyOf(recipes[index].entry))
        }
        return current
    }

    fun buildPage(
        allRecipes: List<ExtendedRecipeEntry>,
        filter: CraftCategoryFilter = CraftCategoryFilter.ALL,
        requestedPage: Int = 0,
        techLevel: Int,
        cookingLevel: Int,
        techCounts: Map<ItemId, Int>,
        cookingCounts: Map<ItemId, Int>,
        pageSize: Int = PAGE_SIZE,
        dishLevel: Int = cookingLevel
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
            val playerLevel = when {
                isDish(r) -> dishLevel
                r.requiredSkill == SkillId.COOKING -> cookingLevel
                else -> techLevel
            }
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
                ingredients = ingredients,
                dish = isDish(r)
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

/** 描画に必要な部品をまとめたもの。表示とクリックの受付は UiClickRouter が行う。 */
internal data class CraftCanvas(
    val screen: UiScreen,
    val fields: List<Overlay>,
    val tips: Map<String, String>,
    val textHover: Set<String>,
    val card: CraftCardView?,
    val state: CraftViewState
)

/**
 * 冬囲い工房のクラフト画面。生成済みの背景・タイル・専用フォント（ui-src/hub_craft.html）の上に、
 * 1 ページ 9 枠で recipes.yml の全レシピと現在の所持数・レベルを重ねる。
 */
internal object RecipeCraftDialog {
    private const val DEFAULT_RECIPE = "mochi_launcher"

    fun render(
        page: CraftPageSnapshot,
        selected: String,
        bundled: List<ExtendedRecipeEntry>,
        counts: Map<ItemId, Int>,
        progress: Map<SkillId, SkillProgress> = emptyMap()
    ): CraftCanvas {
        val template = screens.getValue("craft")
        val index = page.cards.indexOfFirst { it.key == selected }.takeIf { it >= 0 }
            ?: page.cards.indexOfFirst { it.extended.entry.id == DEFAULT_RECIPE }.coerceAtLeast(0)
        val card = page.cards.getOrNull(index)
        val standard = bundled.associateBy { CraftScreenLogic.keyOf(it.entry) }
        val fields = mutableListOf<Overlay>()
        val tips = mutableMapOf<String, String>()
        val textHover = mutableSetOf<String>()

        val buttons = template.buttons.mapNotNull { button ->
            if (!button.id.startsWith("pick_")) return@mapNotNull button
            val slot = button.id.removePrefix("pick_").toInt()
            val tile = page.cards.getOrNull(slot) ?: return@mapNotNull null
            val entry = tile.extended.entry
            val original = standard[tile.key]
            val art = craftArt[entry.id.lowercase()]
            // 品名と完成品が標準のままなら、短縮名入りのタイルを使う。変更・追加されたレシピは絵と品名を個別に描く。
            if (art != null && original?.title == tile.extended.title && original.entry.resultItem == entry.resultItem) {
                fields += Overlay(button.y / 9 + 3, button.x, tile = art.tile)
            } else {
                craftIcons[entry.resultItem.key]?.let {
                    fields += Overlay(button.y / 9 + 2, button.x + 7, tile = it.small)
                }
                fields += template.field("name_$slot", tile.extended.title)
            }
            when (tile.status) {
                CraftCheckResult.OK -> fields += template.field("badge_$slot", RecipeBook.READY_MARK, 0x237452)
                CraftCheckResult.INSUFFICIENT_LEVEL ->
                    fields += template.field("badge_$slot", RecipeBook.LOCKED_MARK, 0x545E65)
                CraftCheckResult.MISSING_INGREDIENTS -> Unit
            }
            tips[button.id] = tooltip(tile)
            // 固定ホバーの内容は標準設定のもの。設定が違う場合と選択中は、実際の値を通常ホバーで出す。
            if (slot == index || original?.entry != entry || original.title != tile.extended.title) textHover += button.id
            button.copy(label = tile.extended.title, hover = entry.id, panel = art?.panel ?: emptyList())
        }

        val hasPrev = page.currentPage > 0
        val hasNext = page.currentPage < page.totalPages - 1
        fields += template.field("page", "${page.currentPage + 1} / ${page.totalPages}")
        fields += template.field("stock", "${counts[ItemId.FIREWOOD] ?: 0}/${counts[ItemId.SCRAP] ?: 0}")
        tips["prev"] = if (hasPrev) "前のページ" else "最初のページです"
        tips["next"] = if (hasNext) "次のページ" else "最後のページです"
        tips["recipes"] = "大鍋のレシピ帳を開く"
        for (filter in CraftCategoryFilter.entries) {
            tips[filter.action] = "${filter.label}　${page.countByFilter[filter] ?: 0}件"
        }
        if (card == null) {
            fields += template.field("dish", "該当するレシピがありません")
        } else {
            fields += details(template, card, standard[card.key])
            tips["execute"] = actionTooltip(card, progress[card.extended.entry.requiredSkill])
        }

        val screen = template.copy(buttons = buttons)
            .withSelection(page.filter.action)
            .withSelection("pick_$index".takeIf { card != null })
            .withSelection("prev_off".takeIf { !hasPrev })
            .withSelection("next_off".takeIf { !hasNext })
            .withSelection("execute_blocked".takeIf { card == null || blocked(card) })
        return CraftCanvas(screen, fields, tips, textHover, card,
            CraftViewState(page.filter, page.currentPage, card?.key.orEmpty()))
    }

    /** 分類・ページ送り・品目選択の次の状態。画面内の移動でなければ null。 */
    fun navigate(state: CraftViewState, page: CraftPageSnapshot, action: String): CraftViewState? {
        CraftCategoryFilter.entries.firstOrNull { it.action == action }?.let { return CraftViewState(it) }
        return when {
            action == "prev" -> turn(state, page, -1)
            action == "next" -> turn(state, page, 1)
            action.startsWith("pick_") ->
                state.copy(selected = page.cards.getOrNull(action.removePrefix("pick_").toInt())?.key ?: state.selected)
            else -> null
        }
    }

    private fun turn(state: CraftViewState, page: CraftPageSnapshot, step: Int): CraftViewState {
        val target = (page.currentPage + step).coerceIn(0, page.totalPages - 1)
        return if (target == page.currentPage) state else state.copy(page = target, selected = "")
    }

    // 料理は材料が足りなくても、作り方を確認するためにレシピ帳を開ける。
    private fun blocked(card: CraftCardView): Boolean = !card.dish && card.status != CraftCheckResult.OK

    private fun details(screen: UiScreen, card: CraftCardView, original: ExtendedRecipeEntry?): List<Overlay> = buildList {
        val entry = card.extended.entry
        craftIcons[entry.resultItem.key]?.let { add(Overlay(9, 64, tile = it.large)) }
        add(screen.field("dish", "${card.extended.title} ×${entry.resultAmount}"))
        add(RecipeBook.levelField(screen, entry, card.playerSkillLevel))
        val trait = craftArt[entry.id.lowercase()]?.trait.orEmpty().takeIf { original?.entry == entry }.orEmpty()
        val description = RecipeDescription.lines(entry.description, screen.slots.getValue("effect0").maxWidth)
        val offset = if (trait.isEmpty()) 0 else 1
        if (offset == 1) add(screen.field("effect0", trait, 0xB34322))
        description.take(4 - offset).forEachIndexed { i, line -> add(screen.field("effect${i + offset}", line)) }

        // 表示欄は 4 行。5 種類以上の素材は残りの件数を示し、全量はツールチップで確認できる。
        val shown = if (card.ingredients.size > 4) 3 else card.ingredients.size
        card.ingredients.take(shown).forEachIndexed { i, line ->
            add(screen.field("material$i", line.itemId.displayName))
            add(RecipeBook.countField(screen, i, line.have, line.required))
        }
        val rest = card.ingredients.drop(shown)
        if (rest.isNotEmpty()) {
            add(screen.field("material3", "ほか${rest.size}種類", if (rest.all { it.satisfied }) 0x238452 else 0xC04021))
        }
        val action = when {
            card.dish -> "大鍋で作る"
            card.status == CraftCheckResult.INSUFFICIENT_LEVEL -> "Lv不足"
            card.status == CraftCheckResult.MISSING_INGREDIENTS -> "素材不足"
            else -> "クラフト実行"
        }
        add(screen.field("action", action, if (blocked(card)) 0x354044 else 0xFFFFFF))
    }

    private fun tooltip(card: CraftCardView): String = buildString {
        val entry = card.extended.entry
        appendLine("${card.extended.title} ×${entry.resultAmount}　${entry.requiredSkill.displayName} Lv.${entry.requiredLevel}")
        appendLine(card.statusLabel)
        if (entry.description.isNotBlank()) appendLine(entry.description)
        card.ingredients.forEach { appendLine("${it.itemId.displayName} ${it.have}/${it.required}") }
    }.trimEnd()

    private fun actionTooltip(card: CraftCardView, progress: SkillProgress?): String {
        if (card.dish) return "大鍋のレシピ帳を開く"
        val skill = card.extended.entry.requiredSkill.displayName
        val gain = "${card.statusLabel}　$skill +${card.extended.expReward} EXP"
        return if (progress == null) gain
        else "$gain\n$skill Lv.${progress.level}　${progress.currentExp}/${progress.nextLevelExp} EXP"
    }

    fun mortarButton(skill: SkillServiceImpl): ActionButton =
        ActionButton.builder(Component.text("餅つき臼の材料一覧"))
            .tooltip(Component.text("臼に入れられる材料と、できあがる物をチャットに表示します"))
            .width(DialogLayout.BUTTON_WIDTH_SMALL)
            .action(DialogAction.customClick({ _, audience ->
                val player = audience as? Player ?: return@customClick
                player.closeDialog()
                MochiUsuStation.guide(skill.mochiUsuRecipes).forEach(player::sendMessage)
            }, DialogLayout.freshOptions()))
            .build()
}
