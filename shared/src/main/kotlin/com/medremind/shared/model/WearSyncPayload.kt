package com.medremind.shared.model

import com.medremind.shared.WearPaths
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class WearDoseItem(
    val doseKey: String,
    val medicationId: Long,
    val scheduleId: Long,
    val medicationName: String,
    val dosage: String,
    val instructions: String,
    val colorHex: Long,
    val scheduledTimeMillis: Long,
    val scheduledTimeFormatted: String,
    val status: DoseStatus,
    val takenAtMillis: Long? = null,
    val reminderCount: Int = 0
)

@Serializable
data class WearTodayState(
    val dateIso: String,
    val updatedAtMillis: Long,
    val doses: List<WearDoseItem>
)

@Serializable
data class WearDoseActionRequest(
    val medicationId: Long,
    val scheduleId: Long,
    val scheduledTimeMillis: Long,
    val action: String
) {
    fun isValid(): Boolean =
        medicationId > 0L &&
            scheduleId > 0L &&
            scheduledTimeMillis > 0L &&
            (action == WearPaths.ACTION_TAKE ||
                action == WearPaths.ACTION_SKIP ||
                action == WearPaths.ACTION_UNDO)
}

@Serializable
data class WearDoseAlertPayload(
    val doseKey: String,
    val medicationId: Long,
    val scheduleId: Long,
    val medicationName: String,
    val dosage: String = "",
    val instructions: String = "",
    val scheduledTimeMillis: Long,
    val scheduledTimeFormatted: String,
    val reminderCount: Int = 1,
    val repeatIntervalMinutes: Int = 10,
    val isTest: Boolean = false
) {
    fun isValid(): Boolean =
        doseKey.isNotBlank() &&
            doseKey.length <= WearPaths.MAX_DOSE_KEY_LENGTH &&
            medicationName.isNotBlank() &&
            medicationName.length <= WearPaths.MAX_MEDICATION_NAME_LENGTH &&
            dosage.length <= WearPaths.MAX_DOSAGE_LENGTH &&
            instructions.length <= WearPaths.MAX_INSTRUCTIONS_LENGTH &&
            (isTest || (medicationId > 0L && scheduleId > 0L && scheduledTimeMillis > 0L))
}

@Serializable
data class WearCancelAlertPayload(
    val doseKey: String,
    val isTest: Boolean = false
) {
    fun isValid(): Boolean =
        doseKey.isNotBlank() && doseKey.length <= WearPaths.MAX_DOSE_KEY_LENGTH
}

object WearJson {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodeTodayState(state: WearTodayState): String = json.encodeToString(state)

    fun decodeTodayState(raw: String): WearTodayState {
        require(raw.toByteArray(Charsets.UTF_8).size <= WearPaths.MAX_WEAR_PAYLOAD_BYTES) {
            "WearTodayState payload exceeds maximum size"
        }
        return json.decodeFromString(raw)
    }

    fun encodeActionRequest(request: WearDoseActionRequest): ByteArray =
        json.encodeToString(request).toByteArray(Charsets.UTF_8)

    fun decodeActionRequest(bytes: ByteArray): WearDoseActionRequest {
        require(bytes.size <= WearPaths.MAX_WEAR_PAYLOAD_BYTES) {
            "WearDoseActionRequest payload exceeds maximum size"
        }
        return json.decodeFromString(bytes.toString(Charsets.UTF_8))
    }

    fun encodeDoseAlert(payload: WearDoseAlertPayload): ByteArray =
        json.encodeToString(payload).toByteArray(Charsets.UTF_8)

    fun decodeDoseAlert(bytes: ByteArray): WearDoseAlertPayload {
        require(bytes.size <= WearPaths.MAX_WEAR_PAYLOAD_BYTES) {
            "WearDoseAlertPayload exceeds maximum size"
        }
        return json.decodeFromString(bytes.toString(Charsets.UTF_8))
    }

    fun encodeCancelAlert(payload: WearCancelAlertPayload): ByteArray =
        json.encodeToString(payload).toByteArray(Charsets.UTF_8)

    fun decodeCancelAlert(bytes: ByteArray): WearCancelAlertPayload {
        require(bytes.size <= WearPaths.MAX_WEAR_PAYLOAD_BYTES) {
            "WearCancelAlertPayload exceeds maximum size"
        }
        return json.decodeFromString(bytes.toString(Charsets.UTF_8))
    }
}
