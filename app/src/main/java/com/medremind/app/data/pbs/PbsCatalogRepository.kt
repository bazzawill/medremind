package com.medremind.app.data.pbs

import android.util.Log
import com.medremind.app.data.local.AppPreferences
import com.medremind.app.data.local.PbsCatalogMetadata
import com.medremind.app.data.local.PbsMedicationDao
import com.medremind.app.data.local.PbsMedicationEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class PbsMedicationSuggestion(
    val displayTitle: String,
    val autofillName: String,
    val subtitle: String,
    val drugName: String,
    val brandName: String?,
    val isGeneric: Boolean,
    val route: String
)

sealed class PbsSyncUiState {
    data object Idle : PbsSyncUiState()
    data object Syncing : PbsSyncUiState()
    data class Success(val count: Int, val scheduleCode: String) : PbsSyncUiState()
    data class RateLimited(val retryAfterSeconds: Int?) : PbsSyncUiState()
    data class Error(val message: String) : PbsSyncUiState()
}

class PbsCatalogRepository(
    private val dao: PbsMedicationDao,
    private val apiClient: PbsApiClient,
    private val preferences: AppPreferences
) {
    private val syncMutex = Mutex()

    private val _syncState = MutableStateFlow<PbsSyncUiState>(PbsSyncUiState.Idle)
    val syncState: StateFlow<PbsSyncUiState> = _syncState.asStateFlow()

    val metadata: StateFlow<PbsCatalogMetadata> = preferences.pbsMetadata

    suspend fun syncIfStale(maxAgeDays: Long = DEFAULT_SYNC_INTERVAL_DAYS) {
        val currentMeta = preferences.pbsMetadata.value
        val dbCount = dao.count()
        val nowMillis = System.currentTimeMillis()
        val staleThresholdMillis = maxAgeDays * 86_400_000L
        val isStale = dbCount == 0 ||
            currentMeta.lastSyncedMillis == 0L ||
            (nowMillis - currentMeta.lastSyncedMillis) > staleThresholdMillis

        if (isStale) {
            forceSync()
        }
    }

    suspend fun forceSync(): PbsSyncUiState = syncMutex.withLock {
        _syncState.value = PbsSyncUiState.Syncing
        val state = when (val result = apiClient.fetchLatestCatalog()) {
            is PbsFetchResult.Success -> {
                val items = result.payload.items
                if (items.isNotEmpty()) {
                    dao.replaceAll(items)
                    preferences.updatePbsMetadata(
                        lastSyncedMillis = System.currentTimeMillis(),
                        scheduleCode = result.payload.scheduleCode,
                        itemCount = items.size
                    )
                    PbsSyncUiState.Success(
                        count = items.size,
                        scheduleCode = result.payload.scheduleCode
                    )
                } else {
                    PbsSyncUiState.Error("PBS API returned an empty catalog")
                }
            }
            is PbsFetchResult.RateLimited -> {
                Log.w(TAG, "PBS Public API rate limited (retry after ${result.retryAfterSeconds}s)")
                PbsSyncUiState.RateLimited(result.retryAfterSeconds)
            }
            is PbsFetchResult.Error -> {
                Log.w(TAG, "PBS sync failed: ${result.message}")
                PbsSyncUiState.Error(result.message)
            }
        }
        _syncState.value = state
        state
    }

    suspend fun searchSuggestions(query: String, maxResults: Int = 8): List<PbsMedicationSuggestion> {
        val trimmed = query.trim()
        if (trimmed.length < 2) return emptyList()
        val rawRows = dao.searchRaw(trimmed, limit = 150)
        return groupAndRankSuggestions(rawRows, trimmed, maxResults)
    }

    suspend fun getStrengthSuggestions(drugName: String, brandName: String?): List<String> {
        val exact = dao.getDistinctForms(drugName, brandName)
        if (exact.isNotEmpty() || brandName == null) return exact
        return dao.getDistinctForms(drugName, null)
    }

    companion object {
        private const val TAG = "PbsCatalogRepository"
        private const val DEFAULT_SYNC_INTERVAL_DAYS = 30L

        internal fun groupAndRankSuggestions(
            rows: List<PbsMedicationEntity>,
            query: String,
            maxResults: Int = 8
        ): List<PbsMedicationSuggestion> {
            val q = query.trim().lowercase()
            if (q.isEmpty() || rows.isEmpty()) return emptyList()

            val suggestions = mutableListOf<PbsMedicationSuggestion>()

            // 1. Generic entries grouped by drugName
            val byDrug = rows
                .filter { it.drugName.isNotBlank() }
                .groupBy { it.drugName.lowercase() }

            for ((_, drugRows) in byDrug) {
                val canonicalDrug = drugRows.first().drugName
                if (!canonicalDrug.lowercase().contains(q)) continue
                val forms = drugRows.map { it.liForm }.filter { it.isNotBlank() }.distinct()
                val route = drugRows.firstOrNull { it.route.isNotBlank() }?.route.orEmpty()
                val strengthText = formatStrengthCount(forms)
                suggestions.add(
                    PbsMedicationSuggestion(
                        displayTitle = canonicalDrug,
                        autofillName = canonicalDrug,
                        subtitle = if (strengthText.isNotEmpty()) "Generic • $strengthText" else "Generic",
                        drugName = canonicalDrug,
                        brandName = null,
                        isGeneric = true,
                        route = route
                    )
                )
            }

            // 2. Brand entries grouped by (brandName, drugName)
            val byBrandAndDrug = rows
                .filter { it.brandName.isNotBlank() }
                .groupBy { "${it.brandName.lowercase()}|${it.drugName.lowercase()}" }

            for ((_, brandRows) in byBrandAndDrug) {
                val first = brandRows.first()
                val brand = first.brandName
                val drug = first.drugName
                // Skip duplicate when brand name is identical to generic name
                if (brand.equals(drug, ignoreCase = true)) continue

                val forms = brandRows.map { it.liForm }.filter { it.isNotBlank() }.distinct()
                val route = brandRows.firstOrNull { it.route.isNotBlank() }?.route.orEmpty()
                val strengthText = formatStrengthCount(forms)
                val autofill = if (drug.isNotBlank()) "$brand ($drug)" else brand
                val subtitle = buildString {
                    if (drug.isNotBlank()) append(drug)
                    if (strengthText.isNotEmpty()) {
                        if (isNotEmpty()) append(" • ")
                        append(strengthText)
                    }
                }
                suggestions.add(
                    PbsMedicationSuggestion(
                        displayTitle = brand,
                        autofillName = autofill,
                        subtitle = subtitle,
                        drugName = drug.ifBlank { brand },
                        brandName = brand,
                        isGeneric = false,
                        route = route
                    )
                )
            }

            return suggestions
                .sortedWith(
                    compareBy<PbsMedicationSuggestion> { suggestion ->
                        val titleLower = suggestion.displayTitle.lowercase()
                        when {
                            titleLower == q -> 0
                            titleLower.startsWith(q) && suggestion.isGeneric -> 1
                            titleLower.startsWith(q) -> 2
                            suggestion.isGeneric -> 3
                            else -> 4
                        }
                    }.thenBy { it.displayTitle.lowercase() }
                )
                .take(maxResults)
        }

        private fun formatStrengthCount(forms: List<String>): String = when (forms.size) {
            0 -> ""
            1 -> forms.first()
            else -> "${forms.size} strengths"
        }
    }
}
