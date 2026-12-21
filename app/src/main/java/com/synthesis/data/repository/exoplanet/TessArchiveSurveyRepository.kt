package com.synthesis.data.repository.exoplanet

import com.synthesis.data.remote.api.ExoplanetArchiveApi
import com.synthesis.domain.model.exoplanet.TessSurveyCriteria
import com.synthesis.domain.model.exoplanet.TessSurveyDiscovery
import com.synthesis.domain.model.exoplanet.expectedTransitHours
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

enum class SurveyScanStatus {
    VERIFIED_RESULTS,
    NO_MATCHES,
    NETWORK_ERROR,
    INVALID_CRITERIA
}

data class TessSurveyScanResult(
    val evaluatedCount: Int,
    val discoveries: List<TessSurveyDiscovery>,
    val status: SurveyScanStatus = if (discoveries.isNotEmpty()) SurveyScanStatus.VERIFIED_RESULTS else SurveyScanStatus.NO_MATCHES,
    val errorMessage: String? = null,
    /** SYN-230: Explicit scope/limitation note when criteria cannot be satisfied by NASA TOI table alone. */
    val criteriaLimitationNote: String? = null,
    val newlyDiscoveredCount: Int = discoveries.size,
    val nextToiCursor: String? = null,
    val reachedEnd: Boolean = false,
)

@Singleton
class TessArchiveSurveyRepository @Inject constructor(
    private val exoplanetArchiveApi: ExoplanetArchiveApi
) {
    // SYN-234: Track previously seen (ticId, starName) keys so repeated polls do not double-count identical top-N rows
    private val seenCandidateKeys = LinkedHashSet<String>()

    internal suspend fun qualifiedArchiveCount(criteria: TessSurveyCriteria): Long {
        val scope = toiSurveyPageQuery(criteria, null).substringAfter("\nfrom toi\n", "")
            .substringBeforeLast("\norder by")
        check(scope.isNotBlank()) { "Cannot build the TOI count query from the page scope" }
        val count = exoplanetArchiveApi.queryToiSurveyCount(
            "select count(*) as rows_count, count(distinct toi) as distinct_keys from toi\n$scope"
        ).single()
        val rows = checkNotNull(count.rowsCount)
        check(rows >= 0 && rows == count.distinctKeys) { "NASA TOI count or key uniqueness failed" }
        return rows
    }

    /**
     * Queries live NASA TOI table and computes a conditional 1-sector photon-limited SNR
     * scenario (Sullivan et al. 2015 noise model) with strict depth validation, explicit radius
     * provenance, dwarf-star filtering, and candidate deduplication (SYN-230..234).
     */
    suspend fun executeArchiveSurveyScan(criteria: TessSurveyCriteria, afterToi: String? = null): TessSurveyScanResult = withContext(Dispatchers.IO) {
        if (!criteria.isValid()) return@withContext TessSurveyScanResult(0, emptyList(), SurveyScanStatus.INVALID_CRITERIA, "Invalid survey criteria")
        try {
            // SYN-230: NASA `toi` table exclusively stores catalogued TOIs; when `unvettedNonToiPreferred` is requested,
            // filter to unconfirmed PC/APC dispositions AND report explicitly that non-TOI stars are outside this table.
            val limitationNote = if (criteria.unvettedNonToiPreferred) {
                "Notă scop: interogarea NASA `toi` returnează exclusiv candidați TOI neconfirmați (PC/APC), nu ținte non-TOI necatalogate."
            } else null

            val tois = exoplanetArchiveApi.queryToiTable(toiSurveyPageQuery(criteria, afterToi))
            check(tois.size <= criteria.scanBatchSize) { "NASA TOI exceeded requested page size" }
            val nextCursor = nextToiSurveyCursor(afterToi, tois.map { it.archiveToiKey })
            check(tois.groupBy { it.archiveToiKey }.values.all { entries -> entries.all { it.tid == entries.first().tid } }) {
                "NASA TOI page has conflicting identities"
            }
            val discoveries = mutableListOf<TessSurveyDiscovery>()
            var newlySeen = 0

            for (t in tois.distinctBy { it.archiveToiKey }) {
                val rawDisp = t.tfopwgDisp?.trim()?.uppercase()?.takeIf { it.isNotBlank() } ?: "UNKNOWN"
                if (rawDisp in setOf("FP", "FA", "EB", "PPC")) continue

                val tid = t.tid?.toString()?.takeIf { (it.toLongOrNull() ?: 0L) > 0L } ?: continue
                val depthPpm = t.plTranDep?.takeIf { it.isFinite() && it > 0.0 && it < 1_000_000.0 } ?: continue
                val periodDays = t.plOrbPer?.takeIf { it.isFinite() && it > 0.0 } ?: continue
                val durationHours = t.plTranDurH?.takeIf { it.isFinite() && it > 0.0 } ?: continue
                val tmag = t.stTmag?.takeIf { it.isFinite() } ?: continue
                val rStar = t.stRad?.takeIf { it.isFinite() && it > 0.0 } ?: continue
                if (criteria.dwarfStarsOnly && rStar > 1.3) continue
                if (tmag > criteria.maxTmag || depthPpm < criteria.minDepthPpm) continue
                if (criteria.unvettedNonToiPreferred && rawDisp !in setOf("PC", "APC")) continue

                // SYN-233: Preserve explicit radius provenance (catalog pl_rade vs derived sqrt(depth)*R*)
                val radiusFromCatalog = t.plRadE?.takeIf { it.isFinite() && it > 0.0 }
                val rEarth = radiusFromCatalog ?: (rStar * sqrt(depthPpm / 1_000_000.0) * 109.076)
                val radiusProvenanceLabel = if (radiusFromCatalog != null) "catalog pl_rade" else "derivat din R★ și adâncime (fără diluție)"

                // SYN-231: Conditional Sullivan (2015) 1-sector (27.4 d) photon-limited SNR scenario
                // (not actual multi-sector light-curve coverage SNR)
                val photonNoise1hPpm = 200.0 * 10.0.pow(0.2 * (tmag - 10.0))
                val skyNoise1hPpm = 10.0 * 10.0.pow(0.4 * (tmag - 10.0))
                val sigma1hPpm = sqrt(60.0 * 60.0 + photonNoise1hPpm * photonNoise1hPpm + skyNoise1hPpm * skyNoise1hPpm)

                val totalTransitHours = expectedTransitHours(periodDays, durationHours) ?: continue
                if (!sigma1hPpm.isFinite() || sigma1hPpm <= 0.0 || !rEarth.isFinite() || rEarth <= 0.0) continue
                val estimatedSnr = (depthPpm / sigma1hPpm) * sqrt(totalTransitHours)

                if (!estimatedSnr.isFinite() || estimatedSnr < criteria.minSnr) continue

                // SYN-232: Strictly valid fractional depth (already validated < 1e6 ppm, no silent clamping)
                val depthFraction = depthPpm / 1_000_000.0
                val depthMagDelta = -2.5 * log10(1.0 - depthFraction)
                val displayName = t.toi?.let { "TOI-$it" } ?: "TIC-$tid"

                val dedupKey = "${tid}_${displayName}"
                if (seenCandidateKeys.add(dedupKey)) {
                    newlySeen++
                }

                discoveries.add(
                    TessSurveyDiscovery(
                        ticId = tid,
                        starName = displayName,
                        depthPpm = depthPpm,
                        depthMagnitudeDelta = depthMagDelta,
                        orbitalPeriodDays = periodDays,
                        derivedRadiusEarth = rEarth,
                        snr = estimatedSnr,
                        hostStarTmag = tmag,
                        hostStarRadiusSun = rStar,
                        transitDurationHours = durationHours,
                        verdictLabel = "NASA_TOI_$rawDisp",
                        scientificRationale = "Selecție catalog NASA TOI ($rawDisp): depth=${depthPpm.toInt()} ppm, " +
                            "Rp=${String.format(Locale.US, "%.2f", rEarth)} R⊕ ($radiusProvenanceLabel), " +
                            "Tmag=${String.format(Locale.US, "%.2f", tmag)}, scenariu teoretic 1-sector, fază aleatoare, expunere medie, model de zgomot aproximativ SNR≈${String.format(Locale.US, "%.1f", estimatedSnr)} (nu SNR măsurat pe curba de lumină).",
                        timestampMs = System.currentTimeMillis()
                    )
                )
            }
            TessSurveyScanResult(
                evaluatedCount = tois.size,
                discoveries = discoveries,
                status = if (discoveries.isNotEmpty()) SurveyScanStatus.VERIFIED_RESULTS else SurveyScanStatus.NO_MATCHES,
                errorMessage = null,
                criteriaLimitationNote = limitationNote,
                newlyDiscoveredCount = newlySeen,
                nextToiCursor = nextCursor,
                reachedEnd = tois.isEmpty(),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            TessSurveyScanResult(
                evaluatedCount = 0,
                discoveries = emptyList(),
                status = SurveyScanStatus.NETWORK_ERROR,
                errorMessage = e.message ?: e.javaClass.simpleName
            )
        }
    }
}
