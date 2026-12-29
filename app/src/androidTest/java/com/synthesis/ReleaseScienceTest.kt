package com.synthesis

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.synthesis.data.remote.api.MastPortalApi
import com.synthesis.engine.xilon.TessFitsLightCurveEngine
import java.lang.reflect.Proxy
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReleaseScienceTest {
    @Test fun plannedMeridianOnAndroid() {
        val epoch = 1797552000000L
        for (host in com.synthesis.service.GaiaHost.catalog.values) {
            val (time, alt) = host.nextMeridian(epoch, 37.0, 14.0)
            assertTrue(time in epoch..(epoch + 86400000L))
            val (ra, dec) = host.meanOfDate(time)
            val actual = com.synthesis.service.ArSkyTrackerService.computeHorizontalCoordinates(
                ra, dec, 37.0, 14.0, time)
            assertEquals(alt, actual.first, 0.00001)
        }
    }

    @Test fun startAndRecreate() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.recreate()
            scenario.onActivity { activity ->
                assertFalse(activity.isFinishing)
                assertFalse(activity.isDestroyed)
                assertEquals("com.syntesys.debug", activity.packageName)
            }
        }
    }

    @Test fun directIndexPackagedOnDevice() {
        val products = com.synthesis.engine.xilon.TessProductIndex.lookup("150428135")
        assertTrue(products.any { it.sector == 3 && it.uri.endsWith("-0000000150428135-0123-s_lc.fits") })
    }

    @Test fun sectorThreeOnDevice() {
        val api = Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
            arrayOf(MastPortalApi::class.java)) { _, _, _ -> error("offline") } as MastPortalApi
        val engine = TessFitsLightCurveEngine(api, OkHttpClient())
        val bytes = InstrumentationRegistry.getInstrumentation().context.assets.open("sector3.fits").use { it.readBytes() }
        val table = requireNotNull(engine.parseTessFitsLightCurve(bytes))
        assertEquals("150428135", table.headerTicId)
        assertEquals(3, requireNotNull(table.sector))
        assertEquals(table.sector, com.synthesis.engine.xilon.singleTessSector("s0003-s0003"))
        assertTrue(requireNotNull(table.sector) in requireNotNull(
            com.synthesis.engine.xilon.tessSectorRange("s0001-s0003")))
        assertEquals(120.0, requireNotNull(table.nativeCadenceSeconds), 1e-6)
        assertEquals(12370, table.times.size)
        assertEquals("FILTERED_QUALITY_ZERO", table.qualityFlagStatus)
        val rows = engine.detrendLightCurve(table.times, table.fluxes, table.fluxErrors)
        val result = engine.runBoxLeastSquares(rows, 0.5, 0.9 * (rows.last().btjd - rows.first().btjd))
        assertEquals(16.0511039, result.periodogram.first().periodDays, 0.05)
        val residual = engine.afterTransitMask(rows, result)
        assertTrue(residual.isNotEmpty() && residual.size < rows.size)
        val originalTimes = rows.map { it.btjd }.toSet()
        assertTrue(residual.all { it.btjd in originalTimes })
        assertTrue(residual.all { row ->
            val t = row.btjd - result.bestEpochBtjd
            kotlin.math.abs(t - kotlin.math.round(t/result.bestPeriodDays)*result.bestPeriodDays) >
                result.transitDurationHours/48.0
        })
        bytes[20160] = (bytes[20160].toInt() xor 1).toByte()
        assertNull(engine.parseTessFitsLightCurve(bytes))
    }
}
