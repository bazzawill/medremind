package com.medremind.shared.schedule

import com.medremind.shared.WearPaths
import com.medremind.shared.model.ScheduleType
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

data class ScheduleRule(
    val scheduleId: Long,
    val medicationId: Long,
    val hour: Int,
    val minute: Int,
    val scheduleType: ScheduleType,
    val daysOfWeekMask: Int = DayOfWeekMask.ALL_DAYS,
    val intervalDays: Int = 1,
    val startEpochDay: Long = LocalDate.now().toEpochDay(),
    val isEnabled: Boolean = true
)

object ScheduleCalculator {
    private const val MAX_LOOKAHEAD_DAYS = 366

    fun occursOnDate(rule: ScheduleRule, date: LocalDate): Boolean {
        if (!rule.isEnabled) return false
        return when (rule.scheduleType) {
            ScheduleType.DAILY -> true
            ScheduleType.WEEKLY -> DayOfWeekMask.contains(rule.daysOfWeekMask, date.dayOfWeek)
            ScheduleType.INTERVAL_DAYS -> {
                val interval = rule.intervalDays.coerceAtLeast(1)
                val startDate = LocalDate.ofEpochDay(rule.startEpochDay)
                val daysBetween = ChronoUnit.DAYS.between(startDate, date)
                daysBetween >= 0 && (daysBetween % interval == 0L)
            }
        }
    }

    fun scheduledEpochMillisOnDate(
        rule: ScheduleRule,
        date: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long? {
        if (!occursOnDate(rule, date)) return null
        val localTime = LocalTime.of(rule.hour.coerceIn(0, 23), rule.minute.coerceIn(0, 59))
        return ZonedDateTime.of(date, localTime, zoneId).toInstant().toEpochMilli()
    }

    /**
     * Finds the next scheduled dose strictly after [afterEpochMillis].
     */
    fun nextOccurrenceAfter(
        rule: ScheduleRule,
        afterEpochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long? {
        if (!rule.isEnabled) return null
        val afterZdt = Instant.ofEpochMilli(afterEpochMillis).atZone(zoneId)
        val startDate = afterZdt.toLocalDate()
        val targetTime = LocalTime.of(rule.hour.coerceIn(0, 23), rule.minute.coerceIn(0, 59))

        for (dayOffset in 0..MAX_LOOKAHEAD_DAYS) {
            val candidateDate = startDate.plusDays(dayOffset.toLong())
            if (!occursOnDate(rule, candidateDate)) continue
            val candidateMillis = ZonedDateTime.of(candidateDate, targetTime, zoneId)
                .toInstant()
                .toEpochMilli()
            if (candidateMillis > afterEpochMillis) {
                return candidateMillis
            }
        }
        return null
    }

    /**
     * Computes the next reminder trigger time, defaulting to +10 minutes from [nowMillis].
     */
    fun computeNextReminderMillis(
        nowMillis: Long,
        repeatIntervalMinutes: Int = WearPaths.DEFAULT_REPEAT_INTERVAL_MINUTES
    ): Long {
        val safeMinutes = repeatIntervalMinutes.coerceAtLeast(1)
        return nowMillis + safeMinutes * 60_000L
    }

    /**
     * Determines whether we should schedule another repeat reminder for an un-taken dose.
     * Continues every N minutes up to [maxReminderHours] after the originally scheduled dose time.
     */
    fun shouldContinueReminding(
        scheduledTimeMillis: Long,
        nowMillis: Long,
        maxReminderHours: Int = WearPaths.DEFAULT_MAX_REMINDER_HOURS
    ): Boolean {
        if (maxReminderHours <= 0) return true
        val maxWindowMillis = maxReminderHours * 3_600_000L
        return (nowMillis - scheduledTimeMillis) < maxWindowMillis
    }

    fun doseKey(medicationId: Long, scheduleId: Long, scheduledTimeMillis: Long): String =
        "${medicationId}_${scheduleId}_${scheduledTimeMillis}"

    fun notificationId(medicationId: Long, scheduleId: Long, scheduledTimeMillis: Long): Int {
        val hash = doseKey(medicationId, scheduleId, scheduledTimeMillis).hashCode()
        return ((hash and 0x7FFFFFFF) % 1_000_000) + 10_000
    }

    fun alarmRequestCode(
        medicationId: Long,
        scheduleId: Long,
        scheduledTimeMillis: Long,
        isRepeat: Boolean
    ): Int {
        val prefix = if (isRepeat) "R:" else "D:"
        val hash = "$prefix${doseKey(medicationId, scheduleId, scheduledTimeMillis)}".hashCode()
        return ((hash and 0x7FFFFFFF) % 10_000_000) + if (isRepeat) 20_000_000 else 10_000_000
    }
}
