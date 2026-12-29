package com.synthesis

import com.synthesis.data.remote.dto.TessObjectOfInterestDto
import com.synthesis.data.repository.exoplanet.PublicSpectralDatasetRegistry
import com.synthesis.domain.model.*
import com.synthesis.domain.model.exoplanet.*
import com.synthesis.domain.model.xilon.*
import com.synthesis.engine.anomaly.AnomalyDetector
import com.synthesis.engine.astrometry.AstrometryEngine
import com.synthesis.engine.correlation.CorrelationEngine
import com.synthesis.engine.cosmology.BigBangCosmologyEngine
import com.synthesis.engine.exoplanet.*
import com.synthesis.engine.flight.MissionFlightBenchmarkEngine
import com.synthesis.engine.hypothesis.HypothesisEngine
import com.synthesis.engine.normalizer.DataNormalizer
import com.synthesis.engine.discovery.PatternDetector
import com.synthesis.engine.physics.AstrophysicsConstants
import com.synthesis.engine.xilon.XilonTransitDetector
import com.synthesis.service.CelestronNexStarDriverService
import com.synthesis.service.FitsImageParser
import com.synthesis.service.TelescopeMotorControlService
import com.synthesis.service.TelescopeVisionPhotometryEngine
import com.synthesis.ui.components.exoplanet.TtvOrbitD3HtmlBuilder
import com.synthesis.ui.components.exoplanet.buildHtmlFromXilonDetection
import com.synthesis.ui.screens.xilon.binPhotometry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Comprehensive regression & independent scientific benchmark suite covering
 * root causes identified in SINTESYS_AUDIT_GOOGLE_AI_STUDIO_v21 (SYN-001..SYN-400).
 */
class AuditV21RegressionTest {

    // =========================================================================
    // 1. INDEPENDENT ASTROPHYSICAL BENCHMARKS
    // =========================================================================

    @Test
    fun testKempton2018TsmAndInputValidation_SYN001_SYN010() {
        val finder = ExoplanetCandidateFinder()
        val tsmEngine = AtmosphericTsmEngine(finder)

        // Kempton et al. (2018), PASP 130, 114401 exact formula:
        // TSM = S * (R_p^3 * T_eq) / (M_p * R_s^2) * 10^(-m_J / 5)
        // R_p = 2.5 R_Earth (scale factor S = 1.26), M_p = 7.0 M_Earth, R_s = 0.5 R_Sun, T_eq = 500 K, m_J = 10.0:
        // TSM = 1.26 * (15.625 * 500) / (7.0 * 0.25) * 10^(-2) = 56.25
        val score = tsmEngine.calculateAtmosphericScore(
            candidateName = "Benchmark Sub-Neptune",
            ticId = "100001",
            planetRadiusEarth = 2.5,
            measuredMassEarth = 7.0,
            equilibriumTempK = 500.0,
            stellarRadiusSun = 0.5,
            jMagnitude = 10.0,
            kMagnitude = 9.5,
            massProvenance = "Mass"
        )
        assertEquals("TSM must match Kempton et al. (2018) analytic value 56.25", 56.25, score.tsmScore, 0.05)

        // SYN-010: Invalid physical inputs (NaN / <=0) must return NaN / INVALID_INPUT instead of silently clamping
        val badScore = tsmEngine.calculateAtmosphericScore(
            candidateName = "Bad NaN",
            ticId = "100002",
            planetRadiusEarth = Double.NaN,
            measuredMassEarth = 5.0,
            equilibriumTempK = 400.0,
            stellarRadiusSun = 1.0,
            jMagnitude = 9.0,
            kMagnitude = 8.5
        )
        assertTrue("NaN planet radius must produce NaN tsmScore rather than clamped value", badScore.tsmScore.isNaN())
        assertTrue("NaN planet radius must flag INVALID_INPUT", badScore.jwstRecommendation.contains("INVALID_INPUT"))
    }

    @Test
    fun testKopparapu2013HabitableZoneAndOutOfDomain_SYN051() {
        // Solar benchmark (Kopparapu et al. 2013/2014, Teff=5778 K, L=1.0 L_sun):
        // Recent Venus ~0.75 AU, Runaway Greenhouse ~0.95..0.99 AU, Max Greenhouse ~1.67..1.70 AU, Early Mars ~1.77 AU
        val sunHz = AstrophysicsConstants.kopparapuHabitableZoneBoundsAu(starTeffK = 5778.0, luminositySun = 1.0)
        assertTrue("Sun must be inside Kopparapu 2600..7200 K domain", sunHz.isWithinKopparapuDomain)
        assertEquals(0.75, sunHz.recentVenusAu, 0.03)
        assertEquals(0.95, sunHz.runawayGreenhouseAu, 0.06)
        assertEquals(1.68, sunHz.maxGreenhouseAu, 0.06)
        assertEquals(1.77, sunHz.earlyMarsAu, 0.04)

        // SYN-051: Out-of-domain Teff (10000 K A-star) must report OUT_OF_DOMAIN
        val hotStarHz = AstrophysicsConstants.kopparapuHabitableZoneBoundsAu(starTeffK = 10_000.0, luminositySun = 25.0)
        assertFalse("Teff=10000 K is outside Kopparapu [2600, 7200] K domain", hotStarHz.isWithinKopparapuDomain)
        assertTrue("Out-of-domain bounds must be NaN rather than extrapolated via clamp", hotStarHz.runawayGreenhouseAu.isNaN())
    }

    @Test
    fun testKeplerThirdLawAndPlanckBlackbodyBenchmarks() {
        // Earth around Sun: M = 1.0 M_sun, P = 365.25636 d => a = 1.000 AU
        assertEquals(1.0, AstrophysicsConstants.semiMajorAxisAu(1.0, 365.25636), 1e-4)

        // Kepler-10 b check: M_s = 0.91 M_sun, P = 0.837495 d => a = 0.01685 AU
        assertEquals(0.01685, AstrophysicsConstants.semiMajorAxisAu(0.91, 0.837495), 1e-4)

        // Wien's displacement law check on Planck spectral radiance at T = 5778 K (peak ~501.5 nm)
        val bPeak = AstrophysicsConstants.planckSpectralRadiance(501.5e-9, 5778.0)
        val bBlue = AstrophysicsConstants.planckSpectralRadiance(350.0e-9, 5778.0)
        val bRed = AstrophysicsConstants.planckSpectralRadiance(900.0e-9, 5778.0)
        assertTrue("Planck radiance at Wien peak (~501.5 nm) must exceed 350 nm and 900 nm", bPeak > bBlue && bPeak > bRed)
    }

    @Test
    fun testBigBangCosmologyEqualityVsAccelerationAndDomain_SYN013_SYN014() {
        val cosmo = BigBangCosmologyEngine()
        val snapEq = cosmo.evaluateAtRedshift(0.30)
        val snapAccel = cosmo.evaluateAtRedshift(0.63)
        assertTrue("At z=0.30, snapshot must be in valid domain", snapEq.isWithinValidatedDomain)
        assertTrue("At z=0.63, lookback time must exceed lookback at z=0.30", snapAccel.lookbackTimeBillionYears > snapEq.lookbackTimeBillionYears)
        assertTrue(
            "Acceleration onset epoch (~0.63) must be distinguished from matter-Lambda equality (~0.30)",
            cosmo.epochs.any { it.summary.contains("0.63") || it.summary.contains("0.30") }
        )

        // SYN-014: zInput > 1100 must NOT silently clamp without reporting out-of-domain
        val snapHighZ = cosmo.evaluateAtRedshift(5000.0)
        assertFalse("z=5000 exceeds recombination domain [0, 1100]", snapHighZ.isWithinValidatedDomain)
    }

    @Test
    fun testEnergyBalanceClimateConvergenceAndExclusiveState_SYN015_SYN017_SYN018() {
        val climate = EnergyBalanceClimateEngine()
        val earthResult = climate.simulateClimate(
            planetName = "Earth Benchmark",
            stellarInsolationSolar = 1.0,
            co2LevelBar = 0.0004,
            surfacePressureBar = 1.0
        )
        assertTrue("Earth benchmark must converge", earthResult.converged)
        assertTrue("Residual temperature delta must be tiny (got ${earthResult.convergenceResidualK})", earthResult.convergenceResidualK < 0.05)

        val coldResult = climate.simulateClimate("Cold World", stellarInsolationSolar = 0.25, co2LevelBar = 0.0001, surfacePressureBar = 1.0)
        assertEquals("Very low insolation must resolve exclusively to SNOWBALL_GLACIATED", ClimateRegime.SNOWBALL_GLACIATED, coldResult.climateRegime)
        assertEquals("Snowball ice latitude must be 0 deg", 0.0, coldResult.polarIceLatitudeDeg, 1e-6)

        val hotResult = climate.simulateClimate("Venus-like", stellarInsolationSolar = 2.0, co2LevelBar = 10.0, surfacePressureBar = 10.0)
        assertEquals("Extreme insolation must resolve exclusively to RUNAWAY_GREENHOUSE", ClimateRegime.RUNAWAY_GREENHOUSE, hotResult.climateRegime)
        assertEquals("Runaway greenhouse has no polar ice (90 deg)", 90.0, hotResult.polarIceLatitudeDeg, 1e-6)
    }

    @Test
    fun testBayesianWeightedEphemerisAndSingleTransitPeriod_SYN024_SYN025() {
        val bayes = BayesianUncertaintyEngine()
        // SYN-025: Single transit -> period cannot be constrained
        val single = bayes.estimatePosteriorUncertainty(
            integratedWhiteNoiseQ = 12.0,
            dataPointsCount = 1000,
            inTransitPointsCount = 20,
            transitDepthPpm = 1500.0,
            transitDurationHours = 3.0,
            numTransitsObserved = 1
        )
        assertFalse("Single transit cannot constrain orbital period", single.isPeriodIdentifiable)

        // Multiple transits with explicit observed mid-transit epochs t_i = 1000.0 + n_i * 5.0 with sigma = 0.001 d
        val fit = bayes.fitLinearEphemeris(
            epochIndices = listOf(0, 1, 10),
            midTransitTimesBjd = listOf(1000.0, 1005.0, 1050.0),
            timingErrorsDays = listOf(0.001, 0.001, 0.001)
        )
        assertNotNull("Weighted linear ephemeris fit must succeed for >=2 distinct epochs", fit)
        assertEquals(5.0, fit!!.periodDays, 1e-9)
        assertEquals(1000.0, fit.t0Bjd, 1e-9)
        // Analytical WLS sigma_P for n = {0, 1, 10}, sigma_t = 0.001: sqrt(3/182) * 0.001 = 0.00012839 d
        assertEquals("Weighted ephemeris regression sigma_P must match analytical WLS", 0.0001284, fit.sigmaPeriodDays, 1e-5)

        val multi = bayes.estimatePosteriorUncertainty(
            integratedWhiteNoiseQ = 15.0,
            dataPointsCount = 5000,
            inTransitPointsCount = 60,
            transitDepthPpm = 1500.0,
            transitDurationHours = 3.0,
            numTransitsObserved = 3,
            ingressFractionMeasured = 0.15,
            consecutiveEpochsVerified = true
        )
        assertTrue("Verified consecutive epochs with measured ingress must identify period uncertainty", multi.isPeriodIdentifiable)
        val unverified = bayes.estimatePosteriorUncertainty(
            integratedWhiteNoiseQ = 15.0,
            dataPointsCount = 5000,
            inTransitPointsCount = 60,
            transitDepthPpm = 1500.0,
            transitDurationHours = 3.0,
            numTransitsObserved = 3,
            ingressFractionMeasured = 0.15
        )
        assertFalse("Unverified epoch spacing must not identify period uncertainty", unverified.isPeriodIdentifiable)
        assertTrue(unverified.periodErrorDays.isNaN())
    }

    @Test
    fun testExomoonHillStabilitySeparateEccentricities_SYN036() {
        val exomoonEngine = ExomoonTidalOceanEngine()
        // SYN-036: Circular planet (e_p=0) + eccentric moon (e_m=0.05) vs eccentric planet (e_p=0.55) + circular moon (e_m=0)
        // At 1 Jupiter mass, 1 AU, R_H ≈ 10.2e6 km; Domingos (2006) r_crit = 0.4895*R_H*(1 - 1.0305*e_p - 0.2738*e_m)
        // For e_p=0, e_m=0.05: r_crit ≈ 4.9e6 km -> moon at 3.0e6 km is STABLE
        // For e_p=0.55, e_m=0.0: r_crit ≈ 2.16e6 km -> moon at 3.0e6 km is UNSTABLE!
        val circularPlanetEccMoon = exomoonEngine.analyzeExomoonAndTidalOcean(
            moonName = "Moon A", hostPlanet = "Planet A", hostStar = "Star A",
            planetMassJupiter = 1.0, stellarMassSun = 1.0, planetSemiMajorAxisAu = 1.0,
            moonMassEarth = 0.5, moonRadiusEarth = 0.8, semiMajorAxisMoonKm = 3_000_000.0,
            orbitalEccentricity = 0.05, planetOrbitalEccentricity = 0.0, surfaceTemperatureK = 200.0
        )
        val eccPlanetCircularMoon = exomoonEngine.analyzeExomoonAndTidalOcean(
            moonName = "Moon B", hostPlanet = "Planet B", hostStar = "Star B",
            planetMassJupiter = 1.0, stellarMassSun = 1.0, planetSemiMajorAxisAu = 1.0,
            moonMassEarth = 0.5, moonRadiusEarth = 0.8, semiMajorAxisMoonKm = 3_000_000.0,
            orbitalEccentricity = 0.0, planetOrbitalEccentricity = 0.55, surfaceTemperatureK = 200.0
        )
        assertTrue("Eccentric moon (e_m=0.05) must have positive tidal heating", circularPlanetEccMoon.tidalHeatFluxWattsM2 > 0.0)
        assertEquals("Circular moon (e_m=0.0) must have zero tidal heating even when planet is eccentric", 0.0, eccPlanetCircularMoon.tidalHeatFluxWattsM2, 1e-9)
        assertTrue("Moon at 3e6 km around circular planet (e_p=0, e_m=0.05) must be Hill-stable", circularPlanetEccMoon.isDynamicallyStable)
        assertFalse("Moon at 3e6 km around eccentric planet (e_p=0.55, e_m=0) must be Hill-unstable (Domingos 2006)", eccPlanetCircularMoon.isDynamicallyStable)
    }

    @Test
    fun testTelescopePhotometryRelativeDepthAndChi2Unavailable_SYN043_SYN044() {
        val periodicEngine = PeriodicTransitAnalysisEngine()
        val photometryEngine = TelescopeVisionPhotometryEngine(periodicEngine)

        // SYN-043: F_out = 0.8, F_in = 0.792 => relative depth = (0.8 - 0.792) / 0.8 = 0.01 = 10,000 ppm (NOT 8,000 ppm!)
        // For 20 samples, windowSize = (20 / 6).coerceIn(3, 20) = 3, so inject exact 3-point box transit.
        val samples = (0 until 20).map { i ->
            val inTransit = i in 8..10
            val flux = if (inTransit) 0.792 else 0.800
            FramePhotometrySample(
                frameIndex = i.toLong(),
                timestampMs = i * 300_000L,
                timeMinutes = i * 5.0,
                bjd = 2460500.0 + i * (5.0 / 1440.0),
                targetFlux = flux * 10_000.0,
                comparisonFlux = 10_000.0,
                relativeFlux = flux,
                normalizedFlux = flux,
                fluxError = 0.0, // SYN-044: missing error => chi2 must be unavailable (NaN, chiSquaredAvailable=false)
                targetX = 50f,
                targetY = 50f,
                driftXPix = 0f,
                driftYPix = 0f,
                seeingFwhmPix = 2.0f,
                skyBackgroundAdu = 10.0
            )
        }
        val fit = photometryEngine.invertTransitLightCurve(samples, hostStarRadiusSolar = 1.0)
        assertEquals("Relative depth (0.8 - 0.792)/0.8 must be 10000 ppm", 10_000.0, fit.depthPpm, 50.0)
        assertFalse("Missing photometric uncertainties must yield chiSquaredAvailable=false", fit.chiSquaredAvailable)
        assertTrue("Missing photometric uncertainties must yield NaN chiSquared (not 0.0)", fit.chiSquared.isNaN())
    }

    @Test
    fun testFitsBitpix32Precision_SYN082() {
        val parser = FitsImageParser()
        // SYN-082: 16777217 cannot be represented exactly in Float32; Double buffer must preserve it exactly
        val header = buildString {
            append("SIMPLE  =                    T                                                  ")
            append("BITPIX  =                   32                                                  ")
            append("NAXIS   =                    2                                                  ")
            append("NAXIS1  =                    2                                                  ")
            append("NAXIS2  =                    2                                                  ")
            append("END                                                                             ")
            while (length < 2880) append(' ')
        }.toByteArray(Charsets.US_ASCII)

        val buf = ByteBuffer.allocate(2880 + 16).order(ByteOrder.BIG_ENDIAN)
        buf.put(header)
        buf.putInt(16777217)
        buf.putInt(16777218)
        buf.putInt(100)
        buf.putInt(200)

        val img = parser.parseFitsImage(buf.array(), applySnrFilter = false)
        assertNotNull("Double precision pixel buffer must be retained for BITPIX=32", img.doublePixels)
        assertEquals("16777217 must be preserved exactly in Double buffer", 16777217.0, img.doublePixels!![0], 0.0)
        assertEquals("16777218 must be preserved exactly in Double buffer", 16777218.0, img.doublePixels!![1], 0.0)
    }

    // =========================================================================
    // 2. STATISTICS, NORMALIZATION, CATALOGS & PROVENANCE
    // =========================================================================

    @Test
    fun testDataNormalizerUncertaintyScalingAndSeismicScales_SYN067_SYN224() {
        val normalizer = DataNormalizer()
        // SYN-224: 68 ± 1.8 °F => 20.0 ± 1.0 °C (factor 5/9); 1000 ± 10 hPa => 100.0 ± 1.0 kPa (factor 1/10)
        val tempObs = Observation(
            id = "t1", investigationId = "inv", sourceId = "s", sourceName = "S", entity = "E",
            timestamp = 1700000000000L, location = null,
            measurement = Measurement(value = 68.0, unit = "°F"),
            rawData = "68F", normalizedData = "", uncertainty = 1.8f, observationType = ObservationType.ATMOSPHERIC
        )
        val normTemp = normalizer.normalize(tempObs)
        assertEquals(20.0, normTemp.measurement, 1e-4)
        assertEquals("°C", normTemp.unit)
        assertEquals("Fahrenheit uncertainty 1.8 must scale by 5/9 to 1.0 °C", 1.0f, normTemp.uncertainty, 1e-4f)

        val pressObs = Observation(
            id = "p1", investigationId = "inv", sourceId = "s", sourceName = "S", entity = "E",
            timestamp = 1700000000000L, location = null,
            measurement = Measurement(value = 1000.0, unit = "hPa"),
            rawData = "1000hPa", normalizedData = "", uncertainty = 10.0f, observationType = ObservationType.ATMOSPHERIC
        )
        val normPress = normalizer.normalize(pressObs)
        assertEquals(100.0, normPress.measurement, 1e-4)
        assertEquals("kPa", normPress.unit)
        assertEquals("hPa uncertainty 10 must scale by 1/10 to 1.0 kPa", 1.0f, normPress.uncertainty, 1e-4f)

        // SYN-067: Seismic magnitude scales ML, mb, Ms, Mw must NOT be collapsed into Mw
        assertEquals("ML", normalizer.standardizeUnit("ML"))
        assertEquals("mb", normalizer.standardizeUnit("mb"))
        assertEquals("Ms", normalizer.standardizeUnit("Ms"))
        assertEquals("Mw", normalizer.standardizeUnit("Mw"))
        assertNotEquals("Generic 'magnitude' must NOT be mislabeled as Mw", "Mw", normalizer.standardizeUnit("magnitude"))
    }

    @Test
    fun testCorrelationZeroRetentionAndSimultaneousImportControl_SYN039_SYN054() = runBlocking {
        val normalizer = DataNormalizer()
        val corrEngine = CorrelationEngine(normalizer)

        // SYN-039: Valid zeros [0, 1, 2, ...] must NOT be discarded!
        val t0 = 1700000000000L
        val obs = (0..5).flatMap { i ->
            val v = i.toDouble()
            listOf(
                Observation(
                    id = "z_a_$i", investigationId = "inv", sourceId = "srcA", sourceName = "A", entity = "Station",
                    timestamp = t0 + i * 3_600_000L, location = null,
                    measurement = Measurement(value = v, unit = "°C"),
                    rawData = "$v", normalizedData = "", uncertainty = 0.1f,
                    observationType = ObservationType.ATMOSPHERIC, timestampIsEventTime = true
                ),
                Observation(
                    id = "z_b_$i", investigationId = "inv", sourceId = "srcB", sourceName = "B", entity = "Station",
                    timestamp = t0 + i * 3_600_000L, location = null,
                    measurement = Measurement(value = v * 2.0, unit = "kPa"),
                    rawData = "${v * 2}", normalizedData = "", uncertainty = 0.1f,
                    observationType = ObservationType.ATMOSPHERIC, timestampIsEventTime = true
                )
            )
        }
        val correlations = corrEngine.findCorrelations(obs)
        val statCorr = correlations.firstOrNull { it.correlationType == CorrelationType.STATISTICAL }
        assertNotNull("Perfect linear correlation including valid 0.0 must be detected", statCorr)
        assertTrue("Pearson |r| must be ~1.0 (got ${statCorr!!.strength})", statCorr.strength > 0.99f)

        // SYN-054: Events imported at same fetchedAtMs with timestampIsEventTime=false must yield 0 temporal coincidences
        val unverifiedObs = (0..3).flatMap { i ->
            listOf(
                Observation(
                    id = "nv_a_$i", investigationId = "inv", sourceId = "catA", sourceName = "CatA", entity = "ObjA$i",
                    timestamp = t0, location = null, fetchedAtMs = t0, timestampIsEventTime = false,
                    measurement = Measurement(value = i + 1.0, unit = "u1"),
                    rawData = "", normalizedData = "", uncertainty = 0.0f, observationType = ObservationType.ASTRONOMICAL
                ),
                Observation(
                    id = "nv_b_$i", investigationId = "inv", sourceId = "catB", sourceName = "CatB", entity = "ObjB$i",
                    timestamp = t0, location = null, fetchedAtMs = t0, timestampIsEventTime = false,
                    measurement = Measurement(value = i + 2.0, unit = "u2"),
                    rawData = "", normalizedData = "", uncertainty = 0.0f, observationType = ObservationType.GEOLOGICAL
                )
            )
        }
        val unverifiedCorrs = corrEngine.findCorrelations(unverifiedObs)
        assertTrue("Unverified import-time timestamps must NOT produce temporal coincidences", unverifiedCorrs.none { it.correlationType == CorrelationType.TEMPORAL })
    }

    @Test
    fun testAnomalyDetectorZeroExpectedAndPatternDetectorIdenticalTimestamps_SYN065_SYN221() = runBlocking {
        // SYN-065: expected=0.0, observed=2.0 -> absolute deviation = 2.0, relative percent undefined (NaN)
        val detector = AnomalyDetector()
        val series = (0 until 8).map { i ->
            val v = if (i == 7) 2.0 else 0.0
            Observation(
                id = "an_$i", investigationId = "inv", sourceId = "s", sourceName = "S", entity = "Sensor",
                timestamp = 1700000000000L + i * 60_000L, location = null,
                measurement = Measurement(value = v, unit = "m/s", expectedValue = 0.0),
                rawData = "$v", normalizedData = "", uncertainty = 0.05f, observationType = ObservationType.ATMOSPHERIC
            )
        }
        assertTrue("Zero baseline dispersion cannot establish a finite Z-score", detector.detectAnomalies(series).isEmpty())
        val dispersedSeries = series.mapIndexed { i, obs ->
            if (i == 7) obs else obs.copy(measurement = obs.measurement.copy(value = (i - 3) * 0.01))
        }
        val anomalies = detector.detectAnomalies(dispersedSeries)
        val a = anomalies.first { it.observationId == "an_7" }
        assertEquals(2.0, a.deviation, 1e-6)
        assertTrue(
            "Percent deviation relative to expected=0.0 is mathematically undefined (must be NaN)",
            a.deviationPercent.isNaN()
        )

        // SYN-221: Identical timestamps must NOT produce a fabricated slope "per day"
        val patternDetector = PatternDetector(DataNormalizer())
        val identicalTimeObs = (0 until 6).map { i ->
            Observation(
                id = "id_t_$i", investigationId = "inv", sourceId = "s", sourceName = "S", entity = "Target",
                timestamp = 1700000000000L, location = null, timestampIsEventTime = true,
                measurement = Measurement(value = i.toDouble(), unit = "°C"),
                rawData = "$i", normalizedData = "", uncertainty = 0.1f, observationType = ObservationType.ATMOSPHERIC
            )
        }
        val patterns = patternDetector.detectHiddenPatterns(identicalTimeObs)
        assertTrue("Identical timestamps must NOT produce a trend-per-day predictive signal", patterns.none { it.patternType == PatternType.PREDICTIVE_SIGNAL })
    }

    @Test
    fun testHypothesisEngineScopedIdsAndEmptyInput_SYN195_SYN196() = runBlocking {
        val engine = HypothesisEngine()
        // SYN-196: Empty input must not fabricate active/supported hypotheses (only zero-confidence PENDING insufficient-data sentinel)
        val emptyResult = engine.generateHypotheses(emptyList(), emptyList(), emptyList())
        assertTrue(
            "Empty input must emit no supported/positive-confidence hypotheses",
            emptyResult.all { it.status == HypothesisStatus.PENDING && it.confidence == 0f }
        )

        // SYN-195: Two distinct investigations must generate non-colliding hypothesis IDs
        val obs1 = listOf(
            Observation(
                id = "inv1_o1", investigationId = "inv_alpha", sourceId = "s1", sourceName = "S1", entity = "E",
                timestamp = 1700000000000L, location = null, measurement = Measurement(1.0, "u"),
                rawData = "", normalizedData = "", uncertainty = 0.1f, observationType = ObservationType.ASTRONOMICAL
            )
        )
        val obs2 = listOf(
            Observation(
                id = "inv2_o1", investigationId = "inv_beta", sourceId = "s1", sourceName = "S1", entity = "E",
                timestamp = 1700000000000L, location = null, measurement = Measurement(1.0, "u"),
                rawData = "", normalizedData = "", uncertainty = 0.1f, observationType = ObservationType.ASTRONOMICAL
            )
        )
        val h1 = engine.generateHypotheses(obs1, emptyList(), emptyList())
        val h2 = engine.generateHypotheses(obs2, emptyList(), emptyList())
        assertTrue("Both investigations should generate hypotheses", h1.isNotEmpty() && h2.isNotEmpty())
        assertTrue("Hypothesis IDs from two distinct investigations must NEVER collide", h1.map { it.id }.toSet().intersect(h2.map { it.id }.toSet()).isEmpty())
    }

    @Test
    fun testExoplanetCandidateFinderControlsAndRegistryAlias_SYN333_SYN336_SYN337_SYN340() {
        // SYN-333: Exact canonical/alias lookup must NOT match "WASP-39 bb" to "WASP-39 b"
        val registry = PublicSpectralDatasetRegistry()
        assertNotNull("Exact WASP-39 b must resolve", registry.findBenchmarkByTargetName("WASP-39 b"))
        assertNull("Non-existent WASP-39 bb must NOT partially match WASP-39 b", registry.findBenchmarkByTargetName("WASP-39 bb"))

        val finder = ExoplanetCandidateFinder()
        // SYN-340: Negative period must be rejected
        assertNull("Negative period must return null anomaly", finder.detectAstrophysicalAnomaly(-2.0, 2.0, 5.0, 500.0, false))

        // SYN-336 & SYN-337: Single-parameter TOI must NOT reach max score 1.0, and UNCONFIRMED must NOT be parsed as CONFIRMED
        val sparseDto = TessObjectOfInterestDto(
            toi = 99999.01,
            tid = 99999999L,
            tfopwgDisp = "UNCONFIRMED",
            plRadE = 1.5
        )
        val candidates = finder.rankCandidates(listOf(sparseDto))
        assertEquals(1, candidates.size)
        val sparseCandidate = candidates.first()
        assertNotEquals("UNCONFIRMED must NEVER parse as CP", TfopwgDisposition.CP, sparseCandidate.disposition)
        assertNotEquals("UNCONFIRMED must NEVER parse as KP", TfopwgDisposition.KP, sparseCandidate.disposition)
        assertTrue("Single-parameter candidate must be penalized below 0.75 and not flagged unvetted (got ${sparseCandidate.worthInvestigatingScore})", sparseCandidate.worthInvestigatingScore < 0.75f && !sparseCandidate.isUnvettedCandidate)

        val completeDto = sparseDto.copy(
            toi = 99999.02,
            tid = 99999998L,
            tfopwgDisp = "PC",
            plTranDep = 2500.0,
            stTmag = 9.5,
            plEqt = 290.0,
            plOrbPer = 14.0,
            plInsol = 1.0,
            stTeff = 5772.0
        )
        val completeCandidate = finder.rankCandidates(listOf(completeDto)).first()
        assertTrue(
            "Complete multi-parameter candidate must strictly outrank single-parameter candidate",
            completeCandidate.worthInvestigatingScore > sparseCandidate.worthInvestigatingScore
        )
    }

    @Test
    fun testXilonDetectorSecondaryCoverageNotTested_SYN342() {
        val astrometry = AstrometryEngine()
        val detector = XilonTransitDetector(astrometry)
        val star = MastStarProperties(
            ticId = "150428135", tMag = 10.9, teff = 3480.0,
            radiusSun = 0.42, massSun = 0.415, distancePc = 31.1,
            ra = 97.0957, dec = -65.5786, luminosity = 0.023
        )
        // Points ONLY around primary transit (phase [-0.15, +0.15]), ZERO points near secondary phase 0.5!
        val primaryOnlyCurve = (-15..15).map { i ->
            val phase = i * 0.01
            val flux = if (abs(phase) < 0.03) 0.997 else 1.0
            MastPhotometryPoint(phase = phase, detrendedFlux = flux, modelFlux = flux)
        }
        val result = detector.analyzePhotometricTimeSeries(
            rawPoints = primaryOnlyCurve,
            star = star,
            periodDays = 10.0,
            sector = "Sector 11",
            tceName = "TCE_1",
            archivalMatch = ArchivalCrossMatch(
                status = ArchivalCatalogStatus.POTENTIAL_NEW_SIGNAL,
                canonicalName = "TIC 150428135",
                officialDisposition = "PC",
                discoveryYear = null,
                discoveryFacility = "TESS",
                literaturePeriodDays = null,
                literatureDurationHours = null,
                literatureDepthPpm = null,
                literatureRadiusEarth = null,
                isBenchmarkTarget = false
            ),
            phaseUnit = PhaseUnit.ORBITAL_PHASE
        )
        // SYN-342: Missing phase 0.5 coverage must flag secondaryEclipseTested = false and log NOT TESTED
        assertFalse("Missing phase ±0.5 coverage must set secondaryEclipseTested=false", result.secondaryEclipseTested)
        assertTrue("Analysis log must state NOT TESTED for secondary eclipse", result.analysisLog.any { it.contains("NOT TESTED", ignoreCase = true) })
    }

    // =========================================================================
    // 3. HARDWARE PARSERS, REPORTS, CRYPTOGRAPHIC DOSSIERS & UI HELPERS
    // =========================================================================

    @Test
    fun testTelescopeAndNexStarStrictParsers_SYN143_SYN304() {
        // SYN-143: TelescopeMotorControlService strict sexagesimal RA/Dec parser
        assertNull("12:abc:30 must be rejected", TelescopeMotorControlService.parseRaToHoursOrNull("12:abc:30"))
        assertNull("12:75:00 (minutes >= 60) must be rejected", TelescopeMotorControlService.parseRaToHoursOrNull("12:75:00"))
        assertNull("25:00:00 (hours >= 24) must be rejected", TelescopeMotorControlService.parseRaToHoursOrNull("25:00:00"))
        assertEquals(12.5, TelescopeMotorControlService.parseRaToHoursOrNull("12:30:00")!!, 1e-6)

        assertNull("+95:00:00 (Dec > 90) must be rejected", TelescopeMotorControlService.parseDecToDegreesOrNull("+95:00:00"))
        assertNull("-45:60:00 (arcmin >= 60) must be rejected", TelescopeMotorControlService.parseDecToDegreesOrNull("-45:60:00"))
        assertEquals(-45.5, TelescopeMotorControlService.parseDecToDegreesOrNull("-45:30:00")!!, 1e-6)

        // SYN-304: CelestronNexStarDriverService strict 'e'/'E' hex response parser (returns Pair(raHours, decDeg))
        assertNull("Missing comma must be rejected", CelestronNexStarDriverService.parsePreciseCoordinatesResponse("4000000020000000#"))
        assertNull("Invalid 3-char hex field must be rejected", CelestronNexStarDriverService.parsePreciseCoordinatesResponse("400,200#"))
        assertNull("Mismatched hex lengths must be rejected", CelestronNexStarDriverService.parsePreciseCoordinatesResponse("40000000,2000#"))
        assertNull("Non-hex garbage must be rejected", CelestronNexStarDriverService.parsePreciseCoordinatesResponse("GGGGGGGG,00000000#"))
        assertNull("Unphysical Dec (+112.5 deg > 90 deg) must be rejected", CelestronNexStarDriverService.parsePreciseCoordinatesResponse("40000000,50000000#"))
        val parsed = CelestronNexStarDriverService.parsePreciseCoordinatesResponse("40000000,20000000#")
        assertNotNull("Valid 8-hex-char NexStar 'e' response must parse", parsed)
        assertEquals("0x40000000 / 2^32 * 24 = 6.0 hours RA", 6.0, parsed!!.first, 1e-4)
        assertEquals("0x20000000 / 2^32 * 360 = 45 deg Dec", 45.0, parsed.second, 1e-4)
    }

    @Test
    fun testTic141913165ReportStrictJsonAndPhysicalUncertaintyConstraints_SYN319_SYN355() {
        // SYN-319: Invalid JSON must fail explicitly, NOT silently fall back to default dossier
        assertNull("Invalid JSON must return null from fromJsonOrNull", Tic141913165ReportData.fromJsonOrNull("{invalid json"))
        var threw = false
        try {
            Tic141913165ReportData.fromJson("{invalid json")
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("fromJson must throw IllegalArgumentException on malformed JSON", threw)

        // SYN-355: PhysicalUncertaintyQuantification rejects negative sigma, NaN, and DOF <= 0
        var rejectedNegSigma = false
        try {
            PhysicalUncertaintyQuantification(
                planetRadiusEarth = 1.5, planetRadiusError1Sigma = -0.1,
                semiMajorAxisAu = 0.1, semiMajorAxisError1Sigma = 0.01,
                equilibriumTempK = 300.0, equilibriumTempError1Sigma = 10.0,
                periodDays = 10.0, periodError1Sigma = 0.001,
                transitDepthPpm = 500.0, depthError1Sigma = 20.0,
                reducedChiSquared = 1.0, degreesOfFreedom = 10
            )
        } catch (_: IllegalArgumentException) {
            rejectedNegSigma = true
        }
        assertTrue("Negative uncertainty must be rejected", rejectedNegSigma)

        var rejectedZeroDof = false
        try {
            PhysicalUncertaintyQuantification(
                planetRadiusEarth = 1.5, planetRadiusError1Sigma = 0.1,
                semiMajorAxisAu = 0.1, semiMajorAxisError1Sigma = 0.01,
                equilibriumTempK = 300.0, equilibriumTempError1Sigma = 10.0,
                periodDays = 10.0, periodError1Sigma = 0.001,
                transitDepthPpm = 500.0, depthError1Sigma = 20.0,
                reducedChiSquared = 1.0, degreesOfFreedom = 0
            )
        } catch (_: IllegalArgumentException) {
            rejectedZeroDof = true
        }
        assertTrue("Non-positive DOF must be rejected", rejectedZeroDof)
    }

    @Test
    fun testFlightDossierFullSha256CanonicalDigestAndZeroTruth_SYN393_SYN394_SYN400() {
        val engine = MissionFlightBenchmarkEngine()
        val dossier = engine.runFullFlightQualificationSuite()

        // SYN-393: Full 64-character SHA-256 hex digest (256 bits, not 48-bit truncated!)
        assertEquals("SHA-256 digest must be full 64 lowercase hex chars", 64, dossier.verificationHash.length)
        assertTrue("SHA-256 digest must be pure hex", dossier.verificationHash.matches(Regex("^[0-9a-f]{64}$")))

        // SYN-394: Modifying derivedPeriodDays changes canonical digest payload & SHA-256
        val canonicalOriginal = engine.buildCanonicalDigestPayload(
            dossierId = dossier.dossierId,
            isoTimestamp = dossier.isoTimestamp,
            assessedTrlLevel = dossier.assessedTrlLevel,
            passedCount = dossier.passedBenchmarksCount,
            totalCount = dossier.totalBenchmarksCount,
            tolerancePct = dossier.maxErrorTolerancePercent,
            avgMaxErr = dossier.averageErrorPercent,
            maxObsErr = dossier.maxObservedErrorPercent,
            isCertified = dossier.allLocalBenchmarksPassed,
            results = dossier.benchmarkResults,
            compliance = dossier.protocolCompliance
        )
        assertEquals(dossier.verificationHash, engine.computeFullSha256Hex(canonicalOriginal))

        val tamperedResults = dossier.benchmarkResults.mapIndexed { i, b -> if (i == 0) b.copy(derivedPeriodDays = b.derivedPeriodDays + 0.5) else b }
        val canonicalTampered = engine.buildCanonicalDigestPayload(
            dossierId = dossier.dossierId,
            isoTimestamp = dossier.isoTimestamp,
            assessedTrlLevel = dossier.assessedTrlLevel,
            passedCount = dossier.passedBenchmarksCount,
            totalCount = dossier.totalBenchmarksCount,
            tolerancePct = dossier.maxErrorTolerancePercent,
            avgMaxErr = dossier.averageErrorPercent,
            maxObsErr = dossier.maxObservedErrorPercent,
            isCertified = dossier.allLocalBenchmarksPassed,
            results = tamperedResults,
            compliance = dossier.protocolCompliance
        )
        assertNotEquals(
            "Tampering with derivedPeriodDays must invalidate canonical SHA-256 digest",
            dossier.verificationHash,
            engine.computeFullSha256Hex(canonicalTampered)
        )

        // SYN-400: Near-zero reference truth must NOT return 0.0% relative error when derived = 10.0
        val relErrZeroTruth = engine.relativeErrorPercent(derived = 10.0, truth = 0.0)
        assertTrue("Relative error against truth=0 with derived=10 must be NaN (unavailable), not 0.0", relErrZeroTruth.isNaN())
    }

    @Test
    fun testBinPhotometryHalfOpenAndRechartsAndTtvBuilder_SYN375_SYN378_SYN382_SYN384() {
        // SYN-375 & SYN-376: Half-open intervals [low, high) with last bin inclusive; boundary phase 0.5 counted EXACTLY ONCE
        val pts = listOf(
            MastPhotometryPoint(phase = 0.0, detrendedFlux = 1.0, modelFlux = null),
            MastPhotometryPoint(phase = 0.5, detrendedFlux = 0.98, modelFlux = null),
            MastPhotometryPoint(phase = 1.0, detrendedFlux = 1.0, modelFlux = null)
        )
        val binned = binPhotometry(pts, numBins = 2)
        val totalCount = binned.sumOf { it.binCount ?: 0 }
        assertEquals("Every boundary point (0.0, 0.5, 1.0) must be counted EXACTLY ONCE across 2 bins", 3, totalCount)
        assertTrue("Binned aggregates must preserve isBinnedVisualAggregate=true", binned.all { it.isBinnedVisualAggregate })

        // SYN-377 & SYN-378: buildHtmlFromXilonDetection must preserve null modelFlux AND include model max in Y domain
        val star = MastStarProperties("150428135", 10.9, 3480.0, 0.42, 0.415, 31.1, 97.1, -65.6, 0.023)
        val dummyDetection = XilonDetectionResult(
            star = star, sector = "Sector 11", tceName = "TCE_1", photometricCadencesAnalyzed = 3,
            orbitalPeriodDays = 10.0, transitDurationHours = 2.0, transitDepthPpm = 500.0,
            signalToNoiseRatio = 10.0, oddEvenTransitDeltaSigma = 0.2, secondaryEclipseDepthPpm = 0.0,
            derivedPlanetRadiusEarth = 1.2, derivedSemiMajorAxisAu = 0.08, derivedPlanetMassEarth = 2.0,
            surfaceGravityEarthG = 1.0, planetDensityGcm3 = 5.0, derivedEquilibriumTempK = 280.0,
            isHabitableZone = true, compositionClass = PlanetaryCompositionClass.ROCKY_TERRESTRIAL,
            verdict = XilonDiscoveryVerdict.HABITABLE_ZONE_CANDIDATE, verdictTitle = "Candidate",
            verdictSummary = "Summary", astrometry = null,
            archivalCrossMatch = ArchivalCrossMatch(
                status = ArchivalCatalogStatus.POTENTIAL_NEW_SIGNAL,
                canonicalName = "Test",
                officialDisposition = "PC",
                discoveryYear = null,
                discoveryFacility = "TESS",
                literaturePeriodDays = null,
                literatureDurationHours = null,
                literatureDepthPpm = null,
                literatureRadiusEarth = null,
                isBenchmarkTarget = false
            ),
            lightCurveSample = listOf(
                MastPhotometryPoint(phase = -0.1, detrendedFlux = 1.0, modelFlux = null),
                MastPhotometryPoint(phase = 0.0, detrendedFlux = 1.0, modelFlux = 1.10)
            ),
            analysisLog = emptyList()
        )
        val html = buildHtmlFromXilonDetection(dummyDetection, dipScanReport = null)
        assertTrue("Null modelFlux must serialize as JSON null, not 1.0", html.contains("\"modelFlux\":null"))
        assertTrue("Upper Y bound must consider non-null modelFlux values", html.contains("if (p.modelFlux > maxF) maxF = p.modelFlux;"))

        // SYN-382 & SYN-384: TtvOrbitD3HtmlBuilder rejects P=0, accepts ultra-short P=0.05d, and removes hidden *10 multiplier
        val invalidP0 = TtvCompanionAnalysis(
            primaryCandidateName = "Bad", primaryPeriodDays = 0.0, primaryRadiusEarth = 1.0,
            ttvAmplitudeMinutes = 1.0, superPeriodDays = 10.0, estimatedCompanionPeriodDays = 5.0,
            estimatedCompanionMassEarth = 2.0, resonanceRatio = "2:1", companionSemiMajorAxisAu = 0.05,
            companionEquilibriumTempK = 300.0, isCompanionInHabitableZone = false, confidenceSigma = 1.0,
            observedTransits = emptyList()
        )
        val invalidHtml = TtvOrbitD3HtmlBuilder.buildHtml(invalidP0)
        assertTrue("P=0 must render invalid-parameter guard instead of fabricating orbits", invalidHtml.contains("invalizi", ignoreCase = true))

        val uspValid = invalidP0.copy(primaryCandidateName = "USP-1 b", primaryPeriodDays = 0.05, estimatedCompanionPeriodDays = 0.10, companionSemiMajorAxisAu = 0.005)
        val uspHtml = TtvOrbitD3HtmlBuilder.buildHtml(uspValid)
        assertTrue("Ultra-short P=0.05d must be preserved without lower clamp", uspHtml.contains("period: 0.05"))
        assertFalse("Hidden * 10 speed multiplier must be removed (SYN-384)", uspHtml.contains("speedFactor * 10"))
    }
}
