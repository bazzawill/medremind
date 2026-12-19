package com.medremind.app.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.medremind.app.data.local.DoseLogEntity
import com.medremind.shared.model.DoseStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(logs: List<DoseLogEntity>) {
    val zoneId = ZoneId.systemDefault()
    val dateFormatter = DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.getDefault())
    val timeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())

    val groupedByDate = logs.groupBy { log ->
        Instant.ofEpochMilli(log.scheduledTimeMillis).atZone(zoneId).toLocalDate()
    }.toSortedMap(compareByDescending { it })

    val takenCount = logs.count { it.parsedStatus() == DoseStatus.TAKEN }
    val skippedCount = logs.count { it.parsedStatus() == DoseStatus.SKIPPED }
    val pendingDueCount = logs.count { it.parsedStatus() == DoseStatus.DUE }
    val completedTotal = takenCount + skippedCount
    val adherencePercent = if (completedTotal > 0) (takenCount * 100) / completedTotal else 0

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "History",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            )
        }
    ) { innerPadding ->
        if (logs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "No dose history yet",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Your taken and skipped doses will appear here automatically.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    AdherenceSummaryCard(
                        takenCount = takenCount,
                        skippedCount = skippedCount,
                        dueCount = pendingDueCount,
                        adherencePercent = adherencePercent
                    )
                }

                groupedByDate.forEach { (date, dayLogs) ->
                    item(key = "header_$date") {
                        Text(
                            text = date.format(dateFormatter),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp, start = 4.dp)
                        )
                    }
                    items(dayLogs, key = { it.doseKey }) { log ->
                        HistoryRowCard(
                            log = log,
                            scheduledText = Instant.ofEpochMilli(log.scheduledTimeMillis)
                                .atZone(zoneId)
                                .format(timeFormatter),
                            takenText = log.takenAtMillis?.let {
                                Instant.ofEpochMilli(it).atZone(zoneId).format(timeFormatter)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AdherenceSummaryCard(
    takenCount: Int,
    skippedCount: Int,
    dueCount: Int,
    adherencePercent: Int
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatColumn(label = "Adherence", value = "$adherencePercent%")
            StatColumn(label = "Taken", value = takenCount.toString())
            StatColumn(label = "Skipped", value = skippedCount.toString())
            StatColumn(label = "Due", value = dueCount.toString())
        }
    }
}

@Composable
private fun StatColumn(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
        )
    }
}

@Composable
private fun HistoryRowCard(
    log: DoseLogEntity,
    scheduledText: String,
    takenText: String?
) {
    val status = log.parsedStatus()
    val (icon, tint, label) = when (status) {
        DoseStatus.TAKEN -> Triple(
            Icons.Default.CheckCircle,
            MaterialTheme.colorScheme.primary,
            if (takenText != null) "Taken $takenText" else "Taken"
        )
        DoseStatus.SKIPPED -> Triple(
            Icons.Default.DoNotDisturbOn,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "Skipped"
        )
        else -> Triple(
            Icons.Default.NotificationsActive,
            MaterialTheme.colorScheme.tertiary,
            "Due (${log.reminderCount} alerts)"
        )
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (log.dosageSnapshot.isNotBlank()) {
                        "${log.medicationNameSnapshot} (${log.dosageSnapshot})"
                    } else {
                        log.medicationNameSnapshot
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Scheduled $scheduledText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                color = tint.copy(alpha = 0.14f),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = tint,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
