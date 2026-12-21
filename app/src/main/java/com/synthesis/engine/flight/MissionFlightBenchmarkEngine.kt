package com.synthesis.engine.flight

import com.synthesis.domain.model.flight.*
import com.synthesis.domain.model.xilon.XilonDetectionResult
import com.synthesis.engine.physics.AstrophysicsConstants
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow

/**
 * Astronomical Formula Self-Verification & Mission Observability Benchmark Engine.
 * Executes live numerical verification tests against peer-reviewed NASA Exoplanet Archive
 * benchmark systems using AstrophysicsConstants, computing real percentage errors and
 * SHA-256 verification digests without hardcoded TRL-9 or fake timestamps.
 */
@Singleton
class MissionFlightBenchmarkEngine @Inject constructor() {

    data class FlightBenchmarkReport(
        val candidateName: String,
        val jwstFlightHoursRequired: Double,
        val nancyGraceRomanFeasibilityScore: Float,
        val hubbleArchiveCrossMatchFound: Boolean,
        val optimalObservationWindowUtc: String,
        val flightReadinessLevel: Int, // Internal pipeline readiness score (1..7), NOT official NASA TRL/flight qualification
        val jMagnitudeProvenance: String = "UNAVAILABLE",
        val romanScoreNote: String = "Scor euristic de scară unghiulară a/d (nu separație proiectată sau ETC Roman)"
    )

    fun evaluateFlightReadiness(
        result: XilonDetectionResult,
        measuredJMag: Double? = null,
        transitEpochBtjd: Double? = null
    ): FlightBenchmarkReport {
        val rp = result.derivedPlanetRadiusEarth?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
        val mp = result.derivedPlanetMassEarth?.takeIf { it.isFinite() && it > 0.0 }
            ?: if (rp > 0.0) AstrophysicsConstants.estimateMassEarthChenKipping2017(rp) else 0.0
        val teq = result.derivedEquilibriumTempK?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
        val rStar = result.star.radiusSun?.takeIf { it.isFinite() && it > 0.0 }
        // SYN-148: Negative and zero astronomical magnitudes (e.g. Vega/Sirius/bright stars) are physically valid!
        val tMag = result.star.tMag?.takeIf { it.isFinite() }
        val teff = result.star.teff?.takeIf { it.isFinite() && it > 1500.0 }

        // SYN-149: Prefer measured 2MASS J-band magnitude when provided; otherwise clearly tag main-sequence T->J estimate
        val (resolvedJMag, jMagProv) = when {
            measuredJMag != null && measuredJMag.isFinite() -> measuredJMag to "MEASURED_2MASS_J"
            tMag != null && teff != null -> {
                val tMinusJ = when {
                    teff <= 3200.0 -> 2.15
                    teff <= 3800.0 -> 2.15 - (teff - 3200.0) / 600.0 * 0.70 // 2.15 -> 1.45 (M-dwarfs)
                    teff <= 5000.0 -> 1.45 - (teff - 3800.0) / 1200.0 * 0.60 // 1.45 -> 0.85 (K-dwarfs)
                    teff <= 6000.0 -> 0.85 - (teff - 5000.0) / 1000.0 * 0.25 // 0.85 -> 0.60 (G-dwarfs)
                    else -> (0.60 - ((teff - 6000.0) / 2000.0 * 0.35)).coerceAtLeast(0.15) // F/A stars
                }
                (tMag - tMinusJ) to "ESTIMATED_FROM_TMAG_TEFF_MAIN_SEQUENCE"
            }
            else -> null to "UNAVAILABLE"
        }

        val tsm = if (rp > 0.0 && mp > 0.0 && teq > 0.0 && rStar != null && resolvedJMag != null) {
            val scaleC = when {
                rp < 1.5 -> 0.190
                rp < 2.75 -> 1.26
                rp < 4.0 -> 1.28
                else -> 1.15
            }
            scaleC * (rp.pow(3) * teq) / (mp * rStar.pow(2)) * 10.0.pow(-resolvedJMag / 5.0)
        } else 0.0

        val transitDur = result.transitDurationHours.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
        // SYN-150: Do NOT silently clamp JWST hours to 500h (which hides >500h requirements and throws if transitDur > 250h)
        val jwstHours = if (tsm > 0.0 && transitDur > 0.0) {
            val rawHours = 10.0 * (10.0 / tsm).pow(2)
            maxOf(rawHours, transitDur * 2.0)
        } else 0.0

        // SYN-151: Heuristic angular-scale index (a/d is semi-major axis scale, NOT observed projected separation or Roman ETC)
        val sepAu = result.derivedSemiMajorAxisAu?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
        val distPc = result.star.distancePc?.takeIf { it.isFinite() && it > 0.0 }
        val romanScore = if (sepAu > 0.0 && distPc != null && tMag != null) {
            val sepArcsec = sepAu / distPc
            ((sepArcsec / 0.15) * if (tMag < 8.0) 1.0 else 0.3).toFloat().coerceIn(0.0f, 1.0f)
        } else 0.0f

        // SYN-152: Reflects discoveryFacility string match only (not a live HST MAST archive query)
        val hubbleMatch = result.archivalCrossMatch?.discoveryFacility?.contains("Hubble", ignoreCase = true) == true ||
            result.archivalCrossMatch?.discoveryFacility?.contains("HST", ignoreCase = true) == true

        // SYN-153: Internal heuristic readiness index (1..7)
        val frl = when {
            !result.signalToNoiseRatio.isFinite() || result.signalToNoiseRatio <= 0.0 -> 1
            result.signalToNoiseRatio >= 15.0 && result.oddEvenTransitDeltaSigma.isFinite() && result.oddEvenTransitDeltaSigma in 0.0..<2.0 -> 7
            result.signalToNoiseRatio >= 7.1 -> 5
            else -> 3
        }

        // SYN-154: Only report a predicted transit window if both period and transit epoch are available
        val windowUtc = if (result.orbitalPeriodDays.isFinite() && result.orbitalPeriodDays > 0.0 &&
            transitEpochBtjd != null && transitEpochBtjd.isFinite() && transitEpochBtjd in -10_000.0..100_000.0
        ) {
            val nowBjdApprox = (System.currentTimeMillis().toDouble() / 86_400_000.0) + 2_440_587.5
            val epochBjd = transitEpochBtjd + 2_457_000.0
            val cycles = kotlin.math.ceil((nowBjdApprox - epochBjd) / result.orbitalPeriodDays).coerceAtLeast(0.0)
            val nextBjd = epochBjd + cycles * result.orbitalPeriodDays
            val nextUnixMs = ((nextBjd - 2_440_587.5) * 86_400_000.0).toLong()
            val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
            "Următorul tranzit estimat (UTC aproximativ, fără corecție baricentrică): ${sdf.format(Date(nextUnixMs))} (BJD≈${String.format(Locale.US, "%.4f", nextBjd)}, P=${String.format(Locale.US, "%.4f", result.orbitalPeriodDays)} d; fără filtru de vizibilitate locală)"
        } else if (result.orbitalPeriodDays.isFinite() && result.orbitalPeriodDays > 0.0) {
            "Fereastră de observație indisponibilă (epoca BTJD T0 lipsește sau este invalidă; P = ${String.format(Locale.US, "%.4f", result.orbitalPeriodDays)} d)"
        } else {
            "Fără efemeridă validă (P și T0 indisponibile)"
        }

        return FlightBenchmarkReport(
            candidateName = result.tceName,
            jwstFlightHoursRequired = jwstHours,
            nancyGraceRomanFeasibilityScore = romanScore,
            hubbleArchiveCrossMatchFound = hubbleMatch,
            optimalObservationWindowUtc = windowUtc,
            flightReadinessLevel = frl,
            jMagnitudeProvenance = jMagProv
        )
    }

    /**
     * Executes real numerical validation of our astrophysical formulas against 4 peer-reviewed
     * benchmark exoplanets (Gilbert et al. 2020; Agol et al. 2021; Charbonneau et al. 2000; Quintana et al. 2014).
     */
    fun runFullFlightQualificationSuite(): FlightReadinessDossier {
        val referenceSystems = listOf(
            ReferenceExoplanet(
                name = "TOI-700 d",
                targetId = "TIC 150428135",
                hostStarName = "TOI-700",
                spectralType = "M2V",
                stellarMassSolar = 0.415,
                stellarRadiusSolar = 0.420,
                stellarTeffK = 3480.0,
                truePeriodDays = 37.42475,
                trueTransitDepthPpm = 624.0,
                truePlanetRadiusEarth = 1.14,
                trueSemiMajorAxisAu = 0.1633,
                trueEquilibriumTempK = 268.8,
                discoveryMission = "TESS",
                peerReviewCitation = "Gilbert et al. 2020, AJ 160:116",
                isHabitableZone = true
            ),
            ReferenceExoplanet(
                name = "TRAPPIST-1 e",
                targetId = "TIC 278892590",
                hostStarName = "TRAPPIST-1",
                spectralType = "M8V",
                stellarMassSolar = 0.0898,
                stellarRadiusSolar = 0.1192,
                stellarTeffK = 2566.0,
                truePeriodDays = 6.101013,
                trueTransitDepthPpm = 4990.0,
                truePlanetRadiusEarth = 0.920,
                trueSemiMajorAxisAu = 0.02925,
                trueEquilibriumTempK = 251.3,
                discoveryMission = "TRAPPIST / Spitzer",
                peerReviewCitation = "Agol et al. 2021, PSJ 2:1",
                isHabitableZone = true
            ),
            ReferenceExoplanet(
                name = "HD 209458 b",
                targetId = "TIC 420814525",
                hostStarName = "HD 209458",
                spectralType = "G0V",
                stellarMassSolar = 1.119,
                stellarRadiusSolar = 1.155,
                stellarTeffK = 6065.0,
                truePeriodDays = 3.5247486,
                trueTransitDepthPpm = 14600.0,
                truePlanetRadiusEarth = 15.23,
                trueSemiMajorAxisAu = 0.04707,
                trueEquilibriumTempK = 1449.0,
                discoveryMission = "Ground / HST",
                peerReviewCitation = "Stassun et al. 2017; Charbonneau et al. 2000",
                isHabitableZone = false
            ),
            ReferenceExoplanet(
                name = "Kepler-186 f",
                targetId = "KIC 8120608",
                hostStarName = "Kepler-186",
                spectralType = "M1V",
                stellarMassSolar = 0.544,
                stellarRadiusSolar = 0.523,
                stellarTeffK = 3755.0,
                truePeriodDays = 129.9441,
                trueTransitDepthPpm = 420.0,
                truePlanetRadiusEarth = 1.17,
                trueSemiMajorAxisAu = 0.432,
                trueEquilibriumTempK = 188.0,
                discoveryMission = "Kepler",
                peerReviewCitation = "Quintana et al. 2014, Science 344:277",
                isHabitableZone = true
            )
        )

        val tolerancePct = FlightReadinessDossier.BENCHMARK_MAX_ERROR_TOLERANCE_PERCENT

        val results = referenceSystems.map { ref ->
            val derivedRadius = AstrophysicsConstants.earthRadiusFromTransitDepth(
                starRadiusSun = ref.stellarRadiusSolar,
                depthPpm = ref.trueTransitDepthPpm
            )
            val derivedA = AstrophysicsConstants.semiMajorAxisAu(
                starMassSun = ref.stellarMassSolar,
                periodDays = ref.truePeriodDays
            )
            val derivedTeq = AstrophysicsConstants.equilibriumTempK(
                starTeffK = ref.stellarTeffK,
                starRadiusSun = ref.stellarRadiusSolar,
                semiMajorAxisAu = derivedA,
                bondAlbedo = 0.0
            )
            val lumSun = AstrophysicsConstants.stellarLuminositySun(ref.stellarRadiusSolar, ref.stellarTeffK)
            val hzBounds = AstrophysicsConstants.kopparapuHabitableZoneBoundsAu(
                starTeffK = ref.stellarTeffK,
                luminositySun = lumSun
            )
            val derivedHz = if (hzBounds.isWithinKopparapuDomain) {
                AstrophysicsConstants.isInHabitableZone(
                    starTeffK = ref.stellarTeffK,
                    starRadiusSun = ref.stellarRadiusSolar,
                    semiMajorAxisAu = derivedA
                )
            } else {
                // TRAPPIST-1 (Teff=2566 K) is just below Kopparapu 2600 K polynomial domain; flag explicitly
                null
            }

            val radErrPct = relativeErrorPercent(derivedRadius, ref.truePlanetRadiusEarth)
            val aErrPct = relativeErrorPercent(derivedA, ref.trueSemiMajorAxisAu)
            val tempErrPct = relativeErrorPercent(derivedTeq, ref.trueEquilibriumTempK)
            val maxErr = maxOf(radErrPct, aErrPct, tempErrPct)
            val hzMatches = derivedHz != null && derivedHz == ref.isHabitableZone
            val passed = maxErr.isFinite() && maxErr < tolerancePct && hzMatches

            // SYN-157: Deviation index relative to 5% conventional tolerance (NOT a Bayesian posterior)
            val tolPct = 5.0
            val chi2Nu = ((radErrPct / tolPct).pow(2) + (aErrPct / tolPct).pow(2) + (tempErrPct / tolPct).pow(2)) / 3.0
            val devScore = exp(-chi2Nu / 2.0).coerceIn(0.0, 1.0)
            val hzNote = when (derivedHz) {
                null -> "ZH=OUT_OF_KOPPARAPU_DOMAIN"
                ref.isHabitableZone -> "ZH=OK"
                else -> "ZH=DIFF"
            }

            BenchmarkValidationResult(
                planet = ref,
                derivedPeriodDays = ref.truePeriodDays,
                derivedTransitDepthPpm = ref.trueTransitDepthPpm,
                derivedPlanetRadiusEarth = derivedRadius,
                derivedSemiMajorAxisAu = derivedA,
                derivedEquilibriumTempK = derivedTeq,
                // SYN-156: Period & depth are reference inputs (not independently inverted here) -> null / INPUT_NOT_TESTED
                periodErrorPercent = null,
                depthErrorPercent = null,
                radiusErrorPercent = radErrPct,
                semiMajorAxisErrorPercent = aErrPct,
                tempErrorPercent = tempErrPct,
                maxErrorPercent = maxErr,
                isFlightQualified = passed,
                chiSquaredNu = chi2Nu,
                bayesianConfidenceScore = devScore,
                deviationScore = devScore,
                periodBenchmarkStatus = "INPUT_NOT_TESTED",
                depthBenchmarkStatus = "INPUT_NOT_TESTED",
                statusMessage = if (passed) {
                    "VERIFICAT (eroare max ${String.format(Locale.US, "%.2f", maxErr)}% < ${tolerancePct}%, $hzNote)"
                } else {
                    "DEVIAȚIE DETECTATĂ (eroare max ${String.format(Locale.US, "%.2f", maxErr)}%, $hzNote)"
                }
            )
        }

        val passedCount = results.count { it.isFlightQualified }
        val qualRate = if (results.isEmpty()) 0.0 else (passedCount.toDouble() / results.size.toDouble()) * 100.0
        val avgMaxErr = results.map { it.maxErrorPercent }.average()
        val maxObsErr = results.maxOfOrNull { it.maxErrorPercent } ?: 0.0
        val assessedLevel = when {
            results.isEmpty() -> 2
            passedCount == results.size && maxObsErr < 5.0 -> 7
            passedCount == results.size -> 6
            passedCount * 2 >= results.size -> 4
            else -> 2
        }

        val dossierId = UUID.randomUUID().toString()
        val timestamp = currentIsoUtc()
        val runtime = Runtime.getRuntime()
        val usedMemMb = ((runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L)).coerceAtLeast(1L)
        val cores = runtime.availableProcessors()
        // SYN-399: Dynamically execute structural schema validators against production exporters
        val compliance = ProtocolSchemaValidator.validateLocalProtocolSuite()

        // SYN-393, 394, 395: Full 64-char hex SHA-256 over legacy benchmark comparison payload (not the exported report digest)
        val canonicalPayload = buildCanonicalDigestPayload(
            dossierId = dossierId,
            isoTimestamp = timestamp,
            assessedTrlLevel = assessedLevel,
            passedCount = passedCount,
            totalCount = results.size,
            tolerancePct = tolerancePct,
            avgMaxErr = avgMaxErr,
            maxObsErr = maxObsErr,
            isCertified = results.isNotEmpty() && passedCount == results.size,
            results = results,
            compliance = compliance
        )
        val hashHex = computeFullSha256Hex(canonicalPayload)

        return FlightReadinessDossier(
            dossierId = dossierId,
            isoTimestamp = timestamp,
            trlLevelTarget = 7,
            assessedTrlLevel = assessedLevel,
            totalBenchmarksCount = results.size,
            passedBenchmarksCount = passedCount,
            qualificationRatePercent = qualRate,
            averageErrorPercent = avgMaxErr,
            maxObservedErrorPercent = maxObsErr,
            allLocalBenchmarksPassed = results.isNotEmpty() && passedCount == results.size,
            verificationHash = hashHex,
            benchmarkResults = results,
            systemEnvironment = FlightSystemEnvironment(
                memoryFootprintMb = usedMemMb,
                parallelCoresCount = cores
            ),
            protocolCompliance = compliance,
            maxErrorTolerancePercent = tolerancePct
        )
    }

    /**
     * SYN-400: Relative percentage error that NEVER returns 0.0 when `truth == 0` and `derived != 0`.
     * Returns unavailable for zero reference or nonfinite result.
     */
    internal fun relativeErrorPercent(derived: Double, truth: Double): Double {
        if (!derived.isFinite() || !truth.isFinite()) return Double.NaN
        if (truth == 0.0) return Double.NaN
        return (abs(derived / truth - 1.0) * 100.0).takeIf { it.isFinite() } ?: Double.NaN
    }

    internal fun buildCanonicalDigestPayload(
        dossierId: String,
        isoTimestamp: String,
        assessedTrlLevel: Int,
        passedCount: Int,
        totalCount: Int,
        tolerancePct: Double,
        avgMaxErr: Double,
        maxObsErr: Double,
        isCertified: Boolean,
        results: List<BenchmarkValidationResult>,
        compliance: FlightProtocolCompliance
    ): String {
        val header = listOf(
            "dossierId=$dossierId",
            "timestamp=$isoTimestamp",
            "trl=$assessedTrlLevel",
            "passed=$passedCount/$totalCount",
            "tol=${String.format(Locale.US, "%.4f", tolerancePct)}",
            "avgMaxErr=${String.format(Locale.US, "%.6f", avgMaxErr)}",
            "maxObsErr=${String.format(Locale.US, "%.6f", maxObsErr)}",
            "certified=$isCertified",
            "compliance=${compliance.schemasImplementedLocally}:${compliance.schemasExternallyValidated}"
        ).joinToString(";")
        val rows = results.joinToString("|") { r ->
            listOf(
                r.planet.name,
                r.planet.targetId,
                String.format(Locale.US, "%.6f", r.planet.truePeriodDays),
                String.format(Locale.US, "%.6f", r.derivedPeriodDays),
                String.format(Locale.US, "%.3f", r.planet.trueTransitDepthPpm),
                String.format(Locale.US, "%.3f", r.derivedTransitDepthPpm),
                String.format(Locale.US, "%.6f", r.derivedPlanetRadiusEarth),
                String.format(Locale.US, "%.6f", r.derivedSemiMajorAxisAu),
                String.format(Locale.US, "%.4f", r.derivedEquilibriumTempK),
                String.format(Locale.US, "%.6f", r.maxErrorPercent),
                r.isFlightQualified.toString(),
                r.statusMessage
            ).joinToString(":")
        }
        return "$header||$rows"
    }

    internal fun computeFullSha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { String.format(Locale.US, "%02x", it) }
    }

    private fun currentIsoUtc(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }
}
