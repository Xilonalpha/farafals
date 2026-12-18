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
}
