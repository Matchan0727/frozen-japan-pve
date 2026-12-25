package jp.contest.winter.skill

import jp.contest.winter.api.HudService
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.RecipeEntry
import jp.contest.winter.api.SkillId
import jp.contest.winter.api.SkillProgress
import jp.contest.winter.api.SkillService
import jp.contest.winter.api.ToastPriority
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Material
import org.bukkit.Sound
import org.bukkit.configuration.file.YamlConfiguration
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.java.JavaPlugin
import java.io.File
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * 技術クラフト実行結果。
 */
data class CraftOutcome(
    val success: Boolean,
    val result: CraftCheckResult,
    val message: String,
    val recipe: ExtendedRecipeEntry? = null
)

internal data class MochiUsuRecipe(
    val ingredient: ItemId = ItemId.SNOW_VEGETABLE,
    val allowEmptyHand: Boolean = false,
    val expReward: Int = 35
)

/**
 * 料理/技術スキル・DataComponentアイテム生成/識別・レシピ管理・技術クラフトサービス。
 */
class SkillServiceImpl(
    private val plugin: JavaPlugin,
    private val hudServiceProvider: () -> HudService
) : SkillService {

    companion object {
        const val RECIPES_RESOURCE_PATH = "config/recipes.yml"
    }

    private val mm = MiniMessage.miniMessage()
    private val progressMap = mutableMapOf<Pair<UUID, SkillId>, SkillProgress>()
    private val extendedRecipes = mutableListOf<ExtendedRecipeEntry>()
    internal var mochiUsuRecipe = MochiUsuRecipe()
        private set

    override fun onEnable() {
        loadRecipes()
    }

    fun loadRecipes() {
        extendedRecipes.clear()
        val yaml = loadRecipesYaml()
        val loaded = mutableListOf<ExtendedRecipeEntry>()
        parseRecipeSection(yaml.getMapList("cooking-recipes"), SkillId.COOKING, loaded)
        parseRecipeSection(yaml.getMapList("tech-recipes"), SkillId.TECH, loaded)

        val bundledYaml = loadBundledRecipesYaml()
        val usu = yaml.getConfigurationSection("mochi-usu")
            ?: bundledYaml?.getConfigurationSection("mochi-usu")
        val defaults = MochiUsuRecipe()
        val ingredientId = usu?.getString("ingredient")
        mochiUsuRecipe = MochiUsuRecipe(
            ingredient = ItemId.entries.firstOrNull { it.name.equals(ingredientId, ignoreCase = true) }
                ?: ItemId.fromKey(ingredientId)
                ?: defaults.ingredient,
            allowEmptyHand = usu?.getBoolean("allow-empty-hand", defaults.allowEmptyHand) ?: defaults.allowEmptyHand,
            expReward = (usu?.getInt("exp-reward", defaults.expReward) ?: defaults.expReward).coerceAtLeast(0)
        )
        if (bundledYaml != null) {
            val defaults = mutableListOf<ExtendedRecipeEntry>()
            parseRecipeSection(bundledYaml.getMapList("cooking-recipes"), SkillId.COOKING, defaults)
            parseRecipeSection(bundledYaml.getMapList("tech-recipes"), SkillId.TECH, defaults)
            val (merged, addedIds) = RecipeMatcher.mergeMissingDefaultRecipes(loaded, defaults)
            extendedRecipes.addAll(merged)
            if (addedIds.isNotEmpty()) {
                plugin.logger.info(
                    "[SkillService] 既存 config/recipes.yml に未定義の標準レシピを補完しました: ${addedIds.joinToString(", ")}"
                )
            }
        } else {
            extendedRecipes.addAll(loaded)
        }

        if (extendedRecipes.isEmpty()) {
            loadFallbackRecipes()
        }
        plugin.logger.info("[SkillService] レシピ読込完了: ${extendedRecipes.size} 件")
    }

    override fun getSkillLevel(playerId: UUID, skillId: SkillId): Int =
        getSkillProgress(playerId, skillId).level

    override fun getSkillProgress(playerId: UUID, skillId: SkillId): SkillProgress =
        progressMap[playerId to skillId] ?: SkillExpLogic.defaultProgress(skillId)

    override fun addSkillExp(player: Player, skillId: SkillId, amount: Int): SkillProgress {
        val current = getSkillProgress(player.uniqueId, skillId)
        val (updated, gainedLevels) = SkillExpLogic.addExp(current, amount)
        progressMap[player.uniqueId to skillId] = updated

        if (gainedLevels > 0) {
            player.playSound(player.location, Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.15f)
            val unlocked = extendedRecipes
                .filter {
                    it.entry.requiredSkill == skillId &&
                        it.entry.requiredLevel in (current.level + 1)..updated.level
                }
                .map { it.entry.resultItem.displayName }

            val unlockNote = if (unlocked.isNotEmpty()) "（解放: ${unlocked.joinToString("・")}）" else ""
            hudServiceProvider().pushToast(
                mm.deserialize("<gold><bold>${skillId.displayName} Lv.${updated.level}！</bold></gold> <yellow>${unlockNote}</yellow>"),
                ToastPriority.EVENT,
                70L
            )
            player.sendMessage(
                mm.deserialize(
                    "<gold><bold>[スキルUP]</bold></gold> <yellow>${skillId.displayName}</yellow> が " +
                        "<white>Lv.${updated.level}</white> に上がりました！<gray>$unlockNote</gray>"
                )
            )
        }
        return updated
    }

    override fun createItem(itemId: ItemId, amount: Int, qualityTier: Int): ItemStack =
        ItemFactory.createItem(itemId, amount, qualityTier)

    fun createYaminabe(amount: Int = 1, qualityTier: Int = 1): ItemStack =
        ItemFactory.createYaminabe(amount, qualityTier)

    override fun identifyItem(itemStack: ItemStack?): ItemId? =
        ItemFactory.identifyItem(itemStack)

    override fun getRecipes(skillId: SkillId?): List<RecipeEntry> =
        if (skillId == null) {
            extendedRecipes.map { it.entry }
        } else {
            extendedRecipes.filter { it.entry.requiredSkill == skillId }.map { it.entry }
        }

    fun getExtendedRecipes(skillId: SkillId? = null): List<ExtendedRecipeEntry> =
        if (skillId == null) {
            extendedRecipes.toList()
        } else {
            extendedRecipes.filter { it.entry.requiredSkill == skillId }
        }

    fun matchCookingRecipe(slots: List<ItemId>, availableCookingLevel: Int = Int.MAX_VALUE): ExtendedRecipeEntry? =
        RecipeMatcher.matchCookingRecipe(slots, extendedRecipes, availableCookingLevel)

    /**
     * 鍋に投入可能な食材 ItemId を解決する（カスタムアイテム＋バニラ代用品対応）。
     */
    fun resolveNabeIngredient(stack: ItemStack?): ItemId? {
        if (stack == null || stack.type.isAir) return null
        val custom = identifyItem(stack)
        if (custom == ItemId.SNOW_VEGETABLE || custom == ItemId.FIREWOOD || custom == ItemId.SCRAP || custom == ItemId.FRESH_MOCHI) {
            return custom
        }
        return when (stack.type) {
            Material.CARROT,
            Material.POTATO,
            Material.BAKED_POTATO,
            Material.BROWN_MUSHROOM,
            Material.RED_MUSHROOM,
            Material.BEETROOT,
            Material.SWEET_BERRIES -> ItemId.SNOW_VEGETABLE
            Material.OAK_LOG,
            Material.SPRUCE_LOG,
            Material.BIRCH_LOG,
            Material.STICK -> ItemId.FIREWOOD
            Material.IRON_NUGGET,
            Material.IRON_INGOT -> ItemId.SCRAP
            else -> null
        }
    }

    fun countItem(player: Player, itemId: ItemId): Int {
        var total = 0
        for (stack in player.inventory.contents) {
            if (stack == null || stack.type.isAir) continue
            if (identifyItem(stack) == itemId) {
                total += stack.amount
            }
        }
        return total
    }

    /**
     * セッション開始時の初期装備（オリジナル武器「雪国の石鉈」＋バニラ石ツール3種）を重複なく付与する。
     */
    fun grantStarterKit(player: Player) {
        val inv = player.inventory
        val toAdd = mutableListOf<ItemStack>()
        if (countItem(player, ItemId.STARTER_WINTER_BLADE) == 0) {
            toAdd.add(createItem(ItemId.STARTER_WINTER_BLADE, 1))
        }
        val existingMaterials = inv.contents
            .filterNotNull()
            .filter { !it.type.isAir }
            .map { it.type }
            .toSet()
        for (toolMat in ItemFactory.STARTER_STONE_TOOLS) {
            if (toolMat !in existingMaterials) {
                toAdd.add(ItemFactory.createStarterStoneTool(toolMat))
            }
        }
        if (toAdd.isNotEmpty()) {
            val leftovers = inv.addItem(*toAdd.toTypedArray())
            leftovers.values.forEach { player.world.dropItemNaturally(player.location, it) }
        }
    }

    /**
     * 試合で入手・作成したプラグイン製カスタムアイテム（ItemId PDC 付き）、初期石ツール、闇鍋を
     * 所持品・防具・オフハンド・カーソルから一括削除する。
     * ロビーメニューアイテムや設営ワンド等の管理用アイテムは残す。
     * @return 削除したスタック数
     */
    fun removeSessionItems(player: Player): Int {
        val inv = player.inventory
        var removed = 0
        for (slot in 0 until inv.size) {
            val stack = inv.getItem(slot) ?: continue
            if (stack.type.isAir) continue
            if (identifyItem(stack) != null || ItemFactory.isStarterTool(stack) || ItemFactory.isYaminabe(stack)) {
                inv.setItem(slot, null)
                removed++
            }
        }
        val cursor = player.itemOnCursor
        if (!cursor.type.isAir &&
            (identifyItem(cursor) != null || ItemFactory.isStarterTool(cursor) || ItemFactory.isYaminabe(cursor))
        ) {
            player.setItemOnCursor(null)
            removed++
        }
        return removed
    }

    fun consumeItem(player: Player, itemId: ItemId, amount: Int): Boolean {
        if (amount <= 0) return true
        if (countItem(player, itemId) < amount) return false
        var remaining = amount
        val inv = player.inventory
        for (slot in 0 until inv.size) {
            val stack = inv.getItem(slot) ?: continue
            if (stack.type.isAir || identifyItem(stack) != itemId) continue
            if (stack.amount <= remaining) {
                remaining -= stack.amount
                inv.setItem(slot, null)
            } else {
                stack.amount -= remaining
                remaining = 0
            }
            if (remaining <= 0) break
        }
        if (remaining <= 0 && WinterCoatLogic.isMainCoatItem(itemId)) {
            val tier = WinterCoatLogic.coatTierOf(itemId)
            if (tier != null && countItem(player, itemId) == 0) {
                cleanupCompanionCoatSubParts(player, tier)
            }
        }
        return remaining <= 0
    }

    /**
     * 指定ティアの付随防寒着サブパーツ（HEAD/LEGS/FEET）を所持品・防具欄から整理する。
     */
    fun cleanupCompanionCoatSubParts(player: Player, tier: Int) {
        val inv = player.inventory
        for (slot in 0 until inv.size) {
            val stack = inv.getItem(slot) ?: continue
            if (stack.type.isAir) continue
            val id = identifyItem(stack) ?: continue
            if (WinterCoatLogic.isCompanionSubPart(id) && WinterCoatLogic.coatTierOf(id) == tier) {
                inv.setItem(slot, null)
            }
        }
    }

    fun buildInventoryItemCounts(player: Player): Map<ItemId, Int> {
        val counts = mutableMapOf<ItemId, Int>()
        for (stack in player.inventory.contents) {
            if (stack == null || stack.type.isAir) continue
            val id = identifyItem(stack) ?: continue
            counts[id] = (counts[id] ?: 0) + stack.amount
        }
        return counts
    }

    fun craftTechRecipe(player: Player, recipeId: String): CraftOutcome =
        craftRecipe(player, recipeId, SkillId.TECH)

    fun craftCookingRecipe(player: Player, recipeId: String): CraftOutcome =
        craftRecipe(player, recipeId, SkillId.COOKING)

    private fun craftRecipe(player: Player, recipeId: String, skillId: SkillId): CraftOutcome {
        val ext = extendedRecipes.firstOrNull {
            it.entry.id.equals(recipeId, ignoreCase = true) && it.entry.requiredSkill == skillId
        } ?: return CraftOutcome(false, CraftCheckResult.MISSING_INGREDIENTS, "レシピが見つかりません: $recipeId")

        val recipe = ext.entry
        val level = getSkillLevel(player.uniqueId, skillId)
        val counts = buildInventoryItemCounts(player)
        val check = CraftingLogic.checkCraft(level, counts, recipe)

        if (check == CraftCheckResult.INSUFFICIENT_LEVEL) {
            return CraftOutcome(false, check, "${skillId.displayName}Lv.${recipe.requiredLevel} が必要です（現在 Lv.$level）", ext)
        }
        if (check == CraftCheckResult.MISSING_INGREDIENTS) {
            return CraftOutcome(false, check, "必要素材が不足しています", ext)
        }

        for ((itemId, req) in recipe.ingredients) {
            if (!consumeItem(player, itemId, req)) {
                return CraftOutcome(false, CraftCheckResult.MISSING_INGREDIENTS, "素材の消費に失敗しました", ext)
            }
        }

        val created = createItem(recipe.resultItem, recipe.resultAmount)
        val leftovers = player.inventory.addItem(created)
        leftovers.values.forEach { player.world.dropItemNaturally(player.location, it) }

        val sound = if (skillId == SkillId.COOKING) Sound.BLOCK_BREWING_STAND_BREW else Sound.BLOCK_ANVIL_USE
        player.playSound(player.location, sound, 0.7f, 1.35f)
        addSkillExp(player, skillId, ext.expReward)
        return CraftOutcome(
            true,
            CraftCheckResult.OK,
            "${recipe.resultItem.displayName} ×${recipe.resultAmount} をクラフトしました！",
            ext
        )
    }

    override fun resetAllSkills() {
        progressMap.clear()
    }

    private fun parseRecipeSection(
        entries: List<Map<*, *>>,
        skillId: SkillId,
        target: MutableList<ExtendedRecipeEntry>
    ) {
        for (raw in entries) {
            val id = raw["id"]?.toString()?.takeIf { it.isNotBlank() } ?: continue
            val resultKey = raw["result-item"]?.toString()?.trim()?.uppercase() ?: continue
            val resultItem = runCatching { ItemId.valueOf(resultKey) }.getOrNull() ?: continue
            val resultAmount = (raw["result-amount"] as? Number)?.toInt()?.coerceAtLeast(1) ?: 1
            val reqLevel = (raw["required-level"] as? Number)?.toInt()?.coerceAtLeast(1) ?: 1
            val expReward = (raw["exp-reward"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 20
            val description = raw["description"]?.toString().orEmpty()

            val ingredients = linkedMapOf<ItemId, Int>()
            val rawIng = raw["ingredients"] as? Map<*, *>
            if (rawIng != null) {
                for ((k, v) in rawIng) {
                    val item = runCatching { ItemId.valueOf(k.toString().trim().uppercase()) }.getOrNull() ?: continue
                    val count = (v as? Number)?.toInt()?.coerceAtLeast(1) ?: 1
                    ingredients[item] = count
                }
            }

            target.add(
                ExtendedRecipeEntry(
                    entry = RecipeEntry(
                        id = id,
                        resultItem = resultItem,
                        resultAmount = resultAmount,
                        requiredSkill = skillId,
                        requiredLevel = reqLevel,
                        ingredients = ingredients,
                        description = description
                    ),
                    expReward = expReward
                )
            )
        }
    }

    private fun loadBundledRecipesYaml(): YamlConfiguration? {
        val stream = plugin.getResource(RECIPES_RESOURCE_PATH) ?: return null
        return InputStreamReader(stream, StandardCharsets.UTF_8).use { YamlConfiguration.loadConfiguration(it) }
    }

    private fun loadRecipesYaml(): YamlConfiguration {
        val targetFile = File(plugin.dataFolder, RECIPES_RESOURCE_PATH)
        if (!targetFile.exists()) {
            targetFile.parentFile?.mkdirs()
            if (plugin.getResource(RECIPES_RESOURCE_PATH) != null) {
                plugin.saveResource(RECIPES_RESOURCE_PATH, false)
            }
        }
        if (targetFile.exists()) {
            return YamlConfiguration.loadConfiguration(targetFile)
        }
        val stream = plugin.getResource(RECIPES_RESOURCE_PATH)
        return if (stream != null) {
            InputStreamReader(stream, StandardCharsets.UTF_8).use { YamlConfiguration.loadConfiguration(it) }
        } else {
            YamlConfiguration()
        }
    }

    private fun loadFallbackRecipes() {
        extendedRecipes.addAll(
            listOf(
                ExtendedRecipeEntry(
                    RecipeEntry("roasted_sweet_potato", ItemId.ROASTED_SWEET_POTATO, 2, SkillId.COOKING, 1, mapOf(ItemId.SNOW_VEGETABLE to 1), "防寒+5℃・体温小回復"),
                    25
                ),
                ExtendedRecipeEntry(
                    RecipeEntry("tonjiru", ItemId.TONJIRU, 1, SkillId.COOKING, 1, mapOf(ItemId.SNOW_VEGETABLE to 2, ItemId.FIREWOOD to 1), "中級耐寒バフ・即時解凍"),
                    45
                ),
                ExtendedRecipeEntry(
                    RecipeEntry("winter_coat_t1", ItemId.WINTER_COAT_T1, 1, SkillId.TECH, 1, mapOf(ItemId.FIREWOOD to 2, ItemId.SCRAP to 2), "耐寒+8℃"),
                    45
                ),
                ExtendedRecipeEntry(
                    RecipeEntry("mochi_launcher", ItemId.MOCHI_LAUNCHER, 1, SkillId.TECH, 2, mapOf(ItemId.FIREWOOD to 2, ItemId.SCRAP to 4), "お餅ランチャー"),
                    70
                ),
                ExtendedRecipeEntry(
                    RecipeEntry(
                        "kotatsu_trap",
                        ItemId.KOTATSU_TRAP,
                        1,
                        SkillId.TECH,
                        2,
                        mapOf(ItemId.FIREWOOD to 3, ItemId.SCRAP to 2, ItemId.WINTER_COAT_T1 to 1),
                        "橋や門前に設置し、野盗・子分を誘引して寝落ちさせる罠（周囲に微弱な暖気）"
                    ),
                    65
                ),
                ExtendedRecipeEntry(
                    RecipeEntry(
                        "karakuri_snowman_kit",
                        ItemId.KARAKURI_SNOWMAN_KIT,
                        1,
                        SkillId.TECH,
                        1,
                        mapOf(ItemId.FIREWOOD to 2, ItemId.SCRAP to 3, ItemId.FRESH_MOCHI to 2),
                        "橋や門前に設置する固定お餅砲台（同時上限2体・足止め専用）"
                    ),
                    55
                ),
                ExtendedRecipeEntry(
                    RecipeEntry(
                        "rescue_dog_whistle",
                        ItemId.RESCUE_DOG_WHISTLE,
                        1,
                        SkillId.TECH,
                        1,
                        mapOf(ItemId.FIREWOOD to 2, ItemId.SCRAP to 2, ItemId.SNOW_VEGETABLE to 2),
                        "氷漬け救助・資材回収・索敵吠えを行う救助犬を召喚（同時上限1体）"
                    ),
                    55
                ),
                ExtendedRecipeEntry(
                    RecipeEntry(
                        "snow_vehicle",
                        ItemId.SNOW_VEHICLE,
                        1,
                        SkillId.TECH,
                        2,
                        mapOf(ItemId.FIREWOOD to 3, ItemId.SCRAP to 5),
                        "橋・市街地を高速探索できる雪上軽トラ（車内防寒+9℃・荷台倉庫・除雪バンパー / 同時上限2台）"
                    ),
                    75
                ),
                ExtendedRecipeEntry(
                    RecipeEntry(
                        "roasted_beans",
                        ItemId.ROASTED_BEANS,
                        36,
                        SkillId.TECH,
                        1,
                        mapOf(ItemId.SNOW_VEGETABLE to 1),
                        "豆まきマシンガン用の福豆（36個・雪鬼/子分に1.5倍ダメージ）"
                    ),
                    25
                ),
                ExtendedRecipeEntry(
                    RecipeEntry(
                        "bean_machine_gun",
                        ItemId.BEAN_MACHINE_GUN,
                        1,
                        SkillId.TECH,
                        2,
                        mapOf(ItemId.FIREWOOD to 4, ItemId.SCRAP to 6, ItemId.SNOW_VEGETABLE to 2),
                        "福豆を秒間10発で高速連射する節分兵器（鬼特効1.5倍）"
                    ),
                    85
                )
            )
        )
    }
}
