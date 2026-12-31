package com.medremind.app.data.pbs

import com.medremind.app.data.local.PbsMedicationEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException

class PbsApiClientTest {

    @Test
    fun parseResponse_extractsScheduleCodeAndDistinctMedicationItems() {
        val sampleJson = """
            {
              "_meta": {
                "total_records": 3,
                "filter_params": {
                  "schedule_code": ["4754"]
                }
              },
              "data": [
                {
                  "drug_name": "Metformin",
                  "brand_name": "Diabex",
                  "li_form": "Tablet 500 mg",
                  "moa_preferred_term": "Oral"
                },
                {
                  "drug_name": "Rifaximin",
                  "brand_name": "Xifaxan",
                  "li_form": "Tablet 550 mg",
                  "moa_preferred_term": "Oral"
                },
                {
                  "drug_name": null,
                  "brand_name": null,
                  "li_form": "Ignored empty row",
                  "moa_preferred_term": null
                }
              ]
            }
        """.trimIndent()

        val payload = PbsApiClient.parseResponse(sampleJson)
        assertEquals("4754", payload.scheduleCode)
        assertEquals(2, payload.items.size)

        assertEquals("Metformin", payload.items[0].drugName)
        assertEquals("Diabex", payload.items[0].brandName)
        assertEquals("Tablet 500 mg", payload.items[0].liForm)
        assertEquals("Oral", payload.items[0].route)
    }

    @Test
    fun readBoundedUtf8_throwsIoExceptionWhenStreamExceedsLimit() {
        val withinLimit = ByteArrayInputStream("hello-pbs".toByteArray(Charsets.UTF_8))
        assertEquals("hello-pbs", PbsApiClient.readBoundedUtf8(withinLimit, maxBytes = 16))

        val oversized = ByteArrayInputStream(ByteArray(128) { 'A'.code.toByte() })
        assertThrows(IOException::class.java) {
            PbsApiClient.readBoundedUtf8(oversized, maxBytes = 64)
        }
    }

    @Test
    fun parseResponse_truncatesOversizedFieldsCleanly() {
        val longDrug = "D".repeat(400)
        val longForm = "F".repeat(400)
        val longSchedule = "S".repeat(80)
        val json = """
            {
              "_meta": {
                "filter_params": {
                  "schedule_code": ["$longSchedule"]
                }
              },
              "data": [
                {
                  "drug_name": "$longDrug",
                  "brand_name": "Brand",
                  "li_form": "$longForm",
                  "moa_preferred_term": "Oral"
                }
              ]
            }
        """.trimIndent()

        val payload = PbsApiClient.parseResponse(json)
        assertEquals(32, payload.scheduleCode.length)
        assertEquals(PbsApiClient.MAX_FIELD_LENGTH, payload.items[0].drugName.length)
        assertEquals(PbsApiClient.MAX_FIELD_LENGTH, payload.items[0].liForm.length)
    }

    @Test
    fun groupAndRankSuggestions_returnsGenericFirstForGenericQueryAndFormatsBrandWithGeneric() {
        val rows = listOf(
            PbsMedicationEntity(1, "Metformin", "Diabex", "Tablet 500 mg", "Oral"),
            PbsMedicationEntity(2, "Metformin", "Diabex", "Tablet 1 g", "Oral"),
            PbsMedicationEntity(3, "Metformin", "Diaformin", "Tablet 500 mg", "Oral"),
            PbsMedicationEntity(4, "Metformin", "Diaformin", "Tablet 850 mg", "Oral"),
            PbsMedicationEntity(5, "Metformin", "Metformin", "Tablet 500 mg", "Oral")
        )

        val genericQuery = PbsCatalogRepository.groupAndRankSuggestions(rows, "metfor")
        // Generic "Metformin" first, brand duplicates with same name as generic excluded
        assertEquals("Metformin", genericQuery[0].displayTitle)
        assertEquals("Metformin", genericQuery[0].autofillName)
        assertTrue(genericQuery[0].isGeneric)
        assertNull(genericQuery[0].brandName)
        assertTrue(genericQuery[0].subtitle.contains("3 strengths"))

        val brandQuery = PbsCatalogRepository.groupAndRankSuggestions(rows, "diab")
        assertEquals("Diabex", brandQuery[0].displayTitle)
        assertEquals("Diabex (Metformin)", brandQuery[0].autofillName)
        assertFalse(brandQuery[0].isGeneric)
        assertEquals("Diabex", brandQuery[0].brandName)
        assertEquals("Metformin • 2 strengths", brandQuery[0].subtitle)
    }
}
