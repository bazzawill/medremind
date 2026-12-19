package com.medremind.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PbsMedicationDao {

    @Query(
        """
        SELECT * FROM pbs_medications
        WHERE drugName LIKE '%' || :query || '%' COLLATE NOCASE
           OR brandName LIKE '%' || :query || '%' COLLATE NOCASE
        ORDER BY
            CASE
                WHEN brandName LIKE :query || '%' COLLATE NOCASE THEN 0
                WHEN drugName LIKE :query || '%' COLLATE NOCASE THEN 1
                ELSE 2
            END,
            drugName COLLATE NOCASE ASC,
            brandName COLLATE NOCASE ASC
        LIMIT :limit
        """
    )
    suspend fun searchRaw(query: String, limit: Int = 120): List<PbsMedicationEntity>

    @Query(
        """
        SELECT DISTINCT liForm FROM pbs_medications
        WHERE drugName = :drugName COLLATE NOCASE
          AND (:brandName IS NULL OR brandName = :brandName COLLATE NOCASE)
          AND liForm != ''
        ORDER BY liForm COLLATE NOCASE ASC
        """
    )
    suspend fun getDistinctForms(drugName: String, brandName: String?): List<String>

    @Query("SELECT COUNT(*) FROM pbs_medications")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM pbs_medications")
    fun observeCount(): Flow<Int>

    @Query("DELETE FROM pbs_medications")
    suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<PbsMedicationEntity>)

    @Transaction
    suspend fun replaceAll(items: List<PbsMedicationEntity>) {
        deleteAll()
        insertAll(items)
    }
}
