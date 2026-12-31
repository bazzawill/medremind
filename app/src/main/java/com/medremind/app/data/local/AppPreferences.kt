package com.medremind.app.data.local

import android.content.Context
import android.content.SharedPreferences
import com.medremind.shared.WearPaths
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ReminderSettings(
    val defaultRepeatIntervalMinutes: Int = WearPaths.DEFAULT_REPEAT_INTERVAL_MINUTES,
    val maxReminderHours: Int = WearPaths.DEFAULT_MAX_REMINDER_HOURS,
    val vibrateEnabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val showMedicationDetailsOnLockScreen: Boolean = false
)

data class PbsCatalogMetadata(
    val lastSyncedMillis: Long = 0L,
    val scheduleCode: String = "",
    val itemCount: Int = 0
)

class AppPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<ReminderSettings> = _settings.asStateFlow()

    private val _pbsMetadata = MutableStateFlow(readPbsMetadata())
    val pbsMetadata: StateFlow<PbsCatalogMetadata> = _pbsMetadata.asStateFlow()

    private fun readSettings(): ReminderSettings = ReminderSettings(
        defaultRepeatIntervalMinutes = prefs.getInt(
            KEY_REPEAT_MINUTES,
            WearPaths.DEFAULT_REPEAT_INTERVAL_MINUTES
        ).coerceIn(1, WearPaths.MAX_REPEAT_INTERVAL_MINUTES),
        maxReminderHours = prefs.getInt(
            KEY_MAX_REMINDER_HOURS,
            WearPaths.DEFAULT_MAX_REMINDER_HOURS
        ).coerceIn(1, 48),
        vibrateEnabled = prefs.getBoolean(KEY_VIBRATE, true),
        soundEnabled = prefs.getBoolean(KEY_SOUND, true),
        showMedicationDetailsOnLockScreen = prefs.getBoolean(KEY_SHOW_LOCKSCREEN_DETAILS, false)
    )

    private fun readPbsMetadata(): PbsCatalogMetadata = PbsCatalogMetadata(
        lastSyncedMillis = prefs.getLong(KEY_PBS_LAST_SYNCED, 0L),
        scheduleCode = prefs.getString(KEY_PBS_SCHEDULE_CODE, "") ?: "",
        itemCount = prefs.getInt(KEY_PBS_ITEM_COUNT, 0)
    )

    fun updateSettings(transform: (ReminderSettings) -> ReminderSettings) {
        val updated = transform(_settings.value)
        prefs.edit()
            .putInt(
                KEY_REPEAT_MINUTES,
                updated.defaultRepeatIntervalMinutes.coerceIn(1, WearPaths.MAX_REPEAT_INTERVAL_MINUTES)
            )
            .putInt(KEY_MAX_REMINDER_HOURS, updated.maxReminderHours.coerceIn(1, 48))
            .putBoolean(KEY_VIBRATE, updated.vibrateEnabled)
            .putBoolean(KEY_SOUND, updated.soundEnabled)
            .putBoolean(KEY_SHOW_LOCKSCREEN_DETAILS, updated.showMedicationDetailsOnLockScreen)
            .apply()
        _settings.value = updated
    }

    fun updatePbsMetadata(lastSyncedMillis: Long, scheduleCode: String, itemCount: Int) {
        val updated = PbsCatalogMetadata(
            lastSyncedMillis = lastSyncedMillis,
            scheduleCode = scheduleCode,
            itemCount = itemCount
        )
        prefs.edit()
            .putLong(KEY_PBS_LAST_SYNCED, lastSyncedMillis)
            .putString(KEY_PBS_SCHEDULE_CODE, scheduleCode)
            .putInt(KEY_PBS_ITEM_COUNT, itemCount)
            .apply()
        _pbsMetadata.value = updated
    }

    companion object {
        private const val PREFS_NAME = "medremind_prefs"
        private const val KEY_REPEAT_MINUTES = "default_repeat_minutes"
        private const val KEY_MAX_REMINDER_HOURS = "max_reminder_hours"
        private const val KEY_VIBRATE = "vibrate_enabled"
        private const val KEY_SOUND = "sound_enabled"
        private const val KEY_SHOW_LOCKSCREEN_DETAILS = "show_medication_details_on_lockscreen"
        private const val KEY_PBS_LAST_SYNCED = "pbs_last_synced_millis"
        private const val KEY_PBS_SCHEDULE_CODE = "pbs_schedule_code"
        private const val KEY_PBS_ITEM_COUNT = "pbs_item_count"
    }
}
