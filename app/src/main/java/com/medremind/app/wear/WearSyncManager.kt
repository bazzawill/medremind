package com.medremind.app.wear

import android.content.Context
import android.util.Log
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.medremind.app.data.repository.MedicationRepository
import com.medremind.shared.WearPaths
import com.medremind.shared.model.WearCancelAlertPayload
import com.medremind.shared.model.WearDoseAlertPayload
import com.medremind.shared.model.WearJson
import kotlinx.coroutines.tasks.await

/**
 * Syncs today's medication schedule & triggers native escalating watch alerts on paired
 * Wear OS companion watches via the Wearable Data Layer API.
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
            Log.d(TAG, "Wear sync skipped: ${error.message}")
        }
    }

    /**
     * Sends a high-priority dose alert directly to reachable Wear OS watch nodes that have
     * the MedRemind companion app installed, triggering the custom ~5.2s ramping vibration.
     *
     * @return true if delivered to at least one Wear OS companion app node (so the phone
     * notification can use localOnly=true and avoid a duplicate weak bridged alert).
     */
    suspend fun sendDoseAlertToWatch(payload: WearDoseAlertPayload): Boolean {
        return runCatching {
            val capabilityNodes = Wearable.getCapabilityClient(context)
                .getCapability(WearPaths.CAPABILITY_WEAR_APP, CapabilityClient.FILTER_REACHABLE)
                .await()
                .nodes

            val targetNodeIds = capabilityNodes.map { it.id }.ifEmpty {
                // Fallback for freshly installed watch apps before capability table refreshes
                Wearable.getNodeClient(context).connectedNodes.await().map { it.id }
            }
            if (targetNodeIds.isEmpty()) return false

            val bytes = WearJson.encodeDoseAlert(payload)
            val messageClient = Wearable.getMessageClient(context)
            var delivered = false
            for (nodeId in targetNodeIds) {
                runCatching {
                    messageClient.sendMessage(nodeId, WearPaths.PATH_DOSE_ALERT, bytes).await()
                    delivered = true
                }.onFailure { err ->
                    Log.w(TAG, "Failed sending dose alert to node $nodeId: ${err.message}")
                }
            }
            // Only suppress bridged notification if capability explicitly confirmed our Wear app
            delivered && capabilityNodes.isNotEmpty()
        }.onFailure { error ->
            Log.d(TAG, "Wear dose alert skipped: ${error.message}")
        }.getOrDefault(false)
    }

    /**
     * Immediately stops vibration and dismisses the watch alert when a dose is marked taken
     * or skipped on the phone.
     */
    suspend fun cancelWatchAlert(doseKey: String, isTest: Boolean = false) {
        runCatching {
            val nodes = Wearable.getNodeClient(context).connectedNodes.await()
            if (nodes.isEmpty()) return
            val bytes = WearJson.encodeCancelAlert(
                WearCancelAlertPayload(doseKey = doseKey, isTest = isTest)
            )
            val messageClient = Wearable.getMessageClient(context)
            for (node in nodes) {
                runCatching {
                    messageClient.sendMessage(node.id, WearPaths.PATH_CANCEL_ALERT, bytes).await()
                }
            }
        }.onFailure { error ->
            Log.d(TAG, "Wear cancel alert skipped: ${error.message}")
        }
    }

    companion object {
        private const val TAG = "WearSyncManager"
    }
}
