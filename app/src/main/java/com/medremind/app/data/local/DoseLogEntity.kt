package com.medremind.app.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.medremind.shared.model.DoseStatus

@Entity(
    tableName = "dose_logs",
    foreignKeys = [
        ForeignKey(
            entity = MedicationEntity::class,
            parentColumns = ["id"],
            childColumns = ["medicationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["doseKey"], unique = true),
        Index(value = ["medicationId"]),
        Index(value = ["scheduledTimeMillis"])
    ]
)
data class DoseLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val doseKey: String,
    val medicationId: Long,
    val scheduleId: Long,
    val medicationNameSnapshot: String,
    val dosageSnapshot: String,
    val scheduledTimeMillis: Long,
    val status: String = DoseStatus.DUE.name,
    val takenAtMillis: Long? = null,
    val reminderCount: Int = 0,
    val lastRemindedAtMillis: Long? = null
) {
    fun parsedStatus(): DoseStatus =
        runCatching { DoseStatus.valueOf(status) }.getOrDefault(DoseStatus.DUE)
}
