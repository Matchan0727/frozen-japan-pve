package jp.contest.winter.ui.hud

import jp.contest.winter.api.SkillId
import jp.contest.winter.skill.SkillExpLogic
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class SidebarSkillRowsTest {
    @Test
    fun `sidebar preserves existing information and renders the personal skill rows within fifteen rows`() {
        val cooking = SkillExpLogic.addExp(SkillExpLogic.defaultProgress(SkillId.COOKING), 78).first
        val tech = SkillExpLogic.addExp(SkillExpLogic.defaultProgress(SkillId.TECH), 1500).first
        val rows = sidebarRows(ZoneDisplayMeta.BASE_TOWN, 50, 3, 1, 1, "2/4人", true, "残り3体", cooking, tech)
        assertEquals(15, rows.size)
        assertEquals(15, rows.map { it.key }.toSet().size)
        assertTrue(rows.map { it.key }.containsAll(listOf("zone", "repair", "damage", "snow", "dog", "sleep", "goal")))
        val plain = PlainTextComponentSerializer.plainText()
        val rendered = rows.associate { it.key to plain.serialize(it.render()) }
        assertTrue("残り3体" in rendered.getValue("goal"))
        assertTrue("料理" in rendered.getValue("cooking") && "[あと32XP]" in rendered.getValue("cooking"))
        assertEquals("料理 Lv.2 [あと32XP]", rows.single { it.key == "cooking" }.text)
        assertEquals("技術 Lv.5 [MAX]", rows.single { it.key == "tech" }.text)
        assertTrue("[MAX]" in rendered.getValue("tech"))
    }

    @Test
    fun `sidebar renders remaining tech XP accurately under the expanded tech XP table`() {
        val cooking = SkillExpLogic.addExp(SkillExpLogic.defaultProgress(SkillId.COOKING), 300).first
        val techAt150 = SkillExpLogic.addExp(SkillExpLogic.defaultProgress(SkillId.TECH), 150).first
        val rows = skillSidebarRows(cooking, techAt150)
        assertEquals("料理 Lv.5 [MAX]", rows.single { it.key == "cooking" }.text)
        assertEquals("技術 Lv.1 [あと130XP]", rows.single { it.key == "tech" }.text)
    }
}
