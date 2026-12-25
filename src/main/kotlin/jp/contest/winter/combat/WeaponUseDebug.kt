package jp.contest.winter.combat

import org.bukkit.entity.Player

/** 右クリックが発射に至らなかった理由。 */
enum class FireResult {
    FIRED, FROZEN, SLEEPING, COOLDOWN, NO_AMMO, AMMO_CONSUME_FAILED, INTERACTION_BLOCKED, PROJECTILE_SPAWN_FAILED
}

/** `config/launcher.yml` の `debug-log: true` のときだけ、発射の結果をログに出す。 */
object WeaponDebug {
    var enabled = false
    var sink: (String) -> Unit = {}

    fun log(player: Player, result: FireResult) {
        trace { "[Weapon] ${player.name} slot=${player.inventory.heldItemSlot} ${result.name}" }
    }

    fun trace(message: () -> String) {
        if (enabled) sink(message())
    }
}

/** 武器を持っているときの右クリックの優先順位。 */
object WeaponAim {
    /** 画面を開くだけの設備は、武器を持っている間は射撃を優先する。 */
    fun yieldsToWeapon(stationType: String?): Boolean = stationType == "HEARTH" || stationType == "GATE_THERMOMETER"
}
