package com.synthesis.engine.xilon

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.synthesis.data.remote.api.MastPortalApi
import com.synthesis.domain.model.xilon.MastPhotometryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class RawFitsCadence(
    val btjd: Double,
    val rawFlux: Double,
    val detrendedFlux: Double,
    val fluxError: Double? = null,
    // Preserve the actual admitted native FITS error for a later A-frozen trend.
    // Grouped and arbitrary synthetic data do not establish original cadence errors.
    val rawFluxError: Double? = null
)

data class BlsPeriodogramPoint(
    val periodDays: Double,
    val signalResidue: Double
)

data class ResidualBlsPeak(
    val pass: Int, val samples: Int, val periodDays: Double, val epochBtjd: Double,
    val durationHours: Double, val sde: Double, val epochs: Int
)

internal const val HUNTER_BLS_PHASE_BINS = 256

/**
 * A separate discovery-only search family with twice the phase resolution.
 * The maximum physical duty cycle is unchanged (25/256 = 50/512).
 * Its SDE is not comparable to the standard grid or a calibrated FAP.
 */
internal enum class HunterBlsResolution(val phaseBins: Int, val maxWidthBins: Int) {
    STANDARD(HUNTER_BLS_PHASE_BINS, 25),
    HALF_CELL_REVIEW(2 * HUNTER_BLS_PHASE_BINS, 50)
}

data class RealFitsBlsResult(
    val ticId: String,
    val dataUri: String,
    val provenance: String,
    val sectorLabel: String,
    val fluxColumnUsed: String,
    val totalRawRows: Int,
    val validCadences: Int,
    val baselineDays: Double,
    val bestPeriodDays: Double,
    val bestEpochBtjd: Double,
    val transitDepthPpm: Double,
    val transitDurationHours: Double,
    val blsSde: Double,
    val oddDepthPpm: Double?,
    val evenDepthPpm: Double?,
    val oddEvenSigmaDiff: Double?,
    val secondaryDepthPpm: Double?,
    val secondarySnr: Double?,
    val phaseFoldedPoints: List<MastPhotometryPoint>,
    val periodogramTop: List<BlsPeriodogramPoint>,
    val cadences: List<RawFitsCadence>,
    val fileSizeKb: Int,
    val qualityFlagStatus: String = "UNKNOWN",
    val detectionStatus: String = "UNVERIFIED",
    val distinctTransitEpochsCount: Int = 0,
    val weightingMode: String = "UNWEIGHTED_NO_FLUX_ERR",
    val timeScaleHeader: String = "BTJD",
    val headerTicIdVerified: Boolean = false,
    val sectorCheck: SectorCheck = SectorCheck(),
    val pixelAudit: PixelAudit = PixelAudit(),
    val shape: TransitShape? = null,
    val headerSector: Int? = null,
    val rejectedProducts: List<String> = emptyList(),
    val nativeCadenceSeconds: Double? = null,
    val residualPeaks: List<ResidualBlsPeak> = emptyList(),
    val acceptedBeforeBinning: Int? = null,
    val secondaryErrorPpm: Double? = null,
    val residualSearchRequested: Boolean = false,
    val fitsSha256: String? = null,
    val preserveNativeSampling: Boolean = false,
    val mastPrimaryRosterComplete: Boolean? = null,
    val sourceFluxUnit: String? = null,
    val sourceFluxUncertaintyStatus: String? = null
) {
    // Descriptive frequency separations over the original observing span.
    // No false-alarm interpretation or veto. Compare against every earlier pass.
    fun aliasReview(peak: ResidualBlsPeak): String {
        if (!hasUsableTransit || !baselineDays.isFinite() || baselineDays <= 0 ||
            !peak.periodDays.isFinite() || peak.periodDays <= 0) return "N/A"
        val earlier = listOf(Triple(1,bestPeriodDays,bestEpochBtjd)) +
            residualPeaks.filter { it.pass < peak.pass }.map { Triple(it.pass,it.periodDays,it.epochBtjd) }
        return earlier.filter { it.second.isFinite() && it.second > 0 }.joinToString(" | ") { (pass, p, epoch) ->
            val ratio = peak.periodDays / p
            val order = kotlin.math.round(max(ratio, 1.0 / ratio)).coerceAtLeast(1.0)
            val delta = abs(1.0 / min(p,peak.periodDays) - order / max(p,peak.periodDays)) * baselineDays
            val phase = Math.IEEEremainder(peak.epochBtjd - epoch,p) / p
            val label = if (p == peak.periodDays) "same period" else "review"
            java.lang.String.format(java.util.Locale.US,
                "#%d %s P/Pprev=%.6f n=%.0f drift=%.3f cycles phase=%+.4f",
                pass,label,ratio,order,delta,phase)
        }
    }

    /** Median spacing of actual analyzed points after grouping. Not FITS exposure duration. */
    val analyzedMedianSpacingSeconds: Double? get() = tessAnalyzedMedianSpacingSeconds(cadences)

    // Shared by vetting, pixel analysis, presentation and both export formats.
    // Empirical review marker only. It never suppresses a measured period.
    val belowReferenceSde: Boolean get() = hasUsableTransit && blsSde < 4.0560455766475
    val hasUsableTransit: Boolean get() =
        detectionStatus == "SIGNIFICANT_TRANSIT" && headerTicIdVerified &&
        qualityFlagStatus == "FILTERED_QUALITY_ZERO" && distinctTransitEpochsCount >= 2 &&
        bestPeriodDays.isFinite() && bestPeriodDays > 0.0 && bestEpochBtjd.isFinite() &&
        transitDepthPpm > 0.0 && transitDepthPpm < 1e6 &&
        transitDurationHours.isFinite() && transitDurationHours > 0.0 &&
        transitDurationHours / 24.0 < bestPeriodDays &&
        blsSde.isFinite() && blsSde >= 3.0
}

/**
 * Downloads genuine public TESS light-curve FITS files (SPOC / TESS-SPOC / QLP) from STScI MAST,
 * parses the binary FITS BINTABLE (TIME, PDCSAP_FLUX/KSPSAP_FLUX/SAP_FLUX, FLUX_ERR, QUALITY == 0),
 * verifies TICID and time-system headers, performs gap-aware sliding-window median detrending,
 * and runs a Kovács et al. (2002) Box Least Squares (BLS) period search plus Odd/Even & Secondary checks.
 */
@Singleton
class TessFitsLightCurveEngine @Inject constructor(
    private val mastPortalApi: MastPortalApi,
    private val okHttpClient: OkHttpClient
) {
    private data class FitsColumnDef(
        val name: String,
        val typeCode: Char,
        val repeatCount: Int,
        val byteOffset: Int,
        val byteWidth: Int
    )

    private data class MastProductRef(
        val dataUri: String,
        val provenance: String,
        val sectorLabel: String,
        val usedPositionalFallback: Boolean = false,
        val indexedSector: Int? = null
    )

    private class RejectedCurve(reason: String) : Exception(reason)
    internal class FitsMemoryBudgetExceeded : IOException("FITS processing heap budget reached")

    // Decoding and detrending still need rows in heap. Budget for boxed working
    // values, cadence-ID set, row objects and copies, not just primitive arrays.
    private fun requireFitsHeap(workingBytes: Long) {
        val runtime = Runtime.getRuntime()
        val free = runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory())
        if (workingBytes > (free - 8L * 1024 * 1024).coerceAtLeast(0L) / 2)
            throw FitsMemoryBudgetExceeded()
    }

    /** Apply the same existing heap reserve to reference-array growth in
     * independent replay; not a new photometric or search-size limit. */
    internal fun requireSuppliedReplayHeap(workingBytes:Long)=requireFitsHeap(workingBytes)

    private class RosterCoverage(var complete: Boolean = true)
    private data class VerifiedCurve(val product: MastProductRef, val table: ParsedFitsTable,
                                     val rows: List<RawFitsCadence>, val bytes: Int, val sha256: String)

    private suspend fun loadVerifiedCurve(
        product: MastProductRef, tic: String, preserveNativeSampling: Boolean = false,
        downloadUrl: String? = null, client: OkHttpClient = okHttpClient
    ): VerifiedCurve {
        val url = downloadUrl ?: ("https://mast.stsci.edu/api/v0.1/Download/file?uri=" +
            URLEncoder.encode(product.dataUri, "UTF-8"))
        return downloadFitsFile(url, client).use { owned ->
            val parseContext = kotlinx.coroutines.currentCoroutineContext()
            parseContext.ensureActive()
            val table = parseTessFitsLightCurve(owned.file) { parseContext.ensureActive() }
                ?: throw RejectedCurve("INVALID_FITS")
            val expected = product.indexedSector ?: product.sectorLabel.removePrefix("Sector ").toIntOrNull()
            if (expected != null && table.sector != expected) throw RejectedCurve("SECTOR_MISMATCH")
            if (table.headerTicId?.let { vettingTic(it) }?.trimStart('0') != tic)
                throw RejectedCurve("TIC_MISMATCH")
            if (table.qualityFlagStatus != "FILTERED_QUALITY_ZERO") throw RejectedCurve("UNVERIFIED_QUALITY")
            if (table.times.size < 40) throw RejectedCurve("INSUFFICIENT_CADENCES")
            val ctx = kotlinx.coroutines.currentCoroutineContext()
            val rows = detrendLightCurve(table.times, table.fluxes, table.fluxErrors,
                preserveNativeSampling = preserveNativeSampling, checkActive = { ctx.ensureActive() })
            if (rows.size < 20 || !rows.first().btjd.isFinite() || !rows.last().btjd.isFinite() ||
                rows.last().btjd <= rows.first().btjd) throw RejectedCurve("INSUFFICIENT_BASELINE")
            VerifiedCurve(product, table, rows, owned.length.toInt(), owned.sha256)
        }
    }

    /** The published WASP-12 reference uses sector 20 two-minute SPOC observations. */
    internal suspend fun loadWasp12ArchivePhotometry(): TessArchivePhotometry = withContext(Dispatchers.IO) {
        // Pinned STScI sector-20 product. Both official delivery routes served
        // identical bytes during the transport regression. Keep the MAST product
        // identifier distinct from the actual transport URL.
        val product = MastProductRef(
            dataUri = WASP12_DATA_URI,
            provenance = "SPOC • official STScI sector 20 product list",
            sectorLabel = "Sector $WASP12_SECTOR",
            indexedSector = WASP12_SECTOR
        )
        val routes = wasp12OfficialArchiveUrls()
        val client = okHttpClient.newBuilder().callTimeout(25, java.util.concurrent.TimeUnit.SECONDS).build()
        val failures = mutableListOf<String>()
        for (url in routes) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val curve = try { loadVerifiedCurve(product, WASP12_TIC, downloadUrl = url, client = client) }
                catch (e: CancellationException) { throw e }
                catch (e: IOException) {
                    // A second official origin is for transient transport errors
                    // only. Never retry a failed trust or local storage check.
                    if (e is FitsMemoryBudgetExceeded ||
                        !wasp12MayRetryTransport(e, (e as? MastFitsHttp)?.status)) throw e
                    failures += "${java.net.URI(url).host}: ${e.javaClass.simpleName}" +
                        if (e is MastFitsHttp) " ${e.status}" else ""
                    continue
                }
            val table = curve.table
            if (table.sector != WASP12_SECTOR || !matchesTessCadence(table.nativeCadenceSeconds, 120) ||
                table.fluxColumnName != "PDCSAP_FLUX") throw RejectedCurve("WASP12_PRODUCT_METADATA_MISMATCH")
            val points = normalizeTessArchivePhotometry(table.times, table.fluxes, table.fluxErrors)
            if (points.size < 40) throw RejectedCurve("INSUFFICIENT_WASP12_CADENCES")
            return@withContext TessArchivePhotometry(WASP12_TIC, WASP12_SECTOR, product.dataUri,
                table.fluxColumnName, requireNotNull(table.nativeCadenceSeconds), points, url, curve.sha256)
        }
        error("MAST: no verified SPOC PDCSAP 120-second light curve for WASP-12 (TIC $WASP12_TIC, sector $WASP12_SECTOR): ${failures.joinToString("; ")}")
    }

    // Conservative isolated-dip screening, not a confirmed transit or calibrated FAP.
    suspend fun findSectorDipEpochs(ticId: String): List<Triple<Int, Double, String>> = withContext(Dispatchers.IO) {
        val tic = vettingTic(ticId)?.trimStart('0') ?: error("Invalid TIC")
        val products = discoverTessLightCurveProducts(tic, null, null, coverage = RosterCoverage())
        val found = mutableListOf<Triple<Int, Double, String>>()
        for (product in products) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val curve = try { loadVerifiedCurve(product, tic) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { continue }
            val sector = curve.table.sector ?: continue
            val epoch = isolatedDipEpoch(curve.rows) ?: continue
            if (found.none { it.first == sector }) found.add(Triple(sector, epoch, product.dataUri))
        }
        found.sortedBy { it.second }
    }

    suspend fun downloadAndRunBls(
        ticId: String,
        raDeg: Double? = null,
        decDeg: Double? = null,
        minPeriodDays: Double = 0.5,
        maxPeriodDays: Double = 30.0,
        requestedSector: Int? = null,
        requestedCadenceSeconds: Int? = null,
        searchResiduals: Boolean = false,
        allowedSectors: IntRange? = null,
        preserveNativeSampling: Boolean = false
    ): Result<RealFitsBlsResult> = withContext(Dispatchers.IO) {
        try {
            val cleanTic = vettingTic(ticId)?.trimStart('0')
                ?: return@withContext Result.failure(IllegalArgumentException("TIC ID invalid: '$ticId'"))

            require(requestedSector == null || requestedSector > 0)
            require(requestedCadenceSeconds == null || requestedCadenceSeconds > 0)
            val coverage = RosterCoverage().takeIf { preserveNativeSampling }
            val products = discoverTessLightCurveProducts(cleanTic, raDeg, decDeg,
                requiredSector = requestedSector, cadence = requestedCadenceSeconds, allowed = allowedSectors, coverage = coverage)
            if (products.isEmpty()) return@withContext Result.failure(
                IllegalStateException("Produs TESS indisponibil pentru TIC $cleanTic. Indexul local are acoperire limitată. Verifică și conexiunea MAST.")
            )
            val rejected = mutableListOf<String>()
            var accepted: VerifiedCurve? = null
            for (candidate in products) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                try {
                    val verified = loadVerifiedCurve(candidate, cleanTic, preserveNativeSampling)
                    if ((requestedSector != null && verified.table.sector != requestedSector) ||
                        (allowedSectors != null && (verified.table.sector ?: 0) !in allowedSectors))
                        throw RejectedCurve("SECTOR_MISMATCH")
                    if (requestedCadenceSeconds != null && !matchesTessCadence(
                            verified.table.nativeCadenceSeconds, requestedCadenceSeconds))
                        throw RejectedCurve("TIMEDEL_MISSING_OR_MISMATCH")
                    accepted = verified
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (_: FitsMemoryBudgetExceeded) {
                    rejected.add("${candidate.sectorLabel}: FITS_MEMORY_BUDGET")
                } catch (e: java.io.IOException) {
                    rejected.add("${candidate.sectorLabel}: DOWNLOAD_FAILED")
                } catch (e: RejectedCurve) {
                    rejected.add("${candidate.sectorLabel}: ${e.message}")
                }
            }
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val curve = accepted ?: return@withContext Result.failure(
                IllegalStateException("Nicio curbă FITS validată pentru TIC $cleanTic. " + rejected.joinToString(" | "))
            )
            val product = curve.product
            val parsed = curve.table
            val cadences = curve.rows
            val baselineDays = (cadences.last().btjd - cadences.first().btjd).coerceAtLeast(0.1)
            val effectiveMaxP = min(maxPeriodDays, baselineDays * 0.9)

            // 5. Run Box Least Squares (BLS) periodogram on detrended cadences
            val searchContext = kotlinx.coroutines.currentCoroutineContext()
            val bls = runBoxLeastSquares(
                cadences = cadences,
                minPeriodDays = minPeriodDays.coerceAtLeast(0.35),
                maxPeriodDays = effectiveMaxP,
                checkActive = { searchContext.ensureActive() }
            )

            // Secondary peaks are exploratory only. Never mix their vetting or
            // period with the original peak and never impute masked observations.
            val residuals = if (searchResiduals)
                searchMaskedPeaks(cadences, bls, minPeriodDays, maxPeriodDays) { searchContext.ensureActive() }
            else emptyList()

            // 6. Compute real Odd vs. Even transit depth and Secondary Eclipse (phase ~0.5) on raw timestamps
            val vettingStats = if (bls.isSignificant) {
                computeOddEvenAndSecondary(
                    cadences = cadences,
                    periodDays = bls.bestPeriodDays,
                    epochBtjd = bls.bestEpochBtjd,
                    durationHours = bls.transitDurationHours
                )
            } else {
                OddEvenSecondaryStats(null, null, null, null, null)
            }

            // 7. Build binned phase-folded curve [-0.5 .. +0.5] centered on transit (phase = 0)
            val folded = if (bls.isSignificant && bls.bestPeriodDays > 0.0) {
                buildPhaseFoldedCurve(
                    cadences = cadences,
                    periodDays = bls.bestPeriodDays,
                    epochBtjd = bls.bestEpochBtjd,
                    durationHours = bls.transitDurationHours,
                    depthFrac = bls.transitDepthPpm / 1_000_000.0
                )
            } else {
                emptyList()
            }

            Result.success(
                RealFitsBlsResult(
                    ticId = cleanTic,
                    dataUri = product.dataUri,
                    provenance = product.provenance,
                    sectorLabel = parsed.sector?.let { "Sector $it" } ?: product.sectorLabel,
                    fluxColumnUsed = parsed.fluxColumnName,
                    totalRawRows = parsed.totalRows,
                    validCadences = cadences.size,
                acceptedBeforeBinning = parsed.times.size,
                    baselineDays = baselineDays,
                    bestPeriodDays = if (bls.isSignificant) bls.bestPeriodDays else 0.0,
                    bestEpochBtjd = if (bls.isSignificant) bls.bestEpochBtjd else 0.0,
                    transitDepthPpm = if (bls.isSignificant) bls.transitDepthPpm else 0.0,
                    transitDurationHours = if (bls.isSignificant) bls.transitDurationHours else 0.0,
                    blsSde = if (bls.isSignificant) bls.sde else 0.0,
                    oddDepthPpm = vettingStats.oddDepthPpm,
                    evenDepthPpm = vettingStats.evenDepthPpm,
                    oddEvenSigmaDiff = vettingStats.oddEvenSigmaDiff,
                    secondaryDepthPpm = vettingStats.secondaryDepthPpm,
                    secondarySnr = vettingStats.secondarySnr,
                    secondaryErrorPpm = vettingStats.secondaryErrorPpm,
                    phaseFoldedPoints = folded,
                    periodogramTop = bls.periodogram,
                    cadences = cadences,
                    fileSizeKb = (curve.bytes / 1024).coerceAtLeast(1),
                    qualityFlagStatus = parsed.qualityFlagStatus,
                    detectionStatus = bls.detectionStatus,
                    distinctTransitEpochsCount = bls.distinctTransitEpochsCount,
                    weightingMode = bls.weightingMode,
                    timeScaleHeader = parsed.timeScaleHeader,
                    headerTicIdVerified = true,
                    rejectedProducts = rejected.toList(),
                    headerSector = parsed.sector,
                    nativeCadenceSeconds = parsed.nativeCadenceSeconds,
                    residualPeaks = residuals,
                    residualSearchRequested = searchResiduals,
                    fitsSha256 = curve.sha256,
                    preserveNativeSampling = preserveNativeSampling,
                    mastPrimaryRosterComplete = coverage?.complete,
                    sourceFluxUnit = parsed.fluxUnit?.name,
                    sourceFluxUncertaintyStatus = parsed.fluxUncertaintyStatus,
                    shape = if (bls.isSignificant) compareTransitShape(cadences, bls.bestPeriodDays,
                        bls.bestEpochBtjd, bls.transitDurationHours, bls.transitDepthPpm / 1e6) else null,
                    sectorCheck = if (bls.isSignificant) checkOtherSector(cleanTic, raDeg, decDeg, parsed, cadences, bls,
                        preserveNativeSampling) else SectorCheck()
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun auditPixels(first: RealFitsBlsResult): PixelAudit {
        val sector = first.headerSector ?: return PixelAudit("UNSUPPORTED")
        if (!first.hasUsableTransit) return PixelAudit("UNSUPPORTED")
        return auditPixelEvent(first.ticId, sector, first.dataUri, first.bestEpochBtjd,
            first.bestPeriodDays, first.transitDurationHours)
    }

    /** Diagnose the given fixed ephemeris on the TPF paired with an exact SPOC LC. */
    internal suspend fun auditPixelEvent(
        tic: String, sector: Int, lcUri: String, epoch: Double, period: Double, duration: Double,
        timeoutSeconds: Long = 600L, checkActive: () -> Unit = {}
    ): PixelAudit {
        val uri = tessPairedTargetPixelUri(tic, sector, lcUri) ?: return PixelAudit("UNSUPPORTED")
        if (!epoch.isFinite() || !period.isFinite() || period <= 0.0 ||
            !duration.isFinite() || duration <= 0.0 || duration >= period * 24)
            return PixelAudit("INVALID_EPHEMERIS", uri)
        val url = "https://mast.stsci.edu/api/v0.1/Download/file?uri=" + URLEncoder.encode(uri, "UTF-8")
        val ctx = kotlinx.coroutines.currentCoroutineContext()
        val pixelClient = okHttpClient.newBuilder().readTimeout(45, java.util.concurrent.TimeUnit.SECONDS)
            .callTimeout(timeoutSeconds, java.util.concurrent.TimeUnit.SECONDS).build()
        return try {
            downloadFitsFile(url, pixelClient, addressLimit = Long.MAX_VALUE, checkActive = checkActive).use { owned ->
                withContext(Dispatchers.IO) {
                    java.io.DataInputStream(owned.file.inputStream().buffered()).use { input ->
                        val review = TessPixelAudit.read(input,tic,sector,epoch,period,duration) {
                            ctx.ensureActive()
                            checkActive()
                        }
                        // A positive row count means all required HDUs and exact EOF were verified.
                        review.copy(uri = uri, sourceSha256 = owned.sha256.takeIf { review.totalRows > 0 })
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: MastFitsHttp) {
            PixelAudit("UNAVAILABLE", uri, diagnostic = "HTTP ${e.status}")
        } catch (e: IOException) {
            PixelAudit("DOWNLOAD_FAILED", uri, diagnostic = e.javaClass.simpleName)
        } catch (e: Exception) {
            PixelAudit("INVALID_OR_UNSUPPORTED", uri, diagnostic = e.javaClass.simpleName)
        }
    }

    private suspend fun checkOtherSector(tic: String, ra: Double?, dec: Double?, first: ParsedFitsTable,
                                         rows: List<RawFitsCadence>, bls: BlsOutput, native: Boolean): SectorCheck {
        val sector = first.sector ?: return SectorCheck("UNVERIFIED_HEADER")
        if (first.qualityFlagStatus != "FILTERED_QUALITY_ZERO") return SectorCheck("UNVERIFIED_HEADER")
        val coverage = RosterCoverage().takeIf { native }
        val products = try {
            discoverTessLightCurveProducts(tic, ra, dec, sector, coverage = coverage)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return SectorCheck("UNAVAILABLE")
        }
        val intervals = mutableListOf(rows.first().btjd to rows.last().btjd)
        val results = mutableListOf<SectorCheck>()
        // Choose one usable independent series per sector in catalog priority
        // order. Negative/insufficient evidence is not a reason to cherry-pick
        // a different product from the same observation.
        val measured = setOf("REPEATED", "ONE_EVENT", "NO_COVERAGE", "NOT_RECOVERED",
            "CONTROL_ALERT", "CONTROL_UNCOVERED", "PARTIAL", "INVALID_PREDICTION")
        for ((id, alternatives) in products.groupBy { it.indexedSector ?: singleTessSector(it.sectorLabel) }) {
            if (id == null) {
                coverage?.complete = false
                continue
            }
            var last: SectorCheck? = null
            for (product in alternatives) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                last = evaluateProduct(product, tic, sector, first, bls, intervals, native)
                    .copy(sector = id, uri = product.dataUri)
                if (last.status in measured) break
            }
            if (last != null) results += last
        }
        val summary = summarizeSectors(results)
        return if (coverage?.complete == false && summary.status != "CONTROL_ALERT") {
            if (summary.details.isNotEmpty()) summary.copy(status = "INCOMPLETE")
            else SectorCheck("INCOMPLETE", covered = summary.covered, supported = summary.supported,
                control = summary.control, details = results.toList())
        } else summary
    }

    private suspend fun evaluateProduct(product: MastProductRef, tic: String, sector: Int,
                                first: ParsedFitsTable, bls: BlsOutput,
                                intervals: MutableList<Pair<Double, Double>>, native: Boolean): SectorCheck {
        return try {
            val curve = loadVerifiedCurve(product, tic, preserveNativeSampling = native)
            val table = curve.table
            val other = table.sector ?: return SectorCheck("UNVERIFIED_HEADER")
            if (other == sector || table.fluxColumnName != first.fluxColumnName)
                return SectorCheck("UNVERIFIED_HEADER")
            val next = curve.rows
            if (intervals.any { (start, end) -> next.first().btjd <= end && start <= next.last().btjd })
                return SectorCheck("OVERLAPPING_DATA")
            intervals.add(next.first().btjd to next.last().btjd)
            predictSector(next, bls.bestEpochBtjd, bls.bestPeriodDays, bls.transitDurationHours,
                bls.transitDepthPpm / 1e6).copy(sector = other, uri = product.dataUri)
        } catch (e: CancellationException) {
            throw e
        } catch (e: RejectedCurve) {
            SectorCheck(e.message ?: "INVALID_FITS")
        } catch (e: java.io.IOException) {
            SectorCheck("DOWNLOAD_FAILED")
        } catch (e: Exception) {
            SectorCheck("UNAVAILABLE")
        }
    }

    private suspend fun discoverTessLightCurveProducts(
        cleanTic: String,
        raDeg: Double?,
        decDeg: Double?,
        exclude: Int? = null,
        requiredSector: Int? = null,
        cadence: Int? = null,
        allowed: IntRange? = null,
        coverage: RosterCoverage? = null
    ): List<MastProductRef> {
        val limit = 3
        val live = try {
            discoverLiveProducts(cleanTic, raDeg, decDeg, exclude, requiredSector, cadence, allowed, coverage)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            coverage?.complete = false
            emptyList()
        }
        if (coverage == null && cadence == null && live.size >= limit) return live.take(limit)
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        val pinned = if (cadence == 20 || cadence == 120) {
            val tic = cleanTic.toLongOrNull()?.takeIf { it in 1..9_999_999_999_999_999 }
            if (tic == null) emptyList() else try {
                HunterSectorPlanner.productsForCadence(tic, cadence, requiredSector, allowed, exclude).map {
                    MastProductRef("mast:TESS/product/${it.filename}", "SPOC • official STScI index (${cadence} s)",
                        "Sector ${it.sector}", indexedSector = it.sector)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // A failed packaged index is not evidence that no product exists.
                // Keep actual live candidates and FITS identity checks below.
                emptyList()
            }
        } else emptyList()
        val indexed = TessProductIndex.lookup(cleanTic, exclude).filter { (requiredSector == null || it.sector == requiredSector) && (allowed == null || it.sector in allowed) }.map {
            MastProductRef(it.uri, "SPOC • MAST direct (index 120)", "Sector ${it.sector}",
                indexedSector = it.sector)
        }
        val products = (live + pinned + indexed).distinctBy { it.dataUri }
        // Keep alternative cadences within a sector until TIMEDEL has been checked.
        return if (coverage == null && cadence == null) products.distinctBy { it.sectorLabel }.take(limit)
            else products
    }

    private suspend fun discoverLiveProducts(
        cleanTic: String, raDeg: Double?, decDeg: Double?, exclude: Int?, requiredSector: Int?, cadence: Int?, allowed: IntRange?,
        coverage: RosterCoverage?
    ): List<MastProductRef> {
        val found = mutableListOf<MastProductRef>()
        val paddedTic = cleanTic.padStart(16, '0')
        val filterReq = JsonObject().apply {
            addProperty("service", "Mast.Caom.Filtered")
            addProperty("format", "json")
            addProperty("pagesize", 100)
            addProperty("page", 1)
            add("params", JsonObject().apply {
                addProperty("columns", "obsid,obs_id,target_name,provenance_name,sequence_number")
                add("filters", JsonArray().apply {
                    add(mastFilter("obs_collection", listOf("TESS", "HLSP")))
                    add(mastFilter("dataproduct_type", listOf("timeseries")))
                    if (requiredSector != null) add(mastFilter("sequence_number", listOf(requiredSector.toString())))
                    add(mastFilter("target_name", listOf(cleanTic, paddedTic, "TIC $cleanTic")))
                })
            })
        }

        var usedPositionalFallback = false
        var obsRows = runCatching {
            fetchProductPages(filterReq, coverage)
        }.getOrElse { if (it is CancellationException) throw it else null }

        val hasValidCoords = raDeg != null && decDeg != null &&
            raDeg.isFinite() && decDeg.isFinite() && raDeg in 0.0..360.0 && decDeg in -90.0..90.0
        if ((obsRows == null || obsRows.size() == 0) && hasValidCoords) {
            usedPositionalFallback = true
            coverage?.complete = false // Positional results substitute for a TIC roster.
            val posReq = JsonObject().apply {
                addProperty("service", "Mast.Caom.Filtered.Position")
                addProperty("format", "json")
                addProperty("pagesize", 100)
                addProperty("page", 1)
                add("params", JsonObject().apply {
                    addProperty("columns", "obsid,obs_id,target_name,provenance_name,sequence_number")
                    addProperty("position", "$raDeg, $decDeg, 0.005")
                    add("filters", JsonArray().apply {
                        add(mastFilter("obs_collection", listOf("TESS", "HLSP")))
                        add(mastFilter("dataproduct_type", listOf("timeseries")))
                        if (requiredSector != null) add(mastFilter("sequence_number", listOf(requiredSector.toString())))
                    })
                })
            }
            obsRows = runCatching {
                fetchProductPages(posReq, coverage)
            }.getOrElse { if (it is CancellationException) throw it else null }
        }

        if (obsRows == null) coverage?.complete = false
        if (obsRows == null || obsRows.size() == 0) return found

        data class CandidateObs(val obsId: String, val provenance: String, val sector: String, val priority: Int)
        val candidates = mutableListOf<CandidateObs>()
        for (elem in obsRows) {
            if (!elem.isJsonObject) continue
            val obj = elem.asJsonObject
            val obsId = obj.get("obsid")?.takeIf { !it.isJsonNull }?.asString ?: continue
            val prov = obj.get("provenance_name")?.takeIf { !it.isJsonNull }?.asString ?: "TESS"
            val seq = obj.get("sequence_number")?.takeIf { !it.isJsonNull }?.asString
            if (seq?.toIntOrNull()?.let { it > 0 } != true && coverage != null) {
                coverage.complete = false
                continue
            }
            if (exclude != null && ((seq?.toIntOrNull() ?: 0) <= 0 || seq?.toIntOrNull() == exclude)) continue
            if (allowed != null && (seq?.toIntOrNull() ?: 0) !in allowed) continue
            if (requiredSector != null && seq?.toDoubleOrNull() != requiredSector.toDouble()) continue
            val sectorStr = if (!seq.isNullOrBlank()) "Sector $seq" else "TESS"
            val prio = when {
                prov.equals("SPOC", ignoreCase = true) -> 0
                prov.equals("TESS-SPOC", ignoreCase = true) -> 1
                prov.equals("QLP", ignoreCase = true) -> 2
                else -> 3
            }
            candidates.add(CandidateObs(obsId, prov, sectorStr, prio))
        }

        val ranked = candidates.distinctBy { it.obsId }.sortedWith(compareBy<CandidateObs> { it.priority }.thenBy { if (exclude == null) 0 else abs((it.sector.removePrefix("Sector ").toIntOrNull() ?: 0) - exclude) })
        for (obs in if (coverage == null) ranked.take(5) else ranked) {
            if (coverage == null && cadence == null && found.any { it.sectorLabel == obs.sector }) continue
            val prodReq = JsonObject().apply {
                addProperty("service", "Mast.Caom.Products")
                addProperty("format", "json")
                addProperty("pagesize", 40)
                addProperty("page", 1)
                add("params", JsonObject().apply {
                    addProperty("obsid", obs.obsId)
                })
            }
            val prodRows = runCatching {
                fetchProductPages(prodReq, coverage)
            }.getOrElse { if (it is CancellationException) throw it else null }
            if (prodRows == null) {
                coverage?.complete = false
                continue
            }

            for (pElem in prodRows) {
                if (!pElem.isJsonObject) continue
                val pObj = pElem.asJsonObject
                val uri = pObj.get("dataURI")?.takeIf { !it.isJsonNull }?.asString ?: continue
                val lower = uri.lowercase()
                if (coverage == null && exclude != null && (!lower.endsWith("_lc.fits") || !lower.contains("-$paddedTic-"))) continue
                if (lower.endsWith("_lc.fits") || lower.endsWith("_llc.fits") || (lower.contains("lc") && lower.endsWith(".fits"))) {
                    found.add(MastProductRef(
                        dataUri = uri,
                        provenance = obs.provenance,
                        sectorLabel = obs.sector,
                        usedPositionalFallback = usedPositionalFallback
                    ))
                    if (coverage != null) continue
                    if (cadence != null) {
                        if (found.size >= 7) return found
                        continue
                    }
                    if (exclude == null || found.size == 3) return found
                    break
                }
            }
        }
        return found
    }

    private suspend fun fetchProductPages(req: JsonObject, coverage: RosterCoverage?): JsonArray? {
        if (coverage == null) return mastPortalApi.invokePortalQuery(req.toString()).getAsJsonArray("data")
        val response = readMastPagedRows(req) { mastPortalApi.invokePortalQuery(it) }
        if (!response.complete) coverage.complete = false
        return response.rows
    }

    private fun mastFilter(name: String, values: List<String>): JsonObject = JsonObject().apply {
        addProperty("paramName", name)
        add("values", JsonArray().apply { values.forEach { add(it) } })
    }

    private class MastFitsHttp(val status: Int) : IOException("MAST HTTP $status")

    private class StagedLightCurve(val file: File, val length: Long, val sha256: String) : AutoCloseable {
        override fun close() { java.nio.file.Files.deleteIfExists(file.toPath()) }
    }

    /** File offsets in the shared parser are Int, not a scientific selection criterion. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private suspend fun downloadFitsFile(url: String, client: OkHttpClient = okHttpClient,
                                         addressLimit: Long = Int.MAX_VALUE.toLong(),
                                         checkActive: () -> Unit = {}): StagedLightCurve =
        kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
            val call = client.newCall(Request.Builder().url(url).header("Accept-Encoding", "identity").get().build())
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : okhttp3.Callback {
                override fun onFailure(call: okhttp3.Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWith(Result.failure(e))
                }

                override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                    val result = runCatching {
                        response.use { resp ->
                            if (!continuation.isActive) throw CancellationException()
                            if (resp.code != 200) throw MastFitsHttp(resp.code)
                            val body = resp.body
                            if (body == null || resp.header("Content-Range") != null ||
                                resp.header("Content-Encoding")?.equals("identity", true) == false)
                                throw RejectedCurve("DOWNLOAD_RESPONSE_NOT_COMPLETE")
                            val expected = body.contentLength()
                            if (expected < 0 && resp.protocol in setOf(okhttp3.Protocol.HTTP_1_0, okhttp3.Protocol.HTTP_1_1) &&
                                !resp.header("Transfer-Encoding").equals("chunked", ignoreCase = true))
                                throw RejectedCurve("DOWNLOAD_FRAMING_UNVERIFIED")
                            if (expected > addressLimit) throw RejectedCurve("FITS_ADDRESS_LIMIT")
                            // The platform default temporary directory is app-private on Android.
                            val stage = File.createTempFile("sintesys-lc-", ".fits")
                            var delivered = false
                            try {
                                fun requireRoom(additional: Long) {
                                    val free = stage.usableSpace
                                    val reserve = 32L * 1024 * 1024
                                    if (free < reserve || additional > free - reserve)
                                        throw IOException("FITS staging storage reserve reached")
                                }
                                requireRoom(expected.coerceAtLeast(0))
                                val digest = MessageDigest.getInstance("SHA-256")
                                val buffer = ByteArray(64 * 1024)
                                var count = 0L
                                stage.outputStream().use { output ->
                                    body.byteStream().use { input ->
                                        while (continuation.isActive) {
                                            checkActive()
                                            val n = input.read(buffer)
                                            if (n < 0) break
                                            if (n == 0) continue
                                            if (n > addressLimit - count)
                                                throw RejectedCurve("FITS_ADDRESS_LIMIT")
                                            if (expected >= 0 && n > expected - count)
                                                throw java.io.EOFException("MAST FITS response length mismatch")
                                            requireRoom(n.toLong())
                                            output.write(buffer, 0, n)
                                            digest.update(buffer, 0, n)
                                            count += n
                                        }
                                    }
                                }
                                if (!continuation.isActive) throw CancellationException()
                                if (count < 2880 || count % 2880L != 0L ||
                                    (expected >= 0 && count != expected) || stage.length() != count)
                                    throw java.io.EOFException("Incomplete MAST FITS")
                                val directHash = digest.digest()
                                val stagedDigest = MessageDigest.getInstance("SHA-256")
                                stage.inputStream().use { input ->
                                    while (continuation.isActive) {
                                        checkActive()
                                        val n = input.read(buffer)
                                        if (n < 0) break
                                        stagedDigest.update(buffer, 0, n)
                                    }
                                }
                                if (!continuation.isActive) throw CancellationException()
                                if (!MessageDigest.isEqual(directHash, stagedDigest.digest()) || stage.length() != count)
                                    throw IOException("MAST FITS staging verification failed")
                                val hash = directHash.joinToString("") { "%02x".format(it.toInt() and 0xff) }
                                StagedLightCurve(stage, count, hash).also { delivered = true }
                            } finally {
                                if (!delivered) java.nio.file.Files.deleteIfExists(stage.toPath())
                            }
                        }
                    }
                    val owned = result.getOrNull()
                    if (owned != null) {
                        continuation.resume(owned) { runCatching { owned.close() } }
                    } else if (continuation.isActive) continuation.resumeWith(result)
                }
            })
        }

    internal data class ParsedFitsTable(
        val times: DoubleArray,
        val fluxes: DoubleArray,
        val fluxErrors: DoubleArray?,
        val totalRows: Int,
        val fluxColumnName: String,
        val qualityFlagStatus: String,
        val headerTicId: String? = null,
        val timeScaleHeader: String = "BTJD",
        val nonPositiveFluxCount: Int = 0,
        val sector: Int? = null,
        val nativeCadenceSeconds: Double? = null,
        val fluxUnit: TessFluxUnit? = null,
        val fluxUncertaintyStatus: String = "UNAVAILABLE",
        val cadenceNumbers: LongArray? = null,
        // Missing mission cards must not be retroactively inferred from TIME/FLUX
        // column names, an expected archive route, or a filename.
        val missionIdentityStatus: String = "TELESCOPE_UNDECLARED_OR_NOT_RECORDED"
    )

    /**
     * The FITS parser uses one implementation for byte-array compatibility and an
     * owned file. File reads use a bounded, reusable window, not mmap or readBytes().
     */
    private class LightCurveFitsInput(
        val size: Int,
        private val buffer: ByteBuffer,
        private val channel: java.nio.channels.FileChannel? = null,
    ) {
        private var windowStart = -1
        private val scratch = ByteArray(80)

        constructor(bytes: ByteArray) : this(bytes.size, ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN))
        constructor(channel: java.nio.channels.FileChannel, size: Int) :
            this(size, ByteBuffer.allocate(65_536 + 80).order(ByteOrder.BIG_ENDIAN), channel)

        fun at(position: Int, bytes: Int): Int {
            check(position >= 0 && bytes in 1..80 && position <= size - bytes)
            val file = channel ?: return position
            if (windowStart < 0 || position < windowStart || position - windowStart > buffer.limit() - bytes) {
                val start = position / 65_536 * 65_536
                buffer.clear()
                buffer.limit(minOf(buffer.capacity(), size - start))
                while (buffer.hasRemaining()) {
                    if (file.read(buffer, start.toLong() + buffer.position()) <= 0)
                        throw java.io.EOFException("FITS staging file changed or is truncated")
                }
                buffer.flip()
                windowStart = start
            }
            return position - windowStart
        }

        fun card(position: Int): String {
            val offset = at(position, scratch.size)
            // Use an absolute bulk copy so checksum and numeric reads share the same cursor.
            System.arraycopy(buffer.array(), offset, scratch, 0, scratch.size)
            return String(scratch, Charsets.US_ASCII)
        }

        inline fun <T> scalar(position: Int, read: (ByteBuffer, Int) -> T): T =
            read(buffer, at(position, minOf(8, size - position)))

        fun int(position: Int): Int = buffer.getInt(at(position, 4))
    }

    internal fun parseTessFitsLightCurve(bytes: ByteArray, checkActive: () -> Unit = {}): ParsedFitsTable? =
        parseLightCurve(LightCurveFitsInput(bytes), checkActive)

    internal fun parseTessFitsLightCurve(file: java.io.File, checkActive: () -> Unit = {}): ParsedFitsTable? =
        java.io.FileInputStream(file).channel.use { channel ->
            val length = channel.size().takeIf { it in 1..Int.MAX_VALUE.toLong() } ?: return@use null
            parseLightCurve(LightCurveFitsInput(channel, length.toInt()), checkActive).also {
                if (channel.size() != length) throw java.io.EOFException("FITS staging length changed")
            }
        }

    /** Research replay of a caller-owned already opened file descriptor.
     * Same bounded FITS parser; caller supplies NOFOLLOW/opened-byte custody
     * and keeps the channel alive for pre/post digest. No app caller changed. */
    internal fun parseTessFitsLightCurve(channel:java.nio.channels.FileChannel,
        checkActive:()->Unit={}):ParsedFitsTable? {
        val length=channel.size().takeIf{it in 1..Int.MAX_VALUE.toLong()}?:return null
        return parseLightCurve(LightCurveFitsInput(channel,length.toInt()),checkActive).also{
            if(channel.size()!=length)throw java.io.EOFException("FITS staging length changed")
        }
    }

    private fun parseLightCurve(input: LightCurveFitsInput, checkActive: () -> Unit): ParsedFitsTable? {
        var offset = 0L
        val totalLen = input.size.toLong()
        var primaryTicId: String? = null
        var primaryHeader: Map<String, String> = emptyMap()
        var sector: Int? = null
        var parsed: ParsedFitsTable? = null

        while (offset + 2880L <= totalLen) {
            checkActive()
            val headerMap = LinkedHashMap<String, String>()
            var headerEnded = false
            var blockStart = offset

            while (blockStart + 2880L <= totalLen && !headerEnded) {
                checkActive()
                // A formal END card is mandatory; bound growing metadata by actual heap.
                requireFitsHeap((headerMap.size.toLong() + 36L) * 320L)
                for (cardIdx in 0 until 36) {
                    val cardStart = (blockStart + cardIdx * 80L).toInt()
                    val card = input.card(cardStart)
                    val key = card.substring(0, 8).trim()
                    if (key == "END") {
                        headerEnded = true
                        break
                    }
                    if (card.length >= 10 && card[8] == '=' && card[9] == ' ') {
                        val rawVal = tessCardValue(card, input.size, cardStart + 80, input::card)
                        if (key.isNotEmpty()) {
                            if (key in headerMap && key !in setOf("HISTORY", "COMMENT") &&
                                headerMap[key] != rawVal) return null
                            headerMap[key] = rawVal
                        }
                    }
                }
                blockStart += 2880L
            }

            if (!headerEnded) return null
            val dataStart = blockStart

            if (offset == 0L) {
                primaryHeader = headerMap
                sector = headerMap["SECTOR"]?.let { it.toIntOrNull()?.takeIf { n -> n > 0 } ?: return null }
                primaryTicId = headerMap["TICID"]?.takeIf { it.isNotBlank() }
            }

            val xtension = headerMap["XTENSION"] ?: ""
            val bitpix = headerMap["BITPIX"]?.toIntOrNull() ?: return null
            val naxis = headerMap["NAXIS"]?.toIntOrNull() ?: return null
            val pcount = headerMap["PCOUNT"]?.toLongOrNull() ?: if (offset == 0L && !headerMap.containsKey("PCOUNT")) 0L else return null
            val gcount = headerMap["GCOUNT"]?.toLongOrNull() ?: if (offset == 0L && !headerMap.containsKey("GCOUNT")) 1L else return null
            if (offset == 0L && headerMap["SIMPLE"] != "T") return null
            if (headerMap["GROUPS"] == "T" || gcount != 1L) return null
            val dataBytes = checkedFitsDataSize(bitpix, naxis, pcount, headerMap, totalLen - dataStart) ?: return null
            val paddedDataBlocks = ((dataBytes + 2879L) / 2880L) * 2880L
            if (paddedDataBlocks > totalLen - dataStart) return null

            if ("CHECKSUM" in headerMap && !validFitsChecksum(input.size, offset.toInt(),
                    (dataStart + paddedDataBlocks).toInt(), checkActive, input::int)) return null
            if (headerMap["SIMDATA"]?.uppercase() in setOf("T", "TRUE", "1")) return null
            if (headerMap["TELESCOP"]?.uppercase()?.let { it != "TESS" } == true) return null

            if (parsed != null) {
                if (xtension.isEmpty() || headerMap["EXTNAME"].equals("LIGHTCURVE", ignoreCase = true)) return null
                offset = dataStart + paddedDataBlocks
                continue
            }
            if (xtension.equals("BINTABLE", ignoreCase = true)) {
                // A verified DVT Statistics table also exposes TIME, PDCSAP_FLUX and
                // QUALITY. It is not the independent LC product, even at matching TIC/sector.
                if (headerMap["EXTNAME"]?.uppercase()?.let {
                        it == "STATISTICS" || it.startsWith("TCE_")
                    } == true) return null
                if (bitpix != 8 || naxis != 2) return null
                val rowWidth = headerMap["NAXIS1"]?.toIntOrNull() ?: 0
                val rowCount = headerMap["NAXIS2"]?.toIntOrNull() ?: 0
                val tfields = headerMap["TFIELDS"]?.toIntOrNull() ?: 0
                val requiredBytes = rowWidth.toLong() * rowCount.toLong()
                if (rowWidth > 0 && rowCount > 0 && tfields in 1..999 && dataStart + requiredBytes <= totalLen) {
                    val cols = mutableListOf<FitsColumnDef>()
                    var colOffset = 0
                    var layoutValid = true
                    for (c in 1..tfields) {
                        val ttype = headerMap["TTYPE$c"]?.uppercase() ?: "COL$c"
                        val tform = headerMap["TFORM$c"]?.uppercase()
                        if (tform == null) {
                            layoutValid = false
                            break
                        }
                        val (repeat, code) = parseTForm(tform)
                        val width = computeFitsColumnByteWidth(repeat, code)
                        if (width < 0 || width > rowWidth - colOffset) {
                            layoutValid = false
                            break
                        }
                        cols.add(FitsColumnDef(ttype, code, repeat, colOffset, width))
                        colOffset += width
                    }
                    // SYN-073: Validate total parsed column byte width matches NAXIS1 exactly
                    if (!layoutValid || colOffset != rowWidth) {
                        offset = dataStart + paddedDataBlocks
                        continue
                    }

                    val timeCol = cols.firstOrNull { it.name == "TIME" }
                    // MAST documents MIT's QLP sector 94+ name change KSPSAP_FLUX -> DET_FLUX.
                    val isQlpLightCurve = primaryHeader["ORIGIN"] == "MIT/QLP" &&
                        primaryHeader["TELESCOP"] == "TESS" && headerMap["EXTNAME"] == "LIGHTCURVE"
                    val fluxCol = cols.firstOrNull { it.name == "PDCSAP_FLUX" }
                        ?: cols.firstOrNull { it.name == "DET_FLUX" && isQlpLightCurve }
                        ?: cols.firstOrNull { it.name == "KSPSAP_FLUX" }
                        ?: cols.firstOrNull { it.name == "SAP_FLUX" }
                        ?: cols.firstOrNull { it.name == "FLUX" }
                    // SYN-071: Parse matching FLUX_ERR column when available
                    val fluxErrCol = when (fluxCol?.name) {
                        "PDCSAP_FLUX" -> cols.firstOrNull { it.name == "PDCSAP_FLUX_ERR" }
                        "KSPSAP_FLUX" -> cols.firstOrNull { it.name == "KSPSAP_FLUX_ERR" }
                        "DET_FLUX" -> cols.firstOrNull { it.name == "DET_FLUX_ERR" }
                        "SAP_FLUX" -> cols.firstOrNull { it.name == "SAP_FLUX_ERR" }
                        else -> cols.firstOrNull { it.name == "FLUX_ERR" }
                    }
                    val qualCol = cols.firstOrNull { it.name == "QUALITY" }
                    val cadenceCol = cols.firstOrNull { it.name == "CADENCENO" }
                    if (timeCol == null || fluxCol == null) {
                        offset = dataStart + paddedDataBlocks
                        continue
                    }
                    if (cols.any { it.name == "RESIDUAL_LC" || it.name.startsWith("SES_CORR_") }) return null
                    val timeNumber = cols.indexOf(timeCol) + 1
                    val timing = if (headerMap["INHERIT"] == "T") {
                        val globalKeys = setOf("TREFPOS", "TIMEREF", "TIMESYS", "TIMEUNIT", "TIMEZERO", "TIMEOFFS", "TIMEDEL", "TIMEPIXR",
                            "BJDREFI", "BJDREFF", "BJDREFR", "JDREF", "JDREFI", "JDREFF", "MJDREF", "MJDREFI", "MJDREFF", "DATEREF")
                        primaryHeader.filterKeys { it in globalKeys } + headerMap
                    } else headerMap
                    val timeUnit = headerMap["TUNIT$timeNumber"] ?: timing["TIMEUNIT"] ?: ""
                    val clock = tessLightCurveColumnClock(timing, timeNumber, timeUnit, isQlpLightCurve) ?: return null
                    val timeScaleHeader = "TDB_BJDREF_${clock.reference}_CONVERTED_TO_BTJD"
                    val fluxUnitText = headerMap["TUNIT${cols.indexOf(fluxCol) + 1}"]
                    // MIT QLP's documented normalized columns omit TUNIT. Never infer this for
                    // unknown products or override an explicitly declared unit.
                    val qlpDefault = TessFluxUnit.RELATIVE_FLUX.takeIf { isQlpLightCurve &&
                        fluxCol.name in setOf("SAP_FLUX", "KSPSAP_FLUX", "DET_FLUX") }
                    val fluxUnit = if (fluxUnitText.isNullOrBlank()) qlpDefault else tessFluxUnit(fluxUnitText)
                    if (!fluxUnitText.isNullOrBlank() && fluxUnit == null) return null
                    val errorUnit = fluxErrCol?.let {
                        val declared = headerMap["TUNIT${cols.indexOf(it) + 1}"]
                        if (declared.isNullOrBlank()) qlpDefault.takeIf { _ -> it.name in setOf("KSPSAP_FLUX_ERR","DET_FLUX_ERR") }
                        else tessFluxUnit(declared)
                    }
                    // Without matched physical units, never interpret errors as inverse-variance input.
                    val usableError = fluxErrCol?.takeIf { fluxUnit != null && fluxUnit == errorUnit &&
                        it.repeatCount == 1 && it.typeCode in setOf('D', 'E', 'J', 'K', 'I', 'B') }
                    val named = listOfNotNull(timeCol, fluxCol, fluxErrCol, qualCol, cadenceCol)
                    if (named.any { col -> cols.count { it.name == col.name } != 1 }) return null
                    val calibration = listOfNotNull(timeCol, fluxCol, usableError).associateWith { col ->
                        fitsCalibration(headerMap, cols.indexOf(col) + 1, col.typeCode) ?: return null
                    }
                    if (listOfNotNull(qualCol, cadenceCol).any {
                            it.repeatCount != 1 || it.typeCode !in setOf('J', 'K', 'I', 'B') ||
                                !fitsIdentityColumn(headerMap, cols.indexOf(it) + 1)
                        }) return null
                    val extSector = headerMap["SECTOR"]?.let { it.toIntOrNull()?.takeIf { n -> n > 0 } ?: return null }
                    if (sector != null && extSector != null && sector != extSector) return null
                    val extTicId = headerMap["TICID"]?.takeIf { it.isNotBlank() }
                    if (primaryTicId != null && extTicId != null &&
                        primaryTicId.trimStart('0') != extTicId.trimStart('0')) return null
                    if (timeCol.repeatCount == 1 && fluxCol.repeatCount == 1 &&
                        timeCol.typeCode in setOf('D', 'E', 'J', 'K', 'I', 'B') &&
                        fluxCol.typeCode in setOf('D', 'E', 'J', 'K', 'I', 'B')
                    ) {
                        requireFitsHeap(rowCount.toLong() * 256L)
                        val timesList = ArrayList<Double>(min(rowCount, 30000))
                        val fluxList = ArrayList<Double>(min(rowCount, 30000))
                        val errList = usableError?.let { ArrayList<Double>(min(rowCount, 30000)) }
                        val cadences = cadenceCol?.let { LongArray(rowCount) }
                        val cadenceIds = cadenceCol?.let { HashSet<Long>() }
                        var nonPositiveCount = 0

                        for (r in 0 until rowCount) {
                            if ((r and 1023) == 0) checkActive()
                            val rowBaseLong = dataStart + r.toLong() * rowWidth.toLong()
                            if (rowBaseLong + rowWidth.toLong() > totalLen || rowBaseLong > Int.MAX_VALUE.toLong()) break
                            val rowBase = rowBaseLong.toInt()
                            // SYN-089 & SYN-090: Preserve 64-bit Long QUALITY flags (1L shl 32) and NEVER default unknown type to 0
                            if (qualCol != null) {
                                val q = input.scalar(rowBase + qualCol.byteOffset) { buf, pos ->
                                    readFitsLong(buf, pos, qualCol.typeCode)
                                } ?: return null
                                if (q != 0L) continue
                            }
                            val rawT = input.scalar(rowBase + timeCol.byteOffset) { buf, pos ->
                                readCalibratedFitsNumber(buf, pos, timeCol.typeCode, calibration.getValue(timeCol))
                            }
                            val f = input.scalar(rowBase + fluxCol.byteOffset) { buf, pos ->
                                readCalibratedFitsNumber(buf, pos, fluxCol.typeCode, calibration.getValue(fluxCol))
                            }
                            if (!rawT.isFinite() || !f.isFinite()) continue
                            if (f <= 0.0) {
                                nonPositiveCount++
                                // Preserve finite non-positive fluxes so deep eclipses/selection bias are tracked (detrender checks median > 0)
                            }
                            val btjd = clock.btjd(rawT)
                            if (!btjd.isFinite()) continue
                            if (cadenceCol != null && cadences != null && cadenceIds != null) {
                                val id = input.scalar(rowBase + cadenceCol.byteOffset) { buf, pos ->
                                    readFitsLong(buf, pos, cadenceCol.typeCode)
                                }
                                    ?.takeIf {
                                        when (cadenceCol.typeCode) {
                                            'J' -> it in 0L..Int.MAX_VALUE.toLong()
                                            'I' -> it in 0L..Short.MAX_VALUE.toLong()
                                            else -> it >= 0L
                                        }
                                    } ?: return null
                                if (!cadenceIds.add(id)) return null
                                cadences[timesList.size] = id
                            }
                            timesList.add(btjd)
                            fluxList.add(f)
                            if (errList != null) {
                                val fe = input.scalar(rowBase + usableError.byteOffset) { buf, pos ->
                                    readCalibratedFitsNumber(buf, pos, usableError.typeCode, calibration.getValue(usableError))
                                }
                                errList.add(if (fe.isFinite() && fe > 0.0) fe else Double.NaN)
                            }
                        }

                        if (timesList.isNotEmpty()) {
                            val qStatus = if (qualCol != null) "FILTERED_QUALITY_ZERO" else "UNKNOWN_NO_QUALITY_COLUMN"
                            val hasValidErrors = errList != null && errList.any { it.isFinite() && it > 0.0 }
                            parsed = ParsedFitsTable(
                                times = timesList.toDoubleArray(),
                                fluxes = fluxList.toDoubleArray(),
                                fluxErrors = if (hasValidErrors) errList!!.toDoubleArray() else null,
                                totalRows = rowCount,
                                fluxColumnName = fluxCol.name,
                                qualityFlagStatus = qStatus,
                                headerTicId = extTicId ?: primaryTicId,
                                timeScaleHeader = timeScaleHeader,
                                sector = extSector ?: sector,
                                nativeCadenceSeconds = tessCadenceSeconds(timing["TIMEDEL"], clock.scale),
                                nonPositiveFluxCount = nonPositiveCount,
                                fluxUnit = fluxUnit,
                                fluxUncertaintyStatus = when {
                                    fluxErrCol == null -> "MISSING_ERROR_COLUMN"
                                    usableError == null -> "UNVERIFIED_ERROR_UNIT_OR_TYPE"
                                    !hasValidErrors -> "NO_POSITIVE_FINITE_ERRORS"
                                    errList!!.all { it.isFinite() && it > 0.0 } -> "COMPLETE"
                                    else -> "PARTIAL"
                                },
                                cadenceNumbers = cadences?.copyOf(timesList.size),
                                missionIdentityStatus = when {
                                    primaryHeader["TELESCOP"]?.uppercase()=="TESS" && headerMap["TELESCOP"]?.uppercase()=="TESS" ->
                                        "TESS_PRIMARY_AND_LIGHTCURVE_HEADERS"
                                    primaryHeader["TELESCOP"]?.uppercase()=="TESS" -> "TESS_PRIMARY_HEADER_ONLY"
                                    headerMap["TELESCOP"]?.uppercase()=="TESS" -> "TESS_LIGHTCURVE_HEADER_ONLY"
                                    else -> "TELESCOPE_UNDECLARED_OR_NOT_RECORDED"
                                }
                            )
                        }
                    }
                }
            }

            offset = dataStart + paddedDataBlocks
        }
        // An early science table does not certify the physical completeness of trailing HDUs.
        return parsed.takeIf { offset == totalLen }
    }

    internal fun fitsIdentityColumn(header: Map<String, String>, n: Int): Boolean {
        fun identity(key: String, expected: Double): Boolean =
            !header.containsKey(key) || header[key]?.replace('D', 'E')?.toDoubleOrNull() == expected
        return identity("TSCAL$n", 1.0) && identity("TZERO$n", 0.0) && !header.containsKey("TNULL$n")
    }

    internal fun checkedFitsDataSize(bitpix: Int, naxis: Int, pcount: Long, header: Map<String, String>, remaining: Long): Long? {
        if (bitpix !in setOf(8, 16, 32, 64, -32, -64) || naxis !in 0..999 || pcount < 0 || remaining < 0) return null
        val axes = (1..naxis).map { header["NAXIS$it"]?.toLongOrNull()?.takeIf { n -> n >= 0 } ?: return null }
        var product = if (naxis == 0 || axes.any { it == 0L }) 0L else 1L
        if (product != 0L) for (axis in axes) {
            if (product > Long.MAX_VALUE / axis) return null
            product *= axis
        }
        val width = kotlin.math.abs(bitpix) / 8L
        if (pcount > Long.MAX_VALUE - product || product + pcount > remaining / width) return null
        return (product + pcount) * width
    }

    internal fun parseTForm(tform: String): Pair<Int, Char> {
        val clean = tform.trim()
        val numPart = clean.takeWhile { it.isDigit() }
        val repeat = if (numPart.isEmpty()) 1 else numPart.toIntOrNull() ?: -1
        val rest = clean.drop(numPart.length)
        // SYN-088: Handle variable-length array descriptors (P -> 8 bytes, Q -> 16 bytes)
        val code = rest.firstOrNull() ?: '?'
        return Pair(repeat, code)
    }

    /**
     * SYN-088: FITS Standard 4.0 Section 7.3.1 BINTABLE column byte widths:
     * - 'X' bit array: ceil(repeat / 8) bytes
     * - 'P' 32-bit array descriptor: 8 bytes (2x 32-bit int, repeat is 0 or 1)
     * - 'Q' 64-bit array descriptor: 16 bytes (2x 64-bit int, repeat is 0 or 1)
     */
    internal fun computeFitsColumnByteWidth(repeat: Int, code: Char): Int {
        if (repeat < 0) return -1
        val n = repeat.toLong()
        val width = when (code) {
            'X' -> (n + 7) / 8
            'P' -> if (n <= 1) n * 8 else -1L
            'Q' -> if (n <= 1) n * 16 else -1L
            'L', 'B', 'A' -> n
            'I' -> n * 2
            'J', 'E' -> n * 4
            'K', 'D', 'C' -> n * 8
            'M' -> n * 16
            else -> -1L
        }
        return if (width in 0..Int.MAX_VALUE.toLong()) width.toInt() else -1
    }

    internal data class FitsCalibration(val scale: Double, val zero: Double, val missing: Long?)

    internal fun fitsCalibration(header: Map<String, String>, n: Int, code: Char): FitsCalibration? {
        fun number(key: String, default: Double): Double? = if (key !in header) default
            else header[key]?.replace('D', 'E')?.replace('d', 'e')?.toDoubleOrNull()?.takeIf { it.isFinite() }
        val scale = number("TSCAL$n", 1.0) ?: return null
        val zero = number("TZERO$n", 0.0) ?: return null
        val missing = if ("TNULL$n" in header) header["TNULL$n"]?.toLongOrNull() ?: return null else null
        if (missing != null && !when (code) {
            'B' -> missing in 0L..255L
            'I' -> missing in Short.MIN_VALUE.toLong()..Short.MAX_VALUE.toLong()
            'J' -> missing in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()
            'K' -> true
            else -> false
        }) return null
        return FitsCalibration(scale, zero, missing)
    }

    internal fun readCalibratedFitsNumber(buf: ByteBuffer, pos: Int, code: Char, cal: FitsCalibration): Double {
        val integer = when (code) {
            'B' -> (buf.get(pos).toInt() and 255).toLong()
            'I' -> buf.getShort(pos).toLong()
            'J' -> buf.getInt(pos).toLong()
            'K' -> buf.getLong(pos)
            else -> null
        }
        if (integer != null && integer == cal.missing) return Double.NaN
        val raw = integer?.toDouble() ?: when (code) {
            'D' -> buf.getDouble(pos)
            'E' -> buf.getFloat(pos).toDouble()
            else -> Double.NaN
        }
        if (!raw.isFinite()) return Double.NaN
        // Decimal arithmetic preserves integer precision before offset cancellation.
        val physical = if (integer != null && code == 'K') {
            java.math.BigDecimal.valueOf(integer).multiply(java.math.BigDecimal.valueOf(cal.scale))
                .add(java.math.BigDecimal.valueOf(cal.zero)).toDouble()
        } else raw * cal.scale + cal.zero
        return physical.takeIf { it.isFinite() } ?: Double.NaN
    }

    // SYN-089 & SYN-090: Full 64-bit Long QUALITY read; returns null on unknown type (never silently 0)
    internal fun readFitsLong(buf: ByteBuffer, pos: Int, code: Char): Long? = when (code) {
        'J' -> buf.getInt(pos).toLong() and 0xFFFFFFFFL
        'I' -> buf.getShort(pos).toLong() and 0xFFFFL
        'K' -> buf.getLong(pos)
        'B' -> (buf.get(pos).toInt() and 0xFF).toLong()
        else -> null
    }

    internal fun detrendLightCurve(
        times: DoubleArray,
        fluxes: DoubleArray,
        fluxErrors: DoubleArray? = null,
        // Native search retains the original timestamps; legacy grouped callers opt out.
        preserveNativeSampling: Boolean = false,
        // Hunter's validated 120-s legacy trend used averages before the local median.
        // Keep those averages only as a trend estimator; never discard native flux/times.
        hunterGroupedTrend: Boolean = false,
        checkActive: () -> Unit = {},
    ): List<RawFitsCadence> {
        if (times.isEmpty() || times.size != fluxes.size || (fluxErrors != null && fluxErrors.size != times.size)) return emptyList()
        // SYN-093: Sort chronologically and deduplicate identical timestamps BEFORE binning or detrending
        val order = times.indices.sortedBy { times[it] }
        val sortedTimes = ArrayList<Double>(order.size)
        val sortedFluxes = ArrayList<Double>(order.size)
        val sortedErrors = if (fluxErrors != null) ArrayList<Double>(order.size) else null
        var index = 0
        while (index < order.size) {
            if ((index and 255) == 0) checkActive()
            val idx = order[index++]
            val t = times[idx]
            if (!t.isFinite() || !fluxes[idx].isFinite()) continue
            fun errorAt(i: Int) = fluxErrors?.get(i)?.takeIf { it.isFinite() && it > 0.0 }
            val firstError = errorAt(idx)
            var conflict = false
            while (index < order.size && abs(t - times[order[index]]) < 1e-9) {
                val duplicate = order[index++]
                if (preserveNativeSampling && fluxes[duplicate].isFinite() &&
                    (fluxes[duplicate] != fluxes[idx] || errorAt(duplicate) != firstError)) {
                    // Unknown common-exposure covariance: neither average nor
                    // arbitrarily prefer one conflicting archived measurement.
                    conflict = true
                }
            }
            if (!conflict) {
                sortedTimes.add(t)
                sortedFluxes.add(fluxes[idx])
                sortedErrors?.add(firstError ?: Double.NaN)
            }
        }
        val n = sortedTimes.size
        if (n == 0) return emptyList()

        // Preserve historical smoothing before median, not a limit on scientific samples.
        // Estimate the trend on the same legacy grouping scale, then divide the original
        // cadences by that trend. The averaged samples never enter BLS or the B check.
        if (preserveNativeSampling && hunterGroupedTrend && n > 3600) {
            val stride = ceil(n / 3600.0).toInt().coerceAtLeast(2)
            val centers = ArrayList<Double>(); val means = ArrayList<Double>()
            var i = 0
            while (i < n) {
                if ((i and 255) == 0) checkActive()
                var j = i + 1
                var t = sortedTimes[i]; var f = sortedFluxes[i]
                while (j < n && j - i < stride && sortedTimes[j] - sortedTimes[j - 1] <= .25) {
                    t += sortedTimes[j]; f += sortedFluxes[j]; j++
                }
                centers.add(t / (j - i)); means.add(f / (j - i)); i = j
            }
            val medians = DoubleArray(centers.size)
            val window = CenteredMedianWindow()
            var left = 0; var right = 0
            for (k in centers.indices) {
                if ((k and 255) == 0) checkActive()
                while (right < centers.size && centers[right] <= centers[k] + .5) window.add(means[right++])
                while (left < right && centers[left] < centers[k] - .5) window.remove(means[left++])
                medians[k] = window.median()
            }
            val result = ArrayList<RawFitsCadence>(n)
            var k = 0
            for (j in 0 until n) {
                if ((j and 255) == 0) checkActive()
                val t = sortedTimes[j]
                while (k + 1 < centers.size && centers[k + 1] <= t) k++
                val next = k + 1
                // No interpolation across an observation gap; use only the nearer
                // valid local trend estimate. There is no invented observation.
                val med = if (next < centers.size && centers[next] - centers[k] <= .25 &&
                    t >= centers[k] && t <= centers[next]) {
                    val w = (t - centers[k]) / (centers[next] - centers[k])
                    medians[k] * (1 - w) + medians[next] * w
                } else if (next < centers.size && abs(centers[next] - t) < abs(centers[k] - t))
                    medians[next] else medians[k]
                if (!med.isFinite() || med <= 0.0) continue
                val norm = sortedFluxes[j] / med - 1.0
                val err = sortedErrors?.get(j)?.takeIf { it.isFinite() && it > 0.0 }?.div(med)
                if (norm in -1.0..0.25) result.add(RawFitsCadence(t,sortedFluxes[j],norm,err,
                    sortedErrors?.get(j)?.takeIf { it.isFinite() && it > 0.0 }))
            }
            return result
        }

        // SYN-091: Time-aware binning that NEVER bridges observational gaps (> 0.25 days)
        val targetMax = 3600
        val binnedTimes: DoubleArray
        val binnedFluxes: DoubleArray
        val binnedErrors: DoubleArray?
        if (n > targetMax && !preserveNativeSampling) {
            val stride = ceil(n.toDouble() / targetMax).toInt().coerceAtLeast(2)
            val gapThresholdDays = 0.25
            val tOut = ArrayList<Double>(targetMax)
            val fOut = ArrayList<Double>(targetMax)
            val eOut = if (sortedErrors != null) ArrayList<Double>(targetMax) else null
            var i = 0
            while (i < n) {
                var sumT = sortedTimes[i]
                var sumF = sortedFluxes[i]
                var sumVar = 0.0
                var validErrCnt = 0
                if (sortedErrors != null && sortedErrors[i].isFinite() && sortedErrors[i] > 0.0) {
                    sumVar += sortedErrors[i] * sortedErrors[i]
                    validErrCnt++
                }
                var cnt = 1
                var j = i + 1
                while (j < n && cnt < stride && (sortedTimes[j] - sortedTimes[j - 1]) <= gapThresholdDays) {
                    sumT += sortedTimes[j]
                    sumF += sortedFluxes[j]
                    if (sortedErrors != null && sortedErrors[j].isFinite() && sortedErrors[j] > 0.0) {
                        sumVar += sortedErrors[j] * sortedErrors[j]
                        validErrCnt++
                    }
                    cnt++
                    j++
                }
                tOut.add(sumT / cnt)
                fOut.add(sumF / cnt)
                if (eOut != null) {
                    eOut.add(if (validErrCnt == cnt && sumVar.isFinite() && sumVar > 0.0) sqrt(sumVar) / cnt else Double.NaN)
                }
                i = j
            }
            binnedTimes = tOut.toDoubleArray()
            binnedFluxes = fOut.toDoubleArray()
            binnedErrors = eOut?.toDoubleArray()
        } else {
            binnedTimes = sortedTimes.toDoubleArray()
            binnedFluxes = sortedFluxes.toDoubleArray()
            binnedErrors = sortedErrors?.toDoubleArray()
        }

        // A 24 h comparison window is retained; changing its width requires
        // injection/recovery. The native path uses every cadence in the window.
        val m = binnedTimes.size
        val windowDays = 1.0
        val exact = if (preserveNativeSampling) CenteredMedianWindow() else null
        val scratch = if (exact == null) DoubleArray(min(m, 512)) else null
        val out = ArrayList<RawFitsCadence>(m)

        var left = 0
        var right = 0
        for (i in 0 until m) {
            if ((i and 255) == 0) checkActive()
            val ti = binnedTimes[i]
            val lower = ti - windowDays * 0.5
            val upper = ti + windowDays * 0.5
            val med = if (exact != null) {
                // Add then remove: each element is added and removed at most
                // once, including either side of an observation gap.
                while (right < m && binnedTimes[right] <= upper) {
                    if ((right and 255) == 0) checkActive()
                    exact.add(binnedFluxes[right++])
                }
                while (left < right && binnedTimes[left] < lower) {
                    if ((left and 255) == 0) checkActive()
                    exact.remove(binnedFluxes[left++])
                }
                exact.median()
            } else {
                // Preserve grouped legacy-series behavior and published replays.
                checkNotNull(scratch)
                while (left < m && binnedTimes[left] < lower) left++
                while (right < m && binnedTimes[right] <= upper) right++
                val winSize = (right - left).coerceAtLeast(1)
                val step = max(1, winSize / scratch.size)
                var k = 0
                var j = left
                while (j < right && k < scratch.size) {
                    scratch[k++] = binnedFluxes[j]
                    j += step
                }
                scratch.sort(0, k)
                when {
                    k == 0 -> binnedFluxes[i]
                    k % 2 == 1 -> scratch[k / 2]
                    else -> scratch[k / 2 - 1] / 2.0 + scratch[k / 2] / 2.0
                }
            }
            if (!med.isFinite() || med <= 0.0) continue
            val norm = (binnedFluxes[i] / med) - 1.0
            val relErr = binnedErrors?.get(i)?.takeIf { it.isFinite() && it > 0.0 }?.div(med)
            // SYN-094: Only clip extreme positive cosmic-ray spikes (> +25%) and non-physical < -100%, preserving deep eclipses!
            if (norm <= 0.25 && norm >= -1.0) {
                out.add(RawFitsCadence(btjd = ti, rawFlux = binnedFluxes[i], detrendedFlux = norm, fluxError = relErr,
                    rawFluxError = if (preserveNativeSampling) binnedErrors?.get(i)?.takeIf { it.isFinite() && it > 0.0 } else null))
            }
        }
        return out
    }

    /** Exact median of a multiset in O(log window) per update, duplicates counted. */
    internal class CenteredMedianWindow {
        private val lo = java.util.TreeMap<Double, Int>()
        private val hi = java.util.TreeMap<Double, Int>()
        private var lowCount = 0
        private var highCount = 0

        private fun increment(map: java.util.TreeMap<Double, Int>, x: Double) {
            map[x] = (map[x] ?: 0) + 1
        }

        private fun decrement(map: java.util.TreeMap<Double, Int>, x: Double) {
            val count = checkNotNull(map[x])
            if (count == 1) map.remove(x) else map[x] = count - 1
        }

        private fun balance() {
            if (lowCount > highCount + 1) {
                val x = lo.lastKey()
                decrement(lo, x)
                increment(hi, x)
                lowCount--
                highCount++
            } else if (highCount > lowCount) {
                val x = hi.firstKey()
                decrement(hi, x)
                increment(lo, x)
                highCount--
                lowCount++
            }
        }

        fun add(x: Double) {
            if (lo.isEmpty() || x.compareTo(lo.lastKey()) <= 0) {
                increment(lo, x)
                lowCount++
            } else {
                increment(hi, x)
                highCount++
            }
            balance()
        }

        fun remove(x: Double) {
            if (lo.containsKey(x)) {
                decrement(lo, x)
                lowCount--
            } else {
                decrement(hi, x)
                highCount--
            }
            balance()
        }

        fun median(): Double = when {
            lowCount == 0 -> Double.NaN
            lowCount > highCount -> lo.lastKey()
            else -> lo.lastKey() / 2.0 + hi.firstKey() / 2.0
        }
    }

    /** A fitted box at a chosen trial frequency; not a detection or calibrated statistic. */
    internal data class BlsDiagnosticBox(val periodDays: Double, val epochBtjd: Double,
                                         val durationHours: Double, val depthPpm: Double)

    /** Experimental receipt path: retain the actual fixed-period raw residue and
     * status. One-period SDE is not a ranking statistic. No search/gate changes. */
    internal fun refitFixedBoxScoreForReview(rows: List<RawFitsCadence>, period: Double,
                                              checkActive: () -> Unit): BlsOutput? =
        scanBoxLeastSquares(rows, period, period, fixedTrialOnly = true, checkActive = checkActive)

    internal fun refitFixedBoxForReview(rows: List<RawFitsCadence>, period: Double,
                                         checkActive: () -> Unit): BlsDiagnosticBox? =
        refitFixedBoxScoreForReview(rows, period, checkActive)?.diagnosticBox

    /** Rank by A-only grid power, representing each A frequency cell once; no promotion. */
    internal fun shadowTrialPeriods(top: List<BlsPeriodogramPoint>, baseline: Double): List<Double> {
        if (!baseline.isFinite() || baseline <= 0.0) return emptyList()
        val leading = top.firstOrNull()?.periodDays ?: return emptyList()
        if (!leading.isFinite() || leading <= 0.0) return emptyList()
        val selected = mutableListOf(leading)
        for (point in top.drop(1)) {
            val p = point.periodDays
            if (point.signalResidue <= 0.0 || !point.signalResidue.isFinite() || !p.isFinite() || p <= 0.0) continue
            if (selected.any { abs(1.0 / it - 1.0 / p) * baseline < 1 }) continue
            selected += p
            if (selected.size == 4) break
        }
        return selected.drop(1)
    }

    /**
     * Three separated A-ranked trial regions from the entire evaluated grid,
     * not the top display cells of an oversampled lobe. At most three read-only
     * passes, constant selection memory, first grid index wins exact ties.
     */
    internal fun fullSpectrumShadowTrials(
        count: Int, baseline: Double, dominant: Double,
        periodAt: (Int) -> Double,
        replay: ((Double) -> Unit) -> Unit,
    ): List<Double> {
        if (count < 2 || !baseline.isFinite() || baseline <= 0 ||
            !dominant.isFinite() || dominant <= 0) return emptyList()
        val frequencies = arrayListOf(1.0 / dominant)
        if (!frequencies.first().isFinite()) return emptyList()
        val alternatives = arrayListOf<Double>()
        repeat(3) {
            var selected = -1
            var selectedPower = 0.0
            var index = 0
            replay { power ->
                val i = index++
                check(i < count)
                if (power.isFinite() && power > selectedPower) {
                    val period = periodAt(i)
                    val frequency = 1.0 / period
                    if (period.isFinite() && period > 0.0 && frequency.isFinite() &&
                        frequencies.none { abs(it - frequency) * baseline < 1 }) {
                        selected = i
                        selectedPower = power
                    }
                }
            }
            check(index == count)
            if (selected < 0) return alternatives
            val period = periodAt(selected)
            alternatives += period
            frequencies += 1.0 / period
        }
        return alternatives
    }

    /** Preserve the first three exact greedy picks, then sample the remaining
     * spectrum once per Rayleigh-width cell. A cell winner may collide with a
     * stronger neighbour. This is coverage for review, not a significance test. */
    internal fun adaptiveShadowTrials(
        count: Int, baseline: Double, dominant: Double, periodAt: (Int) -> Double,
        replay: ((Double) -> Unit) -> Unit,
    ): List<Double> {
        val first = fullSpectrumShadowTrials(count, baseline, dominant, periodAt, replay)
        if (first.size < 3) return first
        val chosen = java.util.TreeSet<Double>()
        chosen.add(1.0 / dominant)
        first.forEach { chosen.add(1.0 / it) }
        fun separate(f: Double): Boolean =
            chosen.floor(f)?.let { (f - it) * baseline < 1 } != true &&
                chosen.ceiling(f)?.let { (it - f) * baseline < 1 } != true
        val best = mutableMapOf<Long, Pair<Int,Double>>()
        var index = 0
        replay { power ->
            val i = index++
            check(i < count)
            if (power.isFinite() && power > 0) {
                val f = 1.0 / periodAt(i)
                if (f.isFinite() && f > 0 && separate(f)) {
                    val cell = (f * baseline).toLong()
                    if (power > (best[cell]?.second ?: 0.0)) best[cell] = i to power
                }
            }
        }
        check(index == count)
        val result = first.toMutableList()
        for ((i, _) in best.values.sortedWith(compareByDescending<Pair<Int,Double>> { it.second }.thenBy { it.first })) {
            val p = periodAt(i)
            if (separate(1.0 / p)) {
                result.add(p)
                chosen.add(1.0 / p)
            }
        }
        return result
    }

    internal data class BlsOutput(
        val bestPeriodDays: Double,
        val bestEpochBtjd: Double,
        val transitDepthPpm: Double,
        val transitDurationHours: Double,
        val sde: Double,
        val periodogram: List<BlsPeriodogramPoint>,
        val isSignificant: Boolean,
        val detectionStatus: String,
        val distinctTransitEpochsCount: Int,
        val weightingMode: String,
        val uncensoredSde: Double? = null,
        val maximumSignalResidue: Double? = null,
        val diagnosticBox: BlsDiagnosticBox? = null,
        val shadowRegionTrials: List<Double> = emptyList(),
        // Fixed-trial observation only: number of tested finite positive-information
        // in/out box windows before the sign/depth filter; null on early return
        // or a normal multi-period scan. Zero distinguishes no estimable window.
        val fixedTrialEstimableWindows: Int? = null,
        val fixedTrialNonrepresentableWindows: Int? = null,
    )

    /** Powers and the winning box for one contiguous prefix of the exact global grid. */
    internal data class BlsPrefix(
        val count: Int, val scores: DoubleArray, val bestIndex: Int,
        val bestStartBin: Int, val bestWidthBins: Int, val bestDepth: Double,
    )

    internal data class BlsPeak(val index: Int, val score: Double, val start: Int, val width: Int, val depth: Double)

    /** Scores are retained in original descending-period index order. */
    internal interface BlsSpectrum {
        val count: Int
        val peak: BlsPeak
        fun append(score: Double)
        val recordsWindowCounts: Boolean get() = false
        fun appendWindowCounts(score: Double, finite: Int, nonrepresentable: Int, arithmeticInvalid: Boolean) = append(score)
        fun commit(count: Int, peak: BlsPeak)
        fun replay(accept: (Double) -> Unit)
    }

    internal fun runBoxLeastSquares(
        cadences: List<RawFitsCadence>, minPeriodDays: Double, maxPeriodDays: Double,
        exactGridPoints: Int? = null, checkActive: () -> Unit = {},
    ): BlsOutput = checkNotNull(scanBoxLeastSquares(
        cadences, minPeriodDays, maxPeriodDays, exactGridPoints, checkActive = checkActive
    ))

    /** Return no detection until the whole grid is complete; preserve global SDE. */
    internal fun scanBoxLeastSquares(
        cadences: List<RawFitsCadence>,
        minPeriodDays: Double,
        maxPeriodDays: Double,
        exactGridPoints: Int? = null,
        prefix: BlsPrefix? = null,
        stopExclusive: Int? = null,
        savePrefix: (BlsPrefix) -> Unit = {},
        spectrum: BlsSpectrum? = null,
        onCommit: (Int) -> Unit = {},
        fixedTrialOnly: Boolean = false,
        collectShadowRegions: Boolean = false,
        adaptiveRegions: Boolean = false,
        resolution: HunterBlsResolution = HunterBlsResolution.STANDARD,
        checkActive: () -> Unit = {},
    ): BlsOutput? {
        val n = cadences.size
        if (n < 10 || !minPeriodDays.isFinite() || !maxPeriodDays.isFinite() || minPeriodDays <= 0.0 || (if (fixedTrialOnly) maxPeriodDays != minPeriodDays else maxPeriodDays <= minPeriodDays)) {
            return BlsOutput(0.0, 0.0, 0.0, 0.0, 0.0, emptyList(), false, "NO_SIGNIFICANT_TRANSIT", 0, "UNWEIGHTED_NO_FLUX_ERR")
        }
        if (cadences.any { !it.btjd.isFinite() || !it.detrendedFlux.isFinite() } ||
            (1 until n).any { cadences[it].btjd - cadences[it - 1].btjd < 1e-9 } ||
            !(cadences.last().btjd - cadences.first().btjd).isFinite() ||
            !(1.0 / minPeriodDays).isFinite()) {
            return BlsOutput(0.0, 0.0, 0.0, 0.0, 0.0, emptyList(), false, "INVALID_CADENCES", 0, "INVALID")
        }
        val t0Ref = cadences.first().btjd
        val times = DoubleArray(n) { cadences[it].btjd - t0Ref }
        val baseline = (times.last() - times.first()).coerceAtLeast(0.1)
        val fluxes = DoubleArray(n) { cadences[it].detrendedFlux }
        val hasWeights = cadences.count { it.fluxError != null && it.fluxError.isFinite() && it.fluxError > 0.0 } == n
        val weights = DoubleArray(n) { i ->
            val e = cadences[i].fluxError
            if (hasWeights && e != null && e.isFinite() && e > 0.0) 1.0 / (e * e) else 1.0
        }
        val totalWeight = weights.sum()
        if (!totalWeight.isFinite() || totalWeight <= 0.0 || weights.any { !it.isFinite() || it <= 0.0 }) {
            return BlsOutput(0.0, 0.0, 0.0, 0.0, 0.0, emptyList(), false, "INVALID_NOISE_WEIGHTS", 0, "INVALID")
        }
        val meanFlux = (0 until n).sumOf { weights[it] * fluxes[it] } / totalWeight
        if (!meanFlux.isFinite() || !((cadences.last().btjd - t0Ref) / minPeriodDays).isFinite()) {
            return BlsOutput(0.0, 0.0, 0.0, 0.0, 0.0, emptyList(), false, "INVALID_NUMERIC_RANGE", 0, "INVALID")
        }
        val centered = DoubleArray(n) { fluxes[it] - meanFlux }
        if (centered.any { !it.isFinite() }) {
            return BlsOutput(0.0, 0.0, 0.0, 0.0, 0.0, emptyList(), false, "INVALID_NUMERIC_RANGE", 0, "INVALID")
        }

        // SYN-076: Flat light curve guard — never fabricate a period/duration on constant flux
        val fluxSpread = (fluxes.maxOrNull() ?: 0.0) - (fluxes.minOrNull() ?: 0.0)
        if (fluxSpread <= 1e-9) {
            return BlsOutput(
                bestPeriodDays = 0.0,
                bestEpochBtjd = 0.0,
                transitDepthPpm = 0.0,
                transitDurationHours = 0.0,
                sde = 0.0,
                periodogram = emptyList(),
                isSignificant = false,
                detectionStatus = "NO_SIGNIFICANT_TRANSIT",
                distinctTransitEpochsCount = 0,
                weightingMode = if (hasWeights) "WEIGHTED_FLUX_ERR" else "UNWEIGHTED_NO_FLUX_ERR"
            )
        }

        // Multiplication by the (fixed) cadence weight is independent of the trial
        // period. Reuse this array after checking centered flux; the same IEEE
        // multiplication was previously performed for every cadence at every trial.
        for (i in 0 until n) centered[i] *= weights[i]

        // SYN-075: logarithmic spacing limits accumulated timing drift across a sector.
        // The mobile cap can reduce resolution on long or unusually broad searches.
        val nBins = resolution.phaseBins
        val minWidthBins = 1
        val maxWidthBins = resolution.maxWidthBins
        val logSpan = ln(maxPeriodDays) - ln(minPeriodDays)
        require(!fixedTrialOnly || (exactGridPoints == null && prefix == null && stopExclusive == null && spectrum == null))
        val nPeriods = if (fixedTrialOnly) 1 else exactGridPoints?.also {
            require(it >= 2 && (spectrum != null || it <= 65536))
        } ?: (ceil(logSpan * baseline / 0.025) + 1.0).coerceIn(220.0, 4096.0).toInt()
        val logStep = if (fixedTrialOnly) 0.0 else logSpan / (nPeriods - 1)

        val binWeightSum = DoubleArray(nBins)
        val binWeightedFluxSum = DoubleArray(nBins)
        val binCount = IntArray(nBins)
        val srValues = DoubleArray(if (spectrum == null) nPeriods else 0)
        fun periodAt(index: Int): Double = when (index) {
            0 -> maxPeriodDays
            nPeriods - 1 -> minPeriodDays
            else -> maxPeriodDays * kotlin.math.exp(-index * logStep)
        }
        require(spectrum == null || prefix == null)
        require(resolution == HunterBlsResolution.STANDARD || prefix == null) {
            "Legacy in-memory BLS prefix is incompatible with review resolution"
        }
        val start = spectrum?.count ?: prefix?.count ?: 0
        val stop = stopExclusive ?: nPeriods
        require(start in 0..nPeriods && stop in start..nPeriods)
        if (prefix != null) {
            require(prefix.scores.size >= start && prefix.bestIndex in -1 until start)
            prefix.scores.copyInto(srValues, endIndex = start)
        }
        var bestIndex = spectrum?.peak?.index ?: prefix?.bestIndex ?: -1
        var bestSr = spectrum?.peak?.score ?: if (bestIndex >= 0) srValues[bestIndex] else 0.0
        var bestPeriod = if (bestIndex >= 0) periodAt(bestIndex) else 0.0
        var bestStartBin = spectrum?.peak?.start ?: prefix?.bestStartBin ?: 0
        var bestWidthBins = spectrum?.peak?.width ?: prefix?.bestWidthBins ?: 1
        var bestDepthFrac = spectrum?.peak?.depth ?: prefix?.bestDepth ?: 0.0
        var fixedEstimableWindows = 0
        var fixedNonrepresentableWindows = 0
        val recordWindowCounts = spectrum?.recordsWindowCounts == true

        for (pIdx in start until stop) {
            if ((pIdx and 63) == 0) checkActive()
            val period = periodAt(pIdx)
            val freq = 1.0 / period
            var periodFiniteWindows = 0
            var periodNonrepresentableWindows = 0
            var periodArithmeticInvalid = false

            binWeightSum.fill(0.0)
            binWeightedFluxSum.fill(0.0)
            binCount.fill(0)

            for (i in 0 until n) {
                // All admitted times are nonnegative offsets from the first
                // cadence and freq is positive. For finite cycles this is the
                // exact fractional part, identical to remainder by 1.0; floor
                // avoids a general floating-point remainder on every cadence.
                val cycles = times[i] * freq
                val ph = cycles - floor(cycles)
                if (recordWindowCounts && (!cycles.isFinite() || !ph.isFinite())) periodArithmeticInvalid = true
                val b = (ph * nBins).toInt().coerceIn(0, nBins - 1)
                binWeightSum[b] += weights[i]
                binWeightedFluxSum[b] += centered[i]
                binCount[b]++
            }

            var periodBestSr = 0.0
            var periodBestStart = 0
            var periodBestWidth = 1
            var periodBestDepth = 0.0

            for (start in 0 until nBins) {
                var sSum = 0.0
                var rWeight = 0.0
                var rCnt = 0
                for (w in 1..maxWidthBins) {
                    val b = (start + w - 1) and (nBins - 1)
                    sSum += binWeightedFluxSum[b]
                    rWeight += binWeightSum[b]
                    rCnt += binCount[b]
                    // Count is monotone as this box grows. Once the outside
                    // baseline fails its original minimum count, every larger
                    // width fails it too. Empty extensions have identical
                    // membership/score, and strict first-maximum ties retain
                    // the earlier width. No distinct trial is discarded.
                    if (rCnt >= n - 4) break
                    if (binCount[b] == 0 || w < minWidthBins || rCnt < 4) continue
                    // Count existing fixed-trial windows for receipt semantics
                    // before the sign filter. No change to score, tie or gates.
                    if (fixedTrialOnly || recordWindowCounts) {
                        val fraction = rWeight / totalWeight
                        if (fraction.isFinite() && fraction > 1e-6 && fraction < 1.0 - 1e-6) {
                            val normalized = sSum / totalWeight
                            val statistic = sqrt((normalized * normalized) / (fraction * (1.0 - fraction)))
                            val finite = sSum.isFinite() && statistic.isFinite()
                            if (fixedTrialOnly) {
                                if (finite) fixedEstimableWindows++ else fixedNonrepresentableWindows++
                            }
                            if (recordWindowCounts) {
                                if (finite) periodFiniteWindows++ else periodNonrepresentableWindows++
                            }
                        } else if (recordWindowCounts && !fraction.isFinite()) periodArithmeticInvalid = true
                    }
                    if (sSum >= 0.0) continue
                    val rFrac = rWeight / totalWeight
                    if (rFrac <= 1e-6 || rFrac >= 1.0 - 1e-6) continue
                    val sNorm = sSum / totalWeight
                    val sr = sqrt((sNorm * sNorm) / (rFrac * (1.0 - rFrac)))
                    if (sr.isFinite() && sr > periodBestSr) {
                        val inMean = sSum / rWeight
                        val outMean = -sSum / (totalWeight - rWeight)
                        val refFlux = 1.0 + meanFlux + outMean
                        val depth = (outMean - inMean) / refFlux
                        if (recordWindowCounts && (!inMean.isFinite() || !outMean.isFinite() ||
                                !refFlux.isFinite() || !depth.isFinite())) periodArithmeticInvalid = true
                        if (refFlux <= 0.0 || !depth.isFinite() || depth <= 0.0 || depth >= 1.0) continue
                        periodBestSr = sr
                        periodBestStart = start
                        periodBestWidth = w
                        periodBestDepth = depth
                    }
                }
            }

            if (spectrum == null) srValues[pIdx] = periodBestSr
            else if (recordWindowCounts) spectrum.appendWindowCounts(periodBestSr,periodFiniteWindows,
                periodNonrepresentableWindows,periodArithmeticInvalid)
            else spectrum.append(periodBestSr)
            if (periodBestSr > bestSr) {
                bestSr = periodBestSr
                bestIndex = pIdx
                bestPeriod = period
                bestStartBin = periodBestStart
                bestWidthBins = periodBestWidth
                bestDepthFrac = periodBestDepth
            }
            if ((pIdx + 1) % 256 == 0 || pIdx + 1 == stop) {
                if (spectrum != null) {
                    spectrum.commit(pIdx + 1, BlsPeak(bestIndex, bestSr, bestStartBin, bestWidthBins, bestDepthFrac))
                    onCommit(pIdx + 1)
                } else if (stopExclusive != null) savePrefix(
                    BlsPrefix(pIdx + 1, srValues, bestIndex, bestStartBin, bestWidthBins, bestDepthFrac)
                )
            }
        }
        if (stop != nPeriods) return null

        if (spectrum != null) check(spectrum.count == nPeriods)
        fun replay(accept: (Double) -> Unit) {
            var index = 0
            val checked: (Double) -> Unit = { score ->
                if ((index++ and 1023) == 0) checkActive()
                accept(score)
            }
            if (spectrum != null) spectrum.replay(checked) else srValues.forEach(checked)
            check(index == nPeriods)
        }
        // Identical order as DoubleArray.average and the original variance pass.
        var sum = 0.0
        replay { sum += it }
        val srMean = sum / nPeriods
        var variance = 0.0
        val top = ArrayList<BlsPeriodogramPoint>(12)
        var scoreIndex = 0
        replay { score ->
            val deviation = score - srMean
            variance += deviation * deviation
            val insert = top.indexOfFirst { score > it.signalResidue }.let { if (it < 0) top.size else it }
            if (insert < 12) {
                if (top.size == 12) top.removeAt(11)
                top.add(insert, BlsPeriodogramPoint(periodAt(scoreIndex), score))
            }
            scoreIndex++
        }
        val srVar = variance / nPeriods
        val srStd = sqrt(srVar)
        val sde = if (srStd > 1e-12 && bestSr > srMean) ((bestSr - srMean) / srStd) else 0.0

        val midBinPhase = ((bestStartBin + bestWidthBins * 0.5) / nBins.toDouble()) % 1.0
        val bestEpochBtjd = if (bestPeriod > 0.0) t0Ref + midBinPhase * bestPeriod else 0.0
        val durationHours = if (bestPeriod > 0.0) (bestWidthBins.toDouble() / nBins.toDouble()) * bestPeriod * 24.0 else 0.0

        // SYN-077 / SYN-207: verify the winning box against its own out-of-event baseline.
        val distinctEpochs = supportedEpochs(cadences, bestEpochBtjd, bestPeriod, durationHours, bestDepthFrac)

        val isSignificant = !fixedTrialOnly && bestEpochBtjd.isFinite() && durationHours.isFinite() && sde.isFinite() && bestSr > 0.0 && bestDepthFrac > 1e-6 && sde >= 3.0 && distinctEpochs >= 2
        val status = when {
            !isSignificant && distinctEpochs == 1 && bestDepthFrac > 1e-6 && sde >= 3.0 -> "SINGLE_EVENT_ONLY"
            isSignificant -> "SIGNIFICANT_TRANSIT"
            else -> "NO_SIGNIFICANT_TRANSIT"
        }

        return BlsOutput(
            bestPeriodDays = if (isSignificant) bestPeriod else 0.0,
            bestEpochBtjd = if (isSignificant) bestEpochBtjd else 0.0,
            transitDepthPpm = if (isSignificant) bestDepthFrac * 1_000_000.0 else 0.0,
            transitDurationHours = if (isSignificant) durationHours else 0.0,
            sde = if (isSignificant) sde else 0.0,
            periodogram = top,
            isSignificant = isSignificant,
            detectionStatus = status,
            distinctTransitEpochsCount = distinctEpochs,
            weightingMode = if (hasWeights) "WEIGHTED_FLUX_ERR" else "UNWEIGHTED_NO_FLUX_ERR",
            uncensoredSde = sde.takeIf { it.isFinite() },
            maximumSignalResidue = bestSr.takeIf { it.isFinite() },
            // Keep the measured winning trial for review even when the science gate rejects
            // automatic promotion. The public fitted ephemeris above remains censored.
            diagnosticBox = if (bestSr.isFinite() && bestSr > 0.0 && bestPeriod.isFinite() && bestPeriod > 0.0 &&
                durationHours.isFinite() && durationHours > 0 &&
                bestEpochBtjd.isFinite() && bestDepthFrac.isFinite() && bestDepthFrac in 0.0..1.0 && bestDepthFrac > 0.0)
                BlsDiagnosticBox(bestPeriod,bestEpochBtjd,durationHours,bestDepthFrac*1e6) else null,
            shadowRegionTrials = if (collectShadowRegions && !fixedTrialOnly && bestSr > 0.0)
                if (adaptiveRegions) adaptiveShadowTrials(nPeriods, baseline, bestPeriod, ::periodAt, ::replay)
                else fullSpectrumShadowTrials(nPeriods, baseline, bestPeriod, ::periodAt, ::replay)
            else emptyList(),
            fixedTrialEstimableWindows = if (fixedTrialOnly) fixedEstimableWindows else null,
            fixedTrialNonrepresentableWindows = if (fixedTrialOnly) fixedNonrepresentableWindows else null,
        )
    }

    internal fun searchMaskedPeaks(
        cadences: List<RawFitsCadence>, bls: BlsOutput, minPeriodDays: Double,
        maxPeriodDays: Double, checkActive: () -> Unit
    ): List<ResidualBlsPeak> = searchMaskedPeaksAudited(cadences, bls, minPeriodDays, maxPeriodDays, {}, checkActive)

    internal fun searchMaskedPeaksAudited(
        cadences: List<RawFitsCadence>, bls: BlsOutput, minPeriodDays: Double,
        maxPeriodDays: Double, onTrial: (BlsOutput) -> Unit, checkActive: () -> Unit
    ): List<ResidualBlsPeak> {
        val residuals = mutableListOf<ResidualBlsPeak>()
        var previous = bls
        var retained = cadences
        for (pass in 2..3) {
            checkActive()
            if (!previous.isSignificant) break
            val next = afterTransitMask(retained, previous)
            if (next.size < 40 || next.size >= retained.size) break
            retained = next
            val baseline = retained.last().btjd - retained.first().btjd
            previous = runBoxLeastSquares(retained, minPeriodDays.coerceAtLeast(0.35),
                min(maxPeriodDays, baseline*0.9), checkActive = checkActive)
            onTrial(previous)
            if (!previous.isSignificant) break
            // Reject identical event trains only. A close period can have a distinct phase.
            val trains = listOf(bls.bestPeriodDays to bls.bestEpochBtjd) +
                residuals.map { it.periodDays to it.epochBtjd }
            if (trains.any { (p, t) ->
                p == previous.bestPeriodDays &&
                    abs(Math.IEEEremainder(previous.bestEpochBtjd - t, p)) <=
                    8 * Math.ulp(max(abs(t), abs(previous.bestEpochBtjd)))
            }) break
            residuals += ResidualBlsPeak(pass, retained.size, previous.bestPeriodDays,
                previous.bestEpochBtjd, previous.transitDurationHours, previous.sde,
                previous.distinctTransitEpochsCount)
        }
        return residuals
    }

    internal fun afterTransitMask(rows: List<RawFitsCadence>, peak: BlsOutput): List<RawFitsCadence> {
        val period = peak.bestPeriodDays
        val halfWidth = peak.transitDurationHours / 48.0
        if (!peak.isSignificant || !period.isFinite() || period <= 0 ||
            !peak.bestEpochBtjd.isFinite() || !halfWidth.isFinite() || halfWidth <= 0 ||
            2*halfWidth >= period) return emptyList()
        return rows.filter { row ->
            val t = row.btjd - peak.bestEpochBtjd
            abs(t - period * kotlin.math.round(t / period)) > halfWidth
        }
    }

    internal data class OddEvenSecondaryStats(
        val oddDepthPpm: Double?,
        val evenDepthPpm: Double?,
        val oddEvenSigmaDiff: Double?,
        val secondaryDepthPpm: Double?,
        val secondarySnr: Double?,
        val secondaryErrorPpm: Double? = null
    )

    /** Raw operands from the original morphology evaluation, not a significance or FAP. */
    internal data class MorphologyGroupOperands(
        val groups:Int,val rows:Int,val eligibleEvents:Int,val eligibleRows:Int,
        val average:Double?=null,val scatter:Double?=null,val propagated:Double?=null,
        val drop:Double?=null,val error2:Double?=null,val estimable:Boolean=false
    )
    internal data class MorphologyOperands(
        val status:String,val inputRows:Int,val orderedRows:Int?=null,
        val primaryRows:Int?=null,val secondaryRows:Int?=null,val outsideRows:Int?=null,
        val baseline:Double?=null,val reference:Double?=null,val variance:Double?=null,
        val cadence:Double?=null,val cross:Double?=null,val power:Double?=null,
        val adjacentPairs:Int?=null,val rho:Double?=null,val inflation:Double?=null,
        val outsideMeanVariance:Double?=null,
        val odd:MorphologyGroupOperands?=null,val even:MorphologyGroupOperands?=null,
        val secondary:MorphologyGroupOperands?=null
    )

    internal fun computeOddEvenAndSecondary(
        cadences: List<RawFitsCadence>,
        periodDays: Double,
        epochBtjd: Double,
        durationHours: Double
    ): OddEvenSecondaryStats = computeOddEvenAndSecondary(cadences,periodDays,epochBtjd,durationHours,null)

    internal fun computeOddEvenAndSecondary(
        cadences:List<RawFitsCadence>, periodDays:Double, epochBtjd:Double, durationHours:Double,
        retain:((MorphologyOperands)->Unit)?
    ): OddEvenSecondaryStats {
        val missing = OddEvenSecondaryStats(null, null, null, null, null)
        if (periodDays <= 0.0 || cadences.size < 20) {
            retain?.invoke(MorphologyOperands("INSUFFICIENT_INPUT_OR_NONPOSITIVE_PERIOD",cadences.size))
            return missing
        }
        val half = durationHours / (48.0 * periodDays)
        if (!half.isFinite() || half <= 0.0 || half >= 0.25 || !epochBtjd.isFinite()) {
            retain?.invoke(MorphologyOperands("INVALID_GEOMETRY",cadences.size))
            return missing
        }
        val primary = mutableMapOf<Long, MutableList<RawFitsCadence>>()
        val secondary = mutableMapOf<Long, MutableList<RawFitsCadence>>()
        val outside = mutableListOf<RawFitsCadence>()
        val ordered = cadences.filter { it.btjd.isFinite() && it.detrendedFlux.isFinite() }
            .distinctBy { it.btjd }.sortedBy { it.btjd }
        for (row in ordered) {
            val cycle = (row.btjd - epochBtjd) / periodDays
            if (!cycle.isFinite() || abs(cycle) >= 4503599627370496.0) {
                retain?.invoke(MorphologyOperands("INVALID_CYCLE_PARTITION_INCOMPLETE",cadences.size,ordered.size))
                return missing
            }
            val k = floor(cycle + 0.5).toLong()
            val j = floor(cycle).toLong()
            val phase = cycle - k
            val secondaryPhase = cycle - j - 0.5
            when {
                phase >= -half && phase < half -> primary.getOrPut(k) { mutableListOf() }.add(row)
                secondaryPhase >= -half && secondaryPhase < half -> secondary.getOrPut(j) { mutableListOf() }.add(row)
                else -> outside.add(row)
            }
        }
        fun partition(status:String,baseline:Double?=null,ref:Double?=null,variance:Double?=null) =
            MorphologyOperands(status,cadences.size,ordered.size,primary.values.sumOf { it.size },
                secondary.values.sumOf { it.size },outside.size,baseline,ref,variance)
        if (outside.size < 10) {
            if(retain!=null)retain(partition("INSUFFICIENT_OUTSIDE_ROWS"))
            return missing
        }
        val baseline = outside.map { it.detrendedFlux }.average()
        val ref = 1.0 + baseline
        if (!ref.isFinite() || ref <= 0.0) {
            if(retain!=null)retain(partition("INVALID_REFERENCE",baseline,ref))
            return missing
        }
        val variance = outside.sumOf { (it.detrendedFlux - baseline) * (it.detrendedFlux - baseline) } / (outside.size - 1)
        if (!variance.isFinite()) {
            if(retain!=null)retain(partition("INVALID_VARIANCE",baseline,ref,variance))
            return missing
        }
        // SYN-078: avoid estimating correlation across gaps or excluded events.
        val gaps = ordered.zipWithNext { x, y -> y.btjd - x.btjd }.sorted()
        val cadence = gaps[gaps.size / 2]
        var cross = 0.0
        var power = 0.0
        var adjacentPairs=0
        for (i in 1 until outside.size) {
            if (outside[i].btjd - outside[i-1].btjd > 1.5 * cadence) continue
            val x = outside[i-1].detrendedFlux - baseline
            val y = outside[i].detrendedFlux - baseline
            cross += 2.0 * x * y
            power += x*x + y*y
            if(retain!=null)adjacentPairs++
        }
        val rho = if (power > 0.0) (cross / power).coerceIn(0.0, 0.9) else 0.0
        val inflation = (1.0 + rho) / (1.0 - rho)
        fun meanVariance(rows: List<RawFitsCadence>): Double = rows.sumOf {
            val e = it.fluxError?.takeIf { v -> v.isFinite() && v > 0.0 } ?: 0.0
            max(variance, e * e)
        } * inflation / rows.size / rows.size
        data class Estimate(val drop: Double, val error2: Double)
        val evidence=if(retain!=null)linkedMapOf<String,MorphologyGroupOperands>() else null
        fun estimate(groups:Collection<List<RawFitsCadence>>,tag:String): Estimate? {
            val events = groups.filter { it.size >= 2 }
            if (events.size < 2) {
                if(evidence!=null)evidence[tag]=MorphologyGroupOperands(groups.size,groups.sumOf{it.size},
                    events.size,events.sumOf{it.size})
                return null
            }
            val means = events.map { rows -> rows.map { it.detrendedFlux }.average() }
            val avg = means.average()
            val scatter = means.sumOf { (it - avg) * (it - avg) } / (events.size - 1) / events.size
            val propagated = events.sumOf { meanVariance(it) } / events.size / events.size
            val error2 = max(scatter, propagated)
            val result=if (avg.isFinite() && error2.isFinite() && error2 > 0.0) Estimate(baseline - avg, error2) else null
            if(evidence!=null)evidence[tag]=MorphologyGroupOperands(groups.size,groups.sumOf{it.size},
                events.size,events.sumOf{it.size},avg,scatter,propagated,baseline-avg,error2,result!=null)
            return result
        }
        val odd = estimate(primary.filterKeys { it % 2L != 0L }.values,"ODD")
        val even = estimate(primary.filterKeys { it % 2L == 0L }.values,"EVEN")
        val sec = estimate(secondary.values,"SECONDARY")
        fun ppm(e: Estimate?) = e?.let { it.drop.coerceAtLeast(0.0) / ref * 1e6 }
            ?.takeIf { it.isFinite() && it < 1e6 }
        val oddDepth = ppm(odd)
        val evenDepth = ppm(even)
        val oddEvenSigma = if (odd != null && even != null && oddDepth != null && evenDepth != null)
            abs(odd.drop - even.drop) / sqrt(odd.error2 + even.error2) else null
        val secDepth = ppm(sec)
        val outsideMeanVariance = if (sec != null && secDepth != null) meanVariance(outside) else null
        val secSnr = if (sec != null && secDepth != null && outsideMeanVariance != null)
            sec.drop.coerceAtLeast(0.0) / sqrt(sec.error2 + outsideMeanVariance) else null

        if(retain!=null)retain(partition("PARTITION_AND_ESTIMATES_RETURNED",baseline,ref,variance).copy(
            cadence=cadence,cross=cross,power=power,adjacentPairs=adjacentPairs,rho=rho,inflation=inflation,
            outsideMeanVariance=outsideMeanVariance,odd=checkNotNull(evidence?.get("ODD")),
            even=checkNotNull(evidence?.get("EVEN")),secondary=checkNotNull(evidence?.get("SECONDARY"))))
        return OddEvenSecondaryStats(
            oddDepthPpm = oddDepth,
            evenDepthPpm = evenDepth,
            oddEvenSigmaDiff = oddEvenSigma,
            secondaryDepthPpm = secDepth,
            secondarySnr = secSnr,
            secondaryErrorPpm = if (sec != null && secDepth != null && outsideMeanVariance != null)
                (sqrt(sec.error2 + outsideMeanVariance) / ref * 1e6).takeIf { it.isFinite() && it > 0.0 } else null
        )
    }

    internal fun buildPhaseFoldedCurve(
        cadences: List<RawFitsCadence>,
        periodDays: Double,
        epochBtjd: Double,
        durationHours: Double,
        depthFrac: Double
    ): List<MastPhotometryPoint> {
        val bins = 120
        val sums = DoubleArray(bins)
        val counts = IntArray(bins)
        val modelSums = DoubleArray(bins)
        val halfDurPhase = durationHours / (48.0 * periodDays)

        for (c in cadences) {
            val cycleFloat = (c.btjd - epochBtjd) / periodDays
            var phase = cycleFloat - floor(cycleFloat + 0.5) // [-0.5 .. +0.5]
            phase = phase.coerceIn(-0.4999, 0.4999)
            val idx = ((phase + 0.5) * bins).toInt().coerceIn(0, bins - 1)
            // Detrending already computes flux / median - 1; both display series are residuals.
            sums[idx] += c.detrendedFlux
            if (abs(phase) <= halfDurPhase) modelSums[idx] -= depthFrac
            counts[idx]++
        }

        val points = mutableListOf<MastPhotometryPoint>()
        for (b in 0 until bins) {
            if (counts[b] == 0) continue
            val ph = ((b + 0.5) / bins.toDouble()) - 0.5
            val flux = sums[b] / counts[b].toDouble()
            val model = modelSums[b] / counts[b]
            points.add(MastPhotometryPoint(phase = ph, detrendedFlux = flux, modelFlux = model))
        }
        return points
    }
}

/** Actual screening operands, not a significance or calibrated probability. */
internal data class HunterGateWindowMeasurement(
    val cycle: Long, val rows: Int, val hits: Int, val baseline: Double,
    val noise: Double, val amplitude: Double, val rho: Double,
    val deficit: Double, val variance: Double, val inflation: Double, val supported: Boolean,
)

internal fun supportedEpochs(rows: List<RawFitsCadence>, epoch: Double, period: Double,
                             hours: Double, depth: Double): Int =
    supportedEpochs(rows,epoch,period,hours,depth,null)

internal fun supportedEpochs(rows: List<RawFitsCadence>, epoch: Double, period: Double,
                             hours: Double, depth: Double,
                             retain: ((HunterGateWindowMeasurement) -> Unit)?): Int {
    if (!period.isFinite() || period <= 0.0 || !epoch.isFinite() ||
        !hours.isFinite() || hours <= 0.0 || hours >= 24.0 * period ||
        !depth.isFinite() || depth <= 0.0 || depth >= 1.0) return 0
    val outside = mutableListOf<Double>()
    val inside = mutableListOf<Pair<Long, RawFitsCadence>>()
    val seen = hashSetOf<Double>()
    for (row in rows) {
        if (!row.btjd.isFinite() || !row.detrendedFlux.isFinite() || !seen.add(row.btjd)) continue
        val cycles = (row.btjd - epoch) / period
        if (!cycles.isFinite() || abs(cycles) >= 4503599627370496.0) continue
        val k = floor(cycles + 0.5).toLong()
        val offset = cycles - k
        val half = hours / (48.0 * period)
        if (offset >= -half && offset < half) inside.add(k to row) else outside.add(row.detrendedFlux)
    }
    if (outside.size < 5 || inside.size < 2) return 0
    val base = outside.sorted()[outside.size / 2]
    val noise = 1.4826 * outside.map { abs(it - base) }.sorted()[outside.size / 2]
    val amplitude = depth * (1.0 + base)
    if (!amplitude.isFinite() || amplitude <= 0.0) return 0
    // Estimate lag-one correlation outside the winning box. Ignore gaps and
    // clip outliers. This is a screening heuristic, not a false-alarm probability.
    val inTimes = inside.mapTo(hashSetOf<Double>()) { it.second.btjd }
    val ordered = rows.filter { it.btjd in seen && it.detrendedFlux.isFinite() }
        .distinctBy { it.btjd }.sortedBy { it.btjd }
    val steps = ordered.zipWithNext { a, b -> b.btjd - a.btjd }.sorted()
    val mid = steps.size / 2
    val gap = steps[mid] + steps[(steps.size - 1) / 2]
    var cross = 0.0
    var power = 0.0
    var pairs = 0
    for (i in 1 until ordered.size) {
        val a = ordered[i - 1]
        val b = ordered[i]
        if (a.btjd in inTimes || b.btjd in inTimes || b.btjd - a.btjd > gap) continue
        val x = (a.detrendedFlux - base).coerceIn(-4 * noise, 4 * noise)
        val y = (b.detrendedFlux - base).coerceIn(-4 * noise, 4 * noise)
        cross += 2 * x * y
        power += x * x + y * y
        pairs++
    }
    val rho = if (pairs >= 20 && power > 0) (cross / power).coerceIn(0.0, 1.0) else 0.0
    return inside.groupBy({ it.first }, { it.second }).entries.count { (cycle,event) ->
        var hits = 0
        var deficit = 0.0
        var variance = 0.0
        for (row in event) {
            val sigma = row.fluxError?.takeIf { it.isFinite() && it > 0.0 } ?: noise
            val drop = base - row.detrendedFlux
            if (drop >= maxOf(2.0 * sigma, 0.25 * amplitude)) hits++
            deficit += drop
            val error = maxOf(sigma, noise)
            variance += error * error
        }
        // AR(1) approximation for the variance of a sum of consecutive samples.
        var inflation = 1.0
        var correlation = rho
        for (lag in 1 until event.size) {
            inflation += 2.0 * (1.0 - lag.toDouble() / event.size) * correlation
            correlation *= rho
        }
        val supported = hits >= 2 && deficit.isFinite() && deficit > 0.0 &&
            deficit >= 3.0 * sqrt(variance * inflation)
        retain?.invoke(HunterGateWindowMeasurement(cycle,event.size,hits,base,noise,amplitude,rho,
            deficit,variance,inflation,supported))
        supported
    }
}


// FITS 32-bit one's-complement checksum over the complete padded HDU.
internal fun validFitsChecksum(bytes: ByteArray, start: Int, end: Int): Boolean {
    val data = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
    return validFitsChecksum(bytes.size, start, end, {}, data::getInt)
}

private inline fun validFitsChecksum(
    size: Int, start: Int, end: Int, checkActive: () -> Unit, readInt: (Int) -> Int,
): Boolean {
    if (start < 0 || end > size || end <= start || (end - start) % 2880 != 0) return false
    var sum = 0L
    for (i in start until end step 4) {
        if (((i - start) and 65_535) == 0) checkActive()
        sum += (readInt(i).toLong() and 0xffffffffL)
        sum = (sum and 0xffffffffL) + (sum ushr 32)
    }
    return sum == 0xffffffffL
}

// Some SPOC products split a long comment onto CONTINUE with an empty value.
// Only drop '&' when the immediately following card explicitly closes the string.
internal fun tessCardValue(card: String, bytes: ByteArray, next: Int): String =
    tessCardValue(card, bytes.size, next) { String(bytes, it, 80, Charsets.US_ASCII) }

private inline fun tessCardValue(
    card: String, size: Int, next: Int, readCard: (Int) -> String,
): String {
    val value = card.substring(10).substringBefore(" /").trim().trim('\'').trim()
    if (!value.endsWith('&') || !card.substring(10).trimStart().startsWith("'") ||
        next < 0 || next > size - 80) return value
    val more = readCard(next)
    return if (more.startsWith("CONTINUE  ") && more.substring(10).substringBefore('/').trim() == "''")
        value.dropLast(1).trimEnd() else value
}

internal fun tessCadenceSeconds(raw: String?, daysPerUnit: Double): Double? =
    raw?.trim()?.replace('D', 'E')?.replace('d', 'e')?.toDoubleOrNull()
        ?.let { it * daysPerUnit * 86400.0 }?.takeIf { it.isFinite() && it > 0 }

internal fun matchesTessCadence(seconds: Double?, requested: Int): Boolean =
    requested > 0 && seconds != null && kotlin.math.abs(seconds - requested) < 0.5

internal fun tessSectorRange(label: String): IntRange? {
    val match = Regex("""(?i)(?:sector|s)?\s*([0-9]+)(?:\s*-\s*s?([0-9]+))?""")
        .matchEntire(label.trim()) ?: return null
    val first = match.groupValues[1].toIntOrNull() ?: return null
    val last = match.groups[2]?.let { it.value.toIntOrNull() ?: return null } ?: first
    return if (first > 0 && last >= first) first..last else null
}

internal fun singleTessSector(label: String): Int? =
    tessSectorRange(label)?.let { if (it.first == it.last) it.first else null }

internal data class TessClock(val reference: Double, val scale: Double, val offset: Double) {
    fun btjd(raw: Double) = raw * scale + offset
}

internal fun tessClock(h: Map<String, String>, unit: String): TessClock? {
    fun number(k: String, default: Double? = null): Double? {
        val raw = h[k] ?: return default
        return raw.replace('D','E').replace('d','e').toDoubleOrNull()?.takeIf { it.isFinite() }
    }
    fun scaleOf(u: String) = when (u.trim().lowercase()) {
        "d", "day", "days" -> 1.0
        "s", "sec", "second", "seconds" -> 1.0 / 86400.0
        "h", "hour", "hours" -> 1.0 / 24.0
        else -> null
    }
    if (h["TIMESYS"]?.uppercase() != "TDB") return null
    if (h["TIMEREF"]?.uppercase()?.let { it !in setOf("SOLARSYSTEM", "BARYCENTER") } == true) return null
    val ref = number("BJDREFI") ?: return null
    val fraction = number("BJDREFF", 0.0) ?: return null
    val zero = number("TIMEZERO", 0.0) ?: return null
    if (number("TIMEOFFS", 0.0) != 0.0) return null
    // TIME is used as the cadence midpoint. SPOC and supported TESS light curves
    // publish midpoint timestamps; reject an explicit different sample location
    // unless its exposure/bin geometry receives a validated conversion.
    if (number("TIMEPIXR", 0.5) != 0.5) return null
    val namedBtjd = unit.lowercase().filterNot { it.isWhitespace() } in
        setOf("bjd-2457000,days", "bjd-2457000,day", "btjd")
    if (namedBtjd && (ref != 2457000.0 || fraction != 0.0)) return null
    val scale = if (namedBtjd) 1.0 else scaleOf(unit) ?: return null
    if ("TIMEUNIT" in h && scaleOf(h.getValue("TIMEUNIT")) != scale) return null
    val offset = (ref - 2457000.0) + fraction + zero * scale
    return if (offset.isFinite()) TessClock(ref, scale, offset) else null
}

internal fun tessLightCurveColumnClock(h: Map<String, String>, n: Int, unit: String, isQlpLightCurve: Boolean = false): TessClock? {
    // FITS time WCS lets a table column override the HDU scale and reference position.
    // This direct scalar TIME reader cannot invert a full table coordinate transform.
    val columnScale = h["TCTYP$n"]?.uppercase()
    if (columnScale != null && columnScale !in setOf("TDB", "TIME")) return null
    val position = (h["TRPOS$n"] ?: h["TREFPOS"])?.uppercase()
    if (position != null && position !in setOf("BARYCENTER", "BARYCENT")) return null
    val namedBjd = unit.lowercase().filterNot { it.isWhitespace() } in
        setOf("bjd-2457000,days", "bjd-2457000,day", "btjd")
    if (position == null && h["TIMEREF"] == null && !namedBjd) return null
    if (listOf("TCRVL", "TCRPX", "TCDLT", "TCUNI").any { "$it$n" in h }) return null
    if (listOf("JDREF", "JDREFI", "JDREFF", "MJDREF", "MJDREFI", "MJDREFF", "DATEREF").any { it in h }) return null
    // Keep the HDU reference epoch on TDB as well; this subset does not
    // convert a reference epoch declared on a different global time scale.
    val clock = h
    // Actual legacy MIT QLP headers use BJDREFR for the documented fraction. Interpret
    // only this provenance-scoped alias and reject conflicts, never silently assume zero.
    val qlpFraction = h["BJDREFR"]?.let { raw ->
        if (!isQlpLightCurve) return null
        fun parse(x: String) = x.replace('D', 'E').replace('d', 'e').toDoubleOrNull()?.takeIf { it.isFinite() }
        val value = parse(raw) ?: return null
        if (h["BJDREFF"]?.let { parse(it) != value } == true) return null
        raw
    }
    return tessClock(if (qlpFraction == null) clock else clock + ("BJDREFF" to qlpFraction), unit)
}

internal enum class TessFluxUnit { ELECTRONS_PER_SECOND, ELECTRONS, RELATIVE_FLUX }

internal fun tessFluxUnit(text: String?): TessFluxUnit? = when (
    text?.trim()?.lowercase()?.replace("−", "-")?.filterNot { it.isWhitespace() }
) {
    "e-/s", "electron/s", "electrons/s", "e-s^-1", "electronss^-1" -> TessFluxUnit.ELECTRONS_PER_SECOND
    "e-", "electron", "electrons" -> TessFluxUnit.ELECTRONS
    "1", "dimensionless", "relative", "relativeflux", "normalized", "normalizedflux", "unitless" -> TessFluxUnit.RELATIVE_FLUX
    else -> null
}

internal fun tessAnalyzedMedianSpacingSeconds(rows: List<RawFitsCadence>): Double? {
    if (rows.size < 2) return null
    val spacings = DoubleArray(rows.size - 1) { i -> (rows[i + 1].btjd - rows[i].btjd) * 86400.0 }
    if (spacings.any { !it.isFinite() || it <= 0.0 }) return null
    spacings.sort()
    val mid = spacings.size / 2
    return if (spacings.size % 2 == 1) spacings[mid] else spacings[mid - 1] / 2.0 + spacings[mid] / 2.0
}

data class SectorCheck(val status: String = "NOT_RUN", val sector: Int? = null, val uri: String? = null,
                       val covered: Int = 0, val supported: Int = 0, val control: Int = 0,
                       val details: List<SectorCheck> = emptyList(),
                       val controls: List<PhaseControl> = emptyList()) {
    val hasControlCoverage: Boolean get() = if (details.isEmpty())
        controls.size == 3 && controls.all { it.covered > 0 }
    else details.all { it.hasControlCoverage }
}

internal fun summarizeSectors(results: List<SectorCheck>): SectorCheck {
    if (results.isEmpty()) return SectorCheck("UNAVAILABLE")
    if (results.size == 1) return results.single()
    val ids = results.map { it.sector }
    val products = results.mapNotNull { it.uri }
    if (products.size != ids.size || products.distinct().size != products.size || products.any { it.isBlank() })
        return SectorCheck("INVALID_PREDICTION")
    if (ids.any { it == null || it <= 0 } || ids.distinct().size != ids.size ||
        results.any { it.covered < 0 || it.supported !in 0..it.covered || it.control < 0 })
        return SectorCheck("INVALID_PREDICTION")
    val covered = results.sumOf { it.covered }
    val supported = results.sumOf { it.supported }
    val control = results.maxOf { it.control }
    val status = when {
        control > 0 || results.any { it.status == "CONTROL_ALERT" } -> "CONTROL_ALERT"
        results.any { it.status == "PARTIAL" } -> "PARTIAL"
        results.any { it.status == "NOT_RECOVERED" } ->
            if (supported > 0) "PARTIAL" else "NOT_RECOVERED"
        results.any { it.status !in setOf("REPEATED","ONE_EVENT","NO_COVERAGE") } -> "INCOMPLETE"
        covered == 0 -> "NO_COVERAGE"
        supported < covered -> "PARTIAL"
        supported == 1 -> "ONE_EVENT"
        else -> "REPEATED"
    }
    return SectorCheck(status, covered = covered, supported = supported,
        control = control, details = results.toList())
}

internal fun predictSector(rows: List<RawFitsCadence>, epoch: Double, period: Double,
                           hours: Double, depth: Double): SectorCheck =
    predictSector(rows,epoch,period,hours,depth,null)

internal fun predictSector(rows: List<RawFitsCadence>, epoch: Double, period: Double,
                           hours: Double, depth: Double,
                           retain: ((Int,HunterGateWindowMeasurement) -> Unit)?): SectorCheck {
    if (!epoch.isFinite() || !period.isFinite() || period <= 0.0 || !hours.isFinite() ||
        hours <= 0.0 || hours >= 6 * period || !depth.isFinite() || depth <= 0.0 || depth >= 1.0)
        return SectorCheck("INVALID_PREDICTION")
    val valid = rows.filter { it.btjd.isFinite() && it.detrendedFlux.isFinite() }.distinctBy { it.btjd }
    val half = hours / (48.0 * period)
    val counts = mutableMapOf<Long, Int>()
    for (row in valid) {
        val cycle = (row.btjd - epoch) / period
        if (!cycle.isFinite() || abs(cycle) >= 4503599627370496.0) return SectorCheck("INVALID_PREDICTION")
        val k = floor(cycle + 0.5).toLong()
        if (cycle - k >= -half && cycle - k < half) counts[k] = (counts[k] ?: 0) + 1
    }
    val covered = counts.values.count { it >= 2 }
    if (covered == 0 || valid.size - counts.values.sum() < 5) return SectorCheck("NO_COVERAGE")
    val supported = supportedEpochs(valid, epoch, period, hours, depth,
        retain?.let { sink -> { value -> sink(0,value) } })
    // Strongest off-phase window, including a possible secondary eclipse.
    val controls = phaseControls(valid, epoch, period, hours, depth,retain)
    val control = controls.maxOfOrNull { it.hits } ?: 0
    val status = when {
        control > 0 -> "CONTROL_ALERT"
        controls.size != 3 || controls.any { it.covered == 0 } -> "CONTROL_UNCOVERED"
        supported == 0 -> "NOT_RECOVERED"
        supported < covered -> "PARTIAL"
        supported == 1 -> "ONE_EVENT"
        else -> "REPEATED"
    }
    return SectorCheck(status, covered = covered, supported = supported, control = control, controls = controls)
}

// Require a single contiguous, bracketed depression with independent timestamps.
internal fun isolatedDipEpoch(input: List<RawFitsCadence>): Double? =
    measureIsolatedDip(input)?.epochBtjd

/** Screen-window descriptors, not a physical transit model or uncertainty interval. */
internal data class IsolatedDipMeasurement(
    val epochBtjd: Double,
    val beforeBtjd: Double,
    val firstBelowBtjd: Double,
    val lastBelowBtjd: Double,
    val afterBtjd: Double,
    val cadenceSeconds: Double,
    val baseline: Double,
    val robustScatter: Double,
    val eventMedianFlux: Double,
    val relativeDepthPpm: Double?,
    val belowThresholdCadences: Int,
    val distinctUsableCadences: Int,
    val firstHalfMedianRelativeDepthPpm: Double?,
    val secondHalfMedianRelativeDepthPpm: Double?,
) {
    val lowerThresholdWidthHours get() = (lastBelowBtjd - firstBelowBtjd) * 24.0
    val upperThresholdWidthHours get() = (afterBtjd - beforeBtjd) * 24.0
}

internal enum class IsolatedDipScreenOutcome {
    TOO_FEW_DISTINCT_CADENCES, INVALID_SCATTER, INVALID_CADENCE,
    ZERO_QUALIFYING_GROUPS, MULTIPLE_QUALIFYING_GROUPS, GROUP_UNBRACKETED_OR_OVERLONG, SCREEN_DIP
}

internal fun measureIsolatedDip(
    input: List<RawFitsCadence>,
    report: (IsolatedDipScreenOutcome, Int?) -> Unit = { _, _ -> },
): IsolatedDipMeasurement? = measureIsolatedDipWithEvidence(input, null, report)

/** Capture only in an explicitly authorized research run. Original threshold decisions are unchanged. */
internal data class IsolatedDipOperands(
    val inputRows: Int, val usableRows: Int, val preparedSeriesSha256: String,
    val baselineBits: Long?, val scatterBits: Long?, val cadenceDaysBits: Long?,
    val testedCadences: Int, val belowThresholdCadences: Int, val allGroups: Int?,
    val qualifyingGroups: Int?, val longestGroup: Int?, val groupRosterSha256: String?,
    val peakFiniteStandardizedDeficitBits: Long?, val nonfiniteStandardizedDeficits: Int,
    val outcome: IsolatedDipScreenOutcome,
)

internal fun measureIsolatedDipWithEvidence(
    input: List<RawFitsCadence>,
    capture: ((IsolatedDipOperands) -> Unit)?,
    report: (IsolatedDipScreenOutcome, Int?) -> Unit = { _, _ -> },
): IsolatedDipMeasurement? {
    var baseBits: Long? = null
    var scatterBits: Long? = null
    var cadenceBits: Long? = null
    var tested = 0
    var below = 0
    var allGroups: Int? = null
    var longest: Int? = null
    var groupDigest: String? = null
    var maxDeficit: Double? = null
    var nonfiniteDeficits = 0
    val rows = input.filter { it.btjd.isFinite() && it.detrendedFlux.isFinite() }
        .distinctBy { it.btjd }.sortedBy { it.btjd }
    fun digest(domain: String, words: (java.security.MessageDigest, java.nio.ByteBuffer) -> Unit): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        md.update(domain.toByteArray(Charsets.US_ASCII))
        words(md, java.nio.ByteBuffer.allocate(8))
        return md.digest().joinToString("") { "%02x".format(java.util.Locale.ROOT, it.toInt() and 255) }
    }
    fun word(md: java.security.MessageDigest, buf: java.nio.ByteBuffer, v: Long) {
        buf.clear(); buf.putLong(v); md.update(buf.array())
    }
    val seriesDigest = if (capture != null) digest("HUNTER_MONO_PREPARED_V1\u0000") { md,buf ->
        word(md,buf,rows.size.toLong())
        for (r in rows) {
            word(md,buf,r.btjd.toRawBits()); word(md,buf,r.detrendedFlux.toRawBits())
            val err = r.fluxError
            word(md,buf,if(err==null) 0L else 1L)
            if(err!=null) word(md,buf,err.toRawBits())
        }
    } else null
    fun emit(outcome: IsolatedDipScreenOutcome, groups: Int?) {
        capture?.invoke(IsolatedDipOperands(input.size, rows.size, checkNotNull(seriesDigest),
            baseBits, scatterBits, cadenceBits, tested, below, allGroups, groups, longest,
            groupDigest, maxDeficit?.toRawBits(), nonfiniteDeficits, outcome))
        report(outcome,groups)
    }
    fun reject(outcome: IsolatedDipScreenOutcome, groups: Int? = null): IsolatedDipMeasurement? {
        emit(outcome, groups)
        return null
    }
    if (rows.size < 40) return reject(IsolatedDipScreenOutcome.TOO_FEW_DISTINCT_CADENCES)
    val base = rows.map { it.detrendedFlux }.sorted()[rows.size / 2]
    val noise = 1.4826 * rows.map { abs(it.detrendedFlux - base) }.sorted()[rows.size / 2]
    if(capture!=null) { baseBits=base.toRawBits(); scatterBits=noise.toRawBits() }
    if (!noise.isFinite() || noise <= 0.0) return reject(IsolatedDipScreenOutcome.INVALID_SCATTER)
    val steps = rows.zipWithNext { a, b -> b.btjd - a.btjd }.sorted()
    val cadence = steps[steps.size / 2]
    if(capture!=null) cadenceBits=cadence.toRawBits()
    if (cadence <= 0.0 || !cadence.isFinite()) return reject(IsolatedDipScreenOutcome.INVALID_CADENCE)
    val groups = mutableListOf<MutableList<Int>>()
    for (i in rows.indices) {
        val r = rows[i]
        val sigma = maxOf(noise, r.fluxError?.takeIf { it.isFinite() && it > 0.0 } ?: noise)
        if(capture!=null) {
            tested++
            val score=(base-r.detrendedFlux)/sigma
            if(score.isFinite()) maxDeficit=maxDeficit?.let{maxOf(it,score)} ?: score else nonfiniteDeficits++
        }
        if (base - r.detrendedFlux < 3.0 * sigma) continue
        if(capture!=null) below++
        val last = groups.lastOrNull()
        if (last != null && i == last.last() + 1 && r.btjd - rows[last.last()].btjd <= 1.5 * cadence) last.add(i)
        else groups.add(mutableListOf(i))
    }
    val qualified = groups.filter { it.size >= 3 }
    if(capture!=null) {
        allGroups=groups.size
        longest=groups.maxOfOrNull{it.size} ?: 0
        groupDigest=digest("HUNTER_MONO_GROUPS_V1\u0000") { md,buf ->
            word(md,buf,groups.size.toLong())
            for(g in groups) {
                word(md,buf,g.size.toLong())
                for(index in g) word(md,buf,index.toLong())
            }
        }
    }
    val event = qualified.singleOrNull() ?: return reject(
        if (qualified.isEmpty()) IsolatedDipScreenOutcome.ZERO_QUALIFYING_GROUPS
        else IsolatedDipScreenOutcome.MULTIPLE_QUALIFYING_GROUPS, qualified.size
    )
    val a = event.first()
    val b = event.last()
    if (a == 0 || b == rows.lastIndex || rows[a].btjd - rows[a-1].btjd > 1.5 * cadence ||
        rows[b+1].btjd - rows[b].btjd > 1.5 * cadence ||
        abs(rows[a-1].detrendedFlux - base) > 2 * noise ||
        abs(rows[b+1].detrendedFlux - base) > 2 * noise ||
        rows[b].btjd - rows[a].btjd > 1.0) return reject(IsolatedDipScreenOutcome.GROUP_UNBRACKETED_OR_OVERLONG, 1)
    val epoch = (rows[a].btjd + rows[b].btjd) / 2.0
    val values = event.map { rows[it].detrendedFlux }
    fun median(xs: List<Double>): Double {
        val sorted = xs.sorted()
        return (sorted[(sorted.lastIndex) / 2] + sorted[sorted.size / 2]) / 2.0
    }
    fun depth(flux: Double): Double? = if (1.0 + base > 0.0) {
        ((base - flux) / (1.0 + base)).times(1_000_000.0).takeIf { it.isFinite() }
    } else null
    val mid = median(values)
    val sideCount = values.size / 2
    emit(IsolatedDipScreenOutcome.SCREEN_DIP, 1)
    return IsolatedDipMeasurement(epoch, rows[a - 1].btjd, rows[a].btjd,
        rows[b].btjd, rows[b + 1].btjd, cadence * 86400.0, base, noise, mid,
        depth(mid), values.size, rows.size, depth(median(values.take(sideCount))),
        depth(median(values.takeLast(sideCount))))
}
