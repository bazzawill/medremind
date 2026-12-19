package com.medremind.wear

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import com.medremind.shared.WearPaths
import com.medremind.shared.model.WearDoseActionRequest
import com.medremind.shared.model.WearDoseItem
import com.medremind.shared.model.WearJson
import kotlinx.coroutines.tasks.await

object WearPhoneBridge {
    private const val TAG = "WearPhoneBridge"

    suspend fun fetchCachedDataItem(context: Context): Boolean {
        return runCatching {
            val uri = Uri.Builder()
                .scheme("wear")
                .path(WearPaths.PATH_TODAY_DOSES)
                .build()
            val items = Wearable.getDataClient(context).getDataItems(uri).await()
            try {
                var found = false
                for (item in items) {
                    val json = DataMapItem.fromDataItem(item).dataMap
                        .getString(WearPaths.KEY_PAYLOAD_JSON)
                    if (!json.isNullOrBlank()) {
                        WearDoseCache.updateFromJson(context, json)
                        found = true
                    }
                }
                found
            } finally {
                items.release()
            }
        }.onFailure {
            Log.d(TAG, "Failed fetching DataClient items: ${it.message}")
        }.getOrDefault(false)
    }

    suspend fun requestPhoneSync(context: Context): Boolean {
        return runCatching {
            val nodes = Wearable.getNodeClient(context).connectedNodes.await()
            if (nodes.isEmpty()) return false
            val messageClient = Wearable.getMessageClient(context)
            nodes.forEach { node ->
                messageClient.sendMessage(node.id, WearPaths.PATH_REQUEST_SYNC, ByteArray(0)).await()
            }
            true
        }.onFailure {
            Log.d(TAG, "Failed requesting phone sync: ${it.message}")
        }.getOrDefault(false)
    }

    suspend fun sendDoseAction(
        context: Context,
        dose: WearDoseItem,
        action: String
    ): Boolean = sendDoseAction(
        context = context,
        medicationId = dose.medicationId,
        scheduleId = dose.scheduleId,
        scheduledTimeMillis = dose.scheduledTimeMillis,
        action = action
    )

    suspend fun sendDoseAction(
        context: Context,
        medicationId: Long,
        scheduleId: Long,
        scheduledTimeMillis: Long,
        action: String
    ): Boolean {
        return runCatching {
            val nodes = Wearable.getNodeClient(context).connectedNodes.await()
            if (nodes.isEmpty()) return false
            val payload = WearJson.encodeActionRequest(
                WearDoseActionRequest(
                    medicationId = medicationId,
                    scheduleId = scheduleId,
                    scheduledTimeMillis = scheduledTimeMillis,
                    action = action
                )
            )
            val messageClient = Wearable.getMessageClient(context)
            nodes.forEach { node ->
                messageClient.sendMessage(node.id, WearPaths.PATH_MARK_TAKEN, payload).await()
            }
            true
        }.onFailure {
            Log.e(TAG, "Failed sending dose action to phone: ${it.message}")
        }.getOrDefault(false)
    }
}
