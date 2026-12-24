package jp.contest.winter.ui.dialog

import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.body.DialogBody
import io.papermc.paper.registry.data.dialog.type.DialogType
import jp.contest.winter.api.GamePhase
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.SessionService
import jp.contest.winter.api.TemperatureService
import jp.contest.winter.skill.SkillServiceImpl
import jp.contest.winter.ui.hud.HudLayout
import jp.contest.winter.ui.hud.UiGlyphs
import jp.contest.winter.world.BaseDefenseServiceImpl
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.format.NamedTextColor
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Sound
import org.bukkit.entity.Player
import kotlin.math.roundToInt

/**
 * 拠点管理盤 Dialog（モック準拠: 大囲炉裏HP / 外気温 / 修復資材 / 就寝状況＋アクションボタン）。
 */
object BaseDashboardDialog {
    private val mm = MiniMessage.miniMessage()

    fun create(
        player: Player,
        session: SessionService,
        baseDefense: BaseDefenseServiceImpl,
        temperature: TemperatureService,
        skill: SkillServiceImpl,
        onOpenCold: (Player) -> Unit,
        onOpenRecipe: (Player) -> Unit,
        onOpenAllySummon: (Player) -> Unit,
        onSummonVehicleAtGarage: (Player) -> Unit = {},
        onReopen: (Player) -> Unit,
        onOpenNegotiation: ((Player) -> Unit)? = null,
        allyCounts: Pair<Int, Int> = 0 to 0
    ): Dialog {
        val hp = baseDefense.hearthHp.roundToInt()
        val maxHp = baseDefense.hearthMaxHp.roundToInt().coerceAtLeast(1)
        val hpRatio = (baseDefense.hearthHp / baseDefense.hearthMaxHp.coerceAtLeast(1.0)).coerceIn(0.0, 1.0)
        val hpBadge = when {
            hpRatio >= 0.6 -> "<green>[安定]</green>"
            hpRatio >= 0.3 -> "<yellow>[注意]</yellow>"
            else -> "<red><bold>[危険]</bold></red>"
        }

        val stage = session.currentStage
        val ambientC = temperature.getAmbientTemperature(player.location, stage).roundToInt()
        val remainingText = session.remainingSeconds?.let { sec ->
            "残り %02d:%02d".format(sec / 60, sec % 60)
        } ?: if (stage.hasTimeLimit) "--:--" else "∞ ボス戦"

        val pool = baseDefense.repairMaterialPool
        val broken = baseDefense.getBrokenBlocks().size
        val sleep = session.getSleepStatus()

        val header = Component.empty()
            .append(UiGlyphs.glyph(UiGlyphs.ICON_FLAME))
            .append(mm.deserialize(" <gold><bold>【拠点管理盤】山麓の町</bold></gold>"))

        val bodyComponent = Component.empty()
            .append(UiGlyphs.glyph(UiGlyphs.ICON_FLAME))
            .append(mm.deserialize(" <gold>大囲炉裏HP</gold> $hpBadge  <white><bold>$hp</bold> / $maxHp</white>  <gray>(強化Lv.${baseDefense.hearthUpgradeLevel})</gray>\n"))
            .append(UiGlyphs.barHearth(hpRatio))
            .append(mm.deserialize("\n\n"))
            .append(UiGlyphs.glyph(UiGlyphs.ICON_THERMOMETER))
            .append(mm.deserialize(" <aqua>外気温</aqua> <white><bold>${ambientC}℃</bold></white>  <gray>| ${stage.displayName} / $remainingText</gray>\n"))
            .append(UiGlyphs.glyph(UiGlyphs.ICON_SHIELD))
            .append(mm.deserialize(" <yellow>修復資材</yellow> <white><bold>$pool</bold> / ${HudLayout.REPAIR_POOL_DISPLAY_CAP}</white>  <gray>(破損 ${broken}箇所)</gray>\n"))
            .append(UiGlyphs.glyph(UiGlyphs.ICON_FUTON))
            .append(mm.deserialize(" <aqua>就寝状況</aqua> <white><bold>${sleep.sleepingCount}</bold> / ${sleep.requiredCount}人</white>  <gray>(全員就寝で次節へ)</gray>\n"))
            .append(UiGlyphs.glyph(UiGlyphs.ICON_MOCHI))
            .append(mm.deserialize(" <green>味方稼働</green> <aqua>雪だるま ${allyCounts.first}/2</aqua><gray>・</gray><gold>犬 ${allyCounts.second}/1</gold>"))

        val depositBtn = ActionButton.builder(mm.deserialize("<gold>資材を納品</gold>"))
            .tooltip(mm.deserialize("<gray>手持ちの薪・スクラップ・応急修復材を一括納品</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
            .action(
                DialogAction.customClick(
                    { _, audience ->
                        val p = audience as? Player ?: return@customClick
                        if (session.phase != GamePhase.ACTIVE) {
                            p.sendMessage(mm.deserialize("<gray>試合中のみ操作できます。</gray>"))
                            return@customClick
                        }
                        if (temperature.isFrozen(p.uniqueId)) {
                            p.sendMessage(mm.deserialize("<aqua>氷漬け中のため操作できません。</aqua>"))
                            return@customClick
                        }
                        val firewood = skill.countItem(p, ItemId.FIREWOOD)
                        val scrap = skill.countItem(p, ItemId.SCRAP)
                        val kit = skill.countItem(p, ItemId.REPAIR_KIT)
                        val totalPoints = firewood * 2 + scrap * 2 + kit * 5
                        if (totalPoints <= 0) {
                            p.sendMessage(mm.deserialize("<gray>納品できる資材（薪・スクラップ・応急修復材）がありません。</gray>"))
                        } else {
                            skill.consumeItem(p, ItemId.FIREWOOD, firewood)
                            skill.consumeItem(p, ItemId.SCRAP, scrap)
                            skill.consumeItem(p, ItemId.REPAIR_KIT, kit)
                            val newPool = baseDefense.depositRepairMaterials(totalPoints)
                            p.playSound(p.location, Sound.BLOCK_WOOD_PLACE, 0.9f, 1.15f)
                            p.sendMessage(
                                mm.deserialize("<green>[納品完了]</green> 修復資材 <white>+$totalPoints</white>（合計: $newPool）")
                            )
                        }
                        onReopen(p)
                    },
                    DialogLayout.freshOptions()
                )
            )
            .build()

        val coldBtn = ActionButton.builder(mm.deserialize("<aqua>耐寒診断</aqua>"))
            .tooltip(mm.deserialize("<gray>現在地の気温と耐寒内訳を診断</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
            .action(
                DialogAction.customClick(
                    { _, audience ->
                        val p = audience as? Player ?: return@customClick
                        onOpenCold(p)
                    },
                    DialogLayout.freshOptions()
                )
            )
            .build()

        val recipeBtn = ActionButton.builder(mm.deserialize("<yellow>レシピ＆クラフト</yellow>"))
            .tooltip(mm.deserialize("<gray>スキルLv・料理レシピ・技術クラフト一覧</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
            .action(
                DialogAction.customClick(
                    { _, audience ->
                        val p = audience as? Player ?: return@customClick
                        onOpenRecipe(p)
                    },
                    DialogLayout.freshOptions()
                )
            )
            .build()

        val fwNeed = DialogLayout.HEARTH_UPGRADE_FIREWOOD_COST
        val scNeed = DialogLayout.HEARTH_UPGRADE_SCRAP_COST
        val upgradeBtn = ActionButton.builder(mm.deserialize("<red>大囲炉裏を強化</red>"))
            .tooltip(mm.deserialize("<gray>薪×$fwNeed・スクラップ×$scNeed で最大HP+${DialogLayout.HEARTH_UPGRADE_HP_BONUS.toInt()} & 暖かさ半径+${DialogLayout.HEARTH_UPGRADE_RADIUS_BONUS.toInt()}m</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
            .action(
                DialogAction.customClick(
                    { _, audience ->
                        val p = audience as? Player ?: return@customClick
                        if (session.phase != GamePhase.ACTIVE) {
                            p.sendMessage(mm.deserialize("<gray>試合中のみ操作できます。</gray>"))
                            return@customClick
                        }
                        if (temperature.isFrozen(p.uniqueId)) {
                            p.sendMessage(mm.deserialize("<aqua>氷漬け中のため強化できません。</aqua>"))
                            return@customClick
                        }
                        if (skill.countItem(p, ItemId.FIREWOOD) < fwNeed || skill.countItem(p, ItemId.SCRAP) < scNeed) {
                            p.sendMessage(mm.deserialize("<red>素材不足です（必要: 薪×$fwNeed / スクラップ×$scNeed）</red>"))
                        } else {
                            skill.consumeItem(p, ItemId.FIREWOOD, fwNeed)
                            skill.consumeItem(p, ItemId.SCRAP, scNeed)
                            val lv = baseDefense.upgradeHearth(
                                DialogLayout.HEARTH_UPGRADE_HP_BONUS,
                                DialogLayout.HEARTH_UPGRADE_RADIUS_BONUS
                            )
                            p.playSound(p.location, Sound.BLOCK_ANVIL_USE, 0.9f, 1.25f)
                            p.sendMessage(
                                mm.deserialize(
                                    "<gold><bold>[大囲炉裏 強化]</bold></gold> 強化Lv.<yellow>$lv</yellow> に上昇！ " +
                                        "<gray>(最大HP ${baseDefense.hearthMaxHp.toInt()} / 半径 +${baseDefense.hearthRadiusBonus.toInt()}m)</gray>"
                                )
                            )
                        }
                        onReopen(p)
                    },
                    DialogLayout.freshOptions()
                )
            )
            .build()

        val summonBtn = ActionButton.builder(mm.deserialize("<green>味方召喚</green>"))
            .tooltip(mm.deserialize("<gray>カラクリ雪だるま（最大2体）・救助犬（最大1体）を召喚</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
            .action(
                DialogAction.customClick(
                    { _, audience ->
                        val p = audience as? Player ?: return@customClick
                        onOpenAllySummon(p)
                    },
                    DialogLayout.freshOptions()
                )
            )
            .build()

        val garageBtn = ActionButton.builder(mm.deserialize("<aqua>車庫へ軽トラ配備</aqua>"))
            .tooltip(mm.deserialize("<gray>車両アイテム所持 または 技術Lv.2＋薪×3・スクラップ×5 で車庫へ配備</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
            .action(
                DialogAction.customClick(
                    { _, audience ->
                        val p = audience as? Player ?: return@customClick
                        if (session.phase != GamePhase.ACTIVE) {
                            p.sendMessage(mm.deserialize("<gray>試合中のみ操作できます。</gray>"))
                            return@customClick
                        }
                        onSummonVehicleAtGarage(p)
                        onReopen(p)
                    },
                    DialogLayout.freshOptions()
                )
            )
            .build()

        val closeBtn = ActionButton.builder(Component.text("閉じる", NamedTextColor.GRAY))
            .width(DialogLayout.BUTTON_WIDTH_SMALL)
            .build()

        val buttons = buildList {
            if (onOpenNegotiation != null) {
                add(ActionButton.builder(mm.deserialize("<gold><bold>【発生中】野盗と門前交渉</bold></gold>"))
                    .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
                    .action(DialogAction.customClick(
                        { _, audience -> (audience as? Player)?.let(onOpenNegotiation) },
                        DialogLayout.freshOptions()
                    ))
                    .build())
            }
            addAll(listOf(depositBtn, coldBtn, recipeBtn, upgradeBtn, summonBtn, garageBtn))
        }
        return Dialog.create { builder ->
            builder.empty()
                .base(
                    DialogBase.builder(header)
                        .canCloseWithEscape(true)
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(listOf(DialogBody.plainMessage(bodyComponent)))
                        .build()
                )
                .type(
                    DialogType.multiAction(buttons)
                        .exitAction(closeBtn)
                        .columns(DialogLayout.COLUMNS_TWO)
                        .build()
                )
        }
    }
}
