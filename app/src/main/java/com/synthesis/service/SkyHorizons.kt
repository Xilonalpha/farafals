package com.synthesis.service

import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import retrofit2.http.GET
import retrofit2.http.Query
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

interface SkyHorizonsApi {
    // One observer epoch. Quantity 2 is apparent RA/Dec of date, 20 is range/range rate.
    @GET("horizons.api?format=json&MAKE_EPHEM=YES&OBJ_DATA=NO&EPHEM_TYPE=OBSERVER&CENTER=500%40399&TLIST_TYPE=JD&TIME_TYPE=UT&CAL_FORMAT=JD&ANG_FORMAT=DEG&CSV_FORMAT=YES&QUANTITIES=%272%2C20%27&RANGE_UNITS=AU")
    suspend fun observer(@Query("COMMAND") body: String, @Query("TLIST") jd: String): JsonObject
}

data class SkyPosition(val epoch: Long, val ra: Double, val dec: Double, val au: Double) {
    fun current(time: Long) = time in (epoch - 1000)..(epoch + 300_000)

    companion object {
        fun jd(time: Long) = 2440587.5 + time / 86400000.0

        fun parse(result: String, body: Int, epoch: Long): SkyPosition? {
            val name = when (body) {
                499 -> "Mars"
                599 -> "Jupiter"
                else -> return null
            }
            val lines = result.lines().map { it.trim() }
            fun matches(label: String, target: String) = lines.singleOrNull { it.startsWith(label) }
                ?.removePrefix(label)?.trim()?.substringBefore('{')?.trim() == target
            if (!matches("Target body name:", "$name ($body)") ||
                !matches("Center body name:", "Earth (399)") ||
                !matches("Center-site name:", "GEOCENTRIC")) return null
            val start = lines.indexOf("\$\$SOE")
            if (start < 1 || lines.indexOf("\$\$EOE") != start + 2) return null
            val header = lines.take(start).lastOrNull { it.startsWith("Date") && it.contains("JDUT") }
                ?.split(',')?.map { it.trim() } ?: return null
            if (header.size < 7 || !header[3].contains("R.A.") || !header[3].contains("app") ||
                !header[4].contains("DEC", true) || header[5] != "delta" || header[6] != "deldot") return null
            val fields = lines[start+1].split(',').map { it.trim() }
            if (fields.size < 7) return null
            val date = fields[0].toDoubleOrNull() ?: return null
            val ra = fields[3].toDoubleOrNull() ?: return null
            val dec = fields[4].toDoubleOrNull() ?: return null
            val au = fields[5].toDoubleOrNull() ?: return null
            if (!date.isFinite() || abs(date - jd(epoch)) > 1.0 / 86400 ||
                !(ra >= 0 && ra < 360) || dec !in -90.0..90.0 || !au.isFinite() || au <= 0) return null
            return SkyPosition(epoch, ra, dec, au)
        }
    }
}

@Singleton
class SkyHorizons @Inject constructor(private val api: SkyHorizonsApi) {
    private val lock = Mutex()
    private var lastAttempt: Long? = null
    private var cache = emptyMap<String, SkyPosition>()

    suspend fun refresh(): Map<String, SkyPosition> = lock.withLock {
        val epoch = System.currentTimeMillis()
        if (lastAttempt?.let { epoch - it in 0L until 120_000L } == true)
            return@withLock cache.filterValues { it.current(epoch) }
        lastAttempt = epoch
        val updated = cache.filterValues { it.current(epoch) }.toMutableMap()
        // Serialize requests per JPL API policy. Never transmit observer coordinates.
        for ((key, body) in mapOf("mars_perseverance" to 499, "jupiter_europa" to 599)) {
            try {
                val json = api.observer(body.toString(), SkyPosition.jd(epoch).toString())
                if (json.has("error")) continue
                val result = json.get("result")?.asString ?: continue
                SkyPosition.parse(result, body, epoch)?.let { updated[key] = it }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Expired values are discarded at projection time even after network loss.
            }
        }
        cache = updated.toMap()
        cache
    }
}
