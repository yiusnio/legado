package io.legado.app.help.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeScheduleRulesTest {

    @Test
    fun `normal period includes start and excludes end`() {
        val period = ThemeSchedulePeriod("day", 8 * 60, 18 * 60, "1")

        assertNotNull(active(period, 8 * 60, today = "d1"))
        assertNotNull(active(period, 17 * 60 + 59, today = "d1"))
        assertNull(active(period, 18 * 60, today = "d1"))
        assertNull(active(period, 7 * 60 + 59, today = "d1"))
    }

    @Test
    fun `overnight period keeps the start date in its occurrence key`() {
        val period = ThemeSchedulePeriod("night", 22 * 60, 6 * 60, "2")

        assertEquals("night:d1", active(period, 23 * 60, today = "d1")?.instanceKey)
        assertEquals("night:d1", active(period, 2 * 60, today = "d2", previous = "d1")?.instanceKey)
        assertNull(active(period, 6 * 60, today = "d2"))
    }

    @Test
    fun `overlap validation handles midnight and permits adjacent ranges`() {
        val night = ThemeSchedulePeriod("night", 22 * 60, 6 * 60, "2")
        val adjacentDay = ThemeSchedulePeriod("day", 6 * 60, 22 * 60, "1")
        val overlap = ThemeSchedulePeriod("overlap", 5 * 60, 7 * 60, "1")

        assertTrue(ThemeScheduleRules.isValid(listOf(night, adjacentDay)))
        assertFalse(ThemeScheduleRules.isValid(listOf(night, adjacentDay.copy(id = "night"))))
        assertFalse(ThemeScheduleRules.isValid(listOf(night, overlap)))
        assertFalse(
            ThemeScheduleRules.isValid(
                listOf(ThemeSchedulePeriod("invalid", 9 * 60, 9 * 60, "2"))
            )
        )
    }

    @Test
    fun `manual override applies only to matching period occurrence`() {
        val active = active(
            ThemeSchedulePeriod("night", 22 * 60, 6 * 60, "2"),
            23 * 60,
            today = "d1",
        )!!

        assertEquals("1", ThemeScheduleRules.effectiveMode(active, "night:d1", "1"))
        assertEquals("2", ThemeScheduleRules.effectiveMode(active, "night:d0", "1"))
        assertEquals("1", ThemeScheduleRules.effectiveMode(null, "outside", "1"))
        assertEquals("0", ThemeScheduleRules.effectiveMode(null, "night:d1", "1"))
    }

    @Test
    fun `system snapshot follows system night while explicit modes stay fixed`() {
        assertEquals("2", ThemeScheduleRules.snapshotMode("0", systemNight = true))
        assertEquals("1", ThemeScheduleRules.snapshotMode("0", systemNight = false))
        assertEquals("3", ThemeScheduleRules.snapshotMode("3", systemNight = true))
    }

    private fun active(
        period: ThemeSchedulePeriod,
        minute: Int,
        today: String,
        previous: String = "previous-$today",
    ): ThemeScheduleRules.ActivePeriod? = ThemeScheduleRules.findActivePeriod(
        periods = listOf(period),
        minuteOfDay = minute,
        todayKey = today,
        previousDayKey = previous,
    )
}
