package com.synthesis.engine.xilon

import com.synthesis.data.remote.api.MastPortalApi
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class Wasp12ArchiveReferenceTest {
    @Test fun productionParserAndNormalizerAgreeWithIndependentFitsReader() {
        val root = File(requireNotNull(System.getenv("GITHUB_WORKSPACE")))
        val api = java.lang.reflect.Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
            arrayOf(MastPortalApi::class.java)) { _, _, _ -> error("Fixture must not call network") } as MastPortalApi
        val engine = TessFitsLightCurveEngine(api, okhttp3.OkHttpClient())
        val table = requireNotNull(engine.parseTessFitsLightCurve(File(root,"wasp12-s20.fits").readBytes()))
        assertEquals(WASP12_TIC, table.headerTicId)
        assertEquals(WASP12_SECTOR, table.sector)
        assertEquals("PDCSAP_FLUX", table.fluxColumnName)
        assertEquals("FILTERED_QUALITY_ZERO", table.qualityFlagStatus)
        assertEquals(120.0, requireNotNull(table.nativeCadenceSeconds), 1e-6)
        assertEquals(18954, table.totalRows)
        val points = normalizeTessArchivePhotometry(table.times,table.fluxes,table.fluxErrors)
        assertEquals(16551,points.size)
        assertEquals(2458842.5095101837,points.first().bjdTime,1e-8)
        assertEquals(2458868.8271302865,points.last().bjdTime,1e-8)
        assertEquals(0.9949629142205451,points.first().relativeFlux,1e-10)
        assertEquals(0.001981932437865484,points.first().fluxError,1e-10)
    }
}
