package com.synthesis.data.repository.terra

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.google.gson.JsonObject
import com.synthesis.data.remote.api.NasaEonetApi
import com.synthesis.data.remote.api.NoaaSwpcApi
import com.synthesis.data.remote.api.OpenMeteoMarineApi
import com.synthesis.data.remote.api.UsgsApi
import com.synthesis.domain.model.terra.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton

// No active Internet transport: return truthful cached/unavailable state immediately.
// If capabilities cannot be read, keep the normal request path.
private fun terraTransportMayHaveInternet(context: Context): Boolean = kotlin.runCatching {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    if (manager == null) true
    else manager.activeNetwork?.let { manager.getNetworkCapabilities(it) }
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
}.getOrDefault(true)

@Singleton
class TerraTelemetryRepository internal constructor(
    private val usgs: UsgsApi,
    private val noaa: NoaaSwpcApi,
    private val eonet: NasaEonetApi,
    private val marine: OpenMeteoMarineApi,
    private val store: TerraFeedFiles,
    private val mayHaveInternet: () -> Boolean = { true }
) {
    @Inject constructor(usgs: UsgsApi,noaa: NoaaSwpcApi,eonet: NasaEonetApi,marine: OpenMeteoMarineApi,
        @ApplicationContext context: Context) : this(usgs,noaa,eonet,marine,
        TerraFeedFiles(File(context.filesDir,"verified-terra-v1")),
        { terraTransportMayHaveInternet(context) })

    private val refreshLock=Mutex()

    suspend fun readCached(): TerraFeedBatch = withContext(Dispatchers.IO) {
        val n=Instant.now()
        fun <T:Any> item(key:String,type:Class<T>): TerraFeed<T> =
            store.read(key,type,n) ?: TerraFeed(null,TerraFeedOrigin.UNAVAILABLE)
        TerraFeedBatch(item("usgs",TerraUsgsWindow::class.java),item("eonet",TerraEonetWindow::class.java),
            item("kp",TerraTimedScalar::class.java),item("plasma",TerraTimedScalar::class.java),
            item("bulletins",TerraAlertListing::class.java))
    }

    suspend fun refresh(): TerraFeedBatch = withContext(Dispatchers.IO) {
        if (!mayHaveInternet()) return@withContext readCached()
        refreshLock.withLock {
            if (!mayHaveInternet()) return@withLock readCached()
            coroutineScope {
                val now=Instant.now()
                val a=async { fetch("usgs",TerraUsgsWindow::class.java,now) { fetchUsgs(now) } }
                val b=async { fetch("eonet",TerraEonetWindow::class.java,now) {
                    val day=now.atOffset(ZoneOffset.UTC).toLocalDate()
                    val from=day.minusDays(29).toString()
                    val to=day.toString()
                    parseTerraEonet(eonet.getTerraEvents("all",from,to),from,to)
                } }
                val c=async { fetch("kp",TerraTimedScalar::class.java,now,
                    { recentEnough(it.observedAtUtc,now,Duration.ofHours(8)) }) {
                    checkNotNull(parseTerraKp(noaa.getPlanetaryKpIndex(),now)) { "No valid reported Kp" }
                } }
                val d=async { fetch("plasma",TerraTimedScalar::class.java,now,
                    { recentEnough(it.observedAtUtc,now,Duration.ofMinutes(30)) }) {
                    checkNotNull(parseTerraWind(noaa.getRtswSolarWind(),now)) { "No valid primary RTSW spacecraft record" }
                } }
                val e=async { fetch("bulletins",TerraAlertListing::class.java,now) {
                    parseTerraBulletins(noaa.getSpaceWeatherAlerts(),now)
                } }
                TerraFeedBatch(a.await(),b.await(),c.await(),d.await(),e.await())
            }
        }
    }

    private suspend fun fetchUsgs(now: Instant): TerraUsgsWindow {
        val to=now.truncatedTo(ChronoUnit.SECONDS)
        val from=to.minus(30,ChronoUnit.DAYS)
        fun count(root: JsonObject): Int = root["count"].number()?.takeIf {
            it>=0 && it<=20_000 && it==it.toInt().toDouble()
        }?.toInt() ?: error("USGS scoped count invalid")
        val minimumMagnitude=4.5
        val n=count(usgs.getTerraEarthquakeCount(from.toString(),to.toString(),minimumMagnitude))
        val window=collectTerraUsgsWindow(from,to,n,requiredMinimumMagnitude=minimumMagnitude) { offset,limit ->
            parseTerraUsgsPage(usgs.getTerraEarthquakePage(from.toString(),to.toString(),minimumMagnitude,limit,offset))
        }
        check(n==count(usgs.getTerraEarthquakeCount(from.toString(),to.toString(),minimumMagnitude))) { "USGS catalog changed during request" }
        return window
    }

    suspend fun marineAt(lat:Double,lon:Double): TerraMarineSample? = withContext(Dispatchers.IO) {
        if (!mayHaveInternet() || lat !in -90.0..90.0 || lon !in -180.0..180.0) return@withContext null
        try {
            parseTerraMarine(marine.getMarineConditions(latitude=lat,longitude=lon),lat,lon,Instant.now())
        } catch(e: CancellationException) { throw e }
        catch(_: Exception) { null }
    }

    private suspend fun <T:Any> fetch(
        key:String,type:Class<T>,now:Instant, isFresh:(T)->Boolean={true}, load:suspend () -> T
    ): TerraFeed<T> {
        try {
            val value=load()
            if (isFresh(value)) {
                val retrieved=Instant.now()
                // Persistence failure must not invalidate an otherwise verified online result.
                runCatching { store.write(key,value,retrieved) }
                return TerraFeed(value,TerraFeedOrigin.LIVE,retrieved.toString())
            }
            // A successful HTTP transfer of an old measurement is still not live telemetry.
            store.read(key,type,now)?.let { return it }
            val acquired=Instant.now()
            val saved=runCatching { store.write(key,value,acquired) }.isSuccess
            return if(saved) TerraFeed(value,TerraFeedOrigin.CACHE,acquired.toString())
                else TerraFeed(null,TerraFeedOrigin.UNAVAILABLE)
        } catch(e: CancellationException) { throw e }
        catch(_: Exception) { return store.read(key,type,now) ?: TerraFeed(null,TerraFeedOrigin.UNAVAILABLE) }
    }
}
