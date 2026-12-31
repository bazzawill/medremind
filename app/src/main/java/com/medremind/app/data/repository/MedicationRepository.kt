package com.medremind.app.data.repository

import com.medremind.app.alarm.DoseAlarmScheduler
import com.medremind.app.data.local.AppPreferences
import com.medremind.app.data.local.DoseLogDao
import com.medremind.app.data.local.DoseLogEntity
import com.medremind.app.data.local.MedicationDao
import com.medremind.app.data.local.MedicationEntity
import com.medremind.app.data.local.MedicationScheduleEntity
import com.medremind.app.data.local.MedicationWithSchedules
import com.medremind.app.notification.DoseNotificationManager
import com.medremind.shared.WearPaths
import com.medremind.shared.model.DoseStatus
import com.medremind.shared.model.ScheduleType
import com.medremind.shared.model.WearDoseItem
import com.medremind.shared.model.WearTodayState
import com.medremind.shared.schedule.ScheduleCalculator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class ScheduledDoseItem(
    val doseKey: String,
    val medicationId: Long,
    val scheduleId: Long,
    val medicationName: String,
    val dosage: String,
    val instructions: String,
    val colorHex: Long,
    val repeatIntervalMinutes: Int,
    val scheduledTimeMillis: Long,
    val status: DoseStatus,
    val takenAtMillis: Long?,
    val reminderCount: Int
)

data class ScheduleDraft(
    val hour: Int,
    val minute: Int,
    val scheduleType: ScheduleType,
    val daysOfWeekMask: Int,
    val intervalDays: Int,
    val startEpochDay: Long = LocalDate.now().toEpochDay(),
    val isEnabled: Boolean = true
)

class MedicationRepository(
    private val medicationDao: MedicationDao,
    private val doseLogDao: DoseLogDao,
    private val alarmScheduler: DoseAlarmScheduler,
    private val notificationManager: DoseNotificationManager,
    private val preferences: AppPreferences,
    private val onStateChanged: suspend () -> Unit = {},
    private val onCancelWatchAlert: suspend (doseKey: String) -> Unit = {}
) {

    fun observeAllMedications(): Flow<List<MedicationWithSchedules>> =
        medicationDao.observeAllWithSchedules()

    fun observeRecentLogs(limit: Int = 250): Flow<List<DoseLogEntity>> =
        doseLogDao.observeRecentLogs(limit)

    fun observeDosesForDate(
        date: LocalDate,
        nowMillisFlow: Flow<Long>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Flow<List<ScheduledDoseItem>> {
        val startMillis = date.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val endMillis = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()

        return combine(
            medicationDao.observeAllWithSchedules(),
            doseLogDao.observeLogsInRange(startMillis, endMillis),
            nowMillisFlow
        ) { meds, logs, nowMillis ->
            buildScheduledDosesForDate(meds, logs, date, nowMillis, zoneId)
        }
    }

    suspend fun getTodayWearState(
        date: LocalDate = LocalDate.now(),
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): WearTodayState {
        val startMillis = date.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val endMillis = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        val meds = medicationDao.getAllWithSchedules()
        val logs = doseLogDao.getLogsInRange(startMillis, endMillis)
        val items = buildScheduledDosesForDate(meds, logs, date, nowMillis, zoneId)
        val formatter = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())

        return WearTodayState(
            dateIso = date.toString(),
            updatedAtMillis = nowMillis,
            doses = items.map { item ->
                WearDoseItem(
                    doseKey = item.doseKey,
                    medicationId = item.medicationId,
                    scheduleId = item.scheduleId,
                    medicationName = item.medicationName,
                    dosage = item.dosage,
                    instructions = item.instructions,
                    colorHex = item.colorHex,
                    scheduledTimeMillis = item.scheduledTimeMillis,
                    scheduledTimeFormatted = Instant.ofEpochMilli(item.scheduledTimeMillis)
                        .atZone(zoneId)
                        .format(formatter),
                    status = item.status,
                    takenAtMillis = item.takenAtMillis,
                    reminderCount = item.reminderCount
                )
            }
        )
    }

    suspend fun getMedicationWithSchedules(id: Long): MedicationWithSchedules? =
        medicationDao.getByIdWithSchedules(id)

    suspend fun getMedicationById(id: Long): MedicationEntity? =
        medicationDao.getMedicationById(id)

    suspend fun getScheduleById(scheduleId: Long): MedicationScheduleEntity? =
        medicationDao.getScheduleById(scheduleId)

    suspend fun getDoseLog(
        medicationId: Long,
        scheduleId: Long,
        scheduledTimeMillis: Long
    ): DoseLogEntity? {
        val key = ScheduleCalculator.doseKey(medicationId, scheduleId, scheduledTimeMillis)
        return doseLogDao.getByDoseKey(key)
    }

    suspend fun saveMedicationWithSchedules(
        existingId: Long? = null,
        name: String,
        dosage: String,
        instructions: String,
        colorHex: Long,
        repeatIntervalMinutes: Int,
        isActive: Boolean = true,
        schedules: List<ScheduleDraft>
    ): Long {
        val nowMillis = System.currentTimeMillis()
        val medicationId: Long

        val safeName = sanitizeText(name, WearPaths.MAX_MEDICATION_NAME_LENGTH)
        require(safeName.isNotEmpty()) { "Medication name must not be blank" }
        val safeDosage = sanitizeText(dosage, WearPaths.MAX_DOSAGE_LENGTH)
        val safeInstructions = sanitizeText(instructions, WearPaths.MAX_INSTRUCTIONS_LENGTH)
        val safeRepeatMinutes = repeatIntervalMinutes.coerceIn(1, WearPaths.MAX_REPEAT_INTERVAL_MINUTES)

        if (existingId != null && existingId > 0L) {
            val existing = medicationDao.getByIdWithSchedules(existingId)
            if (existing != null) {
                val activeDueLogs = doseLogDao.getActiveDueLogsForMedication(existingId)
                alarmScheduler.cancelAllForMedication(existing.schedules, activeDueLogs, nowMillis)
                activeDueLogs.forEach {
                    notificationManager.cancelDoseNotification(
                        it.medicationId,
                        it.scheduleId,
                        it.scheduledTimeMillis
                    )
                }
            }
            medicationDao.updateMedication(
                MedicationEntity(
                    id = existingId,
                    name = safeName,
                    dosage = safeDosage,
                    instructions = safeInstructions,
                    colorHex = colorHex,
                    repeatIntervalMinutes = safeRepeatMinutes,
                    isActive = isActive,
                    createdAtMillis = existing?.medication?.createdAtMillis ?: nowMillis
                )
            )
            medicationDao.deleteSchedulesForMedication(existingId)
            medicationId = existingId
        } else {
            medicationId = medicationDao.insertMedication(
                MedicationEntity(
                    name = safeName,
                    dosage = safeDosage,
                    instructions = safeInstructions,
                    colorHex = colorHex,
                    repeatIntervalMinutes = safeRepeatMinutes,
                    isActive = isActive,
                    createdAtMillis = nowMillis
                )
            )
        }

        val scheduleEntities = schedules.map { draft ->
            MedicationScheduleEntity(
                medicationId = medicationId,
                hour = draft.hour.coerceIn(0, 23),
                minute = draft.minute.coerceIn(0, 59),
                scheduleType = draft.scheduleType.name,
                daysOfWeekMask = draft.daysOfWeekMask,
                intervalDays = draft.intervalDays.coerceIn(1, WearPaths.MAX_INTERVAL_DAYS),
                startEpochDay = draft.startEpochDay,
                isEnabled = draft.isEnabled
            )
        }
        val insertedIds = medicationDao.insertSchedules(scheduleEntities)

        if (isActive) {
            scheduleEntities.zip(insertedIds).forEach { (entity, id) ->
                if (entity.isEnabled) {
                    alarmScheduler.scheduleNextOccurrence(
                        schedule = entity.copy(id = id),
                        afterMillis = nowMillis
                    )
                }
            }
        }

        onStateChanged()
        return medicationId
    }

    suspend fun setMedicationActive(medicationId: Long, isActive: Boolean) {
        val nowMillis = System.currentTimeMillis()
        val existing = medicationDao.getByIdWithSchedules(medicationId) ?: return
        medicationDao.setMedicationActive(medicationId, isActive)

        if (isActive) {
            existing.schedules.filter { it.isEnabled }.forEach { schedule ->
                alarmScheduler.scheduleNextOccurrence(schedule, nowMillis)
            }
        } else {
            val activeDueLogs = doseLogDao.getActiveDueLogsForMedication(medicationId)
            alarmScheduler.cancelAllForMedication(existing.schedules, activeDueLogs, nowMillis)
            activeDueLogs.forEach {
                notificationManager.cancelDoseNotification(
                    it.medicationId,
                    it.scheduleId,
                    it.scheduledTimeMillis
                )
            }
        }
        onStateChanged()
    }

    suspend fun deleteMedication(medicationId: Long) {
        val nowMillis = System.currentTimeMillis()
        val existing = medicationDao.getByIdWithSchedules(medicationId)
        if (existing != null) {
            val activeDueLogs = doseLogDao.getActiveDueLogsForMedication(medicationId)
            alarmScheduler.cancelAllForMedication(existing.schedules, activeDueLogs, nowMillis)
            activeDueLogs.forEach {
                notificationManager.cancelDoseNotification(
                    it.medicationId,
                    it.scheduleId,
                    it.scheduledTimeMillis
                )
            }
        }
        medicationDao.deleteMedicationById(medicationId)
        onStateChanged()
    }

    suspend fun recordDoseReminded(
        medication: MedicationEntity,
        scheduleId: Long,
        scheduledTimeMillis: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): DoseLogEntity {
        val key = ScheduleCalculator.doseKey(medication.id, scheduleId, scheduledTimeMillis)
        val existing = doseLogDao.getByDoseKey(key)
        val updated = DoseLogEntity(
            id = existing?.id ?: 0L,
            doseKey = key,
            medicationId = medication.id,
            scheduleId = scheduleId,
            medicationNameSnapshot = medication.name,
            dosageSnapshot = medication.dosage,
            scheduledTimeMillis = scheduledTimeMillis,
            status = DoseStatus.DUE.name,
            takenAtMillis = null,
            reminderCount = (existing?.reminderCount ?: 0) + 1,
            lastRemindedAtMillis = nowMillis
        )
        doseLogDao.upsert(updated)
        return updated
    }

    suspend fun markDoseTaken(
        medicationId: Long,
        scheduleId: Long,
        scheduledTimeMillis: Long,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val med = medicationDao.getMedicationById(medicationId)
        val key = ScheduleCalculator.doseKey(medicationId, scheduleId, scheduledTimeMillis)
        if (med == null) {
            // Medication was deleted before this notification/watch action arrived;
            // clean up stale alarms/alerts without violating DoseLogEntity's ForeignKey constraint.
            alarmScheduler.cancelRepeatReminder(medicationId, scheduleId, scheduledTimeMillis)
            alarmScheduler.cancelDueAlarm(medicationId, scheduleId, scheduledTimeMillis)
            notificationManager.cancelDoseNotification(medicationId, scheduleId, scheduledTimeMillis)
            onCancelWatchAlert(key)
            onStateChanged()
            return
        }
        val existing = doseLogDao.getByDoseKey(key)

        doseLogDao.upsert(
            DoseLogEntity(
                id = existing?.id ?: 0L,
                doseKey = key,
                medicationId = medicationId,
                scheduleId = scheduleId,
                medicationNameSnapshot = med.name,
                dosageSnapshot = med.dosage,
                scheduledTimeMillis = scheduledTimeMillis,
                status = DoseStatus.TAKEN.name,
                takenAtMillis = nowMillis,
                reminderCount = existing?.reminderCount ?: 0,
                lastRemindedAtMillis = existing?.lastRemindedAtMillis
            )
        )

        // Stop the 10-minute repeat alarm, cancel any pending due alarm, and clear phone+watch notification
        alarmScheduler.cancelRepeatReminder(medicationId, scheduleId, scheduledTimeMillis)
        alarmScheduler.cancelDueAlarm(medicationId, scheduleId, scheduledTimeMillis)
        notificationManager.cancelDoseNotification(medicationId, scheduleId, scheduledTimeMillis)
        onCancelWatchAlert(key)

        // If marked taken early, ensure the next future dose (e.g., tomorrow) is armed
        if (scheduledTimeMillis > nowMillis && med.isActive) {
            val schedule = medicationDao.getScheduleById(scheduleId)
            if (schedule != null && schedule.isEnabled) {
                alarmScheduler.scheduleNextOccurrence(schedule, scheduledTimeMillis + 1_000L)
            }
        }

        onStateChanged()
    }

    suspend fun markDoseSkipped(
        medicationId: Long,
        scheduleId: Long,
        scheduledTimeMillis: Long,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val med = medicationDao.getMedicationById(medicationId)
        val key = ScheduleCalculator.doseKey(medicationId, scheduleId, scheduledTimeMillis)
        if (med == null) {
            alarmScheduler.cancelRepeatReminder(medicationId, scheduleId, scheduledTimeMillis)
            alarmScheduler.cancelDueAlarm(medicationId, scheduleId, scheduledTimeMillis)
            notificationManager.cancelDoseNotification(medicationId, scheduleId, scheduledTimeMillis)
            onCancelWatchAlert(key)
            onStateChanged()
            return
        }
        val existing = doseLogDao.getByDoseKey(key)

        doseLogDao.upsert(
            DoseLogEntity(
                id = existing?.id ?: 0L,
                doseKey = key,
                medicationId = medicationId,
                scheduleId = scheduleId,
                medicationNameSnapshot = med.name,
                dosageSnapshot = med.dosage,
                scheduledTimeMillis = scheduledTimeMillis,
                status = DoseStatus.SKIPPED.name,
                takenAtMillis = null,
                reminderCount = existing?.reminderCount ?: 0,
                lastRemindedAtMillis = existing?.lastRemindedAtMillis
            )
        )

        alarmScheduler.cancelRepeatReminder(medicationId, scheduleId, scheduledTimeMillis)
        alarmScheduler.cancelDueAlarm(medicationId, scheduleId, scheduledTimeMillis)
        notificationManager.cancelDoseNotification(medicationId, scheduleId, scheduledTimeMillis)
        onCancelWatchAlert(key)

        if (scheduledTimeMillis > nowMillis && med.isActive) {
            val schedule = medicationDao.getScheduleById(scheduleId)
            if (schedule != null && schedule.isEnabled) {
                alarmScheduler.scheduleNextOccurrence(schedule, scheduledTimeMillis + 1_000L)
            }
        }

        onStateChanged()
    }

    suspend fun undoDoseStatus(
        medicationId: Long,
        scheduleId: Long,
        scheduledTimeMillis: Long,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val key = ScheduleCalculator.doseKey(medicationId, scheduleId, scheduledTimeMillis)
        doseLogDao.deleteByDoseKey(key)

        val med = medicationDao.getMedicationById(medicationId)
        val schedule = medicationDao.getScheduleById(scheduleId)
        if (med != null && med.isActive && schedule != null && schedule.isEnabled) {
            if (scheduledTimeMillis > nowMillis) {
                alarmScheduler.scheduleDueAlarm(medicationId, scheduleId, scheduledTimeMillis)
            } else if (ScheduleCalculator.shouldContinueReminding(
                    scheduledTimeMillis = scheduledTimeMillis,
                    nowMillis = nowMillis,
                    maxReminderHours = preferences.settings.value.maxReminderHours
                )
            ) {
                alarmScheduler.scheduleRepeatReminder(
                    medicationId = medicationId,
                    scheduleId = scheduleId,
                    scheduledTimeMillis = scheduledTimeMillis,
                    delayMinutes = med.repeatIntervalMinutes,
                    nowMillis = nowMillis
                )
            }
        }

        onStateChanged()
    }

    suspend fun rescheduleAllActiveAlarms() {
        val meds = medicationDao.getAllWithSchedules()
        val activeDueLogs = doseLogDao.getAllActiveDueLogs()
        alarmScheduler.rescheduleAll(
            medicationsWithSchedules = meds,
            activeDueLogs = activeDueLogs,
            maxReminderHours = preferences.settings.value.maxReminderHours
        )
    }

    companion object {
        internal fun sanitizeText(input: String, maxLength: Int): String =
            input.trim().take(maxLength.coerceAtLeast(0))

        internal fun buildScheduledDosesForDate(
            meds: List<MedicationWithSchedules>,
            logs: List<DoseLogEntity>,
            date: LocalDate,
            nowMillis: Long,
            zoneId: ZoneId
        ): List<ScheduledDoseItem> {
            val logsByKey = logs.associateBy { it.doseKey }
            val result = mutableListOf<ScheduledDoseItem>()
            val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()

            for (medWithSchedules in meds) {
                val med = medWithSchedules.medication
                if (!med.isActive) continue

                for (schedule in medWithSchedules.schedules) {
                    if (!schedule.isEnabled) continue
                    val scheduledMillis = ScheduleCalculator.scheduledEpochMillisOnDate(
                        rule = schedule.toScheduleRule(),
                        date = date,
                        zoneId = zoneId
                    ) ?: continue

                    val key = ScheduleCalculator.doseKey(med.id, schedule.id, scheduledMillis)
                    val log = logsByKey[key]

                    val status = when {
                        log != null -> log.parsedStatus()
                        date.isBefore(today) -> DoseStatus.MISSED
                        scheduledMillis <= nowMillis -> DoseStatus.DUE
                        else -> DoseStatus.UPCOMING
                    }

                    result.add(
                        ScheduledDoseItem(
                            doseKey = key,
                            medicationId = med.id,
                            scheduleId = schedule.id,
                            medicationName = med.name,
                            dosage = med.dosage,
                            instructions = med.instructions,
                            colorHex = med.colorHex,
                            repeatIntervalMinutes = med.repeatIntervalMinutes,
                            scheduledTimeMillis = scheduledMillis,
                            status = status,
                            takenAtMillis = log?.takenAtMillis,
                            reminderCount = log?.reminderCount ?: 0
                        )
                    )
                }
            }

            return result.sortedWith(
                compareBy<ScheduledDoseItem> { it.scheduledTimeMillis }
                    .thenBy { it.medicationName.lowercase() }
            )
        }
    }
}
