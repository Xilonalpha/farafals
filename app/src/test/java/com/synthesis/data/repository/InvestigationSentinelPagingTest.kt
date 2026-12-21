package com.synthesis.data.repository

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import java.net.URLEncoder
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class InvestigationSentinelPagingTest {
    private val filter = sentinelScope(41.9028, 12.4964, Instant.parse("2024-01-01T00:00:00Z"),
        Instant.parse("2024-01-08T00:00:00Z"))
    private fun next(skip: Int, host: String = "catalogue.dataspace.copernicus.eu"): String =
        "https://$host/odata/v1/Products?%24filter=${URLEncoder.encode(filter, "UTF-8")}&%24orderby=ContentDate%2FStart+asc%2CId+asc&%24top=2&%24skip=$skip&%24count=true"

    @Test fun followsValidatedOffsetOnlyAndRechecksCount() = runBlocking {
        val offsets = mutableListOf<Int>()
        val rows = readInvestigationSentinel(filter, 2) { skip, limit ->
            offsets.add(skip)
            JsonObject().apply {
                addProperty("@odata.count", 4)
                add("value", JsonArray().apply {
                    for (n in skip until minOf(skip + limit, 4)) add(JsonObject().apply { addProperty("Id", "id$n") })
                })
                if (skip == 0 && limit == 2) addProperty("@odata.nextLink", next(2))
                if (skip == 2) addProperty("@odata.nextLink", next(4))
            }
        }
        assertEquals(4, rows.size)
        assertEquals(listOf(0, 2, 4, 0), offsets)
    }

    @Test fun refusesForeignRouteChangedScopeAndNonAdvancingPage() {
        assertThrows(IllegalArgumentException::class.java) { validateSentinelContinuation(next(2, "example.org"), filter, 2, 2) }
        assertThrows(IllegalArgumentException::class.java) { validateSentinelContinuation(next(0), filter, 2, 2) }
        assertThrows(IllegalArgumentException::class.java) { validateSentinelContinuation(next(2), "$filter and false", 2, 2) }
    }
}
