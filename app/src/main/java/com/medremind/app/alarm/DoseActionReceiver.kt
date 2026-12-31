package com.medremind.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.medremind.app.MedRemindApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles notification action taps ("Mark as Taken" / "Skip") originating from
 * EITHER the phone notification shade OR a paired smartwatch (Wear OS, Galaxy Watch, Garmin, Fitbit).
 */
class DoseActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val app = context.applicationContext as? MedRemindApplication ?: return

        if (action == ACTION_DISMISS_TEST) {
            app.notificationManager.cancelTestNotification()
            val pendingResult = goAsync()
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    runCatching {
                        app.wearSyncManager.cancelWatchAlert("test_watch_alert", isTest = true)
                    }
                } finally {
                    pendingResult.finish()
                }
            }
            return
        }

        if (action != ACTION_MARK_TAKEN && action != ACTION_SKIP_DOSE) return

        val medicationId = intent.getLongExtra(EXTRA_MEDICATION_ID, -1L)
        val scheduleId = intent.getLongExtra(EXTRA_SCHEDULE_ID, -1L)
        val scheduledTimeMillis = intent.getLongExtra(EXTRA_SCHEDULED_TIME_MILLIS, -1L)
        if (medicationId <= 0L || scheduleId <= 0L || scheduledTimeMillis <= 0L) return

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                runCatching {
                    when (action) {
                        ACTION_MARK_TAKEN -> app.repository.markDoseTaken(
                            medicationId = medicationId,
                            scheduleId = scheduleId,
                            scheduledTimeMillis = scheduledTimeMillis
                        )
                        ACTION_SKIP_DOSE -> app.repository.markDoseSkipped(
                            medicationId = medicationId,
                            scheduleId = scheduleId,
                            scheduledTimeMillis = scheduledTimeMillis
                        )
                    }
                }.onFailure { err ->
                    Log.e(TAG, "Failed handling dose notification action $action", err)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "DoseActionReceiver"

        const val ACTION_MARK_TAKEN = "com.medremind.app.action.MARK_TAKEN"
        const val ACTION_SKIP_DOSE = "com.medremind.app.action.SKIP_DOSE"
        const val ACTION_DISMISS_TEST = "com.medremind.app.action.DISMISS_TEST"

        const val EXTRA_MEDICATION_ID = "extra_medication_id"
        const val EXTRA_SCHEDULE_ID = "extra_schedule_id"
        const val EXTRA_SCHEDULED_TIME_MILLIS = "extra_scheduled_time_millis"
    }
}
