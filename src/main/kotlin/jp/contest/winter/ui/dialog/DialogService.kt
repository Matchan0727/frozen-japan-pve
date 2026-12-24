package jp.contest.winter.ui.dialog

import jp.contest.winter.api.GamePhase
import jp.contest.winter.api.PresetEntry
import jp.contest.winter.api.SessionService
import jp.contest.winter.combat.AllySummonService
import jp.contest.winter.combat.CombatServiceImpl
import jp.contest.winter.combat.GateSelection
import jp.contest.winter.setup.MapConfigManager
import jp.contest.winter.setup.SetupValidationReport
import jp.contest.winter.skill.SkillServiceImpl
import jp.contest.winter.temp.TemperatureServiceImpl
import jp.contest.winter.world.BaseDefenseServiceImpl
import jp.contest.winter.world.SnowVehicleService
import net.kyori.adventure.text.Component
import org.bukkit.Bukkit
import org.bukkit.entity.Player
import org.bukkit.plugin.java.JavaPlugin

/**
 * MVP 5画面＋カスタム設定 Dialog の生成・表示ファサード。
 */
class DialogService(
    private val plugin: JavaPlugin,
    private val combat: CombatServiceImpl,
    private val configManager: MapConfigManager,
    private val sessionProvider: () -> SessionService,
    private val baseDefenseProvider: () -> BaseDefenseServiceImpl,
    private val temperatureProvider: () -> TemperatureServiceImpl,
    private val skillProvider: () -> SkillServiceImpl,
    private val allySummonProvider: () -> AllySummonService,
    private val snowVehicleProvider: () -> SnowVehicleService,
    private val setupValidator: () -> SetupValidationReport = { SetupValidationReport(emptyList(), emptyList()) }
) {
    fun openLobby(player: Player) {
        val dialog = LobbyDialog.create(
            session = sessionProvider(),
            validateBeforeStart = setupValidator,
            onOpenCustom = { openCustomConfig(it) },
            onReopen = { openLobby(it) }
        )
        player.showDialog(dialog)
    }

    fun openCustomConfig(player: Player, draft: PresetEntry? = null) {
        val dialog = CustomConfigDialog.create(
            session = sessionProvider(),
            gateEnabled = configManager.gateNegotiationEnabled,
            draft = draft,
            onToggleGate = { p, draft ->
                if (sessionProvider().phase != GamePhase.LOBBY) {
                    p.sendMessage(Component.text("試合進行中のため変更できません。"))
                } else {
                    if (!configManager.setGateNegotiationEnabled(!configManager.gateNegotiationEnabled)) {
                        p.sendMessage(Component.text("門前交渉イベントの設定を保存できませんでした。"))
                    }
                    openCustomConfig(p, draft)
                }
            },
            onBackToLobby = { openLobby(it) }
        )
        player.showDialog(dialog)
    }

    fun openBaseDashboard(player: Player) {
        val dialog = BaseDashboardDialog.create(
            player = player,
            session = sessionProvider(),
            baseDefense = baseDefenseProvider(),
            temperature = temperatureProvider(),
            skill = skillProvider(),
            onOpenCold = { openColdDiagnosis(it) },
            onOpenRecipe = { openRecipeCraft(it) },
            onOpenAllySummon = { openAllySummon(it) },
            onSummonVehicleAtGarage = { p -> snowVehicleProvider().trySummonAtGarage(p) },
            onReopen = { openBaseDashboard(it) },
            onOpenNegotiation = if (combat.gateRound(player) != null) {
                { p -> openGateNegotiation(p) }
            } else null,
            allyCounts = allySummonProvider().getActiveCounts()
        )
        player.showDialog(dialog)
    }

    fun openGateNegotiation(player: Player, debug: Boolean = false) {
        val enabled = configManager.gateNegotiationEnabled
        if (!enabled) {
            player.sendMessage(Component.text("現在、門前交渉イベントは無効になっています"))
            if (!debug) return
        }
        val round = combat.gateRound(player)
        if (round == null && !debug) {
            player.sendMessage(Component.text("現在、参加できる門前交渉はありません。"))
            return
        }
        val skill = skillProvider()
        player.showDialog(GateNegotiationDialog.create(player, skill, preview = round == null) { actor, choice ->
            val applyChoice = Runnable {
                if (actor.uniqueId != player.uniqueId || !actor.isOnline) return@Runnable
                if (round == null) {
                    actor.sendMessage(Component.text("デバッグ表示で選択肢を確認しました。"))
                    return@Runnable
                }
                when (combat.selectGateChoice(actor, round, choice) { GateNegotiationDialog.consume(actor, skill, choice) }) {
                    GateSelection.ACCEPTED -> Unit
                    GateSelection.CLOSED -> actor.sendMessage(Component.text("この門前交渉はすでに終了しました。"))
                    GateSelection.MISSING_ITEMS -> actor.sendMessage(Component.text("必要なアイテムが不足しています。"))
                }
            }
            if (Bukkit.isPrimaryThread()) applyChoice.run() else Bukkit.getScheduler().runTask(plugin, applyChoice)
        })
    }

    fun openAllySummon(player: Player) {
        val dialog = AllySummonDialog.create(
            player = player,
            session = sessionProvider(),
            allySummon = allySummonProvider(),
            skill = skillProvider(),
            onReopen = { openAllySummon(it) },
            onBackToBase = { openBaseDashboard(it) }
        )
        player.showDialog(dialog)
    }

    fun openColdDiagnosis(player: Player) {
        val dialog = ColdDiagnosisDialog.create(
            player = player,
            temperature = temperatureProvider(),
            onBackToBase = { openBaseDashboard(it) },
            onOpenRecipe = { openRecipeCraft(it) }
        )
        player.showDialog(dialog)
    }

    fun openRecipeCraft(player: Player) {
        val dialog = RecipeCraftDialog.create(
            player = player,
            session = sessionProvider(),
            skill = skillProvider(),
            temperature = temperatureProvider(),
            onReopen = { openRecipeCraft(it) },
            onBackToBase = { openBaseDashboard(it) }
        )
        player.showDialog(dialog)
    }

    fun openFrozenSos(player: Player) {
        val dialog = FrozenSosDialog.create(
            player = player,
            temperature = temperatureProvider(),
            onReopen = { openFrozenSos(it) }
        )
        player.showDialog(dialog)
    }

    fun openVehicleCargo(player: Player, vehicleId: String) {
        val dialog = VehicleCargoDialog.create(
            player = player,
            vehicleId = vehicleId,
            vehicleService = snowVehicleProvider(),
            temperature = temperatureProvider(),
            onReopen = { p, vid -> openVehicleCargo(p, vid) }
        ) ?: return
        player.showDialog(dialog)
    }
}
