package com.synthesis.engine.xilon

import com.synthesis.data.remote.api.MastPortalApi
import java.lang.reflect.Proxy
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

class NativeTessMedianTest {
    private fun engine() = TessFitsLightCurveEngine(
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(MastPortalApi::class.java)) { _, _, _ ->
            error("Detrending test does not use a network")
        } as MastPortalApi, OkHttpClient())

    @Test fun agreesWithFullSortAcrossGapsAndRepeatedFlux() {
        val times = DoubleArray(1800) { i -> 2100.0 + i / 4320.0 + if (i >= 900) 2.0 else 0.0 }
        // Intentional algorithm fixture, not an astronomical observation.
        val flux = DoubleArray(times.size) { i -> if (i % 900 < 512) 900.0 else 1100.0 }
        val errors = DoubleArray(times.size) { 2.0 }
        val tested = engine().detrendLightCurve(times, flux, errors, preserveNativeSampling = true)
        assertEquals(times.size, tested.size)
        for (i in times.indices) {
            val win = times.indices.filter { times[it] >= times[i]-0.5 && times[it] <= times[i]+0.5 }
            val sorted = win.map { flux[it] }.sorted()
            val center = (sorted[(sorted.size-1)/2] + sorted[sorted.size/2]) / 2.0
            assertEquals(times[i], tested[i].btjd, 0.0)
            assertEquals(flux[i]/center-1.0, tested[i].detrendedFlux, 1e-14)
            assertEquals(2.0/center, tested[i].fluxError!!, 1e-14)
        }
        val monotone = DoubleArray(times.size) { 1000.0 + it % 900 / 10.0 }
        val ramp = engine().detrendLightCurve(times, monotone, preserveNativeSampling = true)
        assertEquals(1000.0 / 1044.95 - 1.0, ramp.first().detrendedFlux, 1e-14)
        assertNotEquals(1000.0 / 1025.55 - 1.0, ramp.first().detrendedFlux, 1e-14)
        assertTrue(ramp.all { it.fluxError == null })
    }
    @Test fun groupedTrendOnlyNormalizesNativeCadencesAcrossGaps() {
        // Algorithmic fixture, not an observed transit. Groups must never replace
        // the original science cadence, and error scaling uses the same trend.
        val times = DoubleArray(7200) { i -> 2100.0 + i / 720.0 + if(i >= 3600) 2.0 else 0.0 }
        val flux = DoubleArray(times.size) { i -> if (i < 3600) 1000.0 else 1100.0 }
        val errors = DoubleArray(times.size) { 2.0 }
        val rows = engine().detrendLightCurve(times,flux,errors,preserveNativeSampling=true,hunterGroupedTrend=true)
        assertEquals(times.size,rows.size)
        for (i in times.indices) {
            assertEquals(times[i], rows[i].btjd, 0.0)
            assertEquals(flux[i], rows[i].rawFlux, 0.0)
            assertEquals(0.0,rows[i].detrendedFlux,1e-14)
            assertEquals(2.0/flux[i],rows[i].fluxError!!,1e-14)
        }
        val small = engine().detrendLightCurve(times.copyOf(100),flux.copyOf(100), errors.copyOf(100),true,true)
        assertEquals(engine().detrendLightCurve(times.copyOf(100),flux.copyOf(100), errors.copyOf(100),true),small)
    }
    @Test fun retainsEqualDuplicatesButDoesNotChooseAConflictingExposure() {
        val t = doubleArrayOf(100.0, 100.0, 100.1, 100.1, 100.2)
        val f = doubleArrayOf(1000.0, 1000.0, 1000.0, 1100.0, 1000.0)
        val err = doubleArrayOf(3.0, 3.0, 3.0, 3.0, 3.0)
        val rows = engine().detrendLightCurve(t, f, err, preserveNativeSampling = true)
        assertEquals(listOf(100.0,100.2), rows.map { it.btjd })
        assertEquals(listOf(100.0,100.1,100.2), engine().detrendLightCurve(t, f, err).map { it.btjd })
    }
}
