package com.medremind.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.medremind.app.MedRemindApplication
import com.medremind.shared.model.DoseStatus
import com.medremind.shared.model.WearDoseAlertPayload
import com.medremind.shared.schedule.ScheduleCalculator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class DoseAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != ACTION_DOSE_DUE && action != ACTION_DOSE_REPEAT) return

        val medicationId = intent.getLongExtra(DoseAlarmScheduler.EXTRA_MEDICATION_ID, -1L)
        val scheduleId = intent.getLongExtra(DoseAlarmScheduler.EXTRA_SCHEDULE_ID, -1L)
        val scheduledTimeMillis = intent.getLongExtra(DoseAlarmScheduler.EXTRA_SCHEDULED_TIME_MILLIS, -1L)
        if (medicationId <= 0L || scheduleId <= 0L || scheduledTimeMillis <= 0L) return

        val pendingResult = goAsync()
        val app = context.applicationContext as? MedRemindApplication ?: run {
            pendingResult.finish()
            return
        }

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                runCatching {
                    val nowMillis = System.currentTimeMillis()
                    val repository = app.repository
                    val scheduler = app.alarmScheduler
                    val notificationManager = app.notificationManager
                    val settings = app.preferences.settings.value

                    val med = repository.getMedicationById(medicationId)
                    val schedule = repository.getScheduleById(scheduleId)

                    // Always arm the next occurrence (e.g., tomorrow) when the initial dose alarm fires
                    if (action == ACTION_DOSE_DUE && med != null && med.isActive && schedule != null && schedule.isEnabled) {
                        scheduler.scheduleNextOccurrence(
                            schedule = schedule,
                            afterMillis = maxOf(scheduledTimeMillis + 1_000L, nowMillis)
                        )
                    }

                    if (med == null || !med.isActive) {
                        scheduler.cancelRepeatReminder(medicationId, scheduleId, scheduledTimeMillis)
                        notificationManager.cancelDoseNotification(medicationId, scheduleId, scheduledTimeMillis)
                        return@runCatching
                    }

                    val existingLog = repository.getDoseLog(medicationId, scheduleId, scheduledTimeMillis)
                    if (existingLog != null) {
                        val status = existingLog.parsedStatus()
                        if (status == DoseStatus.TAKEN || status == DoseStatus.SKIPPED) {
                            scheduler.cancelRepeatReminder(medicationId, scheduleId, scheduledTimeMillis)
                            notificationManager.cancelDoseNotification(medicationId, scheduleId, scheduledTimeMillis)
                            return@runCatching
                        }
                    }

                    // Record reminder attempt & keep dose DUE
                    val updatedLog = repository.recordDoseReminded(
                        medication = med,
                        scheduleId = scheduleId,
                        scheduledTimeMillis = scheduledTimeMillis,
                        nowMillis = nowMillis
                    )

                    // Trigger custom ~5.2s increasing-intensity alert directly on paired Wear OS watch
                    val scheduledTimeFormatted = Instant.ofEpochMilli(scheduledTimeMillis)
                        .atZone(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))

                    val deliveredToWearApp = app.wearSyncManager.sendDoseAlertToWatch(
                        WearDoseAlertPayload(
                            doseKey = updatedLog.doseKey,
                            medicationId = med.id,
                            scheduleId = scheduleId,
                            medicationName = med.name,
                            dosage = med.dosage,
                            instructions = med.instructions,
                            scheduledTimeMillis = scheduledTimeMillis,
                            scheduledTimeFormatted = scheduledTimeFormatted,
                            reminderCount = updatedLog.reminderCount,
                            repeatIntervalMinutes = med.repeatIntervalMinutes,
                            isTest = false
                        )
                    )

                    // Pop notification on phone (and bridge to non-Wear watches if companion app isn't reachable)
                    notificationManager.showDoseNotification(
                        medicationId = med.id,
                        scheduleId = scheduleId,
                        scheduledTimeMillis = scheduledTimeMillis,
                        medicationName = med.name,
                        dosage = med.dosage,
                        instructions = med.instructions,
                        reminderCount = updatedLog.reminderCount,
                        repeatIntervalMinutes = med.repeatIntervalMinutes,
                        localOnly = deliveredToWearApp,
                        showDetailsOnLockScreen = settings.showMedicationDetailsOnLockScreen
                    )

                    // Schedule the next 10-minute (or custom interval) nag alarm until marked taken
                    if (ScheduleCalculator.shouldContinueReminding(
                            scheduledTimeMillis = scheduledTimeMillis,
                            nowMillis = nowMillis,
                            maxReminderHours = settings.maxReminderHours
                        )
                    ) {
                        scheduler.scheduleRepeatReminder(
                            medicationId = med.id,
                            scheduleId = scheduleId,
                            scheduledTimeMillis = scheduledTimeMillis,
                            delayMinutes = med.repeatIntervalMinutes,
                            nowMillis = nowMillis
                        )
                    }

                    // Push updated DUE status to Wear OS watch app
                    app.wearSyncManager.syncTodayDoses()
                }.onFailure { err ->
                    Log.e(TAG, "Failed handling dose alarm $action", err)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "DoseAlarmReceiver"
        const val ACTION_DOSE_DUE = "com.medremind.app.action.DOSE_DUE"
        const val ACTION_DOSE_REPEAT = "com.medremind.app.action.DOSE_REPEAT"
    }
}
