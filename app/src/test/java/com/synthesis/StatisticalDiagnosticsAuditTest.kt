package com.synthesis

import com.synthesis.engine.exoplanet.BayesianUncertaintyEngine
import com.synthesis.engine.exoplanet.GaussianTailDiagnostic
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class StatisticalDiagnosticsAuditTest {
    private val engine = BayesianUncertaintyEngine()

    @Test fun gaussianTailAgreesWithIndependentHundredDigitOracleIncludingSubnormals() {
        val lines = requireNotNull(javaClass.getResourceAsStream("/statistical_diagnostics/tail-oracle.tsv"))
            .bufferedReader().use { it.readLines().drop(1) }
        assertEquals(954, lines.size)
        for (line in lines) {
            val (sigma, trials, logP, union) = line.split('\t')
            val z = sigma.toDouble()
            val n = trials.toInt()
            val ref = union.toDouble()
            val p = GaussianTailDiagnostic.independentTrialsUpperTail(z, n)
            assertEquals("log tail z=$z", logP.toDouble(), GaussianTailDiagnostic.logUpperTail(z), 2e-12)
            if (ref == 0.0) {
                assertTrue("unrepresentable probability must not appear as zero", p.isNaN())
            } else {
                assertEquals("union z=$z n=$n", ref, p, max(2e-12 * ref, 4 * Double.MIN_VALUE))
            }
        }
        assertTrue(GaussianTailDiagnostic.independentTrialsUpperTail(39.0, Int.MAX_VALUE) > 0.0)
        assertTrue(GaussianTailDiagnostic.independentTrialsUpperTail(39.0, 1).isNaN())
        assertTrue(GaussianTailDiagnostic.independentTrialsUpperTail(7.5, 0).isNaN())
        assertTrue(GaussianTailDiagnostic.independentTrialsUpperTail(Double.NaN, 1).isNaN())
    }

    @Test fun bicPenaltyUsesActualParameterCountsNeverClaimsPlanetProbability() {
        fun diagnostic(k: Int, n: Int = 50) = engine.estimatePosteriorUncertainty(
            dataPointsCount = 50, inTransitPointsCount = 10,
            bicComparison = BayesianUncertaintyEngine.BicComparisonEvidence(n, 1, k, 15.0),
        )
        val simpler = diagnostic(2)
        val complex = diagnostic(5)
        assertEquals((15.0 - ln(50.0)) / 2.0, simpler.logBicEvidenceProxyVsFlat, 1e-14)
        assertEquals((15.0 - 4.0 * ln(50.0)) / 2.0, complex.logBicEvidenceProxyVsFlat, 1e-14)
        assertTrue(simpler.equalPriorBicWeightPercent > complex.equalPriorBicWeightPercent)
        assertTrue(simpler.posteriorProbabilityPercent.isNaN())
        assertTrue(simpler.rawBicPosteriorPercent.isNaN())
        assertTrue(diagnostic(2, 49).equalPriorBicWeightPercent.isNaN())
        assertTrue(diagnostic(50).equalPriorBicWeightPercent.isNaN())
        assertTrue(diagnostic(-1).equalPriorBicWeightPercent.isNaN())
        assertEquals(7.5, diagnostic(1).logBicEvidenceProxyVsFlat, 1e-14)
    }

    @Test fun measurementAssumptionsAreSeparateAndCarterUsesMidpointDuration() {
        val unknown = engine.estimatePosteriorUncertainty(dataPointsCount = 80, inTransitPointsCount = 30,
            transitDepthPpm = 2000.0, transitDurationHours = 4.0, ingressFractionMeasured = 0.25,
            independentTrialsCount = 10)
        assertTrue(unknown.depthErrorPpm.isNaN())
        assertTrue(unknown.timingErrorDays.isNaN())
        assertTrue(unknown.falseAlarmProbabilityFap.isNaN())
        assertTrue(unknown.equalPriorBicWeightPercent.isNaN())
        val whiteNoise = engine.estimatePosteriorUncertainty(dataPointsCount = 80, inTransitPointsCount = 30,
            transitDepthPpm = 2000.0, transitDurationHours = 4.0, ingressFractionMeasured = 0.25,
            integratedWhiteNoiseQ = 20.0)
        assertEquals(100.0, whiteNoise.depthErrorPpm, 1e-12)
        assertEquals(sqrt(3.0 * 1.0 / 2.0) / 20.0 / 24.0, whiteNoise.timingErrorDays, 1e-14)
        assertTrue(whiteNoise.falseAlarmProbabilityFap.isNaN())
        assertTrue(whiteNoise.radiusErrorEarth.isNaN())
    }

    @Test fun weightedEphemerisCovarianceAgreesWithRationalOracleAndPivotsStably() {
        val epochs = listOf(-2, 1, 6, 9)
        val t = listOf(113, 506, 1123, 1512).map { 2459000.0 + it / 64.0 }
        val s = listOf(1.0 / 32, 1.0 / 16, 1.0 / 64, 1.0 / 8)
        val fit = requireNotNull(engine.fitLinearEphemeris(epochs, t, s))
        assertEquals(2459005.733870218, fit.t0Bjd, 5e-10)
        assertEquals(1.9701946068012752, fit.periodDays, 1e-13)
        assertEquals(0.022564150196055205, fit.sigmaT0Days, 1e-13)
        assertEquals(0.004200293813416189, fit.sigmaPeriodDays, 1e-13)
        assertEquals(-7.575883368756641e-05, fit.covT0Period, 1e-14)
        assertEquals(13.158182784272052, fit.chiSquared, 1e-12)
        assertEquals(2, fit.degreesOfFreedom)
        assertEquals(0.0632395144265804, requireNotNull(fit.predictionUncertaintyDays(19.0)), 1e-13)
        val shifted = requireNotNull(engine.fitLinearEphemeris(epochs.map { it + 1_000_000_000 }, t, s))
        assertEquals(requireNotNull(fit.predictionUncertaintyDays(19.0)),
            requireNotNull(shifted.predictionUncertaintyDays(1_000_000_019.0)), 1e-9)
        assertNull(shifted.predictionUncertaintyDays(Double.POSITIVE_INFINITY))
        assertNull(engine.fitLinearEphemeris(listOf(1,1), t.take(2), s.take(2)))
        assertNull(engine.fitLinearEphemeris(epochs, t, listOf(1.0, 0.0, 1.0, 1.0)))
    }
}
