package com.medremind.shared.schedule

import com.medremind.shared.WearPaths
import com.medremind.shared.model.DoseStatus
import com.medremind.shared.model.ScheduleType
import com.medremind.shared.model.WearCancelAlertPayload
import com.medremind.shared.model.WearDoseActionRequest
import com.medremind.shared.model.WearDoseAlertPayload
import com.medremind.shared.model.WearDoseItem
import com.medremind.shared.model.WearJson
import com.medremind.shared.model.WearTodayState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ScheduleCalculatorTest {

    private val utc = ZoneId.of("UTC")

    @Test
    fun dailySchedule_findsSameDayIfLaterAndNextDayIfPast() {
        val rule = ScheduleRule(
            scheduleId = 1L,
            medicationId = 10L,
            hour = 8,
            minute = 30,
            scheduleType = ScheduleType.DAILY
        )

        val morningBefore = ZonedDateTime.of(2026, 6, 10, 8, 0, 0, 0, utc).toInstant().toEpochMilli()
        val expectedToday = ZonedDateTime.of(2026, 6, 10, 8, 30, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals(expectedToday, ScheduleCalculator.nextOccurrenceAfter(rule, morningBefore, utc))

        val morningAtExactTime = expectedToday
        val expectedTomorrow = ZonedDateTime.of(2026, 6, 11, 8, 30, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals(expectedTomorrow, ScheduleCalculator.nextOccurrenceAfter(rule, morningAtExactTime, utc))
    }

    @Test
    fun weeklySchedule_skipsUnselectedDays() {
        // 2026-06-08 is Monday, 2026-06-10 is Wednesday, 2026-06-12 is Friday
        val mask = DayOfWeekMask.fromDays(listOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY))
        val rule = ScheduleRule(
            scheduleId = 2L,
            medicationId = 10L,
            hour = 9,
            minute = 0,
            scheduleType = ScheduleType.WEEKLY,
            daysOfWeekMask = mask
        )

        assertTrue(ScheduleCalculator.occursOnDate(rule, LocalDate.of(2026, 6, 8)))
        assertFalse(ScheduleCalculator.occursOnDate(rule, LocalDate.of(2026, 6, 9)))
        assertTrue(ScheduleCalculator.occursOnDate(rule, LocalDate.of(2026, 6, 10)))

        val mondayAfterDose = ZonedDateTime.of(2026, 6, 8, 9, 5, 0, 0, utc).toInstant().toEpochMilli()
        val expectedWednesday = ZonedDateTime.of(2026, 6, 10, 9, 0, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals(expectedWednesday, ScheduleCalculator.nextOccurrenceAfter(rule, mondayAfterDose, utc))
    }

    @Test
    fun intervalDaysSchedule_matchesEveryNDaysFromStartDate() {
        val start = LocalDate.of(2026, 6, 1)
        val rule = ScheduleRule(
            scheduleId = 3L,
            medicationId = 20L,
            hour = 20,
            minute = 0,
            scheduleType = ScheduleType.INTERVAL_DAYS,
            intervalDays = 3,
            startEpochDay = start.toEpochDay()
        )

        assertFalse(ScheduleCalculator.occursOnDate(rule, LocalDate.of(2026, 5, 31)))
        assertTrue(ScheduleCalculator.occursOnDate(rule, LocalDate.of(2026, 6, 1)))
        assertFalse(ScheduleCalculator.occursOnDate(rule, LocalDate.of(2026, 6, 2)))
        assertFalse(ScheduleCalculator.occursOnDate(rule, LocalDate.of(2026, 6, 3)))
        assertTrue(ScheduleCalculator.occursOnDate(rule, LocalDate.of(2026, 6, 4)))
    }

    @Test
    fun repeatReminder_defaultsToTenMinutesAndStopsAfterWindow() {
        val scheduled = ZonedDateTime.of(2026, 6, 10, 8, 0, 0, 0, utc).toInstant().toEpochMilli()
        val nextReminder = ScheduleCalculator.computeNextReminderMillis(scheduled)
        assertEquals(scheduled + 10 * 60_000L, nextReminder)

        val elevenHoursLater = scheduled + 11 * 3_600_000L
        assertTrue(ScheduleCalculator.shouldContinueReminding(scheduled, elevenHoursLater, maxReminderHours = 12))

        val twelveHoursLater = scheduled + 12 * 3_600_000L
        assertFalse(ScheduleCalculator.shouldContinueReminding(scheduled, twelveHoursLater, maxReminderHours = 12))
    }

    @Test
    fun alarmAndNotificationIds_areDistinctForDueVsRepeatAndDifferentMeds() {
        val time = ZonedDateTime.of(LocalDate.of(2026, 6, 10), LocalTime.of(8, 0), utc)
            .toInstant().toEpochMilli()

        val dueCode = ScheduleCalculator.alarmRequestCode(1L, 10L, time, isRepeat = false)
        val repeatCode = ScheduleCalculator.alarmRequestCode(1L, 10L, time, isRepeat = true)
        assertNotEquals(dueCode, repeatCode)

        val notifMed1 = ScheduleCalculator.notificationId(1L, 10L, time)
        val notifMed2 = ScheduleCalculator.notificationId(2L, 11L, time)
        assertNotEquals(notifMed1, notifMed2)
    }

    @Test
    fun wearJson_roundTripsStateAndActionRequests() {
        val state = WearTodayState(
            dateIso = "2026-06-10",
            updatedAtMillis = 123456L,
            doses = listOf(
                WearDoseItem(
                    doseKey = "1_2_3",
                    medicationId = 1L,
                    scheduleId = 2L,
                    medicationName = "Metformin",
                    dosage = "500 mg",
                    instructions = "With breakfast",
                    colorHex = 0xFF00897B,
                    scheduledTimeMillis = 3L,
                    scheduledTimeFormatted = "8:00 AM",
                    status = DoseStatus.DUE,
                    reminderCount = 2
                )
            )
        )
        val encoded = WearJson.encodeTodayState(state)
        val decoded = WearJson.decodeTodayState(encoded)
        assertEquals(state, decoded)

        val action = WearDoseActionRequest(1L, 2L, 3L, "TAKE")
        val decodedAction = WearJson.decodeActionRequest(WearJson.encodeActionRequest(action))
        assertEquals(action, decodedAction)
        assertNotNull(decodedAction)

        val alert = WearDoseAlertPayload(
            doseKey = "1_2_3",
            medicationId = 1L,
            scheduleId = 2L,
            medicationName = "Metformin",
            dosage = "Tablet 500 mg",
            instructions = "With food",
            scheduledTimeMillis = 3L,
            scheduledTimeFormatted = "8:00 AM",
            reminderCount = 2,
            repeatIntervalMinutes = 10,
            isTest = false
        )
        assertEquals(alert, WearJson.decodeDoseAlert(WearJson.encodeDoseAlert(alert)))

        val cancel = WearCancelAlertPayload(doseKey = "1_2_3", isTest = false)
        assertEquals(cancel, WearJson.decodeCancelAlert(WearJson.encodeCancelAlert(cancel)))
    }

    @Test
    fun wearPayloadValidation_rejectsInvalidIdsActionsAndOversizedPayloads() {
        assertTrue(WearDoseActionRequest(1L, 2L, 1000L, WearPaths.ACTION_TAKE).isValid())
        assertFalse(WearDoseActionRequest(0L, 2L, 1000L, WearPaths.ACTION_TAKE).isValid())
        assertFalse(WearDoseActionRequest(1L, -1L, 1000L, WearPaths.ACTION_TAKE).isValid())
        assertFalse(WearDoseActionRequest(1L, 2L, 1000L, "DROP_TABLE").isValid())

        val validTestAlert = WearDoseAlertPayload(
            doseKey = "test_watch_alert",
            medicationId = 0L,
            scheduleId = 0L,
            medicationName = "MedRemind Test",
            scheduledTimeMillis = 1000L,
            scheduledTimeFormatted = "Now",
            isTest = true
        )
        assertTrue(validTestAlert.isValid())

        val invalidNonTestAlert = validTestAlert.copy(isTest = false)
        assertFalse(invalidNonTestAlert.isValid())

        assertFalse(WearCancelAlertPayload(doseKey = "").isValid())

        val oversizedBytes = ByteArray(WearPaths.MAX_WEAR_PAYLOAD_BYTES + 1) { ' '.code.toByte() }
        assertThrows(IllegalArgumentException::class.java) {
            WearJson.decodeActionRequest(oversizedBytes)
        }
    }
}
