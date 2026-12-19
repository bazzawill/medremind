package com.medremind.app.wear

import android.content.Context
import android.util.Log
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.medremind.app.data.repository.MedicationRepository
import com.medremind.shared.WearPaths
import com.medremind.shared.model.WearJson
import kotlinx.coroutines.tasks.await

/**
 * Syncs today's medication schedule & taken status from the phone to the paired Wear OS watch app
 * via the Wearable Data Layer API. Fails gracefully if no Wear OS watch or Play Services is available.
 */
class WearSyncManager(
    private val context: Context,
    private val repositoryProvider: () -> MedicationRepository
) {
    suspend fun syncTodayDoses() {
        runCatching {
            val todayState = repositoryProvider().getTodayWearState()
            val payloadJson = WearJson.encodeTodayState(todayState)

            val putRequest = PutDataMapRequest.create(WearPaths.PATH_TODAY_DOSES).apply {
                dataMap.putString(WearPaths.KEY_PAYLOAD_JSON, payloadJson)
                dataMap.putLong(WearPaths.KEY_UPDATED_AT, todayState.updatedAtMillis)
            }.asPutDataRequest().setUrgent()

            Wearable.getDataClient(context).putDataItem(putRequest).await()
        }.onFailure { error ->
            // Expected on emulators or phones without Wear OS companion services installed
            Log.d(TAG, "Wear sync skipped: ${error.message}")
        }
    }

    companion object {
        private const val TAG = "WearSyncManager"
    }
}
