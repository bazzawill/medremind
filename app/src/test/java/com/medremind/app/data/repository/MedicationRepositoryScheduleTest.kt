package com.medremind.app.data.repository

import com.medremind.app.data.local.DoseLogEntity
import com.medremind.app.data.local.MedicationEntity
import com.medremind.app.data.local.MedicationScheduleEntity
import com.medremind.app.data.local.MedicationWithSchedules
import com.medremind.shared.WearPaths
import com.medremind.shared.model.DoseStatus
import com.medremind.shared.model.ScheduleType
import com.medremind.shared.schedule.DayOfWeekMask
import com.medremind.shared.schedule.ScheduleCalculator
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class MedicationRepositoryScheduleTest {

    private val utc = ZoneId.of("UTC")

    @Test
    fun buildScheduledDosesForDate_combinesSchedulesAndLogsCorrectly() {
        val date = LocalDate.of(2026, 6, 10)
        val nowMillis = ZonedDateTime.of(2026, 6, 10, 12, 0, 0, 0, utc).toInstant().toEpochMilli()

        val med1 = MedicationEntity(id = 1L, name = "Metformin", dosage = "500 mg")
        val med2 = MedicationEntity(id = 2L, name = "Vitamin D", dosage = "2000 IU")
        val pausedMed = MedicationEntity(id = 3L, name = "Paused Med", dosage = "10 mg", isActive = false)

        val s1Morning = MedicationScheduleEntity(
            id = 11L,
            medicationId = 1L,
            hour = 8,
            minute = 0,
            scheduleType = ScheduleType.DAILY.name,
            daysOfWeekMask = DayOfWeekMask.ALL_DAYS
        )
        val s1Evening = MedicationScheduleEntity(
            id = 12L,
            medicationId = 1L,
            hour = 20,
            minute = 0,
            scheduleType = ScheduleType.DAILY.name,
            daysOfWeekMask = DayOfWeekMask.ALL_DAYS
        )
        val s2Noon = MedicationScheduleEntity(
            id = 21L,
            medicationId = 2L,
            hour = 11,
            minute = 30,
            scheduleType = ScheduleType.DAILY.name,
            daysOfWeekMask = DayOfWeekMask.ALL_DAYS
        )
        val s3Paused = MedicationScheduleEntity(
            id = 31L,
            medicationId = 3L,
            hour = 9,
            minute = 0,
            scheduleType = ScheduleType.DAILY.name,
            daysOfWeekMask = DayOfWeekMask.ALL_DAYS
        )

        val meds = listOf(
            MedicationWithSchedules(med1, listOf(s1Morning, s1Evening)),
            MedicationWithSchedules(med2, listOf(s2Noon)),
            MedicationWithSchedules(pausedMed, listOf(s3Paused))
        )

        val morningMillis = ZonedDateTime.of(2026, 6, 10, 8, 0, 0, 0, utc).toInstant().toEpochMilli()
        val takenLog = DoseLogEntity(
            id = 1L,
            doseKey = ScheduleCalculator.doseKey(1L, 11L, morningMillis),
            medicationId = 1L,
            scheduleId = 11L,
            medicationNameSnapshot = "Metformin",
            dosageSnapshot = "500 mg",
            scheduledTimeMillis = morningMillis,
            status = DoseStatus.TAKEN.name,
            takenAtMillis = morningMillis + 120_000L,
            reminderCount = 1
        )

        val doses = MedicationRepository.buildScheduledDosesForDate(
            meds = meds,
            logs = listOf(takenLog),
            date = date,
            nowMillis = nowMillis,
            zoneId = utc
        )

        // Paused med excluded -> 3 doses chronologically: 08:00 (TAKEN), 11:30 (DUE), 20:00 (UPCOMING)
        assertEquals(3, doses.size)
        assertEquals(DoseStatus.TAKEN, doses[0].status)
        assertEquals("Metformin", doses[0].medicationName)

        assertEquals(DoseStatus.DUE, doses[1].status)
        assertEquals("Vitamin D", doses[1].medicationName)

        assertEquals(DoseStatus.UPCOMING, doses[2].status)
        assertEquals("Metformin", doses[2].medicationName)
    }

    @Test
    fun sanitizeText_trimsAndCapsMedicationFieldsAtConfiguredLimits() {
        val rawName = "   " + "M".repeat(250) + "   "
        val sanitizedName = MedicationRepository.sanitizeText(
            rawName,
            WearPaths.MAX_MEDICATION_NAME_LENGTH
        )
        assertEquals(WearPaths.MAX_MEDICATION_NAME_LENGTH, sanitizedName.length)

        val rawInstructions = "  Take with food  "
        assertEquals(
            "Take with food",
            MedicationRepository.sanitizeText(rawInstructions, WearPaths.MAX_INSTRUCTIONS_LENGTH)
        )
    }
}
