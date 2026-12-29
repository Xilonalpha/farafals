package com.synthesis.data.remote.api

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import retrofit2.http.GET
import retrofit2.http.Query

/**
 * NOAA Space Weather Prediction Center (SWPC) — real-time solar wind, Kp index, GOES X-ray flux & alerts.
 */
interface NoaaSwpcApi {
    @GET("products/noaa-planetary-k-index.json")
    suspend fun getPlanetaryKpIndex(): JsonArray

    /** SWPC SCN 26-21: legacy minute plasma files were retired; this is the current keyed feed. */
    @GET("json/rtsw/rtsw_wind_1m.json")
    suspend fun getRtswSolarWind(): JsonArray

    @GET("products/solar-wind/plasma-1-day.json")
    suspend fun getSolarWindPlasma(): JsonArray

    @GET("products/solar-wind/mag-1-day.json")
    suspend fun getSolarWindMag(): JsonArray

    @GET("json/goes/primary/xrays-1-day.json")
    suspend fun getGoesXrayFlux(): JsonArray

    @GET("products/alerts.json")
    suspend fun getSpaceWeatherAlerts(): JsonArray
}

/**
 * NASA Earth Observatory Natural Event Tracker (EONET v3) — real-time global natural events.
 */
interface NasaEonetApi {
    @GET("api/v3/events")
    suspend fun getTerraEvents(
        @Query("status") status: String,
        @Query("start") startUtcDay: String,
        @Query("end") endUtcDay: String
    ): JsonObject

    @GET("api/v3/events")
    suspend fun getOpenEvents(
        @Query("status") status: String = "open",
        @Query("limit") limit: Int = 25
    ): JsonObject
}

/**
 * Open-Meteo Marine Forecast API — live ocean waves, swell, currents & sea surface temperature.
 */
interface OpenMeteoMarineApi {
    @GET("v1/marine")
    suspend fun getMarineConditions(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("current") current: String = "wave_height,wave_period,sea_surface_temperature,ocean_current_velocity",
        @Query("forecast_days") forecastDays: Int = 1,
        @Query("timezone") timezone: String = "GMT"
    ): JsonObject
}

/**
 * NASA JPL Small-Body Database Close-Approach API — live asteroid/comet close approaches.
 */
interface JplCadApi {
    @GET("cad.api")
    suspend fun getCloseApproaches(
        @Query("dist-max") distMax: String = "0.05",
        @Query("limit") limit: Int = 20,
        @Query("sort") sort: String = "date"
    ): JsonObject
}

/**
 * CrossRef REST API — scholarly metadata index (journal articles, preprints/posted-content,
 * proceedings, datasets). Indexing alone does NOT certify peer-review status; inspect `type`.
 */
interface CrossRefApi {
    @GET("works")
    suspend fun searchWorks(
        @Query("query") query: String,
        @Query("rows") rows: Int = 10,
        @Query("offset") offset: Int = 0
    ): JsonObject
}

/**
 * OpenAlex Open Scientific Graph API — scholarly works index (journal articles, preprints,
 * repositories, datasets). Indexing alone does NOT certify peer-review status; inspect `type` and source.
 */
interface OpenAlexApi {
    @GET("works")
    suspend fun searchWorks(
        @Query("search") search: String,
        @Query("per-page") perPage: Int = 10,
        @Query("page") page: Int = 1
    ): JsonObject
}
