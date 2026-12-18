package com.synthesis

import com.synthesis.data.remote.api.MastPortalApi
import com.synthesis.engine.xilon.TessFitsLightCurveEngine
import java.io.File
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class MastFallback120Test {
    @Test fun portalFailureStillRequiresGenuineFitsIdentity() = runBlocking {
        val portal = Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
            arrayOf(MastPortalApi::class.java)) { _, _, _ -> throw IOException("offline") } as MastPortalApi
        val bytes = listOf(".", "..").map { File(it, "repair_audit/lot120/1025574.fits") }
            .first { it.isFile }.readBytes()
        val requests = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("mast.stsci.edu", request.url.host)
            assertEquals("/api/v0.1/Download/file", request.url.encodedPath)
            requests.add(requireNotNull(request.url.queryParameter("uri")))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(bytes.toResponseBody()).build()
        }.build()
        val engine = TessFitsLightCurveEngine(portal,client)
        val result = engine.downloadAndRunBls("1025574").getOrThrow()
        assertTrue(result.headerTicIdVerified)
        assertEquals(4, result.headerSector ?: -1)
        assertEquals("FILTERED_QUALITY_ZERO",result.qualityFlagStatus)
        assertEquals(listOf("mast:TESS/product/tess2018292075959-s0004-0000000001025574-0124-s_lc.fits"),requests)
        assertTrue(engine.downloadAndRunBls("150428135").isFailure)
        assertEquals(4,requests.size)
        assertEquals(4,requests.distinct().size)
    }
}
