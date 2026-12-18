package io.github.abhieq31.transitalarm.schedule

import java.time.ZonedDateTime

object ScheduleMath {
    /**
     * Next moment (strictly after [now]) at [hour]:[minute] on one of [days]
     * (ISO 1 = Monday … 7 = Sunday). Empty [days] means "the next occurrence, any day".
     */
    fun nextStart(now: ZonedDateTime, hour: Int, minute: Int, days: Set<Int>): ZonedDateTime {
        var candidate = now.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
        if (!candidate.isAfter(now)) candidate = candidate.plusDays(1)
        if (days.isEmpty()) return candidate
        repeat(7) {
            if (candidate.dayOfWeek.value in days) return candidate
            candidate = candidate.plusDays(1).withHour(hour).withMinute(minute)
        }
        return candidate
    }
}
