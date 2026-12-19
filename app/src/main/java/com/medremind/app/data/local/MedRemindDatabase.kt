package com.medremind.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MedicationEntity::class,
        MedicationScheduleEntity::class,
        DoseLogEntity::class,
        PbsMedicationEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class MedRemindDatabase : RoomDatabase() {
    abstract fun medicationDao(): MedicationDao
    abstract fun doseLogDao(): DoseLogDao
    abstract fun pbsMedicationDao(): PbsMedicationDao

    companion object {
        @Volatile
        private var INSTANCE: MedRemindDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `pbs_medications` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `drugName` TEXT NOT NULL,
                        `brandName` TEXT NOT NULL,
                        `liForm` TEXT NOT NULL,
                        `route` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_pbs_medications_drugName` ON `pbs_medications` (`drugName`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_pbs_medications_brandName` ON `pbs_medications` (`brandName`)"
                )
            }
        }

        fun getInstance(context: Context): MedRemindDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MedRemindDatabase::class.java,
                    "medremind.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
