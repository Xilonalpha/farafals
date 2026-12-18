package com.synthesis.data.remote.api

import com.synthesis.data.remote.dto.ConfirmedExoplanetDto
import com.synthesis.data.remote.dto.KeplerKoiDto
import com.synthesis.data.remote.dto.NasaArchiveCountDto
import com.synthesis.data.remote.dto.TessObjectOfInterestDto
import retrofit2.http.GET
import retrofit2.http.Query

interface NasaArchivePopulationApi {
    @GET("TAP/sync?format=json")
    suspend fun count(@Query("query") query: String): List<NasaArchiveCountDto>
    @GET("TAP/sync?format=json")
    suspend fun confirmed(@Query("query") query: String, @Query("MAXREC") limit: Int): List<ConfirmedExoplanetDto>
    @GET("TAP/sync?format=json")
    suspend fun toi(@Query("query") query: String, @Query("MAXREC") limit: Int): List<TessObjectOfInterestDto>
    @GET("TAP/sync?format=json")
    suspend fun kepler(@Query("query") query: String, @Query("MAXREC") limit: Int): List<KeplerKoiDto>
}
