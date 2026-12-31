package com.medremind.wear

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.medremind.shared.model.DoseStatus
import com.medremind.shared.model.WearDoseAlertPayload
import com.medremind.shared.schedule.ScheduleCalculator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class WearAlertOutcome {
    ALERTED,
    DEFERRED_NIGHT_MODE
}

/**
 * Drives unmistakable ~5.2-second escalating vibration alerts and full-screen Wear OS
 * notifications when awake, while strictly respecting Night Mode / Bedtime Mode / DND /
 * Theater Mode by deferring alerts silently until the user wakes up.
 */
object WearAlertController {

    private const val LEGACY_CHANNEL_ID = "medremind_wear_alerts_v1"
    const val CHANNEL_ID_WEAR_ALERTS = "medremind_wear_alerts_v2"
    const val TEST_NOTIFICATION_ID = 950_001

    // 8 pulses totaling 5,200 ms (~5.2 seconds), smoothly ramping from gentle tap (70) to max (255)
    internal val ESCALATING_TIMINGS = longArrayOf(
        0L,
        260L, 140L,
        320L, 140L,
        380L, 140L,
        440L, 140L,
        520L, 140L,
        600L, 140L,
        720L, 140L,
        980L
    )

    internal val ESCALATING_AMPLITUDES = intArrayOf(
        0,
        70, 0,
        105, 0,
        140, 0,
        175, 0,
        210, 0,
        235, 0,
        255, 0,
        255
    )

    private const val WAKE_LOCK_DURATION_MS = 6_500L

    private val _activeAlert = MutableStateFlow<WearDoseAlertPayload?>(null)
    val activeAlert: StateFlow<WearDoseAlertPayload?> = _activeAlert.asStateFlow()

    @Volatile
    private var wakeLock: PowerManager.WakeLock? = null

    fun ensureNotificationChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // Remove v1 channel that had bypassDnd=true so DND/Bedtime Mode is strictly respected on upgrades
        manager.deleteNotificationChannel(LEGACY_CHANNEL_ID)

        val channel = NotificationChannel(
            CHANNEL_ID_WEAR_ALERTS,
            "Medication Watch Alerts",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Medication alerts with escalating vibration (paused during Bedtime/Night Mode)."
            // Disable channel vibration so the system's weak stock buzz does not interrupt
            // our custom ~5.2-second escalating Vibrator waveform.
            enableVibration(false)
            setVibrationPattern(null)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
            setBypassDnd(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
    }

    /**
     * Entry point for incoming dose alerts from the phone (or manual test).
     * If Night / Bedtime / DND / Theater Mode is active, silently defers the alert
     * until the user wakes up (unless [bypassNightModeForManualTest] is true).
     */
    fun handleIncomingDoseAlert(
        context: Context,
        payload: WearDoseAlertPayload,
        bypassNightModeForManualTest: Boolean = false
    ): WearAlertOutcome {
        if (!bypassNightModeForManualTest && WearNightModeHelper.isNightOrQuietModeActive(context)) {
            if (!payload.isTest) {
                WearPendingAlertStore.saveDeferredAlert(context, payload)
            }
            return WearAlertOutcome.DEFERRED_NIGHT_MODE
        }

        if (!payload.isTest) {
            WearPendingAlertStore.removeDeferredAlert(context, payload.doseKey)
        }
        triggerDoseAlert(
            context = context,
            payload = payload,
            launchActivityDirectly = bypassNightModeForManualTest,
            allowVibrationInNightMode = bypassNightModeForManualTest
        )
        return WearAlertOutcome.ALERTED
    }

    /**
     * Called when Night / Bedtime / DND turns off (or when the user wakes/opens the watch app).
     * Delivers any overnight deferred medication alert that has not yet been taken or skipped.
     */
    fun flushDeferredAlertIfAwake(context: Context): Boolean {
        if (WearNightModeHelper.isNightOrQuietModeActive(context)) return false

        val pending = WearPendingAlertStore.getPendingAlerts(context)
        if (pending.isEmpty()) return false

        val cachedStatuses = WearDoseCache.todayState.value?.doses
            ?.associate { it.doseKey to it.status }
            .orEmpty()

        var nextToDeliver: WearDoseAlertPayload? = null
        for (item in pending) {
            val status = cachedStatuses[item.doseKey]
            if (status == DoseStatus.TAKEN || status == DoseStatus.SKIPPED) {
                WearPendingAlertStore.removeDeferredAlert(context, item.doseKey)
            } else if (nextToDeliver == null) {
                nextToDeliver = item
            }
        }

        val alert = nextToDeliver ?: return false
        WearPendingAlertStore.removeDeferredAlert(context, alert.doseKey)
        triggerDoseAlert(
            context = context,
            payload = alert,
            launchActivityDirectly = false,
            allowVibrationInNightMode = false
        )
        return true
    }

    @SuppressLint("MissingPermission")
    fun triggerDoseAlert(
        context: Context,
        payload: WearDoseAlertPayload,
        launchActivityDirectly: Boolean = false,
        allowVibrationInNightMode: Boolean = false
    ) {
        ensureNotificationChannel(context)
        _activeAlert.value = payload

        val notificationId = notificationIdFor(payload)
        val fullScreenIntent = Intent(context, WearDoseAlertActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_DOSE_KEY, payload.doseKey)
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (hasNotificationPermission(context)) {
            val manager = NotificationManagerCompat.from(context)
            manager.cancel(notificationId)

            val title = if (payload.dosage.isNotBlank()) {
                "${payload.medicationName} (${payload.dosage})"
            } else {
                payload.medicationName
            }
            val subtitle = if (payload.isTest) {
                "Test alert — tap Mark as Taken to stop vibration"
            } else if (payload.reminderCount > 1) {
                "Reminder #${payload.reminderCount} • Due ${payload.scheduledTimeFormatted}"
            } else {
                "Due ${payload.scheduledTimeFormatted}"
            }

            val takeAction = buildAction(
                context = context,
                actionName = WearAlertActionReceiver.ACTION_MARK_TAKEN,
                label = "Mark as Taken",
                iconRes = R.drawable.ic_check_24,
                payload = payload,
                requestCodeOffset = 1
            )
            val skipAction = buildAction(
                context = context,
                actionName = WearAlertActionReceiver.ACTION_SKIP_DOSE,
                label = if (payload.isTest) "Dismiss" else "Skip",
                iconRes = R.drawable.ic_close_24,
                payload = payload,
                requestCodeOffset = 2
            )

            val nowMillis = System.currentTimeMillis()
            val publicRedactedNotification = NotificationCompat.Builder(context, CHANNEL_ID_WEAR_ALERTS)
                .setSmallIcon(R.drawable.ic_medication_24)
                .setContentTitle("Medication Reminder")
                .setContentText(subtitle)
                .setWhen(nowMillis)
                .setShowWhen(true)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setSilent(true)
                .setContentIntent(fullScreenPendingIntent)
                .build()

            val notification = NotificationCompat.Builder(context, CHANNEL_ID_WEAR_ALERTS)
                .setSmallIcon(R.drawable.ic_medication_24)
                .setContentTitle(title)
                .setContentText(subtitle)
                .setWhen(nowMillis)
                .setShowWhen(true)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(publicRedactedNotification)
                .setOngoing(!payload.isTest)
                .setAutoCancel(false)
                .setSilent(true) // Custom vibration is driven directly below
                .setContentIntent(fullScreenPendingIntent)
                .setFullScreenIntent(fullScreenPendingIntent, true)
                .addAction(takeAction)
                .addAction(skipAction)
                .build()

            manager.notify(notificationId, notification)
        }

        if (launchActivityDirectly) {
            runCatching { context.startActivity(fullScreenIntent) }
        }

        // Trigger the ~5.2-second escalating vibration AFTER posting the notification
        // so nothing interrupts the custom motor waveform.
        startEscalatingVibration(context, allowInNightMode = allowVibrationInNightMode)
    }

    fun startEscalatingVibration(
        context: Context,
        allowInNightMode: Boolean = false
    ) {
        if (!allowInNightMode && WearNightModeHelper.isNightOrQuietModeActive(context)) {
            return
        }

        acquireShortWakeLock(context)
        val vibrator = getVibrator(context) ?: return
        vibrator.cancel()

        val effect = if (vibrator.hasAmplitudeControl()) {
            VibrationEffect.createWaveform(ESCALATING_TIMINGS, ESCALATING_AMPLITUDES, -1)
        } else {
            VibrationEffect.createWaveform(ESCALATING_TIMINGS, -1)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val attrs = VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_ALARM)
                .build()
            vibrator.vibrate(effect, attrs)
        } else {
            @Suppress("DEPRECATION")
            val audioAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, audioAttrs)
        }
    }

    fun stopVibration(context: Context) {
        getVibrator(context)?.cancel()
        releaseWakeLock()
    }

    fun cancelAlert(
        context: Context,
        doseKey: String? = null,
        isTest: Boolean = false
    ) {
        stopVibration(context)

        if (doseKey != null) {
            WearPendingAlertStore.removeDeferredAlert(context, doseKey)
        } else if (!isTest) {
            WearPendingAlertStore.clearAll(context)
        }

        val current = _activeAlert.value
        val manager = NotificationManagerCompat.from(context)

        if (isTest || current?.isTest == true) {
            manager.cancel(TEST_NOTIFICATION_ID)
        }

        if (current != null && (doseKey == null || current.doseKey == doseKey || isTest)) {
            manager.cancel(notificationIdFor(current))
            _activeAlert.value = null
        } else if (doseKey != null) {
            val parsedId = notificationIdFromDoseKey(doseKey)
            if (parsedId != null) {
                manager.cancel(parsedId)
            }
        }
    }

    fun dismissScreenOnly(context: Context) {
        stopVibration(context)
        _activeAlert.value = null
    }

    private fun buildAction(
        context: Context,
        actionName: String,
        label: String,
        iconRes: Int,
        payload: WearDoseAlertPayload,
        requestCodeOffset: Int
    ): NotificationCompat.Action {
        val baseId = notificationIdFor(payload)
        val intent = Intent(context, WearAlertActionReceiver::class.java).apply {
            action = actionName
            data = Uri.parse("medremind://wear-action/$actionName/${payload.doseKey}")
            putExtra(WearAlertActionReceiver.EXTRA_DOSE_KEY, payload.doseKey)
            putExtra(WearAlertActionReceiver.EXTRA_MEDICATION_ID, payload.medicationId)
            putExtra(WearAlertActionReceiver.EXTRA_SCHEDULE_ID, payload.scheduleId)
            putExtra(WearAlertActionReceiver.EXTRA_SCHEDULED_TIME_MILLIS, payload.scheduledTimeMillis)
            putExtra(WearAlertActionReceiver.EXTRA_IS_TEST, payload.isTest)
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            baseId * 10 + requestCodeOffset,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Action.Builder(iconRes, label, pendingIntent)
            .setShowsUserInterface(false)
            .build()
    }

    private fun notificationIdFor(payload: WearDoseAlertPayload): Int {
        if (payload.isTest) return TEST_NOTIFICATION_ID
        return ScheduleCalculator.notificationId(
            payload.medicationId,
            payload.scheduleId,
            payload.scheduledTimeMillis
        )
    }

    private fun notificationIdFromDoseKey(doseKey: String): Int? {
        val parts = doseKey.split("_")
        if (parts.size != 3) return null
        val medId = parts[0].toLongOrNull() ?: return null
        val schedId = parts[1].toLongOrNull() ?: return null
        val time = parts[2].toLongOrNull() ?: return null
        return ScheduleCalculator.notificationId(medId, schedId, time)
    }

    private fun getVibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireShortWakeLock(context: Context) {
        releaseWakeLock()
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        val lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MedRemind:WearAlertVibe")
        lock.setReferenceCounted(false)
        lock.acquire(WAKE_LOCK_DURATION_MS)
        wakeLock = lock
    }

    private fun releaseWakeLock() {
        runCatching {
            wakeLock?.let { if (it.isHeld) it.release() }
        }
        wakeLock = null
    }

    const val EXTRA_DOSE_KEY = "extra_wear_dose_key"
}
