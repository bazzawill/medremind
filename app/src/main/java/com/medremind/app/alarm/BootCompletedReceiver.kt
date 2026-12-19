package com.medremind.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.medremind.app.MedRemindApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Restores all scheduled medication alarms and active 10-minute repeat reminders
 * after device reboot, time/timezone changes, or app updates.
 */
class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val supported = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED
        )
        if (action !in supported) return

        val pendingResult = goAsync()
        val app = context.applicationContext as MedRemindApplication

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                app.repository.rescheduleAllActiveAlarms()
                app.wearSyncManager.syncTodayDoses()
            } finally {
                pendingResult.finish()
            }
        }
    }
}
