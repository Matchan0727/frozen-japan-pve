package jp.contest.winter.skill

import io.papermc.paper.datacomponent.DataComponentTypes
import jp.contest.winter.core.SessionDrops
import jp.contest.winter.core.ShippedConfigs
import jp.contest.winter.cooking.MochiUsuConfig
import jp.contest.winter.cooking.MochiUsuRecipe
import jp.contest.winter.cooking.NabeFallback
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.RecipeEntry
import jp.contest.winter.api.SkillId
import jp.contest.winter.api.SkillProgress
import jp.contest.winter.api.SkillService
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Bukkit
import org.bukkit.Material
import org.bukkit.attribute.Attribute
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

/**
 * 料理/技術スキル・DataComponentアイテム生成/識別・レシピ管理・技術クラフトサービス。
 */
class SkillServiceImpl(private val plugin: JavaPlugin) : SkillService {

    companion object {
        const val RECIPES_RESOURCE_PATH = "config/recipes.yml"
        const val SKILLS_RESOURCE_PATH = "config/skills.yml"
    }

    private val mm = MiniMessage.miniMessage()
    private val progressMap = mutableMapOf<Pair<UUID, SkillId>, SkillProgress>()
    private val lastXpSound = mutableMapOf<UUID, Long>()
    internal var onProgressChanged: (Player) -> Unit = {}
    private val extendedRecipes = mutableListOf<ExtendedRecipeEntry>()
    internal var canCookDirectly: (Player) -> Boolean = { false }
    internal var currentItemSessionId: () -> String? = { null }
    // 固定ホバー画像の内容と異なる設定では、実際の材料・効果を通常ホバーで表示する。
    internal var bundledCooking: Map<String, RecipeEntry> = emptyMap()
        private set
    internal var bundledRecipes: List<ExtendedRecipeEntry> = emptyList()
        private set
    internal var mochiUsuRecipes: List<MochiUsuRecipe> = emptyList()
        private set
    internal var skillXpConfig: SkillXpConfig = SkillXpConfig.DEFAULT
        private set

    override fun onEnable() {
        loadSkillXpConfig()
        loadRecipes()
    }

    fun loadSkillXpConfig() {
        val yaml = loadConfigYaml(SKILLS_RESOURCE_PATH)
        skillXpConfig = SkillXpConfig.fromYaml(yaml) { msg ->
            plugin.logger.warning("[SkillService] $msg")
        }
        SkillExpLogic.configure(skillXpConfig)
        plugin.logger.info(
            "[SkillService] スキルXP設定読込完了: cooking=${skillXpConfig.cookingCumulativeExp.drop(1)}, tech=${skillXpConfig.techCumulativeExp.drop(1)}"
        )
    }

    fun loadRecipes() {
        extendedRecipes.clear()
        val yaml = loadRecipesYaml()
        val loaded = readRecipes(yaml)

        val bundledYaml = loadBundledRecipesYaml()
        mochiUsuRecipes = MochiUsuConfig.read(yaml, bundledYaml) { plugin.logger.warning("[SkillService] $it") }
        val bundled = bundledYaml?.let(::readRecipes).orEmpty()
        bundledRecipes = bundled
        bundledCooking = bundled.map { it.entry }.filter { it.requiredSkill == SkillId.COOKING }.associateBy { it.id }
        val (withBundled, addedIds) = RecipeMatcher.mergeMissingDefaultRecipes(loaded, bundled)
        val baseRecipes = withBundled.ifEmpty { mutableListOf<ExtendedRecipeEntry>().also(::loadFallbackRecipes) }
        val (complete, fallbackIds) = RecipeMatcher.mergeMissingDefaultRecipes(baseRecipes, NewDishRecipes.defaults)
        extendedRecipes.addAll(complete)
        if (addedIds.isNotEmpty() || fallbackIds.isNotEmpty()) {
            plugin.logger.info(
                "[SkillService] config/recipes.yml に未定義の標準レシピを補完しました: ${(addedIds + fallbackIds).joinToString(", ")}"
            )
        }
        plugin.logger.info("[SkillService] レシピ読込完了: ${extendedRecipes.size} 件")
    }

    override fun getSkillLevel(playerId: UUID, skillId: SkillId): Int =
        getSkillProgress(playerId, skillId).level

    override fun getSkillProgress(playerId: UUID, skillId: SkillId): SkillProgress =
        progressMap[playerId to skillId] ?: SkillExpLogic.defaultProgress(skillId, skillXpConfig)

    internal fun addOfflineSkillExp(playerId: UUID, skillId: SkillId, amount: Int) {
        val (updated, _) = SkillExpLogic.addExp(getSkillProgress(playerId, skillId), amount, skillXpConfig)
        progressMap[playerId to skillId] = updated
    }

    internal fun awardCookingExp(player: Player, amount: Int): Int {
        val previous = getSkillProgress(player.uniqueId, SkillId.COOKING)
        val updated = addSkillExp(player, SkillId.COOKING, amount)
        return SkillExpLogic.gainedExp(previous, updated, skillXpConfig)
    }

    internal var isMiningParticipant: (Player) -> Boolean = { false }

    internal fun syncMiningBonus(player: Player, participating: Boolean) {
        val attribute = player.getAttribute(Attribute.BLOCK_BREAK_SPEED) ?: return
        val level = if (participating) getSkillLevel(player.uniqueId, SkillId.TECH) else 0
        TechMiningModifier.apply(attribute, level)
    }

    override fun addSkillExp(player: Player, skillId: SkillId, amount: Int): SkillProgress {
        val current = getSkillProgress(player.uniqueId, skillId)
        val (updated, gainedLevels) = SkillExpLogic.addExp(current, amount, skillXpConfig)
        if (updated == current) return current
        progressMap[player.uniqueId to skillId] = updated
        onProgressChanged(player)

        if (gainedLevels > 0) {
            if (skillId == SkillId.TECH) syncMiningBonus(player, isMiningParticipant(player))
            player.playSound(player.location, Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.15f)
            val unlocked = RecipeMatcher.newlyUnlocked(extendedRecipes, skillId, current.level, updated.level)
            for (level in (current.level + 1)..updated.level) {
                val title = Component.text("${skillId.displayName} Lv.$level に到達！", NamedTextColor.GOLD)
                val names = unlocked[level]
                val unlockedMessage = if (names.isNullOrEmpty()) title else title.append(
                    Component.text(" 解放：${names.joinToString("、")}", NamedTextColor.YELLOW)
                )
                val passive = when (skillId) {
                    SkillId.TECH -> "採掘速度 +${SkillPassiveBonus.miningBonusPercent(level)}%"
                    SkillId.COOKING -> "大鍋の調理時間 -${SkillPassiveBonus.cookingTimeReductionPercent(level)}%・餅つき進捗アップ"
                }
                player.sendMessage(unlockedMessage.appendNewline().append(Component.text(passive, NamedTextColor.GREEN)))
            }
        } else {
            val now = System.nanoTime()
            val last = lastXpSound[player.uniqueId]
            if (last == null || now - last >= 2_000_000_000L) {
                player.playSound(player.location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.18f, 1.25f)
                lastXpSound[player.uniqueId] = now
            }
        }
        return updated
    }

    override fun createItem(itemId: ItemId, amount: Int, qualityTier: Int): ItemStack =
        ItemFactory.createItem(itemId, amount, qualityTier).also { stack ->
            if (NabeIngredients.protectsVanillaUse(itemId)) {
                currentItemSessionId()?.let { SessionDrops.stamp(stack, it) }
            }
        }

    /** レシピの完成品。料理名の指定があれば、効果はそのままで名前だけを変える。 */
    internal fun createResult(recipe: ExtendedRecipeEntry, qualityTier: Int = 1): ItemStack =
        createItem(recipe.entry.resultItem, recipe.entry.resultAmount, qualityTier).also { stack ->
            recipe.displayName?.let { ItemFactory.rename(stack, it, qualityTier) }
        }

    internal fun recipeTitle(entry: RecipeEntry): String =
        extendedRecipes.firstOrNull { it.entry == entry }?.title ?: entry.resultItem.displayName

    fun createYaminabe(amount: Int = 1, qualityTier: Int = 1): ItemStack =
        ItemFactory.createYaminabe(amount, qualityTier).also { stack ->
            currentItemSessionId()?.let { SessionDrops.stamp(stack, it) }
        }

    /** ごった煮鍋は豚汁と同じ効果。凍った仲間の解凍にも使える。 */
    internal fun createFallbackDish(fallback: NabeFallback, qualityTier: Int): ItemStack =
        if (fallback.hearty) createItem(ItemId.TONJIRU, fallback.servings, qualityTier).also {
            ItemFactory.rename(it, fallback.title, qualityTier)
        } else createYaminabe(fallback.servings, qualityTier)

    override fun identifyItem(itemStack: ItemStack?): ItemId? =
        ItemFactory.identifyItem(itemStack)?.takeIf { isCurrentSessionItem(itemStack) }

    internal fun isCurrentSessionItem(stack: ItemStack?) = SessionDrops.isCurrent(stack, currentItemSessionId())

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
        if (stack == null || stack.type.isAir || ItemFactory.isYaminabe(stack) || !isCurrentSessionItem(stack)) return null
        return NabeIngredients.resolve(ItemFactory.identifyItem(stack), stack.type)
    }

    fun countItem(player: Player, itemId: ItemId): Int = countMatchingItem(player, itemId, ::identifyItem)

    private fun countMatchingItem(player: Player, itemId: ItemId, identify: (ItemStack?) -> ItemId?): Int =
        player.inventory.contents.sumOf { if (it != null && identify(it) == itemId) it.amount else 0 }

    /**
     * 開始・途中参加時に石鉈、石ツール、盾と食料を配布する。
     */
    fun grantStarterKit(player: Player) {
        val inv = player.inventory
        val toAdd = mutableListOf<ItemStack>()
        if (countItem(player, ItemId.STARTER_WINTER_BLADE) == 0) {
            toAdd.add(createItem(ItemId.STARTER_WINTER_BLADE, 1))
        }
        for ((material, amount) in StarterSupplies.vanilla) {
            val stack = ItemStack.of(material, amount)
            stack.editPersistentDataContainer { it.set(ItemFactory.KEY_STARTER_TOOL, org.bukkit.persistence.PersistentDataType.BYTE, 1.toByte()) }
            toAdd.add(stack)
        }
        StarterSupplies.custom.forEach { (id, amount) -> toAdd.add(createItem(id, amount)) }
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

    /** 第3節の始まりに配る福豆と餅。持ち切れない分は足元に落とす。 */
    internal fun grantSetsubunSupplies(player: Player, sessionId: String) {
        for ((id, amount) in StarterSupplies.setsubun) {
            player.inventory.addItem(createItem(id, amount)).values.forEach {
                SessionDrops.drop(player.world, player.location, it, sessionId)
            }
        }
        player.sendMessage(Component.text(
            "鬼は外！ 町内会から豆まきの支給：" +
                StarterSupplies.setsubun.entries.joinToString("・") { (id, n) -> "${id.displayName} ×$n" },
            NamedTextColor.GOLD
        ))
        player.playSound(player.location, Sound.ENTITY_ITEM_PICKUP, 0.9f, 1.1f)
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
            if (ItemFactory.identifyItem(stack) != null ||
                ItemFactory.isStarterTool(stack) ||
                ItemFactory.isYaminabe(stack) ||
                jp.contest.winter.combat.AutoShieldService.isAutoShield(stack)
            ) {
                inv.setItem(slot, null)
                removed++
            }
        }
        val cursor = player.itemOnCursor
        if (!cursor.type.isAir &&
            (ItemFactory.identifyItem(cursor) != null ||
                ItemFactory.isStarterTool(cursor) ||
                ItemFactory.isYaminabe(cursor) ||
                jp.contest.winter.combat.AutoShieldService.isAutoShield(cursor))
        ) {
            player.setItemOnCursor(null)
            removed++
        }
        return removed
    }

    fun consumeItem(player: Player, itemId: ItemId, amount: Int): Boolean =
        consumeMatchingItem(player, itemId, amount, ::identifyItem)

    private fun consumeMatchingItem(
        player: Player, itemId: ItemId, amount: Int, identify: (ItemStack?) -> ItemId?
    ): Boolean {
        if (amount <= 0) return true
        if (countMatchingItem(player, itemId, identify) < amount) return false
        val inv = player.inventory
        var remaining = amount
        for (slot in 0 until inv.size) {
            val stack = inv.getItem(slot) ?: continue
            if (stack.type.isAir || identify(stack) != itemId) continue
            if (stack.amount <= remaining) {
                remaining -= stack.amount
                inv.setItem(slot, null)
            } else {
                stack.amount -= remaining
                inv.setItem(slot, stack)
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

    fun buildInventoryItemCounts(player: Player, skillId: SkillId? = null): Map<ItemId, Int> {
        val identify = ingredientIdentifier(skillId)
        val counts = mutableMapOf<ItemId, Int>()
        for (stack in player.inventory.contents) {
            if (stack == null || stack.type.isAir) continue
            val id = identify(stack) ?: continue
            counts[id] = (counts[id] ?: 0) + stack.amount
        }
        return counts
    }

    private fun ingredientIdentifier(skillId: SkillId?): (ItemStack?) -> ItemId? =
        if (skillId == SkillId.COOKING) ::resolveNabeIngredient else ::identifyItem

    fun craftTechRecipe(player: Player, recipeId: String): CraftOutcome =
        craftRecipe(player, recipeId, SkillId.TECH)

    fun craftCookingRecipe(player: Player, recipeId: String): CraftOutcome =
        craftRecipe(player, recipeId, SkillId.COOKING)

    private fun craftRecipe(player: Player, recipeId: String, skillId: SkillId): CraftOutcome {
        if (skillId == SkillId.COOKING && !canCookDirectly(player)) {
            return CraftOutcome(false, CraftCheckResult.MISSING_INGREDIENTS, "試合中の行動可能な参加者のみ料理できます")
        }
        val ext = extendedRecipes.firstOrNull {
            it.entry.id.equals(recipeId, ignoreCase = true) && it.entry.requiredSkill == skillId
        } ?: return CraftOutcome(false, CraftCheckResult.MISSING_INGREDIENTS, "レシピが見つかりません: $recipeId")

        val recipe = ext.entry
        if (skillId == SkillId.COOKING && FoodEffects[recipe.resultItem] != null) {
            return CraftOutcome(false, CraftCheckResult.MISSING_INGREDIENTS, "この料理は大鍋で作ってください", ext)
        }
        val level = getSkillLevel(player.uniqueId, skillId)
        val counts = buildInventoryItemCounts(player, skillId)
        val check = CraftingLogic.checkCraft(level, counts, recipe)

        if (check == CraftCheckResult.INSUFFICIENT_LEVEL) {
            return CraftOutcome(false, check, "${skillId.displayName}Lv.${recipe.requiredLevel} が必要です（現在 Lv.$level）", ext)
        }
        if (check == CraftCheckResult.MISSING_INGREDIENTS) {
            return CraftOutcome(false, check, "必要素材が不足しています", ext)
        }

        val identify = ingredientIdentifier(skillId)
        for ((itemId, req) in recipe.ingredients) {
            if (!consumeMatchingItem(player, itemId, req, identify)) {
                return CraftOutcome(false, CraftCheckResult.MISSING_INGREDIENTS, "素材の消費に失敗しました", ext)
            }
        }

        val created = createResult(ext)
        val leftovers = player.inventory.addItem(created)
        val session = currentItemSessionId()
        leftovers.values.forEach {
            if (session != null) SessionDrops.drop(player.world, player.location, it, session)
            else player.world.dropItemNaturally(player.location, it)
        }

        val sound = if (skillId == SkillId.COOKING) Sound.BLOCK_BREWING_STAND_BREW else Sound.BLOCK_ANVIL_USE
        player.playSound(player.location, sound, 0.7f, 1.35f)
        addSkillExp(player, skillId, ext.expReward)
        return CraftOutcome(
            true,
            CraftCheckResult.OK,
            "${ext.title} ×${recipe.resultAmount} をクラフトしました！",
            ext
        )
    }

    override fun resetAllSkills() {
        progressMap.clear()
        lastXpSound.clear()
        Bukkit.getOnlinePlayers().forEach { syncMiningBonus(it, false) }
    }

    private fun readRecipes(yaml: YamlConfiguration): List<ExtendedRecipeEntry> {
        val warn: (String) -> Unit = { plugin.logger.warning("[SkillService] $it") }
        val recipes = RecipeConfig.read(yaml.get("cooking-recipes"), SkillId.COOKING, warn) +
            RecipeConfig.read(yaml.get("tech-recipes"), SkillId.TECH, warn)
        return if (yaml.getBoolean("rebalanced-xp")) recipes else recipes.map(::rebalanceLegacyRecipeXp)
    }

    private fun rebalanceLegacyRecipeXp(recipe: ExtendedRecipeEntry): ExtendedRecipeEntry {
        val xp = recipe.expReward
        val entry = recipe.entry
        val balanced = if (xp == 0) 0 else when (entry.requiredSkill) {
            SkillId.COOKING -> (xp / 3).coerceIn(8, 30)
            SkillId.TECH -> (xp / 3 + 4).coerceIn(12, 30)
        }
        val starter = entry.requiredSkill == SkillId.COOKING && entry.requiredLevel == 1 &&
            (entry.id.equals("roasted_sweet_potato", ignoreCase = true) ||
                entry.id.equals("grilled_fish", ignoreCase = true))
        return recipe.copy(entry = if (starter) entry.copy(requiredLevel = 0) else entry, expReward = balanced)
    }

    private fun loadBundledRecipesYaml(): YamlConfiguration? {
        val stream = plugin.getResource(RECIPES_RESOURCE_PATH) ?: return null
        return InputStreamReader(stream, StandardCharsets.UTF_8).use { YamlConfiguration.loadConfiguration(it) }
    }

    private fun loadRecipesYaml(): YamlConfiguration = loadConfigYaml(RECIPES_RESOURCE_PATH)

    private fun loadConfigYaml(resourcePath: String): YamlConfiguration {
        val targetFile = File(plugin.dataFolder, resourcePath)
        ShippedConfigs.refresh(plugin, resourcePath)
        if (!targetFile.exists()) {
            targetFile.parentFile?.mkdirs()
            if (plugin.getResource(resourcePath) != null) {
                plugin.saveResource(resourcePath, false)
            }
        }
        if (targetFile.exists()) {
            return YamlConfiguration.loadConfiguration(targetFile)
        }
        val stream = plugin.getResource(resourcePath)
        return if (stream != null) {
            InputStreamReader(stream, StandardCharsets.UTF_8).use { YamlConfiguration.loadConfiguration(it) }
        } else {
            YamlConfiguration()
        }
    }

    private fun loadFallbackRecipes(target: MutableList<ExtendedRecipeEntry>) {
        target.addAll(
            listOf(
                ExtendedRecipeEntry(
                    RecipeEntry("roasted_sweet_potato", ItemId.ROASTED_SWEET_POTATO, 4, SkillId.COOKING, 0, mapOf(ItemId.SNOW_VEGETABLE to 1), "防寒+5℃・体温小回復"),
                    8
                ),
                ExtendedRecipeEntry(
                    RecipeEntry("tonjiru", ItemId.TONJIRU, 5, SkillId.COOKING, 1, mapOf(ItemId.SNOW_VEGETABLE to 2, ItemId.FIREWOOD to 1), "中級耐寒バフ・即時解凍"),
                    15
                ),
                ExtendedRecipeEntry(
                    RecipeEntry("winter_coat_t1", ItemId.WINTER_COAT_T1, 1, SkillId.TECH, 1, mapOf(ItemId.FIREWOOD to 3, ItemId.SCRAP to 3), "耐寒+8℃"),
                    35
                ),
                ExtendedRecipeEntry(
                    RecipeEntry("mochi_launcher", ItemId.MOCHI_LAUNCHER, 1, SkillId.TECH, 1, mapOf(ItemId.FIREWOOD to 3, ItemId.SCRAP to 5), "お餅ランチャー"),
                    50
                ),
                ExtendedRecipeEntry(
                    RecipeEntry(
                        "kotatsu_trap",
                        ItemId.KOTATSU_TRAP,
                        1,
                        SkillId.TECH,
                        2,
                        mapOf(ItemId.FIREWOOD to 3, ItemId.SCRAP to 3, ItemId.WINTER_COAT_T1 to 1),
                        "橋や門前に設置し、野盗・子分を誘引して寝落ちさせる罠（周囲に微弱な暖気）"
                    ),
                    48
                ),
                ExtendedRecipeEntry(
                    RecipeEntry(
                        "karakuri_snowman_kit",
                        ItemId.KARAKURI_SNOWMAN_KIT,
                        1,
                        SkillId.TECH,
                        1,
                        mapOf(ItemId.FIREWOOD to 3, ItemId.SCRAP to 4, ItemId.FRESH_MOCHI to 4),
                        "橋や門前に設置する固定お餅砲台（同時上限2体・足止め専用）"
                    ),
                    40
                ),
                ExtendedRecipeEntry(
                    RecipeEntry(
                        "rescue_dog_whistle",
                        ItemId.RESCUE_DOG_WHISTLE,
                        1,
                        SkillId.TECH,
                        1,
                        mapOf(ItemId.FIREWOOD to 3, ItemId.SCRAP to 3, ItemId.SNOW_VEGETABLE to 2),
                        "氷漬け救助・資材回収・索敵吠えを行う救助犬を召喚（同時上限1体）"
                    ),
                    40
                ),
                ExtendedRecipeEntry(
                    RecipeEntry(
                        "snow_vehicle",
                        ItemId.SNOW_VEHICLE,
                        1,
                        SkillId.TECH,
                        2,
                        mapOf(ItemId.FIREWOOD to 4, ItemId.SCRAP to 6),
                        "橋・市街地を高速探索できる雪上軽トラ（車内防寒+9℃・荷台倉庫・除雪バンパー / 同時上限2台）"
                    ),
                    55
                ),
                ExtendedRecipeEntry(
                    RecipeEntry(
                        "roasted_beans",
                        ItemId.ROASTED_BEANS,
                        64,
                        SkillId.TECH,
                        1,
                        mapOf(ItemId.SNOW_VEGETABLE to 2),
                        "豆まきマシンガン用の福豆（64個・雪鬼/子分に1.5倍ダメージ）"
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
                        mapOf(ItemId.FIREWOOD to 4, ItemId.SCRAP to 8, ItemId.SNOW_VEGETABLE to 2),
                        "福豆を秒間10発で高速連射する節分兵器（鬼特効1.5倍）"
                    ),
                    60
                )
            )
        )
    }
}

internal object StarterSupplies {
    val vanilla = mapOf(Material.COOKED_SALMON to 6)
    val custom = mapOf(ItemId.ROASTED_MOCHI to 2)
    val setsubun = mapOf(ItemId.ROASTED_BEANS to 32, ItemId.FRESH_MOCHI to 12)
}
