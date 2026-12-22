package com.synthesis.engine.xilon

import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.Assert.*
import java.io.File

class InternationalLiveTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun toi700() {
        val staging = folder.newFolder("bulk-staging")
        val evidence = runBlocking { InternationalCatalogAudit.search(97.0967865903209,-65.5793115481931,
            bulkTempRoot = staging) { println(it) } }
        assertTrue("Temporary bulk staging must be cleaned",staging.listFiles().orEmpty().isEmpty())
        File(requireNotNull(System.getenv("GITHUB_WORKSPACE")), "international-catalog-probe.json")
            .writeText(com.google.gson.Gson().toJson(evidence))
        evidence.forEach { println(it.catalog + " " + it.status + " " + it.rows.size) }
        assertEquals(6,evidence.map { it.catalog }.distinct().size)
        assertTrue("Official provider diagnostics: ${evidence.filter { it.status == "UNAVAILABLE" }.joinToString { it.catalog + " " + it.providerAttempts }}",
            evidence.all { it.status != "UNAVAILABLE" })
        for (name in listOf("SIMBAD","ESO ObsCore pointings")) {
            val receipt=evidence.single { it.catalog == name }
            assertEquals("$name official continuation: ${receipt.coverageNote}",true,receipt.scopeReachedEnd)
            assertTrue("$name must verify at least one result and its empty continuation",(receipt.pagesReceived ?: 0) >= 2)
        }
        assertTrue(evidence.all { item ->
            item.providerPreviewLimit?.let { item.rows.size <= it } ?: true
        })
        for (item in evidence.filterNot { it.catalog.startsWith("ASAS-SN") }) {
            assertTrue(item.catalog,item.rows.isNotEmpty())
        }
    }

    @Test fun publishedRrabInAsasSn() {
        // Jayasinghe et al. (2019), Fig. 2, DOI 10.1093/mnras/stz844.
        val ra = 156.35691666666665
        val dec = 28.785305555555556
        val source = InternationalCatalogAudit.sources(ra, dec).single { it.name.startsWith("ASAS-SN") }
        val evidence = runBlocking {
            InternationalCatalogAudit.search(ra, dec, selected = setOf(source.name)).single { it.catalog == source.name }
        }
        assertEquals(true, evidence.scopeReachedEnd)
        assertTrue((evidence.pagesReceived ?: 0) >= 2)
        assertEquals("POSITIONAL_RESULTS_UNVERIFIED", evidence.status)
        assertTrue(evidence.rows.any {
            val row = org.json.JSONArray(it)
            row.getString(0) == "J102525.66+284707.1" && row.getString(1) == "RRAB"
        })
        File(requireNotNull(System.getenv("GITHUB_WORKSPACE")), "asassn-positive-probe.json")
            .writeText(com.google.gson.Gson().toJson(evidence))
    }
}
