package com.medremind.app

import android.app.Application
import android.os.UserManager
import com.medremind.app.alarm.DoseAlarmScheduler
import com.medremind.app.data.local.AppPreferences
import com.medremind.app.data.local.MedRemindDatabase
import com.medremind.app.data.pbs.PbsApiClient
import com.medremind.app.data.pbs.PbsCatalogRepository
import com.medremind.app.data.repository.MedicationRepository
import com.medremind.app.notification.DoseNotificationManager
import com.medremind.app.wear.WearSyncManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MedRemindApplication : Application() {

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var database: MedRemindDatabase
        private set

    lateinit var preferences: AppPreferences
        private set

    lateinit var notificationManager: DoseNotificationManager
        private set

    lateinit var alarmScheduler: DoseAlarmScheduler
        private set

    lateinit var wearSyncManager: WearSyncManager
        private set

    lateinit var repository: MedicationRepository
        private set

    lateinit var pbsCatalogRepository: PbsCatalogRepository
        private set

    override fun onCreate() {
        super.onCreate()

        val userManager = getSystemService(UserManager::class.java)
        if (userManager != null && !userManager.isUserUnlocked) {
            return
        }

        database = MedRemindDatabase.getInstance(this)
        preferences = AppPreferences(this)
        notificationManager = DoseNotificationManager(this)
        notificationManager.createNotificationChannels()

        alarmScheduler = DoseAlarmScheduler(this)
        wearSyncManager = WearSyncManager(this) { repository }

        repository = MedicationRepository(
            medicationDao = database.medicationDao(),
            doseLogDao = database.doseLogDao(),
            alarmScheduler = alarmScheduler,
            notificationManager = notificationManager,
            preferences = preferences,
            onStateChanged = { wearSyncManager.syncTodayDoses() },
            onCancelWatchAlert = { doseKey -> wearSyncManager.cancelWatchAlert(doseKey) }
        )

        pbsCatalogRepository = PbsCatalogRepository(
            dao = database.pbsMedicationDao(),
            apiClient = PbsApiClient(),
            preferences = preferences
        )

        applicationScope.launch {
            repository.rescheduleAllActiveAlarms()
            wearSyncManager.syncTodayDoses()
        }

        applicationScope.launch {
            pbsCatalogRepository.syncIfStale()
        }
    }
}
