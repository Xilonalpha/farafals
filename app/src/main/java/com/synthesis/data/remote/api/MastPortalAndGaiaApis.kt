package com.synthesis.data.remote.api

import com.google.gson.JsonObject
import retrofit2.http.Body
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
    @GET("api/v0.1/invoke")
    suspend fun invokePortalQuery(
        @Query("request") requestJson: String
    ): JsonObject

    @POST("api/v0.1/invoke")
    suspend fun invokeService(
        @Body payload: String
    ): JsonObject
}
