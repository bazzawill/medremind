package com.medremind.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        MedicationEntity::class,
        MedicationScheduleEntity::class,
        DoseLogEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class MedRemindDatabase : RoomDatabase() {
    abstract fun medicationDao(): MedicationDao
    abstract fun doseLogDao(): DoseLogDao

    companion object {
        @Volatile
        private var INSTANCE: MedRemindDatabase? = null

        fun getInstance(context: Context): MedRemindDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MedRemindDatabase::class.java,
                    "medremind.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
