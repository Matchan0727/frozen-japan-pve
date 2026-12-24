package jp.contest.winter.ui.dialog

import jp.contest.winter.api.SessionService
import jp.contest.winter.combat.AllySummonService
import jp.contest.winter.setup.SetupValidationReport
import jp.contest.winter.skill.SkillServiceImpl
import jp.contest.winter.temp.TemperatureServiceImpl
import jp.contest.winter.world.BaseDefenseServiceImpl
import jp.contest.winter.world.SnowVehicleService
import org.bukkit.entity.Player

/**
 * MVP 5画面＋カスタム設定 Dialog の生成・表示ファサード。
 */
class DialogService(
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

    fun openCustomConfig(player: Player) {
        val dialog = CustomConfigDialog.create(
            session = sessionProvider(),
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
            allyCounts = allySummonProvider().getActiveCounts()
        )
        player.showDialog(dialog)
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
