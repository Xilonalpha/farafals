package com.synthesis.domain.model.xilon

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import java.time.Instant

enum class TicRenderEngine(val label: String) {
    RECHARTS("Recharts JS (D3 / SVG)"),
    COMPOSE_CANVAS("Canvas Jetpack Compose (Native)")
}

enum class Tic1419AnalysisTab(val label: String) {
    TRANSIT_DEPTH("Stare Fotometrică TIC v8.2"),
    PROFILE_SYMMETRY("Evaluare Zgomot TESS"),
    JSON_PARAMETERS("Date Catalog TIC v8.2 (JSON)")
}

/**
 * Local TIC v8.2 stellar dossier for TIC 141913165 (2MASS J06190025-7258472).
 * The static snapshot retrieval timestamp is undocumented; no inference about SPOC coverage.
 */
data class Tic141913165ReportData(
    @SerializedName("targetIdentifiers")
    val targetIdentifiers: TargetIdentifiers = TargetIdentifiers(),

    @SerializedName("transitObservationalParameters")
    val transitObservationalParameters: TransitObservationalParameters = TransitObservationalParameters(),

    @SerializedName("hostStellarProperties")
    val hostStellarProperties: HostStellarProperties = HostStellarProperties(),

    @SerializedName("derivedPlanetaryCharacteristics")
    val derivedPlanetaryCharacteristics: DerivedPlanetaryCharacteristics = DerivedPlanetaryCharacteristics(),

    @SerializedName("literatureAndCrossReference")
    val literatureAndCrossReference: LiteratureAndCrossReference = LiteratureAndCrossReference(),

    @SerializedName("vettingAndArchivalCrossMatch")
    val vettingAndArchivalCrossMatch: VettingAndArchivalCrossMatch = VettingAndArchivalCrossMatch()
) {
    data class TargetIdentifiers(
        @SerializedName("ticId") val ticId: String = "141913165",
        @SerializedName("canonicalName") val canonicalName: String = "TIC 141913165 (2MASS J06190025-7258472 • fără tranzit verificat local)",
        @SerializedName("sector") val sector: String = "CVZ Sud (TIC v8.2)",
        @SerializedName("tceId") val tceId: String = "NONE",
        @SerializedName("status") val status: String = "ARCHIVE_STATUS_UNVERIFIED",
        @SerializedName("verdict") val verdict: String = "STELLAR TARGET — NO TRANSIT VERIFIED IN LOCAL DATA",
        @SerializedName("raDeg") val raDeg: Double = 94.7510454169509,
        @SerializedName("decDeg") val decDeg: Double = -72.9797696655108,
        @SerializedName("raSexagesimal") val raSexagesimal: String = "06h 19m 00.25s",
        @SerializedName("decSexagesimal") val decSexagesimal: String = "-72° 58' 47.2\"",
        @SerializedName("galacticLongitudeL") val galacticLongitudeL: Double = 283.7328,
        @SerializedName("galacticLatitudeB") val galacticLatitudeB: Double = -28.2134,
        @SerializedName("timeBjdTdb") val timeBjdTdb: Double? = null,
        @SerializedName("timeBtjd") val timeBtjd: Double? = null,
        @SerializedName("tessMag") val tessMag: Double = 16.671
    )

    data class TransitObservationalParameters(
        @SerializedName("periodDays") val periodDays: Double? = null,
        @SerializedName("durationHours") val durationHours: Double? = null,
        @SerializedName("depthPpm") val depthPpm: Double? = null,
        @SerializedName("depthPpt") val depthPpt: Double? = null,
        @SerializedName("transitSnrSigma") val transitSnrSigma: Double? = null,
        @SerializedName("profileSymmetryDeltaSigma") val profileSymmetryDeltaSigma: Double? = null,
        @SerializedName("secondaryEclipsePpm") val secondaryEclipsePpm: Double? = null
    )

    data class HostStellarProperties(
        @SerializedName("starRadiusSolar") val starRadiusSolar: Double = 1.451,
        @SerializedName("starMassSolar") val starMassSolar: Double = 1.060,
        @SerializedName("starTeffKelvin") val starTeffKelvin: Double = 5875.0,
        @SerializedName("starDistancePc") val starDistancePc: Double = 4208.4
    )

    data class DerivedPlanetaryCharacteristics(
        @SerializedName("planetRadiusEarth") val planetRadiusEarth: Double? = null,
        @SerializedName("estimatedMassEarth") val estimatedMassEarth: Double? = null,
        @SerializedName("surfaceGravityG") val surfaceGravityG: Double? = null,
        @SerializedName("bulkDensityGCm3") val bulkDensityGCm3: Double? = null,
        @SerializedName("escapeVelocityKmS") val escapeVelocityKmS: Double? = null,
        @SerializedName("equilibriumTempKelvin") val equilibriumTempKelvin: Double? = null,
        @SerializedName("semiMajorAxisAu") val semiMajorAxisAu: Double? = null,
        @SerializedName("habitableZoneStatus") val habitableZoneStatus: String = "UNKNOWN",
        @SerializedName("compositionArchetype") val compositionArchetype: String = "N/A (No verified transit)"
    )

    data class LiteratureAndCrossReference(
        @SerializedName("nasaAdsUrl") val nasaAdsUrl: String = "https://ui.adsabs.harvard.edu/search/q=%22TIC+141913165%22+OR+%22TIC141913165%22+OR+%222MASS+J06190025-7258472%22&sort=date+desc",
        @SerializedName("arxivUrl") val arxivUrl: String = "https://arxiv.org/search/astro-ph?query=TIC+141913165&searchtype=all",
        @SerializedName("cdsSimbadUrl") val cdsSimbadUrl: String = "https://simbad.u-strasbg.fr/simbad/sim-id?Ident=TIC+141913165"
    )

    data class VettingAndArchivalCrossMatch(
        @SerializedName("nasaPscompparsMatch") val nasaPscompparsMatch: Boolean? = null,
        @SerializedName("nasaToiMatch") val nasaToiMatch: Boolean? = null,
        @SerializedName("officialDisposition") val officialDisposition: String = "STEA TIC v8.2 — statut arhivă neverificat live",
        @SerializedName("vettingNotes") val vettingNotes: String = "Date de catalog locale; absența unui tranzit în datele locale nu demonstrează absența din arhive.",
        @SerializedName("dataSource") val dataSource: String = "ExoFOP-TESS TIC v8.2 (TESS Input Catalog v8.2, snapshot static).",
        @SerializedName("pipeline") val pipeline: String = "Static Catalog Snapshot Only (No Synthetic Photometry).",
        @SerializedName("snapshotDateIso") val snapshotDateIso: String = "UNKNOWN",
        @SerializedName("isStaticSnapshot") val isStaticSnapshot: Boolean = true,
        @SerializedName("requiresLiveVerification") val requiresLiveVerification: Boolean = true,
        @SerializedName("liveVerifiedAtIso") val liveVerifiedAtIso: String? = null,
        @SerializedName("lastSuccessfulQuery") val lastSuccessfulQuery: SuccessfulArchiveQuery? = null
    )

    data class SuccessfulArchiveQuery(
        val verifiedAtIso: String,
        val sourceLabel: String,
        val nasaToiMatch: Boolean,
        val nasaPscompparsMatch: Boolean,
    )

    /**
     * SYN-321: Reconciles the static TIC v8.2 snapshot against a live MAST/ExoFOP query result.
     * Never asserts current absence of TOI/TCE without recording the live verification timestamp.
     */
    fun withLiveArchiveVerification(
        nasaToiExists: Boolean?,
        nasaPsExists: Boolean?,
        verifiedAtIso: String,
        liveSourceLabel: String = "NASA Exoplanet Archive TAP / ExoFOP-TESS Live Query",
        now: Instant = Instant.now(),
    ): Tic141913165ReportData {
        val verifiedAt = runCatching { Instant.parse(verifiedAtIso) }.getOrNull()
        if (nasaToiExists == null || nasaPsExists == null ||
            verifiedAt == null || verifiedAt.isAfter(now) || liveSourceLabel.isBlank()) {
            return copy(
                targetIdentifiers = targetIdentifiers.copy(status = "ARCHIVE_STATUS_UNVERIFIED"),
                vettingAndArchivalCrossMatch = VettingAndArchivalCrossMatch(
                    officialDisposition = "SNAPSHOT STATIC NEVERIFICAT LIVE (Interogare indisponibilă sau neverificabilă)",
                    lastSuccessfulQuery = vettingAndArchivalCrossMatch.lastSuccessfulQuery,
                )
            )
        }
        val toiFound = nasaToiExists == true
        val psFound = nasaPsExists == true
        val disp = when {
            psFound -> "PLANETĂ CONFIRMATĂ ÎN ARHIVA NASA (Verificat live $verifiedAtIso)"
            toiFound -> "ÎNREGISTRARE TOI ÎN ARHIVA NASA (Verificat live $verifiedAtIso)"
            else -> "INTEROGĂRILE NASA TOI ȘI PS NU AU RETURNAT CORESPONDENȚE (Verificat live $verifiedAtIso)"
        }
        return copy(
            targetIdentifiers = targetIdentifiers.copy(
                status = when {
                    psFound -> "LIVE_NASA_PS_CONFIRMED"
                    toiFound -> "LIVE_NASA_TOI_PRESENT"
                    else -> "LIVE_VERIFIED_NO_TOI"
                }
            ),
            vettingAndArchivalCrossMatch = vettingAndArchivalCrossMatch.copy(
                nasaPscompparsMatch = psFound,
                nasaToiMatch = toiFound,
                officialDisposition = disp,
                dataSource = liveSourceLabel,
                isStaticSnapshot = false,
                requiresLiveVerification = false,
                liveVerifiedAtIso = verifiedAt.toString(),
                lastSuccessfulQuery = SuccessfulArchiveQuery(verifiedAt.toString(), liveSourceLabel, toiFound, psFound),
            )
        )
    }

    private fun hasPhysicalFields(): Boolean {
        val id = targetIdentifiers
        val host = hostStellarProperties
        val transit = transitObservationalParameters
        val planet = derivedPlanetaryCharacteristics
        fun positive(v: Double?) = v == null || (v.isFinite() && v > 0.0)
        fun nonnegative(v: Double?) = v == null || (v.isFinite() && v >= 0.0)
        fun fraction(v: Double?, upper: Double) = v == null || (v.isFinite() && v in 0.0..upper)
        return id.raDeg >= 0.0 && id.raDeg < 360.0 && id.decDeg in -90.0..90.0 &&
            id.galacticLongitudeL >= 0.0 && id.galacticLongitudeL < 360.0 &&
            id.galacticLatitudeB in -90.0..90.0 && id.tessMag.isFinite() &&
            positive(id.timeBjdTdb) && (id.timeBtjd?.isFinite() != false) &&
            listOf(host.starRadiusSolar, host.starMassSolar, host.starTeffKelvin, host.starDistancePc,
                transit.periodDays, transit.durationHours, planet.planetRadiusEarth, planet.estimatedMassEarth,
                planet.surfaceGravityG, planet.bulkDensityGCm3, planet.escapeVelocityKmS,
                planet.equilibriumTempKelvin, planet.semiMajorAxisAu).all(::positive) &&
            fraction(transit.depthPpm, 1_000_000.0) && fraction(transit.depthPpt, 1000.0) &&
            nonnegative(transit.transitSnrSigma) && nonnegative(transit.profileSymmetryDeltaSigma) &&
            fraction(transit.secondaryEclipsePpm, 1_000_000.0)
    }

    companion object {
        val DEFAULT = Tic141913165ReportData()

        val RAW_JSON_REPORT: String = com.google.gson.GsonBuilder().serializeNulls().create().toJson(DEFAULT)

        fun fromJsonOrNull(json: String): Tic141913165ReportData? {
            if (json.isBlank()) return null
            return try {
                val document = com.google.gson.JsonParser.parseString(json).asJsonObject
                fun hasNumbers(section: String, vararg names: String): Boolean {
                    val fields = document.getAsJsonObject(section) ?: return false
                    return names.all { key ->
                        val value = fields.get(key)
                        value?.isJsonPrimitive == true && value.asJsonPrimitive.isNumber
                    }
                }
                // Do not fill missing imported facts with the curated defaults of this dossier.
                if (!hasNumbers("targetIdentifiers", "raDeg", "decDeg", "galacticLongitudeL", "galacticLatitudeB", "tessMag") ||
                    !hasNumbers("hostStellarProperties", "starRadiusSolar", "starMassSolar", "starTeffKelvin", "starDistancePc")
                ) return null
                val parsed = Gson().fromJson(document, Tic141913165ReportData::class.java)
                if (parsed?.targetIdentifiers == null || parsed.targetIdentifiers.ticId != "141913165" ||
                    parsed.transitObservationalParameters == null || parsed.hostStellarProperties == null ||
                    parsed.derivedPlanetaryCharacteristics == null || parsed.literatureAndCrossReference == null ||
                    parsed.vettingAndArchivalCrossMatch == null || !parsed.hasPhysicalFields()) null
                // An imported description cannot attest that a request ran on this device.
                else parsed.copy(
                    targetIdentifiers = parsed.targetIdentifiers.copy(status = "ARCHIVE_STATUS_UNVERIFIED"),
                    vettingAndArchivalCrossMatch = VettingAndArchivalCrossMatch(),
                )
            } catch (_: Exception) {
                null
            }
        }

        fun fromJson(json: String = RAW_JSON_REPORT): Tic141913165ReportData {
            return fromJsonOrNull(json)
                ?: throw IllegalArgumentException("Invalid or empty Tic141913165ReportData JSON payload")
        }
    }
}

data class Tic141913165PhotometryPoint(
    val phaseHours: Double,
    val phaseFraction: Double,
    val normalizedFlux: Double,
    val modelFlux: Double,
    val depthPpm: Double,
    val isInTransit: Boolean,
    val isIngress: Boolean,
    val isEgress: Boolean,
    val isBottom: Boolean
)

data class Tic141913165SymmetryPoint(
    val timeFromMidTransitHours: Double,
    val ingressFlux: Double,
    val egressMirroredFlux: Double,
    val deltaFlux: Double,
    val modelFlux: Double
)

/**
 * Does NOT generate synthetic photometry for TIC 141913165 because no measured curve is supplied here.
 */
object Tic141913165PhotometryGenerator {
    fun generateTransitPoints(
        data: Tic141913165ReportData = Tic141913165ReportData.DEFAULT,
        totalPoints: Int = 0
    ): List<Tic141913165PhotometryPoint> = emptyList()

    fun generateSymmetryPoints(
        data: Tic141913165ReportData = Tic141913165ReportData.DEFAULT,
        sampleCount: Int = 0
    ): List<Tic141913165SymmetryPoint> = emptyList()
}
