package com.medremind.app.data.pbs

import com.medremind.app.data.local.PbsMedicationEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.GZIPInputStream

@Serializable
internal data class PbsItemsResponse(
    @SerialName("_meta")
    val meta: PbsResponseMeta? = null,
    val data: List<PbsRawItem> = emptyList()
)

@Serializable
internal data class PbsResponseMeta(
    @SerialName("total_records")
    val totalRecords: Int = 0,
    @SerialName("filter_params")
    val filterParams: PbsFilterParams? = null
)

@Serializable
internal data class PbsFilterParams(
    @SerialName("schedule_code")
    val scheduleCode: List<String>? = null
)

@Serializable
internal data class PbsRawItem(
    @SerialName("drug_name")
    val drugName: String? = null,
    @SerialName("brand_name")
    val brandName: String? = null,
    @SerialName("li_form")
    val liForm: String? = null,
    @SerialName("moa_preferred_term")
    val route: String? = null
)

data class PbsFetchPayload(
    val scheduleCode: String,
    val items: List<PbsMedicationEntity>
)

sealed class PbsFetchResult {
    data class Success(val payload: PbsFetchPayload) : PbsFetchResult()
    data class RateLimited(val retryAfterSeconds: Int?) : PbsFetchResult()
    data class Error(val message: String) : PbsFetchResult()
}

class PbsApiClient {

    suspend fun fetchLatestCatalog(): PbsFetchResult = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val url = URL(ITEMS_ENDPOINT_URL)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("subscription-key", PUBLIC_SUBSCRIPTION_KEY)
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Accept-Encoding", "gzip")
                setRequestProperty("User-Agent", "MedRemind-Android/1.0")
            }

            val code = connection.responseCode
            if (code == 429) {
                val retryAfter = connection.getHeaderField("Retry-After")?.toIntOrNull()
                return@withContext PbsFetchResult.RateLimited(retryAfter)
            }
            if (code !in 200..299) {
                return@withContext PbsFetchResult.Error("PBS API returned HTTP $code")
            }

            val rawStream = connection.inputStream
            val stream = if ("gzip".equals(connection.contentEncoding, ignoreCase = true)) {
                GZIPInputStream(rawStream)
            } else {
                rawStream
            }

            val body = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use {
                it.readText()
            }

            PbsFetchResult.Success(parseResponse(body))
        } catch (e: Exception) {
            PbsFetchResult.Error(e.message ?: "Network error contacting PBS API")
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        // Official public PBS API v3 subscription key from the Australian Dept. of Health API Catalogue
        const val PUBLIC_SUBSCRIPTION_KEY = "2384af7c667342ceb5a736fe29f1dc6b"
        const val ITEMS_ENDPOINT_URL =
            "https://data-api.health.gov.au/pbs/api/v3/items" +
                "?get_latest_schedule_only=true" +
                "&fields=drug_name,brand_name,li_form,moa_preferred_term" +
                "&distinct=true" +
                "&limit=20000"

        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        internal fun parseResponse(rawJson: String): PbsFetchPayload {
            val parsed = json.decodeFromString<PbsItemsResponse>(rawJson)
            val scheduleCode = parsed.meta?.filterParams?.scheduleCode?.firstOrNull().orEmpty()
            val entities = parsed.data.mapNotNull { row ->
                val drug = row.drugName?.trim().orEmpty()
                val brand = row.brandName?.trim().orEmpty()
                if (drug.isEmpty() && brand.isEmpty()) return@mapNotNull null
                PbsMedicationEntity(
                    drugName = drug,
                    brandName = brand,
                    liForm = row.liForm?.trim().orEmpty(),
                    route = row.route?.trim().orEmpty()
                )
            }
            return PbsFetchPayload(
                scheduleCode = scheduleCode,
                items = entities
            )
        }
    }
}
