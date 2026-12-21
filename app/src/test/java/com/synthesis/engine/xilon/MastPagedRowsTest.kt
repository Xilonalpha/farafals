package com.synthesis.engine.xilon

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class MastPagedRowsTest {
    private fun response(page: Int, pages: Int, total: Int, vararg ids: Int): JsonObject =
        JsonParser.parseString("""{"status":"COMPLETE","data":[
            ${ids.joinToString(",") { """{"obsid":$it}""" }}],
            "paging":{"page":$page,"pageSize":2,"pagesFiltered":$pages,"rows":${ids.size},"rowsFiltered":$total}}""").asJsonObject

    @Test fun followsReportedPagesAndPreservesRequest() = runBlocking {
        val queried = mutableListOf<Int>()
        val request = JsonParser.parseString("""{"page":1,"service":"Mast.Caom.Filtered"}""").asJsonObject
        val result = readMastPagedRows(request) {
            val page = JsonParser.parseString(it).asJsonObject["page"].asInt
            queried.add(page)
            if (page == 1) response(1,2,3,101,102) else response(2,2,3,103)
        }
        assertEquals(listOf(1,2), queried)
        assertTrue(result.complete)
        assertEquals(3,result.rows.size())
        assertEquals(1,request["page"].asInt)
    }

    @Test fun emptyResponseIsCompleteButFailureAndDuplicatesAreNot() = runBlocking {
        assertTrue(readMastPagedRows(JsonObject()) { response(1,0,0) }.complete)
        val failed = readMastPagedRows(JsonObject()) {
            if (JsonParser.parseString(it).asJsonObject["page"].asInt == 1) response(1,2,3,101,102)
            else throw java.io.IOException()
        }
        assertFalse(failed.complete)
        assertEquals(2,failed.rows.size())
        assertFalse(readMastPagedRows(JsonObject()) { response(1,2,3,101,101) }.complete)
        assertFalse(readMastPagedRows(JsonObject()) { JsonObject() }.complete)
    }

    @Test fun cancellationIsNotTreatedAsPartialNetworkResponse() = runBlocking {
        try {
            readMastPagedRows(JsonObject()) { throw CancellationException("test") }
            fail("Cancellation must escape")
        } catch (_: CancellationException) {
            Unit
        }
    }
}
