package jp.contest.winter.ui.dialog

import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.body.DialogBody
import io.papermc.paper.registry.data.dialog.type.DialogType
import jp.contest.winter.api.TemperatureService
import jp.contest.winter.ui.hud.UiGlyphs
import jp.contest.winter.world.SnowVehicleService
import jp.contest.winter.world.VehicleBalance
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.entity.Player

/**
 * 雪上軽トラ／除雪バギーの荷台倉庫 Dialog（Paper Dialog API 準拠・チェストGUI禁止）。
 * 一括積載・全取り出し・拠点駐車時の修復資材直接納品・積載一覧プレビューを提供。
 */
object VehicleCargoDialog {
    private val mm = MiniMessage.miniMessage()

    fun create(
        player: Player,
        vehicleId: String,
        vehicleService: SnowVehicleService,
        temperature: TemperatureService,
        onReopen: (Player, String) -> Unit
    ): Dialog? {
        val state = vehicleService.getVehicleState(vehicleId) ?: return null
        val total = state.totalCargoCount()
        val cap = VehicleBalance.MAX_CARGO_ITEMS
        val ratio = (total.toDouble() / cap.toDouble()).coerceIn(0.0, 1.0)
        val parkedInBase = vehicleService.isVehicleParkedInBase(state)
        val repairPts = state.estimatedRepairPoints()

        val header = Component.empty()
            .append(UiGlyphs.glyph(UiGlyphs.ICON_SHIELD))
            .append(mm.deserialize(" <aqua><bold>【雪上軽トラ・荷台倉庫】</bold></aqua>"))

        val parkStatus = if (parkedInBase) {
            "<green>✔ 拠点エリア内（荷台から直接納品 可能）</green>"
        } else {
            "<gray>拠点エリア外（直接納品は拠点内で駐車中のみ有効）</gray>"
        }

        val bodies = mutableListOf<DialogBody>()
        bodies.add(
            DialogBody.plainMessage(
                Component.empty()
                    .append(mm.deserialize("<gray>積載量:</gray> <white><bold>$total</bold> / $cap 個</white>  "))
                    .append(UiGlyphs.barNabe(ratio))
                    .append(
                        mm.deserialize(
                            "\n$parkStatus\n" +
                                "<gray>納品換算:</gray> <gold>+$repairPts pt</gold> " +
                                "<dark_gray>(野菜・餅など非修復資源は荷台に残ります)</dark_gray>"
                        )
                    )
            )
        )

        if (state.cargo.isEmpty()) {
            bodies.add(
                DialogBody.plainMessage(
                    mm.deserialize("<gray>現在、荷台は空です。「手持ち資源を一括積載」で資源を積めます。</gray>")
                )
            )
        } else {
            bodies.add(DialogBody.plainMessage(mm.deserialize("<yellow><bold>― 積載一覧 ―</bold></yellow>")))
            for ((key, count) in state.cargo) {
                val preview = vehicleService.createPreviewItem(key, count.coerceIn(1, 64))
                val pts = key.repairPoints()
                val ptsNote = if (pts > 0) " <gray>(修復 +${pts * count}pt)</gray>" else " <dark_gray>(食料・弾薬資源)</dark_gray>"
                bodies.add(
                    DialogBody.item(preview)
                        .description(
                            DialogBody.plainMessage(
                                mm.deserialize("<white>${key.displayName()}</white> <yellow>×$count</yellow>$ptsNote")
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

        fun validateAccessible(p: Player): Boolean {
            if (temperature.isFrozen(p.uniqueId)) {
                p.sendMessage(mm.deserialize("<aqua>氷漬け中のため荷台を操作できません。</aqua>"))
                return false
            }
            val current = vehicleService.getVehicleState(vehicleId)
            if (current == null) {
                p.sendMessage(mm.deserialize("<gray>この車両はすでに回収または撤去されています。</gray>"))
                return false
            }
            val world = Bukkit.getWorld(current.worldName)
            if (world == null || p.world != world) {
                p.sendMessage(mm.deserialize("<gray>車両が別ワールドにあるため操作できません。</gray>"))
                return false
            }
            val distSq = p.location.distanceSquared(Location(world, current.x, current.y, current.z))
            if (distSq > 64.0) {
                p.sendMessage(mm.deserialize("<yellow>車両から離れすぎています。</yellow>"))
                return false
            }
            return true
        }

        val loadBtn = ActionButton.builder(mm.deserialize("<gold>手持ち資源を一括積載</gold>"))
            .tooltip(mm.deserialize("<gray>薪・スクラップ・雪中野菜・餅・原木等を荷台へ一括積載</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
            .action(
                DialogAction.customClick(
                    { _, audience ->
                        val p = audience as? Player ?: return@customClick
                        if (!validateAccessible(p)) return@customClick
                        vehicleService.loadPlayerResources(p, vehicleId)
                        onReopen(p, vehicleId)
                    },
                    DialogLayout.freshOptions()
                )
            )
            .build()

        val withdrawBtn = ActionButton.builder(mm.deserialize("<aqua>荷台の資源をすべて取り出す</aqua>"))
            .tooltip(mm.deserialize("<gray>荷台の資源をインベントリへ回収（満杯分は荷台に残留）</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
            .action(
                DialogAction.customClick(
                    { _, audience ->
                        val p = audience as? Player ?: return@customClick
                        if (!validateAccessible(p)) return@customClick
                        vehicleService.withdrawAllCargo(p, vehicleId)
                        onReopen(p, vehicleId)
                    },
                    DialogLayout.freshOptions()
                )
            )
            .build()

        val depositLabel = if (parkedInBase && repairPts > 0) {
            "<green>荷台から修復資材へ納品 (+${repairPts}pt)</green>"
        } else {
            "<gray>荷台から修復資材へ納品</gray>"
        }
        val depositBtn = ActionButton.builder(mm.deserialize(depositLabel))
            .tooltip(
                mm.deserialize(
                    if (parkedInBase) "<gray>薪・スクラップ・応急修復材・原木等を拠点へ直接納品</gray>"
                    else "<red>拠点エリア内に駐車中のみ利用できます</red>"
                )
            )
            .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
            .action(
                DialogAction.customClick(
                    { _, audience ->
                        val p = audience as? Player ?: return@customClick
                        if (!validateAccessible(p)) return@customClick
                        vehicleService.depositRepairMaterialsFromCargo(p, vehicleId)
                        onReopen(p, vehicleId)
                    },
                    DialogLayout.freshOptions()
                )
            )
            .build()

        val actions = mutableListOf(loadBtn, withdrawBtn, depositBtn)

        if (state.driverId == null && state.cargo.isEmpty()) {
            actions.add(
                ActionButton.builder(mm.deserialize("<yellow>車両をアイテム回収</yellow>"))
                    .tooltip(mm.deserialize("<gray>荷台が空の車両をアイテムとして回収します</gray>"))
                    .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
                    .action(
                        DialogAction.customClick(
                            { _, audience ->
                                val p = audience as? Player ?: return@customClick
                                if (!validateAccessible(p)) return@customClick
                                vehicleService.packVehicleToItem(p, vehicleId)
                            },
                            DialogLayout.freshOptions()
                        )
                    )
                    .build()
            )
        } else if (state.driverId == null) {
            actions.add(
                ActionButton.builder(mm.deserialize("<white>運転席へ乗車</white>"))
                    .tooltip(mm.deserialize("<gray>この車両の運転席に乗車します</gray>"))
                    .width(DialogLayout.BUTTON_WIDTH_MEDIUM)
                    .action(
                        DialogAction.customClick(
                            { _, audience ->
                                val p = audience as? Player ?: return@customClick
                                if (!validateAccessible(p)) return@customClick
                                vehicleService.mountDriver(p, vehicleId)
                            },
                            DialogLayout.freshOptions()
                        )
                    )
                    .build()
            )
        }

        val closeBtn = ActionButton.builder(mm.deserialize("<gray>閉じる</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_SMALL)
            .build()

        return Dialog.create { builder ->
            builder.empty()
                .base(
                    DialogBase.builder(header)
                        .canCloseWithEscape(true)
                        .pause(false)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(bodies)
                        .build()
                )
                .type(
                    DialogType.multiAction(actions)
                        .exitAction(closeBtn)
                        .columns(DialogLayout.COLUMNS_TWO)
                        .build()
                )
        }
    }
}
