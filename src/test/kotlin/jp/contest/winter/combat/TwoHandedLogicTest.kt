package jp.contest.winter.combat

import jp.contest.winter.api.ItemId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TwoHandedLogicTest {
    @Test
    fun `only the mochi launcher is two handed`() {
        assertEquals(listOf(ItemId.MOCHI_LAUNCHER), ItemId.entries.filter { TwoHandedLogic.isTwoHanded(it) })
        assertEquals(false, TwoHandedLogic.isTwoHanded(null))
    }
}
