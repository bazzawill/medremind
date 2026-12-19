package com.medremind.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "pbs_medications",
    indices = [
        Index(value = ["drugName"]),
        Index(value = ["brandName"])
    ]
)
data class PbsMedicationEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val drugName: String,
    val brandName: String,
    val liForm: String,
    val route: String
)
