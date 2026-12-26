package jp.contest.winter.ui.hud

import jp.contest.winter.api.SkillProgress
import jp.contest.winter.skill.SkillExpLogic
import net.kyori.adventure.text.Component
import kotlin.math.roundToInt

internal data class SidebarRow(
    val key: String,
    val background: String,
    val text: String = "",
    val color: Int = 0x4a3423,
    val repairPool: Int? = null
) {
    fun render(): Component {
        val strip = HudStrip(background)
        repairPool?.let {
            val fill = (20.0 * it / HudLayout.REPAIR_POOL_DISPLAY_CAP).roundToInt().coerceIn(0, 20)
            strip.part(18, "repair_$fill")
        }
        if (text.isNotEmpty()) strip.text(148 - HudLayout.estimateTextWidthPx(text), text, color)
        return strip.build()
    }
}

internal fun sidebarRows(
    zone: ZoneDisplayMeta,
    repairPool: Int,
    broken: Int,
    snow: Int,
    dog: Int,
    sleep: String,
    sleepNotice: Boolean,
    goal: String,
    cooking: SkillProgress,
    tech: SkillProgress
): List<SidebarRow> = listOf(
    SidebarRow("padding", "side_pad"),
    SidebarRow("zone", "side_zone_${zone.name.lowercase()}"),
    SidebarRow("repair", "side_repair", "$repairPool/${HudLayout.REPAIR_POOL_DISPLAY_CAP}"),
    SidebarRow("repair_meter", "side_pad", repairPool = repairPool),
    SidebarRow("damage", "side_damage", broken.toString(), if (broken == 0) 0x207455 else 0xc73822),
    SidebarRow("damage_gap", "side_gap"),
    SidebarRow("snow", "side_snow", "$snow/2"),
    SidebarRow("snow_gap", "side_gap"),
    SidebarRow("dog", "side_dog", "$dog/1"),
    SidebarRow("dog_gap", "side_gap"),
    SidebarRow("sleep", "side_sleep", sleep, if (sleepNotice) 0xb93e20 else 0x4a3423),
    SidebarRow("sleep_gap", "side_gap"),
    SidebarRow("goal", "side_goal", goal, 0x924313)
) + skillSidebarRows(cooking, tech)

internal fun skillSidebarRows(cooking: SkillProgress, tech: SkillProgress): List<SidebarRow> = listOf(
    SidebarRow("cooking", "side_pad", skillLine(cooking)),
    SidebarRow("tech", "side_pad", skillLine(tech))
)

private fun skillLine(progress: SkillProgress): String {
    val status = if (progress.level >= SkillExpLogic.maxLevel(progress.skillId) || progress.nextLevelExp <= 0) "MAX"
    else "あと${(progress.nextLevelExp - progress.currentExp).coerceAtLeast(0)}XP"
    return "${progress.skillId.displayName} Lv.${progress.level} [$status]"
}
