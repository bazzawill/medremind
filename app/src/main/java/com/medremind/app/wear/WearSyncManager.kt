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
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Syncs today's medication schedule & triggers native escalating watch alerts on paired
 * Wear OS companion watches via the Wearable Data Layer API.
 *
 * Uses RPC-style [com.google.android.gms.wearable.MessageClient.sendRequest] with an explicit
 * ACK from the Wear OS companion app. If the Wear OS companion app is NOT installed or does
 * not acknowledge handling the alert, [sendDoseAlertToWatch] returns `false` so the phone
 * posts a bridged notification (`localOnly = false`) that pushes to any paired wearable.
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
     * Sends a dose alert request directly to reachable Wear OS watch nodes advertising
     * [WearPaths.CAPABILITY_WEAR_APP] and waits briefly for an explicit ACK ("ALERTED" or
     * "DEFERRED_NIGHT_MODE").
     *
     * @return `true` ONLY if an installed MedRemind Wear OS companion app actively acknowledged
     * handling (or deferring for night mode) the alert. Returns `false` whenever the Wear OS
     * app is not installed, unreachable, or fails to respond—ensuring the phone falls back to
     * `localOnly = false` so the notification bridges to any wearable.
     */
    suspend fun sendDoseAlertToWatch(payload: WearDoseAlertPayload): Boolean {
        return runCatching {
            val capabilityNodes = withTimeoutOrNull(CAPABILITY_TIMEOUT_MS) {
                Wearable.getCapabilityClient(context)
                    .getCapability(WearPaths.CAPABILITY_WEAR_APP, CapabilityClient.FILTER_REACHABLE)
                    .await()
                    .nodes
            }.orEmpty()

            // No reachable Wear OS node has our companion app installed -> bridge phone notification
            if (capabilityNodes.isEmpty()) return false

            val bytes = WearJson.encodeDoseAlert(payload)
            val messageClient = Wearable.getMessageClient(context)
            var acknowledged = false

            for (node in capabilityNodes) {
                val ackBytes = withTimeoutOrNull(REQUEST_ACK_TIMEOUT_MS) {
                    runCatching {
                        messageClient.sendRequest(node.id, WearPaths.PATH_DOSE_ALERT, bytes).await()
                    }.onFailure { err ->
                        Log.w(TAG, "Wear alert request failed for ${node.id}: ${err.message}")
                    }.getOrNull()
                }
                val ack = ackBytes?.toString(Charsets.UTF_8)
                if (ack == ACK_ALERTED || ack == ACK_DEFERRED_NIGHT_MODE) {
                    acknowledged = true
                }
            }
            acknowledged
        }.onFailure { error ->
            Log.d(TAG, "Wear dose alert skipped (falling back to bridged notification): ${error.message}")
        }.getOrDefault(false)
    }

    /**
     * Immediately stops vibration and dismisses (or removes any overnight deferred) watch alert
     * when a dose is marked taken or skipped on the phone.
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
        private const val CAPABILITY_TIMEOUT_MS = 2_000L
        private const val REQUEST_ACK_TIMEOUT_MS = 3_000L
        private const val ACK_ALERTED = "ALERTED"
        private const val ACK_DEFERRED_NIGHT_MODE = "DEFERRED_NIGHT_MODE"
    }
}
