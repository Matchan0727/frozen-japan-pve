package jp.contest.winter.core

import com.mojang.brigadier.Command
import com.mojang.brigadier.LiteralMessage
import com.mojang.brigadier.arguments.DoubleArgumentType
import com.mojang.brigadier.arguments.IntegerArgumentType
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.context.CommandContext
import io.papermc.paper.command.brigadier.CommandSourceStack
import io.papermc.paper.command.brigadier.Commands
import io.papermc.paper.dialog.Dialog
import jp.contest.winter.api.EnemyType
import jp.contest.winter.api.FadeStyle
import jp.contest.winter.api.GamePhase
import jp.contest.winter.api.ItemId
import jp.contest.winter.api.SeasonStage
import jp.contest.winter.api.SkillId
import jp.contest.winter.api.ThawSource
import jp.contest.winter.api.TimePreset
import jp.contest.winter.api.ToastPriority
import jp.contest.winter.api.WinterServices
import jp.contest.winter.api.ZoneId
import jp.contest.winter.combat.AllySummonService
import jp.contest.winter.combat.AllyType
import jp.contest.winter.combat.CombatServiceImpl
import jp.contest.winter.combat.KotatsuTrapService
import jp.contest.winter.cooking.MochiUsuStation
import jp.contest.winter.cooking.NabeStationService
import jp.contest.winter.display.bettermodel.BetterModelAssetDeployer
import jp.contest.winter.display.bettermodel.ModelBridge
import jp.contest.winter.display.bettermodel.ModelConfig
import jp.contest.winter.resourcepack.ResourcePackService
import jp.contest.winter.setup.MapConfigManager
import jp.contest.winter.setup.SetupDialog
import jp.contest.winter.combat.GateChoice
import jp.contest.winter.setup.SetupWandController
import jp.contest.winter.setup.WorldEditSelectionBridge
import jp.contest.winter.skill.SkillServiceImpl
import jp.contest.winter.temp.TemperatureServiceImpl
import jp.contest.winter.ui.dialog.DialogService
import jp.contest.winter.ui.dialog.DialogTestScreens
import jp.contest.winter.ui.hud.HudServiceImpl
import jp.contest.winter.world.BaseDefenseServiceImpl
import jp.contest.winter.world.SnowVehicleService
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Bukkit
import org.bukkit.attribute.Attribute
import org.bukkit.entity.Player

object WinterCommand {

    private val miniMessage = MiniMessage.miniMessage()

    fun register(
        commands: Commands,
        services: WinterServices,
        sessionImpl: SessionServiceImpl,
        baseDefenseImpl: BaseDefenseServiceImpl,
        temperatureImpl: TemperatureServiceImpl,
        hudImpl: HudServiceImpl,
        sleepController: SleepController,
        skillImpl: SkillServiceImpl,
        nabeStationService: NabeStationService,
        mochiUsuStation: MochiUsuStation,
        dialogService: DialogService,
        mapConfigManager: MapConfigManager,
        setupWandController: SetupWandController,
        setupDialog: SetupDialog,
        combatImpl: CombatServiceImpl,
        resourcePackService: ResourcePackService,
        kotatsuTrapService: KotatsuTrapService,
        allySummonService: AllySummonService,
        snowVehicleService: SnowVehicleService,
        modelBridge: ModelBridge,
        modelConfig: ModelConfig,
        modelAssetDeployer: BetterModelAssetDeployer,
        requestBetterModelReload: () -> Boolean
    ) {
        val modelCommand = ModelDebugCommand.buildSubcommand(
            modelBridgeProvider = { modelBridge },
            modelConfigProvider = { modelConfig },
            onEntityAttached = { entity, modelId ->
                combatImpl.syncAttachedModelOverride(entity, modelId)
            }
        ).then(
            Commands.literal("deploy")
                .requires { WinterPermissions.hasAdmin(it) }
                .executes { ctx ->
                    val sender = ctx.source.sender
                    val result = modelAssetDeployer.deploy(force = true)
                    sender.sendMessage(Component.text(result.summary()))
                    if (result.changedModelIds.isNotEmpty()) {
                        val message = if (requestBetterModelReload()) {
                            "BetterModel にモデルの再読み込みを要求しました。"
                        } else {
                            "BetterModel の再読み込みを要求できませんでした。BetterModel の稼働状況を確認してください。"
                        }
                        sender.sendMessage(Component.text(message))
                    }
                    if (result.error || result.failedFiles > 0) 0 else Command.SINGLE_SUCCESS
                }
        )

        val root = Commands.literal("winter")
            .then(modelCommand)
            .then(
                Commands.literal("status")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .executes { ctx -> showStatus(ctx, services, baseDefenseImpl) }
            )
            .then(
                Commands.literal("result")
                    .requires { it.sender.hasPermission(WinterPermissions.RESULT) }
                    .executes { ctx -> openDialogWith(ctx, dialogService::openLatestResult) }
            )
            .then(
                Commands.literal("start")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .executes { ctx -> startWithPreset(ctx, sessionImpl, null) }
                    .then(Commands.literal("quick").executes { ctx -> startWithPreset(ctx, sessionImpl, TimePreset.QUICK) })
                    .then(Commands.literal("standard").executes { ctx -> startWithPreset(ctx, sessionImpl, TimePreset.STANDARD) })
                    .then(Commands.literal("long").executes { ctx -> startWithPreset(ctx, sessionImpl, TimePreset.LONG) })
            )
            .then(
                Commands.literal("stop")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .executes { ctx ->
                        sessionImpl.stopSession()
                        ctx.source.sender.sendMessage(miniMessage.deserialize("<yellow>セッションを停止し、状態をリセットしました。</yellow>"))
                        Command.SINGLE_SUCCESS
                    }
            )
            .then(
                Commands.literal("stage")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .then(Commands.literal("shiwasu").executes { ctx -> forceStage(ctx, sessionImpl, SeasonStage.SHIWASU, FadeStyle.BLACKOUT) })
                    .then(Commands.literal("shogatsu").executes { ctx -> forceStage(ctx, sessionImpl, SeasonStage.SHOGATSU, FadeStyle.BLACKOUT) })
                    .then(Commands.literal("setsubun").executes { ctx -> forceStage(ctx, sessionImpl, SeasonStage.SETSUBUN, FadeStyle.BLACKOUT) })
                    .then(Commands.literal("risshun").executes { ctx -> forceStage(ctx, sessionImpl, SeasonStage.RISSHUN, FadeStyle.WHITEOUT) })
            )
            .then(
                Commands.literal("sleep")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .then(
                        Commands.literal("toggle")
                            .executes { ctx ->
                                val player = ctx.source.sender as? Player ?: run {
                                    ctx.source.sender.sendMessage(miniMessage.deserialize("<red>プレイヤーのみ実行できます。</red>"))
                                    return@executes 0
                                }
                                sleepController.toggleSleep(player)
                                Command.SINGLE_SUCCESS
                            }
                    )
                    .then(
                        Commands.literal("force")
                            .executes { ctx ->
                                sessionImpl.forceAdvanceStage()
                                ctx.source.sender.sendMessage(miniMessage.deserialize("<aqua>就寝遷移を強制実行しました。</aqua>"))
                                Command.SINGLE_SUCCESS
                            }
                    )
            )
            .then(
                Commands.literal("hearth")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .then(
                        Commands.literal("set")
                            .then(
                                Commands.argument("amount", DoubleArgumentType.doubleArg(0.0))
                                    .executes { ctx ->
                                        val amount = DoubleArgumentType.getDouble(ctx, "amount")
                                        baseDefenseImpl.setHearthHp(amount)
                                        ctx.source.sender.sendMessage(
                                            miniMessage.deserialize("<green>大囲炉裏HPを設定:</green> ${baseDefenseImpl.hearthHp.toInt()} / ${baseDefenseImpl.hearthMaxHp.toInt()}")
                                        )
                                        Command.SINGLE_SUCCESS
                                    }
                            )
                    )
                    .then(
                        Commands.literal("damage")
                            .then(
                                Commands.argument("amount", DoubleArgumentType.doubleArg(0.0))
                                    .executes { ctx ->
                                        val amount = DoubleArgumentType.getDouble(ctx, "amount")
                                        baseDefenseImpl.damageHearth(amount, "debug_command")
                                        ctx.source.sender.sendMessage(
                                            miniMessage.deserialize("<red>大囲炉裏ダメージ:</red> -$amount → ${baseDefenseImpl.hearthHp.toInt()} / ${baseDefenseImpl.hearthMaxHp.toInt()}")
                                        )
                                        Command.SINGLE_SUCCESS
                                    }
                            )
                    )
                    .then(
                        Commands.literal("heal")
                            .then(
                                Commands.argument("amount", DoubleArgumentType.doubleArg(0.0))
                                    .executes { ctx ->
                                        val amount = DoubleArgumentType.getDouble(ctx, "amount")
                                        baseDefenseImpl.healHearth(amount)
                                        ctx.source.sender.sendMessage(
                                            miniMessage.deserialize("<green>大囲炉裏回復:</green> +$amount → ${baseDefenseImpl.hearthHp.toInt()} / ${baseDefenseImpl.hearthMaxHp.toInt()}")
                                        )
                                        Command.SINGLE_SUCCESS
                                    }
                            )
                    )
            )
            .then(
                Commands.literal("repair")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .then(
                        Commands.literal("add")
                            .then(
                                Commands.argument("amount", IntegerArgumentType.integer(1))
                                    .executes { ctx ->
                                        val amount = IntegerArgumentType.getInteger(ctx, "amount")
                                        val total = baseDefenseImpl.addRepairMaterial(amount)
                                        ctx.source.sender.sendMessage(
                                            miniMessage.deserialize("<green>修復資材を追加:</green> +$amount (合計: $total)")
                                        )
                                        Command.SINGLE_SUCCESS
                                    }
                            )
                    )
                    .then(
                        Commands.literal("break")
                            .then(
                                Commands.argument("count", IntegerArgumentType.integer(1))
                                    .executes { ctx ->
                                        val count = IntegerArgumentType.getInteger(ctx, "count")
                                        val broken = baseDefenseImpl.breakRandomBlocks(count)
                                        ctx.source.sender.sendMessage(
                                            miniMessage.deserialize("<red>破壊テスト:</red> ${broken}個破壊 (現在の破損数: ${baseDefenseImpl.getBrokenBlocks().size} / 登録数: ${baseDefenseImpl.registeredBlockCount()})")
                                        )
                                        Command.SINGLE_SUCCESS
                                    }
                            )
                    )
            )
            .then(
                Commands.literal("boss")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .then(
                        Commands.literal("defeat")
                            .executes { ctx ->
                                sessionImpl.onSnowOniDefeated()
                                ctx.source.sender.sendMessage(miniMessage.deserialize("<gold>雪鬼撃破イベントを通知しました。</gold>"))
                                Command.SINGLE_SUCCESS
                            }
                    )
            )
            .then(
                Commands.literal("spawn")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .then(Commands.literal("bandit").executes { ctx -> debugSpawnEnemy(ctx, combatImpl, EnemyType.BANDIT) })
                    .then(Commands.literal("snow_oni").executes { ctx -> debugSpawnEnemy(ctx, combatImpl, EnemyType.SNOW_ONI) })
                    .then(Commands.literal("oni_minion").executes { ctx -> debugSpawnEnemy(ctx, combatImpl, EnemyType.ONI_MINION) })
            )
            .then(
                Commands.literal("trap")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .then(
                        Commands.literal("clear")
                            .executes { ctx ->
                                val count = kotatsuTrapService.clearAll()
                                ctx.source.sender.sendMessage(
                                    miniMessage.deserialize("<yellow>[Trap]</yellow> 設置中の魔性のこたつを一括撤去しました（撤去数: <white>$count</white>）。")
                                )
                                Command.SINGLE_SUCCESS
                            }
                    )
            )
            .then(
                Commands.literal("summon")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .then(
                        Commands.literal("snowman")
                            .executes { ctx ->
                                val player = requirePlayer(ctx) ?: return@executes 0
                                if (allySummonService.summon(AllyType.SNOWMAN, player.location, player) != null) {
                                    Command.SINGLE_SUCCESS
                                } else {
                                    0
                                }
                            }
                    )
                    .then(
                        Commands.literal("dog")
                            .executes { ctx ->
                                val player = requirePlayer(ctx) ?: return@executes 0
                                if (allySummonService.summon(AllyType.DOG, player.location, player) != null) {
                                    Command.SINGLE_SUCCESS
                                } else {
                                    0
                                }
                            }
                    )
                    .then(
                        Commands.literal("clear")
                            .executes { ctx ->
                                val count = allySummonService.clearAll()
                                ctx.source.sender.sendMessage(
                                    miniMessage.deserialize("<yellow>[Summon]</yellow> 稼働中の味方NPCを一括解除しました（解除数: <white>$count</white>）。")
                                )
                                Command.SINGLE_SUCCESS
                            }
                    )
                    .then(
                        Commands.literal("extend")
                            .executes { ctx ->
                                val count = allySummonService.extendAllWarmth(60)
                                ctx.source.sender.sendMessage(
                                    miniMessage.deserialize("<green>[Summon]</green> 稼働中の味方 <white>${count}体</white> の温かさタイマーを +60秒 延長しました。")
                                )
                                Command.SINGLE_SUCCESS
                            }
                            .then(
                                Commands.argument("seconds", IntegerArgumentType.integer(1, 300))
                                    .executes { ctx ->
                                        val sec = IntegerArgumentType.getInteger(ctx, "seconds")
                                        val count = allySummonService.extendAllWarmth(sec)
                                        ctx.source.sender.sendMessage(
                                            miniMessage.deserialize("<green>[Summon]</green> 稼働中の味方 <white>${count}体</white> の温かさタイマーを +${sec}秒 延長しました。")
                                        )
                                        Command.SINGLE_SUCCESS
                                    }
                            )
                    )
            )
            .then(
                Commands.literal("combat")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .then(
                        Commands.literal("clear")
                            .executes { ctx ->
                                val count = combatImpl.clearAllCombatEntities()
                                ctx.source.sender.sendMessage(
                                    miniMessage.deserialize("<yellow>戦闘エンティティ・伸びる餅を一括掃除しました（削除数: $count）。</yellow>")
                                )
                                Command.SINGLE_SUCCESS
                            }
                    )
                    .then(
                        Commands.literal("status")
                            .executes { ctx -> showCombatStatus(ctx, combatImpl) }
                    )
                    .then(
                        Commands.literal("forceopen")
                            .executes { ctx ->
                                val player = requirePlayer(ctx) ?: return@executes 0
                                val count = combatImpl.forceOpenNearbyEnemies(player.location)
                                player.sendMessage(
                                    miniMessage.deserialize(
                                        "<yellow>[Combat]</yellow> 周囲の野盗／雪鬼 <white>${count}体</white> を強制的に 5 秒間 MOUTH_OPEN にしました。"
                                    )
                                )
                                Command.SINGLE_SUCCESS
                            }
                    )
            )
            .then(
                Commands.literal("temp")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .then(
                        Commands.literal("reset")
                            .executes { ctx ->
                                temperatureImpl.setDebugTempOverride(null)
                                ctx.source.sender.sendMessage(miniMessage.deserialize("<green>実効気温の上書きを解除しました。</green>"))
                                Command.SINGLE_SUCCESS
                            }
                    )
                    .then(
                        Commands.argument("value", DoubleArgumentType.doubleArg(-100.0, 100.0))
                            .executes { ctx ->
                                val value = DoubleArgumentType.getDouble(ctx, "value")
                                temperatureImpl.setDebugTempOverride(value)
                                (ctx.source.sender as? Player)?.let { hudImpl.attachPlayer(it) }
                                ctx.source.sender.sendMessage(
                                    miniMessage.deserialize("<aqua>実効気温を固定:</aqua> <white>${value}℃</white>")
                                )
                                Command.SINGLE_SUCCESS
                            }
                    )
            )
            .then(
                Commands.literal("bodytemp")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .then(
                        Commands.argument("value", DoubleArgumentType.doubleArg(0.0, 100.0))
                            .executes { ctx ->
                                val target = resolveTargetPlayer(ctx, null) ?: return@executes 0
                                val value = DoubleArgumentType.getDouble(ctx, "value")
                                hudImpl.attachPlayer(target)
                                temperatureImpl.setBodyTemperature(target.uniqueId, value)
                                ctx.source.sender.sendMessage(
                                    miniMessage.deserialize("<aqua>${target.name} の体温を設定:</aqua> <white>${value}</white>")
                                )
                                Command.SINGLE_SUCCESS
                            }
                            .then(
                                Commands.argument("player", StringArgumentType.word())
                                    .executes { ctx ->
                                        val name = StringArgumentType.getString(ctx, "player")
                                        val target = resolveTargetPlayer(ctx, name) ?: return@executes 0
                                        val value = DoubleArgumentType.getDouble(ctx, "value")
                                        hudImpl.attachPlayer(target)
                                        temperatureImpl.setBodyTemperature(target.uniqueId, value)
                                        ctx.source.sender.sendMessage(
                                            miniMessage.deserialize("<aqua>${target.name} の体温を設定:</aqua> <white>${value}</white>")
                                        )
                                        Command.SINGLE_SUCCESS
                                    }
                            )
                    )
            )
            .then(
                Commands.literal("freeze")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .executes { ctx ->
                        val target = resolveTargetPlayer(ctx, null) ?: return@executes 0
                        hudImpl.attachPlayer(target)
                        temperatureImpl.freezePlayer(target)
                        ctx.source.sender.sendMessage(miniMessage.deserialize("<aqua>${target.name} を氷漬けにしました。</aqua>"))
                        Command.SINGLE_SUCCESS
                    }
                    .then(
                        Commands.argument("player", StringArgumentType.word())
                            .executes { ctx ->
                                val target = resolveTargetPlayer(ctx, StringArgumentType.getString(ctx, "player")) ?: return@executes 0
                                hudImpl.attachPlayer(target)
                                temperatureImpl.freezePlayer(target)
                                ctx.source.sender.sendMessage(miniMessage.deserialize("<aqua>${target.name} を氷漬けにしました。</aqua>"))
                                Command.SINGLE_SUCCESS
                            }
                    )
            )
            .then(
                Commands.literal("thaw")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .executes { ctx ->
                        val target = resolveTargetPlayer(ctx, null) ?: return@executes 0
                        val thawed = temperatureImpl.contributeThaw(target.uniqueId, 100.0, ThawSource.ADMIN_FORCE, null)
                        val msg = if (thawed) "<green>${target.name} を解凍しました。</green>" else "<gray>${target.name} は氷漬けではありません。</gray>"
                        ctx.source.sender.sendMessage(miniMessage.deserialize(msg))
                        Command.SINGLE_SUCCESS
                    }
                    .then(
                        Commands.argument("player", StringArgumentType.word())
                            .executes { ctx ->
                                val target = resolveTargetPlayer(ctx, StringArgumentType.getString(ctx, "player")) ?: return@executes 0
                                val thawed = temperatureImpl.contributeThaw(target.uniqueId, 100.0, ThawSource.ADMIN_FORCE, null)
                                val msg = if (thawed) "<green>${target.name} を解凍しました。</green>" else "<gray>${target.name} は氷漬けではありません。</gray>"
                                ctx.source.sender.sendMessage(miniMessage.deserialize(msg))
                                Command.SINGLE_SUCCESS
                            }
                    )
            )
            .then(
                Commands.literal("rescue")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .executes { ctx ->
                        val target = resolveTargetPlayer(ctx, null) ?: return@executes 0
                        val rescued = temperatureImpl.triggerRescue(target)
                        val msg = if (rescued) "<yellow>${target.name} に町内会レスキューを実行しました。</yellow>" else "<gray>${target.name} は氷漬けではありません。</gray>"
                        ctx.source.sender.sendMessage(miniMessage.deserialize(msg))
                        Command.SINGLE_SUCCESS
                    }
                    .then(
                        Commands.argument("player", StringArgumentType.word())
                            .executes { ctx ->
                                val target = resolveTargetPlayer(ctx, StringArgumentType.getString(ctx, "player")) ?: return@executes 0
                                val rescued = temperatureImpl.triggerRescue(target)
                                val msg = if (rescued) "<yellow>${target.name} に町内会レスキューを実行しました。</yellow>" else "<gray>${target.name} は氷漬けではありません。</gray>"
                                ctx.source.sender.sendMessage(miniMessage.deserialize(msg))
                                Command.SINGLE_SUCCESS
                            }
                    )
            )
            .then(
                Commands.literal("buff")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .then(
                        Commands.literal("cold")
                            .then(
                                Commands.argument("bonus", DoubleArgumentType.doubleArg(0.5, 100.0))
                                    .then(
                                        Commands.argument("seconds", IntegerArgumentType.integer(1, 3600))
                                            .executes { ctx ->
                                                val target = resolveTargetPlayer(ctx, null) ?: return@executes 0
                                                val bonus = DoubleArgumentType.getDouble(ctx, "bonus")
                                                val seconds = IntegerArgumentType.getInteger(ctx, "seconds")
                                                temperatureImpl.addWarmthBuff(target.uniqueId, bonus, seconds, null)
                                                ctx.source.sender.sendMessage(
                                                    miniMessage.deserialize("<green>${target.name} に耐寒バフ +${bonus}℃ (${seconds}秒) を付与しました。</green>")
                                                )
                                                Command.SINGLE_SUCCESS
                                            }
                                            .then(
                                                Commands.argument("player", StringArgumentType.word())
                                                    .executes { ctx ->
                                                        val target = resolveTargetPlayer(ctx, StringArgumentType.getString(ctx, "player")) ?: return@executes 0
                                                        val bonus = DoubleArgumentType.getDouble(ctx, "bonus")
                                                        val seconds = IntegerArgumentType.getInteger(ctx, "seconds")
                                                        temperatureImpl.addWarmthBuff(target.uniqueId, bonus, seconds, null)
                                                        ctx.source.sender.sendMessage(
                                                            miniMessage.deserialize("<green>${target.name} に耐寒バフ +${bonus}℃ (${seconds}秒) を付与しました。</green>")
                                                        )
                                                        Command.SINGLE_SUCCESS
                                                    }
                                            )
                                    )
                            )
                    )
            )
            .then(
                Commands.literal("toast")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .then(
                        Commands.literal("critical")
                            .then(
                                Commands.argument("message", StringArgumentType.greedyString())
                                    .executes { ctx -> sendDebugToast(ctx, hudImpl, ToastPriority.CRITICAL) }
                            )
                    )
                    .then(
                        Commands.literal("event")
                            .then(
                                Commands.argument("message", StringArgumentType.greedyString())
                                    .executes { ctx -> sendDebugToast(ctx, hudImpl, ToastPriority.EVENT) }
                            )
                    )
                    .then(
                        Commands.literal("info")
                            .then(
                                Commands.argument("message", StringArgumentType.greedyString())
                                    .executes { ctx -> sendDebugToast(ctx, hudImpl, ToastPriority.INFO) }
                            )
                    )
            )
            .then(
                Commands.literal("dialogtest")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .then(Commands.literal("hub")
                        .executes { ctx ->
                            DialogTestScreens.verifyHub()
                            ctx.source.sender.sendMessage(Component.text("全Canvas画面の生成成功（固定・通常ホバー）"))
                            Command.SINGLE_SUCCESS
                        })
                    .then(
                        Commands.literal("basic")
                            .executes { ctx -> openDialog(ctx, DialogTestScreens.createBasicDialog()) }
                    )
                    .then(
                        Commands.literal("input")
                            .executes { ctx -> openDialog(ctx, DialogTestScreens.createInputDialog()) }
                    )
                    .then(
                        Commands.literal("item")
                            .executes { ctx -> openDialog(ctx, DialogTestScreens.createItemDialog()) }
                    )
            )
            .then(
                Commands.literal("give")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .then(
                        Commands.argument("itemId", StringArgumentType.word())
                            .suggests { _, builder ->
                                val input = builder.remainingLowerCase
                                ItemId.entries.forEach { item ->
                                    if (item.key.startsWith(input)) {
                                        builder.suggest(item.key, LiteralMessage(item.displayName))
                                    }
                                }
                                if ("yaminabe".startsWith(input)) {
                                    builder.suggest("yaminabe", LiteralMessage("温かい闇鍋"))
                                }
                                builder.buildFuture()
                            }
                            .executes { ctx -> giveCustomItem(ctx, skillImpl, 1) }
                            .then(
                                Commands.argument("amount", IntegerArgumentType.integer(1, 64))
                                    .executes { ctx ->
                                        val amount = IntegerArgumentType.getInteger(ctx, "amount")
                                        giveCustomItem(ctx, skillImpl, amount)
                                    }
                            )
                    )
            )
            .then(
                Commands.literal("skill")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .then(
                        Commands.literal("cooking")
                            .then(
                                Commands.literal("add")
                                    .then(
                                        Commands.argument("exp", IntegerArgumentType.integer(1, 10000))
                                            .executes { ctx ->
                                                addSkillExpDebug(ctx, skillImpl, SkillId.COOKING)
                                            }
                                    )
                            )
                    )
                    .then(
                        Commands.literal("tech")
                            .then(
                                Commands.literal("add")
                                    .then(
                                        Commands.argument("exp", IntegerArgumentType.integer(1, 10000))
                                            .executes { ctx ->
                                                addSkillExpDebug(ctx, skillImpl, SkillId.TECH)
                                            }
                                    )
                            )
                    )
            )
            .then(
                Commands.literal("negotiate")
                    .requires { src -> src.sender.hasPermission(WinterPermissions.UI) || WinterPermissions.hasAdmin(src) }
                    .executes { ctx ->
                        if (!ctx.source.sender.hasPermission(WinterPermissions.UI)) {
                            ctx.source.sender.sendMessage(miniMessage.deserialize("<red>この操作には ${WinterPermissions.UI} 権限が必要です。</red>"))
                            return@executes 0
                        }
                        openDialogWith(ctx) { dialogService.openGateNegotiation(it) }
                    }
                    .then(Commands.literal("status")
                        .requires { WinterPermissions.hasAdmin(it) }
                        .executes { ctx ->
                        val enabled = if (mapConfigManager.gateNegotiationEnabled) "ON" else "OFF"
                        val status = combatImpl.gateStatus().label
                        val result = when (combatImpl.gateNegotiation.choice) {
                            GateChoice.OFFER_FOOD -> "（懐柔）"
                            GateChoice.INTIMIDATE -> "（正面突破）"
                            GateChoice.THROW_MOCHI -> "（先制奇襲）"
                            null -> ""
                        }
                        ctx.source.sender.sendMessage(miniMessage.deserialize("<gold>門前交渉イベント：$enabled</gold> ／ $status$result"))
                        Command.SINGLE_SUCCESS
                    })
                    .then(gateToggle("enable", true, mapConfigManager))
                    .then(gateToggle("disable", false, mapConfigManager))
                    .then(Commands.literal("reset")
                        .requires { WinterPermissions.hasAdmin(it) }
                        .executes { ctx ->
                            combatImpl.resetGateNegotiation()
                            ctx.source.sender.sendMessage(miniMessage.deserialize("<yellow>門前交渉の進行状況を初期化しました。</yellow>"))
                            Command.SINGLE_SUCCESS
                        }
                    )
            )
            .then(
                Commands.literal("ui")
                    .requires { it.sender.hasPermission(WinterPermissions.UI) }
                    .then(Commands.literal("shader")
                        .then(Commands.literal("on").executes { ctx -> openDialogWith(ctx) { dialogService.uiShader(it, true) } })
                        .then(Commands.literal("off").executes { ctx -> openDialogWith(ctx) { dialogService.uiShader(it, false) } }))
                    .then(Commands.literal("click")
                        .then(Commands.argument("screenId", StringArgumentType.word())
                            .then(Commands.argument("actionId", StringArgumentType.word()).executes { ctx ->
                                openDialogWith(ctx) {
                                    dialogService.uiClick(it, StringArgumentType.getString(ctx, "screenId"),
                                        StringArgumentType.getString(ctx, "actionId"))
                                }
                            })))
            )
            .then(
                Commands.literal("dialog")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .executes { ctx -> openDialogWith(ctx) { dialogService.openGallery(it, hudImpl::preview) } }
                    .then(Commands.literal("hub").executes { ctx -> openDialogWith(ctx, dialogService::openRecipeCraft) })
                    .then(Commands.literal("craft").executes { ctx -> openDialogWith(ctx, dialogService::openRecipeCraft) })
                    .then(Commands.literal("result")
                        .executes { ctx -> openDialogWith(ctx) { dialogService.openResultPreview(it, GamePhase.CLEAR) } }
                        .then(Commands.literal("clear")
                            .executes { ctx -> openDialogWith(ctx) { dialogService.openResultPreview(it, GamePhase.CLEAR) } })
                        .then(Commands.literal("failed")
                            .executes { ctx -> openDialogWith(ctx) { dialogService.openResultPreview(it, GamePhase.FAILED) } })
                    )
                    .then(Commands.literal("negotiate")
                        .executes { ctx -> openDialogWith(ctx) { dialogService.openGateNegotiation(it, debug = true) } }
                    )
                    .then(Commands.literal("lobby").executes { ctx -> openDialogWith(ctx) { dialogService.openLobby(it) } })
                    .then(Commands.literal("custom").executes { ctx -> openDialogWith(ctx) { dialogService.openCustomConfig(it) } })
                    .then(Commands.literal("base").executes { ctx -> openDialogWith(ctx) { dialogService.openBaseDashboard(it) } })
                    .then(Commands.literal("cold").executes { ctx -> openDialogWith(ctx) { dialogService.openColdDiagnosis(it) } })
                    .then(Commands.literal("recipe").executes { ctx -> openDialogWith(ctx) { dialogService.openRecipeCraft(it) } })
                    .then(Commands.literal("ally").executes { ctx -> openDialogWith(ctx) { dialogService.openAllySummon(it) } })
                    .then(Commands.literal("cargo").executes { ctx -> openDialogWith(ctx, dialogService::openCargoPreview) })
                    .then(Commands.literal("hud")
                        .executes { ctx -> openDialogWith(ctx, hudImpl::preview) })
                    .then(Commands.literal("sos").executes { ctx -> openDialogWith(ctx) { dialogService.openFrozenSos(it) } })
            )
            .then(
                Commands.literal("nabe")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .then(
                        Commands.literal("spawn")
                            .executes { ctx ->
                                val player = ctx.source.sender as? Player ?: run {
                                    ctx.source.sender.sendMessage(miniMessage.deserialize("<red>プレイヤーのみ実行できます。</red>"))
                                    return@executes 0
                                }
                                nabeStationService.spawnAll(player.world, sessionImpl.sessionId)
                                ctx.source.sender.sendMessage(miniMessage.deserialize("<green>大鍋ステーションを配置しました。</green>"))
                                Command.SINGLE_SUCCESS
                            }
                    )
                    .then(
                        Commands.literal("reset")
                            .executes { ctx ->
                                nabeStationService.resetAll()
                                ctx.source.sender.sendMessage(miniMessage.deserialize("<yellow>大鍋ステーションを初期化しました。</yellow>"))
                                Command.SINGLE_SUCCESS
                            }
                    )
                    .then(
                        Commands.literal("complete")
                            .executes { ctx ->
                                val ok = nabeStationService.forceComplete()
                                val msg = if (ok) "<gold>大鍋を即完成させました！</gold>" else "<gray>すでに完成済みか鍋が未配置です。</gray>"
                                ctx.source.sender.sendMessage(miniMessage.deserialize(msg))
                                Command.SINGLE_SUCCESS
                            }
                    )
            )
            .then(
                Commands.literal("usu")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .then(Commands.literal("spawn").executes { ctx ->
                        val player = requirePlayer(ctx) ?: return@executes 0
                        if (!mochiUsuStation.spawn(player.world, sessionImpl.sessionId)) {
                            player.sendMessage(miniMessage.deserialize("<red>先に /winter setup set mochi_usu で臼の座標を登録してください。</red>"))
                            return@executes 0
                        }
                        player.sendMessage(miniMessage.deserialize("<green>餅つき臼を配置しました。</green>"))
                        Command.SINGLE_SUCCESS
                    })
                    .then(Commands.literal("reset").executes { ctx ->
                        mochiUsuStation.reset()
                        ctx.source.sender.sendMessage(miniMessage.deserialize("<yellow>餅つき臼を初期化しました。</yellow>"))
                        Command.SINGLE_SUCCESS
                    })
                    .then(Commands.literal("complete").executes { ctx ->
                        if (!mochiUsuStation.forceComplete()) {
                            ctx.source.sender.sendMessage(miniMessage.deserialize("<gray>すでに完成済みか臼が未配置です。</gray>"))
                            return@executes 0
                        }
                        ctx.source.sender.sendMessage(miniMessage.deserialize("<gold>餅を完成させました！</gold>"))
                        Command.SINGLE_SUCCESS
                    })
            )
            .then(
                Commands.literal("lobby")
                    .requires { it.sender.hasPermission(WinterPermissions.LOBBY) }
                    .executes { ctx -> openDialogWith(ctx) { dialogService.openLobby(it) } }
            )
            .then(
                Commands.literal("rp")
                    .then(
                        Commands.literal("apply")
                            .requires { it.sender.hasPermission(WinterPermissions.RP_APPLY) }
                            .executes { ctx ->
                                val p = requirePlayer(ctx) ?: return@executes 0
                                val sent = resourcePackService.sendToPlayer(p)
                                if (sent) {
                                    p.sendMessage(miniMessage.deserialize("<aqua>[ResourcePack]</aqua> リソースパックの適用リクエストを送信しました。"))
                                } else {
                                    p.sendMessage(miniMessage.deserialize("<gray>[ResourcePack]</gray> 現在配信可能なリソースパックはありません。"))
                                }
                                Command.SINGLE_SUCCESS
                            }
                    )
                    .then(
                        Commands.literal("status")
                            .requires { WinterPermissions.hasAdmin(it) }
                            .executes { ctx -> showResourcePackStatus(ctx, resourcePackService) }
                    )
                    .then(
                        Commands.literal("reload")
                            .requires { WinterPermissions.hasAdmin(it) }
                            .executes { ctx ->
                                val sender = ctx.source.sender
                                sender.sendMessage(miniMessage.deserialize("<yellow>[ResourcePack]</yellow> 設定を再読込し、SHA-1を確認しています..."))
                                resourcePackService.reloadAsync(broadcastToOnline = true).thenAccept { result ->
                                    val msg = buildString {
                                        append("<green>[ResourcePack]</green> 再読込完了: ")
                                        append("<white>有効 ${result.loadedCount}件</white>")
                                        append(" / <gray>スキップ ${result.skippedCount}件</gray>")
                                        if (result.removedPackIds.isNotEmpty()) {
                                            append(" / <yellow>解除 ${result.removedPackIds.size}件</yellow>")
                                        }
                                        append(" / <aqua>配信対象 ${result.pushedPlayerCount}人</aqua>")
                                        if (result.errors.isNotEmpty()) {
                                            append("\n<red>エラー (${result.errors.size}件):</red>\n")
                                            append(result.errors.joinToString("\n") { "<red>- $it</red>" })
                                        }
                                    }
                                    sender.sendMessage(miniMessage.deserialize(msg))
                                }
                                Command.SINGLE_SUCCESS
                            }
                    )
                    .then(
                        Commands.literal("push")
                            .requires { WinterPermissions.hasAdmin(it) }
                            .executes { ctx ->
                                val count = resourcePackService.sendToAllOnline()
                                ctx.source.sender.sendMessage(
                                    miniMessage.deserialize("<aqua>[ResourcePack]</aqua> オンライン <white>${count}人</white> へ同時配信しました。")
                                )
                                Command.SINGLE_SUCCESS
                            }
                            .then(
                                Commands.argument("player", StringArgumentType.word())
                                    .executes { ctx ->
                                        val arg = StringArgumentType.getString(ctx, "player")
                                        if (arg == "*" || arg.equals("all", ignoreCase = true)) {
                                            val count = resourcePackService.sendToAllOnline()
                                            ctx.source.sender.sendMessage(
                                                miniMessage.deserialize("<aqua>[ResourcePack]</aqua> オンライン <white>${count}人</white> へ同時配信しました。")
                                            )
                                            return@executes Command.SINGLE_SUCCESS
                                        }
                                        val target = resolveTargetPlayer(ctx, arg) ?: return@executes 0
                                        val sent = resourcePackService.sendToPlayer(target)
                                        val msg = if (sent) {
                                            "<aqua>[ResourcePack]</aqua> <white>${target.name}</white> へ同時配信しました。"
                                        } else {
                                            "<gray>[ResourcePack]</gray> 配信可能な有効パックがありません。"
                                        }
                                        ctx.source.sender.sendMessage(miniMessage.deserialize(msg))
                                        Command.SINGLE_SUCCESS
                                    }
                            )
                    )
                    .then(
                        Commands.literal("clear")
                            .requires { WinterPermissions.hasAdmin(it) }
                            .executes { ctx ->
                                val count = resourcePackService.clearFromAllOnline()
                                ctx.source.sender.sendMessage(
                                    miniMessage.deserialize("<yellow>[ResourcePack]</yellow> オンライン <white>${count}人</white> から管理パックを解除しました。")
                                )
                                Command.SINGLE_SUCCESS
                            }
                            .then(
                                Commands.argument("player", StringArgumentType.word())
                                    .executes { ctx ->
                                        val arg = StringArgumentType.getString(ctx, "player")
                                        if (arg == "*" || arg.equals("all", ignoreCase = true)) {
                                            val count = resourcePackService.clearFromAllOnline()
                                            ctx.source.sender.sendMessage(
                                                miniMessage.deserialize("<yellow>[ResourcePack]</yellow> オンライン <white>${count}人</white> から管理パックを解除しました。")
                                            )
                                            return@executes Command.SINGLE_SUCCESS
                                        }
                                        val target = resolveTargetPlayer(ctx, arg) ?: return@executes 0
                                        val removed = resourcePackService.clearFromPlayer(target)
                                        ctx.source.sender.sendMessage(
                                            miniMessage.deserialize("<yellow>[ResourcePack]</yellow> <white>${target.name}</white> から管理パック ${removed}件 を解除しました。")
                                        )
                                        Command.SINGLE_SUCCESS
                                    }
                            )
                    )
            )
            .then(
                Commands.literal("setup")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .executes { ctx -> openDialogWith(ctx) { setupDialog.openMain(it) } }
                    .then(
                        Commands.literal("wand")
                            .executes { ctx ->
                                val p = requirePlayer(ctx) ?: return@executes 0
                                setupWandController.giveWand(p)
                                Command.SINGLE_SUCCESS
                            }
                    )
                    .then(
                        Commands.literal("set")
                            .then(Commands.literal("hearth").executes { ctx -> setupSetStation(ctx, setupDialog, mapConfigManager, "hearth") })
                            .then(Commands.literal("nabe").executes { ctx -> setupSetStation(ctx, setupDialog, mapConfigManager, "nabe") })
                            .then(Commands.literal("mochi_usu").executes { ctx -> setupSetStation(ctx, setupDialog, mapConfigManager, "mochi_usu") })
                            .then(Commands.literal("repair").executes { ctx -> setupSetStation(ctx, setupDialog, mapConfigManager, "repair") })
                            .then(Commands.literal("dashboard").executes { ctx -> setupSetStation(ctx, setupDialog, mapConfigManager, "dashboard") })
                            .then(Commands.literal("garage").executes { ctx -> setupSetStation(ctx, setupDialog, mapConfigManager, "garage") })
                            .then(Commands.literal("thermometer").executes { ctx -> setupSetStation(ctx, setupDialog, mapConfigManager, "thermometer") })
                            .then(Commands.literal("lobby").executes { ctx -> setupSetStation(ctx, setupDialog, mapConfigManager, "lobby") })
                            .then(Commands.literal("base_spawn").executes { ctx -> setupSetStation(ctx, setupDialog, mapConfigManager, "base_spawn") })
                    )
                    .then(
                        Commands.literal("add")
                            .then(Commands.literal("futon").executes { ctx -> setupAddPoint(ctx, setupDialog, mapConfigManager, "futon") })
                            .then(Commands.literal("bandit_spawn").executes { ctx -> setupAddPoint(ctx, setupDialog, mapConfigManager, "bandit_spawn") })
                            .then(Commands.literal("oni_spawn").executes { ctx -> setupAddPoint(ctx, setupDialog, mapConfigManager, "oni_spawn") })
                    )
                    .then(
                        Commands.literal("zone")
                            .then(Commands.literal("mountain").executes { ctx -> setupSetZone(ctx, setupWandController, mapConfigManager, ZoneId.MOUNTAIN) })
                            .then(Commands.literal("base_town").executes { ctx -> setupSetZone(ctx, setupWandController, mapConfigManager, ZoneId.BASE_TOWN) })
                            .then(Commands.literal("bridge_river").executes { ctx -> setupSetZone(ctx, setupWandController, mapConfigManager, ZoneId.BRIDGE_RIVER) })
                            .then(Commands.literal("city").executes { ctx -> setupSetZone(ctx, setupWandController, mapConfigManager, ZoneId.CITY) })
                    )
                    .then(
                        Commands.literal("destructible")
                            .then(
                                Commands.literal("add")
                                    .then(
                                        Commands.argument("name", StringArgumentType.word())
                                            .executes { ctx ->
                                                val p = requirePlayer(ctx) ?: return@executes 0
                                                val resolved = resolveSelectionOrNotify(p, setupWandController) ?: return@executes 0
                                                val name = StringArgumentType.getString(ctx, "name")
                                                mapConfigManager.addDestructibleRegion(name, resolved.box)
                                                val rangeText = WorldEditSelectionBridge.formatBox(resolved.box)
                                                val providerLabel = miniMessage.escapeTags(resolved.providerLabel)
                                                p.sendMessage(
                                                    miniMessage.deserialize(
                                                        "<green>[Setup]</green> 破壊エリア <yellow>${miniMessage.escapeTags(name)}</yellow> を登録しました。" +
                                                            " <gray>(取得元: $providerLabel / 範囲: $rangeText)</gray>"
                                                    )
                                                )
                                                Command.SINGLE_SUCCESS
                                            }
                                    )
                            )
                            .then(
                                Commands.literal("remove")
                                    .then(
                                        Commands.argument("name", StringArgumentType.word())
                                            .executes { ctx ->
                                                val name = StringArgumentType.getString(ctx, "name")
                                                val ok = mapConfigManager.removeDestructibleRegion(name)
                                                val msg = if (ok) "<yellow>[Setup]</yellow> 破壊エリア $name を削除しました。" else "<red>該当エリアが見つかりません: $name</red>"
                                                ctx.source.sender.sendMessage(miniMessage.deserialize(msg))
                                                Command.SINGLE_SUCCESS
                                            }
                                    )
                            )
                            .then(
                                Commands.literal("preview")
                                    .executes { ctx ->
                                        val p = requirePlayer(ctx) ?: return@executes 0
                                        setupWandController.previewDestructibles(p)
                                        Command.SINGLE_SUCCESS
                                    }
                            )
                    )
                    .then(
                        Commands.literal("world")
                            .then(Commands.literal("shiwasu").executes { ctx -> setupSetWorld(ctx, mapConfigManager, SeasonStage.SHIWASU) })
                            .then(Commands.literal("shogatsu").executes { ctx -> setupSetWorld(ctx, mapConfigManager, SeasonStage.SHOGATSU) })
                            .then(Commands.literal("setsubun").executes { ctx -> setupSetWorld(ctx, mapConfigManager, SeasonStage.SETSUBUN) })
                            .then(Commands.literal("risshun").executes { ctx -> setupSetWorld(ctx, mapConfigManager, SeasonStage.RISSHUN) })
                            .then(
                                Commands.literal("all_here")
                                    .executes { ctx ->
                                        val p = requirePlayer(ctx) ?: return@executes 0
                                        mapConfigManager.setAllWorlds(p.world.name)
                                        p.sendMessage(miniMessage.deserialize("<gold>[Setup]</gold> 全4節を <white>${p.world.name}</white> に一括設定しました！"))
                                        Command.SINGLE_SUCCESS
                                    }
                            )
                    )
            )
            .then(
                Commands.literal("vehicle")
                    .requires { WinterPermissions.hasAdmin(it) }
                    .then(
                        Commands.literal("spawn")
                            .executes { ctx ->
                                val player = requirePlayer(ctx) ?: return@executes 0
                                val anchor = setupDialog.resolveTargetAnchor(player)
                                val loc = anchor.toLocation(player.world)
                                if (snowVehicleService.spawnVehicle(loc, player) != null) Command.SINGLE_SUCCESS else 0
                            }
                            .then(
                                Commands.literal("garage")
                                    .executes { ctx ->
                                        val player = requirePlayer(ctx) ?: return@executes 0
                                        val anchor = snowVehicleService.resolveGarageSpawnAnchor()
                                        val loc = anchor.toLocation(player.world)
                                        if (snowVehicleService.spawnVehicle(loc, player) != null) Command.SINGLE_SUCCESS else 0
                                    }
                            )
                    )
                    .then(
                        Commands.literal("clear")
                            .executes { ctx ->
                                val count = snowVehicleService.clearAll()
                                ctx.source.sender.sendMessage(
                                    miniMessage.deserialize("<yellow>[Vehicle]</yellow> 稼働中の雪上軽トラを一括撤去しました（撤去数: <white>$count</white>）。")
                                )
                                Command.SINGLE_SUCCESS
                            }
                    )
                    .then(
                        Commands.literal("status")
                            .executes { ctx ->
                                val list = snowVehicleService.getAllStates()
                                val garage = mapConfigManager.garageAnchor
                                val garageText = if (garage != null) {
                                    "<green>(${garage.x.toInt()}, ${garage.y.toInt()}, ${garage.z.toInt()})</green>"
                                } else {
                                    "<gray>未設定（拠点スポーン付近を使用）</gray>"
                                }
                                val sb = StringBuilder()
                                sb.append("<aqua><bold>[雪上軽トラ ステータス]</bold></aqua>\n")
                                sb.append("<gray>車庫アンカー:</gray> $garageText / <gray>稼働数:</gray> <white>${list.size}</white>\n")
                                if (list.isEmpty()) {
                                    sb.append("<gray>現在稼働中の車両はありません。</gray>")
                                } else {
                                    list.forEachIndexed { idx, v ->
                                        val driverText = v.driverId?.let { Bukkit.getPlayer(it)?.name ?: "乗車中" } ?: "無人"
                                        sb.append(
                                            "<white>#${idx + 1}</white> <gray>(${v.x.toInt()},${v.y.toInt()},${v.z.toInt()}) " +
                                                "速度:${v.speedKmh()}km/h 荷台:${v.totalCargoCount()}個 運転:$driverText</gray>\n"
                                        )
                                    }
                                }
                                ctx.source.sender.sendMessage(miniMessage.deserialize(sb.toString().trimEnd()))
                                Command.SINGLE_SUCCESS
                            }
                    )
            )
            .build()

        commands.register(root, "極寒ニッポン防衛記 コマンド")
    }

    private fun gateToggle(command: String, enabled: Boolean, configManager: MapConfigManager) =
        Commands.literal(command)
            .requires { WinterPermissions.hasAdmin(it) }
            .executes { ctx ->
                val sender = ctx.source.sender
                if (!configManager.setGateNegotiationEnabled(enabled)) {
                    sender.sendMessage(miniMessage.deserialize("<red>門前交渉イベントの設定を保存できませんでした。</red>"))
                    return@executes 0
                }
                val state = if (enabled) "ON" else "OFF"
                sender.sendMessage(miniMessage.deserialize("<gold>門前交渉イベント：$state</gold>（設定を保存しました）"))
                Command.SINGLE_SUCCESS
            }

    private fun startWithPreset(
        ctx: CommandContext<CommandSourceStack>,
        sessionImpl: SessionServiceImpl,
        preset: TimePreset?
    ): Int {
        if (preset != null) {
            sessionImpl.selectPreset(preset)
        }
        val started = sessionImpl.startSession(ctx.source.sender as? Player)
        if (!started) {
            ctx.source.sender.sendMessage(miniMessage.deserialize("<red>既にセッション進行中のため開始できません。</red>"))
            return 0
        }
        return Command.SINGLE_SUCCESS
    }

    private fun forceStage(
        ctx: CommandContext<CommandSourceStack>,
        sessionImpl: SessionServiceImpl,
        stage: SeasonStage,
        fadeStyle: FadeStyle
    ): Int {
        if (sessionImpl.phase != GamePhase.ACTIVE && sessionImpl.phase != GamePhase.TRANSITIONING) {
            sessionImpl.startSession(ctx.source.sender as? Player)
            if (stage == SeasonStage.SHIWASU) {
                ctx.source.sender.sendMessage(
                    miniMessage.deserialize("<aqua>セッションを開始しました:</aqua> <yellow>${stage.displayName}</yellow>")
                )
                return Command.SINGLE_SUCCESS
            }
        }
        sessionImpl.transitionToStage(stage, fadeStyle, isTimeoutForced = false)
        ctx.source.sender.sendMessage(
            miniMessage.deserialize("<aqua>ステージ遷移を開始:</aqua> <yellow>${stage.displayName}</yellow> ($fadeStyle)")
        )
        return Command.SINGLE_SUCCESS
    }

    private fun showStatus(
        ctx: CommandContext<CommandSourceStack>,
        services: WinterServices,
        baseDefenseImpl: BaseDefenseServiceImpl
    ): Int {
        val sender = ctx.source.sender
        val session = services.session
        val sleep = session.getSleepStatus()
        val remainingText = session.remainingSeconds?.let { "${it}秒" } ?: "無制限"
        val weapons = services.weaponRegistry.getAll().joinToString(", ") { it.weaponItemId.displayName }

        sender.sendMessage(
            miniMessage.deserialize(
                "<gold><bold>[極寒ニッポン防衛記 ステータス]</bold></gold>\n" +
                    "<gray>セッションID:</gray> <white>${session.sessionId}</white>\n" +
                    "<gray>フェーズ:</gray> <aqua>${session.phase}</aqua> / <gray>ステージ:</gray> <yellow>${session.currentStage.displayName}</yellow> <gray>(残り: $remainingText)</gray>\n" +
                    "<gray>プリセット:</gray> <white>${session.selectedPreset.displayName}</white> / <gray>就寝:</gray> <white>${sleep.sleepingCount}/${sleep.requiredCount}</white>\n" +
                    "<gray>大囲炉裏HP:</gray> <green>${baseDefenseImpl.hearthHp.toInt()}</green> / ${baseDefenseImpl.hearthMaxHp.toInt()}\n" +
                    "<gray>破損ブロック:</gray> <white>${baseDefenseImpl.getBrokenBlocks().size} / ${baseDefenseImpl.registeredBlockCount()}</white> <gray>(資材: ${baseDefenseImpl.repairMaterialPool})</gray>\n" +
                    "<gray>登録武器:</gray> <white>${weapons.ifBlank { "なし" }}</white>"
            )
        )
        return Command.SINGLE_SUCCESS
    }

    private fun openDialog(ctx: CommandContext<CommandSourceStack>, dialog: Dialog): Int {
        val sender = ctx.source.sender
        if (sender !is Player) {
            sender.sendMessage(miniMessage.deserialize("<red>このコマンドはプレイヤーのみ実行できます。</red>"))
            return 0
        }
        sender.showDialog(dialog)
        return Command.SINGLE_SUCCESS
    }

    private fun openDialogWith(ctx: CommandContext<CommandSourceStack>, opener: (Player) -> Unit): Int {
        val sender = ctx.source.sender
        if (sender !is Player) {
            sender.sendMessage(miniMessage.deserialize("<red>このコマンドはプレイヤーのみ実行できます。</red>"))
            return 0
        }
        opener(sender)
        return Command.SINGLE_SUCCESS
    }

    private fun giveCustomItem(
        ctx: CommandContext<CommandSourceStack>,
        skillImpl: SkillServiceImpl,
        amount: Int
    ): Int {
        val player = ctx.source.sender as? Player ?: run {
            ctx.source.sender.sendMessage(miniMessage.deserialize("<red>プレイヤーのみ実行できます。</red>"))
            return 0
        }
        val raw = StringArgumentType.getString(ctx, "itemId").trim().lowercase()
        if (raw == "yaminabe") {
            player.inventory.addItem(skillImpl.createYaminabe(amount))
            player.sendMessage(miniMessage.deserialize("<dark_purple>温かい闇鍋</dark_purple> ×$amount を付与しました。"))
            return Command.SINGLE_SUCCESS
        }
        val itemId = ItemId.fromKey(raw) ?: runCatching { ItemId.valueOf(raw.uppercase()) }.getOrNull()
        if (itemId == null) {
            val validKeys = ItemId.entries.joinToString(", ") { it.key }
            player.sendMessage(miniMessage.deserialize("<red>不明なアイテムID: $raw</red>\n<gray>有効: $validKeys, yaminabe</gray>"))
            return 0
        }
        player.inventory.addItem(skillImpl.createItem(itemId, amount))
        player.sendMessage(miniMessage.deserialize("<green>${itemId.displayName}</green> ×$amount を付与しました。"))
        return Command.SINGLE_SUCCESS
    }

    private fun addSkillExpDebug(
        ctx: CommandContext<CommandSourceStack>,
        skillImpl: SkillServiceImpl,
        skillId: SkillId
    ): Int {
        val player = ctx.source.sender as? Player ?: run {
            ctx.source.sender.sendMessage(miniMessage.deserialize("<red>プレイヤーのみ実行できます。</red>"))
            return 0
        }
        val exp = IntegerArgumentType.getInteger(ctx, "exp")
        val updated = skillImpl.addSkillExp(player, skillId, exp)
        player.sendMessage(
            miniMessage.deserialize(
                "<gold>${skillId.displayName}</gold> EXP +$exp → " +
                    "<white>Lv.${updated.level} (${updated.currentExp}/${updated.nextLevelExp})</white>"
            )
        )
        return Command.SINGLE_SUCCESS
    }

    private fun requirePlayer(ctx: CommandContext<CommandSourceStack>): Player? {
        val player = ctx.source.sender as? Player
        if (player == null) {
            ctx.source.sender.sendMessage(miniMessage.deserialize("<red>プレイヤーのみ実行できます。</red>"))
        }
        return player
    }

    private fun setupSetStation(
        ctx: CommandContext<CommandSourceStack>,
        setupDialog: SetupDialog,
        mapConfigManager: MapConfigManager,
        target: String
    ): Int {
        val p = requirePlayer(ctx) ?: return 0
        val anchor = setupDialog.resolveTargetAnchor(p)
        when (target) {
            "hearth" -> mapConfigManager.setHearth(anchor, p.world)
            "nabe" -> mapConfigManager.setNabe(anchor, p.world)
            "mochi_usu" -> mapConfigManager.setMochiUsu(anchor, p.world)
            "repair" -> mapConfigManager.setRepairDepot(anchor, p.world)
            "dashboard" -> mapConfigManager.setDashboard(anchor, p.world)
            "garage" -> mapConfigManager.setGarage(anchor, p.world)
            "thermometer" -> mapConfigManager.setThermometer(anchor, p.world)
            "lobby" -> mapConfigManager.setLobbySpawn(anchor)
            "base_spawn" -> mapConfigManager.setBaseSpawn(anchor)
        }
        p.sendMessage(
            miniMessage.deserialize(
                "<green>[Setup]</green> $target を <white>(${anchor.x.toInt()}, ${anchor.y.toInt()}, ${anchor.z.toInt()})</white> に保存＆即時配置しました。"
            )
        )
        return Command.SINGLE_SUCCESS
    }

    private fun setupAddPoint(
        ctx: CommandContext<CommandSourceStack>,
        setupDialog: SetupDialog,
        mapConfigManager: MapConfigManager,
        target: String
    ): Int {
        val p = requirePlayer(ctx) ?: return 0
        val anchor = setupDialog.resolveTargetAnchor(p)
        when (target) {
            "futon" -> mapConfigManager.addFuton(anchor, p.world)
            "bandit_spawn" -> mapConfigManager.addBanditSpawn(anchor)
            "oni_spawn" -> mapConfigManager.addOniSpawn(anchor)
        }
        p.sendMessage(
            miniMessage.deserialize(
                "<green>[Setup]</green> $target を追加しました: <white>(${anchor.x.toInt()}, ${anchor.y.toInt()}, ${anchor.z.toInt()})</white>"
            )
        )
        return Command.SINGLE_SUCCESS
    }

    private fun resolveSelectionOrNotify(
        player: Player,
        wandController: SetupWandController
    ): jp.contest.winter.setup.ResolvedSelection? {
        val wandBox = wandController.getSelectionBox(player.uniqueId)
        val weResult = WorldEditSelectionBridge.readSelection(player)
        return WorldEditSelectionBridge.resolveZoneSelection(wandBox, weResult) ?: run {
            val detail = miniMessage.escapeTags(WorldEditSelectionBridge.buildMissingSelectionMessage(weResult))
            player.sendMessage(miniMessage.deserialize("<red>$detail</red>"))
            null
        }
    }

    private fun setupSetZone(
        ctx: CommandContext<CommandSourceStack>,
        wandController: SetupWandController,
        mapConfigManager: MapConfigManager,
        zoneId: ZoneId
    ): Int {
        val p = requirePlayer(ctx) ?: return 0
        val resolved = resolveSelectionOrNotify(p, wandController) ?: return 0
        mapConfigManager.setZone(zoneId, resolved.box)
        val rangeText = WorldEditSelectionBridge.formatBox(resolved.box)
        val providerLabel = miniMessage.escapeTags(resolved.providerLabel)
        p.sendMessage(
            miniMessage.deserialize(
                "<green>[Setup]</green> ゾーン <aqua>${zoneId.displayName}</aqua> を保存しました。" +
                    " <gray>(取得元: $providerLabel / 範囲: $rangeText)</gray>"
            )
        )
        return Command.SINGLE_SUCCESS
    }

    private fun setupSetWorld(
        ctx: CommandContext<CommandSourceStack>,
        mapConfigManager: MapConfigManager,
        stage: SeasonStage
    ): Int {
        val p = requirePlayer(ctx) ?: return 0
        mapConfigManager.setWorld(stage, p.world.name)
        p.sendMessage(miniMessage.deserialize("<green>[Setup]</green> ${stage.displayName} → <white>${p.world.name}</white> に設定しました。"))
        return Command.SINGLE_SUCCESS
    }

    private fun resolveTargetPlayer(ctx: CommandContext<CommandSourceStack>, playerName: String?): Player? {
        if (playerName != null) {
            val found = Bukkit.getPlayerExact(playerName)
            if (found == null) {
                ctx.source.sender.sendMessage(miniMessage.deserialize("<red>プレイヤー '$playerName' が見つかりません。</red>"))
            }
            return found
        }
        val sender = ctx.source.sender
        if (sender is Player) return sender
        sender.sendMessage(miniMessage.deserialize("<red>コンソールから実行する場合はプレイヤー名を指定してください。</red>"))
        return null
    }

    private fun debugSpawnEnemy(
        ctx: CommandContext<CommandSourceStack>,
        combatImpl: CombatServiceImpl,
        type: EnemyType
    ): Int {
        val player = requirePlayer(ctx) ?: return 0
        val rayHit = player.rayTraceBlocks(16.0)?.hitBlock
        val spawnLoc = if (rayHit != null) {
            rayHit.location.add(0.5, 1.0, 0.5).apply {
                yaw = player.location.yaw + 180f
                pitch = 0f
            }
        } else {
            player.location.clone()
        }
        val entity = combatImpl.spawnEnemy(type, spawnLoc)
        if (entity == null) {
            player.sendMessage(miniMessage.deserialize("<red>敵の召喚に失敗しました: ${type.displayName}</red>"))
            return 0
        }
        val maxHp = entity.getAttribute(Attribute.MAX_HEALTH)?.value?.toInt() ?: entity.health.toInt()
        player.sendMessage(
            miniMessage.deserialize(
                "<green>[召喚]</green> <yellow>${type.displayName}</yellow> " +
                    "<gray>(HP: ${maxHp} / 座標: ${spawnLoc.blockX}, ${spawnLoc.blockY}, ${spawnLoc.blockZ})</gray>"
            )
        )
        return Command.SINGLE_SUCCESS
    }

    private fun showCombatStatus(
        ctx: CommandContext<CommandSourceStack>,
        combatImpl: CombatServiceImpl
    ): Int {
        val snap = combatImpl.getCombatStatusSnapshot()
        val spawningText = if (snap.spawningActive) "<green>稼働中</green>" else "<gray>停止中</gray>"
        val bossText = if (snap.snowOniHp != null && snap.snowOniMaxHp != null) {
            "<aqua>${snap.snowOniHp.toInt()} / ${snap.snowOniMaxHp.toInt()}</aqua>"
        } else {
            "<gray>未出現</gray>"
        }
        ctx.source.sender.sendMessage(
            miniMessage.deserialize(
                "<gold><bold>[戦闘ステータス]</bold></gold>\n" +
                    "<gray>ステージ:</gray> <yellow>${snap.activeStage.displayName}</yellow> / <gray>湧き:</gray> $spawningText <gray>(圧力Lv.${snap.escalationTier})</gray>\n" +
                    "<gray>敵数:</gray> <white>合計 ${snap.totalEnemies}</white> <gray>(野盗: ${snap.banditCount} / 雪鬼: ${snap.snowOniCount} / 子分: ${snap.minionCount})</gray>\n" +
                    "<gray>雪鬼HP:</gray> $bossText\n" +
                    "<gray>伸びる餅稼働数:</gray> <white>${snap.activeStretchingMochiCount}</white>"
            )
        )
        return Command.SINGLE_SUCCESS
    }

    private fun sendDebugToast(
        ctx: CommandContext<CommandSourceStack>,
        hudImpl: HudServiceImpl,
        priority: ToastPriority
    ): Int {
        val raw = StringArgumentType.getString(ctx, "message")
        (ctx.source.sender as? Player)?.let { hudImpl.attachPlayer(it) }
        hudImpl.pushToast(miniMessage.deserialize(raw), priority, 70L)
        ctx.source.sender.sendMessage(
            miniMessage.deserialize("<green>トースト通知を送信:</green> <gray>[${priority.name}]</gray> $raw")
        )
        return Command.SINGLE_SUCCESS
    }

    private fun showResourcePackStatus(
        ctx: CommandContext<CommandSourceStack>,
        resourcePackService: ResourcePackService
    ): Int {
        val snap = resourcePackService.getStatusSnapshot()
        val enabledText = if (snap.enabled) "<green>有効</green>" else "<gray>無効</gray>"
        val joinText = if (snap.sendOnJoin) "<green>ON</green>" else "<gray>OFF</gray>"
        val replaceText = if (snap.replaceExisting) "<yellow>置換</yellow>" else "<green>追加</green>"
        val requiredText = if (snap.required) "<red>必須</red>" else "<gray>任意</gray>"
        val reloadText = if (snap.isReloading) " <yellow>(再読込中)</yellow>" else ""

        val sb = StringBuilder()
        sb.append("<gold><bold>[リソースパック配信ステータス]</bold></gold>$reloadText\n")
        sb.append("<gray>配信:</gray> $enabledText / <gray>参加時:</gray> $joinText / <gray>方式:</gray> $replaceText / <gray>適用:</gray> $requiredText\n")
        sb.append("<gray>有効パック (${snap.activePacks.size}件):</gray>\n")
        if (snap.activePacks.isEmpty()) {
            sb.append("  <gray>なし（config/resourcepacks.yml を設定し /winter rp reload）</gray>")
        } else {
            snap.activePacks.forEachIndexed { idx, pack ->
                sb.append("  <white>${idx + 1}. ${pack.id}</white> ")
                sb.append("<gray>[${pack.sha1.take(8)} / ${pack.hashSource.label}]</gray> ")
                sb.append("<aqua>${pack.uri}</aqua>\n")
            }
        }
        if (snap.statusCounts.isNotEmpty()) {
            val summary = snap.statusCounts.entries.joinToString(", ") { "${it.key.name}:${it.value}" }
            sb.append("<gray>クライアント応答:</gray> <white>$summary</white>\n")
        }
        if (snap.lastErrors.isNotEmpty()) {
            sb.append("<red>直近エラー (${snap.lastErrors.size}件):</red>\n")
            snap.lastErrors.forEach { sb.append("  <red>- $it</red>\n") }
        }
        ctx.source.sender.sendMessage(miniMessage.deserialize(sb.toString().trimEnd()))
        return Command.SINGLE_SUCCESS
    }
}
