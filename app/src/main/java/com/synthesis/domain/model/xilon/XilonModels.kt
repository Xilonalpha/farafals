package com.synthesis.domain.model.xilon

/**
 * Explicit unit of the phase axis in a folded photometric series.
 * Never inferred from numeric magnitude heuristics.
 */
enum class PhaseUnit {
    ORBITAL_PHASE,
    HOURS_FROM_MID_TRANSIT,
    UNKNOWN
}

/**
 * Photometric photon measurement from MAST / TESS time-series
 */
data class MastPhotometryPoint(
    val phase: Double,          // Phase in units declared explicitly by PhaseUnit
    val detrendedFlux: Double,  // Fractional or relative flux delta (ppm or norm)
    val modelFlux: Double?,     // Fitted transit box/trapezoid model value
    val binCount: Int? = null,  // Number of underlying observations if this point is a visual bin average
    val isBinnedVisualAggregate: Boolean = false,
    val displayOnly: Boolean = false
)

/** Exact archive identity, separate from inferred stellar/catalog properties. */
data class DvtPhotometryProvenance(
    val tic: String,
    val sectors: String,
    val tce: String,
    val tableUrl: String,
    val archivePhaseUnit: String,
    val fluxColumn: String,
    val epochBtjd: Double? = null,
    val timeReference: String? = null,
    val tableRowCount: Int? = null,
    val acceptedResidualRowCount: Int? = null
) {
    val rejectedResidualRowCount: Int?
        get() = tableRowCount?.let { total -> acceptedResidualRowCount?.let { total - it } }
}

/** Complete unbinned fractional DVT residuals in an explicitly folded coordinate system.
 * This is not a chronology and cannot be used to search for independent periods or temporal autocorrelation.
 */
class XilonFoldedPhotometry internal constructor(
    val points: List<MastPhotometryPoint>,
    val phaseUnit: PhaseUnit,
    val periodDays: Double?,
    val provenance: DvtPhotometryProvenance?
) {
    init {
        require(phaseUnit != PhaseUnit.UNKNOWN)
        require(points.all { !it.isBinnedVisualAggregate && !it.displayOnly &&
            it.phase.isFinite() && it.detrendedFlux.isFinite() })
    }
}

/**
 * Host star astrophysical properties retrieved from MAST TESS Input Catalog (TIC)
 */
data class MastStarProperties(
    val ticId: String,
    val tMag: Double?,
    val teff: Double?,
    val radiusSun: Double?,
    val massSun: Double?,
    val distancePc: Double?,
    val ra: Double?,
    val dec: Double?,
    val luminosity: Double?,
    val magBand: String? = null,
    val gaiaMatchAmbiguous: Boolean = false,
    val parallaxSnr: Double? = null
)

enum class XilonDiscoveryVerdict(val label: String, val colorHex: Long) {
    CONFIRMED_BENCHMARK_VALIDATION("CATALOG PERIOD MATCH (BENCHMARK)", 0xFF00E676),
    PRIMARY_EXOPLANET_CANDIDATE("AUTONOMOUS EXOPLANET CANDIDATE", 0xFF00E676),
    HABITABLE_ZONE_CANDIDATE("HABITABLE ZONE PRIMARY TARGET", 0xFF00E5FF),
    ECLIPSING_BINARY_FALSE_POSITIVE("FALSE POSITIVE FLAG", 0xFFFF1744),
    MARGINAL_DETECTION("MARGINAL CANDIDATE (SUB-THRESHOLD)", 0xFFFF9100),
    NO_SIGNIFICANT_TRANSIT("NO SIGNIFICANT TRANSIT RECOVERED", 0xFF9E9E9E),
    POSSIBLE_BLEND("POSSIBLE BLEND OR ECLIPSE", 0xFFFF9100),
    REVIEW_REQUIRED("SIGNAL REQUIRES REVIEW", 0xFFFF9100)
}

enum class ArchivalCatalogStatus {
    CONFIRMED_PLANET_VALIDATION,  // Found in NASA pscomppars or TOI CP/KP
    NASA_TOI_CANDIDATE,           // Found in NASA toi table with disposition PC
    AMBIGUOUS_CANDIDATE,          // Found in NASA toi table with disposition APC (Ambiguous)
    FALSE_POSITIVE_REJECTED,      // Marked as FP, FA, EB, PPC in TOI table
    UNKNOWN_DISPOSITION,          // Found in NASA toi table with missing/unrecognized disposition
    NETWORK_UNAVAILABLE,          // Network unreachable, HTTP error, or timeout during query
    INCOMPLETE_CATALOG_CHECK,     // Partial catalog query failure — absence cannot be asserted
    POTENTIAL_NEW_SIGNAL          // No matching entry in queried pscomppars and toi; not proof of novelty
}

enum class PlanetaryCompositionClass(val label: String, val description: String, val colorHex: Long) {
    ROCKY_TERRESTRIAL("Rocky / Iron-Silicate Core", "Comparable to Earth or Mercury with high bulk density", 0xFF00E676),
    SUPER_EARTH_VOLATILE("Super-Earth / Heavy Mantle", "Dense silicate-iron interior with possible volatile envelope", 0xFF00E5FF),
    WATER_WORLD("Ocean World / Volatile-Rich", "Significant H2O volatile layer over high-pressure ice mantle", 0xFF2979FF),
    SUB_NEPTUNE("Sub-Neptune / Gas Dwarf", "Rocky core enveloped in substantial hydrogen/helium atmosphere", 0xFFAB47BC),
    JOVIAN_GAS_GIANT("Jovian / Gas Giant", "Massive hydrogen-helium fluid interior with deep metallic core", 0xFFFFB300),
    HOT_JUPITER("Hot Jupiter / Inflated Giant", "Thermally expanded Jovian atmosphere due to intense stellar insolation", 0xFFFF7043)
}

data class ArchivalCrossMatch(
    val status: ArchivalCatalogStatus,
    val canonicalName: String,             // e.g. "WASP-126 b" or "TOI-1895.01" or "Uncatalogued Target"
    val officialDisposition: String,       // e.g. "CONFIRMED PLANET" or "PLANET CANDIDATE (PC)" or "UNRECORDED"
    val discoveryYear: Int?,               // e.g. 2016
    val discoveryFacility: String?,        // e.g. "SuperWASP-South"
    val literaturePeriodDays: Double?,     // e.g. 3.28883
    val literatureDurationHours: Double?,  // e.g. 3.4368
    val literatureDepthPpm: Double?,       // e.g. 7005.7
    val literatureRadiusEarth: Double?,    // e.g. 10.51
    val literatureMassEarth: Double? = null, // e.g. 89.0 (from NASA pscomppars pl_bmasse)
    val isBenchmarkTarget: Boolean         // true for known confirmed validation
) {
    val isPresentInNasaArchive: Boolean
        get() = status == ArchivalCatalogStatus.CONFIRMED_PLANET_VALIDATION ||
            status == ArchivalCatalogStatus.NASA_TOI_CANDIDATE ||
            status == ArchivalCatalogStatus.AMBIGUOUS_CANDIDATE ||
            status == ArchivalCatalogStatus.FALSE_POSITIVE_REJECTED ||
            status == ArchivalCatalogStatus.UNKNOWN_DISPOSITION

    val archiveNotes: String get() = "Dispoziție oficială: $officialDisposition • Catalogat ca $canonicalName (${discoveryFacility ?: "NASA Archive"})."
}

/**
 * Analysis of accepted cadence measurements in archived DV residual photometry
 */
data class XilonDetectionResult(
    val star: MastStarProperties,
    val sector: String,
    val tceName: String,
    val photometricCadencesAnalyzed: Int,
    val transitDepthPpm: Double,
    val transitDurationHours: Double,
    val orbitalPeriodDays: Double,
    val signalToNoiseRatio: Double,           // SNR in sigmas (threshold >= 7.1)
    val oddEvenTransitDeltaSigma: Double,      // Folded ingress vs egress profile symmetry delta in sigmas; NaN = unavailable
    val secondaryEclipseDepthPpm: Double,      // Occultation depth at phase ~ 0.5
    val derivedPlanetRadiusEarth: Double?,     // Rp = R* * sqrt(depth) in R⊕
    val derivedSemiMajorAxisAu: Double?,       // a = (M* * P^2)^(1/3)
    val derivedEquilibriumTempK: Double?,      // Teq in Kelvin
    val derivedPlanetMassEarth: Double? = null,       // Estimated or measured mass in M⊕
    val isMassEstimated: Boolean = false,             // true when mass is empirically estimated from Rp (not RV/TTV)
    val massUncertaintyNote: String? = null,          // Explicit regime & uncertainty caveat (e.g., Jovian degeneracy)
    val surfaceGravityEarthG: Double? = null,         // g / g⊕ = (M/M⊕) / (R/R⊕)^2
    val planetDensityGcm3: Double? = null,            // Mean density in g/cm³
    val escapeVelocityKms: Double? = null,            // v_esc in km/s
    val compositionClass: PlanetaryCompositionClass? = null,
    val isHabitableZone: Boolean,
    val verdict: XilonDiscoveryVerdict,
    val verdictTitle: String,
    val verdictSummary: String,
    val archivalCrossMatch: ArchivalCrossMatch,
    val lightCurveSample: List<MastPhotometryPoint>, // Display only; never use for scientific estimates.
    val analysisLog: List<String>,
    val astrometry: com.synthesis.engine.astrometry.AstrometryEngine.AstrometricTargetDossier? = null,
    val secondaryEclipseTested: Boolean = false,
    val radiusProvenance: String = "UNKNOWN",
    val massProvenance: String = "UNKNOWN",
    val compositionIsPreliminaryHypothesis: Boolean = isMassEstimated,
    val habitableZoneEvaluated: Boolean = false,
    val foldedPhotometry: XilonFoldedPhotometry? = null
)

/** A matching catalogue event does not authenticate photometry or turn folded phases into TIME. */
internal fun XilonDetectionResult.matchedDvtPhotometryProvenance(): DvtPhotometryProvenance? {
    val source = foldedPhotometry?.provenance ?: return null
    if (photometricCadencesAnalyzed <= 0 ||
        source.tic != star.ticId || source.sectors != sector || source.tce != tceName ||
        !source.tic.matches(Regex("[1-9][0-9]{0,15}")) ||
        !source.sectors.matches(Regex("s[0-9]{4}-s[0-9]{4}")) ||
        !source.tce.matches(Regex("TCE_[1-9][0-9]*")) ||
        source.archivePhaseUnit !in setOf("days", "hours", "cycles") || source.fluxColumn != "LC_DETREND"
    ) return null
    val expected = "https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/${source.tic}/table/" +
        "?tce=${source.tce.removePrefix("TCE_")}&sector=${source.sectors}"
    return source.takeIf { it.tableUrl == expected }
}

/**
 * Presets of unvetted or high-priority candidate stars available for immediate scan
 */
data class TargetStarCandidate(
    val ticId: String,
    val name: String,
    val description: String,
    val sector: String,
    val tce: String,
    val estimatedMag: Double,
    val targetType: String,
    val knownClassification: String,
    val advisoryPriority: String = "MEDIUM", // HIGH_VALUE_UNVETTED, HABITABLE_ZONE_BLINDSPOT, BENCHMARK_CONTROL
    val scientificReason: String = "Candidate star from TESS survey.",
    val raDeg: Double? = null,
    val decDeg: Double? = null,
    val sourceCatalog: String = "TESS"
) {
    val targetName: String get() = name
    val hasValidCoordinates: Boolean get() =
        raDeg?.let { it.isFinite() && it >= 0.0 && it < 360.0 } == true &&
            decDeg?.let { it.isFinite() && it in -90.0..90.0 } == true
}

enum class PureTicCandidateType {
    CONFIRMED_BENCHMARK,
    UNVETTED_HIGH_PRIORITY,
    LIVE_AUTONOMOUS_INGESTION
}

enum class TicSortOption(val label: String) {
    LIVE_NEWEST("Recente / Live"),
    SNR_DESC("SNR Descrescător"),
    DEPTH_DESC("Adâncime (ppm)"),
    PERIOD_ASC("Perioadă Orbitală"),
    DISTANCE_ASC("Distanță Minimă"),
    TMAG_BRIGHTEST("Mag (Cea mai strălucitoare)"),
    PERIOD_SHORTEST("Perioadă scurtă"),
    SNR_HIGHEST("SNR Maxim")
}

// Length-prefix the identifiers. Distinct names such as Aa and BB can have
// identical hashCode values. Explicit provider keys always take precedence.
internal fun localTicKey(tic: String, sector: String, name: String, period: Double?): String =
    "LOCAL2:${tic.length}:$tic${sector.length}:$sector${name.length}:$name:" +
        (period?.takeIf { it.isFinite() && it > 0.0 }?.toRawBits()?.toString() ?: "?")

data class PureTicCandidate(
    val ticId: String,
    val name: String,
    val sector: String,
    val tmag: Double = Double.NaN,
    val apparentMag: Double = tmag,
    val periodDays: Double? = null,
    val estimatedPeriodDays: Double? = periodDays,
    val transitDurationHours: Double = 0.0,
    val transitDepthPpm: Double = 0.0,
    val snr: Double = Double.NaN,
    val snrSigma: Double = snr,
    val isHabitableZone: Boolean = false,
    val isInHabitableZone: Boolean = isHabitableZone,
    val candidateType: PureTicCandidateType = PureTicCandidateType.UNVETTED_HIGH_PRIORITY,
    val raDeg: Double = Double.NaN,
    val decDeg: Double = Double.NaN,
    val stellarTeffK: Double = 0.0,
    val stellarRadiusSun: Double = 0.0,
    val stellarMassSun: Double = 0.0,
    val distancePc: Double = 0.0,
    val discoveryOrigin: String = "TESS",
    val whyNoToi: String = "",
    val potentialPlanetaryType: String = "Necunoscut",
    val scientificPriority: String = "NEEVALUAT",
    val scientificNotes: String = "",
    val isLiveIngested: Boolean = false,
    val ingestionTimestamp: Long = 0L,
    val profileSymmetryDeltaSigma: Double = Double.NaN,
    val candidateKey: String = localTicKey(ticId, sector, name, estimatedPeriodDays),
    val hasValidCoordinates: Boolean = raDeg.isFinite() && decDeg.isFinite() && raDeg in 0.0..360.0 && decDeg in -90.0..90.0,
    val tmagAvailable: Boolean = apparentMag.isFinite(),
    val snrMeasured: Boolean = snrSigma.isFinite() && snrSigma > 0.0,
    val symmetryMeasured: Boolean = profileSymmetryDeltaSigma.isFinite(),
    val officialToiId: String? = null,
    val toiCatalogRadiusEarth: Double? = null,
    val toiCatalogTeqK: Double? = null,
    val toiCatalogInsolation: Double? = null,
    val toiCatalogRowUpdated: String? = null
)
