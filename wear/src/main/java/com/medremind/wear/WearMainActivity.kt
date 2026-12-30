package com.medremind.wear

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.ListHeader
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.Vignette
import androidx.wear.compose.material.VignettePosition
import com.medremind.shared.WearPaths
import com.medremind.shared.model.DoseStatus
import com.medremind.shared.model.WearDoseAlertPayload
import com.medremind.shared.model.WearDoseItem
import kotlinx.coroutines.launch

class WearMainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WearDoseCache.loadFromDisk(applicationContext)
        WearAlertController.ensureNotificationChannel(applicationContext)
        setContent {
            MaterialTheme {
                WearMedRemindScreen()
            }
        }
    }
}

@Composable
private fun WearMedRemindScreen() {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val listState = rememberScalingLazyListState()

    val todayState by WearDoseCache.todayState.collectAsStateWithLifecycle()
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var notifAllowed by remember { mutableStateOf(WearAlertController.hasNotificationPermission(context)) }
    var nightModeActive by remember { mutableStateOf(WearNightModeHelper.isNightOrQuietModeActive(context)) }

    LifecycleResumeEffect(Unit) {
        notifAllowed = WearAlertController.hasNotificationPermission(context)
        nightModeActive = WearNightModeHelper.isNightOrQuietModeActive(context)
        if (!nightModeActive) {
            WearAlertController.flushDeferredAlertIfAwake(context)
        }
        onPauseOrDispose {}
    }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        notifAllowed = granted || WearAlertController.hasNotificationPermission(context)
    }

    LaunchedEffect(Unit) {
        if (!notifAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        WearPhoneBridge.fetchCachedDataItem(context)
        WearPhoneBridge.requestPhoneSync(context)
    }

    val doses = todayState?.doses.orEmpty()
    val dueDoses = doses.filter { it.status == DoseStatus.DUE }
    val upcomingDoses = doses.filter { it.status == DoseStatus.UPCOMING }
    val doneDoses = doses.filter { it.status == DoseStatus.TAKEN || it.status == DoseStatus.SKIPPED }

    fun onTapDose(dose: WearDoseItem) {
        if (dose.status == DoseStatus.TAKEN) return
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        WearAlertController.cancelAlert(context, dose.doseKey)
        WearDoseCache.applyOptimisticStatus(dose.doseKey, DoseStatus.TAKEN)
        scope.launch {
            val sent = WearPhoneBridge.sendDoseAction(context, dose, WearPaths.ACTION_TAKE)
            statusMessage = if (sent) {
                "Marked ${dose.medicationName} taken"
            } else {
                "Phone not connected"
            }
        }
    }

    Scaffold(
        timeText = { TimeText() },
        vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) }
    ) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(top = 28.dp, bottom = 36.dp, start = 10.dp, end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                ListHeader {
                    Text(
                        text = "MedRemind",
                        style = MaterialTheme.typography.title3,
                        color = Color(0xFF4DB6AC),
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (!notifAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                item {
                    Chip(
                        onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        label = { Text("Allow Alerts") },
                        icon = {
                            Icon(
                                imageVector = Icons.Default.NotificationsActive,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        colors = ChipDefaults.chipColors(
                            backgroundColor = Color(0xFFEF6C00),
                            contentColor = Color.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (nightModeActive) {
                item {
                    Text(
                        text = "Night / DND active • alerts paused until wake",
                        style = MaterialTheme.typography.caption3,
                        color = Color(0xFF90CAF9),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            statusMessage?.let { msg ->
                item {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.caption2,
                        color = Color(0xFFFFB74D),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (doses.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "No doses today",
                            style = MaterialTheme.typography.body1,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Add medications on your phone app",
                            style = MaterialTheme.typography.caption2,
                            color = Color.LightGray,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                if (dueDoses.isNotEmpty()) {
                    item {
                        Text(
                            text = "DUE NOW • TAP TO TAKE",
                            style = MaterialTheme.typography.caption3,
                            color = Color(0xFFFFB74D),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    items(dueDoses, key = { it.doseKey }) { dose ->
                        WearDoseChip(dose = dose, onClick = { onTapDose(dose) })
                    }
                }

                if (upcomingDoses.isNotEmpty()) {
                    item {
                        Text(
                            text = "UPCOMING",
                            style = MaterialTheme.typography.caption3,
                            color = Color(0xFF80CBC4),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    items(upcomingDoses, key = { it.doseKey }) { dose ->
                        WearDoseChip(dose = dose, onClick = { onTapDose(dose) })
                    }
                }

                if (doneDoses.isNotEmpty()) {
                    item {
                        Text(
                            text = "COMPLETED",
                            style = MaterialTheme.typography.caption3,
                            color = Color.Gray,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    items(doneDoses, key = { it.doseKey }) { dose ->
                        WearDoseChip(dose = dose, onClick = {})
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(4.dp))
                Chip(
                    onClick = {
                        WearAlertController.handleIncomingDoseAlert(
                            context = context,
                            payload = WearDoseAlertPayload(
                                doseKey = "test_watch_alert",
                                medicationId = 0L,
                                scheduleId = 0L,
                                medicationName = "MedRemind Test",
                                dosage = "5s Escalating Buzz",
                                scheduledTimeMillis = System.currentTimeMillis(),
                                scheduledTimeFormatted = "Now",
                                reminderCount = 1,
                                repeatIntervalMinutes = 10,
                                isTest = true
                            ),
                            bypassNightModeForManualTest = true
                        )
                    },
                    label = { Text("Test 5s Buzz") },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Vibration,
                            contentDescription = "Test vibration",
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    colors = ChipDefaults.secondaryChipColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            item {
                Chip(
                    onClick = {
                        scope.launch {
                            statusMessage = "Syncing..."
                            val ok = WearPhoneBridge.requestPhoneSync(context)
                            WearPhoneBridge.fetchCachedDataItem(context)
                            statusMessage = if (ok) "Synced with phone" else "Phone unreachable"
                        }
                    },
                    label = { Text("Sync Phone") },
                    icon = {
                        Icon(
                            imageVector = Icons.Default.Sync,
                            contentDescription = "Sync",
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    colors = ChipDefaults.secondaryChipColors(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun WearDoseChip(
    dose: WearDoseItem,
    onClick: () -> Unit
) {
    val isDue = dose.status == DoseStatus.DUE
    val isTaken = dose.status == DoseStatus.TAKEN
    val isSkipped = dose.status == DoseStatus.SKIPPED

    val colors = when {
        isDue -> ChipDefaults.chipColors(
            backgroundColor = Color(0xFFEF6C00),
            contentColor = Color.White,
            secondaryContentColor = Color(0xFFFFF3E0)
        )
        isTaken -> ChipDefaults.chipColors(
            backgroundColor = Color(0xFF1B3A36),
            contentColor = Color(0xFF80CBC4),
            secondaryContentColor = Color(0xFFB2DFDB)
        )
        isSkipped -> ChipDefaults.secondaryChipColors()
        else -> ChipDefaults.chipColors(
            backgroundColor = Color(0xFF00695C),
            contentColor = Color.White,
            secondaryContentColor = Color(0xFFE0F2F1)
        )
    }

    Chip(
        onClick = onClick,
        enabled = !isTaken && !isSkipped,
        colors = colors,
        modifier = Modifier.fillMaxWidth(),
        icon = {
            Icon(
                imageVector = when {
                    isDue -> Icons.Default.NotificationsActive
                    isTaken -> Icons.Default.Check
                    else -> Icons.Default.Medication
                },
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
        },
        label = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = dose.medicationName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Bold
                )
                if (dose.dosage.isNotBlank()) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = dose.dosage,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.caption2
                    )
                }
            }
        },
        secondaryLabel = {
            val subtitle = when {
                isDue -> "${dose.scheduledTimeFormatted} • Tap to take"
                isTaken -> "${dose.scheduledTimeFormatted} • Taken"
                isSkipped -> "${dose.scheduledTimeFormatted} • Skipped"
                else -> dose.scheduledTimeFormatted
            }
            Text(
                text = subtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    )
}
