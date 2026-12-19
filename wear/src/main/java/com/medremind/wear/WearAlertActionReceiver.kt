package com.medremind.wear

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.medremind.shared.WearPaths
import com.medremind.shared.model.DoseStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles "Mark as Taken" / "Skip" actions tapped directly on the Wear OS native alert notification.
 * Immediately halts vibration, dismisses the watch notification, and notifies the phone.
 */
class WearAlertActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != ACTION_MARK_TAKEN && action != ACTION_SKIP_DOSE) return

        val doseKey = intent.getStringExtra(EXTRA_DOSE_KEY)
        val medicationId = intent.getLongExtra(EXTRA_MEDICATION_ID, -1L)
        val scheduleId = intent.getLongExtra(EXTRA_SCHEDULE_ID, -1L)
        val scheduledTimeMillis = intent.getLongExtra(EXTRA_SCHEDULED_TIME_MILLIS, -1L)
        val isTest = intent.getBooleanExtra(EXTRA_IS_TEST, false)

        WearAlertController.cancelAlert(context.applicationContext, doseKey, isTest)
        if (isTest || medicationId <= 0L || scheduleId <= 0L || scheduledTimeMillis <= 0L) return

        if (doseKey != null) {
            WearDoseCache.applyOptimisticStatus(
                doseKey,
                if (action == ACTION_MARK_TAKEN) DoseStatus.TAKEN else DoseStatus.SKIPPED
            )
        }

        val pendingResult = goAsync()
        val wearAction = if (action == ACTION_MARK_TAKEN) WearPaths.ACTION_TAKE else WearPaths.ACTION_SKIP

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                WearPhoneBridge.sendDoseAction(
                    context = context.applicationContext,
                    medicationId = medicationId,
                    scheduleId = scheduleId,
                    scheduledTimeMillis = scheduledTimeMillis,
                    action = wearAction
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_MARK_TAKEN = "com.medremind.wear.action.MARK_TAKEN"
        const val ACTION_SKIP_DOSE = "com.medremind.wear.action.SKIP_DOSE"

        const val EXTRA_DOSE_KEY = "extra_dose_key"
        const val EXTRA_MEDICATION_ID = "extra_medication_id"
        const val EXTRA_SCHEDULE_ID = "extra_schedule_id"
        const val EXTRA_SCHEDULED_TIME_MILLIS = "extra_scheduled_time_millis"
        const val EXTRA_IS_TEST = "extra_is_test"
    }
}
