package com.synthesis.engine.xilon

import com.synthesis.domain.model.xilon.*
import com.synthesis.engine.astrometry.AstrometryEngine
import com.synthesis.engine.physics.AstrophysicsConstants
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*

/**
 * XILON Autonomous Mathematical Transit Detection Engine.
 *
 * Performs strict photon-level statistical analysis exclusively on real ingested photometry:
 * 1. Transit depth & duration measurement directly from detrended flux (never overwritten by catalog priors)
 * 2. Empirical Signal-to-Noise Ratio (SNR) against out-of-transit photometric RMS
 * 3. Astrophysical False-Positive Vetting (Ingress/Egress profile symmetry on folded DV curves + secondary eclipse check)
 * 4. Planetary radius (Rp) via IAU 2015 nominal R_sun / R_earth
 * 5. Radiative equilibrium temperature & Kopparapu (2013/2014) Habitable Zone classification
 * 6. Archival cross-match validation against NASA pscomppars / TOI / SIMBAD
 * 7. IAU 1958 astrometry (ICRS/J2000 <-> Galactic) & real-time BJD_TDB
 */
@Singleton
class XilonTransitDetector @Inject constructor(
    private val astrometryEngine: AstrometryEngine
) {

    fun analyzePhotometricTimeSeries(
        rawPoints: List<MastPhotometryPoint>,
        star: MastStarProperties,
        periodDays: Double,
        sector: String,
        tceName: String,
        archivalMatch: ArchivalCrossMatch,
        dvDurationHours: Double? = null,
        dvDepthPpm: Double? = null,
        dvSnr: Double? = null,
        phaseUnit: PhaseUnit = PhaseUnit.ORBITAL_PHASE,
        provenance: DvtPhotometryProvenance? = null,
        displayPointLimit: Int = 160
    ): XilonDetectionResult {
        val logs = mutableListOf<String>()

        if (rawPoints.isEmpty()) {
            logs.add("No public MAST DV photometric time-series returned for TIC ${star.ticId}.")
            logs.add("Scientific policy: no synthetic light curve was generated. Archival cross-match metadata preserved.")
            return fallbackNoDetection(star, sector, tceName, archivalMatch, logs, periodDays)
        }

        val usable = rawPoints.filter {
            !it.isBinnedVisualAggregate && !it.displayOnly && it.phase.isFinite() && it.detrendedFlux.isFinite()
        }
        logs.add("Usable photometric samples: ${usable.size}/${rawPoints.size} (phase unit: ${phaseUnit.name}).")
        if (usable.isEmpty() || phaseUnit == PhaseUnit.UNKNOWN ||
            (phaseUnit == PhaseUnit.ORBITAL_PHASE && (!periodDays.isFinite() || periodDays <= 0.0))) {
            logs.add("No usable samples, unknown phase unit or missing orbital period. Classification unavailable.")
            return fallbackNoDetection(star, sector, tceName, archivalMatch, logs, periodDays, usable.size)
        }

        // Audit Finding 08: Never guess phase units from numeric magnitude (e.g. abs(phase) > 1.0).
        // Always use the explicitly declared PhaseUnit from table metadata or caller.
        val isPhaseInHours = phaseUnit == PhaseUnit.HOURS_FROM_MID_TRANSIT

        val normalizedPoints = if (isPhaseInHours) {
            usable.sortedBy { it.phase }
        } else {
            usable.map { pt ->
                val p = Math.IEEEremainder(pt.phase, 1.0)
                pt.copy(phase = p)
            }.sortedBy { it.phase }
        }

        val samplePoints = downsampleLightCurve(normalizedPoints, displayPointLimit.coerceAtLeast(0))
            .map { it.copy(displayOnly = true) }
        val foldedPhotometry = XilonFoldedPhotometry(normalizedPoints, phaseUnit,
            periodDays.takeIf { it.isFinite() && it > 0.0 }, provenance)

        // 1. Duration & Transit Window
        val durationHours: Double
        val inTransitHalfWidth: Double

        if (dvDurationHours != null && (!dvDurationHours.isFinite() || dvDurationHours < 0.0 ||
                (periodDays > 0.0 && dvDurationHours >= periodDays * 24.0))) {
            logs.add("Invalid DV duration. Photometry not classified.")
            return fallbackNoDetection(star, sector, tceName, archivalMatch, logs, periodDays, usable.size, foldedPhotometry, samplePoints)
        }
        if (isPhaseInHours) {
            val resolvedDur = dvDurationHours?.takeIf { it > 0.0 } ?: run {
                val sortedFlux = normalizedPoints.map { it.detrendedFlux }.sorted()
                val baselineEst = sortedFlux[sortedFlux.size / 2]
                val mad = sortedFlux.map { abs(it - baselineEst) }.sorted().let { it[it.size / 2] }
                val threshold = (3.0 * 1.4826 * mad).coerceAtLeast(0.0005)
                val dipPoints = normalizedPoints.filter {
                    (it.modelFlux ?: 0.0) < -0.0005 || (baselineEst - it.detrendedFlux) > threshold
                }
                if (dipPoints.size >= 2) {
                    (dipPoints.maxOf { it.phase } - dipPoints.minOf { it.phase }).takeIf { it.isFinite() && it > 0.0 && (periodDays <= 0.0 || it < periodDays * 24.0) }
                } else null
            }
            if (resolvedDur == null) {
                logs.add("No measurable transit duration dip found in hour-indexed photometry and DV TDUR is missing.")
                return fallbackNoDetection(star, sector, tceName, archivalMatch, logs, periodDays, usable.size, foldedPhotometry, samplePoints)
            }
            durationHours = resolvedDur
            inTransitHalfWidth = durationHours * 0.5
        } else {
            val durationFraction = if (dvDurationHours != null && dvDurationHours > 0.0) {
                durationFractionOfOrbit(dvDurationHours, periodDays)
            } else {
                val sortedFlux = normalizedPoints.map { it.detrendedFlux }.sorted()
                val baselineEst = sortedFlux[sortedFlux.size / 2]
                val mad = sortedFlux.map { abs(it - baselineEst) }.sorted().let { it[it.size / 2] }
                val threshold = (3.0 * 1.4826 * mad).coerceAtLeast(0.0005)
                val dipPoints = normalizedPoints.filter {
                    (it.modelFlux ?: 0.0) < -0.0005 || (baselineEst - it.detrendedFlux) > threshold
                }
                if (dipPoints.size >= 2) {
                    (dipPoints.maxOf { it.phase } - dipPoints.minOf { it.phase }).takeIf { it.isFinite() && it > 0.0 && it < 1.0 }
                } else null
            }
            if (durationFraction == null) {
                logs.add("Cannot establish a valid transit window in orbital cycles.")
                return fallbackNoDetection(star, sector, tceName, archivalMatch, logs, periodDays, usable.size, foldedPhotometry, samplePoints)
            }
            durationHours = if (periodDays > 0.0) durationFraction * periodDays * 24.0 else 0.0
            inTransitHalfWidth = durationFraction * 0.5
        }

        // Separate in-transit region from baseline
        val inTransitCandidates = normalizedPoints.filter { abs(it.phase) <= inTransitHalfWidth }
        val outOfTransit = normalizedPoints.filter {
            abs(it.phase) > (inTransitHalfWidth * 1.4) &&
                (isPhaseInHours || abs(abs(it.phase) - 0.5) > inTransitHalfWidth * 0.8)
        }

        if (outOfTransit.size < 5 || inTransitCandidates.size < 3) {
            logs.add("Insufficient out-of-transit baseline (${outOfTransit.size}) or in-transit samples (${inTransitCandidates.size}).")
            return fallbackNoDetection(star, sector, tceName, archivalMatch, logs, periodDays, usable.size, foldedPhotometry, samplePoints)
        }

        // Calculate robust baseline mean and out-of-transit RMS noise floor
        val baselineMean = outOfTransit.map { it.detrendedFlux }.average()
        val variance = outOfTransit.sumOf { (it.detrendedFlux - baselineMean).pow(2) } / (outOfTransit.size - 1).toDouble()
        val rmsNoise = sqrt(variance)
        if (!rmsNoise.isFinite() || rmsNoise <= 0.0) {
            logs.add("Photometric dispersion unavailable; SNR not evaluated.")
            return fallbackNoDetection(star, sector, tceName, archivalMatch, logs, periodDays, usable.size, foldedPhotometry, samplePoints)
        }

        // Measure transit depth strictly from observed flux inside central transit core (inner 60% of duration)
        val coreInTransit = inTransitCandidates.filter { abs(it.phase) <= inTransitHalfWidth * 0.6 }
        val depthSample = if (coreInTransit.size >= 3) coreInTransit else inTransitCandidates
        val inTransitMean = depthSample.map { it.detrendedFlux }.average()

        val rawDepthFraction = (baselineMean - inTransitMean).coerceAtLeast(0.0)
        val measuredDepthPpm = rawDepthFraction * 1_000_000.0

        // Compare identical cadences. Never substitute the model for observed flux.
        val pairedCore = depthSample.filter { it.modelFlux?.isFinite() == true }
        val pairedOut = outOfTransit.filter { it.modelFlux?.isFinite() == true }
        if (pairedCore.size >= 3 && pairedOut.size >= 5) {
            val observed = pairedOut.map { it.detrendedFlux }.average() - pairedCore.map { it.detrendedFlux }.average()
            val model = pairedOut.mapNotNull { it.modelFlux }.average() - pairedCore.mapNotNull { it.modelFlux }.average()
            logs.add(String.format(Locale.US, "Matched window (ppm): observed %.2f, model %.2f, difference %+.2f",
                observed * 1e6, model * 1e6, (observed - model) * 1e6))
        }

        // 2. Empirical Signal-to-Noise Ratio (SNR) strictly from measured photometry
        val nIn = inTransitCandidates.size.toDouble()
        val nOut = outOfTransit.size.toDouble()
        val meanInAll = inTransitCandidates.map { it.detrendedFlux }.average()
        val boxDepth = (baselineMean - meanInAll).coerceAtLeast(0.0)
        val stderrCombined = rmsNoise * sqrt(1.0 / nIn + 1.0 / nOut)
        val measuredSnr = if (stderrCombined > 0.0) boxDepth / stderrCombined else 0.0

        logs.add("Measured transit depth (raw photometry): ${String.format(Locale.US, "%.1f", measuredDepthPpm)} ppm (Duration: ${String.format(Locale.US, "%.2f", durationHours)} h)")
        if (dvDepthPpm != null) {
            logs.add("MAST DV header reference depth: ${String.format(Locale.US, "%.1f", dvDepthPpm)} ppm")
        }
        logs.add("Photometric out-of-transit RMS: ${String.format(Locale.US, "%.1f", rmsNoise * 1_000_000)} ppm | Empirical SNR: ${String.format(Locale.US, "%.2f", measuredSnr)}")
        logs.add("Empirical box SNR assumes independent, equal-variance cadences. It is not a calibrated significance or false-alarm probability.")
        if (dvSnr != null) {
            logs.add("MAST DV header reference SNR: ${String.format(Locale.US, "%.2f", dvSnr)} σ")
        }

        // 3. Astrophysical Vetting: Folded Ingress vs Egress Profile Symmetry
        // Note: Phase-folded MAST DV tables do not include per-epoch parity indices, so this metric
        // explicitly evaluates ingress (phase < 0) vs egress (phase > 0) profile symmetry, not odd/even epoch parity.
        val symmetryDeltaSigma = evaluateTransitProfileSymmetry(inTransitCandidates, rmsNoise)
        val isBinaryByAsymmetry = symmetryDeltaSigma > 4.0
        if (isBinaryByAsymmetry) {
            logs.add("WARNING: Ingress vs Egress profile asymmetry = ${String.format(Locale.US, "%.2f", symmetryDeltaSigma)} σ (> 4.0 σ threshold; possible blended eclipsing binary or starspot crossing).")
        } else if (!symmetryDeltaSigma.isFinite()) {
            logs.add("Ingress/Egress symmetry unavailable: insufficient samples or noise estimate.")
        } else {
            logs.add("Ingress vs Egress profile symmetry (folded curve): Δ = ${String.format(Locale.US, "%.2f", symmetryDeltaSigma)} σ (< 4.0 σ).")
        }

        // SYN-342: Explicitly distinguish NOT_TESTED vs NON_DETECTION for secondary eclipse at phase ±0.5
        var secondaryEclipseTested = false
        var secondarySignificant = false
        val (secondaryDepthPpm, isBinaryBySecondary) = if (!isPhaseInHours && phaseUnit != PhaseUnit.UNKNOWN) {
            val secWindow = normalizedPoints.filter { abs(abs(it.phase) - 0.5) <= (inTransitHalfWidth * 0.8) }
            if (secWindow.size >= 5 && secWindow.none { it.isBinnedVisualAggregate }) {
                val secMean = secWindow.map { it.detrendedFlux }.average()
                val secDipFraction = (baselineMean - secMean).coerceAtLeast(0.0)
                val secPpm = secDipFraction * 1_000_000.0
                val secZ = secDipFraction / (rmsNoise * sqrt(1.0 / secWindow.size.toDouble() + 1.0 / nOut))
                secondaryEclipseTested = secZ.isFinite() && secPpm.isFinite()
                secondarySignificant = significantSecondary(secZ, secPpm)
                val isBinary = secondarySignificant && secPpm > (measuredDepthPpm * 0.4) && secPpm > 1500.0
                Pair(secPpm, isBinary)
            } else Pair(0.0, false)
        } else {
            Pair(0.0, false)
        }

        when {
            !secondaryEclipseTested ->
                logs.add("Secondary eclipse check: NOT TESTED (phase ±0.5 coverage unavailable or phase axis is in hours/unverified).")
            isBinaryBySecondary ->
                logs.add("WARNING: Significant secondary eclipse detected (${String.format(Locale.US, "%.1f", secondaryDepthPpm)} ppm) — consistent with self-luminous stellar companion.")
            secondarySignificant ->
                logs.add("Secondary dip above 4.5 sigma. Binary screening thresholds not met. Origin undetermined.")
            else ->
                logs.add("Secondary eclipse check: NON-DETECTION (no >4.5 σ occultation detected at phase 0.5).")
        }

        // 4. Physical Planetary Properties Derivation (IAU 2015 constants — strictly from real stellar params)
        val starRadSun = star.radiusSun?.takeIf { it.isFinite() && it > 0.0 }
        val starMassSun = star.massSun?.takeIf { it.isFinite() && it > 0.0 }
        val starTeffK = star.teff?.takeIf { it.isFinite() && it > 0.0 }

        // SYN-344: Record explicit provenance for planetary radius (measured photometry vs archive fallback)
        val (planetRadiusEarth, radiusProvenance) = when {
            measuredDepthPpm > 0.0 && starRadSun != null ->
                AstrophysicsConstants.earthRadiusFromTransitDepth(starRadSun, measuredDepthPpm) to "MEASURED_PHOTOMETRY"
            archivalMatch.literatureRadiusEarth != null ->
                archivalMatch.literatureRadiusEarth to "CATALOG_ARCHIVE"
            else -> null to "UNAVAILABLE"
        }
        if (measuredDepthPpm > 0.0 && starRadSun == null) {
            logs.add("Host stellar radius (R★) missing in catalog — planetary radius cannot be derived from transit depth without assuming a solar radius.")
        }

        // SYN-343: Evaluate stellar-companion size limit physically via Rp > 2.2 R_J (~24.66 R⊕) when R★ is known,
        // avoiding false rejection of deep transits across ultra-cool M-dwarfs (where R★ ~ 0.12 R☉ yields >8% depth for a gas giant).
        val jupiterRadiusEarth = 7.1492e7 / AstrophysicsConstants.R_EARTH_M
        val maxPlanetaryRadiusEarth = 2.2 * jupiterRadiusEarth
        val isDeepStellarEclipse = when {
            measuredDepthPpm > 0.0 && starRadSun != null && planetRadiusEarth != null ->
                planetRadiusEarth > maxPlanetaryRadiusEarth
            else -> measuredDepthPpm > 80_000.0
        }
        if (isDeepStellarEclipse) {
            if (starRadSun != null && planetRadiusEarth != null) {
                logs.add("WARNING: Derived companion radius (${String.format(Locale.US, "%.2f", planetRadiusEarth)} R⊕) exceeds ~2.2 R_J planetary limit (R★=${String.format(Locale.US, "%.2f", starRadSun)} R☉, depth=${String.format(Locale.US, "%.0f", measuredDepthPpm)} ppm).")
            } else {
                logs.add("WARNING: Transit depth (${String.format(Locale.US, "%.0f", measuredDepthPpm)} ppm) exceeds 8% screening threshold with unknown R★ (possible stellar companion).")
            }
        }

        val semiMajorAxisAu = if (starMassSun != null && periodDays > 0.0) {
            AstrophysicsConstants.semiMajorAxisAu(starMassSun, periodDays).takeIf { it.isFinite() && it > 0.0 }
        } else null
        if (periodDays > 0.0 && starMassSun == null) {
            logs.add("Host stellar mass (M★) missing in catalog — semi-major axis (a) left undetermined.")
        }

        val derivedTeq = if (starTeffK != null && starRadSun != null && semiMajorAxisAu != null && semiMajorAxisAu > 0.0) {
            AstrophysicsConstants.equilibriumTempK(starTeffK, starRadSun, semiMajorAxisAu, bondAlbedo = 0.30)
        } else null

        val isHz = if (starTeffK != null && starRadSun != null && semiMajorAxisAu != null && semiMajorAxisAu > 0.0) {
            AstrophysicsConstants.isInHabitableZone(starTeffK, starRadSun, semiMajorAxisAu, optimistic = true)
        } else false

        if (isHz && derivedTeq != null && semiMajorAxisAu != null) {
            logs.add("Kopparapu (2013/2014) Habitable Zone match: a = ${String.format(Locale.US, "%.3f", semiMajorAxisAu)} AU, Teq = ${derivedTeq.roundToInt()} K.")
        }
        planetRadiusEarth?.let {
            val litRadInfo = archivalMatch.literatureRadiusEarth?.let { litR -> " | NASA Archive: ${String.format(Locale.US, "%.2f", litR)} R⊕" } ?: ""
            val starRadInfo = starRadSun?.let { rS -> "R* = ${String.format(Locale.US, "%.2f", rS)} R☉" } ?: "catalog archive"
            logs.add("Derived planetary radius [$radiusProvenance]: ${String.format(Locale.US, "%.2f", it)} R⊕ ($starRadInfo$litRadInfo)")
        }

        val massEstimate = planetRadiusEarth?.let { AstrophysicsConstants.estimateMassEarthWithUncertainty(it) }
        val isMassEstimated = archivalMatch.literatureMassEarth == null && massEstimate?.estimatedMassEarth?.let { it.isFinite() && it > 0.0 } == true
        val planetMassEarth = archivalMatch.literatureMassEarth ?: massEstimate?.estimatedMassEarth?.takeIf { it.isFinite() && it > 0.0 }
        // SYN-346: Explicit mass provenance distinguishing archival RV/TTV/Msini vs empirical M-R estimate
        val massProvenance = when {
            archivalMatch.literatureMassEarth != null -> "CATALOG_ARCHIVAL_MASS_OR_MSINI"
            isMassEstimated -> "CHEN_KIPPING_2017_EMPIRICAL_ESTIMATE"
            else -> "UNAVAILABLE"
        }
        val massUncertaintyNote = when {
            archivalMatch.literatureMassEarth != null -> "Archival mass parameter from NASA pscomppars (pl_bmasse: RV/TTV dynamical mass or Msini where inclination is unknown)."
            massEstimate != null -> massEstimate.uncertaintyNote
            else -> null
        }

        val surfaceGravityG = if (planetRadiusEarth != null && planetMassEarth != null && planetRadiusEarth > 0.0) {
            planetMassEarth / planetRadiusEarth.pow(2.0)
        } else null

        val bulkDensityGcm3 = if (planetRadiusEarth != null && planetMassEarth != null && planetRadiusEarth > 0.0) {
            AstrophysicsConstants.EARTH_DENSITY_GCM3 * (planetMassEarth / planetRadiusEarth.pow(3.0))
        } else null

        val escapeVelocityKms = if (planetRadiusEarth != null && planetMassEarth != null && planetRadiusEarth > 0.0) {
            AstrophysicsConstants.EARTH_ESCAPE_VEL_KMS * sqrt(planetMassEarth / planetRadiusEarth)
        } else null

        val composition = if (planetRadiusEarth != null && bulkDensityGcm3 != null) {
            when {
                planetRadiusEarth < 1.25 && bulkDensityGcm3 >= 4.5 -> PlanetaryCompositionClass.ROCKY_TERRESTRIAL
                planetRadiusEarth < 1.75 && bulkDensityGcm3 >= 3.0 -> PlanetaryCompositionClass.SUPER_EARTH_VOLATILE
                planetRadiusEarth in 1.4..2.6 && bulkDensityGcm3 in 1.2..3.0 -> PlanetaryCompositionClass.WATER_WORLD
                planetRadiusEarth in 1.75..4.5 -> PlanetaryCompositionClass.SUB_NEPTUNE
                planetRadiusEarth >= 8.0 && (derivedTeq ?: 0.0) > 1000.0 -> PlanetaryCompositionClass.HOT_JUPITER
                planetRadiusEarth >= 4.5 -> PlanetaryCompositionClass.JOVIAN_GAS_GIANT
                else -> PlanetaryCompositionClass.SUPER_EARTH_VOLATILE
            }
        } else null

        planetMassEarth?.let { m ->
            val massSource = if (!isMassEstimated) "NASA pscomppars ($massProvenance)" else "Chen & Kipping 2017 empirical (estimated)"
            logs.add("Planetary mass: ${String.format(Locale.US, "%.2f", m)} M⊕ ($massSource) | Bulk density: ${String.format(Locale.US, "%.2f", bulkDensityGcm3 ?: 0.0)} g/cm³")
            if (massEstimate?.isDegenerateJovian == true && isMassEstimated) {
                logs.add("WARNING: ${massEstimate.uncertaintyNote}")
            }
        }
        surfaceGravityG?.let { g ->
            logs.add("Surface gravity: ${String.format(Locale.US, "%.2f", g)} g⊕ | Escape velocity: ${String.format(Locale.US, "%.1f", escapeVelocityKms ?: 0.0)} km/s")
        }
        composition?.let {
            // SYN-004: Explicitly label radius-only composition as a preliminary hypothesis when mass is estimated
            val hypTag = if (isMassEstimated) " [PRELIMINARY HYPOTHESIS — empirical M-R estimate; dynamical mass required]" else ""
            logs.add("Planetary archetype: ${it.label}$hypTag")
        }

        if (archivalMatch.status == ArchivalCatalogStatus.NETWORK_UNAVAILABLE ||
            archivalMatch.status == ArchivalCatalogStatus.INCOMPLETE_CATALOG_CHECK
        ) {
            logs.add("WARNING: Archival cross-match incomplete (${archivalMatch.officialDisposition}). Novelty/absence in NASA catalogs is NOT verified.")
        }

        // 5. Final Diagnostic Verdict & Archival Integration
        // Audit Finding 03 / SYN-345: Confirmed planet recovery requires genuine photometric recovery (SNR >= 7.1, depth > 0)
        // AND a positive measured/supplied orbital period consistent with the archival period (never pass when periodDays <= 0).
        if (!measuredSnr.isFinite() || !measuredDepthPpm.isFinite() || measuredDepthPpm >= 1e6) {
            logs.add("Invalid photometric depth or signal-to-noise ratio.")
            return fallbackNoDetection(star, sector, tceName, archivalMatch, logs, periodDays, usable.size, foldedPhotometry, samplePoints)
        }
        val hasMeasuredTransit = measuredSnr >= 7.1 && measuredDepthPpm > 0.0
        val litPeriod = archivalMatch.literaturePeriodDays?.takeIf { it.isFinite() && it > 0.0 }
        val periodMatchesArchive = when {
            litPeriod == null -> false
            periodDays <= 0.0 || !periodDays.isFinite() -> false
            else -> abs(periodDays - litPeriod) / litPeriod <= 0.05
        }

        val verdict: XilonDiscoveryVerdict
        val verdictTitle: String
        val verdictSummary: String

        when {
            archivalMatch.status == ArchivalCatalogStatus.FALSE_POSITIVE_REJECTED && periodMatchesArchive -> {
                verdict = XilonDiscoveryVerdict.ECLIPSING_BINARY_FALSE_POSITIVE
                verdictTitle = "ARCHIVAL FALSE POSITIVE: ${archivalMatch.canonicalName}"
                verdictSummary = "NASA TFOPWG disposition marks this target as ${archivalMatch.officialDisposition} (measured SNR = ${String.format(Locale.US, "%.2f", measuredSnr)})."
                logs.add("Archival Vetting: Target rejected as ${archivalMatch.officialDisposition} in NASA TOI table.")
            }
            isBinaryByAsymmetry || isBinaryBySecondary || isDeepStellarEclipse -> {
                verdict = XilonDiscoveryVerdict.POSSIBLE_BLEND
                verdictTitle = "PHOTOMETRIC WARNING"
                verdictSummary = "Check blending, stellar variability and possible eclipses. The cause remains unverified."
            }
            hasMeasuredTransit && TessEbSnapshot.contains(star.ticId) -> {
                verdict = XilonDiscoveryVerdict.REVIEW_REQUIRED
                verdictTitle = "TESS EB CATALOG MATCH — REVIEW REQUIRED"
                verdictSummary = "This TIC appears in the Villanova eclipsing binary catalog. Compare both eclipses and orbital harmonics before attributing the signal to a planet."
            }
            hasMeasuredTransit && needsCatalogReview(archivalMatch.status, periodMatchesArchive) -> {
                verdict = XilonDiscoveryVerdict.REVIEW_REQUIRED
                verdictTitle = "TRANSIT SIGNAL REQUIRES REVIEW"
                verdictSummary = "Catalog status: ${archivalMatch.status}. Check the event period and target identity before assigning a planet."
            }
            archivalMatch.status == ArchivalCatalogStatus.CONFIRMED_PLANET_VALIDATION && hasMeasuredTransit &&
                litPeriod != null && abs(periodDays - litPeriod) / litPeriod > 0.001 -> {
                verdict = XilonDiscoveryVerdict.REVIEW_REQUIRED
                verdictTitle = "CHECK CATALOG PERIOD"
                verdictSummary = "The periods differ by more than the 0.1% screening tolerance. Check ephemerides and other signals on the same host."
            }
            archivalMatch.status == ArchivalCatalogStatus.CONFIRMED_PLANET_VALIDATION && hasMeasuredTransit && periodMatchesArchive -> {
                verdict = XilonDiscoveryVerdict.CONFIRMED_BENCHMARK_VALIDATION
                verdictTitle = "PERIOD MATCH WITH CATALOG PLANET — ${archivalMatch.canonicalName}"
                verdictSummary = "Period consistent with catalog object ${archivalMatch.canonicalName} (measured SNR = ${String.format(Locale.US, "%.1f", measuredSnr)}, depth = ${measuredDepthPpm.toInt()} ppm)."
                logs.add("Period match only. Check epoch, duration and source identity independently.")
            }
            archivalMatch.status == ArchivalCatalogStatus.CONFIRMED_PLANET_VALIDATION && !hasMeasuredTransit -> {
                if (measuredSnr in 5.0..7.1 && measuredDepthPpm > 0.0) {
                    verdict = XilonDiscoveryVerdict.MARGINAL_DETECTION
                    verdictTitle = "SUB-THRESHOLD SIGNAL ON CONFIRMED HOST (${archivalMatch.canonicalName})"
                    verdictSummary = "Catalog lists ${archivalMatch.canonicalName}, but analyzed photometry only shows a marginal dip (SNR = ${String.format(Locale.US, "%.2f", measuredSnr)} < 7.1 screening threshold); recovery not verified."
                } else {
                    verdict = XilonDiscoveryVerdict.NO_SIGNIFICANT_TRANSIT
                    verdictTitle = "NO TRANSIT RECOVERED (CATALOG HOST: ${archivalMatch.canonicalName})"
                    verdictSummary = "Catalog lists ${archivalMatch.canonicalName}, but no significant transit dip was measured in this photometry (SNR = ${String.format(Locale.US, "%.2f", measuredSnr)}, depth = ${measuredDepthPpm.toInt()} ppm)."
                }
                logs.add("Photometric verification failed to recover ${archivalMatch.canonicalName} (SNR=${String.format(Locale.US, "%.2f", measuredSnr)}, depth=${measuredDepthPpm.toInt()} ppm).")
            }
            archivalMatch.status == ArchivalCatalogStatus.NASA_TOI_CANDIDATE && isHz && hasMeasuredTransit -> {
                verdict = XilonDiscoveryVerdict.HABITABLE_ZONE_CANDIDATE
                verdictTitle = "TOI CANDIDATE AUDIT: HABITABLE ZONE (${archivalMatch.canonicalName})"
                verdictSummary = "Measured transit signal in Kopparapu habitable zone with S/N = ${String.format(Locale.US, "%.1f", measuredSnr)}."
            }
            archivalMatch.status == ArchivalCatalogStatus.NASA_TOI_CANDIDATE && periodMatchesArchive && measuredSnr >= 5.0 && measuredDepthPpm > 0.0 -> {
                verdict = if (hasMeasuredTransit) XilonDiscoveryVerdict.PRIMARY_EXOPLANET_CANDIDATE else XilonDiscoveryVerdict.MARGINAL_DETECTION
                verdictTitle = "TOI CANDIDATE AUDIT: ${archivalMatch.canonicalName}"
                verdictSummary = "Photometric analysis measured dip for NASA TOI candidate (${String.format(Locale.US, "%.1f", measuredSnr)})."
            }
            hasMeasuredTransit && isHz -> {
                verdict = XilonDiscoveryVerdict.HABITABLE_ZONE_CANDIDATE
                verdictTitle = "CANDIDATE: TEMPERATE HABITABLE ZONE SIGNAL"
                verdictSummary = "Measured transit signal (${String.format(Locale.US, "%.1f", measuredSnr)}) within Kopparapu habitable zone. Requires RV/imaging follow-up to rule out background blends."
            }
            hasMeasuredTransit -> {
                verdict = XilonDiscoveryVerdict.PRIMARY_EXOPLANET_CANDIDATE
                verdictTitle = "CANDIDATE: TRANSIT SIGNAL DETECTED"
                verdictSummary = "Measured transit signal (${String.format(Locale.US, "%.1f", measuredSnr)}) above the empirical 7.1 screening threshold. Requires ground-based follow-up."
            }
            measuredSnr in 5.0..7.1 && measuredDepthPpm > 0.0 -> {
                verdict = XilonDiscoveryVerdict.MARGINAL_DETECTION
                verdictTitle = "MARGINAL TRANSIT (SUB-THRESHOLD)"
                verdictSummary = "Dip detected at ${String.format(Locale.US, "%.1f", measuredSnr)}, below the empirical 7.1 screening threshold."
            }
            else -> {
                verdict = XilonDiscoveryVerdict.NO_SIGNIFICANT_TRANSIT
                verdictTitle = "NO SIGNIFICANT TRANSIT"
                verdictSummary = "Measured flux scatter (SNR = ${String.format(Locale.US, "%.2f", measuredSnr)}) did not pass the empirical screening threshold."
            }
        }

        val astrometryDossier = if (astrometryEngine.hasValidIcrsCoordinates(star.ra, star.dec)) {
            astrometryEngine.buildAstrometricDossier(
                ticId = star.ticId,
                raDeg = star.ra!!,
                decDeg = star.dec!!
            ).also { dos ->
                logs.add("Astrometry (ICRS): α=${dos.formattedRaSexagesimal}, δ=${dos.formattedDecSexagesimal}")
                logs.add("Galactic Frame (IAU 1958): l=${dos.galactic.lFormatted}, b=${dos.galactic.bFormatted}")
                logs.add("Clock estimate: ${dos.timeScale} ${dos.bjdTdbCurrent} (not TESS FITS cadence timing)")
            }
        } else null

        return XilonDetectionResult(
            star = star,
            sector = sector,
            tceName = tceName,
            photometricCadencesAnalyzed = usable.size,
            transitDepthPpm = measuredDepthPpm,
            transitDurationHours = durationHours,
            orbitalPeriodDays = periodDays,
            signalToNoiseRatio = measuredSnr,
            oddEvenTransitDeltaSigma = symmetryDeltaSigma,
            secondaryEclipseDepthPpm = secondaryDepthPpm,
            derivedPlanetRadiusEarth = planetRadiusEarth,
            derivedSemiMajorAxisAu = semiMajorAxisAu,
            derivedEquilibriumTempK = derivedTeq,
            derivedPlanetMassEarth = planetMassEarth,
            isMassEstimated = isMassEstimated,
            massUncertaintyNote = massUncertaintyNote,
            surfaceGravityEarthG = surfaceGravityG,
            planetDensityGcm3 = bulkDensityGcm3,
            escapeVelocityKms = escapeVelocityKms,
            compositionClass = composition,
            isHabitableZone = isHz,
            habitableZoneEvaluated = starTeffK != null && starTeffK in 2600.0..7200.0 &&
                starRadSun != null && starRadSun.isFinite() && starRadSun > 0.0 &&
                semiMajorAxisAu != null && semiMajorAxisAu.isFinite() && semiMajorAxisAu > 0.0,
            verdict = verdict,
            verdictTitle = verdictTitle,
            verdictSummary = verdictSummary,
            archivalCrossMatch = archivalMatch,
            lightCurveSample = samplePoints,
            foldedPhotometry = foldedPhotometry,
            analysisLog = logs,
            astrometry = astrometryDossier,
            secondaryEclipseTested = secondaryEclipseTested,
            radiusProvenance = radiusProvenance,
            massProvenance = massProvenance,
            compositionIsPreliminaryHypothesis = isMassEstimated
        )
    }

    /**
     * Folded Transit Profile Ingress vs Egress Symmetry Test:
     * Compares mean flux in ingress half (phase < 0) vs egress half (phase > 0).
     */
    private fun evaluateTransitProfileSymmetry(
        inTransit: List<MastPhotometryPoint>,
        rms: Double
    ): Double {
        if (inTransit.size < 6 || !rms.isFinite() || rms <= 0.0) return Double.NaN
        val ingress = inTransit.filter { it.phase < 0.0 }
        val egress = inTransit.filter { it.phase > 0.0 }

        if (ingress.size < 3 || egress.size < 3) return Double.NaN

        val ingressMean = ingress.map { it.detrendedFlux }.average()
        val egressMean = egress.map { it.detrendedFlux }.average()

        val diff = abs(ingressMean - egressMean)
        val combinedStdErr = (rms * sqrt(1.0 / ingress.size + 1.0 / egress.size))
        return if (combinedStdErr.isFinite() && combinedStdErr > 0.0 && diff.isFinite()) diff / combinedStdErr else Double.NaN
    }

    private fun downsampleLightCurve(points: List<MastPhotometryPoint>, targetCount: Int): List<MastPhotometryPoint> {
        if (targetCount == 0) return emptyList()
        if (points.size <= targetCount) return points
        val step = points.size.toDouble() / targetCount.toDouble()
        val result = mutableListOf<MastPhotometryPoint>()
        for (i in 0 until targetCount) {
            val idx = (i * step).toInt().coerceIn(0, points.lastIndex)
            result.add(points[idx])
        }
        return result
    }

    private fun fallbackNoDetection(
        star: MastStarProperties,
        sector: String,
        tceName: String,
        archivalMatch: ArchivalCrossMatch,
        logs: List<String>,
        periodDays: Double,
        rawPointCount: Int = 0,
        foldedPhotometry: XilonFoldedPhotometry? = null,
        plotSample: List<MastPhotometryPoint> = emptyList()
    ): XilonDetectionResult {
        val astrometryDossier = if (astrometryEngine.hasValidIcrsCoordinates(star.ra, star.dec)) {
            astrometryEngine.buildAstrometricDossier(star.ticId, star.ra, star.dec)
        } else null
        val hadPhotometry = rawPointCount > 0
        val rejected = archivalMatch.status == ArchivalCatalogStatus.FALSE_POSITIVE_REJECTED &&
            archivalMatch.literaturePeriodDays?.let { it.isFinite() && it > 0.0 &&
                periodDays.isFinite() && abs(periodDays - it) / it <= 0.05 } == true
        return XilonDetectionResult(
            star = star,
            sector = sector,
            tceName = tceName,
            photometricCadencesAnalyzed = rawPointCount,
            transitDepthPpm = 0.0,
            transitDurationHours = 0.0,
            orbitalPeriodDays = periodDays,
            signalToNoiseRatio = 0.0,
            oddEvenTransitDeltaSigma = Double.NaN,
            secondaryEclipseDepthPpm = 0.0,
            derivedPlanetRadiusEarth = archivalMatch.literatureRadiusEarth,
            derivedSemiMajorAxisAu = null,
            derivedEquilibriumTempK = null,
            derivedPlanetMassEarth = archivalMatch.literatureMassEarth,
            isHabitableZone = false,
            verdict = if (rejected) XilonDiscoveryVerdict.ECLIPSING_BINARY_FALSE_POSITIVE
                else XilonDiscoveryVerdict.NO_SIGNIFICANT_TRANSIT,
            verdictTitle = if (rejected) "ARCHIVAL FALSE POSITIVE • PHOTOMETRY INCONCLUSIVE"
                else if (hadPhotometry) "PHOTOMETRY INCONCLUSIVE" else "NO USABLE PHOTOMETRY",
            verdictSummary = if (hadPhotometry) {
                "Received $rawPointCount samples for TIC ${star.ticId}. Photometric significance could not be established. See analysis log."
            } else {
                "No usable samples for TIC ${star.ticId} in this analysis. Archive availability is unverified."
            },
            archivalCrossMatch = archivalMatch,
            lightCurveSample = plotSample,
            foldedPhotometry = foldedPhotometry,
            analysisLog = logs + "Secondary eclipse check: NOT TESTED (photometric significance unavailable).",
            astrometry = astrometryDossier,
            secondaryEclipseTested = false,
            radiusProvenance = if (archivalMatch.literatureRadiusEarth != null) "CATALOG_ARCHIVE" else "UNAVAILABLE",
            massProvenance = if (archivalMatch.literatureMassEarth != null) "CATALOG_ARCHIVAL_MASS_OR_MSINI" else "UNAVAILABLE",
            compositionIsPreliminaryHypothesis = false
        )
    }

    companion object {
        internal fun needsCatalogReview(status: ArchivalCatalogStatus, matches: Boolean): Boolean =
            when (status) {
                ArchivalCatalogStatus.CONFIRMED_PLANET_VALIDATION,
                ArchivalCatalogStatus.NASA_TOI_CANDIDATE -> !matches
                ArchivalCatalogStatus.POTENTIAL_NEW_SIGNAL -> false
                ArchivalCatalogStatus.FALSE_POSITIVE_REJECTED -> !matches
                else -> true
            }

        internal fun significantSecondary(z: Double, ppm: Double): Boolean =
            z.isFinite() && ppm.isFinite() && ppm > 0.0 && z > 4.5

        internal fun durationFractionOfOrbit(hours: Double, days: Double): Double? {
            if (!hours.isFinite() || !days.isFinite() || hours <= 0.0 || days <= 0.0) return null
            return (hours / (24.0 * days)).takeIf { it > 0.0 && it < 1.0 }
        }

        fun estimateContinuousMassFromRadius(r: Double): Double =
            AstrophysicsConstants.estimateMassEarthChenKipping2017(r)
    }
}
