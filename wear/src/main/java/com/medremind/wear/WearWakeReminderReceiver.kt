package com.medremind.wear

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Fires when the watch exits Bedtime Mode / Do Not Disturb (or when the user wakes/unlocks the watch).
 * Immediately delivers any medication alert that was deferred silently overnight.
 */
class WearWakeReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val supported = setOf(
            NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED,
            Intent.ACTION_USER_PRESENT,
            Intent.ACTION_BOOT_COMPLETED
        )
        if (action !in supported) return

        val appContext = context.applicationContext
        if (WearNightModeHelper.isNightOrQuietModeActive(appContext)) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                WearDoseCache.loadFromDisk(appContext)
                // Pull latest state from DataClient first in case a dose was marked taken on the phone overnight
                WearPhoneBridge.fetchCachedDataItem(appContext)
                WearAlertController.flushDeferredAlertIfAwake(appContext)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
