package com.medremind.app.data.pbs

import com.medremind.app.BuildConfig
import com.medremind.app.data.local.PbsMedicationEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URL
import java.util.zip.GZIPInputStream
import javax.net.ssl.HttpsURLConnection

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

class PbsApiClient(
    private val subscriptionKey: String = BuildConfig.PBS_PUBLIC_SUBSCRIPTION_KEY
) {

    suspend fun fetchLatestCatalog(): PbsFetchResult = withContext(Dispatchers.IO) {
        var connection: HttpsURLConnection? = null
        try {
            val url = URL(ITEMS_ENDPOINT_URL)
            if (!"https".equals(url.protocol, ignoreCase = true)) {
                return@withContext PbsFetchResult.Error("HTTPS is required for PBS API requests")
            }
            connection = (url.openConnection() as? HttpsURLConnection)
                ?: return@withContext PbsFetchResult.Error("HTTPS connection required")

            connection.apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("subscription-key", subscriptionKey)
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Accept-Encoding", "gzip")
                setRequestProperty("User-Agent", "MedRemind-Android/1.2")
            }

            val code = connection.responseCode
            if (code == 429) {
                val retryAfter = connection.getHeaderField("Retry-After")?.toIntOrNull()
                return@withContext PbsFetchResult.RateLimited(retryAfter)
            }
            if (code !in 200..299) {
                return@withContext PbsFetchResult.Error("PBS API returned HTTP $code")
            }

            val contentLength = connection.contentLengthLong
            if (contentLength > MAX_COMPRESSED_RESPONSE_BYTES) {
                return@withContext PbsFetchResult.Error("PBS API response exceeded maximum size")
            }

            val rawStream = connection.inputStream
            val stream = if ("gzip".equals(connection.contentEncoding, ignoreCase = true)) {
                GZIPInputStream(rawStream)
            } else {
                rawStream
            }

            val body = stream.use { readBoundedUtf8(it, MAX_DECOMPRESSED_RESPONSE_BYTES) }
            PbsFetchResult.Success(parseResponse(body))
        } catch (e: Exception) {
            PbsFetchResult.Error(e.message ?: "Network error contacting PBS API")
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        const val ITEMS_ENDPOINT_URL =
            "https://data-api.health.gov.au/pbs/api/v3/items" +
                "?get_latest_schedule_only=true" +
                "&fields=drug_name,brand_name,li_form,moa_preferred_term" +
                "&distinct=true" +
                "&limit=20000"

        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000
        internal const val MAX_COMPRESSED_RESPONSE_BYTES = 10L * 1024L * 1024L
        internal const val MAX_DECOMPRESSED_RESPONSE_BYTES = 20 * 1024 * 1024
        internal const val MAX_CATALOG_ITEMS = 30_000
        internal const val MAX_FIELD_LENGTH = 256

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        internal fun readBoundedUtf8(
            stream: InputStream,
            maxBytes: Int = MAX_DECOMPRESSED_RESPONSE_BYTES
        ): String {
            require(maxBytes > 0) { "maxBytes must be positive" }
            val output = ByteArrayOutputStream(minOf(maxBytes, 64 * 1024))
            val buffer = ByteArray(8 * 1024)
            var totalBytes = 0
            while (true) {
                val read = stream.read(buffer)
                if (read == -1) break
                totalBytes += read
                if (totalBytes > maxBytes) {
                    throw IOException("PBS API response exceeded maximum allowed size ($maxBytes bytes)")
                }
                output.write(buffer, 0, read)
            }
            return output.toByteArray().toString(Charsets.UTF_8)
        }

        internal fun parseResponse(rawJson: String): PbsFetchPayload {
            val parsed = json.decodeFromString<PbsItemsResponse>(rawJson)
            val scheduleCode = parsed.meta?.filterParams?.scheduleCode?.firstOrNull()
                ?.trim()
                ?.take(32)
                .orEmpty()
            val entities = parsed.data
                .asSequence()
                .take(MAX_CATALOG_ITEMS)
                .mapNotNull { row ->
                    val drug = row.drugName?.trim()?.take(MAX_FIELD_LENGTH).orEmpty()
                    val brand = row.brandName?.trim()?.take(MAX_FIELD_LENGTH).orEmpty()
                    if (drug.isEmpty() && brand.isEmpty()) return@mapNotNull null
                    PbsMedicationEntity(
                        drugName = drug,
                        brandName = brand,
                        liForm = row.liForm?.trim()?.take(MAX_FIELD_LENGTH).orEmpty(),
                        route = row.route?.trim()?.take(MAX_FIELD_LENGTH).orEmpty()
                    )
                }
                .toList()
            return PbsFetchPayload(
                scheduleCode = scheduleCode,
                items = entities
            )
        }
    }
}
