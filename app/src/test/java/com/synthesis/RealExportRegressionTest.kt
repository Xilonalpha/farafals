package com.synthesis

import com.synthesis.data.remote.api.MastPortalApi
import com.synthesis.domain.model.xilon.*
import com.synthesis.engine.xilon.*
import com.synthesis.service.RealVettingPdfExporter
import java.io.File
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class RealExportRegressionTest {
    @Test fun sectorThreeBundle() {
        val api = Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
            arrayOf(MastPortalApi::class.java)) { _,_,_ -> error("offline") } as MastPortalApi
        val engine = TessFitsLightCurveEngine(api, okhttp3.OkHttpClient())
        val file = File("src/androidTest/assets/sector3.fits")
        val table = requireNotNull(engine.parseTessFitsLightCurve(file.readBytes()))
        val tic = requireNotNull(table.headerTicId)
        assertEquals("150428135", tic)
        val rows = engine.detrendLightCurve(table.times,table.fluxes,table.fluxErrors)
        val span = rows.last().btjd - rows.first().btjd
        val b = engine.runBoxLeastSquares(rows,0.5,0.9*span)
        assertTrue(b.isSignificant)
        val pts = engine.buildPhaseFoldedCurve(rows,b.bestPeriodDays,b.bestEpochBtjd,
            b.transitDurationHours,b.transitDepthPpm/1e6)
        val fits = RealFitsBlsResult(tic,"sector3.fits","SPOC","Sector 3",table.fluxColumnName,
            table.totalRows,rows.size,span,b.bestPeriodDays,b.bestEpochBtjd,b.transitDepthPpm,
            b.transitDurationHours,b.sde,null,null,null,null,null,pts,b.periodogram,rows,
            (file.length()/1024).toInt(),qualityFlagStatus=table.qualityFlagStatus,
            detectionStatus=b.detectionStatus,distinctTransitEpochsCount=b.distinctTransitEpochsCount,
            headerTicIdVerified=true,acceptedBeforeBinning=table.times.size,
            nativeCadenceSeconds=table.nativeCadenceSeconds)
        assertTrue(fits.hasUsableTransit)
        val star = MastStarProperties(tic,10.91020012,null,null,null,null,97.0967865903209,-65.5793115481931,null)
        val catalog = ArchivalCrossMatch(ArchivalCatalogStatus.INCOMPLETE_CATALOG_CHECK,
            "TIC $tic","",null,null,null,null,null,null,isBenchmarkTarget=false)
        val detection = XilonDetectionResult(star,"Sector 3","",table.times.size,b.transitDepthPpm,
            b.transitDurationHours,b.bestPeriodDays,Double.NaN,Double.NaN,Double.NaN,null,null,null,
            isHabitableZone=false,verdict=XilonDiscoveryVerdict.REVIEW_REQUIRED,
            verdictTitle="Review",verdictSummary="",archivalCrossMatch=catalog,
            lightCurveSample=pts,analysisLog=emptyList())
        val exporter = RealVettingPdfExporter()
        val csv = File("build/reports/real-export/sector3.csv")
        csv.parentFile!!.mkdirs()
        exporter.writeCsv(csv,tic,detection,null,fits)
        csv.bufferedReader().use { reader ->
            org.apache.commons.csv.CSVFormat.DEFAULT.parse(reader).use { records ->
                for (record in records) assertEquals(7,record.size())
            }
        }
        run {
            val lines = csv.readLines()
            fun metric(s:String,k:String) = lines.single { it.startsWith("metric,$s,$k,") }.split(',')[3]
            assertEquals(tic,metric("target","tic_id"))
            assertEquals(b.bestPeriodDays,metric("target","period_days").toDouble(),1e-10)
            assertEquals("12370",metric("fits_bls","accepted_before_binning"))
            assertEquals(rows.size.toString(),metric("fits_bls","bls_samples"))
            assertEquals("cycles",metric("fits_bls","folded_coordinate_unit"))
            assertEquals("relative_flux_delta",metric("fits_bls","detrended_flux_unit"))
            assertEquals("REVIEW_REQUIRED",metric("catalog_reference","verdict"))
            assertTrue(lines.none { it.startsWith("metric,target,verdict,") })
            assertEquals("UNAVAILABLE",metric("vetting","individual_fap"))
            assertEquals("UNAVAILABLE",metric("vetting","survey_fap"))
            assertEquals("No independently validated null ensemble",metric("vetting","fap_limitation"))
            assertEquals("NOT_RUN",metric("pixels","status"))
            assertEquals("",metric("pixels","events"))
            assertEquals("INTERNAL_REVIEW_ONLY",metric("report","export_scope"))
            assertThrows(IllegalArgumentException::class.java) {
                exporter.writeCsv(csv,tic,detection,null,fits.copy(ticId="25155310"))
            }
        }
    }
}
