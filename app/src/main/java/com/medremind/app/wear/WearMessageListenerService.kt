package com.medremind.app.wear

import android.util.Log
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.medremind.app.MedRemindApplication
import com.medremind.shared.WearPaths
import com.medremind.shared.model.WearJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Listens for actions initiated from the Wear OS companion app (e.g., marking a dose taken on the watch)
 * and immediately updates Room DB, cancels the 10-minute reminder alarm, clears notifications on both
 * devices, and pushes the refreshed state back to the watch.
 */
class WearMessageListenerService : WearableListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(messageEvent: MessageEvent) {
        val app = applicationContext as? MedRemindApplication ?: return

        if (messageEvent.data.size > WearPaths.MAX_WEAR_PAYLOAD_BYTES) {
            Log.w(TAG, "Ignoring oversized wearable message (${messageEvent.data.size} bytes)")
            return
        }

        when (messageEvent.path) {
            WearPaths.PATH_MARK_TAKEN -> {
                val request = runCatching {
                    WearJson.decodeActionRequest(messageEvent.data)
                }.getOrNull() ?: return
                if (!request.isValid()) {
                    Log.w(TAG, "Ignoring invalid WearDoseActionRequest")
                    return
                }

                scope.launch {
                    runCatching {
                        when (request.action) {
                            WearPaths.ACTION_TAKE -> app.repository.markDoseTaken(
                                medicationId = request.medicationId,
                                scheduleId = request.scheduleId,
                                scheduledTimeMillis = request.scheduledTimeMillis
                            )
                            WearPaths.ACTION_SKIP -> app.repository.markDoseSkipped(
                                medicationId = request.medicationId,
                                scheduleId = request.scheduleId,
                                scheduledTimeMillis = request.scheduledTimeMillis
                            )
                            WearPaths.ACTION_UNDO -> app.repository.undoDoseStatus(
                                medicationId = request.medicationId,
                                scheduleId = request.scheduleId,
                                scheduledTimeMillis = request.scheduledTimeMillis
                            )
                        }
                    }.onFailure { err ->
                        Log.e(TAG, "Failed handling watch dose action", err)
                    }
                }
            }

            WearPaths.PATH_REQUEST_SYNC -> {
                scope.launch {
                    app.wearSyncManager.syncTodayDoses()
                }
            }
        }
    }

    companion object {
        private const val TAG = "WearMessageListener"
    }
}
