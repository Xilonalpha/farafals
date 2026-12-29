package com.synthesis.engine.xilon

import com.synthesis.data.remote.api.MastPortalApi
import java.io.File
import java.security.MessageDigest
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

class Tic110996418NativeFitsTest {
    @Test fun blsReceivesChronologicalCadencesNotDisplayOrPublishedEphemeris() {
        val root = File(requireNotNull(System.getenv("GITHUB_WORKSPACE")))
        val bytes = File(root, "tic110996418-s46-lc.fits").readBytes()
        assertEquals("939adcf57af0bd9b8ca1a1e4adbf5f467e871138d4bf19e74142c8d0e32072f0",
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) })
        val api = java.lang.reflect.Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
            arrayOf(MastPortalApi::class.java)) { _, _, _ -> error("Pinned fixture must not call network") } as MastPortalApi
        val engine = TessFitsLightCurveEngine(api, OkHttpClient())
        val table = requireNotNull(engine.parseTessFitsLightCurve(bytes))
        assertEquals("110996418", table.headerTicId)
        assertEquals(46, table.sector)
        assertEquals("PDCSAP_FLUX", table.fluxColumnName)
        assertEquals("FILTERED_QUALITY_ZERO", table.qualityFlagStatus)
        assertEquals(120.0, requireNotNull(table.nativeCadenceSeconds), 1e-6)
        assertEquals(19542, table.totalRows)
        assertEquals(15617, table.times.size)
        val rows = engine.detrendLightCurve(table.times, table.fluxes, table.fluxErrors,
            preserveNativeSampling = true)
        assertEquals(table.times.size, rows.size)
        assertArrayEquals(table.times, rows.map { it.btjd }.toDoubleArray(), 0.0)
        assertEquals(2553.9702807353, rows.first().btjd, 1e-7)
        assertEquals(2578.7004253985, rows.last().btjd, 1e-7)
        // No known ephemeris is passed. Report failures/aliases without changing the search interval.
        val result = engine.runBoxLeastSquares(rows, 0.5,
            minOf(30.0, 0.9 * (rows.last().btjd - rows.first().btjd)))
        assertTrue(requireNotNull(result.maximumSignalResidue).isFinite())
        assertTrue(result.isSignificant) // Internal engineering flag, not a calibrated detection.
        assertEquals(2, result.distinctTransitEpochsCount)
        // Original e049660 gave 15.799497574532372 d / 2559.0927740894126 BTJD.
        // On the same pinned 15,617 native samples, the current numerical
        // engine returns a different wrong peak. Neither peak is the known
        // TCE period (1.8555546999 d). Keep this explicitly a negative
        // scientific control while pinning the reproducible current output.
        assertEquals(7.889334449201864, result.bestPeriodDays, 1e-8)
        assertEquals(2559.10142989842, result.bestEpochBtjd, 1e-8)
        assertEquals(8615.597555041653, result.transitDepthPpm, 1e-6)
        assertEquals(4.2696034768383155, result.sde, 1e-8)
        assertTrue(kotlin.math.abs(result.bestPeriodDays - 1.8555546999) > 1.0)
        println("TIC_S46_BLS native=${rows.size} period=${result.bestPeriodDays} " +
            "epoch_btjd=${result.bestEpochBtjd} depth_ppm=${result.transitDepthPpm} sde=${result.sde} " +
            "epochs=${result.distinctTransitEpochsCount} status=${result.detectionStatus}")
    }
}
