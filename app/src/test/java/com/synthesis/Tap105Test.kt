package com.synthesis

import com.google.gson.JsonParser
import com.synthesis.data.remote.api.GaiaTapRetry
import com.synthesis.data.remote.api.gaiaRetryAfterMillis
import kotlinx.coroutines.runBlocking
import java.time.Instant
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import com.synthesis.data.remote.api.hasTapProbeRow
import com.synthesis.data.remote.api.requireTapRows
import org.junit.Assert.*
import org.junit.Test

class Tap105Test {
    private fun json(s: String) = JsonParser.parseString(s).asJsonObject
    @Test fun probeRequiresActualRow() {
        assertTrue(json("""{"metadata":[{"name":"TIC"}],"data":[[123]]}""").hasTapProbeRow())
        assertFalse(json("""{"metadata":[{"name":"TIC"}],"data":[]}""").hasTapProbeRow())
        assertFalse(json("""{"metadata":[{"name":"TIC"}],"data":[[null]]}""").hasTapProbeRow())
    }
    @Test fun malformedResponsesRejected() {
        for (s in listOf("""{"error":"failed"}""", """{"data":[]}""", """{"metadata":[{}],"data":[[]]}""")) {
            assertTrue(runCatching { json(s).requireTapRows() }.isFailure)
        }
    }
    @Test fun positionalColumnsMustMatchNamesAndOrder() {
        val expected = listOf("source_id", "ra", "dec")
        val valid = json("""{"metadata":[{"name":"SOURCE_ID"},{"name":"ra"},{"name":"DEC"}],"data":[[1,10,20]]}""")
        assertEquals(1, valid.requireTapRows(expected).size())
        for (invalid in listOf(
            """{"metadata":[{"name":"source_id"},{"name":"dec"},{"name":"ra"}],"data":[[1,20,10]]}""",
            """{"metadata":[{"name":"source_id"},{},{"name":"dec"}],"data":[[1,10,20]]}""",
            """{"metadata":[{"name":"source_id"},{"name":null},{"name":"dec"}],"data":[[1,10,20]]}""",
            """{"metadata":[{"name":"source_id"},{"name":123},{"name":"dec"}],"data":[[1,10,20]]}""",
            """{"metadata":[{"name":"source_id"},{"name":"ra"},{"name":"ra"}],"data":[]}"""
        )) {
            assertThrows(IllegalArgumentException::class.java) { json(invalid).requireTapRows(expected) }
        }
        assertEquals(0, json("""{"metadata":[{"name":"SOURCE_ID"},{"name":"ra"},{"name":"dec"}],"data":[]}""")
            .requireTapRows(expected).size())
    }

    private fun throttle(header: String? = null, status: Int = 429): HttpException {
        val raw = okhttp3.Response.Builder().request(okhttp3.Request.Builder().url("https://gea.esac.esa.int/tap-server/tap/sync").build())
            .protocol(okhttp3.Protocol.HTTP_1_1).code(status).message("fixture")
        if (header != null) raw.header("Retry-After", header)
        return HttpException(retrofit2.Response.error<com.google.gson.JsonObject>("test".toResponseBody(), raw.build()))
    }

    @Test fun gaiaRetryAfterDeltaDateAndOverflow() {
        val now = Instant.parse("2026-12-23T00:00:00Z")
        assertEquals(9000L, gaiaRetryAfterMillis("9", now) ?: -1L)
        assertEquals(9000L, gaiaRetryAfterMillis("Wed, 23 Dec 2026 00:00:09 GMT", now) ?: -1L)
        assertEquals(0L, gaiaRetryAfterMillis("Wed, 23 Dec 2026 00:00:00 GMT", now) ?: -1L)
        assertEquals(1L, gaiaRetryAfterMillis("Wed, 23 Dec 2026 00:00:01 GMT", now.plusNanos(999_999_999)) ?: -1L)
        assertEquals(Long.MAX_VALUE, gaiaRetryAfterMillis("999999999999999999999", now) ?: -1L)
        assertNull(gaiaRetryAfterMillis("invalid", now))
    }

    @Test fun gaiaRetriesSameOperationRespectingBackoffAndServerDate() = runBlocking {
        var elapsed = 0L
        val waits = mutableListOf<Long>()
        val retry = GaiaTapRetry(now = { Instant.EPOCH.plusMillis(elapsed) }, elapsed = { elapsed }, sleep = { waits += it; elapsed += it })
        var calls = 0
        val result = retry.call { when(calls++) {
            0 -> throw throttle("3")
            1 -> throw throttle()
            else -> json("""{"metadata":[{"name":"source_id"}],"data":[[5284517766615850752]]}""")
        } }
        assertEquals(listOf(3000L,4000L), waits)
        assertEquals(3,calls)
        assertEquals("5284517766615850752",result.requireTapRows(listOf("source_id"))[0].asJsonArray[0].asString)
    }

    @Test fun gaiaLongRetryAfterDoesNotImmediatelyRetryAnotherRelease() = runBlocking {
        var elapsed = 0L
        val waits = mutableListOf<Long>()
        val retry = GaiaTapRetry(elapsed = { elapsed }, sleep = { waits += it; elapsed += it }, budgetMs = 10_000L)
        var calls = 0
        assertTrue(runCatching { retry.call { calls++; throw throttle("90") } }.isFailure)
        assertTrue(runCatching { retry.call { calls++; "DR3" } }.isFailure)
        assertEquals(1,calls); assertTrue(waits.isEmpty())
        elapsed += 90_000L
        assertEquals("DR3",retry.call { calls++; "DR3" }); assertEquals(2,calls)
    }

    @Test fun gaiaPermanentErrorsAreNotRetried() = runBlocking {
        val retry = GaiaTapRetry(elapsed = { 0L }, sleep = { error("should not wait") })
        var calls = 0
        assertTrue(runCatching { retry.call { calls++; throw throttle(status=400) } }.isFailure)
        assertEquals(1,calls)
    }

    @Test fun gaiaRetryLimitAndCancellationAreNotSuccess() = runBlocking {
        var elapsed = 0L
        val waits = mutableListOf<Long>()
        val retry = GaiaTapRetry(elapsed = { elapsed }, sleep = { waits += it; elapsed += it })
        var calls = 0
        assertTrue(runCatching { retry.call { calls++; throw throttle(status=503) } }.isFailure)
        assertEquals(5,calls)
        assertEquals(listOf(2000L,4000L,8000L,16000L),waits)
        val cancelled = GaiaTapRetry(elapsed = { 0L }, sleep = { throw kotlinx.coroutines.CancellationException("test") })
        calls = 0
        val result = runCatching { cancelled.call { calls++; throw throttle() } }
        assertTrue(result.exceptionOrNull() is kotlinx.coroutines.CancellationException)
        assertEquals(1,calls)
    }
}
