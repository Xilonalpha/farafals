package com.synthesis

import com.synthesis.engine.xilon.*
import com.synthesis.data.remote.api.MastPortalApi
import java.io.File
import java.lang.reflect.Proxy
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

class Tess101Test {
    @Test fun archivedLightCurves() {
        val api = Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
            arrayOf(MastPortalApi::class.java)) { _, _, _ -> error("offline") } as MastPortalApi
        val engine = TessFitsLightCurveEngine(api, OkHttpClient())
        for ((file, count, first) in listOf(Triple("sample.fits",18279,1325.2954950150029),
            Triple("sector3.fits",12370,1385.9481910522495))) {
            val b = listOf(".", "..").map { File(it,"repair_audit/lot101/$file") }.first { it.isFile }.readBytes()
            val table = requireNotNull(engine.parseTessFitsLightCurve(b))
            assertEquals("150428135",table.headerTicId)
            assertEquals(count,table.times.size)
            assertEquals(first,table.times.first(),1e-9)
            assertEquals("FILTERED_QUALITY_ZERO",table.qualityFlagStatus)
            if (file == "sector3.fits") {
                val rows = engine.detrendLightCurve(table.times, table.fluxes, table.fluxErrors)
                val result = engine.runBoxLeastSquares(rows, 0.5, 0.9 * (rows.last().btjd - rows.first().btjd))
                assertEquals(16.05058534, result.periodogram.first().periodDays, 0.05)
            }
            b[20160]=(b[20160].toInt() xor 1).toByte()
            assertNull(engine.parseTessFitsLightCurve(b))
        }
    }

    @Test fun recoverWaspPeriods() {
        val api = Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
            arrayOf(MastPortalApi::class.java)) { _, _, _ -> error("offline") } as MastPortalApi
        val engine = TessFitsLightCurveEngine(api, OkHttpClient())
        for ((tic, period) in mapOf("25155310" to 3.28883, "388104525" to 2.49979, "100100827" to 0.94145223)) {
            val file = listOf(".", "..").map { File(it, "repair_audit/lot103/$tic.fits") }.first { it.isFile }
            val table = requireNotNull(engine.parseTessFitsLightCurve(file.readBytes()))
            assertEquals(tic, table.headerTicId)
            val rows = engine.detrendLightCurve(table.times, table.fluxes, table.fluxErrors)
            val result = engine.runBoxLeastSquares(rows, 0.5, 0.9 * (rows.last().btjd - rows.first().btjd))
            assertTrue(result.isSignificant)
            assertEquals(period, result.bestPeriodDays, period * 0.001)
        }
    }

    @Test fun rejectTwoIsolatedDipsInsideOtherwiseFlatBoxes() {
        fun row(t: Double, drop: Double) = RawFitsCadence(t, 1.0-drop, -drop, 0.001)
        val rows = (0..1).flatMap { k ->
            (0..19).map { i -> row(k + i * 0.002, if (i < 2) 0.003 else 0.0) } +
                (1..8).map { i -> row(k + i * 0.1, 0.0) }
        }
        assertEquals(0, supportedEpochs(rows, 0.0, 1.0, 2.4, 0.003))
    }

    @Test fun parityCoverageAndShortWindows() {
        val api = Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
            arrayOf(MastPortalApi::class.java)) { _, _, _ -> error("offline") } as MastPortalApi
        val engine = TessFitsLightCurveEngine(api, OkHttpClient())
        fun row(t: Double, drop: Double) = RawFitsCadence(t, 1.0-drop, -drop, 0.001)
        val base = (1..30).map { row(it * 0.01, 0.0) }
        for (mask in 0..255) for (binary in listOf(false, true)) {
            val indices = (0..7).filter { (mask and (1 shl it)) != 0 }
            val events = indices.flatMap { k ->
                (0..3).map { j -> row(k+j*0.0005, if (binary && k%2 == 1) 0.004 else 0.01) }
            }
            val stats = engine.computeOddEvenAndSecondary(base+events+events, 1.0, 0.0, 0.096)
            if ((0..1).any { parity -> indices.count { it%2 == parity } < 2 })
                assertNull(stats.oddEvenSigmaDiff)
            else assertEquals(binary, requireNotNull(stats.oddEvenSigmaDiff) >= 3.0)
        }
        val single = listOf(row(0.499,0.01), row(0.501,0.01), row(0.504,0.01))
        assertNull(engine.computeOddEvenAndSecondary(base+single,1.0,0.0,0.096).secondarySnr)
        val both = single + row(-0.501,0.01) + row(-0.499,0.01)
        assertNotNull(engine.computeOddEvenAndSecondary(base+both,1.0,0.0,0.096).secondarySnr)
    }

    @Test fun fixedPredictionAcrossSectors() {
        val api = Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
            arrayOf(MastPortalApi::class.java)) { _, _, _ -> error("offline") } as MastPortalApi
        val engine = TessFitsLightCurveEngine(api, OkHttpClient())
        val root = listOf(".", "..").map { File(it, "repair_audit") }.first { it.isDirectory }
        fun read(file: File, tic: String, sector: Int): List<RawFitsCadence> {
            val table = requireNotNull(engine.parseTessFitsLightCurve(file.readBytes()))
            assertEquals(tic, table.headerTicId)
            assertEquals(sector, requireNotNull(table.sector))
            return engine.detrendLightCurve(table.times, table.fluxes, table.fluxErrors)
        }
        val products = File(root,"lot106/products.txt").readLines()
        for (tic in listOf("25155310","388104525","100100827","150428135")) {
            val first = read(File(root, if (tic == "150428135") "lot101/sector3.fits" else "lot103/$tic.fits"), tic, 3)
            val bls = engine.runBoxLeastSquares(first, 0.5, (first.last().btjd-first.first().btjd)*0.9)
            assertTrue(bls.isSignificant)
            val files = products.filter { it.contains("-${tic.padStart(16,'0')}-") }
            assertTrue(files.isNotEmpty())
            for (name in files) {
                val sector = name.split("-")[1].drop(1).toInt()
                val other = read(File(root,"lot106/$name"),tic,sector)
                val result = predictSector(other,bls.bestEpochBtjd,bls.bestPeriodDays,bls.transitDurationHours,bls.transitDepthPpm/1e6)
                assertEquals(if (tic == "150428135") "NO_COVERAGE" else "REPEATED",result.status)
            }
        }
    }

    @Test fun controlAlertsAtEveryQuarter() {
        for (off in listOf(0, 25, 50, 75)) {
            val rows = (0 until 500).map { i ->
                val phase = i % 100
                val y = if (phase in 9..11 || phase in (9+off)..(11+off)) -0.02 else 0.0
                RawFitsCadence(i/100.0, 1+y, y, 0.0001)
            }
            val result = predictSector(rows, 0.1, 1.0, 0.96, 0.02)
            assertEquals(if (off == 0) "REPEATED" else "CONTROL_ALERT", result.status)
            assertEquals(if (off == 0) 0 else 5, result.control)
        }
    }

    @Test fun timeReferences() {
        val h = mapOf("TIMESYS" to "TDB","BJDREFI" to "2457000")
        val u = "BJD - 2457000, days"
        assertNull(tessClock(h + ("TIMESYS" to "UTC"),u))
        assertNull(tessClock(h + ("BJDREFF" to "0.5"),u))
        assertNull(tessClock(h + ("TIMEUNIT" to "s"),u))
        assertEquals(1.0,requireNotNull(tessClock(h + ("TIMEZERO" to "4.32D4"),"s")).btjd(43200.0),1e-12)
    }
}
