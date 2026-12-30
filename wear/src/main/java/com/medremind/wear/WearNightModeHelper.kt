package com.medremind.wear

import android.app.NotificationManager
import android.content.Context
import android.provider.Settings

/**
 * Detects whether the Wear OS watch is currently in Night Mode, Bedtime Mode,
 * Do Not Disturb (DND), or Theater Mode so alerts are deferred silently until the user wakes.
 */
object WearNightModeHelper {

    fun isNightOrQuietModeActive(context: Context): Boolean {
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val interruptionFilter = notificationManager?.currentInterruptionFilter
            ?: NotificationManager.INTERRUPTION_FILTER_ALL

        val cr = context.contentResolver
        val bedtimeMode = readGlobalInt(cr, "bedtime_mode", 0)
        val clockworkBedtime = readGlobalInt(cr, "clockwork_bedtime_mode", 0)
        val theaterMode = readGlobalInt(cr, "theater_mode_on", 0)
        val zenMode = readGlobalInt(cr, "zen_mode", 0)

        return evaluateQuietMode(
            interruptionFilter = interruptionFilter,
            bedtimeMode = bedtimeMode,
            clockworkBedtime = clockworkBedtime,
            theaterMode = theaterMode,
            zenMode = zenMode
        )
    }

    internal fun evaluateQuietMode(
        interruptionFilter: Int,
        bedtimeMode: Int,
        clockworkBedtime: Int,
        theaterMode: Int,
        zenMode: Int
    ): Boolean {
        val dndActive = interruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL &&
            interruptionFilter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        return dndActive ||
            bedtimeMode != 0 ||
            clockworkBedtime != 0 ||
            theaterMode != 0 ||
            zenMode != 0
    }

    private fun readGlobalInt(
        contentResolver: android.content.ContentResolver,
        key: String,
        defaultValue: Int
    ): Int = runCatching {
        Settings.Global.getInt(contentResolver, key, defaultValue)
    }.getOrDefault(defaultValue)
}
