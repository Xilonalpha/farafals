package com.synthesis.data.remote.api

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import retrofit2.http.GET
import retrofit2.http.Query

interface NasaApi {
    @GET("neo/rest/v1/feed")
    suspend fun getNeoFeed(
        @Query("start_date") startDate: String,
        @Query("end_date") endDate: String,
        @Query("api_key") apiKey: String
    ): JsonObject

    @GET("DONKI/FLR")
    suspend fun getDonkiSolarFlares(
        @Query("startDate") startDate: String,
        @Query("endDate") endDate: String,
        @Query("api_key") apiKey: String
    ): JsonArray

    @GET("DONKI/GST")
    suspend fun getDonkiGeomagneticStorms(
        @Query("startDate") startDate: String,
        @Query("endDate") endDate: String,
        @Query("api_key") apiKey: String
    ): JsonArray
}

interface NasaPowerApi {
    @GET("api/temporal/daily/point")
    suspend fun getPointData(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("start") start: String,
        @Query("end") end: String,
        @Query("parameters") parameters: String = "T2M,PRECTOTCORR",
        @Query("community") community: String = "AG",
        @Query("format") format: String = "JSON"
    ): JsonObject
}

interface UsgsApi {
    @GET("fdsnws/event/1/count?format=geojson&eventtype=earthquake")
    suspend fun getTerraEarthquakeCount(
        @Query("starttime") start: String, @Query("endtime") end: String,
        @Query("minmagnitude") minimumMagnitude: Double
    ): JsonObject

    @GET("fdsnws/event/1/query?format=geojson&eventtype=earthquake&orderby=time")
    suspend fun getTerraEarthquakePage(
        @Query("starttime") start: String, @Query("endtime") end: String,
        @Query("minmagnitude") minimumMagnitude: Double, @Query("limit") limit: Int,
        @Query("offset") offset: Int
    ): JsonObject

    @GET("fdsnws/event/1/query")
    suspend fun getEarthquakes(
        @Query("format") format: String = "geojson",
        @Query("minmagnitude") minMagnitude: Double = 4.0,
        @Query("limit") limit: Int = 50
    ): JsonObject
}

interface NoaaApi {
    @GET("alerts/active")
    suspend fun getActiveAlerts(
        @Query("limit") limit: Int = 5
    ): JsonObject
}

interface CopernicusApi {
    @GET("v1/collections/sentinel-2-l2a/items")
    suspend fun searchProducts(
        @Query("limit") maxRecords: Int = 20
    ): JsonObject
}

interface GbifApi {
    @GET("v1/occurrence/search")
    suspend fun searchOccurrences(
        @Query("q") query: String,
        @Query("limit") limit: Int = 20
    ): JsonObject
}

interface SentinelApi {
    @GET("Products")
    suspend fun getProducts(
        @Query("\$top") top: Int = 100,
        @Query("\$filter") filter: String? = null,
        @Query("\$orderby") orderBy: String? = null,
        @Query("\$skip") skip: Int? = null,
        @Query("\$count") count: Boolean? = null
    ): JsonObject
}

interface NcbiVirusApi {
    @GET("esearch.fcgi")
    suspend fun searchVirusData(
        @Query("db") db: String = "nuccore",
        @Query("term") term: String = "SARS-CoV-2",
        @Query("retmode") retmode: String = "json",
        @Query("retmax") retmax: Int = 10
    ): JsonObject
}

interface WorldBankApi {
    @GET("v2/country/{country}/indicator/{indicator}")
    suspend fun getIndicator(
        @retrofit2.http.Path("country") country: String,
        @retrofit2.http.Path("indicator") indicator: String,
        @Query("format") format: String = "json",
        @Query("per_page") perPage: Int = 50
    ): JsonArray
}

interface JplHorizonsApi {
    @retrofit2.http.Streaming
    @GET("horizons.api?format=text&MAKE_EPHEM=YES&OBJ_DATA=NO&CSV_FORMAT=YES")
    suspend fun streamEphemeris(
        @Query("COMMAND") command: String,
        @Query("CENTER") center: String,
        @Query("EPHEM_TYPE") ephemType: String,
        @Query("START_TIME") startTime: String,
        @Query("STOP_TIME") stopTime: String,
        @Query("STEP_SIZE") stepSize: String,
        @Query("TIME_TYPE") timeType: String? = null,
        @Query("CAL_FORMAT") calendar: String? = null,
        @Query("TIME_DIGITS") timeDigits: String? = null,
    ): okhttp3.ResponseBody

    @GET("horizons.api")
    suspend fun getEphemeris(
        @Query("COMMAND") command: String,
        @Query("CENTER") center: String = "500@399",
        @Query("MAKE_EPHEM") makeEphem: String = "YES",
        @Query("EPHEM_TYPE") ephemType: String = "OBSERVER",
        @Query("START_TIME") startTime: String? = null,
        @Query("STOP_TIME") stopTime: String? = null,
        @Query("STEP_SIZE") stepSize: String? = null,
        @Query("OBJ_DATA") objData: String = "YES",
        @Query("CSV_FORMAT") csvFormat: String? = null,
        @Query("format") format: String = "json"
    ): JsonObject
}
