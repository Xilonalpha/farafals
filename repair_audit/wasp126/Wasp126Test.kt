package com.synthesis.engine.xilon

import com.synthesis.data.remote.api.MastPortalApi
import java.io.*
import org.junit.Assert.*
import org.junit.Test

class Wasp126Test {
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
        assertEquals(0.240229,requireNotNull(p.offset),0.00001)
        assertEquals("NEAR_TARGET",p.status)
        val truncated = File(root,"short.fits")
        file.inputStream().use { src -> truncated.outputStream().use { src.copyTo(it) } }
        RandomAccessFile(truncated,"rw").use { it.setLength(file.length()-1) }
        try {
            audit(truncated.inputStream())
            fail("Accepted a truncated FITS header")
        } catch (_: EOFException) { }
    }
}
