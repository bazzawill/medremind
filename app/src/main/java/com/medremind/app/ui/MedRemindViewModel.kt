package com.medremind.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.medremind.app.MedRemindApplication
import com.medremind.app.data.local.DoseLogEntity
import com.medremind.app.data.local.MedicationWithSchedules
import com.medremind.app.data.local.PbsCatalogMetadata
import com.medremind.app.data.local.ReminderSettings
import com.medremind.app.data.pbs.PbsMedicationSuggestion
import com.medremind.app.data.pbs.PbsSyncUiState
import com.medremind.app.data.repository.ScheduleDraft
import com.medremind.app.data.repository.ScheduledDoseItem
import com.medremind.shared.model.WearDoseAlertPayload
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class MedRemindViewModel(
    private val app: MedRemindApplication
) : ViewModel() {

    private val repository = app.repository

    private val selectedDate = MutableStateFlow(LocalDate.now())

    // Ticks every 30 seconds so UPCOMING doses transition smoothly to DUE on screen
    private val clockFlow: Flow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            val today = LocalDate.now()
            if (selectedDate.value != today) {
                selectedDate.value = today
            }
            delay(30_000L)
        }
    }

    val todayDoses: StateFlow<List<ScheduledDoseItem>> = selectedDate
        .flatMapLatest { date ->
            repository.observeDosesForDate(date, clockFlow)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    val medications: StateFlow<List<MedicationWithSchedules>> = repository
        .observeAllMedications()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    val recentLogs: StateFlow<List<DoseLogEntity>> = repository
        .observeRecentLogs(limit = 300)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    val settings: StateFlow<ReminderSettings> = app.preferences.settings

    val pbsCatalogMetadata: StateFlow<PbsCatalogMetadata> = app.pbsCatalogRepository.metadata

    val pbsSyncState: StateFlow<PbsSyncUiState> = app.pbsCatalogRepository.syncState

    suspend fun searchPbsMedications(query: String): List<PbsMedicationSuggestion> =
        app.pbsCatalogRepository.searchSuggestions(query)

    suspend fun getPbsStrengths(drugName: String, brandName: String?): List<String> =
        app.pbsCatalogRepository.getStrengthSuggestions(drugName, brandName)

    fun refreshPbsCatalog() {
        viewModelScope.launch {
            app.pbsCatalogRepository.forceSync()
        }
    }

    fun markDoseTaken(item: ScheduledDoseItem) {
        viewModelScope.launch {
            repository.markDoseTaken(
                medicationId = item.medicationId,
                scheduleId = item.scheduleId,
                scheduledTimeMillis = item.scheduledTimeMillis
            )
        }
    }

    fun markDoseSkipped(item: ScheduledDoseItem) {
        viewModelScope.launch {
            repository.markDoseSkipped(
                medicationId = item.medicationId,
                scheduleId = item.scheduleId,
                scheduledTimeMillis = item.scheduledTimeMillis
            )
        }
    }

    fun undoDose(item: ScheduledDoseItem) {
        viewModelScope.launch {
            repository.undoDoseStatus(
                medicationId = item.medicationId,
                scheduleId = item.scheduleId,
                scheduledTimeMillis = item.scheduledTimeMillis
            )
        }
    }

    fun toggleMedicationActive(medicationId: Long, isActive: Boolean) {
        viewModelScope.launch {
            repository.setMedicationActive(medicationId, isActive)
        }
    }

    fun deleteMedication(medicationId: Long) {
        viewModelScope.launch {
            repository.deleteMedication(medicationId)
        }
    }

    suspend fun loadMedication(medicationId: Long): MedicationWithSchedules? =
        repository.getMedicationWithSchedules(medicationId)

    fun saveMedication(
        existingId: Long?,
        name: String,
        dosage: String,
        instructions: String,
        colorHex: Long,
        repeatIntervalMinutes: Int,
        isActive: Boolean,
        schedules: List<ScheduleDraft>,
        onSaved: () -> Unit
    ) {
        viewModelScope.launch {
            repository.saveMedicationWithSchedules(
                existingId = existingId,
                name = name,
                dosage = dosage,
                instructions = instructions,
                colorHex = colorHex,
                repeatIntervalMinutes = repeatIntervalMinutes,
                isActive = isActive,
                schedules = schedules
            )
            onSaved()
        }
    }

    fun updateDefaultRepeatMinutes(minutes: Int) {
        app.preferences.updateSettings { it.copy(defaultRepeatIntervalMinutes = minutes) }
    }

    fun updateMaxReminderHours(hours: Int) {
        app.preferences.updateSettings { it.copy(maxReminderHours = hours) }
    }

    fun updateShowMedicationDetailsOnLockScreen(enabled: Boolean) {
        app.preferences.updateSettings { it.copy(showMedicationDetailsOnLockScreen = enabled) }
    }

    fun sendTestNotification() {
        viewModelScope.launch {
            val deliveredToWearApp = app.wearSyncManager.sendDoseAlertToWatch(
                WearDoseAlertPayload(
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
                )
            )
            app.notificationManager.showTestNotification(localOnly = deliveredToWearApp)
        }
    }

    fun syncWatchNow() {
        viewModelScope.launch {
            app.wearSyncManager.syncTodayDoses()
        }
    }

    fun hasNotificationPermission(): Boolean = app.notificationManager.hasNotificationPermission()

    fun canScheduleExactAlarms(): Boolean = app.alarmScheduler.canScheduleExactAlarms()

    class Factory(private val app: MedRemindApplication) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MedRemindViewModel(app) as T
        }
    }
}
