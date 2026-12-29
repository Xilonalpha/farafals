package com.synthesis

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.synthesis.data.repository.xilon.decodeXilonDvtPhotometry
import com.synthesis.domain.model.spark.SparkPhaseUnit
import com.synthesis.domain.model.spark.SparkFitStatus
import com.synthesis.domain.model.xilon.MastPhotometryPoint
import com.synthesis.domain.model.xilon.matchedDvtPhotometryProvenance
import com.synthesis.domain.model.xilon.ArchivalCatalogStatus
import com.synthesis.domain.model.xilon.ArchivalCrossMatch
import com.synthesis.domain.model.xilon.MastStarProperties
import com.synthesis.domain.model.xilon.PhaseUnit
import com.synthesis.domain.model.xilon.XilonFoldedPhotometry
import com.synthesis.engine.astrometry.AstrometryEngine
import com.synthesis.engine.exoplanet.TransitDipScannerUtility
import com.synthesis.engine.spark.SynthesisSparkEngine
import com.synthesis.engine.xilon.XilonTransitDetector
import com.synthesis.viewmodel.xilon.XilonPhotometryFence
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import org.junit.Assert.*
import org.junit.Test

class XilonPhotometryResolutionTest {
    private val tic = "110996418"
    private val sector = "s0046-s0046"
    private val period = 15.780519667008681
    private fun source(file: String, sha: String): JsonObject {
        val bytes = GZIPInputStream(requireNotNull(javaClass.getResourceAsStream("/xilon/s0046/$file.json.gz")))
            .use { it.readBytes() }
        assertEquals(sha, MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
            "%02x".format(it.toInt() and 0xff)
        })
        return JsonParser.parseString(bytes.decodeToString()).asJsonObject
    }

    private fun table() = source("table", "6cc63d06f4722b7736e95a389f040bb5e24f3c92bae54944777828f5ac7528ae")
    private fun header() = source("info", "e582953e5679c3c21db77a61bcf69387e92cb7922d47a580e3781dd668d5714f")
        .getAsJsonObject("DV Data Header")

    @Test
    fun realDvtDipAndSparkDoNotReadPlotResolution() = runBlocking {
        val input = requireNotNull(decodeXilonDvtPhotometry(tic, sector, "1", header(), table(), period))
        assertEquals(15_617, input.points.size)
        assertEquals("days", input.provenance.archivePhaseUnit)
        assertEquals(2559.099677453764, input.provenance.epochBtjd!!, 1e-10)
        val star = MastStarProperties(tic, null, null, null, null, null, null, null, null)
        val match = ArchivalCrossMatch(ArchivalCatalogStatus.NASA_TOI_CANDIDATE, "TOI-5171.01", "PC",
            null, null, period, null, null, null, isBenchmarkTarget = false)
        val detector = XilonTransitDetector(AstrometryEngine())
        val scanner = TransitDipScannerUtility()
        val spark = SynthesisSparkEngine()
        fun detect(plotCount: Int) = detector.analyzePhotometricTimeSeries(
            input.points, star, period, sector, "TCE_1", match, 4.052642001723997,
            phaseUnit = input.phaseUnit, provenance = input.provenance, displayPointLimit = plotCount
        )
        val noPlot = detect(0)
        assertSame(input.provenance, noPlot.matchedDvtPhotometryProvenance())
        assertNull(noPlot.copy(sector = "s0045-s0045").matchedDvtPhotometryProvenance())
        assertNull(noPlot.copy(tceName = "TCE_2").matchedDvtPhotometryProvenance())
        assertNull(noPlot.copy(foldedPhotometry = null).matchedDvtPhotometryProvenance())
        val baseline = scanner.scanDvResiduals(noPlot, 3.5)
        val fit = spark.fitFolded(tic, requireNotNull(noPlot.foldedPhotometry))
        assertEquals(11300.530166, noPlot.transitDepthPpm, 1e-4)
        assertEquals(14.55207519, noPlot.signalToNoiseRatio, 1e-7)
        assertEquals(15_617, baseline.analyzedCadences)
        assertEquals(15_617, fit.totalCadences)
        assertSame(input.provenance, fit.provenance)
        val fitBox = requireNotNull(fit.box)
        assertEquals(SparkFitStatus.AVAILABLE, fit.status)
        assertEquals(0.0, fitBox.centerCycles, 1e-12)
        assertEquals(9738.979, fitBox.depthPpm, 0.02)
        assertEquals(15.173877, fitBox.empiricalSignalToNoise, 1e-5)
        assertFalse(fit.isTransitDetected)
        assertNull(baseline.recurrencePeriodCandidateDays)
        for (limit in listOf(80, 160, 320, 16_000)) {
            val result = detect(limit)
            assertEquals(minOf(input.points.size, limit), result.lightCurveSample.size)
            assertTrue(result.lightCurveSample.all { it.displayOnly })
            val dip = scanner.scanDvResiduals(result, 3.5)
            val testedFit = spark.fitFolded(tic, requireNotNull(result.foldedPhotometry))
            assertEquals(baseline.allDips, dip.allDips)
            assertEquals(baseline.noiseFloorPpm, dip.noiseFloorPpm, 0.0)
            assertEquals(fitBox, testedFit.box)
        }
        // Artificial rendering-only mutation of a real archive: never use this as input.
        val hours = XilonFoldedPhotometry(noPlot.foldedPhotometry!!.points.map {
            it.copy(phase = it.phase * period * 24)
        }, PhaseUnit.HOURS_FROM_MID_TRANSIT, period, input.provenance)
        val hoursFit = spark.fitFolded(tic, hours)
        assertEquals(SparkPhaseUnit.HOURS, hoursFit.phaseUnitUsed)
        assertEquals(fitBox.depthPpm, requireNotNull(hoursFit.box).depthPpm, 0.001)
        assertEquals(fitBox.empiricalSignalToNoise, requireNotNull(hoursFit.box).empiricalSignalToNoise, 1e-8)
        val chartOnly = noPlot.copy(foldedPhotometry = null, lightCurveSample = detect(160).lightCurveSample)
        assertEquals(0, scanner.scanDvResiduals(chartOnly, 3.5).analyzedCadences)
        assertNull(scanner.scanDvResiduals(chartOnly, 3.5).primaryDip)
        val dip = requireNotNull(baseline.primaryDip)
        println("TIC_S46_VALID=${fit.totalCadences} DIP=${dip.depthPpm},${dip.snrSigma},${dip.centerPhase} SPARK=${fitBox.depthPpm},${fitBox.empiricalSignalToNoise} bands=${fit.durationBandsEvaluated}")
    }

    @Test
    fun sparkSeparatesMissingPeriodOrEstimableBoxFromAZeroMeasurement() = runBlocking {
        // Deliberately flat synthetic residuals; not observational evidence or a false alarm.
        val points = (0 until 200).map { MastPhotometryPoint(phase = it / 200.0, detrendedFlux = 0.0, modelFlux = null) }
        val spark = SynthesisSparkEngine()
        fun series(count: Int, period: Double?) = XilonFoldedPhotometry(
            points.take(count), PhaseUnit.ORBITAL_PHASE, period, provenance = null,
        )
        val unavailable = spark.fitFolded(tic, series(200, null))
        assertEquals(SparkFitStatus.PERIOD_UNAVAILABLE, unavailable.status)
        assertNull(unavailable.suppliedFoldingPeriodDays)
        assertNull(unavailable.box)
        val short = spark.fitFolded(tic, series(19, 3.0))
        assertEquals(SparkFitStatus.NOT_ENOUGH_VALID_CADENCES, short.status)
        assertNull(short.box)
        val flat = spark.fitFolded(tic, series(200, 3.0))
        assertEquals(SparkFitStatus.NO_ESTIMABLE_BOX, flat.status)
        assertEquals(200, flat.totalCadences)
        assertTrue(flat.durationBandsEvaluated > 0)
        assertFalse(flat.isTransitDetected)
        assertNull(flat.box)
        assertNull(flat.provenance)
    }

    @Test
    fun dvtRejectsWrongEventAndUnexpectedFluxUnitsAndPropagatesCancellation() {
        val header = header()
        val table = table()
        assertNull(decodeXilonDvtPhotometry(tic, "s0001-s0046", "1", header, table, period))
        assertNull(decodeXilonDvtPhotometry(tic, sector, "2", header, table, period))
        assertNull(decodeXilonDvtPhotometry(tic, sector, "1", header, table, null))
        assertThrows(CancellationException::class.java) {
            decodeXilonDvtPhotometry(tic, sector, "1", header, table, period) { throw CancellationException() }
        }
        table.getAsJsonArray("fields")[1].asJsonObject.addProperty("unit", "electrons/s")
        assertNull(decodeXilonDvtPhotometry(tic, sector, "1", header, table, period))
    }

    @Test
    fun targetSwitchAndRepeatRejectLateResultFailureAndFinally() = runBlocking {
        val fence = XilonPhotometryFence()
        val old = fence.renew()
        val gate = CompletableDeferred<Unit>()
        var publications = 0
        val oldWorker = launch {
            try {
                gate.await()
                if (fence.accepts(old)) publications++
            } finally {
                if (fence.accepts(old)) publications++
            }
        }
        kotlinx.coroutines.yield()
        fence.invalidate()
        val new = fence.renew()
        oldWorker.cancelAndJoin()
        assertEquals(0, publications)
        assertFalse(fence.accepts(old))
        assertTrue(fence.accepts(new))
        fence.renew()
        assertFalse(fence.accepts(new))
    }
}
