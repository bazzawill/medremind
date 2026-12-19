package com.medremind.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.medremind.shared.WearPaths

@Entity(tableName = "medications")
data class MedicationEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val dosage: String,
    val instructions: String = "",
    val colorHex: Long = 0xFF00897B,
    val repeatIntervalMinutes: Int = WearPaths.DEFAULT_REPEAT_INTERVAL_MINUTES,
    val isActive: Boolean = true,
    val createdAtMillis: Long = System.currentTimeMillis()
)
