package jp.contest.winter.setup

import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.body.DialogBody
import io.papermc.paper.registry.data.dialog.type.DialogType
import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.SeasonStage
import jp.contest.winter.api.ZoneId
import jp.contest.winter.ui.dialog.DialogLayout
import jp.contest.winter.ui.hud.UiGlyphs
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Sound
import org.bukkit.entity.Player
import kotlin.math.floor

/**
 * 管理者向けゲーム内セットアップ Dialog（設備配置・ワンド・ゾーン・破壊エリア・4ワールド割当・可視化・検証）。
 */
class SetupDialog(
    private val configManager: MapConfigManager,
    private val wandController: SetupWandController
) {
    private val mm = MiniMessage.miniMessage()

    private fun hasAdmin(player: Player): Boolean =
        player.isOp || player.hasPermission("winter.admin")

    fun resolveTargetAnchor(player: Player): AnchorPoint {
        val targetBlock = player.getTargetBlockExact(6)
        return if (targetBlock != null && !targetBlock.type.isAir) {
            AnchorPoint(
                x = targetBlock.x + 0.5,
                y = targetBlock.y + 1.0,
                z = targetBlock.z + 0.5,
                yaw = player.location.yaw,
                pitch = 0f
            )
        } else {
            val loc = player.location
            AnchorPoint(
                x = floor(loc.x) + 0.5,
                y = loc.y,
                z = floor(loc.z) + 0.5,
                yaw = loc.yaw,
                pitch = 0f
            )
        }
    }

    private fun fmt(a: AnchorPoint?): String =
        if (a == null) "<gray>[未設定]</gray>"
        else "<green>(${a.x.toInt()},${a.y.toInt()},${a.z.toInt()})</green>"

    fun openMain(player: Player) {
        if (!hasAdmin(player)) {
            player.sendMessage(mm.deserialize("<red>管理者権限（OP または winter.admin）が必要です。</red>"))
            return
        }
        val report = configManager.validate()
        val summary = if (report.isReady) {
            "<green>✔ 必須設定は完了しています</green>"
        } else {
            "<red>⚠ 未設定の必須項目が ${report.errors.size} 件あります</red>"
        }

        val header = Component.empty()
            .append(UiGlyphs.glyph(UiGlyphs.ICON_FLAME))
            .append(mm.deserialize(" <gold><bold>【マップ・設備セットアップ】</bold></gold>"))

        val buttons = listOf(
            btn("<gold>設備の座標設定</gold>", "<gray>鍋・大囲炉裏・管理盤・温度計・布団等</gray>") { p -> openStations(p) },
            btn("<yellow>範囲選択ワンドを受取る</yellow>", "<gray>左クリック pos1 / 右クリック pos2</gray>") { p ->
                wandController.giveWand(p)
            },
            btn("<aqua>ゾーン＆破壊エリア登録</aqua>", "<gray>WorldEdit またはワンドの選択範囲を温度ゾーン/修復範囲として保存</gray>") { p -> openRegions(p) },
            btn("<light_purple>4ワールド割当</light_purple>", "<gray>師走・正月・節分・立春のワールド設定</gray>") { p -> openWorlds(p) },
            btn("<green>全設定ポイント可視化</green>", "<gray>10秒間パーティクル＆ラベル表示</gray>") { p ->
                wandController.previewAllPoints(p)
            },
            btn("<white>設定チェック実行</white>", "<gray>不足している必須・推奨項目を一覧表示</gray>") { p ->
                sendValidationReport(p)
            },
            btn(
                "<gold>門前交渉イベント：${if (configManager.gateNegotiationEnabled) "ON" else "OFF"}</gold>",
                "<gray>クリックで設定を切り替えて保存します</gray>"
            ) { p ->
                if (!configManager.setGateNegotiationEnabled(!configManager.gateNegotiationEnabled)) {
                    p.sendMessage(mm.deserialize("<red>門前交渉イベントの設定を保存できませんでした。</red>"))
                }
                openMain(p)
            }
        )

        val closeBtn = ActionButton.builder(mm.deserialize("<gray>閉じる</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_SMALL)
            .build()

        player.showDialog(
            Dialog.create { builder ->
                builder.empty()
                    .base(
                        DialogBase.builder(header)
                            .canCloseWithEscape(true)
                            .pause(false)
                            .afterAction(DialogBase.DialogAfterAction.CLOSE)
                            .body(
                                listOf(
                                    DialogBody.plainMessage(
                                        mm.deserialize(
                                            "$summary\n<gray>現在ワールド:</gray> <white>${player.world.name}</white>\n" +
                                                "<gray>※座標設定は見ているブロック上（なければ足元）に登録されます</gray>"
                                        )
                                    )
                                )
                            )
                            .build()
                    )
                    .type(
                        DialogType.multiAction(buttons)
                            .exitAction(closeBtn)
                            .columns(DialogLayout.COLUMNS_TWO)
                            .build()
                    )
            }
        )
    }

    fun openStations(player: Player) {
        if (!hasAdmin(player)) return
        val a = configManager.currentConfig.mapAnchors
        val nabe = a.nabePots.firstOrNull()?.point
        val thermo = a.gateThermometers.firstOrNull()?.point
        val baseSpawn = a.playerSpawns.firstOrNull()

        val buttons = listOf(
            btn("<gold>大囲炉裏</gold> ${fmt(a.hearth)}", "<gray>ここを大囲炉裏の中心に設定</gray>") { p ->
                val loc = resolveTargetAnchor(p)
                configManager.setHearth(loc, p.world)
                notifySaved(p, "大囲炉裏", loc)
                openStations(p)
            },
            btn("<gold>調理鍋 (Nabe)</gold> ${fmt(nabe)}", "<gray>即座に鍋を配置・再生成</gray>") { p ->
                val loc = resolveTargetAnchor(p)
                configManager.setNabe(loc, p.world)
                notifySaved(p, "調理鍋", loc)
                openStations(p)
            },
            btn("<gold>餅つき臼</gold> ${fmt(configManager.mochiUsuAnchor)}", "<gray>即座に臼を配置・再生成</gray>") { p ->
                val loc = resolveTargetAnchor(p)
                configManager.setMochiUsu(loc, p.world)
                notifySaved(p, "餅つき臼", loc)
                openStations(p)
            },
            btn("<yellow>修復資材置き場</yellow> ${fmt(a.repairDepot)}", "<gray>資材納品ポイントを配置</gray>") { p ->
                val loc = resolveTargetAnchor(p)
                configManager.setRepairDepot(loc, p.world)
                notifySaved(p, "修復資材置き場", loc)
                openStations(p)
            },
            btn("<aqua>拠点管理盤</aqua> ${fmt(configManager.dashboardAnchor)}", "<gray>専用管理盤 Interaction を配置</gray>") { p ->
                val loc = resolveTargetAnchor(p)
                configManager.setDashboard(loc, p.world)
                notifySaved(p, "拠点管理盤", loc)
                openStations(p)
            },
            btn("<aqua>拠点車庫 (Garage)</aqua> ${fmt(configManager.garageAnchor)}", "<gray>雪上軽トラの召喚・駐車車庫を設定</gray>") { p ->
                val loc = resolveTargetAnchor(p)
                configManager.setGarage(loc, p.world)
                notifySaved(p, "拠点車庫", loc)
                openStations(p)
            },
            btn("<aqua>ゲート温度計</aqua> ${fmt(thermo)}", "<gray>耐寒診断 Interaction を配置</gray>") { p ->
                val loc = resolveTargetAnchor(p)
                configManager.setThermometer(loc, p.world)
                notifySaved(p, "ゲート温度計", loc)
                openStations(p)
            },
            btn("<white>ロビー待機所</white> ${fmt(a.lobbySpawn)}", "<gray>ロビースポーンを設定</gray>") { p ->
                val loc = resolveTargetAnchor(p)
                configManager.setLobbySpawn(loc)
                notifySaved(p, "ロビー待機所", loc)
                openStations(p)
            },
            btn("<green>拠点スポーン</green> ${fmt(baseSpawn)}", "<gray>試合開始スポーンを設定</gray>") { p ->
                val loc = resolveTargetAnchor(p)
                configManager.setBaseSpawn(loc)
                notifySaved(p, "拠点スポーン", loc)
                openStations(p)
            },
            btn("<light_purple>布団を追加</light_purple> <gray>(${a.futons.size}個)</gray>", "<gray>就寝 Interaction を追加</gray>") { p ->
                val loc = resolveTargetAnchor(p)
                configManager.addFuton(loc, p.world)
                notifySaved(p, "布団を追加", loc)
                openStations(p)
            },
            btn("<red>野盗スポーン追加</red> <gray>(${a.enemySpawns.cityBandits.size}箇所)</gray>", "<gray>野盗の出現地点を追加</gray>") { p ->
                val loc = resolveTargetAnchor(p)
                configManager.addBanditSpawn(loc)
                notifySaved(p, "野盗スポーン追加", loc)
                openStations(p)
            },
            btn("<dark_red>雪鬼スポーン設定</dark_red> ${fmt(a.enemySpawns.snowOniBoss)}", "<gray>第3節ボス出現地点を設定</gray>") { p ->
                val loc = resolveTargetAnchor(p)
                configManager.addOniSpawn(loc)
                notifySaved(p, "雪鬼スポーン", loc)
                openStations(p)
            },
            btn("<gray>← 戻る</gray>", "<gray>セットアップメニューへ戻る</gray>") { p -> openMain(p) }
        )

        val closeBtn = ActionButton.builder(mm.deserialize("<gray>閉じる</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_SMALL)
            .build()

        player.showDialog(
            Dialog.create { builder ->
                builder.empty()
                    .base(
                        DialogBase.builder(mm.deserialize("<gold><bold>【設備の座標設定】</bold></gold>"))
                            .canCloseWithEscape(true)
                            .pause(false)
                            .afterAction(DialogBase.DialogAfterAction.CLOSE)
                            .body(
                                listOf(
                                    DialogBody.plainMessage(
                                        mm.deserialize("<gray>ボタンを押すと見ているブロック上（なければ足元）へ即時配置・保存されます。</gray>")
                                    )
                                )
                            )
                            .build()
                    )
                    .type(
                        DialogType.multiAction(buttons)
                            .exitAction(closeBtn)
                            .columns(DialogLayout.COLUMNS_TWO)
                            .build()
                    )
            }
        )
    }

    private fun resolveSelectionOrNotify(player: Player): ResolvedSelection? {
        val wandBox = wandController.getSelectionBox(player.uniqueId)
        val weResult = WorldEditSelectionBridge.readSelection(player)
        return WorldEditSelectionBridge.resolveZoneSelection(wandBox, weResult) ?: run {
            val detail = mm.escapeTags(WorldEditSelectionBridge.buildMissingSelectionMessage(weResult))
            player.sendMessage(mm.deserialize("<red>$detail</red>"))
            null
        }
    }

    fun openRegions(player: Player) {
        if (!hasAdmin(player)) return
        val wandBox = wandController.getSelectionBox(player.uniqueId)
        val weResult = WorldEditSelectionBridge.readSelection(player)
        val resolved = WorldEditSelectionBridge.resolveZoneSelection(wandBox, weResult)
        val selText = if (resolved != null) {
            val rangeText = WorldEditSelectionBridge.formatBox(resolved.box)
            val providerLabel = mm.escapeTags(resolved.providerLabel)
            "<green>$rangeText</green> <gray>(取得元: $providerLabel)</gray>"
        } else {
            val hint = mm.escapeTags(WorldEditSelectionBridge.buildMissingSelectionMessage(weResult))
            "<yellow>$hint</yellow>"
        }

        fun zoneBtn(zone: ZoneId): ActionButton =
            btn("<aqua>${zone.displayName} (${zone.name})</aqua>", "<gray>選択範囲を温度ゾーンとして保存</gray>") { p ->
                val sel = resolveSelectionOrNotify(p)
                if (sel != null) {
                    configManager.setZone(zone, sel.box)
                    val rangeText = WorldEditSelectionBridge.formatBox(sel.box)
                    val providerLabel = mm.escapeTags(sel.providerLabel)
                    p.playSound(p.location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f)
                    p.sendMessage(
                        mm.deserialize(
                            "<green>[Setup]</green> ゾーン <aqua>${zone.displayName}</aqua> を保存しました。" +
                                " <gray>(取得元: $providerLabel / 範囲: $rangeText)</gray>"
                        )
                    )
                }
                openRegions(p)
            }

        val buttons = listOf(
            zoneBtn(ZoneId.MOUNTAIN),
            zoneBtn(ZoneId.BASE_TOWN),
            zoneBtn(ZoneId.BRIDGE_RIVER),
            zoneBtn(ZoneId.CITY),
            btn("<gold>破壊エリアを追加</gold> <gray>(${configManager.namedDestructibles.size}件)</gray>", "<gray>選択範囲を自動修復対象に追加</gray>") { p ->
                val sel = resolveSelectionOrNotify(p)
                if (sel != null) {
                    val name = "area_${configManager.namedDestructibles.size + 1}"
                    configManager.addDestructibleRegion(name, sel.box)
                    val rangeText = WorldEditSelectionBridge.formatBox(sel.box)
                    val providerLabel = mm.escapeTags(sel.providerLabel)
                    p.playSound(p.location, Sound.BLOCK_WOOD_PLACE, 0.8f, 1.2f)
                    p.sendMessage(
                        mm.deserialize(
                            "<green>[Setup]</green> 破壊エリア <yellow>$name</yellow> を追加しました。" +
                                " <gray>(取得元: $providerLabel / 範囲: $rangeText)</gray>"
                        )
                    )
                }
                openRegions(p)
            },
            btn("<yellow>破壊エリア可視化 (10秒)</yellow>", "<gray>登録済み破壊エリアをパーティクル表示</gray>") { p ->
                wandController.previewDestructibles(p)
            },
            btn("<gray>← 戻る</gray>", "<gray>セットアップメニューへ戻る</gray>") { p -> openMain(p) }
        )

        val closeBtn = ActionButton.builder(mm.deserialize("<gray>閉じる</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_SMALL)
            .build()

        player.showDialog(
            Dialog.create { builder ->
                builder.empty()
                    .base(
                        DialogBase.builder(mm.deserialize("<aqua><bold>【ゾーン＆破壊エリア登録】</bold></aqua>"))
                            .canCloseWithEscape(true)
                            .pause(false)
                            .afterAction(DialogBase.DialogAfterAction.CLOSE)
                            .body(listOf(DialogBody.plainMessage(mm.deserialize("<gray>選択範囲:</gray> $selText"))))
                            .build()
                    )
                    .type(
                        DialogType.multiAction(buttons)
                            .exitAction(closeBtn)
                            .columns(DialogLayout.COLUMNS_TWO)
                            .build()
                    )
            }
        )
    }

    fun openWorlds(player: Player) {
        if (!hasAdmin(player)) return
        val worlds = configManager.currentConfig.mapAnchors.worlds

        fun stageBtn(stage: SeasonStage): ActionButton {
            val current = worlds[stage] ?: stage.worldName
            return btn("<aqua>${stage.displayName}</aqua> <gray>[$current]</gray>", "<gray>現在ワールド '${player.world.name}' を割当</gray>") { p ->
                configManager.setWorld(stage, p.world.name)
                p.playSound(p.location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.3f)
                p.sendMessage(mm.deserialize("<green>[Setup]</green> ${stage.displayName} → <white>${p.world.name}</white> に設定しました。"))
                openWorlds(p)
            }
        }

        val buttons = listOf(
            stageBtn(SeasonStage.SHIWASU),
            stageBtn(SeasonStage.SHOGATSU),
            stageBtn(SeasonStage.SETSUBUN),
            stageBtn(SeasonStage.RISSHUN),
            btn("<gold><bold>全4節を現在ワールドに一括設定</bold></gold>", "<gray>1ワールドでテストする場合に最適</gray>") { p ->
                configManager.setAllWorlds(p.world.name)
                p.playSound(p.location, Sound.BLOCK_BELL_USE, 0.8f, 1.25f)
                p.sendMessage(mm.deserialize("<gold>[Setup]</gold> 全4節を <white>${p.world.name}</white> に一括設定しました！"))
                openWorlds(p)
            },
            btn("<gray>← 戻る</gray>", "<gray>セットアップメニューへ戻る</gray>") { p -> openMain(p) }
        )

        val closeBtn = ActionButton.builder(mm.deserialize("<gray>閉じる</gray>"))
            .width(DialogLayout.BUTTON_WIDTH_SMALL)
            .build()

        player.showDialog(
            Dialog.create { builder ->
                builder.empty()
                    .base(
                        DialogBase.builder(mm.deserialize("<light_purple><bold>【4ワールド割当】</bold></light_purple>"))
                            .canCloseWithEscape(true)
                            .pause(false)
                            .afterAction(DialogBase.DialogAfterAction.CLOSE)
                            .body(
                                listOf(
                                    DialogBody.plainMessage(
                                        mm.deserialize("<gray>現在いるワールド:</gray> <white><bold>${player.world.name}</bold></white>")
                                    )
                                )
                            )
                            .build()
                    )
                    .type(
                        DialogType.multiAction(buttons)
                            .exitAction(closeBtn)
                            .columns(DialogLayout.COLUMNS_TWO)
                            .build()
                    )
            }
        )
    }

    fun sendValidationReport(player: Player) {
        val report = configManager.validate()
        if (report.isReady && report.warnings.isEmpty()) {
            player.sendMessage(mm.deserialize("<green><bold>[設定チェック OK]</bold></green> すべての必須・推奨項目が揃っています！"))
            return
        }
        val sb = StringBuilder()
        sb.append(
            if (report.isReady) "<yellow><bold>[設定チェック: 開始可能]</bold></yellow>\n"
            else "<red><bold>[設定チェック: 不足あり]</bold></red>\n"
        )
        report.errors.forEach { sb.append("<red>✖ [必須] $it</red>\n") }
        report.warnings.forEach { sb.append("<yellow>△ [推奨] $it</yellow>\n") }
        player.sendMessage(mm.deserialize(sb.toString().trimEnd()))
    }

    private fun notifySaved(player: Player, label: String, anchor: AnchorPoint) {
        player.playSound(player.location, Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.85f, 1.3f)
        player.sendMessage(
            mm.deserialize("<green>[Setup]</green> $label を <white>(${anchor.x.toInt()}, ${anchor.y.toInt()}, ${anchor.z.toInt()})</white> に保存＆即時配置しました。")
        )
    }

    private fun btn(label: String, tooltip: String, onClick: (Player) -> Unit): ActionButton =
        ActionButton.builder(mm.deserialize(label))
            .tooltip(mm.deserialize(tooltip))
            .width(DialogLayout.BUTTON_WIDTH_WIDE)
            .action(
                DialogAction.customClick(
                    { _, audience ->
                        val p = audience as? Player ?: return@customClick
                        if (!hasAdmin(p)) {
                            p.sendMessage(mm.deserialize("<red>管理者権限が必要です。</red>"))
                            return@customClick
                        }
                        onClick(p)
                    },
                    DialogLayout.freshOptions()
                )
            )
            .build()
}
