package jp.contest.winter.ui.dialog

import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.body.DialogBody
import io.papermc.paper.registry.data.dialog.type.DialogType
import jp.contest.winter.api.GamePhase
import jp.contest.winter.api.SessionService
import jp.contest.winter.combat.AllySummonBalance
import jp.contest.winter.combat.AllySummonService
import jp.contest.winter.combat.AllyType
import jp.contest.winter.skill.SkillServiceImpl
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.entity.Player

/**
 * 味方NPC召喚（カラクリ雪だるま／町内会の救助犬）Dialog。
 * docs/dialog-api-ref.md 記載の実在APIのみ使用。
 */
object AllySummonDialog {
    private val mm = MiniMessage.miniMessage()

    fun create(
        player: Player,
        session: SessionService,
        allySummon: AllySummonService,
        skill: SkillServiceImpl,
        onReopen: (Player) -> Unit,
        onBackToBase: (Player) -> Unit
    ): Dialog {
        val (snowCount, dogCount) = allySummon.getActiveCounts()
        val snowStates = allySummon.getActiveStates(AllyType.SNOWMAN)
        val dogStates = allySummon.getActiveStates(AllyType.DOG)

        val snowCostText = AllySummonBalance.SNOWMAN_SUMMON_COST.entries
            .joinToString(" + ") { (id, cnt) -> "${id.displayName}×$cnt" }
        val dogCostText = AllySummonBalance.DOG_SUMMON_COST.entries
            .joinToString(" + ") { (id, cnt) -> "${id.displayName}×$cnt" }

        val snowTimerText = if (snowStates.isEmpty()) {
            "<gray>未設置</gray>"
        } else {
            snowStates.mapIndexed { idx, s -> "<aqua>#${idx + 1}: ${s.remainingSeconds()}秒</aqua>" }.joinToString(" / ")
        }
        val dogTimerText = if (dogStates.isEmpty()) {
            "<gray>未召喚</gray>"
        } else {
            "<gold>残り ${dogStates.first().remainingSeconds()}秒</gold>"
        }

        val bodies = mutableListOf<DialogBody>()
        bodies.add(
            DialogBody.plainMessage(
                mm.deserialize(
                    "<white>現在の味方稼働：</white><aqua>雪だるま $snowCount/${AllySummonBalance.MAX_SNOWMEN}</aqua> <gray>/</gray> " +
                        "<gold>救助犬 $dogCount/${AllySummonBalance.MAX_DOGS}</gold>\n" +
                        "<gray>温かい料理・飲み物を味方NPCへ右クリックで差し入れると温かさタイマーを延長できます。</gray>"
                )
            )
        )

        val snowItem = skill.createItem(AllySummonBalance.kitItemFor(AllyType.SNOWMAN), 1)
        bodies.add(
            DialogBody.item(snowItem)
                .description(
                    DialogBody.plainMessage(
                        mm.deserialize(
                            "<aqua><bold>カラクリ雪だるま</bold></aqua> <gray>($snowCount/${AllySummonBalance.MAX_SNOWMEN})</gray>  $snowTimerText\n" +
                                "<gray>必要素材: $snowCostText</gray>\n" +
                                "<dark_gray>射程15mの固定お餅砲台（足止め専用・餅詰まりは発動しません）</dark_gray>"
                        )
                    )
                )
                .showDecorations(true)
                .showTooltip(true)
                .width(16)
                .height(16)
                .build()
        )

        val dogItem = skill.createItem(AllySummonBalance.kitItemFor(AllyType.DOG), 1)
        bodies.add(
            DialogBody.item(dogItem)
                .description(
                    DialogBody.plainMessage(
                        mm.deserialize(
                            "<gold><bold>町内会の救助犬</bold></gold> <gray>($dogCount/${AllySummonBalance.MAX_DOGS})</gray>  $dogTimerText\n" +
                                "<gray>必要素材: $dogCostText</gray>\n" +
                                "<dark_gray>①氷漬け救助 ②ドロップ資材自動回収 ③索敵吠え(周囲20m発光)</dark_gray>"
                        )
                    )
                )
                .showDecorations(true)
                .showTooltip(true)
                .width(16)
                .height(16)
                .build()
        )

        val summonSnowBtn = ActionButton.builder(mm.deserialize("<aqua>雪だるまをここへ召喚</aqua>"))
            .tooltip(mm.deserialize("<gray>$snowCostText を消費して現在地へ設置</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
            .action(
                DialogAction.customClick(
                    { _, audience ->
                        val p = audience as? Player ?: return@customClick
                        if (session.phase != GamePhase.ACTIVE) {
                            p.sendMessage(mm.deserialize("<gray>試合中のみ操作できます。</gray>"))
                            return@customClick
                        }
                        allySummon.trySummonWithMaterials(p, AllyType.SNOWMAN, p.location)
                        onReopen(p)
                    },
                    DialogLayout.freshOptions()
                )
            )
            .build()

        val kitSnowBtn = ActionButton.builder(mm.deserialize("<white>雪だるまキット作成</white>"))
            .tooltip(mm.deserialize("<gray>橋・門前へ持ち運んで右クリック設置できるキットを作成</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
            .action(
                DialogAction.customClick(
                    { _, audience ->
                        val p = audience as? Player ?: return@customClick
                        if (session.phase != GamePhase.ACTIVE) {
                            p.sendMessage(mm.deserialize("<gray>試合中のみ操作できます。</gray>"))
                            return@customClick
                        }
                        allySummon.tryCreateKitWithMaterials(p, AllyType.SNOWMAN)
                        onReopen(p)
                    },
                    DialogLayout.freshOptions()
                )
            )
            .build()

        val summonDogBtn = ActionButton.builder(mm.deserialize("<gold>救助犬をここへ召喚</gold>"))
            .tooltip(mm.deserialize("<gray>$dogCostText を消費して現在地へ召喚</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
            .action(
                DialogAction.customClick(
                    { _, audience ->
                        val p = audience as? Player ?: return@customClick
                        if (session.phase != GamePhase.ACTIVE) {
                            p.sendMessage(mm.deserialize("<gray>試合中のみ操作できます。</gray>"))
                            return@customClick
                        }
                        allySummon.trySummonWithMaterials(p, AllyType.DOG, p.location)
                        onReopen(p)
                    },
                    DialogLayout.freshOptions()
                )
            )
            .build()

        val backBtn = ActionButton.builder(mm.deserialize("<gray>拠点管理盤へ</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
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

        val closeBtn = ActionButton.builder(mm.deserialize("<gray>閉じる</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_SMALL)
            .build()

        return Dialog.create { builder ->
            builder.empty()
                .base(
                    DialogBase.builder(mm.deserialize("<aqua><bold>【味方NPC召喚】町内会サポート</bold></aqua>"))
                        .canCloseWithEscape(true)
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .build()
                )
                .type(
                    DialogType.multiAction(listOf(summonSnowBtn, kitSnowBtn, summonDogBtn, backBtn))
                        .exitAction(closeBtn)
                        .columns(DialogLayout.COLUMNS_TWO)
                        .build()
                )
        }
    }
}
