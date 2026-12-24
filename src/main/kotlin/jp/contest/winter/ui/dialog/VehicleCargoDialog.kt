package jp.contest.winter.ui.dialog

import jp.contest.winter.ui.engine.Overlay
import jp.contest.winter.ui.engine.UiClickRouter
import jp.contest.winter.api.TemperatureService
import jp.contest.winter.world.SnowVehicleService
import jp.contest.winter.world.VehicleBalance
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.Bukkit
import org.bukkit.Location
import org.bukkit.entity.Player

/**
 * 雪上軽トラ／除雪バギーの荷台倉庫 Dialog（Paper Dialog API 準拠・チェストGUI禁止）。
 * 一括積載・全取り出し・拠点駐車時の修復資材直接納品・積載一覧プレビューを提供。
 */
internal object VehicleCargoDialog {
    private val mm = MiniMessage.miniMessage()

    fun show(
        router: UiClickRouter, player: Player, vehicleId: String?, page: Int,
        vehicleService: SnowVehicleService, temperature: TemperatureService, reopen: (Player, Int) -> Unit
    ) {
        val state = vehicleId?.let { vehicleService.getVehicleState(it) ?: return }
        val items = state?.cargo?.map { (key, count) -> key.displayName() to count }
            ?: listOf("薪" to 12, "スクラップ" to 6, "雪中野菜" to 3, "焼き餅" to 2)
        val last = (items.size - 1).coerceAtLeast(0) / 8
        val index = page.coerceIn(0, last)
        val total = items.sumOf { it.second }
        val status = when {
            state == null -> "体験表示"
            vehicleService.isVehicleParkedInBase(state) -> "拠点内 +${state.estimatedRepairPoints()}pt"
            else -> "拠点外"
        }
        val fields = mutableListOf(Overlay(3, 14, "$total/${VehicleBalance.MAX_CARGO_ITEMS}  $status    ${index+1}/${last+1}"))
        if (items.isEmpty()) fields += Overlay(6, 26, "空の荷台")
        items.drop(index * 8).take(8).forEachIndexed { i, (name, count) ->
            fields += Overlay(6 + (i / 2) * 2, 26 + 140 * (i % 2), "${name.take(9)} ×$count")
        }
        val vehicleAction = when {
            state?.driverId != null -> "運転中"
            items.isEmpty() -> "車両を回収"
            else -> "運転席へ乗車"
        }
        val tips = mapOf("vehicle" to vehicleAction, "deposit" to "拠点内で修復資材のみ納品",
            "withdraw" to "持ちきれない分は荷台に残ります")
        router.show(player, "vehicle_cargo", "雪上軽トラ", fields, tips) cargo@{ p, action ->
            if (vehicleId == null || state == null) {
                p.sendMessage("荷台の体験表示です。")
                return@cargo
            }
            if (temperature.isFrozen(p.uniqueId)) {
                p.sendMessage(mm.deserialize("<aqua>氷漬け中のため荷台を操作できません。</aqua>"))
                return@cargo
            }
            val current = vehicleService.getVehicleState(vehicleId)
            if (current !== state) {
                p.sendMessage(mm.deserialize("<gray>この車両はすでに回収または撤去されています。</gray>"))
                return@cargo
            }
            val world = Bukkit.getWorld(current.worldName)
            if (world == null || p.world != world) {
                p.sendMessage(mm.deserialize("<gray>車両が別ワールドにあるため操作できません。</gray>"))
                return@cargo
            }
            val distSq = p.location.distanceSquared(Location(world, current.x, current.y, current.z))
            if (distSq > 64.0) {
                p.sendMessage(mm.deserialize("<yellow>車両から離れすぎています。</yellow>"))
                return@cargo
            }
            when (action) {
                "prev" -> return@cargo reopen(p, index - 1)
                "next" -> return@cargo reopen(p, index + 1)
                "load" -> vehicleService.loadPlayerResources(p, vehicleId)
                "withdraw" -> vehicleService.withdrawAllCargo(p, vehicleId)
                "deposit" -> vehicleService.depositRepairMaterialsFromCargo(p, vehicleId)
                "vehicle" -> if (current.driverId == null && items.isEmpty() == current.cargo.isEmpty()) {
                    if (items.isEmpty()) vehicleService.packVehicleToItem(p, vehicleId)
                    else vehicleService.mountDriver(p, vehicleId)
                    return@cargo
                }
            }
            reopen(p, index)
        }
    }
}
