package com.medremind.shared.model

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
)

object WearJson {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodeTodayState(state: WearTodayState): String = json.encodeToString(state)
    fun decodeTodayState(raw: String): WearTodayState = json.decodeFromString(raw)

    fun encodeActionRequest(request: WearDoseActionRequest): ByteArray =
        json.encodeToString(request).toByteArray(Charsets.UTF_8)

    fun decodeActionRequest(bytes: ByteArray): WearDoseActionRequest =
        json.decodeFromString(bytes.toString(Charsets.UTF_8))
}
