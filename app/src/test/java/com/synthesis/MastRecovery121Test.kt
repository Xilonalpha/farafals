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

class MastRecovery121Test {
    private fun fixture(path: String) = listOf(".", "..").map { File(it, "repair_audit/$path") }
        .first { it.isFile }.readBytes()

    @Test fun retryRejectedFilesButNotNegativeResults() = runBlocking {
        val portal = Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
            arrayOf(MastPortalApi::class.java)) { _, _, _ -> throw IOException("offline") } as MastPortalApi
        val valid = fixture("lot121/121090407.fits")
        val unrelated = fixture("lot120/1025574.fits")
        for (case in listOf("http","io","sector","malformed","wrongStar")) {
            val requests = mutableListOf<String>()
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                val uri = requireNotNull(request.url.queryParameter("uri"))
                requests.add(uri)
                val first = requests.size == 1
                if (first && case == "io") throw IOException("interrupted transfer")
                val code = if (first && case == "http") 503 else 200
                val bytes = when {
                    first && case == "sector" -> valid
                    first -> byteArrayOf(1,2,3)
                    case == "wrongStar" -> unrelated
                    else -> valid
                }
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                    .code(code).message("fixture").body(bytes.toResponseBody()).build()
            }.build()
            val response = TessFitsLightCurveEngine(portal,client).downloadAndRunBls("121090407")
            assertEquals(2,requests.size)
            assertTrue(requests.first().contains("-s0031-"))
            assertTrue(requests.last().contains("-s0004-"))
            if (case == "wrongStar") {
                assertTrue(response.exceptionOrNull()?.message?.contains("TIC_MISMATCH") == true)
            } else {
                val result = response.getOrThrow()
                assertEquals(1,result.rejectedProducts.size)
                assertEquals(4,result.headerSector ?: -1)
                assertTrue(result.headerTicIdVerified)
                assertEquals(requests.last(),result.dataUri)
            }
        }
        Unit
    }
}
