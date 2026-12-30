package com.medremind.wear

import android.content.Context
import com.medremind.shared.model.WearDoseAlertPayload
import com.medremind.shared.model.WearJson
import kotlinx.serialization.encodeToString

/**
 * Persists medication alerts that arrived while the watch was in Bedtime / Night / DND mode
 * so they can be delivered immediately when the user wakes up (even across process death).
 */
object WearPendingAlertStore {

    private const val PREFS_NAME = "medremind_wear_pending_alerts"
    private const val KEY_ALERTS_JSON = "deferred_alerts_json"
    private const val MAX_DEFERRED_AGE_MS = 18L * 3_600_000L

    @Synchronized
    fun saveDeferredAlert(context: Context, payload: WearDoseAlertPayload) {
        if (payload.isTest) return
        val current = loadAllInternal(context).toMutableMap()
        current[payload.doseKey] = payload
        persistInternal(context, current)
    }

    @Synchronized
    fun removeDeferredAlert(context: Context, doseKey: String) {
        val current = loadAllInternal(context).toMutableMap()
        if (current.remove(doseKey) != null) {
            persistInternal(context, current)
        }
    }

    @Synchronized
    fun clearAll(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_ALERTS_JSON)
            .apply()
    }

    /**
     * Returns all non-expired deferred alerts ordered most-recent first.
     */
    @Synchronized
    fun getPendingAlerts(
        context: Context,
        nowMillis: Long = System.currentTimeMillis()
    ): List<WearDoseAlertPayload> {
        val all = loadAllInternal(context)
        val valid = all.filterValues { (nowMillis - it.scheduledTimeMillis) <= MAX_DEFERRED_AGE_MS }
        if (valid.size != all.size) {
            persistInternal(context, valid)
        }
        return valid.values.sortedByDescending { it.scheduledTimeMillis }
    }

    private fun loadAllInternal(context: Context): Map<String, WearDoseAlertPayload> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_ALERTS_JSON, null) ?: return emptyMap()
        return runCatching {
            WearJson.json.decodeFromString<Map<String, WearDoseAlertPayload>>(raw)
        }.getOrDefault(emptyMap())
    }

    private fun persistInternal(context: Context, map: Map<String, WearDoseAlertPayload>) {
        val raw = WearJson.json.encodeToString(map)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ALERTS_JSON, raw)
            .apply()
    }
}
