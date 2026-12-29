package com.synthesis.domain.model

data class ExoplanetCandidate(
    val toiId: String,
    val ticId: String,
    val disposition: TfopwgDisposition,
    val catalogSource: ExoplanetCatalogSource,
    val orbitalPeriodDays: Double?,
    val transitDurationHours: Double?,
    val transitDepthPpm: Double?,
    val planetRadiusEarth: Double?,
    val planetMassEarth: Double?,
    val insolationEarthFlux: Double?,
    val equilibriumTempK: Double?,
    val stellarTessMagnitude: Double?,
    val stellarDistancePc: Double?,
    val stellarEffTempK: Double?,
    val stellarRadiusSun: Double?,
    val createdDate: String?,
    val lastUpdated: String?,
    val worthInvestigatingScore: Float,
    val earthSimilarityIndex: Float?,
    val isInHabitableZone: Boolean,
    val isUnvettedCandidate: Boolean = false,
    val anomalyType: String?,
    val discoveryMethod: String?,
    val scoreReasoning: List<String> = emptyList(),
    val discoveryYear: Int? = null,
    val candidateName: String = toiId,
    val starName: String = ticId,
    val depthPpm: Double? = transitDepthPpm,
    val depthMagnitudeDelta: Double? = null,
    val estimatedPeriodDays: Double? = orbitalPeriodDays,
    val estimatedRadiusEarth: Double? = planetRadiusEarth,
    val derivedRadiusEarth: Double? = planetRadiusEarth,
    val tmag: Double? = stellarTessMagnitude,
    val hostStarTmag: Double? = stellarTessMagnitude,
    val hostStarRadiusSun: Double? = stellarRadiusSun,
    val stellarTeffK: Double? = stellarEffTempK,
    val esi: Float? = earthSimilarityIndex,
    val discoverySummary: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val verdictLabel: String = "",
    val scientificRationale: String = "",
    /** SYN-116: Self-luminous internal effective temperature (e.g., young directly imaged giants) kept separate from radiative Teq. */
    val effectiveTempK: Double? = null,
    /** SYN-339: Explicit photometric bandpass for stellar magnitude ("Tmag", "Kp", "Vmag", "Optical"). */
    val photometricBand: String = "Tmag",
    /** SYN-115: Explicit HZ classification ("IN_HZ", "OUTSIDE_HZ", "UNKNOWN"). */
    val hzStatus: String = if (isInHabitableZone) "IN_HZ" else "UNKNOWN",
    /** Whether this row is served locally, including cache; not proof it shipped with the app. */
    val isLocalSnapshot: Boolean = false,
    /** SYN-334: Provenance of planetary radius ("MEASURED_TRANSIT", "ESTIMATED_MR_RELATION", "CATALOG"). */
    val radiusProvenance: String = "CATALOG",
    val officialToiId: String? = null,
    val kicId: String? = null,
    val archiveTable: String? = null,
    val archiveRetrievedAtMillis: Long? = null,
    /** Native catalog column to the published per-parameter reference, or explicit catalog provenance. */
    val parameterReferences: Map<String, String> = emptyMap(),
    val nasaMassProvenance: String? = null,
    val isCircumbinary: Boolean = false,
    val officialKoiId: String? = null,
    /** Stable archive row identity; never a host identifier shared by several planets. */
    val archiveObjectKey: String? = null,
    /** Set only on rows loaded from the packaged, checked Archive population. */
    val isBundledArchiveRecord: Boolean = false
)

enum class TfopwgDisposition {
    PC, CANDIDATE, APC, CONFIRMED, CP, KP, FP, FA, UNKNOWN,
    KEPLER_KOI, PHL_HABITABLE, CHEOPS_GAIA, CONFIRMED_BENCHMARK
}

enum class ExoplanetCatalogSource(
    val displayName: String = "TESS",
    val badgeColorHex: Long = 0xFF00E5FF
) {
    TESS("TESS", 0xFF00E5FF),
    KEPLER("Kepler", 0xFFFF9100),
    K2("K2", 0xFFFF9100),
    CONFIRMED("Confirmed", 0xFF00E676),
    UNVETTED_DISCOVERY("Unvetted Discovery", 0xFFE040FB),
    KEPLER_KOI("Kepler KOI", 0xFFFF9100),
    CHEOPS_GAIA("CHEOPS / Gaia", 0xFF00B0FF),
    PHL_HABITABLE("PHL Catalog", 0xFF00E676),
    CONFIRMED_BENCHMARK("Confirmed Benchmark", 0xFF00E676),
    PURE_TIC_CATALOG("Catalog Pure TIC", 0xFFFF1744),
    UNKNOWN("Catalog Necunoscut", 0xFF94A3B8)
}
