package com.synthesis.engine.xilon

import kotlinx.coroutines.runBlocking
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class EsoUwsTransportTest {
    private val source=InternationalCatalogAudit.sources(97.0967865903209,-65.5793115481931).last()
    private val url=InternationalCatalogAudit.pageUrl(source,source.urls.first(),null)
    private val job="https://archive.eso.org/tap_obs/async/test-job"
    private val header="obs_publisher_did,obs_id,target_name,s_ra,s_dec\n"

    @Test fun requiresTheOfficialJobOrigin() {
        val create="https://archive.eso.org/tap_obs/async".toHttpUrl()
        assertEquals(job,InternationalCatalogAudit.esoJobLocation(create,job).toString())
        for (u in listOf("https://archive.eso.org.invalid/tap_obs/async/test-job",
            "http://archive.eso.org/tap_obs/async/test-job", "$job/results/result",
            "$job?unexpected=1", "https://archive.eso.org:8443/tap_obs/async/test-job")) {
            assertThrows(IllegalArgumentException::class.java) {
                InternationalCatalogAudit.esoJobLocation(create,u)
            }
        }
    }

    @Test fun followsDocumentedFlowAndKeepsExactQuery() { runBlocking {
        val seen=mutableListOf<String>()
        val client=OkHttpClient.Builder().addInterceptor { chain ->
            val request=chain.request()
            val path=request.url.encodedPath
            seen += "${request.method} $path"
            val response=Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("transport test")
            when {
                path.endsWith("/async") -> {
                    val body=request.body as FormBody
                    val fields=(0 until body.size).associate { body.name(it) to body.value(it) }
                    assertEquals(url.toHttpUrl().queryParameter("QUERY"),fields["QUERY"])
                    assertEquals("csv",fields["FORMAT"])
                    response.code(303).header("Location",job).body("".toResponseBody())
                }
                path.endsWith("/test-job") -> {
                    assertEquals("PHASE",(request.body as FormBody).name(0))
                    assertEquals("RUN",(request.body as FormBody).value(0))
                    response.code(303).header("Location",job).body("".toResponseBody())
                }
                path.endsWith("/phase") -> response.code(200).body("COMPLETED".toResponseBody())
                else -> response.code(200).body(header.toResponseBody("text/csv; charset=UTF-8".toMediaType()))
            }.build()
        }.followRedirects(false).build()
        assertEquals(header to "$job/results/result",InternationalCatalogAudit.fetchEsoUws(url,client))
        assertEquals(listOf("POST /tap_obs/async", "POST /tap_obs/async/test-job",
            "GET /tap_obs/async/test-job/phase", "GET /tap_obs/async/test-job/results/result"),seen)
    } }
}
