package com.synthesis.engine.xilon

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import com.synthesis.data.remote.api.GaiaApi
import com.synthesis.data.remote.api.requireTapRows
import com.synthesis.domain.model.xilon.XilonDetectionResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import java.security.MessageDigest
import java.nio.ByteBuffer
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sqrt

data class GaiaNeighborStar(
    val sourceId: String,
    val raDeg: Double,
    val decDeg: Double,
    val deltaRaArcsec: Double,   // Eastward offset = (ra - ra0) * cos(dec0) * 3600
    val deltaDecArcsec: Double,  // Northward offset = (dec - dec0) * 3600
    val separationArcsec: Double,
    val gMag: Double,
    val deltaGMag: Double,       // G_neighbor - G_target (negative means neighbor is brighter!)
    val fluxRatio: Double,       // F_neighbor / F_target = 10^(-0.4 * deltaG)
    val ruwe: Double?,
    val parallaxMas: Double?,
    val teffK: Double?,
    val isTargetStar: Boolean,
    val gaiaRelease: String = "DR3"
)

enum class VettingCheckStatus {
    PASS, WARN, FAIL, UNAVAILABLE
}

/** Scope and provenance of a chronological, independently searched signal. */
data class IndependentVettingEvidence(
    val fitsUri: String,
    val fitsSha256: String,
    val sector: Int,
    val periodDays: Double,
    val epochBtjd: Double,
    val timeScaleHeader: String,
    val analyzedCadences: Int,
    val nativeCadenceMode: Boolean,
    val fluxColumn: String,
    val weightingMode: String,
    val coveredControlPhases: List<Int>,
    val controlPhasesWithDips: List<Int>,
    val pixelStatus: String,
    val additionalSectorStatus: String,
    val secondaryErrorPpm: Double?
)

data class RealVettingAuditReport(
    val ticId: String,
    val targetRaDeg: Double?,
    val targetDecDeg: Double?,
    val targetGaiaSourceId: String?,
    val targetGaiaGMag: Double?,
    val targetRuwe: Double?,
    val ruweStatus: VettingCheckStatus,
    val ruweNote: String,
    val oddDepthPpm: Double?,
    val evenDepthPpm: Double?,
    val oddEvenSigmaDiff: Double?,
    val oddEvenStatus: VettingCheckStatus,
    val oddEvenNote: String,
    val secondaryDepthPpm: Double?,
    val secondarySnr: Double?,
    val secondaryStatus: VettingCheckStatus,
    val secondaryNote: String,
    val neighborsWithin60Arcsec: List<GaiaNeighborStar>,
    val aperture42ContaminationRatio: Double, // sum(F_neighbor / F_target) within 2 TESS pixels (42")
    val dilutionCorrectedDepthPpm: Double?,
    val crowdingStatus: VettingCheckStatus,
    val crowdingNote: String,
    val overallDisposition: String,
    val overallStatus: VettingCheckStatus,
    val exoFopUrl: String,
    val usedRawFitsData: Boolean,
    val sourceFitsUri: String? = null,
    val internationalCatalogs: List<InternationalCatalogEvidence> = emptyList(),
    val independentEvidence: IndependentVettingEvidence? = null,
    val independentFitsStatus: String? = null,
    val gaiaRosterSha256: String? = null
)

/**
 * Performs quantitative anti-False-Positive astrophysical vetting strictly on real measurements:
 * 1. ESA Gaia DR4/DR3 60" neighborhood & 42" (2 TESS pixels) flux dilution audit
 * 2. Gaia DR4/DR3 RUWE astrometric fit diagnostic (not a binary classification)
 * 3. Odd vs. Even transit depth comparison (from FITS timestamps only)
 * 4. Secondary eclipse check at orbital phase 0.5
 */
@Singleton
class RealVettingEngine @Inject constructor(
    private val gaiaApi: GaiaApi,
    @ApplicationContext private val context: Context,
) {
    suspend fun runFullVettingAudit(
        detection: XilonDetectionResult,
        rawFitsBls: RealFitsBlsResult? = null
    ): RealVettingAuditReport = runAudit(
        detection.star.ticId, detection.star.ra ?: detection.astrometry?.raDeg,
        detection.star.dec ?: detection.astrometry?.decDeg, detection, rawFitsBls
    )

    /** Do not require a TOI/TCE or take an archived ephemeris, depth or disposition as input. */
    suspend fun runIndependentVettingAudit(
        rawFitsBls: RealFitsBlsResult,
        targetRaDeg: Double?,
        targetDecDeg: Double?
    ): RealVettingAuditReport =
        runAudit(rawFitsBls.ticId, targetRaDeg, targetDecDeg, null, rawFitsBls)

    /** Catalogue neighborhood only. The caller owns its independently measured time series. */
    internal suspend fun runHunterFieldAudit(tic: String, ra: Double, dec: Double): RealVettingAuditReport =
        runAudit(tic, ra, dec, null, null, fieldOnly = true)

    private suspend fun runAudit(
        tic: String, ra: Double?, dec: Double?, detection: XilonDetectionResult?, rawFitsBls: RealFitsBlsResult?,
        fieldOnly: Boolean = false
    ): RealVettingAuditReport = withContext(Dispatchers.IO) {
        val cleanTic = requireNotNull(vettingTic(tic))
        require(rawFitsBls == null || vettingTic(rawFitsBls.ticId) == cleanTic) { "FITS target mismatch" }
        val independent = detection == null
        val independentFitsStatus = if (independent && !fieldOnly) assessIndependentFits(rawFitsBls) else null
        val exoFopUrl = "https://exofop.ipac.caltech.edu/tess/target.php?id=$cleanTic"

        // 1. Live ESA Gaia DR4/DR3 60" (0.0167 deg) neighborhood & RUWE query
        // Accept valid ICRS (0.0, 0.0) by checking coordinate domain & finiteness rather than abs > 1e-4
        val hasValidCoords = ra != null && dec != null &&
            ra.isFinite() && dec.isFinite() && ra >= 0.0 && ra < 360.0 && dec in -90.0..90.0
        val gaiaAttempts = mutableListOf<String>()
        val sourceAvailable = independentFitsStatus == null || independentFitsStatus == "VERIFIED"
        val neighborhood = if (hasValidCoords && sourceAvailable) {
            queryGaiaNeighborhood(ra!!, dec!!, "DR4", gaiaAttempts)
                ?: queryGaiaNeighborhood(ra, dec, "DR3", gaiaAttempts)
        } else null
        val rawNeighbors = neighborhood?.rows.orEmpty()

        // SYN-048, SYN-158..160: Match target strictly in Gaia G band; NEVER mix TESS Tmag with Gaia G
        // and NEVER default deltaG=0 when target Gaia G is absent!
        val closeCandidates = rawNeighbors.filter { it.separationArcsec <= 6.0 }.sortedBy { it.separationArcsec }
        val targetEntry = closeCandidates.singleOrNull()
        val release = neighborhood?.release ?: "DR4/DR3"
        val isAmbiguousTargetMatch = closeCandidates.size > 1
        val targetG = targetEntry?.gMag?.takeIf { it.isFinite() }
        val targetRuwe = targetEntry?.ruwe?.takeIf { it.isFinite() && it > 0.0 }

        val resolvedNeighbors = rawNeighbors.map { n ->
            val isTarget = targetEntry != null && n.sourceId == targetEntry.sourceId
            val dG = if (targetG != null) n.gMag - targetG else Double.NaN
            val fluxRatio = when {
                isTarget -> 1.0
                targetG != null && dG.isFinite() -> 10.0.pow(-0.4 * dG)
                else -> Double.NaN
            }
            n.copy(deltaGMag = dG, fluxRatio = fluxRatio, isTargetStar = isTarget)
        }.sortedBy { it.separationArcsec }

        // SYN-049, SYN-161, SYN-162: Contamination inside approximate 2-pixel (42") circular aperture screening estimate, not an upper bound in TESS.
        // Only compute contamination & dilution-corrected depth when Gaia target G is actually matched & verified!
        val nonTargetIn42 = resolvedNeighbors.filter { !it.isTargetStar && it.separationArcsec <= 42.0 }
        val canComputeContamination = hasValidCoords && rawNeighbors.isNotEmpty() && targetG != null &&
            nonTargetIn42.all { it.fluxRatio.isFinite() && it.fluxRatio >= 0.0 }
        val contaminationRatio = if (canComputeContamination) {
            nonTargetIn42.mapNotNull { it.fluxRatio.takeIf { f -> f.isFinite() && f >= 0.0 } }.sum()
        } else {
            Double.NaN
        }
        // A shared TIC identifies a star, not a particular event. Reuse the repository
        // period association rule and never assign a different planet's diagnostics.
        val expected = detection?.orbitalPeriodDays ?: Double.NaN
        val sector = detection?.sector?.let(::tessSectorRange)
        val isArchiveTce = detection?.tceName?.startsWith("TCE_") == true
        val mismatched = !independent && rawFitsBls != null && rawFitsBls.hasUsableTransit && (
            (isArchiveTce && sector != null && (rawFitsBls.headerSector ?: 0) !in sector) ||
            ((isArchiveTce || (expected.isFinite() && expected > 0.0)) &&
                !sameVettingPeriod(expected, rawFitsBls.bestPeriodDays)))
        val usable = rawFitsBls?.takeIf { it.hasUsableTransit && !mismatched && sourceAvailable }
        val controls = usable?.shape?.controls.orEmpty()
        val independentEvidence = if (independent && usable != null) IndependentVettingEvidence(
            fitsUri = usable.dataUri,
            fitsSha256 = requireNotNull(usable.fitsSha256),
            sector = requireNotNull(usable.headerSector),
            periodDays = usable.bestPeriodDays,
            epochBtjd = usable.bestEpochBtjd,
            timeScaleHeader = usable.timeScaleHeader,
            analyzedCadences = usable.validCadences,
            nativeCadenceMode = usable.preserveNativeSampling,
            fluxColumn = usable.fluxColumnUsed,
            weightingMode = usable.weightingMode,
            coveredControlPhases = controls.filter { it.covered > 0 }.map { it.percent },
            controlPhasesWithDips = controls.filter { it.covered > 0 && it.hits > 0 }.map { it.percent },
            pixelStatus = usable.pixelAudit.status,
            additionalSectorStatus = usable.sectorCheck.status,
            secondaryErrorPpm = usable.secondaryErrorPpm?.takeIf { it.isFinite() && it > 0.0 }
        ) else null
        val measuredDepth = (if (rawFitsBls == null) detection?.transitDepthPpm else usable?.transitDepthPpm)
            ?: Double.NaN
        val rawCorrectedDepth = if (canComputeContamination) {
            estimateSapDilutionDepth(measuredDepth, contaminationRatio,
                rawFitsBls?.fluxColumnUsed, rawFitsBls?.headerTicIdVerified == true)
        } else null
        // SYN-162: Reject physically impossible dilution-corrected depth >= 1e6 ppm (>100% flux drop)
        val isDilutionModelIncompatible = rawCorrectedDepth != null && rawCorrectedDepth >= 1_000_000.0
        val dilutionCorrectedDepth = if (isDilutionModelIncompatible) null else rawCorrectedDepth?.takeIf { it.isFinite() }
        val ambigSuffix = if (isAmbiguousTargetMatch) " [Atenție: potrivire pozițională <6\" ambiguă între ${closeCandidates.size} surse Gaia fără ID/epocă confirmată]" else ""
        val approxNote = " [Gaia $release; potrivire pozițională, fără propagare de epocă; catalogul poate fi incomplet. Aproximare apertură circulară 42\" fără PRF/mască pixeli TESS; banda Gaia G. Corecția adâncimii este doar o estimare pentru SAP cu TIC verificat; nu se reaplică fluxului PDCSAP/KSPSAP.]"

        val (crowdingStatus, crowdingNote) = when {
            !hasValidCoords -> VettingCheckStatus.UNAVAILABLE to "Lipsă coordonate ICRS valide (RA/Dec) pentru interogarea Gaia $release."
            !sourceAvailable -> VettingCheckStatus.UNAVAILABLE to "Interogarea Gaia nu a fost pornită: sursa FITS nu este verificată."
            resolvedNeighbors.isEmpty() -> VettingCheckStatus.UNAVAILABLE to "Gaia TAP: ${gaiaAttempts.joinToString("; ")}. Nicio sursă verificată pe raza de 60\" — adâncimea originală rămâne necorectată."
            isAmbiguousTargetMatch -> VettingCheckStatus.UNAVAILABLE to "Identitate Gaia ambiguă; contaminarea nu poate fi estimată."
            targetG == null -> VettingCheckStatus.UNAVAILABLE to "Ținta nu a fost identificată în Gaia $release (<6\") în banda G (nu se amestecă Tmag cu G) — contaminarea este indisponibilă."
            !canComputeContamination || !contaminationRatio.isFinite() -> VettingCheckStatus.UNAVAILABLE to "Catalog Gaia incomplet sau magnitudini indisponibile; contaminarea nu poate fi estimată."
            isDilutionModelIncompatible -> (if (independent) VettingCheckStatus.WARN else VettingCheckStatus.FAIL) to
                "Model de diluție incompatibil: adâncimea corectată ar depăși 100% (${String.format(Locale.US, "%.0f", rawCorrectedDepth)} ppm) — posibil NEB sau model de apertură incompatibil.$approxNote$ambigSuffix"
            contaminationRatio > 0.50 -> (if (independent) VettingCheckStatus.WARN else VettingCheckStatus.FAIL) to
                "Proxy contaminare severă (Gaia G, 42\"): ${nonTargetIn42.size} vecini adaugă ${String.format(Locale.US, "%.1f", contaminationRatio * 100.0)}% flux parazit (risc mare NEB).$approxNote$ambigSuffix"
            contaminationRatio > 0.10 -> VettingCheckStatus.WARN to
                "Contaminare moderată (${String.format(Locale.US, "%.1f", contaminationRatio * 100.0)}% flux din ${nonTargetIn42.size} vecini < 42\"); factor ×${String.format(Locale.US, "%.2f", 1.0 + contaminationRatio)}.$approxNote$ambigSuffix"
            else -> VettingCheckStatus.WARN to
                "Câmp aparent curat (aproximare 42\"): ${nonTargetIn42.size} vecini slabi, contaminare estimată ${String.format(Locale.US, "%.2f", contaminationRatio * 100.0)}%.$approxNote$ambigSuffix"
        }

        // 2. Gaia DR4/DR3 RUWE astrometric binarity check
        val (ruweStatus, ruweNote) = when {
            targetRuwe == null -> VettingCheckStatus.UNAVAILABLE to "RUWE indisponibil în Gaia $release pentru această țintă."
            targetRuwe > 2.0 -> VettingCheckStatus.WARN to "RUWE = ${String.format(Locale.US, "%.2f", targetRuwe)} (> 2.0): exces astrometric major — indică o ajustare astrometrică problematică; binaritatea nu este demonstrată."
            targetRuwe > 1.4 -> VettingCheckStatus.WARN to "RUWE = ${String.format(Locale.US, "%.2f", targetRuwe)} (1.4–2.0): ajustare astrometrică de verificat; nu demonstrează un companion."
            else -> VettingCheckStatus.PASS to "RUWE = ${String.format(Locale.US, "%.2f", targetRuwe)} (≤ 1.4): nu depășește pragul euristic; nu exclude un companion."
        }

        // 3. Odd vs. Even transit depth check (strictly requires real multi-orbit FITS timestamps;
        //    never conflates phase-folded ingress/egress symmetry with true Odd vs. Even depth comparison)
        val oddDepth = usable?.oddDepthPpm?.takeIf { it.isFinite() && it >= 0.0 && it < 1e6 }
        val evenDepth = usable?.evenDepthPpm?.takeIf { it.isFinite() && it >= 0.0 && it < 1e6 }
        val oddEvenSigma = usable?.oddEvenSigmaDiff?.takeIf { it.isFinite() && it >= 0.0 }

        val (oddEvenStatus, oddEvenNote) = when {
            oddEvenSigma == null || oddDepth == null || evenDepth == null -> VettingCheckStatus.UNAVAILABLE to
                "Date insuficiente. Comparația cere minimum două evenimente pare și două impare, fiecare cu minimum două momente distincte și incertitudine estimabilă."
            oddEvenSigma >= 3.0 -> (if (independent) VettingCheckStatus.WARN else VettingCheckStatus.FAIL) to
                "Diferență Odd/Even = ${String.format(Locale.US, "%.2f", oddEvenSigma)}σ (≥ 3σ). Verifică o posibilă binară cu eclipse."
            oddEvenSigma > 2.0 -> VettingCheckStatus.WARN to
                "Diferență Odd/Even = ${String.format(Locale.US, "%.2f", oddEvenSigma)}σ (2–3σ): asimetrie moderată, necesită verificare suplimentară."
            else -> VettingCheckStatus.PASS to
                "Consistent Odd/Even (Δ = ${String.format(Locale.US, "%.2f", oddEvenSigma)}σ ≤ 2σ): testul singur nu confirmă o planetă."
        }

        // 4. Secondary eclipse check at phase 0.5
        val secDepth = usable?.secondaryDepthPpm?.takeIf { it.isFinite() && it >= 0.0 && it < 1e6 }
            ?: detection?.secondaryEclipseDepthPpm?.takeIf { rawFitsBls == null && detection?.secondaryEclipseTested == true && it.isFinite() && it >= 0.0 }
        val secSnr = usable?.secondarySnr?.takeIf { it.isFinite() && it >= 0.0 }

        val (secStatus, secNote) = when {
            secSnr == null || secDepth == null -> VettingCheckStatus.UNAVAILABLE to
                "Nu există acoperire fotometrică suficientă în jurul fazei 0.5 (descarcă FITS brut pentru verificare)."
            secSnr > 3.5 -> VettingCheckStatus.WARN to
                "Eclipsă secundară semnificativă la faza 0.5 (SNR = ${String.format(Locale.US, "%.2f", secSnr)}σ, ${secDepth?.toInt()?.toString() ?: "N/A"} ppm): originea semnalului necesită verificare."
            secSnr > 2.2 -> VettingCheckStatus.WARN to
                "Ușoară scădere la faza 0.5 (SNR = ${String.format(Locale.US, "%.2f", secSnr)}σ): originea rămâne incertă."
            else -> VettingCheckStatus.PASS to
                "Nicio scădere semnificativă la faza 0.5. Alte faze rămân netestate (SNR = ${String.format(Locale.US, "%.2f", secSnr)}σ)."
        }

        // Overall disposition strictly derived from real checks
        val statuses = listOf(crowdingStatus, ruweStatus, oddEvenStatus, secStatus)
        val failCount = statuses.count { it == VettingCheckStatus.FAIL }
        val warnCount = statuses.count { it == VettingCheckStatus.WARN }
        val passCount = statuses.count { it == VettingCheckStatus.PASS }

        val archivedRejection = detection?.archivalCrossMatch?.takeIf {
            rawFitsBls == null && it.status == com.synthesis.domain.model.xilon.ArchivalCatalogStatus.FALSE_POSITIVE_REJECTED
        }
        val (overallStatus, overallDisposition) = when {
            fieldOnly -> VettingCheckStatus.UNAVAILABLE to "Positional field diagnostics only; not a signal association."
            independentFitsStatus != null && independentFitsStatus != "VERIFIED" ->
                VettingCheckStatus.UNAVAILABLE to "Evaluarea semnalului FITS nu este disponibilă ($independentFitsStatus)."
            mismatched -> VettingCheckStatus.UNAVAILABLE to
                "FITS / TCE • Semnalul BLS nu corespunde evenimentului selectat."
            archivedRejection != null -> VettingCheckStatus.FAIL to archivedRejection.officialDisposition
            rawFitsBls != null && usable == null -> VettingCheckStatus.UNAVAILABLE to
                "Date FITS insuficiente pentru evaluarea unui tranzit periodic."
            independent && (usable?.sectorCheck?.status != "REPEATED" ||
                usable?.pixelAudit?.status != "NEAR_TARGET" || usable?.shape?.hasControlCoverage != true) ->
                VettingCheckStatus.UNAVAILABLE to "Localizarea, repetarea independentă sau fazele de control sunt incomplete. Verifică și avertizările individuale."
            failCount > 0 -> VettingCheckStatus.FAIL to "RISC RIDICAT DE FALSE POSITIVE ($failCount teste eșuate)"
            statuses.any { it == VettingCheckStatus.UNAVAILABLE } -> VettingCheckStatus.UNAVAILABLE to
                "DATE INCOMPLETE — unul sau mai multe teste locale sunt indisponibile; verifică și avertizările individuale."
            TessEbSnapshot.contains(cleanTic) -> VettingCheckStatus.WARN to "TIC în catalogul TESS EB. Verifică sursa și perioada eclipselor."
            rawFitsBls?.sectorCheck?.status in setOf("CONTROL_ALERT", "PARTIAL", "NOT_RECOVERED") ->
                VettingCheckStatus.WARN to "Verifică sectoarele suplimentare, fazele de control și posibila acumulare a erorii perioadei."
            rawFitsBls?.pixelAudit?.status in setOf("CONTROL_ALERT","OFFSET_ALERT") ->
                VettingCheckStatus.WARN to "Localizare incertă sau deplasată în imaginile TESS"
            rawFitsBls?.shape?.needsReview == true ->
                VettingCheckStatus.WARN to "Verifică variația periodică și faza de control din sectorul inițial."
            rawFitsBls?.belowReferenceSde == true -> VettingCheckStatus.WARN to
                "SDE sub reperul exploratoriu. FAP necalibrată. Verifică semnalul în alte observații."
            warnCount > 0 -> VettingCheckStatus.WARN to "CANDIDAT CU AVERTIZĂRI ($warnCount puncte de verificat)"
            rawFitsBls != null && rawFitsBls.sectorCheck.status != "REPEATED" ->
                VettingCheckStatus.UNAVAILABLE to "Repetarea în alt sector este insuficient documentată"
            rawFitsBls != null && rawFitsBls.pixelAudit.status != "NEAR_TARGET" ->
                VettingCheckStatus.UNAVAILABLE to "Localizarea în imaginile TESS lipsește sau este neconcludentă"
            rawFitsBls != null && rawFitsBls.shape == null ->
                VettingCheckStatus.UNAVAILABLE to "Comparație fotometrică indisponibilă"
            passCount == statuses.size -> VettingCheckStatus.PASS to "Teste locale trecute. Originea planetară rămâne neconfirmată."
            else -> VettingCheckStatus.UNAVAILABLE to "DATE INCOMPLETE — verifică acoperirea și sursele disponibile"
        }

        RealVettingAuditReport(
            ticId = cleanTic,
            targetRaDeg = ra,
            targetDecDeg = dec,
            targetGaiaSourceId = targetEntry?.sourceId,
            targetGaiaGMag = targetG,
            targetRuwe = targetRuwe,
            ruweStatus = ruweStatus,
            ruweNote = ruweNote,
            oddDepthPpm = oddDepth,
            evenDepthPpm = evenDepth,
            oddEvenSigmaDiff = oddEvenSigma,
            oddEvenStatus = oddEvenStatus,
            oddEvenNote = oddEvenNote,
            secondaryDepthPpm = secDepth,
            secondarySnr = secSnr,
            secondaryStatus = secStatus,
            secondaryNote = secNote,
            neighborsWithin60Arcsec = resolvedNeighbors,
            aperture42ContaminationRatio = contaminationRatio,
            dilutionCorrectedDepthPpm = dilutionCorrectedDepth,
            crowdingStatus = crowdingStatus,
            crowdingNote = crowdingNote,
            overallDisposition = overallDisposition,
            overallStatus = overallStatus,
            exoFopUrl = exoFopUrl,
            usedRawFitsData = usable != null,
            sourceFitsUri = rawFitsBls?.dataUri,
            internationalCatalogs = if (hasValidCoords && sourceAvailable)
                InternationalCatalogAudit.search(ra!!, dec!!, File(context.noBackupFilesDir, "international-catalog-pages-v1"),
                    selected = if (fieldOnly) setOf("SIMBAD", "VizieR Gaia DR3", "AAVSO VSX via VizieR",
                        "ASAS-SN via VizieR") else null)
            else emptyList(),
            independentEvidence = independentEvidence,
            independentFitsStatus = independentFitsStatus,
            gaiaRosterSha256 = neighborhood?.identitySha256
        )
    }

    private data class GaiaNeighborhood(val release: String, val rows: List<GaiaNeighborStar>,
                                        val identitySha256: String)

    private suspend fun queryGaiaNeighborhood(raDeg: Double, decDeg: Double, release: String,
                                              attempts: MutableList<String>): GaiaNeighborhood? {
        return try {
            val radiusDeg = 60.0 / 3600.0 // 60 arcsec (~2.86 TESS pixels)
            val schema = if (release == "DR4") "gaiadr4" else "gaiadr3"
            val region = "FROM $schema.gaia_source WHERE 1=CONTAINS(POINT('ICRS', ra, dec), CIRCLE('ICRS', $raDeg, $decDeg, $radiusDeg))"
            suspend fun countSources(): Long {
                val rows = gaiaApi.queryGaiaTap(query = "SELECT COUNT(*) $region").requireTapRows()
                require(rows.size() == 1 && rows[0].asJsonArray.size() == 1)
                return rows[0].asJsonArray[0].asString.toLong().also { require(it >= 0L) }
            }
            val expected = countSources()
            // Page by exact 64-bit source ID; no arbitrary source-count cutoff.
            var lastId = 0L
            var received = 0L
            val cosDec = cos(Math.toRadians(decDeg))
            val list = mutableListOf<GaiaNeighborStar>()

            while (received < expected) {
                val page = gaiaApi.queryGaiaTap(query =
                    "SELECT TOP 500 source_id, ra, dec, phot_g_mean_mag, ruwe, parallax " +
                    "$region AND source_id > $lastId ORDER BY source_id").requireTapRows()
                require(page.size() in 1..500)
                for (elem in page) {
                    require(elem.isJsonArray)
                    val row = elem.asJsonArray
                    require(row.size() == 6)
                    val sourceId = row[0].takeIf { !it.isJsonNull }?.asString ?: error("Missing Gaia source ID")
                    require(sourceId.matches(Regex("[0-9]+")))
                    val nRa = row[1].takeIf { !it.isJsonNull }?.asDouble ?: error("Missing Gaia coordinates")
                    val nDec = row[2].takeIf { !it.isJsonNull }?.asDouble ?: error("Missing Gaia coordinates")
                    val gMag = row[3].takeIf { !it.isJsonNull }?.asDouble ?: Double.NaN
                    val ruwe = if (row.size() > 4 && !row[4].isJsonNull) row[4].asDouble else null
                    val plx = if (row.size() > 5 && !row[5].isJsonNull) row[5].asDouble else null
                    val teff: Double? = null

                    val numericId = sourceId.toLong()
                    require(numericId > lastId)
                    lastId = numericId
                    received++
                    require(received <= expected)
                    require(nRa.isFinite() && nRa >= 0.0 && nRa < 360.0 && nDec.isFinite() && nDec in -90.0..90.0)
                    var dRaDeg = nRa - raDeg
                    if (dRaDeg > 180.0) dRaDeg -= 360.0
                    if (dRaDeg < -180.0) dRaDeg += 360.0
                    val dRaArcsec = dRaDeg * cosDec * 3600.0
                    val dDecArcsec = (nDec - decDeg) * 3600.0
                    val sepArcsec = gaiaAngularSeparationArcsec(raDeg, decDeg, nRa, nDec)
                    require(sepArcsec <= 60.001)

                    list.add(
                        GaiaNeighborStar(
                            sourceId = sourceId,
                            raDeg = nRa,
                            decDeg = nDec,
                            deltaRaArcsec = dRaArcsec,
                            deltaDecArcsec = dDecArcsec,
                            separationArcsec = sepArcsec,
                            gMag = gMag,
                            deltaGMag = 0.0,
                            fluxRatio = 0.0,
                            ruwe = ruwe,
                            parallaxMas = plx,
                            teffK = teff,
                            isTargetStar = false,
                            gaiaRelease = release
                        )
                    )
            }
                }
            require(received == expected)
            // Confirm the exact ordered IDs across independent listings. The
            // rows and query scope remain tied to one release; no count-only
            // proof, no mixing of DR3 and DR4 populations.
            val first = GaiaRosterDigest()
            for (star in list) first.add(star.sourceId)
            val second = GaiaRosterDigest()
            var verified = 0L
            while (true) {
                val p = gaiaApi.queryGaiaTap(query =
                    "SELECT TOP 500 source_id $region AND source_id > ${second.lastId} ORDER BY source_id").requireTapRows()
                require(p.size() <= 500)
                if (p.size() == 0) break
                for (raw in p) {
                    require(raw.isJsonArray && raw.asJsonArray.size() == 1)
                    second.add(raw.asJsonArray[0].asString)
                    verified++
                    require(verified <= expected)
                }
            }
            require(verified == received)
            val identity = first.finish()
            require(second.finish() == identity)
            attempts.add("$release: $received surse, lista ordonată verificată")
            GaiaNeighborhood(release,list,identity)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            attempts.add("$release: interogare sau validare eșuată (${e.javaClass.simpleName})")
            null
        }
    }

}

/** Acceptance of source evidence, not classification of astrophysical origin. */
internal fun assessIndependentFits(fits: RealFitsBlsResult?): String = when {
    fits == null -> "MISSING_FITS"
    !fits.headerTicIdVerified -> "UNVERIFIED_TIC"
    fits.qualityFlagStatus != "FILTERED_QUALITY_ZERO" -> "UNVERIFIED_QUALITY"
    !fits.hasUsableTransit -> "NO_USABLE_PERIODIC_SIGNAL"
    fits.headerSector?.let { it > 0 } != true || !fits.dataUri.startsWith("mast:") ||
        fits.fitsSha256?.matches(Regex("[a-f0-9]{64}")) != true ||
        !fits.timeScaleHeader.matches(Regex("TDB_BJDREF_[0-9]+(?:\\.[0-9]+)?_CONVERTED_TO_BTJD")) ->
        "MISSING_FITS_PROVENANCE"
    fits.cadences.size != fits.validCadences || fits.cadences.isEmpty() ||
        fits.cadences.any { !it.btjd.isFinite() || !it.detrendedFlux.isFinite() } ||
        (1 until fits.cadences.size).any { fits.cadences[it - 1].btjd >= fits.cadences[it].btjd } ->
        "UNVERIFIED_CHRONOLOGY"
    else -> "VERIFIED"
}

internal fun vettingTic(raw: String): String? =
    Regex("(?i)^(?:TIC\\s*)?([0-9]{1,12})$").matchEntire(raw.trim())
        ?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0L }?.toString()

/** SHA-256 of exact ascending source IDs, IEEE-style network byte order
 * 64-bit integers. Not a hash of the source photometric parameter values. */
internal class GaiaRosterDigest {
    private val hash = MessageDigest.getInstance("SHA-256")
    private val bytes = ByteBuffer.allocate(8)
    var lastId: Long = 0
        private set
    fun add(raw: String) {
        require(raw.isNotEmpty() && raw.all { it in '0'..'9' })
        val value = checkNotNull(raw.toLongOrNull())
        require(value > lastId)
        lastId = value
        hash.update(bytes.putLong(0,value).array())
    }
    fun finish(): String = hash.digest().joinToString("") { "%02x".format(it) }
}

/** Stable spherical distance, including wraparound and polar fields. */
internal fun gaiaAngularSeparationArcsec(ra1: Double, dec1: Double, ra2: Double, dec2: Double): Double {
    val a = Math.toRadians(dec1)
    val b = Math.toRadians(dec2)
    val d = Math.toRadians(ra2 - ra1)
    val h = kotlin.math.sin((b-a)/2).pow(2) + cos(a)*cos(b)*kotlin.math.sin(d/2).pow(2)
    return Math.toDegrees(2 * kotlin.math.asin(sqrt(h.coerceIn(0.0, 1.0)))) * 3600
}

internal fun sameVettingPeriod(expected: Double, measured: Double): Boolean =
    com.synthesis.data.repository.xilon.XilonRepository.uniqueEventIndex(listOf(measured), expected) == 0
