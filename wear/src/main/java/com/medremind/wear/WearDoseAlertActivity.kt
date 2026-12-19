package com.medremind.wear

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.medremind.shared.WearPaths
import com.medremind.shared.model.DoseStatus
import com.medremind.shared.model.WearDoseAlertPayload
import kotlinx.coroutines.launch

/**
 * Full-screen Wear OS alert shown when a dose is due (or every 10 minutes until taken).
 * Wakes the watch screen and presents an unmistakable "Mark as Taken" button that immediately
 * stops the escalating vibration and notifies the phone.
 */
class WearDoseAlertActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            MaterialTheme {
                val activeAlert by WearAlertController.activeAlert.collectAsStateWithLifecycle()

                LaunchedEffect(activeAlert) {
                    if (activeAlert == null) {
                        finish()
                    }
                }

                activeAlert?.let { alert ->
                    WearDoseAlertScreen(
                        alert = alert,
                        onFinished = { finish() }
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (isFinishing) {
            WearAlertController.stopVibration(applicationContext)
        }
    }
}

@Composable
private fun WearDoseAlertScreen(
    alert: WearDoseAlertPayload,
    onFinished: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF101716))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.NotificationsActive,
                contentDescription = null,
                tint = Color(0xFFFFB74D),
                modifier = Modifier.size(26.dp)
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = alert.medicationName,
                style = MaterialTheme.typography.title3,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (alert.dosage.isNotBlank()) {
                Text(
                    text = alert.dosage,
                    style = MaterialTheme.typography.caption1,
                    color = Color(0xFF80CBC4),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val metaLine = when {
                alert.isTest -> "Test 5s escalating alert"
                alert.reminderCount > 1 -> "Reminder #${alert.reminderCount} • ${alert.scheduledTimeFormatted}"
                else -> "Due ${alert.scheduledTimeFormatted}"
            }
            Text(
                text = metaLine,
                style = MaterialTheme.typography.caption3,
                color = Color(0xFFFFB74D),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(10.dp))

            Chip(
                onClick = {
                    // Stop vibration immediately on tap!
                    WearAlertController.cancelAlert(
                        context = context,
                        doseKey = alert.doseKey,
                        isTest = alert.isTest
                    )
                    if (!alert.isTest) {
                        WearDoseCache.applyOptimisticStatus(alert.doseKey, DoseStatus.TAKEN)
                        scope.launch {
                            WearPhoneBridge.sendDoseAction(
                                context = context,
                                medicationId = alert.medicationId,
                                scheduleId = alert.scheduleId,
                                scheduledTimeMillis = alert.scheduledTimeMillis,
                                action = WearPaths.ACTION_TAKE
                            )
                        }
                    }
                    onFinished()
                },
                label = {
                    Text(
                        text = "Mark as Taken",
                        fontWeight = FontWeight.Bold
                    )
                },
                icon = {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Mark as Taken",
                        modifier = Modifier.size(20.dp)
                    )
                },
                colors = ChipDefaults.chipColors(
                    backgroundColor = Color(0xFF00897B),
                    contentColor = Color.White
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(6.dp))

            Button(
                onClick = {
                    // Stop current buzz and dismiss screen; phone's 10-min reminder stays armed
                    // unless it's a test alert.
                    if (alert.isTest) {
                        WearAlertController.cancelAlert(context, alert.doseKey, isTest = true)
                    } else {
                        WearAlertController.dismissScreenOnly(context)
                    }
                    onFinished()
                },
                colors = ButtonDefaults.secondaryButtonColors(),
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .height(34.dp)
            ) {
                Text(
                    text = if (alert.isTest) "Close" else "Remind in ${alert.repeatIntervalMinutes}m",
                    style = MaterialTheme.typography.caption2
                )
            }
        }
    }
}
