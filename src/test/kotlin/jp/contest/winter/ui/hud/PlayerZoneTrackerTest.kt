package jp.contest.winter.ui.hud

import jp.contest.winter.api.ZoneId.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class PlayerZoneTrackerTest {
    private val tracker = PlayerZoneTracker()

    @Test fun debounce() {
        assertFalse(tracker.observe(BASE_TOWN, 0))
        assertFalse(tracker.observe(CITY, 5))
        assertFalse(tracker.observe(BASE_TOWN, 20))
        assertFalse(tracker.observe(CITY, 25))
        assertFalse(tracker.observe(CITY, 44))
        assertEquals(ZoneDisplayMeta.BASE_TOWN, tracker.current)
        assertTrue(tracker.observe(CITY, 45))
        assertFalse(tracker.observe(CITY, 50))
    }

    @Test fun cooldown() {
        tracker.observe(BASE_TOWN, 0)
        tracker.observe(null, 5)
        assertTrue(tracker.observe(null, 25))
        assertEquals(ZoneDisplayMeta.FIELD, tracker.current)
        tracker.observe(CITY, 30)
        assertFalse(tracker.observe(CITY, 50))
        assertEquals(ZoneDisplayMeta.CITY, tracker.current)
        tracker.observe(MOUNTAIN, 85)
        assertTrue(tracker.observe(MOUNTAIN, 105))
    }

    @Test fun blackout() {
        assertFalse(tracker.observe(null, 0))
        tracker.observe(CITY, 5)
        assertFalse(tracker.observe(BRIDGE_RIVER, 25, silent = true))
        assertEquals(ZoneDisplayMeta.BRIDGE_RIVER, tracker.current)
        assertFalse(tracker.observe(CITY, 30))
        assertTrue(tracker.observe(CITY, 50))
    }
}
