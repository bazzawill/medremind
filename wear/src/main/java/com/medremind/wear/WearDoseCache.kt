package com.medremind.wear

import android.content.Context
import com.medremind.shared.model.DoseStatus
import com.medremind.shared.model.WearJson
import com.medremind.shared.model.WearTodayState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object WearDoseCache {
    private const val PREFS_NAME = "medremind_wear_cache"
    private const val KEY_JSON = "today_state_json"

    private val _todayState = MutableStateFlow<WearTodayState?>(null)
    val todayState: StateFlow<WearTodayState?> = _todayState.asStateFlow()

    fun loadFromDisk(context: Context) {
        if (_todayState.value != null) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_JSON, null) ?: return
        runCatching { WearJson.decodeTodayState(raw) }
            .onSuccess { _todayState.value = it }
    }

    fun updateFromJson(context: Context, rawJson: String) {
        runCatching { WearJson.decodeTodayState(rawJson) }
            .onSuccess { decoded ->
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_JSON, rawJson)
                    .apply()
                _todayState.value = decoded
            }
    }

    fun applyOptimisticStatus(doseKey: String, newStatus: DoseStatus) {
        val current = _todayState.value ?: return
        val updatedDoses = current.doses.map { item ->
            if (item.doseKey == doseKey) {
                item.copy(
                    status = newStatus,
                    takenAtMillis = if (newStatus == DoseStatus.TAKEN) {
                        System.currentTimeMillis()
                    } else {
                        null
                    }
                )
            } else {
                item
            }
        }
        _todayState.value = current.copy(doses = updatedDoses)
    }
}
