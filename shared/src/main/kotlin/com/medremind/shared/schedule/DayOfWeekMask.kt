package com.medremind.shared.schedule

import java.time.DayOfWeek

object DayOfWeekMask {
    const val MONDAY = 1 shl 0
    const val TUESDAY = 1 shl 1
    const val WEDNESDAY = 1 shl 2
    const val THURSDAY = 1 shl 3
    const val FRIDAY = 1 shl 4
    const val SATURDAY = 1 shl 5
    const val SUNDAY = 1 shl 6
    const val ALL_DAYS = MONDAY or TUESDAY or WEDNESDAY or THURSDAY or FRIDAY or SATURDAY or SUNDAY

    fun bitFor(dayOfWeek: DayOfWeek): Int = 1 shl (dayOfWeek.value - 1)

    fun contains(mask: Int, dayOfWeek: DayOfWeek): Boolean = (mask and bitFor(dayOfWeek)) != 0

    fun toggle(mask: Int, dayOfWeek: DayOfWeek): Int = mask xor bitFor(dayOfWeek)

    fun fromDays(days: Collection<DayOfWeek>): Int =
        days.fold(0) { acc, day -> acc or bitFor(day) }

    fun toDays(mask: Int): List<DayOfWeek> =
        DayOfWeek.entries.filter { contains(mask, it) }

    fun shortLabel(dayOfWeek: DayOfWeek): String = when (dayOfWeek) {
        DayOfWeek.MONDAY -> "Mon"
        DayOfWeek.TUESDAY -> "Tue"
        DayOfWeek.WEDNESDAY -> "Wed"
        DayOfWeek.THURSDAY -> "Thu"
        DayOfWeek.FRIDAY -> "Fri"
        DayOfWeek.SATURDAY -> "Sat"
        DayOfWeek.SUNDAY -> "Sun"
    }

    fun formatMask(mask: Int): String {
        if (mask == ALL_DAYS) return "Every day"
        val weekdays = MONDAY or TUESDAY or WEDNESDAY or THURSDAY or FRIDAY
        if (mask == weekdays) return "Weekdays"
        val weekends = SATURDAY or SUNDAY
        if (mask == weekends) return "Weekends"
        val days = toDays(mask)
        if (days.isEmpty()) return "No days selected"
        return days.joinToString(", ") { shortLabel(it) }
    }
}
