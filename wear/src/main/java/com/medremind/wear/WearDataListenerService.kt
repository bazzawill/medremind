package com.medremind.wear

import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.medremind.shared.WearPaths
import com.medremind.shared.model.DoseStatus
import com.medremind.shared.model.WearJson

class WearDataListenerService : WearableListenerService() {

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        for (event in dataEvents) {
            if (event.type == DataEvent.TYPE_CHANGED &&
                event.dataItem.uri.path == WearPaths.PATH_TODAY_DOSES
            ) {
                val dataMap = DataMapItem.fromDataItem(event.dataItem).dataMap
                val payloadJson = dataMap.getString(WearPaths.KEY_PAYLOAD_JSON) ?: continue
                WearDoseCache.updateFromJson(applicationContext, payloadJson)

                // Remove any overnight deferred alerts for doses now marked taken or skipped on phone
                WearDoseCache.todayState.value?.doses
                    ?.filter { it.status == DoseStatus.TAKEN || it.status == DoseStatus.SKIPPED }
                    ?.forEach { WearPendingAlertStore.removeDeferredAlert(applicationContext, it.doseKey) }
            }
        }
    }

    /**
     * Handles RPC-style dose alert requests from the phone and returns an explicit ACK
     * ("ALERTED" or "DEFERRED_NIGHT_MODE") so the phone knows for certain the Wear OS
     * companion app is installed and handled the alert. If the Wear OS app is NOT installed,
     * the phone receives no ACK and automatically bridges the notification to any wearable.
     */
    override fun onRequest(nodeId: String, path: String, data: ByteArray): Task<ByteArray>? {
        if (path != WearPaths.PATH_DOSE_ALERT) {
            return super.onRequest(nodeId, path, data)
        }
        if (data.size > WearPaths.MAX_WEAR_PAYLOAD_BYTES) {
            return Tasks.forResult("INVALID".toByteArray(Charsets.UTF_8))
        }

        val payload = runCatching {
            WearJson.decodeDoseAlert(data)
        }.getOrNull()
        if (payload == null || !payload.isValid()) {
            return Tasks.forResult("INVALID".toByteArray(Charsets.UTF_8))
        }

        val outcome = WearAlertController.handleIncomingDoseAlert(
            context = applicationContext,
            payload = payload,
            bypassNightModeForManualTest = false
        )
        return Tasks.forResult(outcome.name.toByteArray(Charsets.UTF_8))
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        if (messageEvent.data.size > WearPaths.MAX_WEAR_PAYLOAD_BYTES) return

        when (messageEvent.path) {
            WearPaths.PATH_DOSE_ALERT -> {
                val payload = runCatching {
                    WearJson.decodeDoseAlert(messageEvent.data)
                }.getOrNull() ?: return
                if (!payload.isValid()) return
                WearAlertController.handleIncomingDoseAlert(
                    context = applicationContext,
                    payload = payload,
                    bypassNightModeForManualTest = false
                )
            }

            WearPaths.PATH_CANCEL_ALERT -> {
                val payload = runCatching {
                    WearJson.decodeCancelAlert(messageEvent.data)
                }.getOrNull() ?: return
                if (!payload.isValid()) return
                WearAlertController.cancelAlert(
                    context = applicationContext,
                    doseKey = payload.doseKey,
                    isTest = payload.isTest
                )
            }
        }
    }
}
