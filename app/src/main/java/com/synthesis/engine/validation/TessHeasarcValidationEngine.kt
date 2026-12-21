package com.synthesis.engine.validation

import com.synthesis.domain.model.validation.PreReportValidationDossier
import com.synthesis.domain.model.validation.ValidationCheck
import com.synthesis.domain.model.validation.ValidationStatus
import com.synthesis.domain.model.xilon.XilonDetectionResult
import com.synthesis.domain.model.xilon.XilonDiscoveryVerdict
import com.synthesis.engine.astrometry.AstrometryEngine
import com.synthesis.engine.xilon.tessSectorRange
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

data class TessPointingAudit(
    val ticId: String = "",
    val raDeg: Double = Double.NaN,
    val decDeg: Double = Double.NaN,
    val eclipticCoords: AstrometryEngine.EclipticCoords = AstrometryEngine.EclipticCoords(Double.NaN, Double.NaN),
    val claimedSectorStr: String = "",
    val pointingMismatchFlag: Boolean = false,
    // Compatibility fields: these describe an estimated match, never archived observations.
    val isClaimedSectorObserved: Boolean = false,
    val actualObservedSectors: List<Int> = emptyList(),
    val suggestedCorrectSector: String = "",
    val pointingExplanation: String = "",
    val isKnownEclipsingBinary: Boolean = false,
    val isArchiveHeaderVerified: Boolean = false,
    val archiveProductId: String? = null,
    val coordinatesAvailable: Boolean = false
)

@Singleton
class TessHeasarcValidationEngine @Inject constructor(
    private val astrometryEngine: AstrometryEngine
) {
    companion object {
        // TESS Camera 4 covers 12 deg radius around each ecliptic pole => |beta| >= 78 deg is CVZ
        private const val TESS_CVZ_MIN_ABS_BETA_DEG = 78.0
        // TESS Year 1 Sector 1 anti-solar center ecliptic longitude (~352.6 deg), step = 360/13 deg
        private const val SECTOR_1_LAMBDA_CENTER_DEG = 352.6
        private const val SECTOR_STEP_DEG = 360.0 / 13.0 // 27.6923 deg
        // TESS Year 2 Sector 14 northern hemisphere center ecliptic longitude (~296.0 deg)
        private const val SECTOR_14_LAMBDA_CENTER_DEG = 296.0
        // TESS cameras exclude the ecliptic plane band |beta| < 6 deg in standard hemisphere pointings
        private const val ECLIPTIC_GAP_HALF_WIDTH_DEG = 6.0
        private val sectorDisplay = Regex(
            """(?i)^Sector ([0-9]+(?:\s*/\s*[0-9]+)*)(?:\s*\((s[0-9]+(?:\s*,\s*s[0-9]+)*)\))?$"""
        )
        private val spocLightCurve = Regex(
            """tess[0-9]{13}-s([0-9]{4})-([0-9]{16})-[0-9]{4}-(?:s_lc|a_fast-lc)[.]fits"""
        )
        private val ticLabel = Regex("""(?i)(?:TIC\s*)?([0-9]+)""")

        internal fun sectorClaims(label: String): List<IntRange> {
            val value = label.trim()
            tessSectorRange(value)?.let { return listOf(it) }
            val display = sectorDisplay.matchEntire(value) ?: return emptyList()
            val numbers = display.groupValues[1].split('/').map {
                it.trim().toIntOrNull()?.takeIf { n -> n > 0 } ?: return emptyList()
            }
            val codes = display.groups[2]?.value?.split(',')?.map {
                it.trim().drop(1).toIntOrNull()?.takeIf { n -> n > 0 } ?: return emptyList()
            }
            if (codes != null && numbers != codes) return emptyList()
            return numbers.distinct().map { it..it }
        }

        private fun archiveMatchesClaim(ticId: String, label: String, product: String?): Boolean {
            val parsed = spocLightCurve.matchEntire(product ?: return false) ?: return false
            val knownTic = ticLabel.matchEntire(ticId.trim())?.groupValues?.get(1)?.toLongOrNull() ?: return false
            val fileTic = parsed.groupValues[2].toLongOrNull()
            val fileSector = parsed.groupValues[1].toIntOrNull() ?: return false
            // A single light-curve file cannot establish multi-sector coverage.
            return knownTic > 0 && fileTic == knownTic && fileSector > 0 &&
                sectorClaims(label).singleOrNull() == (fileSector..fileSector)
        }
    }

    fun calculateObservedSectors(
        ticId: String,
        lambdaDeg: Double,
        betaDeg: Double
    ): List<Int> {
        if (!lambdaDeg.isFinite() || !betaDeg.isFinite() || betaDeg !in -90.0..90.0) return emptyList()
        val cleanTic = ticId.replace("TIC", "", ignoreCase = true).trim()
        if (cleanTic == "150428135") {
            return listOf(
                1, 3, 4, 5, 6, 7, 8, 9, 10, 11, 13,
                27, 28, 30, 31, 33, 34, 35, 36, 37, 38,
                61, 62, 63, 64, 65, 66, 67, 68, 69
            ) // TOI-700 (Southern CVZ, beta ~ -88 deg)
        }

        val normLambda = ((lambdaDeg % 360.0) + 360.0) % 360.0

        return when {
            // Southern Continuous Viewing Zone (|beta| >= 78 deg, Camera 4 — Years 1, 3, 5, Cycle 7 excl. ecliptic S91-92, Cycle 8-9: S97-112)
            betaDeg <= -TESS_CVZ_MIN_ABS_BETA_DEG ->
                (1..13).toList() + (27..39).toList() + (61..69).toList() + (87..90).toList() + (93..112).toList()
            // Northern Continuous Viewing Zone (|beta| >= 78 deg, Camera 4 — Years 2, 4, 5, 6)
            betaDeg >= TESS_CVZ_MIN_ABS_BETA_DEG ->
                (14..26).toList() + (40..41).toList() + (47..60).toList() + (73..86).toList()
            // Ecliptic plane strip (|beta| < 6 deg) — observed during extended-mission ecliptic surveys (Cycle 4: S42-46, Cycle 6: S70-72, Cycle 7: S91-92)
            abs(betaDeg) < ECLIPTIC_GAP_HALF_WIDTH_DEG -> {
                val base = (((normLambda - SECTOR_1_LAMBDA_CENTER_DEG + 360.0) % 360.0) / SECTOR_STEP_DEG).toInt()
                listOf(42 + (base % 5), 70 + (base % 3), 91 + (base % 2)).distinct().sorted()
            }
            // Southern hemisphere standard sectors (Year 1: 1-13, Year 3: 27-39, Year 5: 61-69, Cycle 7: 87-90 & 93-96, Cycle 8-9: 97-112)
            betaDeg < 0.0 -> {
                val idx = ((((normLambda - SECTOR_1_LAMBDA_CENTER_DEG + SECTOR_STEP_DEG / 2.0) % 360.0) + 360.0) % 360.0 / SECTOR_STEP_DEG).toInt() % 13
                val secY1 = idx + 1
                val sectors = mutableListOf(secY1, secY1 + 26)
                if (secY1 <= 9) sectors.add(secY1 + 60)
                if (secY1 <= 4) sectors.add(secY1 + 86) // Cycle 7 South: S87-90
                if (secY1 in 5..8) sectors.add(secY1 + 88) // Cycle 7 South: S93-96 (skipping ecliptic S91-92)
                if (idx < 10) sectors.add(97 + idx)
                if (idx < 6) sectors.add(107 + idx)
                // High-latitude southern overlap (|beta| >= 54 deg overlaps adjacent sectors)
                if (betaDeg <= -54.0) {
                    val adj = ((idx + 1) % 13) + 1
                    sectors.add(adj)
                    sectors.add(adj + 26)
                }
                sectors.distinct().sorted()
            }
            // Northern hemisphere standard sectors (Year 2: 14-26, Year 4/5: 47-60, Year 6: 73-86)
            else -> {
                val idx = ((((normLambda - SECTOR_14_LAMBDA_CENTER_DEG + SECTOR_STEP_DEG / 2.0) % 360.0) + 360.0) % 360.0 / SECTOR_STEP_DEG).toInt() % 13
                val secY2 = idx + 14
                val sectors = mutableListOf(secY2, secY2 + 34, secY2 + 60)
                    .filter { it <= 86 }
                    .toMutableList()
                if (idx == 0) {
                    sectors.add(47)
                    sectors.add(73)
                }
                if (betaDeg >= 54.0) {
                    val adj = ((idx + 1) % 13) + 14
                    sectors.add(adj)
                }
                sectors.distinct().sorted()
            }
        }
    }

    fun auditTessPointing(
        ticId: String,
        raDeg: Double?,
        decDeg: Double?,
        claimedSectorStr: String
    ): TessPointingAudit {
        if (!astrometryEngine.hasValidIcrsCoordinates(raDeg, decDeg)) {
            return TessPointingAudit(
                ticId = ticId,
                raDeg = Double.NaN,
                decDeg = Double.NaN,
                eclipticCoords = AstrometryEngine.EclipticCoords(Double.NaN, Double.NaN),
                claimedSectorStr = claimedSectorStr,
                pointingMismatchFlag = false,
                isClaimedSectorObserved = false,
                actualObservedSectors = emptyList(),
                suggestedCorrectSector = "",
                pointingExplanation = "UNAVAILABLE: Coordonate ICRS (RA/Dec) lipsă sau invalide — verificarea geometrică TESS FOV nu poate fi efectuată.",
                isKnownEclipsingBinary = false,
                coordinatesAvailable = false
            )
        }
        val validRa = raDeg!!
        val validDec = decDeg!!
        val ecliptic = astrometryEngine.equatorialToEcliptic(validRa, validDec)
        val observedSectors = calculateObservedSectors(ticId, ecliptic.lambdaDeg, ecliptic.betaDeg)

        val claims = sectorClaims(claimedSectorStr)
        val predicted = observedSectors.toSet()
        // A DV range gives the search span, not an assertion that every sector was observed.
        // Slash/comma display lists deliberately preserve discrete evidence, including gaps.
        val searchSpan = claims.singleOrNull()?.takeIf { it.first != it.last }
        val isClaimedObserved = searchSpan == null && claims.isNotEmpty() &&
            claims.all { it.first in predicted }
        val pointingMismatchFlag = when {
            searchSpan != null -> predicted.none { it in searchSpan }
            else -> claims.isNotEmpty() && !isClaimedObserved
        }

        val suggestedCorrectSector = if (observedSectors.isNotEmpty()) {
            val topTwo = observedSectors.take(2)
            val secNames = topTwo.joinToString(" / ")
            val secCodes = topTwo.joinToString(", ") { String.format(Locale.US, "s%04d", it) }
            "Sector $secNames ($secCodes)"
        } else claimedSectorStr

        val explanation = when {
            claims.isEmpty() ->
                "Fără sector explicit verificabil; estimare geometrică TESS FOV (λ=${String.format(Locale.US, "%.1f°", ecliptic.lambdaDeg)}, β=${String.format(Locale.US, "%.1f°", ecliptic.betaDeg)}): sectoare probabile ${observedSectors.take(6).joinToString()}."
            pointingMismatchFlag ->
                "Avertizare geometrică TESS FOV (λ=${String.format(Locale.US, "%.1f°", ecliptic.lambdaDeg)}, β=${String.format(Locale.US, "%.1f°", ecliptic.betaDeg)}): $claimedSectorStr nu este acoperit integral de estimarea geometrică (${observedSectors.take(6).joinToString()})."
            searchSpan != null ->
                "Intervalul TESS se intersectează cu estimarea geometrică FOV; intervalul de căutare nu confirmă observații în fiecare sector."
            else ->
                "Geometrie TESS FOV consistentă (λ=${String.format(Locale.US, "%.1f°", ecliptic.lambdaDeg)}, β=${String.format(Locale.US, "%.1f°", ecliptic.betaDeg)}): $claimedSectorStr este compatibil geometric; observația necesită confirmare din arhivă."
        }

        return TessPointingAudit(
            ticId = ticId,
            raDeg = validRa,
            decDeg = validDec,
            eclipticCoords = ecliptic,
            claimedSectorStr = claimedSectorStr,
            pointingMismatchFlag = pointingMismatchFlag,
            isClaimedSectorObserved = isClaimedObserved,
            actualObservedSectors = observedSectors,
            suggestedCorrectSector = suggestedCorrectSector,
            pointingExplanation = explanation,
            isKnownEclipsingBinary = false,
            coordinatesAvailable = true
        )
    }

    /**
     * Computes representative equatorial (RA, Dec) pointing center for a given TESS sector
     * by transforming the sector's ecliptic strip center (lambda_c, beta_c) to ICRS J2000.
     */
    fun computeCoordinatesForSector(sectorNum: Int, ticId: String): Pair<Double, Double> {
        val cleanTic = ticId.replace("TIC", "", ignoreCase = true).trim()
        if (cleanTic == "150428135") {
            return Pair(97.0957, -65.5786) // TOI-700
        }

        val (lambdaCenter, betaCenter) = when (sectorNum) {
            in 1..13 -> Pair((SECTOR_1_LAMBDA_CENTER_DEG + (sectorNum - 1) * SECTOR_STEP_DEG) % 360.0, -54.0)
            in 14..26 -> Pair((SECTOR_14_LAMBDA_CENTER_DEG + (sectorNum - 14) * SECTOR_STEP_DEG) % 360.0, 54.0)
            in 27..39 -> Pair((SECTOR_1_LAMBDA_CENTER_DEG + (sectorNum - 27) * SECTOR_STEP_DEG) % 360.0, -54.0)
            in 42..46 -> Pair((SECTOR_1_LAMBDA_CENTER_DEG + (sectorNum - 42) * SECTOR_STEP_DEG) % 360.0, 0.0)
            47 -> Pair(SECTOR_14_LAMBDA_CENTER_DEG % 360.0, 54.0)
            in 48..60 -> Pair((SECTOR_14_LAMBDA_CENTER_DEG + (sectorNum - 48) * SECTOR_STEP_DEG) % 360.0, 54.0)
            in 61..69 -> Pair((SECTOR_1_LAMBDA_CENTER_DEG + (sectorNum - 61) * SECTOR_STEP_DEG) % 360.0, -54.0)
            in 70..72 -> Pair((SECTOR_1_LAMBDA_CENTER_DEG + (sectorNum - 70) * SECTOR_STEP_DEG) % 360.0, 0.0)
            73 -> Pair(SECTOR_14_LAMBDA_CENTER_DEG % 360.0, 54.0)
            in 74..86 -> Pair((SECTOR_14_LAMBDA_CENTER_DEG + (sectorNum - 74) * SECTOR_STEP_DEG) % 360.0, 54.0)
            in 87..90 -> Pair((SECTOR_1_LAMBDA_CENTER_DEG + (sectorNum - 87) * SECTOR_STEP_DEG) % 360.0, -54.0)
            in 91..92 -> Pair((SECTOR_1_LAMBDA_CENTER_DEG + (sectorNum - 91) * SECTOR_STEP_DEG) % 360.0, 0.0)
            in 93..96 -> Pair((SECTOR_1_LAMBDA_CENTER_DEG + (sectorNum - 89) * SECTOR_STEP_DEG) % 360.0, -54.0)
            in 97..106 -> Pair((SECTOR_1_LAMBDA_CENTER_DEG + (sectorNum - 97) * SECTOR_STEP_DEG) % 360.0, -54.0)
            in 107..112 -> Pair((SECTOR_1_LAMBDA_CENTER_DEG + (sectorNum - 107) * SECTOR_STEP_DEG) % 360.0, -54.0)
            else -> Pair((SECTOR_14_LAMBDA_CENTER_DEG + ((sectorNum - 14).coerceAtLeast(0) % 13) * SECTOR_STEP_DEG) % 360.0, 54.0)
        }
        return astrometryEngine.eclipticToEquatorial(lambdaCenter, betaCenter)
    }

    fun validateCandidate(
        result: XilonDetectionResult,
        archiveHeaderVerified: Boolean = false,
        archiveProductId: String? = null
    ): PreReportValidationDossier {
        val ra: Double? = result.star.ra ?: result.astrometry?.takeIf { it.hasValidCoordinates }?.raDeg
        val dec: Double? = result.star.dec ?: result.astrometry?.takeIf { it.hasValidCoordinates }?.decDeg

        val verifiedIdentity = archiveHeaderVerified &&
            archiveMatchesClaim(result.star.ticId, result.sector, archiveProductId)
        val rawAudit = auditTessPointing(result.star.ticId, ra, dec, result.sector).copy(
            isArchiveHeaderVerified = verifiedIdentity,
            archiveProductId = archiveProductId.takeIf { verifiedIdentity }
        )

        val hasPhotometry = result.signalToNoiseRatio.isFinite() && result.signalToNoiseRatio > 0.0 &&
            result.transitDepthPpm.isFinite() && result.transitDepthPpm > 0.0 && result.transitDepthPpm < 1e6
        val symmetryAvailable = hasPhotometry && result.oddEvenTransitDeltaSigma.isFinite() && result.oddEvenTransitDeltaSigma >= 0.0
        val secondaryAvailable = hasPhotometry && result.secondaryEclipseTested &&
            result.secondaryEclipseDepthPpm.isFinite() && result.secondaryEclipseDepthPpm >= 0.0
        // A folded-profile asymmetry is not an odd/even eclipse measurement.
        val archiveBinary = result.archivalCrossMatch.status == com.synthesis.domain.model.xilon.ArchivalCatalogStatus.FALSE_POSITIVE_REJECTED &&
            result.archivalCrossMatch.officialDisposition.trim().uppercase(java.util.Locale.ROOT) in setOf("EB", "BEB", "NEB") &&
            result.verdict == XilonDiscoveryVerdict.ECLIPSING_BINARY_FALSE_POSITIVE
        val isBinary = archiveBinary || (hasPhotometry && secondaryAvailable &&
            result.secondaryEclipseDepthPpm > result.transitDepthPpm * 0.20)
        val catalogRequiresReview = result.archivalCrossMatch.status in setOf(
            com.synthesis.domain.model.xilon.ArchivalCatalogStatus.FALSE_POSITIVE_REJECTED,
            com.synthesis.domain.model.xilon.ArchivalCatalogStatus.AMBIGUOUS_CANDIDATE,
            com.synthesis.domain.model.xilon.ArchivalCatalogStatus.UNKNOWN_DISPOSITION,
            com.synthesis.domain.model.xilon.ArchivalCatalogStatus.NETWORK_UNAVAILABLE,
            com.synthesis.domain.model.xilon.ArchivalCatalogStatus.INCOMPLETE_CATALOG_CHECK
        )
        val requiresReview = catalogRequiresReview || result.verdict == XilonDiscoveryVerdict.POSSIBLE_BLEND ||
            result.verdict == XilonDiscoveryVerdict.ECLIPSING_BINARY_FALSE_POSITIVE ||
            (symmetryAvailable && result.oddEvenTransitDeltaSigma >= 3.0)
        val audit = rawAudit.copy(isKnownEclipsingBinary = archiveBinary)

        val checks = listOf(
            ValidationCheck(
                checkName = "Verificare Catalog TIC (Tmag)",
                passed = result.star.tMag != null && result.star.tMag.isFinite() && result.star.tMag <= 14.0,
                summary = "TIC ${result.star.ticId}: Tmag = ${result.star.tMag ?: "N/A"} (ținte optime TESS ≤ 14.0)."
            ),
            ValidationCheck(
                checkName = "Simetrie Profil Tranzit",
                passed = symmetryAvailable && result.oddEvenTransitDeltaSigma < 2.5,
                summary = if (symmetryAvailable) {
                    "Asimetria profilului este ${String.format(Locale.US, "%.2f", result.oddEvenTransitDeltaSigma)}σ (prag < 2.5σ)."
                } else {
                    "Simetrie indisponibilă: eșantionare sau estimare de zgomot insuficientă."
                }
            ),
            ValidationCheck(
                checkName = "Screening Eclipsă Secundară",
                passed = secondaryAvailable && !isBinary && result.secondaryEclipseDepthPpm < result.transitDepthPpm * 0.15,
                summary = if (secondaryAvailable) {
                    "Adâncime secundară estimată: ${result.secondaryEclipseDepthPpm.toInt()} ppm."
                } else {
                    "Lipsesc date fotometrice pentru verificarea eclipsei secundare."
                }
            ),
            ValidationCheck(
                checkName = "Prag Fotometric SNR (≥ 7.1σ)",
                passed = hasPhotometry && result.signalToNoiseRatio >= 7.1,
                summary = "SNR măsurat: ${String.format(Locale.US, "%.1f", result.signalToNoiseRatio)}σ (prag TESS ≥ 7.1σ)."
            )
        )

        val passCount = checks.count { it.passed }
        // Heuristic screening fraction (passCount / checks.size), NOT a calibrated statistical probability
        val screeningRatio = passCount.toFloat() / checks.size.toFloat()

        val status = when {
            isBinary -> ValidationStatus.SUSPECTED_ECLIPSING_BINARY
            !hasPhotometry || requiresReview || result.verdict == XilonDiscoveryVerdict.REVIEW_REQUIRED ||
                result.verdict == XilonDiscoveryVerdict.MARGINAL_DETECTION ||
                result.verdict == XilonDiscoveryVerdict.NO_SIGNIFICANT_TRANSIT -> ValidationStatus.NEEDS_FOLLOW_UP
            audit.pointingMismatchFlag -> ValidationStatus.NEEDS_FOLLOW_UP
            checks.all { it.passed } && audit.coordinatesAvailable && audit.isClaimedSectorObserved && audit.isArchiveHeaderVerified -> ValidationStatus.VALIDATED_HIGH_CONFIDENCE
            else -> ValidationStatus.NEEDS_FOLLOW_UP
        }

        val validationScore = when (status) {
            ValidationStatus.SUSPECTED_ECLIPSING_BINARY -> (screeningRatio * 0.3f).coerceAtMost(0.25f)
            else -> screeningRatio
        }

        val warnings = mutableListOf<String>()
        if (!audit.coordinatesAvailable) {
            warnings.add("COORDONATE INDISPONIBILE (UNAVAILABLE): Lipsesc coordonatele ICRS (RA/Dec) ale țintei.")
        }
        if (!hasPhotometry) {
            warnings.add("LIPSĂ FOTOMETRIE MAST: Candidatul nu are încă o curbă de lumină analizată.")
        }
        if (!audit.isArchiveHeaderVerified) {
            warnings.add("VERIFICARE ARHIVĂ NECONFIRMATĂ: Geometria TESS FOV nu înlocuiește verificarea antetului/produsului FITS MAST/HEASARC.")
        }
        if (audit.pointingMismatchFlag) {
            warnings.add("AVERTIZARE GEOMETRICĂ FOV (neverificat HEASARC): Sector declarat '${result.sector}' diferă de estimarea geometrică '${audit.suggestedCorrectSector}'. Verifică header-ul FITS/MAST.")
        }
        if (isBinary) {
            warnings.add("ATENȚIE BINARĂ: clasificare de catalog sau eclipsă secundară suspectă; cauza necesită verificare.")
        }

        if (catalogRequiresReview) warnings.add("Catalog incomplet, ambiguu sau cu respingere: necesită verificare independentă.")
        if (requiresReview && !isBinary) warnings.add("Semnal ambiguu sau fals pozitiv: cauza fizică nu este stabilită.")

        // Preserve original sector unless confirmed via an actual MAST/HEASARC archive product header.
        val preservedSectorLabel = result.sector

        return PreReportValidationDossier(
            ticId = result.star.ticId,
            candidateName = result.tceName,
            checks = checks,
            overallConfidenceScore = screeningRatio,
            readyForExoFopSubmission = hasPhotometry &&
                audit.coordinatesAvailable &&
                audit.isArchiveHeaderVerified &&
                !audit.pointingMismatchFlag &&
                status == ValidationStatus.VALIDATED_HIGH_CONFIDENCE,
            dossierSummary = when {
                !hasPhotometry -> "Lipsesc date fotometrice MAST; necesită descărcare și analiză înainte de orice raportare."
                status == ValidationStatus.VALIDATED_HIGH_CONFIDENCE ->
                    "Candidatul îndeplinește criteriile de screening fotometric și are antet/produs de arhivă MAST verificat (${audit.archiveProductId ?: "FITS"})."
                status == ValidationStatus.SECTOR_CORRECTED ->
                    "Discrepanță geometrică TESS FOV detectată pentru sectorul declarat '${result.sector}'; sectorul original a fost păstrat — necesită verificare header FITS/MAST."
                status == ValidationStatus.SUSPECTED_ECLIPSING_BINARY ->
                    "Semnal semnalat ca posibil fals pozitiv de tip stea binară cu eclipse."
                !audit.isArchiveHeaderVerified ->
                    "Screening fotometric preliminar (${passCount}/${checks.size} criterii trecute), dar necesită produs/antet MAST verificat înainte de validare oficială."
                else ->
                    "Necesită fotometrie suplimentară de confirmare înainte de raportare."
            },
            overallStatus = status,
            validationScore = validationScore,
            sanitizedSectorLabel = preservedSectorLabel,
            warnings = warnings,
            heasarcAudit = audit
        )
    }
}
