package com.synthesis.data.remote.api

import com.google.gson.JsonObject
import retrofit2.http.GET
import retrofit2.http.Query

interface SimbadTapApi {
    @GET("simbad/sim-tap/sync")
    suspend fun querySimbadTap(
        @Query("REQUEST") request: String = "doQuery",
        @Query("LANG") lang: String = "ADQL",
        @Query("FORMAT") format: String = "json",
        @Query("QUERY") query: String
    ): JsonObject
    @GET
    suspend fun querySimbadTapAt(
        @retrofit2.http.Url endpoint: String,
        @Query("REQUEST") request: String = "doQuery",
        @Query("LANG") lang: String = "ADQL",
        @Query("FORMAT") format: String = "json",
        @Query("QUERY") query: String,
    ): JsonObject
    @retrofit2.http.Streaming
    @GET
    suspend fun resolveSimbadSesameAt(@retrofit2.http.Url endpoint: String): okhttp3.ResponseBody
}
