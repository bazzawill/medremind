package com.medremind.app.ui.medications

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.medremind.app.data.local.MedicationWithSchedules
import com.medremind.app.data.pbs.PbsMedicationSuggestion
import com.medremind.app.data.repository.ScheduleDraft
import com.medremind.app.ui.theme.MedicationColorPalette
import com.medremind.shared.WearPaths
import com.medremind.shared.model.ScheduleType
import com.medremind.shared.schedule.DayOfWeekMask
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditMedicationScreen(
    medicationId: Long?,
    defaultRepeatMinutes: Int,
    pbsCatalogCount: Int,
    loadMedication: suspend (Long) -> MedicationWithSchedules?,
    searchPbsMedications: suspend (String) -> List<PbsMedicationSuggestion>,
    getPbsStrengths: suspend (drugName: String, brandName: String?) -> List<String>,
    onSave: (
        existingId: Long?,
        name: String,
        dosage: String,
        instructions: String,
        colorHex: Long,
        repeatIntervalMinutes: Int,
        isActive: Boolean,
        schedules: List<ScheduleDraft>
    ) -> Unit,
    onBack: () -> Unit
) {
    val isEditing = medicationId != null && medicationId > 0L
    val scope = rememberCoroutineScope()

    var name by remember { mutableStateOf("") }
    var dosage by remember { mutableStateOf("") }
    var instructions by remember { mutableStateOf("") }
    var colorHex by remember { mutableLongStateOf(MedicationColorPalette.first()) }
    var isActive by remember { mutableStateOf(true) }
    var repeatMinutes by remember { mutableIntStateOf(defaultRepeatMinutes) }

    var scheduleType by remember { mutableStateOf(ScheduleType.DAILY) }
    var daysOfWeekMask by remember { mutableIntStateOf(DayOfWeekMask.ALL_DAYS) }
    var intervalDaysText by remember { mutableStateOf("2") }
    var startEpochDay by remember { mutableLongStateOf(LocalDate.now().toEpochDay()) }

    val doseTimes = remember { mutableStateListOf(LocalTime.of(8, 0)) }
    var showTimePicker by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    // PBS Autocomplete & Strength suggestion state
    var pbsSuggestions by remember { mutableStateOf<List<PbsMedicationSuggestion>>(emptyList()) }
    var suppressSuggestions by remember { mutableStateOf(isEditing) }
    var suggestedStrengths by remember { mutableStateOf<List<String>>(emptyList()) }
    var suggestedRoute by remember { mutableStateOf("") }

    LaunchedEffect(medicationId) {
        if (medicationId != null && medicationId > 0L) {
            val loaded = loadMedication(medicationId)
            if (loaded != null) {
                suppressSuggestions = true
                name = loaded.medication.name
                dosage = loaded.medication.dosage
                instructions = loaded.medication.instructions
                colorHex = loaded.medication.colorHex
                isActive = loaded.medication.isActive
                repeatMinutes = loaded.medication.repeatIntervalMinutes

                val firstSchedule = loaded.schedules.firstOrNull()
                if (firstSchedule != null) {
                    scheduleType = runCatching {
                        ScheduleType.valueOf(firstSchedule.scheduleType)
                    }.getOrDefault(ScheduleType.DAILY)
                    daysOfWeekMask = firstSchedule.daysOfWeekMask
                    intervalDaysText = firstSchedule.intervalDays.coerceAtLeast(1).toString()
                    startEpochDay = firstSchedule.startEpochDay
                }
                doseTimes.clear()
                loaded.schedules
                    .map { LocalTime.of(it.hour, it.minute) }
                    .distinct()
                    .sorted()
                    .forEach { doseTimes.add(it) }
                if (doseTimes.isEmpty()) {
                    doseTimes.add(LocalTime.of(8, 0))
                }
            }
        }
    }

    LaunchedEffect(name, suppressSuggestions, pbsCatalogCount) {
        if (suppressSuggestions || name.trim().length < 2) {
            pbsSuggestions = emptyList()
            return@LaunchedEffect
        }
        delay(150L)
        pbsSuggestions = searchPbsMedications(name)
    }

    if (showTimePicker) {
        val timePickerState = rememberTimePickerState(
            initialHour = 8,
            initialMinute = 0,
            is24Hour = false
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Add Dose Time") },
            text = { TimePicker(state = timePickerState) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val picked = LocalTime.of(timePickerState.hour, timePickerState.minute)
                        if (picked !in doseTimes) {
                            doseTimes.add(picked)
                            doseTimes.sort()
                        }
                        showTimePicker = false
                    }
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isEditing) "Edit Medication" else "Add Medication") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it.take(WearPaths.MAX_MEDICATION_NAME_LENGTH)
                        suppressSuggestions = false
                        validationError = null
                        if (it.isBlank()) {
                            suggestedStrengths = emptyList()
                            suggestedRoute = ""
                        }
                    },
                    label = { Text("Medication Name *") },
                    placeholder = {
                        Text(
                            if (pbsCatalogCount > 0) {
                                "Search PBS meds (e.g., Metformin, Diabex) or type custom"
                            } else {
                                "e.g., Metformin, Vitamin D3"
                            }
                        )
                    },
                    trailingIcon = if (pbsCatalogCount > 0) {
                        {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "PBS search",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        null
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (pbsSuggestions.isNotEmpty()) {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "PBS Australia Suggestions",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                IconButton(
                                    onClick = {
                                        suppressSuggestions = true
                                        pbsSuggestions = emptyList()
                                    },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Dismiss suggestions",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            HorizontalDivider()
                            pbsSuggestions.take(6).forEachIndexed { index, suggestion ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            suppressSuggestions = true
                                            pbsSuggestions = emptyList()
                                            name = suggestion.autofillName.take(WearPaths.MAX_MEDICATION_NAME_LENGTH)
                                            suggestedRoute = suggestion.route
                                            validationError = null
                                            scope.launch {
                                                val forms = getPbsStrengths(
                                                    suggestion.drugName,
                                                    suggestion.brandName
                                                )
                                                suggestedStrengths = forms
                                                if (forms.size == 1 && dosage.isBlank()) {
                                                    dosage = forms.first().take(WearPaths.MAX_DOSAGE_LENGTH)
                                                }
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Medication,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = suggestion.displayTitle,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (suggestion.subtitle.isNotBlank()) {
                                            Text(
                                                text = suggestion.subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                                if (index < minOf(pbsSuggestions.size, 6) - 1) {
                                    HorizontalDivider(
                                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = dosage,
                    onValueChange = { dosage = it.take(WearPaths.MAX_DOSAGE_LENGTH) },
                    label = { Text("Dosage / Strength") },
                    placeholder = { Text("e.g., Tablet 500 mg, 1 tablet") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (suggestedStrengths.isNotEmpty()) {
                    val headerText = if (suggestedRoute.isNotBlank()) {
                        "Suggested PBS strengths ($suggestedRoute) — tap to fill:"
                    } else {
                        "Suggested PBS strengths — tap to fill:"
                    }
                    Text(
                        text = headerText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        suggestedStrengths.take(12).forEach { form ->
                            FilterChip(
                                selected = dosage.equals(form, ignoreCase = true),
                                onClick = { dosage = form.take(WearPaths.MAX_DOSAGE_LENGTH) },
                                label = {
                                    Text(
                                        text = form,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = instructions,
                onValueChange = { instructions = it.take(WearPaths.MAX_INSTRUCTIONS_LENGTH) },
                label = { Text("Instructions (optional)") },
                placeholder = { Text("e.g., Take with food and water") },
                maxLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            // Color selector
            Column {
                Text(
                    text = "Color Tag",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MedicationColorPalette.forEach { hex ->
                        val selected = colorHex == hex
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .then(
                                    if (selected) {
                                        Modifier.border(
                                            width = 3.dp,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            shape = CircleShape
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .clickable { colorHex = hex },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Schedule frequency
            Column {
                Text(
                    text = "Schedule Frequency",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))
                val options = listOf(
                    ScheduleType.DAILY to "Daily",
                    ScheduleType.WEEKLY to "Days of Week",
                    ScheduleType.INTERVAL_DAYS to "Every N Days"
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    options.forEachIndexed { index, (type, label) ->
                        SegmentedButton(
                            selected = scheduleType == type,
                            onClick = { scheduleType = type },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = options.size
                            )
                        ) {
                            Text(label, maxLines = 1)
                        }
                    }
                }

                if (scheduleType == ScheduleType.WEEKLY) {
                    Spacer(modifier = Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        DayOfWeek.entries.forEach { day ->
                            val selected = DayOfWeekMask.contains(daysOfWeekMask, day)
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    daysOfWeekMask = DayOfWeekMask.toggle(daysOfWeekMask, day)
                                    validationError = null
                                },
                                label = { Text(DayOfWeekMask.shortLabel(day)) }
                            )
                        }
                    }
                }

                if (scheduleType == ScheduleType.INTERVAL_DAYS) {
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = intervalDaysText,
                        onValueChange = { input ->
                            intervalDaysText = input.filter { it.isDigit() }.take(3)
                        },
                        label = { Text("Repeat every N days") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Dose times per day
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Dose Times",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedButton(onClick = { showTimePicker = true }) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add Time")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                val formatter = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    doseTimes.forEach { time ->
                        InputChip(
                            selected = true,
                            onClick = {
                                if (doseTimes.size > 1) {
                                    doseTimes.remove(time)
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Schedule,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            trailingIcon = if (doseTimes.size > 1) {
                                {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Remove time",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else {
                                null
                            },
                            label = { Text(time.format(formatter)) }
                        )
                    }
                }
            }

            // Repeat reminder interval (defaults to 10 minutes)
            Column {
                Text(
                    text = "If Not Marked Taken, Remind Every",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))
                val intervals = listOf(5, 10, 15, 30)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    intervals.forEach { minutes ->
                        FilterChip(
                            selected = repeatMinutes == minutes,
                            onClick = { repeatMinutes = minutes },
                            label = {
                                Text(if (minutes == 10) "10 min (Default)" else "$minutes min")
                            }
                        )
                    }
                }
            }

            validationError?.let { errorText ->
                Text(
                    text = errorText,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Button(
                onClick = {
                    val trimmedName = name.trim()
                    if (trimmedName.isEmpty()) {
                        validationError = "Please enter a medication name."
                        return@Button
                    }
                    if (scheduleType == ScheduleType.WEEKLY && daysOfWeekMask == 0) {
                        validationError = "Please select at least one day of the week."
                        return@Button
                    }
                    val intervalDays = intervalDaysText.toIntOrNull()?.coerceAtLeast(1) ?: 1
                    val drafts = doseTimes.map { time ->
                        ScheduleDraft(
                            hour = time.hour,
                            minute = time.minute,
                            scheduleType = scheduleType,
                            daysOfWeekMask = if (scheduleType == ScheduleType.WEEKLY) {
                                daysOfWeekMask
                            } else {
                                DayOfWeekMask.ALL_DAYS
                            },
                            intervalDays = if (scheduleType == ScheduleType.INTERVAL_DAYS) {
                                intervalDays
                            } else {
                                1
                            },
                            startEpochDay = startEpochDay,
                            isEnabled = true
                        )
                    }
                    onSave(
                        medicationId,
                        trimmedName,
                        dosage.trim(),
                        instructions.trim(),
                        colorHex,
                        repeatMinutes,
                        isActive,
                        drafts
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(if (isEditing) "Save Changes" else "Save Medication")
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
