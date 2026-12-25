package jp.contest.winter.cooking

import jp.contest.winter.api.AnchorPoint
import jp.contest.winter.api.ItemId
import jp.contest.winter.setup.MapConfigCodec
import org.bukkit.configuration.file.YamlConfiguration
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class MultiStationTest {
    @Test
    fun independentStationsRetainProgressAcrossRespawnAndRemoval() {
        val pots = linkedMapOf<String, NabeState>()
        val mortars = linkedMapOf<AnchorPoint, MochiUsuState>()
        val a = AnchorPoint(0.5, 65.0, 0.5)
        val b = a.copy(x = 3.5)
        fun spawn() {
            pots.syncStations(listOf("a", "b"), ::NabeState)
            mortars.syncStations(listOf(a, b)) { MochiUsuState() }
        }
        spawn()
        pots.getValue("b").addIngredient(ItemId.FRESH_MOCHI)
        mortars.getValue(b).start(10L)
        spawn()
        assertTrue(pots.getValue("a").ingredients.isEmpty())
        assertEquals(MochiUsuStatus.IDLE, mortars.getValue(a).status)
        pots.syncStations(listOf("b"), ::NabeState)
        mortars.syncStations(listOf(b)) { MochiUsuState() }
        assertEquals(listOf(ItemId.FRESH_MOCHI), pots.values.single().ingredients)
        assertEquals(MochiUsuStatus.POUNDING, mortars.values.single().status)
    }

    @Test
    fun legacyLocationsAreFirstAndNotDuplicated() {
        for ((single, plural) in listOf("nabe" to "nabe-stations", "mochi_usu" to "mochi-usus")) {
            val yaml = YamlConfiguration()
            yaml.set("stations.$single.x", 1)
            yaml.set("stations.$single.z", 2)
            yaml.set("stations.$plural", listOf(mapOf("x" to 3, "z" to 2), mapOf("x" to 1, "z" to 2)))
            assertEquals(listOf(1.0, 3.0), MapConfigCodec.readStations(yaml, single, plural).map { it.x })
        }
    }
}
