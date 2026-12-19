package com.medremind.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DoseLogDao {
    @Query("SELECT * FROM dose_logs WHERE scheduledTimeMillis >= :startMillis AND scheduledTimeMillis < :endMillis ORDER BY scheduledTimeMillis ASC")
    fun observeLogsInRange(startMillis: Long, endMillis: Long): Flow<List<DoseLogEntity>>

    @Query("SELECT * FROM dose_logs WHERE scheduledTimeMillis >= :startMillis AND scheduledTimeMillis < :endMillis ORDER BY scheduledTimeMillis ASC")
    suspend fun getLogsInRange(startMillis: Long, endMillis: Long): List<DoseLogEntity>

    @Query("SELECT * FROM dose_logs ORDER BY scheduledTimeMillis DESC LIMIT :limit")
    fun observeRecentLogs(limit: Int = 200): Flow<List<DoseLogEntity>>

    @Query("SELECT * FROM dose_logs WHERE doseKey = :doseKey LIMIT 1")
    suspend fun getByDoseKey(doseKey: String): DoseLogEntity?

    @Query("SELECT * FROM dose_logs WHERE status = 'DUE'")
    suspend fun getAllActiveDueLogs(): List<DoseLogEntity>

    @Query("SELECT * FROM dose_logs WHERE medicationId = :medicationId AND status = 'DUE'")
    suspend fun getActiveDueLogsForMedication(medicationId: Long): List<DoseLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(log: DoseLogEntity): Long

    @Query("DELETE FROM dose_logs WHERE doseKey = :doseKey")
    suspend fun deleteByDoseKey(doseKey: String)
}
