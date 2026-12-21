package com.synthesis.engine.xilon

import com.synthesis.data.remote.api.MastPortalApi
import java.io.*
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.runBlocking
import okio.BufferedSource
import okio.buffer
import okio.source

class Wasp126Test {
    @Test fun toi663AcrossSectors() {
        val root = File(requireNotNull(System.getenv("GITHUB_WORKSPACE")))
        val api = java.lang.reflect.Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
            arrayOf(MastPortalApi::class.java)) { _,_,_ -> error("Unexpected API call") } as MastPortalApi
        val engine = TessFitsLightCurveEngine(api, okhttp3.OkHttpClient())
        val seen = mutableSetOf<Int>()
        val epochs = mutableListOf<Triple<Int,Double,String>>()
        for (line in File(root,"repair_audit/wasp126/toi663.sha256").readLines()) {
            val file = File(root,line.substringAfter("  "))
            val lc = requireNotNull(engine.parseTessFitsLightCurve(file.readBytes()))
            val sector = requireNotNull(lc.sector)
            assertTrue(seen.add(sector))
            assertEquals("54962195",lc.headerTicId)
            assertEquals(120.0,requireNotNull(lc.nativeCadenceSeconds),1e-6)
            val rows = engine.detrendLightCurve(lc.times,lc.fluxes,lc.fluxErrors)
            val first = engine.runBoxLeastSquares(rows,0.5,minOf(30.0,0.9*(rows.last().btjd-rows.first().btjd)))
            assertTrue(first.isSignificant)
            val rest = engine.searchMaskedPeaks(rows,first,0.5,30.0){}
            val trains = listOf(first.bestPeriodDays to first.bestEpochBtjd) +
                rest.map { it.periodDays to it.epochBtjd }
            val short = trains.single { kotlin.math.abs(it.first/2.60-1) < 0.01 }
            epochs.add(Triple(sector,short.second,file.name))
            val periods = (listOf(first.bestPeriodDays) + rest.map { it.periodDays }).sorted()
            println("TOI-663 sector=$sector periods=$periods")
            // Sector 35 only recovered the shortest period in the archived baseline.
            val expected = if (sector == 35) listOf(2.60) else listOf(2.60,4.70,7.10)
            assertEquals(expected.size,periods.size)
            expected.zip(periods).forEach { (p,q) -> assertTrue(kotlin.math.abs(q/p-1)<0.01) }
            assertTrue((listOf(rows.size) + rest.map { it.samples }).zipWithNext().all { it.first > it.second })
        }
        assertEquals(setOf(9,35,62,89,100),seen)
        val a = epochs.single { it.first == 89 }
        val b = epochs.single { it.first == 100 }
        val engineH = com.synthesis.engine.exoplanet.MultiSectorHarmonicStitcherEngine()
        val pair = engineH.stitchHarmonics("TOI-663","54962195",a.second,"89",b.second,"100",
            Double.NaN,Double.NaN,Double.NaN, maxHarmonicK = 1, allowUnknownStellar = true,
            observedRecipe = com.synthesis.domain.model.exoplanet.HarmonicObservedRecipe(a,b,epochs))
        val aliases = (1..200 step 25).flatMap {
            com.synthesis.engine.exoplanet.observedHarmonicPage(pair, it)
        }
        val scores = aliases.associate { h ->
            val oc = h.timingResidualsMinutes
            assertEquals(setOf(9,35,62),oc.keys)
            h.harmonicIndexK to oc.values.sumOf { it*it }
        }
        assertEquals(200,scores.size)
        assertEquals(137,scores.minByOrNull { it.value }!!.key.toInt())
        assertTrue(aliases.none { it.isRuledOutBySurveyCoverage })
        val beyond200 = com.synthesis.engine.exoplanet.observedHarmonicPage(pair, 201)
        assertEquals((201..225).toList(), beyond200.map { it.harmonicIndexK })
        assertTrue(beyond200.none { it.isRuledOutBySurveyCoverage })
        val repeated = epochs + epochs.single { it.first == 9 }.copy(first = 10)
        val oc = com.synthesis.engine.exoplanet.independentTimingResiduals(a,b,(b.second-a.second)/137,repeated)
        assertEquals(setOf(35,62),oc.keys)
    }

    @Test fun spocSector98() {
        val root = File(requireNotNull(System.getenv("GITHUB_WORKSPACE")))
        val api = java.lang.reflect.Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
            arrayOf(MastPortalApi::class.java)) { _,_,_ -> error("Unexpected API call") } as MastPortalApi
        val engine = TessFitsLightCurveEngine(api, okhttp3.OkHttpClient())
        val lc = requireNotNull(engine.parseTessFitsLightCurve(File(root,"lc.fits").readBytes()))
        val rows = engine.detrendLightCurve(lc.times,lc.fluxes,lc.fluxErrors)
        val b = engine.runBoxLeastSquares(rows,0.5,minOf(30.0,0.9*(rows.last().btjd-rows.first().btjd)))
        assertEquals(25341,lc.times.size)
        assertEquals(3171,rows.size)
        assertEquals(3.288894,b.bestPeriodDays,0.00001)
        assertEquals(6278.71,b.transitDepthPpm,1.0)
        assertEquals(120.0,requireNotNull(lc.nativeCadenceSeconds),1e-6)
        val stats = engine.computeOddEvenAndSecondary(rows,b.bestPeriodDays,b.bestEpochBtjd,b.transitDurationHours)
        assertEquals(0.89323,requireNotNull(stats.oddEvenSigmaDiff),0.001)
        assertEquals(83.83,requireNotNull(stats.secondaryDepthPpm),0.1)
        assertEquals(51.97,requireNotNull(stats.secondaryErrorPpm),0.1)
        val curve = engine.buildPhaseFoldedCurve(rows,b.bestPeriodDays,b.bestEpochBtjd,b.transitDurationHours,b.transitDepthPpm/1e6)
        assertEquals(120,curve.size)
        assertTrue(curve.all { kotlin.math.abs(it.detrendedFlux) < 0.01 })
        assertEquals(-b.transitDepthPpm/1e6,curve.minOf { requireNotNull(it.modelFlux) },1e-10)
        assertEquals(0.0,curve.maxOf { requireNotNull(it.modelFlux) },1e-10)
        assertTrue(engine.searchMaskedPeaks(rows,b,0.5,30.0){}.isEmpty())
        val file = File(root,"tp.fits")
        fun audit(stream: InputStream) = DataInputStream(stream.buffered()).use {
            TessPixelAudit.read(it,"25155310",98,b.bestEpochBtjd,b.bestPeriodDays,b.transitDurationHours){}
        }
        val p = audit(file.inputStream())
        println("WASP-126 b P=${b.bestPeriodDays} SDE=${b.sde} $p")
        assertEquals(41332,p.totalRows)
        assertEquals(25341,p.usableRows)
        assertEquals(9,p.events)
        assertEquals(9,p.controlEvents)
        assertTrue(requireNotNull(p.offset) in 0.20..0.30)
        assertEquals("NEAR_TARGET",p.status)
        assertNull(p.offsetUncertaintyPixels)
        val roundedReference = DataInputStream(file.inputStream().buffered()).use {
            TessPixelAudit.read(it,"25155310",98,3991.435340,3.288894,3.083){}
        }
        // Independent local-time interpolation replay uses the same published
        // rounded ephemeris for a reproducible numeric, not a PRF uncertainty.
        assertEquals(0.2419983165233061,requireNotNull(roundedReference.offset),1e-8)
        val truncated = File(root,"short.fits")
        file.inputStream().use { src -> truncated.outputStream().use { src.copyTo(it) } }
        RandomAccessFile(truncated,"rw").use { it.setLength(file.length()-1) }
        try {
            audit(truncated.inputStream())
            fail("Accepted a truncated FITS header")
        } catch (_: EOFException) { }
    }
    @Test fun autonomousPixelEntryKeepsIdentityAndFullDigest() = runBlocking {
        val root = File(requireNotNull(System.getenv("GITHUB_WORKSPACE")))
        val file = File(root,"tp.fits")
        val api = java.lang.reflect.Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
            arrayOf(MastPortalApi::class.java)) { _,_,_ -> error("Unexpected API call") } as MastPortalApi
        val calls = java.util.concurrent.atomic.AtomicInteger()
        val client = okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            calls.incrementAndGet()
            assertEquals("mast:TESS/product/tess2025312202959-s0098-0000000025155310-0298-s_tp.fits",
                request.url.queryParameter("uri"))
            val stream = file.source().buffer()
            okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200).message("Pinned real MAST file through fixture transport")
                .body(object : okhttp3.ResponseBody() {
                    override fun contentType(): okhttp3.MediaType? = null
                    override fun contentLength(): Long = file.length()
                    override fun source(): BufferedSource = stream
                }).build()
        }.build()
        val engine = TessFitsLightCurveEngine(api,client)
        val lc = "mast:TESS/product/tess2025312202959-s0098-0000000025155310-0298-s_lc.fits"
        val mismatched = engine.auditPixelEvent("110996418",98,lc,3991.435340,3.288894,3.083)
        assertEquals("UNSUPPORTED",mismatched.status)
        assertEquals(0,calls.get())
        val result = engine.auditPixelEvent("25155310",98,lc,3991.435340,3.288894,3.083)
        assertEquals(1,calls.get())
        assertEquals("NEAR_TARGET",result.status)
        assertEquals("f19c373a45aad53729cc309aa9c7cce1133e10debe7bc73984abde590ee45d95",result.sourceSha256)
        assertEquals(0.2419983165233061,requireNotNull(result.offset),1e-8)
        assertNull(result.offsetUncertaintyPixels)
    }
}
