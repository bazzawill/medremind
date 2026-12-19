package com.medremind.wear

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.medremind.shared.WearPaths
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
            }
        }
    }

    override fun onMessageReceived(messageEvent: MessageEvent) {
        when (messageEvent.path) {
            WearPaths.PATH_DOSE_ALERT -> {
                val payload = runCatching {
                    WearJson.decodeDoseAlert(messageEvent.data)
                }.getOrNull() ?: return
                WearAlertController.triggerDoseAlert(applicationContext, payload)
            }

            WearPaths.PATH_CANCEL_ALERT -> {
                val payload = runCatching {
                    WearJson.decodeCancelAlert(messageEvent.data)
                }.getOrNull() ?: return
                WearAlertController.cancelAlert(
                    context = applicationContext,
                    doseKey = payload.doseKey,
                    isTest = payload.isTest
                )
            }
        }
    }
}
