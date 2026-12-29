package com.synthesis

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import com.synthesis.data.remote.api.MastPortalApi
import com.synthesis.domain.model.xilon.*
import com.synthesis.engine.xilon.*
import com.synthesis.service.RealVettingPdfExporter
import java.io.File
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
@RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
class RealBundleDeviceTest {
    @Test fun sectorThreeBundle() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val api = Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
            arrayOf(MastPortalApi::class.java)) { _,_,_ -> error("offline") } as MastPortalApi
        val engine = TessFitsLightCurveEngine(api, okhttp3.OkHttpClient())
        val file = File(ctx.cacheDir,"sector3.fits")
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().context.assets.open("sector3.fits").use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        }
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
        val ra = 97.0967865903209
        val dec = -65.5793115481931
        val source = InternationalCatalogAudit.sources(ra,dec).first()
        val response = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
            .context.assets.open("toi700-simbad.csv").bufferedReader().use { it.readText() }
        val simbad = InternationalCatalogAudit.parse(source,response,ra,dec,source.urls.first())
            .copy(checkedAtMillis=1797620810000L)
        assertEquals(5,simbad.rows.size)
        val missing = VettingCheckStatus.UNAVAILABLE
        val audit = RealVettingAuditReport(tic,ra,dec,null,null,null,missing,"",
            null,null,null,missing,"",null,null,missing,"",emptyList(),Double.NaN,null,
            missing,"","Review",missing,"",true,fits.dataUri,listOf(simbad))
        val bundle = exporter.exportVettingBundle(ctx,detection,audit,fits)
        try {
            val lines = bundle.csvFile.readLines()
            fun metric(s:String,k:String) = lines.single { it.startsWith("metric,$s,$k,") }.split(',')[3]
            assertEquals(tic,metric("target","tic_id"))
            assertEquals(b.bestPeriodDays,metric("target","period_days").toDouble(),1e-10)
            assertEquals("12370",metric("fits_bls","accepted_before_binning"))
            assertEquals(rows.size.toString(),metric("fits_bls","bls_samples"))
            assertEquals("UNAVAILABLE",metric("vetting","individual_fap"))
            assertEquals("NOT_RUN",metric("pixels","status"))
            assertEquals("",metric("pixels","events"))
            assertEquals("INTERNAL_REVIEW_ONLY",metric("report","export_scope"))
            bundle.csvFile.bufferedReader().use { reader ->
                org.apache.commons.csv.CSVFormat.DEFAULT.parse(reader).use { records ->
                    val entries = records.filter { it[1] == "international_catalog" }.associateBy { it[2] }
                    assertEquals(simbad.query,entries.getValue("SIMBAD_query")[3])
                    assertEquals(simbad.status,entries.getValue("SIMBAD_status")[3])
                    assertEquals(simbad.checkedAtMillis.toString(),entries.getValue("SIMBAD_checked_at")[3])
                    simbad.rows.forEachIndexed { index, text ->
                        val row = entries.getValue("SIMBAD_row_$index")
                        assertEquals(7,row.size())
                        assertEquals(text,row[3])
                        assertEquals(simbad.endpoint,row[5])
                    }
                }
            }
            PdfRenderer(ParcelFileDescriptor.open(bundle.pdfFile,ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
                assertTrue(pdf.pageCount >= 2)
                for (i in 0 until pdf.pageCount) pdf.openPage(i).use { page ->
                    assertEquals(595,page.width)
                    assertEquals(842,page.height)
                    val bitmap = android.graphics.Bitmap.createBitmap(595,842,android.graphics.Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val pixels = IntArray(595*842)
                    bitmap.getPixels(pixels,0,595,0,0,595,842)
                    assertTrue(pixels.count { it != android.graphics.Color.WHITE } > 100)
                    bitmap.recycle()
                }
            }
            val dir = File(ctx.cacheDir,"real-export").apply { mkdirs() }
            bundle.pdfFile.copyTo(File(dir,"sector3.pdf"),overwrite=true)
            bundle.csvFile.copyTo(File(dir,"sector3.csv"),overwrite=true)
            assertThrows(IllegalArgumentException::class.java) {
                exporter.exportVettingBundle(ctx,detection,null,fits.copy(ticId="25155310"))
            }
        } finally {
            bundle.pdfFile.delete()
            bundle.csvFile.delete()
        }
    }
}
