package com.medremind.app.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.medremind.app.ui.history.HistoryScreen
import com.medremind.app.ui.medications.AddEditMedicationScreen
import com.medremind.app.ui.medications.MedicationsScreen
import com.medremind.app.ui.settings.SettingsScreen
import com.medremind.app.ui.today.TodayScreen

private sealed class BottomTab(val route: String, val label: String, val icon: ImageVector) {
    data object Today : BottomTab("today", "Today", Icons.Default.Today)
    data object Medications : BottomTab("medications", "Meds", Icons.Default.Medication)
    data object History : BottomTab("history", "History", Icons.Default.History)
    data object Settings : BottomTab("settings", "Settings", Icons.Default.Settings)
}

private const val ROUTE_ADD_MED = "add_medication"
private const val ROUTE_EDIT_MED = "edit_medication/{medId}"

@Composable
fun MedRemindApp(viewModel: MedRemindViewModel) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    val todayDoses by viewModel.todayDoses.collectAsStateWithLifecycle()
    val medications by viewModel.medications.collectAsStateWithLifecycle()
    val recentLogs by viewModel.recentLogs.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val pbsMetadata by viewModel.pbsCatalogMetadata.collectAsStateWithLifecycle()
    val pbsSyncState by viewModel.pbsSyncState.collectAsStateWithLifecycle()

    val tabs = listOf(
        BottomTab.Today,
        BottomTab.Medications,
        BottomTab.History,
        BottomTab.Settings
    )
    val showBottomBar = tabs.any { tab ->
        currentDestination?.hierarchy?.any { it.route == tab.route } == true
    }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    tabs.forEach { tab ->
                        val selected = currentDestination?.hierarchy?.any {
                            it.route == tab.route
                        } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = BottomTab.Today.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(BottomTab.Today.route) {
                TodayScreen(
                    doses = todayDoses,
                    hasNotificationPermission = viewModel::hasNotificationPermission,
                    canScheduleExactAlarms = viewModel::canScheduleExactAlarms,
                    onMarkTaken = viewModel::markDoseTaken,
                    onMarkSkipped = viewModel::markDoseSkipped,
                    onUndo = viewModel::undoDose,
                    onAddMedication = { navController.navigate(ROUTE_ADD_MED) }
                )
            }

            composable(BottomTab.Medications.route) {
                MedicationsScreen(
                    medications = medications,
                    onAddMedication = { navController.navigate(ROUTE_ADD_MED) },
                    onEditMedication = { medId -> navController.navigate("edit_medication/$medId") },
                    onToggleActive = viewModel::toggleMedicationActive,
                    onDeleteMedication = viewModel::deleteMedication
                )
            }

            composable(BottomTab.History.route) {
                HistoryScreen(logs = recentLogs)
            }

            composable(BottomTab.Settings.route) {
                SettingsScreen(
                    settings = settings,
                    pbsMetadata = pbsMetadata,
                    pbsSyncState = pbsSyncState,
                    hasNotificationPermission = viewModel::hasNotificationPermission,
                    canScheduleExactAlarms = viewModel::canScheduleExactAlarms,
                    onDefaultRepeatMinutesChanged = viewModel::updateDefaultRepeatMinutes,
                    onMaxReminderHoursChanged = viewModel::updateMaxReminderHours,
                    onShowLockScreenDetailsChanged = viewModel::updateShowMedicationDetailsOnLockScreen,
                    onSendTestNotification = viewModel::sendTestNotification,
                    onSyncWatchNow = viewModel::syncWatchNow,
                    onRefreshPbsCatalog = viewModel::refreshPbsCatalog
                )
            }

            composable(ROUTE_ADD_MED) {
                AddEditMedicationScreen(
                    medicationId = null,
                    defaultRepeatMinutes = settings.defaultRepeatIntervalMinutes,
                    pbsCatalogCount = pbsMetadata.itemCount,
                    loadMedication = viewModel::loadMedication,
                    searchPbsMedications = viewModel::searchPbsMedications,
                    getPbsStrengths = viewModel::getPbsStrengths,
                    onSave = { existingId, name, dosage, instructions, colorHex, repeatMinutes, isActive, schedules ->
                        viewModel.saveMedication(
                            existingId = existingId,
                            name = name,
                            dosage = dosage,
                            instructions = instructions,
                            colorHex = colorHex,
                            repeatIntervalMinutes = repeatMinutes,
                            isActive = isActive,
                            schedules = schedules,
                            onSaved = { navController.popBackStack() }
                        )
                    },
                    onBack = { navController.popBackStack() }
                )
            }

            composable(
                route = ROUTE_EDIT_MED,
                arguments = listOf(navArgument("medId") { type = NavType.LongType })
            ) { entry ->
                val medId = entry.arguments?.getLong("medId")
                AddEditMedicationScreen(
                    medicationId = medId,
                    defaultRepeatMinutes = settings.defaultRepeatIntervalMinutes,
                    pbsCatalogCount = pbsMetadata.itemCount,
                    loadMedication = viewModel::loadMedication,
                    searchPbsMedications = viewModel::searchPbsMedications,
                    getPbsStrengths = viewModel::getPbsStrengths,
                    onSave = { existingId, name, dosage, instructions, colorHex, repeatMinutes, isActive, schedules ->
                        viewModel.saveMedication(
                            existingId = existingId,
                            name = name,
                            dosage = dosage,
                            instructions = instructions,
                            colorHex = colorHex,
                            repeatIntervalMinutes = repeatMinutes,
                            isActive = isActive,
                            schedules = schedules,
                            onSaved = { navController.popBackStack() }
                        )
                    },
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}
