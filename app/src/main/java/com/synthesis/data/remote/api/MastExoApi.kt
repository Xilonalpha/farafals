package com.synthesis.data.remote.api

import com.google.gson.JsonObject
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

interface MastExoApi {
    @GET("api/v0.1/dvdata/tess/{tic}/tces/")
    suspend fun getDvData(
        @Path("tic") ticId: String,
        @Query("sector") sector: String? = null
    ): JsonObject

    @GET("api/v0.1/dvdata/tess/{tic}/tces/")
    suspend fun getTces(
        @Path("tic") ticId: String
    ): JsonObject

    @GET("api/v0.1/dvdata/tess/{tic}/table/")
    suspend fun getLightCurveTable(
        @Path("tic") ticId: String,
        @Query("tce") tce: String,
        @Query("sector") sector: String
    ): JsonObject

    @GET("api/v0.1/dvdata/tess/{tic}/info/")
    suspend fun getDvInfo(
        @Path("tic") ticId: String,
        @Query("tce") tce: String,
        @Query("sector") sector: String
    ): JsonObject
}
