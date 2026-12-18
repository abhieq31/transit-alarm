package io.github.abhieq31.transitalarm.schedule

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class ScheduleMathTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    @Test
    fun oneOffSchedulesLaterSameDayIfInFuture() {
        val now = ZonedDateTime.of(2026, 12, 18, 16, 0, 0, 0, zone) // Friday 4:00 PM
        val next = ScheduleMath.nextStart(now, 17, 30, emptySet())
        assertEquals(ZonedDateTime.of(2026, 12, 18, 17, 30, 0, 0, zone), next)
    }

    @Test
    fun exactSameMinuteSchedulesNextDay() {
        val now = ZonedDateTime.of(2026, 12, 18, 17, 30, 0, 0, zone) // Friday 5:30 PM
        val next = ScheduleMath.nextStart(now, 17, 30, emptySet())
        assertEquals(ZonedDateTime.of(2026, 12, 19, 17, 30, 0, 0, zone), next)
    }

    @Test
    fun weekdaysSkipsWeekendToMonday() {
        val now = ZonedDateTime.of(2026, 12, 18, 18, 0, 0, 0, zone) // Friday 6:00 PM
        val next = ScheduleMath.nextStart(now, 17, 30, setOf(1, 2, 3, 4, 5))
        assertEquals(ZonedDateTime.of(2026, 12, 21, 17, 30, 0, 0, zone), next) // Monday
    }

    @Test
    fun singleDayWrapsToNextWeek() {
        val now = ZonedDateTime.of(2026, 12, 16, 10, 0, 0, 0, zone) // Wednesday
        val next = ScheduleMath.nextStart(now, 9, 0, setOf(1)) // Monday only
        assertEquals(ZonedDateTime.of(2026, 12, 21, 9, 0, 0, 0, zone), next)
    }

    @Test
    fun everyDaySchedulesTomorrowWhenPastToday() {
        val now = ZonedDateTime.of(2026, 12, 18, 20, 0, 0, 0, zone)
        val next = ScheduleMath.nextStart(now, 8, 15, (1..7).toSet())
        assertEquals(ZonedDateTime.of(2026, 12, 19, 8, 15, 0, 0, zone), next)
    }
}
