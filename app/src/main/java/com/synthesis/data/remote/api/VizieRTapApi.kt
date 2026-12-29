package com.synthesis.data.remote.api

import com.google.gson.JsonObject
import retrofit2.http.GET
import retrofit2.http.Query

interface VizieRTapApi {
    @GET("TAPVizieR/tap/sync")
    suspend fun queryVizieRTap(
        @Query("REQUEST") request: String = "doQuery",
        @Query("LANG") lang: String = "ADQL",
        @Query("FORMAT") format: String = "json",
        @Query("QUERY") query: String
    ): JsonObject
}
