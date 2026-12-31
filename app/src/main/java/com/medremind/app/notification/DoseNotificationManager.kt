package com.medremind.app.notification

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.medremind.app.R
import com.medremind.app.alarm.DoseActionReceiver
import com.medremind.app.ui.MainActivity
import com.medremind.shared.schedule.ScheduleCalculator
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class DoseNotificationManager(private val context: Context) {

    private val notificationManager = NotificationManagerCompat.from(context)

    fun createNotificationChannels() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val soundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val channel = NotificationChannel(
            CHANNEL_ID_REMINDERS,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.notification_channel_desc)
            enableLights(true)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 350, 200, 350, 200, 350)
            setSound(soundUri, audioAttributes)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
            setBypassDnd(true)
        }
        manager.createNotificationChannel(channel)
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            notificationManager.areNotificationsEnabled()
        }
    }

    @SuppressLint("MissingPermission")
    fun showDoseNotification(
        medicationId: Long,
        scheduleId: Long,
        scheduledTimeMillis: Long,
        medicationName: String,
        dosage: String,
        instructions: String,
        reminderCount: Int,
        repeatIntervalMinutes: Int,
        localOnly: Boolean = false,
        showDetailsOnLockScreen: Boolean = false
    ) {
        if (!hasNotificationPermission()) return

        val notificationId = ScheduleCalculator.notificationId(
            medicationId,
            scheduleId,
            scheduledTimeMillis
        )

        // Cancel before re-posting on repeat reminders so Wear OS / Galaxy Watch / Garmin
        // bridges reliably trigger a fresh wrist vibration & pop-up every 10 minutes.
        if (reminderCount > 1) {
            notificationManager.cancel(notificationId)
        }

        val scheduledTimeText = formatTime(scheduledTimeMillis)
        val title = if (dosage.isNotBlank()) {
            "$medicationName ($dosage)"
        } else {
            medicationName
        }

        val subtitle = buildString {
            if (reminderCount <= 1) {
                append("Scheduled for $scheduledTimeText")
            } else {
                append("Reminder #$reminderCount • Due since $scheduledTimeText")
            }
            if (instructions.isNotBlank()) {
                append(" • $instructions")
            }
        }

        val expandedText = buildString {
            append(subtitle)
            append("\nTap \"Mark as Taken\" to stop the $repeatIntervalMinutes-minute reminders.")
        }

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(DoseActionReceiver.EXTRA_MEDICATION_ID, medicationId)
            putExtra(DoseActionReceiver.EXTRA_SCHEDULE_ID, scheduleId)
            putExtra(DoseActionReceiver.EXTRA_SCHEDULED_TIME_MILLIS, scheduledTimeMillis)
        }
        val openAppPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val markTakenAction = buildAction(
            actionName = DoseActionReceiver.ACTION_MARK_TAKEN,
            label = context.getString(R.string.action_mark_taken),
            iconRes = R.drawable.ic_check_24,
            medicationId = medicationId,
            scheduleId = scheduleId,
            scheduledTimeMillis = scheduledTimeMillis,
            requestCodeOffset = 1
        )

        val skipAction = buildAction(
            actionName = DoseActionReceiver.ACTION_SKIP_DOSE,
            label = context.getString(R.string.action_skip),
            iconRes = R.drawable.ic_close_24,
            medicationId = medicationId,
            scheduleId = scheduleId,
            scheduledTimeMillis = scheduledTimeMillis,
            requestCodeOffset = 2
        )

        // Explicit WearableExtender actions ensure Wear OS shows prominent watch buttons immediately
        val wearableExtender = NotificationCompat.WearableExtender()
            .addAction(markTakenAction)
            .addAction(skipAction)

        val nowMillis = System.currentTimeMillis()
        val redactedSubtitle = if (reminderCount <= 1) {
            "Dose due ($scheduledTimeText) — unlock to view medication details"
        } else {
            "Reminder #$reminderCount • Dose due since $scheduledTimeText"
        }
        val publicRedactedNotification = NotificationCompat.Builder(context, CHANNEL_ID_REMINDERS)
            .setSmallIcon(R.drawable.ic_medication_24)
            .setContentTitle("Medication Reminder")
            .setContentText(redactedSubtitle)
            .setWhen(nowMillis)
            .setShowWhen(true)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(openAppPendingIntent)
            .build()

        val visibility = if (showDetailsOnLockScreen) {
            // nosemgrep: medremind-phi-public-lockscreen-notification
            NotificationCompat.VISIBILITY_PUBLIC
        } else {
            NotificationCompat.VISIBILITY_PRIVATE
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID_REMINDERS)
            .setSmallIcon(R.drawable.ic_medication_24)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setStyle(NotificationCompat.BigTextStyle().bigText(expandedText))
            .setWhen(nowMillis)
            .setShowWhen(true)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(visibility)
            .setPublicVersion(publicRedactedNotification)
            .setLocalOnly(localOnly) // Bridges automatically unless Wear OS app is handling native escalating buzz
            .setOnlyAlertOnce(false) // Re-alert with sound & vibration every 10 minutes
            .setAutoCancel(false) // Only dismiss when explicitly marked taken/skipped
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVibrate(longArrayOf(0, 350, 200, 350, 200, 350))
            .setContentIntent(openAppPendingIntent)
            .addAction(markTakenAction)
            .addAction(skipAction)
            .extend(wearableExtender)
            .build()

        notificationManager.notify(notificationId, notification)
    }

    @SuppressLint("MissingPermission")
    fun showTestNotification(localOnly: Boolean = false) {
        if (!hasNotificationPermission()) return

        val now = System.currentTimeMillis()
        val markTakenIntent = Intent(context, DoseActionReceiver::class.java).apply {
            action = DoseActionReceiver.ACTION_DISMISS_TEST
            data = Uri.parse("medremind://test/$TEST_NOTIFICATION_ID")
        }
        val markTakenPendingIntent = PendingIntent.getBroadcast(
            context,
            TEST_NOTIFICATION_ID,
            markTakenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val testAction = NotificationCompat.Action.Builder(
            R.drawable.ic_check_24,
            context.getString(R.string.action_mark_taken),
            markTakenPendingIntent
        )
            .setShowsUserInterface(false)
            .build()

        val wearableExtender = NotificationCompat.WearableExtender()
            .addAction(testAction)

        notificationManager.cancel(TEST_NOTIFICATION_ID)

        val publicTestNotification = NotificationCompat.Builder(context, CHANNEL_ID_REMINDERS)
            .setSmallIcon(R.drawable.ic_medication_24)
            .setContentTitle("MedRemind Test Alert")
            .setContentText("Test reminder alert active.")
            .setWhen(now)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()

        val notification = NotificationCompat.Builder(context, CHANNEL_ID_REMINDERS)
            .setSmallIcon(R.drawable.ic_medication_24)
            .setContentTitle("MedRemind Test Alert")
            .setContentText("Tap \"Mark as Taken\" on your watch or phone to test dismissing.")
            .setWhen(now)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicTestNotification)
            .setLocalOnly(localOnly)
            .setOnlyAlertOnce(false)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVibrate(longArrayOf(0, 350, 200, 350))
            .addAction(testAction)
            .extend(wearableExtender)
            .build()

        notificationManager.notify(TEST_NOTIFICATION_ID, notification)
    }

    fun cancelTestNotification() {
        notificationManager.cancel(TEST_NOTIFICATION_ID)
    }

    fun cancelDoseNotification(
        medicationId: Long,
        scheduleId: Long,
        scheduledTimeMillis: Long
    ) {
        val notificationId = ScheduleCalculator.notificationId(
            medicationId,
            scheduleId,
            scheduledTimeMillis
        )
        notificationManager.cancel(notificationId)
    }

    private fun buildAction(
        actionName: String,
        label: String,
        iconRes: Int,
        medicationId: Long,
        scheduleId: Long,
        scheduledTimeMillis: Long,
        requestCodeOffset: Int
    ): NotificationCompat.Action {
        val baseId = ScheduleCalculator.notificationId(
            medicationId,
            scheduleId,
            scheduledTimeMillis
        )
        val intent = Intent(context, DoseActionReceiver::class.java).apply {
            action = actionName
            data = Uri.parse(
                "medremind://action/$actionName/$medicationId/$scheduleId/$scheduledTimeMillis"
            )
            putExtra(DoseActionReceiver.EXTRA_MEDICATION_ID, medicationId)
            putExtra(DoseActionReceiver.EXTRA_SCHEDULE_ID, scheduleId)
            putExtra(DoseActionReceiver.EXTRA_SCHEDULED_TIME_MILLIS, scheduledTimeMillis)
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

    private fun formatTime(epochMillis: Long): String {
        val formatter = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())
        return Instant.ofEpochMilli(epochMillis)
            .atZone(ZoneId.systemDefault())
            .format(formatter)
    }

    companion object {
        const val CHANNEL_ID_REMINDERS = "medremind_dose_reminders_high"
        const val TEST_NOTIFICATION_ID = 900_001
    }
}
