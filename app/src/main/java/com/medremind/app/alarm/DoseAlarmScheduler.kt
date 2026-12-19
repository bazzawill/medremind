package com.medremind.app.alarm

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.medremind.app.data.local.DoseLogEntity
import com.medremind.app.data.local.MedicationScheduleEntity
import com.medremind.app.data.local.MedicationWithSchedules
import com.medremind.shared.WearPaths
import com.medremind.shared.schedule.ScheduleCalculator
import java.time.ZoneId

class DoseAlarmScheduler(private val context: Context) {

    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun canScheduleExactAlarms(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun scheduleNextOccurrence(
        schedule: MedicationScheduleEntity,
        afterMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long? {
        if (!schedule.isEnabled) return null
        val nextMillis = ScheduleCalculator.nextOccurrenceAfter(
            rule = schedule.toScheduleRule(),
            afterEpochMillis = afterMillis,
            zoneId = zoneId
        ) ?: return null

        scheduleDueAlarm(
            medicationId = schedule.medicationId,
            scheduleId = schedule.id,
            scheduledTimeMillis = nextMillis
        )
        return nextMillis
    }

    fun scheduleDueAlarm(
        medicationId: Long,
        scheduleId: Long,
        scheduledTimeMillis: Long
    ) {
        val pendingIntent = buildAlarmPendingIntent(
            action = DoseAlarmReceiver.ACTION_DOSE_DUE,
            medicationId = medicationId,
            scheduleId = scheduleId,
            scheduledTimeMillis = scheduledTimeMillis,
            isRepeat = false
        )
        setExactAlarm(scheduledTimeMillis, pendingIntent)
    }

    fun scheduleRepeatReminder(
        medicationId: Long,
        scheduleId: Long,
        scheduledTimeMillis: Long,
        delayMinutes: Int = WearPaths.DEFAULT_REPEAT_INTERVAL_MINUTES,
        nowMillis: Long = System.currentTimeMillis()
    ): Long {
        val triggerAtMillis = ScheduleCalculator.computeNextReminderMillis(
            nowMillis = nowMillis,
            repeatIntervalMinutes = delayMinutes
        )
        val pendingIntent = buildAlarmPendingIntent(
            action = DoseAlarmReceiver.ACTION_DOSE_REPEAT,
            medicationId = medicationId,
            scheduleId = scheduleId,
            scheduledTimeMillis = scheduledTimeMillis,
            isRepeat = true
        )
        setExactAlarm(triggerAtMillis, pendingIntent)
        return triggerAtMillis
    }

    fun cancelDueAlarm(
        medicationId: Long,
        scheduleId: Long,
        scheduledTimeMillis: Long
    ) {
        val pendingIntent = buildAlarmPendingIntent(
            action = DoseAlarmReceiver.ACTION_DOSE_DUE,
            medicationId = medicationId,
            scheduleId = scheduleId,
            scheduledTimeMillis = scheduledTimeMillis,
            isRepeat = false
        )
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    fun cancelRepeatReminder(
        medicationId: Long,
        scheduleId: Long,
        scheduledTimeMillis: Long
    ) {
        val pendingIntent = buildAlarmPendingIntent(
            action = DoseAlarmReceiver.ACTION_DOSE_REPEAT,
            medicationId = medicationId,
            scheduleId = scheduleId,
            scheduledTimeMillis = scheduledTimeMillis,
            isRepeat = true
        )
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    fun cancelAllForMedication(
        schedules: List<MedicationScheduleEntity>,
        activeDueLogs: List<DoseLogEntity>,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ) {
        for (schedule in schedules) {
            val nextMillis = ScheduleCalculator.nextOccurrenceAfter(
                rule = schedule.toScheduleRule(),
                afterEpochMillis = nowMillis - 60_000L,
                zoneId = zoneId
            )
            if (nextMillis != null) {
                cancelDueAlarm(schedule.medicationId, schedule.id, nextMillis)
                cancelRepeatReminder(schedule.medicationId, schedule.id, nextMillis)
            }
        }
        for (log in activeDueLogs) {
            cancelDueAlarm(log.medicationId, log.scheduleId, log.scheduledTimeMillis)
            cancelRepeatReminder(log.medicationId, log.scheduleId, log.scheduledTimeMillis)
        }
    }

    fun rescheduleAll(
        medicationsWithSchedules: List<MedicationWithSchedules>,
        activeDueLogs: List<DoseLogEntity>,
        maxReminderHours: Int,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ) {
        val medMap = medicationsWithSchedules.associateBy { it.medication.id }

        // 1. Schedule next upcoming occurrence for every active medication's schedules
        for (item in medicationsWithSchedules) {
            if (!item.medication.isActive) continue
            for (schedule in item.schedules) {
                if (schedule.isEnabled) {
                    scheduleNextOccurrence(schedule, nowMillis, zoneId)
                }
            }
        }

        // 2. Resume 10-minute repeat reminders for any currently un-taken DUE doses
        for (dueLog in activeDueLogs) {
            val med = medMap[dueLog.medicationId]?.medication ?: continue
            if (!med.isActive) continue
            if (ScheduleCalculator.shouldContinueReminding(
                    scheduledTimeMillis = dueLog.scheduledTimeMillis,
                    nowMillis = nowMillis,
                    maxReminderHours = maxReminderHours
                )
            ) {
                scheduleRepeatReminder(
                    medicationId = dueLog.medicationId,
                    scheduleId = dueLog.scheduleId,
                    scheduledTimeMillis = dueLog.scheduledTimeMillis,
                    delayMinutes = med.repeatIntervalMinutes,
                    nowMillis = nowMillis
                )
            }
        }
    }

    @SuppressLint("ScheduleExactAlarm")
    private fun setExactAlarm(triggerAtMillis: Long, pendingIntent: PendingIntent) {
        if (canScheduleExactAlarms()) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        } else {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pendingIntent
            )
        }
    }

    private fun buildAlarmPendingIntent(
        action: String,
        medicationId: Long,
        scheduleId: Long,
        scheduledTimeMillis: Long,
        isRepeat: Boolean
    ): PendingIntent {
        val requestCode = ScheduleCalculator.alarmRequestCode(
            medicationId = medicationId,
            scheduleId = scheduleId,
            scheduledTimeMillis = scheduledTimeMillis,
            isRepeat = isRepeat
        )
        val kind = if (isRepeat) "repeat" else "due"
        val intent = Intent(context, DoseAlarmReceiver::class.java).apply {
            this.action = action
            data = Uri.parse("medremind://alarm/$kind/$medicationId/$scheduleId/$scheduledTimeMillis")
            putExtra(EXTRA_MEDICATION_ID, medicationId)
            putExtra(EXTRA_SCHEDULE_ID, scheduleId)
            putExtra(EXTRA_SCHEDULED_TIME_MILLIS, scheduledTimeMillis)
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val EXTRA_MEDICATION_ID = "extra_medication_id"
        const val EXTRA_SCHEDULE_ID = "extra_schedule_id"
        const val EXTRA_SCHEDULED_TIME_MILLIS = "extra_scheduled_time_millis"
    }
}
