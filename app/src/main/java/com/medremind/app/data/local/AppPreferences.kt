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
    val soundEnabled: Boolean = true
)

class AppPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<ReminderSettings> = _settings.asStateFlow()

    private fun readSettings(): ReminderSettings = ReminderSettings(
        defaultRepeatIntervalMinutes = prefs.getInt(
            KEY_REPEAT_MINUTES,
            WearPaths.DEFAULT_REPEAT_INTERVAL_MINUTES
        ).coerceAtLeast(1),
        maxReminderHours = prefs.getInt(
            KEY_MAX_REMINDER_HOURS,
            WearPaths.DEFAULT_MAX_REMINDER_HOURS
        ).coerceAtLeast(1),
        vibrateEnabled = prefs.getBoolean(KEY_VIBRATE, true),
        soundEnabled = prefs.getBoolean(KEY_SOUND, true)
    )

    fun updateSettings(transform: (ReminderSettings) -> ReminderSettings) {
        val updated = transform(_settings.value)
        prefs.edit()
            .putInt(KEY_REPEAT_MINUTES, updated.defaultRepeatIntervalMinutes.coerceAtLeast(1))
            .putInt(KEY_MAX_REMINDER_HOURS, updated.maxReminderHours.coerceAtLeast(1))
            .putBoolean(KEY_VIBRATE, updated.vibrateEnabled)
            .putBoolean(KEY_SOUND, updated.soundEnabled)
            .apply()
        _settings.value = updated
    }

    companion object {
        private const val PREFS_NAME = "medremind_prefs"
        private const val KEY_REPEAT_MINUTES = "default_repeat_minutes"
        private const val KEY_MAX_REMINDER_HOURS = "max_reminder_hours"
        private const val KEY_VIBRATE = "vibrate_enabled"
        private const val KEY_SOUND = "sound_enabled"
    }
}
