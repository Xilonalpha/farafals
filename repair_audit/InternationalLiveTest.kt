package com.synthesis.engine.xilon

import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.*
import java.io.File

class InternationalLiveTest {
    @Test fun toi700() {
        val evidence = runBlocking { InternationalCatalogAudit.search(97.0967865903209,-65.5793115481931) { println(it) } }
        File(requireNotNull(System.getenv("GITHUB_WORKSPACE")), "international-catalog-probe.json")
            .writeText(com.google.gson.Gson().toJson(evidence))
        evidence.forEach { println(it.catalog + " " + it.status + " " + it.rows.size) }
        assertEquals(6,evidence.map { it.catalog }.distinct().size)
        assertTrue(evidence.all { it.status != "UNAVAILABLE" && it.rows.size <= 50 })
        for (item in evidence.filterNot { it.catalog.startsWith("ASAS-SN") }) {
            assertTrue(item.catalog,item.rows.isNotEmpty())
        }
    }

    @Test fun publishedRrabInAsasSn() {
        // Jayasinghe et al. (2019), Fig. 2, DOI 10.1093/mnras/stz844.
        val ra = 156.35691666666665
        val dec = 28.785305555555556
        val source = InternationalCatalogAudit.sources(ra, dec).single { it.name.startsWith("ASAS-SN") }
        val url = source.urls.first()
        val req = okhttp3.Request.Builder().url(url).build()
        val client = okhttp3.OkHttpClient.Builder().callTimeout(50, java.util.concurrent.TimeUnit.SECONDS).build()
        val evidence = client.newCall(req).execute().use { reply ->
            InternationalCatalogAudit.requireCompleteResponse(reply.code, reply.header("Content-Range"))
            InternationalCatalogAudit.parse(source, requireNotNull(reply.body).string(), ra, dec, reply.request.url.toString())
        }
        assertEquals("POSITIONAL_RESULTS_UNVERIFIED", evidence.status)
        assertTrue(evidence.rows.any {
            val row = org.json.JSONArray(it)
            row.getString(0) == "J102525.66+284707.1" && row.getString(1) == "RRAB"
        })
        File(requireNotNull(System.getenv("GITHUB_WORKSPACE")), "asassn-positive-probe.json")
            .writeText(com.google.gson.Gson().toJson(evidence))
    }
}
