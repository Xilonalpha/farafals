package com.synthesis.data.repository.terra

import com.google.gson.GsonBuilder
import com.synthesis.data.remote.api.*
import com.synthesis.domain.model.terra.TerraFeedOrigin
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Verifies the production Retrofit interfaces/repository, excluding only Android DI acceptance. */
fun main(args:Array<String>)=runBlocking {
    require(args.size==1)
    val storage=TerraFeedFiles(File(args[0]))
    fun repository(client:OkHttpClient,files:TerraFeedFiles):TerraTelemetryRepository {
        fun <T> connector(url:String,type:Class<T>)=Retrofit.Builder().baseUrl(url).client(client)
            .addConverterFactory(GsonConverterFactory.create(GsonBuilder().setLenient().create())).build().create(type)
        return TerraTelemetryRepository(
            connector("https://earthquake.usgs.gov/",UsgsApi::class.java),
            connector("https://services.swpc.noaa.gov/",NoaaSwpcApi::class.java),
            connector("https://eonet.gsfc.nasa.gov/",NasaEonetApi::class.java),
            connector("https://marine-api.open-meteo.com/",OpenMeteoMarineApi::class.java),files)
    }
    val internet=OkHttpClient.Builder().connectTimeout(30,TimeUnit.SECONDS).readTimeout(30,TimeUnit.SECONDS).build()
    val app=repository(internet,storage)
    val live=app.refresh()
    check(listOf(live.usgs.origin,live.eonet.origin,live.kp.origin,live.plasma.origin,live.alerts.origin).all { it==TerraFeedOrigin.LIVE }) { "Expected live observed scope; got $live" }
    println("LIVE USGS=${live.usgs.value?.events?.size} pages=${live.usgs.value?.pages} EONET=${live.eonet.value?.events?.size} kp=${live.kp.value} plasma=${live.plasma.value} bulletins=${live.alerts.value}")
    checkNotNull(app.marineAt(11.37,142.59)).also { println("MODEL marine=$it") }
    val offline=OkHttpClient.Builder().addInterceptor { throw IOException("Transport unavailable (test breaker)") }.build()
    val restarted=repository(offline,storage)
    val local=restarted.readCached()
    check(listOf(local.usgs.origin,local.eonet.origin,local.kp.origin,local.plasma.origin,local.alerts.origin).all { it==TerraFeedOrigin.CACHE })
    check(local.usgs.value==live.usgs.value && local.eonet.value==live.eonet.value && local.kp.value==live.kp.value &&
        local.plasma.value==live.plasma.value && local.alerts.value==live.alerts.value)
    val failure=restarted.refresh()
    check(failure==local)
    val empty=repository(offline,TerraFeedFiles(File(args[0], "no-cache"))).refresh()
    check(empty.usgs.origin==TerraFeedOrigin.UNAVAILABLE && empty.eonet.origin==TerraFeedOrigin.UNAVAILABLE &&
        empty.alerts.value==null && empty.plasma.value==null)
    println("Reopen + failed refresh: exact CACHE; empty/no-provider: N/A. PASS actual Retrofit TERRA acquisition + persistence.")
}
