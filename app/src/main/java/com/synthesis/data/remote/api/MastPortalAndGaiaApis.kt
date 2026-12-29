package com.synthesis.data.remote.api

import com.google.gson.JsonObject
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import java.time.Instant
import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

interface GaiaApi {
    @GET("tap/sync")
    suspend fun queryGaiaTap(
        @Query("REQUEST") request: String = "doQuery",
        @Query("LANG") lang: String = "ADQL",
        @Query("FORMAT") format: String = "json",
        @Query("QUERY") query: String
    ): JsonObject

    @GET("tap/coneSearch")
    suspend fun coneSearch(
        @Query("ra") ra: Double,
        @Query("dec") dec: Double,
        @Query("sr") sr: Double,
        @Query("maxRec") maxRec: Int = 5
    ): JsonObject
}

interface MastPortalApi {
    @GET("api/v0/invoke")
    suspend fun invokePortalQuery(
        @Query("request") requestJson: String
    ): JsonObject

    @FormUrlEncoded
    @POST("api/v0/invoke")
    suspend fun invokeService(
        @Field("request") payload: String
    ): JsonObject
}

/** A server's Retry-After is a lower bound, never a request to retry earlier. */
internal fun gaiaRetryAfterMillis(raw: String?, now: Instant): Long? {
    val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (value.all { it in '0'..'9' }) {
        return value.toLongOrNull()?.let { if (it > Long.MAX_VALUE / 1000L) Long.MAX_VALUE else it * 1000L } ?: Long.MAX_VALUE
    }
    return runCatching {
        val d = Duration.between(now, ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant())
        if (d.isNegative || d.isZero) 0L else runCatching {
            Math.addExact(d.toMillis(), if (d.nano % 1_000_000 == 0) 0L else 1L)
        }.getOrDefault(Long.MAX_VALUE)
    }.getOrNull()
}

private fun gaiaElapsedClock(): () -> Long {
    val origin = System.nanoTime()
    return { (System.nanoTime() - origin) / 1_000_000L }
}

/** One host-wide, cancellable retry policy for the injected ESA client.
 * A long cooldown survives a failed operation in this process, including DR4→DR3 retry.
 * On budget exhaustion the real HTTP failure propagates; no empty catalogue is manufactured.
 */
internal class GaiaTapRetry(
    private val now: () -> Instant = Instant::now,
    private val elapsed: () -> Long = gaiaElapsedClock(),
    private val sleep: suspend (Long) -> Unit = { delay(it) },
    private val budgetMs: Long = 120_000L
) {
    private val lock = Mutex()
    private var holdUntil = 0L
    private var lastThrottle: HttpException? = null

    suspend fun <T> call(operation: suspend () -> T): T = lock.withLock {
        val started = elapsed()
        var retries = 0
        while (retries <= 4) {
            val current = elapsed()
            val remainingBudget = (budgetMs - (current - started)).coerceAtLeast(0L)
            val pending = (holdUntil - current).coerceAtLeast(0L)
            if (pending > remainingBudget) throw checkNotNull(lastThrottle)
            if (pending > 0L) sleep(pending)
            try {
                val result = operation()
                lastThrottle = null
                holdUntil = 0L
                return@withLock result
            } catch (e: HttpException) {
                if (e.code() != 429 && e.code() != 503) throw e
                lastThrottle = e
                val backoff = 2_000L shl retries.coerceAtMost(4)
                val server = gaiaRetryAfterMillis(e.response()?.headers()?.get("Retry-After"), now()) ?: 0L
                val wait = maxOf(backoff, server)
                val at = elapsed().coerceAtLeast(0L)
                holdUntil = if (wait > Long.MAX_VALUE - at) Long.MAX_VALUE else at + wait
                if (retries >= 4) throw e
                retries++
            }
        }
        throw checkNotNull(lastThrottle)
    }
}

internal class RetryingGaiaApi(
    private val original: GaiaApi,
    private val retry: GaiaTapRetry = GaiaTapRetry()
) : GaiaApi by original {
    override suspend fun queryGaiaTap(request: String, lang: String, format: String, query: String): JsonObject =
        retry.call { original.queryGaiaTap(request, lang, format, query) }
    override suspend fun coneSearch(ra: Double, dec: Double, sr: Double, maxRec: Int): JsonObject =
        retry.call { original.coneSearch(ra, dec, sr, maxRec) }
}
