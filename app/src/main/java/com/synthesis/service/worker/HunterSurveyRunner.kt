package com.synthesis.service.worker
import com.synthesis.engine.xilon.HunterTransitCoverageReview
import com.synthesis.engine.xilon.measuredRows
import com.synthesis.engine.xilon.thirdAliasConflict

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.synthesis.BuildConfig
import com.synthesis.MainActivity
import com.synthesis.R
import com.synthesis.service.worker.HunterStatus.Kind
import com.synthesis.ui.i18n.localizedAppContext
import com.synthesis.data.remote.api.ExoplanetArchiveApi
import com.synthesis.engine.xilon.HunterChronologicalWindows
import com.synthesis.engine.xilon.HunterChronologicalSpace
import com.synthesis.engine.xilon.HunterSurveyCoverage
import com.synthesis.engine.xilon.HunterBlsCheckpoint
import com.synthesis.engine.xilon.HunterBlsResolution
import com.synthesis.engine.xilon.HunterFileSpectrum
import com.synthesis.engine.xilon.HunterEphemeris
import com.synthesis.engine.xilon.ConfirmedCatalogTiming
import com.synthesis.engine.xilon.NASA_CONFIRMED_TIMING_COLUMNS
import com.synthesis.engine.xilon.catalogTiming
import com.synthesis.engine.xilon.HunterTceMatcher
import com.synthesis.engine.xilon.HunterResiduals
import com.synthesis.engine.xilon.HunterPair
import com.synthesis.engine.xilon.HunterProduct
import com.synthesis.engine.xilon.HunterSectorPair
import com.synthesis.engine.xilon.HunterSectorPlanner
import com.synthesis.engine.xilon.PlanetHunterPolicy
import com.synthesis.engine.xilon.RawFitsCadence
import com.synthesis.engine.xilon.TessFitsLightCurveEngine
import com.synthesis.engine.xilon.matchesTessCadence
import com.synthesis.engine.xilon.predictSector
import com.synthesis.engine.xilon.HunterWindowEvidence
import com.synthesis.engine.xilon.HunterCorrelatedTransitDiagnostic
import com.synthesis.engine.xilon.HunterReferenceTrend
import com.synthesis.engine.xilon.HunterWotanReviewInput
import com.synthesis.engine.xilon.HunterCrossTrendReview
import com.synthesis.engine.xilon.HunterSecondaryModelShift
import com.synthesis.engine.xilon.HunterNoiseEstimator
import com.synthesis.engine.xilon.HunterConditionalReview
import com.synthesis.engine.xilon.HunterHeldoutStack
import com.synthesis.engine.xilon.HunterCoherentShadow
import com.synthesis.engine.xilon.HunterMaskedHoldout
import com.synthesis.engine.xilon.SectorCheck
import com.synthesis.engine.xilon.HunterFixedBoxHarmonicReview
import com.synthesis.engine.xilon.HUNTER_BLS_PHASE_BINS
import com.synthesis.engine.xilon.measureIsolatedDipWithEvidence
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import org.json.JSONObject

import android.app.ActivityManager
import android.os.StatFs
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.SocketTimeoutException
import javax.inject.Inject
import javax.inject.Singleton
import okhttp3.Call
import retrofit2.HttpException
import com.synthesis.service.worker.AutonomousPlanetHunterSettings as Settings
import com.synthesis.service.worker.AutonomousPlanetHunterSettings.Session

private fun receiptWriterBuild() = JSONObject().apply {
    com.synthesis.AppBuildIdentity.current.fields().forEach { (key, value) ->
        put(key, value ?: JSONObject.NULL)
    }
}

@Singleton
internal class HunterSurveyRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val engine: TessFitsLightCurveEngine,
    private val archiveApi: ExoplanetArchiveApi,
    private val autonomousVetting: HunterAutonomousVetting,
    http: OkHttpClient,
) {
    private val client = http.newBuilder().followRedirects(false).followSslRedirects(false)
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(90, TimeUnit.SECONDS).cache(null).retryOnConnectionFailure(false).build()
    private val download = HunterResumableTransport(client, File(context.noBackupFilesDir, "hunter-partial-v1"))
    private val indexes = HunterMastIndexCache(File(context.noBackupFilesDir, "hunter-index-v1"))

    private val mutex = Mutex()

    /** Type codes only, not raw server messages, URLs, credentials or response bodies. */
    private fun diagnostic(e: Throwable) = generateSequence(e) { it.cause }
        .take(8).joinToString("/") { failure ->
            val reason = (failure as? java.security.cert.CertPathValidatorException)?.reason
            val code = (reason as? Enum<*>)?.name
            if (code == null) failure.javaClass.simpleName else "${failure.javaClass.simpleName}:$code"
        }


    enum class Outcome { BUSY, YIELDED, COMPLETE, ABORTED, RETRYABLE, FAILED }

    private class RawGridCustodySliceExpired : RuntimeException()
    class Unavailable(val code: HunterErrorCode, val http: Int? = null) : IOException(code.name)

    private class State(
        private val prefs: SharedPreferences,
        val session: Session?,
        val source: HunterRunSource,
        val observationGoal: HunterHeldoutStack.ObservationGoal?,
        val researchCapture: HunterResearchCustodyCapture?,
        private val progress: suspend (HunterExecutionSnapshot) -> Unit,
    ) {
        var current = HunterExecutionSnapshot(HunterRunPhase.STARTING, source = source)
            private set
        private var lastBytesMs = 0L
        // Bounded by selected target products; no photometry is retained.
        private var evidenceTarget: Long? = null
        private val evidenceProducts = linkedMapOf<String,JSONObject>()
        private val unpromotedReferences = linkedSetOf<String>()
        var analysisTrace = HunterTargetOutcomeReceipt.AnalysisTrace()
            private set
        fun startTargetEvidence(tic: Long) {
            evidenceTarget = tic
            evidenceProducts.clear()
            unpromotedReferences.clear()
            analysisTrace=HunterTargetOutcomeReceipt.AnalysisTrace()
        }
        fun targetProductEvidence() = org.json.JSONArray(evidenceProducts.values.map { JSONObject(it.toString()) })
        fun recordUnpromoted(hash: String): String {
            check(hash.matches(Regex("[0-9a-f]{64}")))
            unpromotedReferences.add(hash)
            return hash
        }
        fun unpromotedEvidence() = unpromotedReferences.toList()


        fun checkActive() {
            if (!Settings.current(prefs, session)) throw CancellationException("Hunter scope no longer active")
        }

        suspend fun publish(value: HunterExecutionSnapshot) {
            checkActive()
            current = value
            Settings.update(prefs, session, value)
            progress(value)
        }

        suspend fun data(product: HunterDownloadProduct, tic: Long? = null, total: Long? = null) {
            lastBytesMs = 0L
            publish(HunterExecutionSnapshot(HunterRunPhase.DOWNLOADING, tic = tic, bytesTotal = total,
                product = product, source = source))
        }

        suspend fun analyze(tic: Long?, product: HunterDownloadProduct? = null) =
            publish(HunterExecutionSnapshot(HunterRunPhase.ANALYZING, tic = tic, source = source,
                product = product, bytesDownloaded = if (product == null) 0 else current.bytesDownloaded,
                bytesTotal = if (product == null) null else current.bytesTotal))

        fun recordVerified(product: HunterProduct, byteCount: Long, sha256: String, fitsTableRows: Int, raw: Int, retained: Int,
                           photometricProvenance: JSONObject) {
            val receipt = JSONObject().put("tic", product.tic).put("sector", product.sector)
                .put("filename", product.filename).put("sha256", sha256)
                .put("downloadBytes", byteCount).put("fitsTableRows", fitsTableRows)
                .put("rawCadences", raw).put("retainedCadences", retained)
                .put("photometricProvenance",photometricProvenance)
                .put("verifiedAt", System.currentTimeMillis())
                .put("source", source.name).put("sessionToken", session?.token ?: JSONObject.NULL)
            if (!Settings.commitWhileCurrent(prefs, session) { it.putString(Settings.LAST_VERIFIED_FITS, receipt.toString()) })
                throw CancellationException("Hunter scope no longer active")
            if (evidenceTarget == product.tic) {
                val lane = current.product?.name
                val key = "${lane.orEmpty()}:${product.filename}:$sha256"
                evidenceProducts[key] = JSONObject().put("sector",product.sector)
                    .put("filename",product.filename).put("sha256",sha256)
                    .put("lane",lane ?: JSONObject.NULL).put("downloadBytes",byteCount)
                    .put("fitsTableRows",fitsTableRows).put("rawCadences",raw).put("retainedCadences",retained)
                    .put("photometricProvenance",photometricProvenance)
            }
        }

        fun retrying(code: HunterErrorCode, http: Int?, types: String) {
            checkActive()
            current = current.copy(phase = HunterRunPhase.PAUSED, errorCode = code, httpCode = http,
                transportDiagnostic = types)
            Settings.update(prefs, session, current)
            Settings.commitWhileCurrent(prefs, session) { tx ->
                tx.putString(Settings.LAST_FAILURE, JSONObject().put("errorCode", code.name)
                    .put("httpCode", http ?: JSONObject.NULL).put("product", current.product?.name)
                    .put("tic", current.tic ?: JSONObject.NULL).put("bytesDownloaded", current.bytesDownloaded)
                    .put("bytesTotal", current.bytesTotal ?: JSONObject.NULL)
                    .put("exceptionTypes", types).put("at", System.currentTimeMillis()).toString())
            }
            if (BuildConfig.DEBUG) Log.w("HunterTransport", "RETRY product=${current.product} bytes=${current.bytesDownloaded} total=${current.bytesTotal} type=$types")
        }

        // Download thread only. Persist throttled bytes but don't block a socket on WM database progress.
        fun bytes(count: Long, total: Long?, force: Boolean = false) {
            checkActive()
            val now = SystemClock.elapsedRealtime()
            if (!force && now - lastBytesMs < 350) return
            lastBytesMs = now
            current = current.copy(phase = HunterRunPhase.DOWNLOADING, bytesDownloaded = count,
                bytesTotal = total, errorCode = null, httpCode = null, transportDiagnostic = null)
            Settings.update(prefs, session, current)
        }
    }

    suspend fun run(
        session: Session?, source: HunterRunSource, sliceMillis: Long?, wait: Boolean = false,
        observationGoal: HunterHeldoutStack.ObservationGoal? = null,
        progress: suspend (HunterExecutionSnapshot) -> Unit = {},
    ): Outcome = runInternal(session,source,sliceMillis,wait,observationGoal,null,progress)

    /** Explicit experiment-only entry point; normal worker never opts in. */
    suspend fun runResearchCapture(
        session: Session?, source: HunterRunSource, sliceMillis: Long?, capture: HunterResearchCustodyCapture,
        observationGoal: HunterHeldoutStack.ObservationGoal? = null,
        progress: suspend (HunterExecutionSnapshot) -> Unit = {},
    ): Outcome {
        capture.requireAppPrivateRoot(context.noBackupFilesDir)
        capture.requireNativeResearchAbi()
        capture.requireOpenCapture(allowTerminalRecovery=true)
        return runInternal(session,source,sliceMillis,false,observationGoal,capture,progress)
    }


    /**
     * Public data only, on a dedicated offline host. No operational
     * enrollment, cursor, scientific promotion, or notification. Transport
     * and classifications use the same runner methods as runSurvey.
     */
    internal suspend fun replayPublicDevelopment(
        pair: HunterPair, capture: HunterResearchCustodyCapture, plan: String,
        sliceExpired: (File) -> Boolean
    ): JSONObject {
        require(BuildConfig.APPLICATION_ID=="com.synthesis.research.offline")
        require(plan.matches(Regex("[0-9a-f]{64}")) && !pair.multi &&
            pair.tic in setOf(167549764L,260371854L,279090383L,350843855L,388104525L))
        require(capture.acceptsOnlyRemainingFrame(listOf(pair.tic),0))
        capture.requirePublicPlan(plan)
        capture.requireAppPrivateRoot(context.noBackupFilesDir)
        capture.requireNativeResearchAbi()
        capture.requireOpenCapture()
        require(!com.synthesis.engine.xilon.TessEbSnapshot.contains(pair.tic.toString()))
        val prefs=context.getSharedPreferences("public-fits-"+plan,Context.MODE_PRIVATE)
        check(prefs.edit().putBoolean(Settings.ENABLED,true).commit())
        val history=org.json.JSONArray()
        val state=State(prefs,null,HunterRunSource.MANUAL_WORK,null,capture) {
            history.put(it.phase.name+"/"+(it.product?.name?:"NONE"))
        }
        val dir=File(context.noBackupFilesDir,"public-trials-"+plan)
        check(dir.isDirectory || dir.mkdir())
        val row=JSONObject().put("schema","PUBLIC_PAIR_ANDROID_CLASSIFY_V1")
            .put("plan",plan).put("tic",pair.tic).put("phases",history)
            .put("frame","PRESELECTED_DEVELOPMENT_NOT_OPERATIONAL")
            .put("fullWorker",false).put("promotion",false).put("fap",JSONObject.NULL)
        check(mutex.tryLock())
        try {
            state.startTargetEvidence(pair.tic)
            state.publish(state.current)
            try {
                val search=withContext(Dispatchers.IO) {
                    classify(pair,state,dir,plan,HunterDiscoveryCampaign.INDEX_ROSTER,
                        "PUBLIC_NATIVE_DEVELOPMENT", publicNative=true) {sliceExpired(dir)}
                }
                row.put("status",search.status.kind.name)
                    .put("grids",org.json.JSONArray(search.completedGrids))
                    .put("unvetted",search.unvetted?:JSONObject.NULL)
                    .put("results",org.json.JSONArray(search.rows))
            } catch(p:PendingGrid) {
                if(p.blocked) throw p
                row.put("status","YIELDED").put("pending",p.receipt)
            }
            capture.requireOpenCapture()
            return row.put("products",state.targetProductEvidence()).put("trace",state.analysisTrace.snapshot())
                .put("reviews",org.json.JSONArray(state.unpromotedEvidence()))
        } finally { mutex.unlock() }
    }

    private suspend fun runInternal(
        session: Session?, source: HunterRunSource, sliceMillis: Long?, wait: Boolean,
        observationGoal: HunterHeldoutStack.ObservationGoal?, researchCapture: HunterResearchCustodyCapture?,
        progress: suspend (HunterExecutionSnapshot) -> Unit,
    ): Outcome {
        if (wait) mutex.lock() else if (!mutex.tryLock()) return Outcome.BUSY
        try {
            val candidateScope = researchCapture?.candidateHostScopeOrNull()
            if (candidateScope != null && (session != null || BuildConfig.APPLICATION_ID != "com.synthesis.research.offline"))
                return Outcome.ABORTED
            val prefs = candidateScope?.let { Settings.candidateHostResearchPrefs(context, it.planSha256, it.pair) }
                ?: Settings.prefs(context)
            if (!Settings.current(prefs, session)) return Outcome.ABORTED
            val requestedCampaign = session?.campaign ?: Settings.selectedCampaign(prefs)
            if (requestedCampaign.researchOnly != (candidateScope != null)) return Outcome.ABORTED
            val state = State(prefs, session, source, observationGoal, researchCapture, progress)
            val started = SystemClock.elapsedRealtime()
            state.publish(state.current)
            return try {
                withContext(Dispatchers.IO) { runSurvey(prefs, state, started, sliceMillis) }
            } catch (_: RawGridCustodySliceExpired) {
                // A retained-byte check is still pending. Do not clear the
                // precommit pointer or declare a scientific disposition.
                state.publish(state.current.copy(phase=HunterRunPhase.PAUSED))
                Outcome.YIELDED
            } catch (e: TimeoutCancellationException) {
                failed(prefs, state, HunterErrorCode.TIMEOUT)
            } catch (e: CancellationException) {
                if (!Settings.current(prefs, session)) Outcome.ABORTED else throw e
            } catch (e: Unavailable) {
                failed(prefs, state, e.code, e.http)
            } catch (e: HttpException) {
                failed(prefs, state, HunterErrorCode.HTTP, e.code())
            } catch (e: HunterResumableTransport.Http) {
                failed(prefs, state, HunterErrorCode.HTTP, e.status, diagnostic(e))
            } catch (e: HunterResumableTransport.LocalStorage) {
                failed(prefs, state, HunterErrorCode.STORAGE_LOW, types = diagnostic(e))
            } catch (_: HunterResumableTransport.TooLarge) {
                failed(prefs, state, HunterErrorCode.PRODUCT_TOO_LARGE)
            } catch (e: IOException) {
                val types = diagnostic(e)
                if (BuildConfig.DEBUG) Log.w("HunterTransport", "TERMINAL_ATTEMPT product=${state.current.product} type=$types")
                failed(prefs, state, networkCode(e), types = types)
            } catch (_: IllegalArgumentException) {
                failed(prefs, state, HunterErrorCode.INVALID_DATA)
            } catch (_: Exception) {
                failed(prefs, state, HunterErrorCode.INTERNAL)
            }
        } finally {
            mutex.unlock()
        }
    }

    private fun networkCode(e: IOException) = when (e) {
        is HunterResumableTransport.Http -> HunterErrorCode.HTTP
        is SocketTimeoutException -> HunterErrorCode.TIMEOUT
        else -> HunterErrorCode.NETWORK
    }

    private fun failed(
        prefs: SharedPreferences, state: State, code: HunterErrorCode, http: Int? = null, types: String? = null
    ): Outcome {
        val transient = when (code) {
            HunterErrorCode.NETWORK, HunterErrorCode.TIMEOUT, HunterErrorCode.MEMORY_LOW, HunterErrorCode.STORAGE_LOW -> true
            HunterErrorCode.HTTP -> http == 408 || http == 429 || (http != null && http in 500..599)
            else -> false
        }
        val value = state.current.copy(phase = if (transient) HunterRunPhase.PAUSED else HunterRunPhase.FAILED,
            errorCode = code, httpCode = http, transportDiagnostic = types)
        Settings.commitWhileCurrent(prefs, state.session) { tx ->
            val failure = JSONObject().put("errorCode", code.name).put("httpCode", http ?: JSONObject.NULL)
                .put("product", state.current.product?.name ?: JSONObject.NULL)
                .put("tic", state.current.tic ?: JSONObject.NULL).put("exceptionTypes", types ?: JSONObject.NULL)
                .put("bytesDownloaded", state.current.bytesDownloaded).put("bytesTotal", state.current.bytesTotal ?: JSONObject.NULL)
                .put("at", System.currentTimeMillis())
            tx.putString(Settings.STATUS, HunterStatus.of(if (code == HunterErrorCode.TIMEOUT) Kind.TIMEOUT else Kind.SOURCE_FAILED).encode())
                .putString(Settings.LAST_FAILURE, failure.toString())
        }
        if (transient) Settings.update(prefs, state.session, value) else Settings.finish(prefs, state.session, value)
        return if (transient) Outcome.RETRYABLE else Outcome.FAILED
    }

    private fun checkResources(transferCap: Int = 0) {
        // Downloads are streamed into bounded buffers. Preserve storage for durable cursors/evidence.
        if (StatFs(context.filesDir.absolutePath).availableBytes < 32L * 1024 * 1024 + transferCap)
            throw Unavailable(HunterErrorCode.STORAGE_LOW)
        val am = context.getSystemService(ActivityManager::class.java)
        val info = ActivityManager.MemoryInfo()
        if (am != null) {
            am.getMemoryInfo(info)
            if (info.lowMemory) throw Unavailable(HunterErrorCode.MEMORY_LOW)
        }
    }

    private fun sha(bytes: ByteArray) = HunterResumableTransport.sha(bytes)

    private suspend fun bytes(
        url: String, max: Int, state: State, product: HunterDownloadProduct, tic: Long? = null,
    ): ByteArray = when (val result = downloadProduct(url, max, state, product, tic = tic)) {
        is HunterResumableTransport.Result.Data -> result.body
        is HunterResumableTransport.Result.FileData -> result.use { error("Unexpected file delivery") }
        is HunterResumableTransport.Result.Redirect -> error("Unresolved product redirect")
    }

    private suspend fun downloadProduct(
        url: String, max: Int, state: State, product: HunterDownloadProduct,
        filename: String? = null, tic: Long? = null, asFile: Boolean = false,
    ): HunterResumableTransport.Result {
        state.checkActive()
        checkResources()
        state.data(product, tic)
        var next = url
        repeat(2) { hop ->
            currentCoroutineContext().ensureActive()
            var firstProgress = true
            var latestCount: Long? = null
            var latestTotal: Long? = null
            val result = try {
                download.download(next, max, progress = { count, total ->
                    // First callback for each request reports the actual resume offset.
                    if (firstProgress && BuildConfig.DEBUG && count > 0) {
                        Log.i("HunterTransport", "RANGE_ACCEPTED product=$product offset=$count total=$total")
                    }
                    val end = count == total
                    latestCount = count
                    latestTotal = total
                    state.bytes(count, total, firstProgress || end)
                    firstProgress = false
                }, failure = { e ->
                    latestCount?.let { state.bytes(it, latestTotal, force = true) }
                    state.retrying(networkCode(e), (e as? HunterResumableTransport.Http)?.status, diagnostic(e))
                }, onAttempt = {
                    state.checkActive()
                    checkResources(if (asFile) 0 else max)
                    firstProgress = true
                    latestCount = null
                    latestTotal = null
                }, afterChunk = { call, count, total ->
                    if (BuildConfig.DEBUG) HunterTransportAcceptance.afterChunk?.invoke(product, call, count, total)
                }, asFile = asFile, minFreeBytes = if (asFile) 32L * 1024 * 1024 else 0L)
            } catch (e: HunterResumableTransport.Http) {
                if (filename != null && e.status in setOf(404, 410))
                    throw UnusableCurve(HunterStatus.of(Kind.FITS_GONE, e.status.toLong()))
                throw e
            }
            when (result) {
                is HunterResumableTransport.Result.Data -> {
                    state.publish(state.current)
                    return result
                }
                is HunterResumableTransport.Result.FileData -> {
                    var delivered = false
                    try {
                        state.publish(state.current)
                        delivered = true
                        return result
                    } finally {
                        if (!delivered) result.close()
                    }
                }
                is HunterResumableTransport.Result.Redirect -> {
                    if (filename == null) throw Unavailable(HunterErrorCode.HTTP, result.status)
                    if (hop != 0) throw Unavailable(HunterErrorCode.TOO_MANY_REDIRECTS, result.status)
                    val u = result.location?.toHttpUrlOrNull()
                        ?: throw Unavailable(HunterErrorCode.UNAUTHORIZED_REDIRECT)
                    if (!u.isHttps || u.host != "stpubdata.s3.us-east-1.amazonaws.com" ||
                        u.port != 443 || u.username.isNotEmpty() || u.password.isNotEmpty() ||
                        u.query != null || u.fragment != null || !u.encodedPath.startsWith("/tess/public/tid/") ||
                        u.encodedPath.substringAfterLast('/') != filename ||
                        !u.encodedPath.split('/').drop(1).all { it.matches(Regex("[A-Za-z0-9._-]+")) && it !in setOf(".", "..") }) {
                        throw Unavailable(HunterErrorCode.UNAUTHORIZED_REDIRECT)
                    }
                    next = u.toString()
                }
            }
        }
        throw Unavailable(HunterErrorCode.TOO_MANY_REDIRECTS)
    }

    private suspend fun loadIndex(sector: Int, state: State, product: HunterDownloadProduct) =
        HunterMastArchiveRoute.fetchIndex(sector) { url ->
            downloadProduct(url, Int.MAX_VALUE, state, product, asFile = true)
        }

    private class UnusableCurve(val status: HunterStatus): Exception(status.encode())
    private data class Observed(val data: List<RawFitsCadence>,val digest: String,val rawCadences: Int,
                                val nativeSampling: Boolean,val hunterGroupedTrend: Boolean,
                                val referenceTrend: List<RawFitsCadence>? = null, val excludedErrors: Int = 0,
                                val wotanInput: HunterWotanReviewInput? = null, val photometricProvenance: JSONObject? = null)

    private suspend fun photometry(p: HunterProduct, state: State, product: HunterDownloadProduct,
                                  nativeSampling: Boolean, hunterGroupedTrend: Boolean = false): Observed {
        // The parser currently uses signed Int byte offsets; disk headroom, not the
        // old fixed 18 MiB transfer cutoff, protects this streamed delivery.
        val delivery = downloadProduct(p.url, Int.MAX_VALUE, state, product, p.filename, p.tic, asFile = true)
        val file = delivery as? HunterResumableTransport.Result.FileData ?: error("Expected owned FITS delivery")
        return file.use { owned ->
            state.analyze(p.tic, product)
            val ctx = currentCoroutineContext()
            val original = try {
                engine.parseTessFitsLightCurve(owned.file) { ctx.ensureActive(); state.checkActive() }
            } catch (_: TessFitsLightCurveEngine.FitsMemoryBudgetExceeded) {
                throw Unavailable(HunterErrorCode.MEMORY_LOW)
            } catch (e: IOException) {
                throw HunterResumableTransport.LocalStorage(e)
            } ?: throw UnusableCurve(HunterStatus.of(Kind.FITS_INVALID))
            val table = original.measuredRows() ?: throw UnusableCurve(HunterStatus.of(Kind.FITS_UNVERIFIED))
            val excluded = original.times.size - table.times.size
            if (excluded > 0 && !hunterGroupedTrend) throw UnusableCurve(HunterStatus.of(Kind.FITS_UNVERIFIED))
            if (!(table.sector == p.sector && table.headerTicId?.trim()?.toLongOrNull() == p.tic &&
                table.fluxColumnName == "PDCSAP_FLUX" && table.qualityFlagStatus == "FILTERED_QUALITY_ZERO" &&
                matchesTessCadence(table.nativeCadenceSeconds,120) && table.times.size in 1200..50_000 &&
                table.fluxErrors != null && table.fluxErrors.all { it.isFinite() && it > 0.0 })) throw UnusableCurve(HunterStatus.of(Kind.FITS_UNVERIFIED))
            val points = engine.detrendLightCurve(table.times,table.fluxes,table.fluxErrors,
                preserveNativeSampling = nativeSampling, hunterGroupedTrend = hunterGroupedTrend,
                checkActive = { ctx.ensureActive(); state.checkActive() })
            if (points.size < 200 || (!nativeSampling && points.size > 3800) || points.first().btjd >= points.last().btjd)
                throw UnusableCurve(HunterStatus.of(Kind.FITS_TOO_FEW))
            // Calibration and external review must use the actual admitted
            // product domain, timing/flux/error policies and grouping—not
            // infer mission compatibility from shared PDCSAP names.
            val provenance=JSONObject().put("requestedArchiveMission","TESS")
                .put("requestedArchiveProductUrl",p.url)
                .put("fitsMissionIdentityStatus",original.missionIdentityStatus)
                .put("missionCalibrationScope","TESS_ONLY_NOT_CROSS_MISSION_CALIBRATED")
                .put("headerNominalCadenceSeconds",table.nativeCadenceSeconds ?: JSONObject.NULL)
                .put("fluxColumn",table.fluxColumnName).put("fluxUnit",table.fluxUnit?.name ?: JSONObject.NULL)
                .put("timeScaleHeader",table.timeScaleHeader).put("qualityPolicy",table.qualityFlagStatus)
                .put("originalFluxUncertaintyStatus",original.fluxUncertaintyStatus)
                .put("admittedFluxUncertaintyStatus",table.fluxUncertaintyStatus)
                .put("excludedErrorRows",excluded).put("admittedRowsBeforeDetrend",table.times.size)
                .put("retainedRowsAfterDetrend",points.size)
                .put("cadenceIdentityEvidence",JSONObject()
                    .put("schema","HUNTER_CADENCE_IDENTITY_PRODUCER_DIGESTS_V1")
                    .put("scope","PARSER_SURVIVORS_MEASURED_ROWS_AND_RETAINED_TIME_ORDER_NOT_RAW_FITS_ROW_MASK")
                    .put("parserSurvivorCount",original.times.size)
                    .put("parserCadenceNumbersPresent",original.cadenceNumbers!=null)
                    .put("parserSurvivorOrderSha256",HunterTargetOutcomeReceipt.cadenceOrderSha256(
                        original.times,original.cadenceNumbers){ctx.ensureActive();state.checkActive()})
                    .put("measuredAdmittedCount",table.times.size)
                    .put("measuredCadenceNumbersPresent",table.cadenceNumbers!=null)
                    .put("measuredAdmittedOrderSha256",HunterTargetOutcomeReceipt.cadenceOrderSha256(
                        table.times,table.cadenceNumbers){ctx.ensureActive();state.checkActive()})
                    .put("retainedDetrendedCount",points.size)
                    .put("retainedDetrendedTimeOrderSha256",HunterTargetOutcomeReceipt.cadenceOrderSha256(points){
                        ctx.ensureActive();state.checkActive()})
                    .put("originalFitsRowOrdinalPreimage",JSONObject.NULL)
                    .put("independentRawFitsVerificationStatus","UNAVAILABLE_ORIGINAL_FITS_NOT_RETAINED_BY_THIS_RECEIPT"))
                .put("samplingPolicy",if(nativeSampling) "NATIVE_TIMESTAMPS" else "LEGACY_TIME_GROUPED")
                .put("trendPolicy",when {
                    hunterGroupedTrend -> "NATIVE_GROUPED_MEDIAN_TREND_WHEN_OVER_3600_V1"
                    nativeSampling -> "NATIVE_EXACT_MEDIAN_V1"
                    else -> "LEGACY_GROUPED_MEDIAN_V1"
                })
            state.recordVerified(p, owned.length, owned.sha256, table.totalRows, table.times.size, points.size,provenance)
            state.researchCapture?.captureFits(p.tic,p.filename,owned.sha256,owned.length,owned.file) {
                ctx.ensureActive(); state.checkActive()
            }
            // Alternate trend is optional review evidence, not a prerequisite for
            // the existing detector. Preserve the existing result when the heap
            // cannot accommodate an additional native series.
            val heap = Runtime.getRuntime()
            val spare = heap.maxMemory() - (heap.totalMemory() - heap.freeMemory())
            val reference = if (nativeSampling && hunterGroupedTrend &&
                spare > table.times.size.toLong() * 200L) {
                HunterReferenceTrend.flatten(table.times,table.fluxes,checkNotNull(table.fluxErrors)) {
                    ctx.ensureActive(); state.checkActive()
                }
            } else null
            val spareAfterReference = heap.maxMemory() - (heap.totalMemory() - heap.freeMemory())
            val wotan = if (spareAfterReference > table.times.size.toLong() * 200L)
                HunterWotanReviewInput(Triple(table.times,table.fluxes,checkNotNull(table.fluxErrors))) else null
            Observed(points, owned.sha256, table.times.size, nativeSampling, hunterGroupedTrend, reference, excluded,wotan,provenance)
        }
    }

    private data class SectorData(val product: HunterProduct, val observation: Observed)
    private data class Group(val sectors: List<SectorData>) {
        val data: List<RawFitsCadence> = sectors.flatMap { it.observation.data }
        val span: Double get() = data.last().btjd - data.first().btjd
        val hashes: List<String> get() = sectors.map { it.observation.digest }
        val rawCount: Int get() = sectors.sumOf { it.observation.rawCadences }

        fun receipt() = org.json.JSONArray(sectors.map {
            JSONObject().put("sector", it.product.sector).put("filename", it.product.filename)
                .put("url", it.product.url).put("sha256", it.observation.digest)
                .put("excludedErrorRows",it.observation.excludedErrors)
                .put("photometricProvenance",it.observation.photometricProvenance ?: JSONObject.NULL)
                .put("timeReference","BTJD_TDB").put("cadenceSeconds",120).put("fluxColumn","PDCSAP_FLUX")
                .put("qualityPolicy","QUALITY_ZERO")
                .put("samplingPolicy",if (it.observation.nativeSampling) "NATIVE_TIMESTAMPS" else "LEGACY_TIME_GROUPED")
                .put("trendPolicy", when {
                    it.observation.hunterGroupedTrend -> "NATIVE_GROUPED_MEDIAN_TREND_WHEN_OVER_3600_V1"
                    it.observation.nativeSampling -> "NATIVE_EXACT_MEDIAN_V1"
                    else -> "LEGACY_GROUPED_MEDIAN_V1"
                })
                .put("rawCadences", it.observation.rawCadences)
                .put("retainedCadences", it.observation.data.size)
        })
    }

    private suspend fun photometryGroup(products: List<HunterProduct>, state: State, kind: HunterDownloadProduct,
                                        nativeSampling: Boolean = false): Group {
        val group = Group(products.map { SectorData(it, photometry(it, state, kind, nativeSampling, hunterGroupedTrend = nativeSampling)) })
        if (group.hashes.distinct().size != products.size || group.sectors.zipWithNext().any { (x, y) ->
                x.observation.data.last().btjd >= y.observation.data.first().btjd
            }) throw UnusableCurve(HunterStatus.of(Kind.OVERLAPPING))
        return group
    }

    private data class CatalogueEvent(val ephemeris: HunterEphemeris, val record: JSONObject,
                                      val fitLastSector: Int? = null, val timing: ConfirmedCatalogTiming? = null)
    private data class Catalogue(
        val listUrl: String, val events: List<CatalogueEvent>, val toi: Int, val hosts: Int,
        val ctoi: List<HunterCtoi.Row>?, val ctoiSha: String?,
        val researchMembership: HunterCatalogueMembership? = null,
        val importedCandidateMetadata: JSONObject? = null,
        val researchCandidateAnnotations: List<HunterCandidateCatalogueAnnotation> = emptyList(),
    ) {
        val membership get() = researchMembership ?: HunterCatalogueMembership(toi, hosts,
            events.count { it.record.optString("source") == "EXOMAST_TCE" }, ctoi?.size)
        fun coverage(tic: Long, localPeriodDays: Double? = null) = JSONObject().put("toi",toi).put("confirmed",hosts).put("exoMastTce",membership.tce)
            .put("nasaRowCountCheck","MATCHED_INDEPENDENT_TAP_COUNTS_NOT_TRANSACTIONAL_SNAPSHOT")
            .put("exofopCtoiCount",ctoi?.size ?: JSONObject.NULL)
            .put("exofopCtoiUrl", HunterCtoi.url(tic)).put("exofopCtoiSha256", ctoiSha ?: JSONObject.NULL)
            .put("exofopCtoiStatus", if (ctoi == null) "UNAVAILABLE_OR_INVALID" else "CHECKED_HOST_ROWS")
            .put("exofopCtoi", org.json.JSONArray(ctoi.orEmpty().map { r ->
                JSONObject().put("id",r.id).put("periodDays",r.periodDays ?: JSONObject.NULL)
                    .put("epochBjdUnspecifiedScale",r.epochBjd ?: JSONObject.NULL)
                    .put("durationHours",r.durationHours ?: JSONObject.NULL)
            }))
            .put("otherCatalogues","SEPARATE_POSITIONAL_VETTING_RECEIPT_IF_ELIGIBLE")
            .also { row -> importedCandidateMetadata?.let {
                row.put("researchImportedCandidateMetadata", it)
                if (localPeriodDays != null) row.put("researchLocalPeriodEvidence",
                    org.json.JSONArray(researchCandidateAnnotations.map { a ->
                        JSONObject().put("source",a.source.name).put("eventId",a.eventId)
                            .put("relation",candidateCataloguePeriodRelations(
                                HunterReportedCatalogueQuantity(localPeriodDays),a.timing.periodDays))
                    }))
            } }
    }
    private data class Search(val status: HunterStatus, val rows: List<JSONObject> = emptyList(),
                              val completedGrids: List<JSONObject> = emptyList(), val unvetted: JSONObject? = null,
                              val monoScreen: JSONObject? = null, val campaignSelection: JSONObject? = null)

    /** Decode the actual TAP response from its retained original bytes using
     * the same Gson configuration as AppModule; one request only. */
    private suspend fun <T> researchCatalogueRows(
        state: State, tic: Long, kind: String, query: String, type: Class<Array<T>>,
    ): Pair<List<T>,String> = withTimeout(35_000) {
        val capture = checkNotNull(state.researchCapture)
        archiveApi.queryResearchRawCatalogue(query).use { body ->
            val ctx=currentCoroutineContext()
            withContext(Dispatchers.IO) {
                val retained=body.byteStream().use { input ->
                    capture.captureCatalogueResponse(tic,kind,query,input,body.contentLength().takeIf{it>=0}) {
                        ctx.ensureActive();state.checkActive()
                    }
                }
                checkResources()
                val parsed=retained.file.reader(Charsets.UTF_8).use { reader ->
                    requireNotNull(com.google.gson.GsonBuilder().setLenient().create().fromJson(reader,type))
                }
                parsed.toList() to retained.responseSha256
            }
        }
    }

    private suspend fun recordResearchCatalogueBytes(
        state:State,tic:Long,kind:String,url:String,body:ByteArray,
    ) {
        val capture=state.researchCapture?.takeIf{it.candidateHostScopeOrNull()!=null} ?: return
        val ctx=currentCoroutineContext()
        withContext(Dispatchers.IO) {
            body.inputStream().use { input ->
                capture.captureCatalogueResponse(tic,kind,url,input,body.size.toLong()) {
                    ctx.ensureActive();state.checkActive()
                }
            }
        }
    }

    private suspend fun catalogue(p: HunterPair, state: State, experimentalCandidateHost: Boolean = false): Catalogue {
        val expected=p.tic
        state.data(HunterDownloadProduct.NASA_TOI, expected)
        val toiQuery = if (experimentalCandidateHost) "SELECT $NASA_UNCONFIRMED_TIMING_COLUMNS FROM toi WHERE tid=$expected"
            else "SELECT tid,toi,tfopwg_disp FROM toi WHERE tid=$expected"
        val rawToi = if(experimentalCandidateHost) researchCatalogueRows(state, expected, "NASA_TOI", toiQuery,
            Array<com.synthesis.data.remote.dto.TessObjectOfInterestDto>::class.java) else null
        val toi=rawToi?.first ?: withTimeout(35_000) { archiveApi.queryToiTable(toiQuery) }
        state.data(HunterDownloadProduct.NASA_CONFIRMED, expected)
        val hostsQuery="SELECT pl_name,hostname,tic_id,$NASA_CONFIRMED_TIMING_COLUMNS FROM pscomppars WHERE tic_id='TIC $expected' OR tic_id='$expected'"
        val rawHosts=if(experimentalCandidateHost) researchCatalogueRows(state, expected, "NASA_CONFIRMED", hostsQuery,
            Array<com.synthesis.data.remote.dto.ConfirmedExoplanetDto>::class.java) else null
        val hosts=rawHosts?.first ?: withTimeout(35_000) { archiveApi.queryConfirmedTable(hostsQuery) }
        require(toi.all { it.tid == expected } && hosts.all {
            it.ticId?.trim()?.removePrefix("TIC")?.trim()?.toLongOrNull() == expected
        }) { "Identitate de catalog invalidă." }
        // A truncated or changing TAP response is never evidence of absence.
        // Count the exact same predicates, including the accepted TIC spelling.
        val toiCountQuery="SELECT COUNT(*) AS rows_count FROM toi WHERE tid=$expected"
        val hostCountQuery="SELECT COUNT(*) AS rows_count FROM pscomppars WHERE tic_id='TIC $expected' OR tic_id='$expected'"
        val rawToiCount=if(experimentalCandidateHost) researchCatalogueRows(state, expected, "NASA_TOI_COUNT",toiCountQuery,
            Array<com.synthesis.data.remote.dto.ToiSurveyCountDto>::class.java) else null
        val rawHostCount=if(experimentalCandidateHost) researchCatalogueRows(state, expected, "NASA_CONFIRMED_COUNT",hostCountQuery,
            Array<com.synthesis.data.remote.dto.ToiSurveyCountDto>::class.java) else null
        val toiCounts=rawToiCount?.first ?: withTimeout(35_000) { archiveApi.queryToiSurveyCount(toiCountQuery) }
        val hostCounts=rawHostCount?.first ?: withTimeout(35_000) { archiveApi.queryToiSurveyCount(hostCountQuery) }
        require(hunterCatalogCountMatches(toi.size,toiCounts.map { it.rowsCount }) &&
            hunterCatalogCountMatches(hosts.size,hostCounts.map { it.rowsCount })) {
            "NASA TAP catalogue row count mismatch."
        }
        val compared = mutableListOf<CatalogueEvent>()
        val tceListUrl = HunterExoMast.listUrl(expected)
        var tceListSha: String? = null
        withTimeout(95_000) {
            val listing = bytes(tceListUrl, 64 * 1024, state, HunterDownloadProduct.EXOMAST_TCE, tic = expected)
            recordResearchCatalogueBytes(state,expected,"EXOMAST_TCE",tceListUrl,listing)
            if(experimentalCandidateHost)tceListSha=sha(listing)
            val refs = HunterExoMast.parseChecked { HunterExoMast.list(listing.toString(Charsets.UTF_8)) }
            for (ref in refs) {
                val url = HunterExoMast.infoUrl(expected, ref)
                val body = bytes(url, 512 * 1024, state, HunterDownloadProduct.EXOMAST_TCE, tic = expected)
                recordResearchCatalogueBytes(state,expected,"EXOMAST_TCE",url,body)
                val ephemeris = HunterExoMast.parseChecked {
                    HunterExoMast.ephemeris(body.toString(Charsets.UTF_8), expected, ref)
                }
                val record = JSONObject().put("source", "EXOMAST_TCE").put("event", ref.label).put("url", url)
                    .put("periodDays", ephemeris.periodDays).put("epochBtjd", ephemeris.epochBtjd)
                    .put("ephemerisTimingBasis", "BJD_TDB_MINUS_2457000")
                    .put("ephemerisUncertaintyStatus", "NOT_REPORTED_IN_EXOMAST_HEADER")
                    .put("durationHours", ephemeris.durationHours).put("sha256", sha(body))
                compared += CatalogueEvent(ephemeris, record, ref.span.takeLast(4).toInt())
            }
        }
        // Confirmed host rows without a documented time scale or full ephemeris are annotations, never matches.
        for (host in hosts) {
            val name = host.plName?.takeIf { it.isNotBlank() } ?: continue
            val timing = host.catalogTiming(requireMeasuredFlags = true) ?: continue
            val ephemeris = timing.ephemeris
            compared += CatalogueEvent(ephemeris, JSONObject().put("source", "NASA_PSCOMPPARS")
                .put("event", name).put("url", "https://exoplanetarchive.ipac.caltech.edu/TAP/")
                .put("periodDays", ephemeris.periodDays).put("epochBtjd", ephemeris.epochBtjd)
                    .put("ephemerisTimingBasis", "BJD_TDB_MINUS_2457000")
                    .put("ephemerisUncertaintyStatus", if (timing.errors != null)
                        "REPORTED_IN_NASA_PSCOMPPARS" else "NOT_COMPARABLE_IN_NASA_PSCOMPPARS")
                .put("durationHours", ephemeris.durationHours).put("epochFrame", host.transitMidpointFrame)
                .put("periodReference", host.periodReference ?: JSONObject.NULL)
                .put("epochReference", host.transitMidpointReference ?: JSONObject.NULL)
                .put("periodLimitFlag", host.periodLimit ?: JSONObject.NULL)
                .put("epochLimitFlag", host.epochLimit ?: JSONObject.NULL)
                .put("periodErrorPlusDays", host.periodErrorPlus ?: JSONObject.NULL)
                .put("periodErrorMinusDays", host.periodErrorMinus ?: JSONObject.NULL)
                .put("epochErrorPlusDays", host.epochErrorPlus ?: JSONObject.NULL)
                .put("epochErrorMinusDays", host.epochErrorMinus ?: JSONObject.NULL),
                timing = timing)
        }
        // Absence is asserted only for a parsed header-and-table response. A timeout,
        // HTTP failure or malformed table remains unavailable, never an empty roster.
        val ctoi = try {
            kotlinx.coroutines.withTimeoutOrNull(25_000) {
                val body = bytes(HunterCtoi.url(expected), 128 * 1024, state,
                    HunterDownloadProduct.EXOFOP_CTOI, tic = expected)
                recordResearchCatalogueBytes(state,expected,"EXOFOP_CTOI",HunterCtoi.url(expected),body)
                (if (experimentalCandidateHost) HunterCtoi.parseExperimental(body.toString(Charsets.UTF_8), expected)
                    else HunterCtoi.parse(body.toString(Charsets.UTF_8), expected)) to sha(body)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
        if (!experimentalCandidateHost) return Catalogue(tceListUrl, compared, toi.size, hosts.size, ctoi?.first, ctoi?.second)
        val ta = toi.mapNotNull { it.candidateCatalogueAnnotation(expected) }
        val ca = ctoi?.first?.map { it.candidateCatalogueAnnotation(expected) }
        val ti = ta.associateBy { it.eventId }
        val ci = ca.orEmpty().associateBy { it.eventId }
        val toiComplete = ta.size == toi.size && ti.size == ta.size &&
            ta.all { it.isUnconfirmedCandidate != null && it.aliasStatus != HunterCatalogueAliasStatus.UNRESOLVED }
        val ctoiComplete = ca != null && ci.size == ca.size &&
            ca.all { it.isUnconfirmedCandidate != null && it.aliasStatus != HunterCatalogueAliasStatus.UNRESOLVED }
        // A TOI alias need not correspond to a real community submission. Only an
        // actual linked CTOI row requires reciprocal label and disposition agreement.
        val reciprocal = ca != null && ca.all { c -> c.relatedEventId?.let { id ->
            ti[id]?.let { t -> t.relatedEventId == c.eventId && t.isUnconfirmedCandidate == c.isUnconfirmedCandidate } == true
        } ?: true } && ta.all { t -> t.relatedEventId?.let { id ->
            ci[id]?.let { c -> c.relatedEventId == t.eventId && c.isUnconfirmedCandidate == t.isUnconfirmedCandidate } ?: true
        } ?: true }
        val membership = HunterCatalogueMembership(toi.size, hosts.size,
            compared.count { it.record.optString("source") == "EXOMAST_TCE" }, ctoi?.first?.size,
            candidateToi = if (toiComplete) ta.count { it.isUnconfirmedCandidate == true } else null,
            candidateCtoi = if (ctoiComplete && toiComplete && reciprocal)
                ca!!.count { it.relatedEventId == null && it.isUnconfirmedCandidate == true } else null,
            knownCandidateHostLabels = ta.count { it.isKnownOrConfirmed } + ca.orEmpty().count { it.isKnownOrConfirmed })
        val toiRows = org.json.JSONArray(ta.map { it.toJson() })
        val metadata = JSONObject().put("scope", "IMPORTED_CANDIDATE_CATALOG_ANNOTATIONS_NOT_DETECTIONS")
            .put("nasaToiQuery", toiQuery)
            .put("nasaConfirmedQuery",hostsQuery).put("nasaToiCountQuery",toiCountQuery)
            .put("nasaConfirmedCountQuery",hostCountQuery)
            .put("tceListUrl",tceListUrl).put("tceListRawSha256",checkNotNull(tceListSha))
            .put("tceRawResponses",org.json.JSONArray(compared.filter{it.record.optString("source")=="EXOMAST_TCE"}.map {
                JSONObject().put("url",it.record.getString("url")).put("sha256",it.record.getString("sha256")) }))
            .put("nasaDecodedRowsSha256", sha(toiRows.toString().toByteArray(Charsets.UTF_8)))
            .put("nasaSourceBytesStatus", "ORIGINAL_RESPONSE_BODY_RETAINED_IN_RESEARCH_CUSTODY")
            .put("nasaToiRawSha256",checkNotNull(rawToi).second)
            .put("nasaConfirmedRawSha256",checkNotNull(rawHosts).second)
            .put("nasaToiCountRawSha256",checkNotNull(rawToiCount).second)
            .put("nasaConfirmedCountRawSha256",checkNotNull(rawHostCount).second)
            .put("toi", toiRows).put("ctoi", org.json.JSONArray(ca.orEmpty().map { it.toJson() }))
            .put("ctoiRawSha256", ctoi?.second ?: JSONObject.NULL)
            .put("toiAnnotationComplete", toiComplete).put("ctoiAnnotationComplete", ctoiComplete)
            .put("reciprocalAliasConsistency", reciprocal)
            .put("candidateToiCount", membership.candidateToi ?: JSONObject.NULL)
            .put("standaloneCandidateCtoiCount", membership.candidateCtoi ?: JSONObject.NULL)
            .put("orbitalTimingUse", "ANNOTATIONS_ONLY_BJD_SCALE_UNVERIFIED_NO_MASK")
            .put("reciprocalLabelPeriodEvidence", org.json.JSONArray(ca.orEmpty().mapNotNull { c ->
                val t = c.relatedEventId?.let(ti::get)
                    ?.takeIf { it.relatedEventId == c.eventId } ?: return@mapNotNull null
                JSONObject().put("ctoi",c.eventId).put("toi",t.eventId)
                    .put("relation",candidateCataloguePeriodRelations(c.timing.periodDays,t.timing.periodDays))
            }))
        return Catalogue(tceListUrl, compared, toi.size, hosts.size, ctoi?.first, ctoi?.second, membership, metadata, ta + ca.orEmpty())
    }

    private class CoherentReviewSliceExpired : Exception()

    private class PendingGrid(val receipt: JSONObject, val completed: List<JSONObject>, val blocked: Boolean = false) : Exception()

    /** A replay can reach a previously sealed candidate again after a crash in
     * the residual pass. Keep the first review time only for the same public
     * plan, pass and exact scientific payload. A changed input is a hard stop. */
    private fun publicReviewTime(dir: File, plan: String, pass: Int, row: JSONObject): Long {
        check(BuildConfig.APPLICATION_ID=="com.synthesis.research.offline")
        check(!row.has("reviewedAt") && pass>0 && plan.matches(Regex("[0-9a-f]{64}")))
        val identity=sha(("PUBLIC_REVIEW_TIME_V1\n"+plan+"\n"+pass+"\n"+row.toString()).toByteArray(Charsets.UTF_8))
        val path=File(dir,"public-review-time-v1-$pass")
        val journal=android.util.AtomicFile(path)
        if (!path.exists() && !File(dir,path.name+".bak").exists()) {
            val created=System.currentTimeMillis()
            check(created>0)
            val payload=identity+"\n"+created
            val out=journal.startWrite()
            try {
                out.write((payload+"\n"+sha(payload.toByteArray(Charsets.UTF_8))).toByteArray(Charsets.UTF_8))
                out.fd.sync()
                journal.finishWrite(out)
            } catch (e:Throwable) {
                journal.failWrite(out)
                throw e
            }
        }
        check(path.length()<=160)
        val fields=journal.readFully().toString(Charsets.UTF_8).split('\n')
        check(fields.size==3 && fields[0]==identity)
        val time=fields[1].toLong()
        check(time>0 && fields[1]==time.toString() &&
            fields[2]==sha((identity+"\n"+time).toByteArray(Charsets.UTF_8)))
        return time
    }

    private suspend fun classify(
        p: HunterPair, state: State, checkpoints: File, inputDigest: String,
        campaign: HunterDiscoveryCampaign, seedPair:String, publicNative:Boolean=false, sliceExpired: () -> Boolean,
    ): Search {
        require(campaign != HunterDiscoveryCampaign.SINGLE_DIP_REVIEW)
        state.analysisTrace.note("MONO_SCREEN","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
        val preflight = if (campaign != HunterDiscoveryCampaign.INDEX_ROSTER) {
            state.analysisTrace.note("CAMPAIGN_PREFLIGHT","STARTED_OUTCOME_UNRESOLVED",atPass=0)
            catalogue(p, state, campaign.researchOnly).also { state.analysisTrace.note("CAMPAIGN_PREFLIGHT","RETURNED_CATALOG_COVERAGE",it.coverage(p.tic),0) }
        } else {
            state.analysisTrace.note("CAMPAIGN_PREFLIGHT","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
            null
        }
        val selection = preflight?.let { source ->
            campaign.eligibility(source.membership) to source.coverage(p.tic)
        }
        if (selection != null && selection.first != CampaignEligibility.ELIGIBLE) {
            return Search(HunterStatus.of(if (selection.first == CampaignEligibility.CATALOG_INCOMPLETE)
                Kind.CAMPAIGN_UNVERIFIED else Kind.CAMPAIGN_OUT_OF_SCOPE),
                campaignSelection = selection.second.put("eligibility", selection.first.name))
        }
        val native = campaign != HunterDiscoveryCampaign.INDEX_ROSTER || publicNative
        state.analysisTrace.note("PHOTOMETRY_A","STARTED_OUTCOME_UNRESOLVED",atPass=0)
        val a = photometryGroup(p.discovery, state, HunterDownloadProduct.FITS_A, native)
        // Quality and conditional contrast evidence are computed exclusively
        // from admitted A before loading B. They are never promotion filters.
        val priorityContext=currentCoroutineContext()
        val priority=HunterWindowEvidence.photometryPriority(a.data) {
            priorityContext.ensureActive();state.checkActive()
        }
        val quality=JSONObject().put("policy",HunterWindowEvidence.PRIORITY_REVISION)
            .put("scope","DISCOVERY_A_QUALITY_EVIDENCE_ONLY_NOT_SELECTION_GATE")
            .put("usesValidationPhotometry",false).put("reordersCurrentCursor",false)
            .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
            .put("sourceAProducts",org.json.JSONArray(a.sectors.map{sector->JSONObject()
                .put("filename",sector.product.filename).put("sha256",sector.observation.digest)}))
            .put("status",if(priority==null)"UNAVAILABLE" else "MEASURED_CONDITIONAL_DESCRIPTIVE_ONLY")
        if(priority!=null) quality.put("admittedCadences",priority.admittedCadences)
            .put("spanDays",priority.spanDays).put("weighting",priority.weighting)
            .put("referenceDurations",org.json.JSONArray(priority.scenarios.map{x->JSONObject()
                .put("durationHours",x.durationHours).put("timeBaselineBlocks",x.timeBaselineBlocks)
                .put("blocksWithAnyCadence",x.blocksWithAnyCadence).put("bracketedBlocks",x.bracketedBlocks)
                .put("bracketedInsideCadences",x.bracketedInsideCadences)
                .put("bracketedBaselineCadences",x.bracketedBaselineCadences)
                .put("medianSignedContrastPpm",x.medianSignedContrastPpm?:JSONObject.NULL)
                .put("empiricalContrastMadPpm",x.empiricalContrastMadPpm?:JSONObject.NULL)
                .put("medianConditionalWhiteErrorPpm",x.medianConditionalWhiteErrorPpm?:JSONObject.NULL)
                .put("referenceContrastScalePpm",x.referenceContrastScalePpm?:JSONObject.NULL)
                .put("illustrative100PpmContrastRatio",x.illustrative100PpmContrastRatio?:JSONObject.NULL)}))
        state.analysisTrace.note("PHOTOMETRY_A","RETURNED_ADMITTED_SERIES",
            JSONObject().put("cadences",a.data.size).put("photometricPriorityEvidence",quality),0)
        // A/B geometry constrains the valid test domain for every roster.
        // B supplies its observation span, never any flux to the discovery fit.
        state.analysisTrace.note("PHOTOMETRY_B","STARTED_OUTCOME_UNRESOLVED",atPass=0)
        val holdout = photometryGroup(p.validation, state, HunterDownloadProduct.FITS_B, native)
        state.analysisTrace.note("PHOTOMETRY_B","RETURNED_ADMITTED_SERIES",JSONObject().put("cadences",holdout.data.size),0)
        if (holdout.data.first().btjd <= a.data.last().btjd || a.hashes.any { it in holdout.hashes })
            return Search(HunterStatus.of(Kind.OVERLAPPING))
        var catalog: Catalogue? = preflight
        var residualA = a.data
        var residualB: List<RawFitsCadence>? = null
        val rows = mutableListOf<JSONObject>()
        val masks = mutableListOf<HunterEphemeris>()
        val completedGrids = mutableListOf<JSONObject>()
        // Exact selected product order and observed FITS identities, not an
        // assertion that every possible adaptive observation plan was searched.
        val selectedProductsScope = JSONObject().put("scope","SELECTED_AB_PRODUCTS_IN_EXECUTION_ORDER_V1")
            .put("tic",p.tic).put("campaign",campaign.name).put("seedPair",seedPair)
            .put("discoveryProducts",org.json.JSONArray(a.sectors.map { sector ->
                JSONObject().put("sector",sector.product.sector).put("filename",sector.product.filename)
                    .put("sha256",sector.observation.digest)
            }))
            .put("validationProducts",org.json.JSONArray(holdout.sectors.map { sector ->
                JSONObject().put("sector",sector.product.sector).put("filename",sector.product.filename)
                    .put("sha256",sector.observation.digest)
            }))
        val selectedProductsScopeSha=HunterTargetOutcomeReceipt.canonicalEvidenceSha256(selectedProductsScope)
        var shortBandReview: JSONObject? = null
        var hasReviewBox = false
        fun retainPassReview(review: JSONObject, lane: String): String {
            val receipt = JSONObject().put("schema","SINTESYS_HUNTER_UNPROMOTED_V1")
                        .put("receiptWriterBuild", receiptWriterBuild())
                .put("tic",p.tic).put("campaign",campaign.name).put("reviewLane",lane)
                .put("seedPair",seedPair).put("reviewPass",state.analysisTrace.activePass())
                .put("analysisRevision",HunterDiscoveryCampaign.PERIODIC_REVIEW_REVISION)
                .put("inputIdentity",inputDigest).put("inputIdentitySha256",sha(inputDigest.toByteArray(Charsets.UTF_8)))
                .put("discoveryProducts",a.receipt()).put("validationProducts",holdout.receipt())
                .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED").put("fppStatus","UNAVAILABLE_NOT_ESTIMATED")
                .put("nfppStatus","UNAVAILABLE_NOT_ESTIMATED").put("diagnostic",review)
            val payload = receipt.toString().toByteArray(Charsets.UTF_8)
            checkResources(payload.size)
            state.checkActive()
            return try {
                state.recordUnpromoted(HunterSignalHistory.persistUnpromoted(File(context.noBackupFilesDir,"hunter-unpromoted-v1"),payload)).also { hash ->
                    state.analysisTrace.reviewReceipt(lane,hash,review.opt("status"))
                }
            } catch (e: IOException) {
                throw HunterResumableTransport.LocalStorage(e)
            }
        }
        fun retainShortReview(review: JSONObject): String = retainPassReview(review,"SHORT_PERIOD")
        fun terminal(kind: Kind, unvetted: JSONObject? = null): Search {
            state.analysisTrace.closePass(kind.name)
            val evidence = unvetted ?: shortBandReview?.let { JSONObject() }
            shortBandReview?.let { evidence?.put("shortPeriodReview", it) }
            if (evidence != null) {
                val hasStandardFit = evidence.optJSONObject("dominantTrial") != null ||
                    (evidence.optJSONArray("alternateBoxTrials")?.length() ?: 0) > 0
                val fits = hasStandardFit || hasReviewBox
                evidence.put("evidenceClass", when {
                    kind in setOf(Kind.A_ECLIPSE_WARNING, Kind.B_ECLIPSE_WARNING, Kind.B_CONTROL_ALERT) ->
                        "CONTRARY_INDICATOR_NOT_ASTROPHYSICAL_REJECTION"
                    kind == Kind.RESIDUAL_INSUFFICIENT -> "INSUFFICIENT_OBSERVATIONS_FOR_NEXT_PASS"
                    !fits -> "NO_ESTIMABLE_TRIAL"
                    else -> "INSUFFICIENT_EVIDENCE_FOR_PROMOTION"
                })
                if (hasStandardFit || kind == Kind.RESIDUAL_INSUFFICIENT) {
                    evidence.put("discoveryProducts", a.receipt()).put("validationProducts", holdout.receipt())
                }
            }
            return Search(HunterStatus.of(kind), rows.toList(), completedGrids.toList(), evidence,
                campaignSelection = selection?.second?.put("eligibility", CampaignEligibility.ELIGIBLE.name))
        }
        val limit = if (p.multi) HunterResiduals.MULTI_GRID_WORK else HunterResiduals.MAX_GRID_WORK
        val gridWorkChunks = HunterExecutionPolicy.GridWorkChunks(limit)
        var pass = 1
        while (true) {
            currentCoroutineContext().ensureActive()
            state.analysisTrace.beginPass(pass,native)
            val baseline = residualA.last().btjd - residualA.first().btjd
            val availableB = residualB ?: holdout.data
            val spanB = availableB.last().btjd - availableB.first().btjd
            val cadenceContext=currentCoroutineContext()
            val passCadenceOrderA by lazy(LazyThreadSafetyMode.NONE) {
                HunterTargetOutcomeReceipt.cadenceOrderSha256(residualA){
                    cadenceContext.ensureActive();state.checkActive()}
            }
            val passCadenceOrderB by lazy(LazyThreadSafetyMode.NONE) {
                HunterTargetOutcomeReceipt.cadenceOrderSha256(availableB){
                    cadenceContext.ensureActive();state.checkActive()}
            }
            val standard = HunterResiduals.periodWindow(baseline, spanB, pass)
                ?: run {
                    state.analysisTrace.note("STANDARD","NO_ELIGIBLE_WINDOW",JSONObject()
                        .put("reason","STANDARD_PERIOD_WINDOW_UNAVAILABLE").put("discoverySpanDays",baseline)
                        .put("validationSpanDays",spanB))
                    return terminal(Kind.RESIDUAL_INSUFFICIENT)
                }
            // Research-only retention of the original odd/even and secondary estimator's
            // actual operands, including insufficient coverage. Never refit a B clock.
            fun morphologyReview(route:String,points:List<RawFitsCadence>,period:Double,epoch:Double,
                duration:Double,check:()->Unit,
                retain:((JSONObject)->Unit)?=null):TessFitsLightCurveEngine.OddEvenSecondaryStats {
                if(state.researchCapture==null || retain==null)
                    return engine.computeOddEvenAndSecondary(points,period,epoch,duration)
                var operands:TessFitsLightCurveEngine.MorphologyOperands?=null
                val result=engine.computeOddEvenAndSecondary(points,period,epoch,duration) {
                    require(operands==null);operands=it
                }
                check()
                val series=HunterBlsCheckpoint.identity(
                    "HUNTER_MORPHOLOGY_RESEARCH_V1:$route:${epoch.toRawBits()}:${duration.toRawBits()}",
                    pass,period,period,1,points,checkActive=check)
                val evidence=morphologyOperandsReceipt(checkNotNull(operands),result)
                    .put("route",route).put("inputSeriesSha256",series.joinToString(""){"%02x".format(it)})
                    .put("periodBits",period.toRawBits().toString()).put("epochBits",epoch.toRawBits().toString())
                    .put("durationHoursBits",duration.toRawBits().toString())
                require(validMorphologyOperandsReceipt(evidence))
                retain(evidence)
                return result
            }
            // Fixed A ephemeris; per-sector model sensitivity only. These conditional
            // errors are not calibrated and do not change repeatPass or promotion.
            fun pooledEvidence(period: Double, epoch: Double, duration: Double,
                               discovery: List<RawFitsCadence>, validation: List<RawFitsCadence>,
                               check: () -> Unit): JSONObject {
                val result = JSONObject().put("scope","FIXED_A_EPHEMERIS_MODEL_SENSITIVITY_NOT_FAP_OR_PROMOTION")
                if (!native) return result.put("status","UNAVAILABLE_GROUPED_EXPOSURE")
                fun sides(group: Group, used: List<RawFitsCadence>): org.json.JSONArray = org.json.JSONArray(group.sectors.map { sector ->
                    check()
                    val all = sector.observation.data
                    val within = used.filter { it.btjd >= all.first().btjd && it.btjd <= all.last().btjd }
                    val values = HunterCorrelatedTransitDiagnostic.fixedPhaseSensitivity(within,period,epoch,duration,120.0/86400,check)
                    JSONObject().put("sector",sector.product.sector).put("nominalRectangularExposureSeconds",120)
                        .put("modelParametersEstimated",false)
                        .put("phaseFits",values?.let { entries -> org.json.JSONArray(entries.map { x ->
                            JSONObject().put("scenario",x.model).put("phase",x.phase)
                                .put("referenceAmplitudePpm",x.noise.amplitude*1e6)
                                .put("referenceCorrelationDays",x.noise.correlationDays)
                                .put("coveredWindows",x.coveredWindows)
                                .put("conditionalDepthPpm",x.fit?.secondaryDepth?.times(1e6) ?: JSONObject.NULL)
                                .put("conditionalErrorPpm",x.fit?.secondaryConditionalError?.times(1e6) ?: JSONObject.NULL)
                                .put("usedRows",x.fit?.rows ?: JSONObject.NULL)
                        }) } ?: JSONObject.NULL)
                })
                return result.put("A",sides(a,discovery)).put("B",sides(holdout,validation))
            }
            // Joint GLS of the primary and shifted controls with the same A-frozen
            // covariance. B contributes neither to nomination nor to geometry fit.
            // This evidence is not a promotion criterion or an FAP.
            fun noiseTrialReceipt(capture:HunterNoiseEstimator.ResearchCapture,period:Double,epoch:Double,duration:Double):JSONObject {
                val r=capture.receipt()
                fun word(v:Double?):Any=v?.toRawBits()?.let{java.lang.Long.toUnsignedString(it,16).padStart(16,'0')}?:JSONObject.NULL
                fun noise(n:HunterCorrelatedTransitDiagnostic.Noise?) = n?.let {
                    JSONObject().put("amplitudeBits",word(it.amplitude)).put("tauDaysBits",word(it.correlationDays))
                        .put("jitterBits",word(it.jitter))
                }?:JSONObject.NULL
                return JSONObject().put("status",r.status).put("scope","DISCOVERY_A_ONLY_ORDERED_NOISE_TRIAL_CUSTODY")
                    .put("outsidePrimarySeriesSha256",r.inputSha256?:JSONObject.NULL).put("rows",r.rows)
                    .put("periodBits",word(period)).put("epochBits",word(epoch)).put("durationHoursBits",word(duration))
                    .put("visited",r.visited).put("finite",r.finite).put("unavailable",r.unavailable)
                    .put("orderedTrialsSha256",r.orderedSha256).put("maximumLikelihoodBits",word(r.maximum))
                    .put("whiteMaximumLikelihoodBits",word(r.whiteMaximum)).put("selected",noise(r.selected?.noise))
                    .put("whiteSelected",noise(r.selected?.whiteNoise)).put("calibrationEligible",false)
                    .put("nominationUsesHoldoutFlux",false)
            }
            fun jointControlEvidence(period: Double, epoch: Double, duration: Double, aReferenceDepth: Double,
                check: () -> Unit, estimate: HunterNoiseEstimator.Estimate? = null, noiseReceipt:JSONObject?=null): JSONObject {
                val receipt = JSONObject().put("scope","FIXED_A_JOINT_CONTROL_STACK_REVIEW_ONLY")
                    .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED").put("promotion",false)
                    .put("nominationUsesHoldoutFlux",false)
                receipt.put("detectabilityStatus","UNAVAILABLE_NOT_EVALUATED")
                if (!native || pass != 1) return receipt.put("status","UNAVAILABLE_NON_NATIVE_OR_RESIDUAL")
                fun checked() {
                    check()
                    if (sliceExpired()) throw CoherentReviewSliceExpired()
                }
                return try {
                    checked()
                    val exposure=120.0/86400
                    val estimated = if(estimate!=null) {
                        receipt.put("A_noiseTrialCustody",noiseReceipt?:JSONObject.NULL)
                        estimate
                    } else {
                        val capture=HunterNoiseEstimator.ResearchCapture()
                        val fitted=HunterNoiseEstimator.estimateCaptured(residualA,period,epoch,duration/24,exposure,capture,::checked)
                        receipt.put("A_noiseTrialCustody",noiseTrialReceipt(capture,period,epoch,duration))
                        fitted
                    } ?: return receipt.put("status","UNAVAILABLE_NO_ESTIMABLE_A_COVARIANCE")
                    val aIntervals = a.sectors.map { sector ->
                        val data=sector.observation.data
                        HunterHeldoutStack.SectorInterval(sector.product.sector,data.first().btjd,data.last().btjd)
                    }
                    val bInputs=holdout.sectors.map { sector ->
                        val data=sector.observation.data
                        HunterHeldoutStack.SectorInput(sector.product.sector,availableB.filter {
                            it.btjd>=data.first().btjd && it.btjd<=data.last().btjd
                        })
                    }
                    val result=HunterHeldoutStack.coherentReview(aIntervals,bInputs,period,epoch,duration/24,
                        exposure,estimated.noise,::checked)
                    fun finite(x: Double?): Any = x?.takeIf{it.isFinite()} ?: JSONObject.NULL
                    fun evidence(value: HunterHeldoutStack.Evidence?): Any = value?.let {
                        JSONObject().put("sectors",org.json.JSONArray(it.sectors))
                            .put("signedDepthPpm",finite(it.depth*1e6))
                            .put("conditionalErrorUpperBoundUnknownSectorCovariancePpm",
                                finite(it.covarianceAgnosticConditionalErrorUpperBound*1e6))
                            .put("independenceOnlyConditionalErrorPpm",finite(it.independenceOnlyConditionalError*1e6))
                            .put("minSectorDepthPpm",finite(it.minimumDepth*1e6))
                            .put("maxSectorDepthPpm",finite(it.maximumDepth*1e6))
                    } ?: JSONObject.NULL
                    // No arbitrary observing target or score is imposed by the
                    // worker. A caller may specify an explicit ObservationGoal
                    // to the numerical API; in this receipt retain the exact
                    // information inputs for an idealized planning computation.
                    val detectability=HunterHeldoutStack.detectability(result,aReferenceDepth,state.observationGoal)
                    receipt.put("detectabilityStatus",detectability.status)
                        .put("detectability",JSONObject()
                            .put("scope","FIXED_A_CONDITIONAL_INFORMATION_NO_PROMOTION_NO_FAP")
                            .put("status",detectability.status)
                            .put("referenceDepthPpm",finite(detectability.referenceDepth?.times(1e6)))
                            .put("referenceDepthOrigin","A_ONLY_BOX_NOMINATION_NOT_CONFIRMED")
                            .put("informationUnits","inverse_fractional_relative_flux_squared")
                            .put("coverageMeaning","selected_sector_fit_and_sampled_template_support_not_full_transit_coverage")
                            .put("sectors",org.json.JSONArray(detectability.sectors.map { ds ->
                                JSONObject().put("sector",ds.sector).put("rows",ds.rows)
                                    .put("primaryTemplateRows",ds.primaryTemplateRows)
                                    .put("coveredPrimarySectorWindows",ds.coveredPrimarySectorWindows)
                                    .put("conditionalDepthErrorPpm",finite(ds.conditionalDepthError*1e6))
                                    .put("conditionalDepthInformation",finite(ds.conditionalDepthInformation))
                                    .put("expectedConditionalScoreAtAReferenceDepth",finite(ds.expectedConditionalScoreAtReferenceDepth))
                            }))
                            .put("primary",evidence(detectability.primary))
                            .put("independenceOnlyDepthInformation",finite(detectability.independenceOnlyDepthInformation))
                            .put("conservativeDepthInformationLowerBound",finite(detectability.conservativeDepthInformationLowerBound))
                            .put("independenceOnlyExpectedConditionalScore",finite(detectability.independenceOnlyExpectedConditionalScore))
                            .put("conservativeExpectedConditionalScore",finite(detectability.conservativeExpectedConditionalScore))
                            .put("actualWithinSectorConditionalInformation",finite(detectability.actualWithinSectorConditionalInformation))
                            .put("goal",detectability.requirement.let { requirement ->
                                JSONObject().put("status",requirement.status)
                                    .put("requestedMaximumConditionalDepthErrorPpm",
                                        finite(requirement.requested?.maximumConditionalDepthError?.times(1e6)))
                                    .put("requestedMinimumExpectedConditionalScore",
                                        finite(requirement.requested?.minimumExpectedConditionalScore))
                                    .put("targetConditionalDepthErrorPpm",finite(requirement.targetConditionalDepthError?.times(1e6)))
                                    .put("targetDepthInformation",finite(requirement.targetDepthInformation))
                                    .put("conditionalGoalMetUnderErrorUpperBound",
                                        requirement.conditionalGoalMetUnderErrorUpperBound ?: JSONObject.NULL)
                                    .put("additionalIndependentDepthInformation",finite(requirement.additionalIndependentDepthInformation))
                                    .put("equivalentAdditionalCurrentInformationBlocks",finite(requirement.equivalentAdditionalCurrentInformationBlocks))
                            })
                            .put("additionalInformationBasis",when {
                                detectability.primary==null -> "UNAVAILABLE_INCOMPLETE_OR_INVALID_OBSERVATIONS"
                                detectability.actualWithinSectorConditionalInformation==null ->
                                    "UNAVAILABLE_UNKNOWN_CROSS_SECTOR_DEPENDENCE"
                                else -> "SINGLE_SECTOR_IDEALIZED_FUTURE_INDEPENDENCE_ONLY"
                            })
                            .put("futureObservationCount","UNAVAILABLE_NO_FUTURE_COVARIANCE_OR_COVERAGE"))
                    receipt.put("status",result.status).put("allSelectedSectorsFit",result.allSelectedSectorsFit)
                        .put("periodDays",period).put("epochBtjd",epoch).put("durationHours",duration)
                        .put("A_noiseAmplitudePpm",finite(estimated.noise.amplitude*1e6))
                        .put("A_noiseCorrelationDays",finite(estimated.noise.correlationDays))
                        .put("A_noiseJitterPpm",finite(estimated.noise.jitter*1e6))
                        .put("A_covarianceFitAtBoundary",estimated.boundary)
                        .put("B_sectors",org.json.JSONArray(result.sectors.map { sector ->
                            JSONObject().put("sector",sector.sector).put("fit",sector.fit?.let { f ->
                                JSONObject().put("rows",f.rows).put("phases",org.json.JSONArray(f.phases.map { phase ->
                                    JSONObject().put("phase",phase.phase).put("coveredWindows",phase.coveredWindows)
                                        .put("templateRows",phase.templateRows).put("signedDepthPpm",finite(phase.signedDepth*1e6))
                                        .put("conditionalErrorPpm",finite(phase.conditionalError*1e6))
                                        .put("primaryMinusControlPpm",finite(phase.primaryMinusControlDepth?.times(1e6)))
                                        .put("differenceConditionalErrorPpm",finite(phase.differenceConditionalError?.times(1e6)))
                                })).put("cycleConsistency",f.cycleConsistency?.let { consistency ->
                                    JSONObject().put("scope","A_FROZEN_NEAREST_CYCLE_INNOVATION_BLOCKS_REVIEW_ONLY")
                                        .put("conditionalPrimaryScore",finite(consistency.conditionalPrimaryScore))
                                        .put("primaryInformation",finite(consistency.primaryInformation))
                                        .put("sumObservedScore",finite(consistency.sumObservedScore))
                                        .put("cycles",org.json.JSONArray(consistency.cycles.map { c ->
                                            JSONObject().put("cycle",c.cycle).put("rows",c.rows)
                                                .put("primaryTemplateRows",c.primaryTemplateRows)
                                                .put("informationFraction",finite(c.informationFraction))
                                                .put("observedScore",finite(c.observedScore))
                                                .put("expectedScore",finite(c.expectedScore))
                                                .put("consistencyResidual",finite(c.consistencyResidual))
                                                .put("conditionalResidualError",finite(c.conditionalResidualError))
                                                .put("leaveOneInnovationBlockDepthPpm",finite(c.leaveOneBlockDepth?.times(1e6)))
                                                .put("leaveOneInnovationBlockConditionalErrorPpm",finite(c.leaveOneBlockConditionalError?.times(1e6)))
                                        }))
                                } ?: JSONObject.NULL)
                            } ?: JSONObject.NULL)
                        }))
                        .put("pooledCycles",result.pooledCycles?.let { pooled ->
                            JSONObject().put("scope","FIXED_A_COMMON_DEPTH_UNKNOWN_CROSS_SECTOR_COVARIANCE_REVIEW_ONLY")
                                .put("primary",evidence(pooled.primary))
                                .put("conservativeConditionalScore",finite(pooled.conservativeConditionalScore))
                                .put("independenceOnlyConditionalScore",finite(pooled.independenceOnlyConditionalScore))
                                .put("sumObservedDepthContributionPpm",finite(pooled.sumObservedDepthContribution*1e6))
                                .put("cycles",org.json.JSONArray(pooled.cycles.map { c ->
                                    JSONObject().put("sector",c.sector).put("cycle",c.cycle).put("rows",c.rows)
                                        .put("primaryTemplateRows",c.primaryTemplateRows)
                                        .put("informationFraction",finite(c.informationFraction))
                                        .put("observedDepthContributionPpm",finite(c.observedDepthContribution*1e6))
                                        .put("expectedDepthContributionPpm",finite(c.expectedDepthContribution*1e6))
                                        .put("commonDepthResidualPpm",finite(c.commonDepthResidual*1e6))
                                        .put("residualErrorUpperBoundUnknownSectorCovariancePpm",
                                            finite(c.residualErrorUpperBoundUnknownSectorCovariance*1e6))
                                        .put("independenceOnlyResidualErrorPpm",finite(c.independenceOnlyResidualError*1e6))
                                        .put("excludeInnovationBlock",evidence(c.excludeInnovationBlock))
                                }))
                        } ?: JSONObject.NULL)
                        .put("fixedPhaseStack",org.json.JSONArray(result.phases.map { phase ->
                            JSONObject().put("phase",phase.phase).put("coveredSectorWindows",phase.coveredSectorWindows)
                                .put("signedDepth",evidence(phase.signedDepth))
                                .put("primaryMinusControl",evidence(phase.primaryMinusControl))
                                .put("leaveOneSectorOut",org.json.JSONArray(phase.leaveOneSectorOut.map(::evidence)))
                        }))
                } catch (_: CoherentReviewSliceExpired) {
                    receipt.put("status","INCOMPLETE_TIME_SLICE")
                }
            }

            fun referenceEvidence(period: Double, epoch: Double, duration: Double, depth: Double,
                                  check: () -> Unit): JSONObject {
                val receipt = JSONObject().put("scope","FIXED_A_CROSS_TREND_REVIEW_NO_PROMOTION")
                    .put("trend","SAVGOL_721_2_GAP5_3ITER_3SIGMA_NATIVE120")
                    .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
                // SWEET uses original measured flux, independently per sector;
                // do not transform its descriptive amplitude ratio into a veto.
                if (pass == 1) {
                    fun sweetSides(group: Group) = org.json.JSONArray(group.sectors.map { sector ->
                        check()
                        val fit = if (sliceExpired()) null else sector.observation.wotanInput?.sweet(
                            period,epoch,duration/24,check)
                        JSONObject().put("sector",sector.product.sector).put("fitsSha256",sector.observation.digest)
                            .put("status",if (fit == null) "UNAVAILABLE_OR_DEFERRED" else "EVALUATED")
                            .put("fits",fit?.let { values -> org.json.JSONArray(values.map { v ->
                                JSONObject().put("nominalPeriodDays",v.nominalPeriodDays)
                                    .put("effectiveFitPeriodDays",v.effectiveFitPeriodDays)
                                    .put("amplitudePpm",v.amplitudePpm)
                                    .put("residualScaleErrorPpm",v.residualScaleErrorPpm)
                                    .put("nominalAmplitudeRatioNotCalibrated",v.nominalAmplitudeRatio ?: JSONObject.NULL)
                                    .put("outOfTransitRows",v.usedRows)
                            }) } ?: JSONObject.NULL)
                    })
                    receipt.put("sweetReview",JSONObject().put("scope","RAW_PDCSAP_FIXED_A_DESCRIPTIVE_NO_VETO_OR_FAP")
                        .put("upstreamCommit","e752373d025efafd764a2534121ff682e6c4b28c")
                        .put("method","EXOVETTER_SWEET_CONSTANT_WEIGHT_SIN_COS")
                        .put("A",sweetSides(a)).put("B",sweetSides(holdout)))
                } else receipt.put("sweetReview",JSONObject().put("scope","RESIDUAL_UNAVAILABLE_OTHER_SIGNALS_NOT_REMOVED"))
                if (!native || pass != 1) return receipt.put("status","UNAVAILABLE_NON_NATIVE_OR_RESIDUAL")
                // This discriminator uses the admitted A/B samples, not the
                // optional reference-trend alignment. Retain its own evidence
                // even if Wotan, covariance or alternate trend is unavailable.
                // Reuse the same frozen secondary phase in the conditional
                // fits rather than scanning the identical grid twice.
                fun ppm(value: Double): Any = (value*1e6).takeIf { it.isFinite() } ?: JSONObject.NULL
                fun measure(m: HunterSecondaryModelShift.Measurement?) = m?.let {
                    JSONObject().put("phase",it.phase).put("depthPpm",ppm(it.depth))
                        .put("conditionalWhiteErrorPpm",ppm(it.conditionalError))
                        .put("inside",it.inside).put("outside",it.outside)
                } ?: JSONObject.NULL
                val secondaryCapture=if(state.researchCapture!=null)HunterSecondaryModelShift.ResearchCapture() else null
                val shift = if(secondaryCapture==null)
                    HunterSecondaryModelShift.evaluate(residualA,availableB,epoch,period,duration,check)
                    else HunterSecondaryModelShift.evaluateCaptured(residualA,availableB,epoch,period,duration,secondaryCapture,check)
                receipt.put("secondaryModelShift",shift?.let {
                    JSONObject().put("scope","A_ONLY_SECONDARY_PHASE_RANKED_BOX_NOT_DAVE_FAP")
                        .put("A",measure(it.discovery)).put("B_fixedASecondaryPhase",measure(it.validation))
                } ?: JSONObject.NULL)
                secondaryCapture?.receipt()?.let { evidence ->
                    fun sourceDigest(rows:List<RawFitsCadence>,side:String):String =
                        HunterBlsCheckpoint.identity("HUNTER_SECONDARY_RESEARCH_V1:$side:${epoch.toRawBits()}:${duration.toRawBits()}",
                            pass,period,period,1,rows,checkActive=check).joinToString(""){"%02x".format(it)}
                    receipt.put("secondaryResearchOperands",JSONObject()
                        .put("scope","ACTUAL_A_SECONDARY_CENTER_VISITS_NOT_CALIBRATED_FAP")
                        .put("status",evidence.status).put("visitedCenters",evidence.visitedCenters)
                        .put("unavailableCenters",evidence.unavailableCenters)
                        .put("finiteCenters",evidence.finiteCenters)
                        .put("nonrepresentableCenters",evidence.nonrepresentableCenters)
                        .put("positiveDepthCenters",evidence.positiveDepthCenters)
                        .put("maximumFiniteSignedContrast",evidence.maximumFiniteSignedContrast?:JSONObject.NULL)
                        .put("minimumFiniteSignedContrast",evidence.minimumFiniteSignedContrast?:JSONObject.NULL)
                        .put("orderedAOperandsSha256",evidence.orderedAOperandsSha256)
                        .put("recordBytes",41).put("periodBits",period.toRawBits().toString())
                        .put("epochBits",epoch.toRawBits().toString()).put("durationHoursBits",duration.toRawBits().toString())
                        .put("A_inputRows",residualA.size).put("B_inputRows",availableB.size)
                        .put("A_inputSeriesSha256",sourceDigest(residualA,"A"))
                        .put("B_inputSeriesSha256",sourceDigest(availableB,"B"))
                        .put("A_selected",measure(evidence.selectedA)).put("B_fixedASelectedPhase",measure(evidence.fixedB))
                        .put("B_evaluated",evidence.bEvaluated).put("nominationUsesHoldoutFlux",false)
                        .put("calibrationEligible",false))
                }
                // Independent covariance and geometry review uses the original
                // measured rows, even when the alternate trend cannot be aligned.
                val exposure = 120.0/86400
                val shapes = HunterConditionalReview.shapes(period,epoch,duration,depth)
                if (shapes.isNotEmpty()) {
                    val noiseCapture=HunterNoiseEstimator.ResearchCapture()
                    val estimated = HunterNoiseEstimator.estimateCaptured(residualA,period,epoch,duration/24,exposure,noiseCapture,check)
                    val noiseCustody=noiseTrialReceipt(noiseCapture,period,epoch,duration)
                    val conditional = JSONObject().put("scope","DISCOVERY_A_ONLY_OU_PLUS_JITTER_AND_CONDITIONAL_GEOMETRY_NOT_PROMOTION")
                        .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
                    fun finite(x: Double?): Any = x?.takeIf{it.isFinite()} ?: JSONObject.NULL
                    fun depthFit(f: HunterCorrelatedTransitDiagnostic.Fit?) = f?.let {
                        JSONObject().put("firstDepthPpm",finite(it.primaryDepth*1e6))
                            .put("secondDepthPpm",finite(it.secondaryDepth*1e6))
                            .put("firstConditionalErrorPpm",finite(it.primaryConditionalError*1e6))
                            .put("secondConditionalErrorPpm",finite(it.secondaryConditionalError*1e6))
                            .put("differenceConditionalErrorPpm",finite(it.depthDifferenceConditionalError*1e6))
                            .put("rows",it.rows)
                    } ?: JSONObject.NULL
                    conditional.put("A_noiseTrialCustody",noiseCustody)
                    conditional.put("shapeAssumptions",org.json.JSONArray(shapes.map { shape ->
                        val m=shape.model
                        JSONObject().put("name",shape.name).put("radiusRatioAssumed",m.radiusRatio)
                            .put("impactAssumed",m.impactParameter).put("u1Assumed",m.u1).put("u2Assumed",m.u2)
                            .put("aOverRConditional",m.aOverR)
                    }))
                    if (estimated == null) conditional.put("status","UNAVAILABLE_NO_ESTIMABLE_A_COVARIANCE")
                    else {
                        val noise = estimated.noise
                        conditional.put("status","ESTIMATED_ON_A_NOT_VALIDATED_AS_NOISE_LAW")
                            .put("amplitudePpm",finite(noise.amplitude*1e6))
                            .put("correlationDays",noise.correlationDays).put("jitterPpm",finite(noise.jitter*1e6))
                            .put("whiteComparatorJitterPpm",finite(estimated.whiteNoise.jitter*1e6))
                            .put("A_profileLogLikelihood",estimated.logLikelihood)
                            .put("A_whiteProfileLogLikelihood",estimated.whiteLogLikelihood)
                            .put("A_outOfTransitRows",estimated.rows).put("trials",estimated.trials)
                            .put("numericalBoundary",estimated.boundary)
                            .put("amplitudeUpper",estimated.amplitudeUpper).put("jitterUpper",estimated.jitterUpper)
                            .put("tauLowerDays",estimated.tauLowerDays).put("tauUpperDays",estimated.tauUpperDays)
                        val shiftPhase=shift?.discovery?.phase ?: .5
                        conditional.put("secondaryPhaseFrozenAOrHalfPhase",shiftPhase)
                        conditional.put("jointControlStack",jointControlEvidence(period,epoch,duration,depth,check,estimated,noiseCustody))
                        val fitsBySector=holdout.sectors.map { sector ->
                            check()
                            val points=availableB.filter{it.btjd>=sector.observation.data.first().btjd && it.btjd<=sector.observation.data.last().btjd}
                            val values=HunterConditionalReview.fit(points,shapes,noise,exposure,shiftPhase,check)
                            val ll=HunterNoiseEstimator.evaluate(points,period,epoch,duration/24,exposure,noise,check)
                            val white=HunterNoiseEstimator.evaluate(points,period,epoch,duration/24,exposure,estimated.whiteNoise,check)
                            Triple(sector.product.sector,values,JSONObject().put("sector",sector.product.sector)
                                .put("B_profileLogLikelihood_A_covariance",finite(ll))
                                .put("B_profileLogLikelihood_A_white",finite(white))
                                .put("fits",org.json.JSONArray(values.map { v -> JSONObject().put("shape",v.shape)
                                    .put("primarySecondary",depthFit(v.primarySecondary)).put("evenOdd",depthFit(v.parity)) })))
                        }
                        conditional.put("B",org.json.JSONArray(fitsBySector.map{it.third}))
                        conditional.put("B_conditionalStack",org.json.JSONArray(shapes.map { shape ->
                            val rows=fitsBySector.mapNotNull { (sector,values,_) ->
                                values.firstOrNull{it.shape==shape.name}?.primarySecondary?.let {
                                    HunterHeldoutStack.Measurement(sector,it.primaryDepth,it.primaryConditionalError)
                                }
                            }
                            val stack=HunterHeldoutStack.combine(rows)
                            JSONObject().put("shape",shape.name).put("includedSectors",org.json.JSONArray(rows.map{it.sector}))
                                .put("allSelectedSectorsFit",rows.size==fitsBySector.size && stack!=null)
                                .put("conditionalDepthPpm",finite(stack?.depth?.times(1e6)))
                                .put("conditionalErrorUpperBoundUnknownSectorCovariancePpm",finite(stack?.covarianceAgnosticConditionalErrorUpperBound?.times(1e6)))
                                .put("minSectorDepthPpm",finite(stack?.minimumDepth?.times(1e6)))
                                .put("maxSectorDepthPpm",finite(stack?.maximumDepth?.times(1e6)))
                        }))
                    }
                    receipt.put("individualCovarianceReview",conditional)
                }
                val wotan = JSONObject().put("scope","FIXED_A_CROSS_TREND_REVIEW_NO_PROMOTION")
                    .put("method","WOTAN_2_0_BIWEIGHT")
                    .put("upstreamCommit","207f4b6ba9224daffeebd4653fc69816836da84f")
                    .put("windowDays",0.5).put("gapDays",0.25)
                    .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
                // Prefer native data, keep the same A ephemeris and independent
                // B; this arm cannot choose candidates or override vetoes.
                class WotanSliceExpired : Exception()
                fun checkWotan() {
                    check()
                    if (sliceExpired()) throw WotanSliceExpired()
                }
                var wotanDeferred = false
                val wotanMorphology=mutableListOf<JSONObject>()
                val wotanReview = try {
                    checkWotan()
                    val wotanA = a.sectors.mapNotNull { checkWotan(); it.observation.wotanInput?.flatten(::checkWotan) }
                    val wotanB = holdout.sectors.mapNotNull { checkWotan(); it.observation.wotanInput?.flatten(::checkWotan) }
                    if (wotanA.size == a.sectors.size && wotanB.size == holdout.sectors.size)
                        HunterCrossTrendReview.evaluate(residualA,availableB,wotanA.flatten(),wotanB.flatten(),
                            epoch,period,duration,depth) { points ->
                            checkWotan()
                            val v = morphologyReview("WOTAN_CROSS_TREND_"+wotanMorphology.size,
                                points,period,epoch,duration,::checkWotan){wotanMorphology.add(it)}
                            PlanetHunterPolicy.passesVeto(v.oddEvenSigmaDiff,v.secondarySnr)
                        } else null
                } catch (_: WotanSliceExpired) {
                    wotanDeferred = true
                    null
                }
                if (wotanReview == null) wotan.put("status", if (wotanDeferred) "DEFERRED_TIME_SLICE_NOT_EVALUATED"
                    else "UNAVAILABLE_TREND_OR_CADENCE_ALIGNMENT")
                else wotan.put("status","EVALUATED")
                    .put("A_morphologyPass",wotanReview.alternate.aMorphology)
                    .put("B_morphologyPass",wotanReview.alternate.bMorphology)
                    .put("B_status",wotanReview.alternate.holdout.status)
                    .put("B_supported",wotanReview.alternate.holdout.supported)
                    .put("B_covered",wotanReview.alternate.holdout.covered)
                    .put("B_controls",wotanReview.alternate.holdout.control)
                    .put("B_controlCoverage",wotanReview.alternate.holdout.hasControlCoverage)
                    .put("corroboratedReviewOnly",wotanReview.corroboratedReview)
                if(state.researchCapture!=null)wotan.put("morphologyResearchEvidence",org.json.JSONArray(wotanMorphology))
                receipt.put("wotanAlternate",wotan)
                val aAlt = a.sectors.map { it.observation.referenceTrend ?: return receipt.put("status","UNAVAILABLE_REFERENCE_TREND") }.flatten()
                val bAlt = holdout.sectors.map { it.observation.referenceTrend ?: return receipt.put("status","UNAVAILABLE_REFERENCE_TREND") }.flatten()
                check()
                val crossMorphology=mutableListOf<JSONObject>()
                val review = HunterCrossTrendReview.evaluate(residualA,availableB,aAlt,bAlt,epoch,period,duration,depth) { points ->
                    check()
                    val v = morphologyReview("REFERENCE_CROSS_TREND_"+crossMorphology.size,points,period,epoch,duration,check) {
                        crossMorphology.add(it)
                    }
                    PlanetHunterPolicy.passesVeto(v.oddEvenSigmaDiff,v.secondarySnr)
                } ?: return receipt.put("status","UNAVAILABLE_UNMATCHED_CADENCES_OR_GEOMETRY")
                if(state.researchCapture!=null)receipt.put("morphologyResearchEvidence",org.json.JSONArray(crossMorphology))
                fun vote(v: HunterCrossTrendReview.Vote) = JSONObject()
                    .put("A_morphologyPass",v.aMorphology).put("B_morphologyPass",v.bMorphology)
                    .put("B_status",v.holdout.status).put("B_supported",v.holdout.supported)
                    .put("B_covered",v.holdout.covered).put("B_controls",v.holdout.control)
                    .put("B_controlCoverage",v.holdout.hasControlCoverage)
                receipt.put("status","EVALUATED").put("original",vote(review.original))
                    .put("alternate",vote(review.alternate)).put("corroboratedReviewOnly",review.corroboratedReview)
                if (review.corroboratedReview) {
                    fun fit(f: HunterCorrelatedTransitDiagnostic.Fit?) = f?.let {
                        JSONObject().put("firstDepthPpm",ppm(it.primaryDepth))
                            .put("secondDepthPpm",ppm(it.secondaryDepth))
                            .put("firstConditionalErrorPpm",ppm(it.primaryConditionalError))
                            .put("secondConditionalErrorPpm",ppm(it.secondaryConditionalError))
                            .put("depthDifferencePpm",ppm(it.secondaryDepth-it.primaryDepth))
                            .put("depthDifferenceConditionalErrorPpm",ppm(it.depthDifferenceConditionalError))
                            .put("rows",it.rows)
                    } ?: JSONObject.NULL
                    receipt.put("physicalScope","CONDITIONAL_UNIFORM_DISK_CIRCULAR_EDGE_ON_A_BOX_GEOMETRY")
                    val sectors = holdout.sectors.map { sector ->
                        check()
                        val entries = HunterCrossTrendReview.physical(checkNotNull(sector.observation.referenceTrend),
                            epoch,period,duration,depth,120.0/86400,shift?.discovery?.phase,check)
                        JSONObject().put("sector",sector.product.sector).put("fits",entries?.let { values ->
                            org.json.JSONArray(values.map { v -> JSONObject().put("scenario",v.scenario)
                                .put("referenceAmplitudePpm",v.noise.amplitude*1e6)
                                .put("referenceCorrelationDays",v.noise.correlationDays)
                                .put("primarySecondary",fit(v.primarySecondary)).put("evenOdd",fit(v.oddEven))
                                .put("secondaryAtASelectedPhase",fit(v.shiftedSecondary)) })
                        } ?: JSONObject.NULL)
                    }
                    receipt.put("physicalHoldout",org.json.JSONArray(sectors))
                }
                return receipt
            }
            fun qualifies(fit: TessFitsLightCurveEngine.BlsOutput, inBand: HunterResiduals.Window): Boolean =
                fit.isSignificant && fit.weightingMode == "WEIGHTED_FLUX_ERR" &&
                    HunterResiduals.coveragePass(pass, fit.distinctTransitEpochsCount) &&
                    fit.sde.isFinite() && fit.sde >= HunterResiduals.minimumSde(pass) &&
                    fit.bestPeriodDays.isFinite() && fit.bestPeriodDays in inBand.minimum..inBand.maximum &&
                    fit.bestEpochBtjd.isFinite() && fit.transitDurationHours.isFinite() &&
                    fit.transitDurationHours > 0.0 && fit.transitDurationHours < 6 * fit.bestPeriodDays
            suspend fun scanWindow(wanted: HunterResiduals.Window, shortReview: Boolean,
                resolution: HunterBlsResolution = HunterBlsResolution.STANDARD): Triple<TessFitsLightCurveEngine.BlsOutput, Int, ByteArray> {
                val denseReview = resolution == HunterBlsResolution.HALF_CELL_REVIEW
                val band = when {
                    denseReview -> "DENSE_PHASE_REVIEW_ONLY"
                    !shortReview -> "STANDARD"
                    wanted.minimum < HunterResiduals.SHORT_MIN_PERIOD_DAYS -> "ULTRA_REVIEW_ONLY"
                    else -> "SHORT_REVIEW_ONLY"
                }
                val revision = if (denseReview) "SINTESYS_BLS_512_PHASE_HALF_CELL_V1" else "SINTESYS_BLS_256_PHASE_V1"
                val appliedMaskSequence=org.json.JSONArray(masks.map { e -> JSONObject()
                    .put("tic",e.tic).put("periodBits",e.periodDays.toRawBits().toString())
                    .put("epochBits",e.epochBtjd.toRawBits().toString())
                    .put("durationHoursBits",e.durationHours.toRawBits().toString()) })
                val appliedMaskSequenceSha=HunterTargetOutcomeReceipt.canonicalEvidenceSha256(appliedMaskSequence)
                var spectrumIdentity: ByteArray? = null
                var gridValidationSeriesIdentity: String? = null
                fun executionScope() = JSONObject().put("schema","HUNTER_EXECUTED_GRID_SCOPE_V1")
                    .put("tic",p.tic).put("campaign",campaign.name).put("seedPair",seedPair)
                    .put("targetInputIdentitySha256",sha(inputDigest.toByteArray(Charsets.UTF_8)))
                    .put("selectedProductPlanSha256",selectedProductsScopeSha)
                    .put("appliedMaskSequenceSha256",appliedMaskSequenceSha).put("appliedMaskCount",masks.size)
                    // Explicitly producer-bound only: outer adaptive ordinal
                    // and mask-transition revalidation is not yet a full
                    // independently checked search-family contract.
                    .put("bindingStatus","PRODUCER_BOUND_SELECTED_EXECUTION_SCOPE_NOT_INDEPENDENTLY_RECONSTRUCTED")
                    .put("pass",pass).put("band",band).put("algorithmRevision",revision)
                    .put("phaseBins",resolution.phaseBins).put("maxWidthBins",resolution.maxWidthBins)
                    .put("minimumPeriodBits",wanted.minimum.toRawBits().toString())
                    .put("maximumPeriodBits",wanted.maximum.toRawBits().toString())
                    .put("requestedGridPoints",wanted.gridPoints)
                    .put("residualDiscoveryCadences",residualA.size).put("residualValidationCadences",availableB.size)
                    .put("residualDiscoveryCadenceOrderSha256",passCadenceOrderA)
                    .put("residualValidationCadenceOrderSha256",passCadenceOrderB)
                    .put("residualCadencePreimageStatus","PRODUCER_ORDER_DIGESTS_ONLY_ORIGINAL_ROW_BYTES_UNAVAILABLE")
                    .put("discoveryGridInputSha256",spectrumIdentity?.joinToString("") { "%02x".format(it) } ?: JSONObject.NULL)
                    .put("validationSeriesIdentitySha256",gridValidationSeriesIdentity ?: JSONObject.NULL)
                fun bindGridScope(receipt:JSONObject):JSONObject {
                    val scope=executionScope()
                    receipt.put("gridExecutionScope",scope)
                        .put("gridExecutionScopeSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(scope))
                    return spectrumIdentity?.let { HunterTargetOutcomeReceipt.withBlsSpectrumIdentity(receipt,it) } ?: receipt
                }
                state.analysisTrace.note(band,"STARTED_OUTCOME_UNRESOLVED",JSONObject().put("algorithmRevision",revision)
                    .put("requestedGridPoints",wanted.gridPoints).put("minimumDays",wanted.minimum)
                    .put("maximumDays",wanted.maximum).put("phaseBins",resolution.phaseBins)
                    .put("maxWidthBins",resolution.maxWidthBins))
                fun gridReceipt(completed: Int) = JSONObject().put("band", band)
                    .put("algorithmRevision",revision).put("phaseBins",resolution.phaseBins)
                    .put("maxWidthBins",resolution.maxWidthBins).put("minimumDays", wanted.minimum)
                    .put("maximumDays", wanted.maximum).put("requestedGridPoints", wanted.gridPoints)
                    .put("completedGridPoints", completed).put("remainingGridPoints", wanted.gridPoints - completed)
                    .put("pass", pass).put("scoreStore", "FILE_ORDERED_V1")
                    .put("requiredGridPoints", if (wanted.requiredGridPoints.isFinite()) wanted.requiredGridPoints else JSONObject.NULL)
                    .put("requestedWork", wanted.gridWork(residualA.size,resolution))
                    .put("spentWork",gridWorkChunks.chunkSpent)
                    .put("attemptWorkSpent",gridWorkChunks.attemptSpent)
                    .put("workChunkRenewals",gridWorkChunks.renewals)
                    .put("workLimitScope","DURABLE_COMPUTE_CHUNK_WITH_WALL_TIME_SLICE")
                    .put("limitWork", limit).put("executed", completed == wanted.gridPoints)
                fun pendingGrid(completed: Int, reason: String, blocked: Boolean = false): PendingGrid {
                    val receipt = gridReceipt(completed).put("reason",reason).put("blocked",blocked)
                        .put("shortPeriodReview",shortBandReview ?: JSONObject.NULL)
                        .put("orderedScoreReadbackStatus","PENDING_OR_BLOCKED_WITHOUT_COMPLETED_ORDER_SEAL")
                        .put("orderedScoreReadback",JSONObject.NULL)
                    val bound = bindGridScope(receipt)
                    state.analysisTrace.note(band,if(blocked) "BLOCKED_GRID" else "PENDING_GRID",HunterTargetOutcomeReceipt.compactGrid(bound))
                    return PendingGrid(bound,completedGrids.toList(),blocked)
                }
                if (wanted.gridPoints < 2 || wanted.requiredGridPoints > Int.MAX_VALUE.toDouble())
                    throw pendingGrid(0,"UNREPRESENTABLE_GRID",blocked=true)
                val costPerPoint = wanted.gridWork(residualA.size,resolution) / wanted.gridPoints
                if (costPerPoint > limit)
                    throw pendingGrid(0,"SINGLE_GRID_POINT_EXCEEDS_BUDGET",blocked=true)
                val key = HunterBlsCheckpoint.identity(
                    listOf(inputDigest, p.tic, a.hashes.joinToString(","), holdout.hashes.joinToString(",")).joinToString(":"),
                    pass, wanted.minimum, wanted.maximum, wanted.gridPoints, residualA,resolution,
                )
                spectrumIdentity = key
                val stem = when {
                    denseReview -> "${pass}-dense-review-ab"
                    !shortReview -> "${pass}-ab"
                    wanted.minimum < HunterResiduals.SHORT_MIN_PERIOD_DAYS -> "${pass}-ultra-ab"
                    else -> "${pass}-short-ab"
                }
                val manifest = File(checkpoints, "$stem.spectrum")
                var retainedArchive: HunterFileSpectrum.CompletedOrderArchive? = null
                var windowCounts: HunterFileSpectrum.WindowCountEvidence?=null
                var retainedWindowStatus:HunterFileSpectrum.CompletedWindowStatusArchive?=null
                val (bls, completeCount, orderEvidence) = try {
                    checkResources(256 * 8)
                    val old = if (denseReview || manifest.isFile) null else
                        HunterBlsCheckpoint(File(checkpoints, "$stem.bin")).load(key, wanted.gridPoints)
                    val resumeContext = currentCoroutineContext()
                    HunterFileSpectrum(manifest, key, wanted.gridPoints, old,resolution) {
                        resumeContext.ensureActive()
                        state.checkActive()
                    }.use { spectrum ->
                        // Experimental only. Legacy score-only prefixes are
                        // never assigned inferred window status.
                        spectrum.enableWindowCountJournal {
                            resumeContext.ensureActive();state.checkActive()
                            if(sliceExpired())throw pendingGrid(spectrum.count,"WINDOW_COUNT_CHECKPOINT_TIME_SLICE")
                            checkResources(256*(8+12))
                        }
                        // Same standard-B identity used by the sealed rank
                        // journal; read only actual fixed residual series for
                        // custody. If the time slice expires, preserve the
                        // existing durable A prefix count, not a fictional zero.
                        gridValidationSeriesIdentity = HunterResumableTransport.sha(HunterBlsCheckpoint.identity(
                            "HUNTER_FIXED_RANK_B_V1:" + key.joinToString("") { "%02x".format(it) },
                            pass,wanted.minimum,wanted.maximum,wanted.gridPoints,availableB,
                            checkActive={
                                resumeContext.ensureActive();state.checkActive()
                                if(sliceExpired())throw pendingGrid(spectrum.count,"B_SCOPE_IDENTITY_TIME_SLICE")
                            }))
                        var output: TessFitsLightCurveEngine.BlsOutput?
                        do {
                            val completed = spectrum.count
                            val previousRenewals=gridWorkChunks.renewals
                            val stop=gridWorkChunks.nextStop(completed,wanted.gridPoints,costPerPoint,sliceExpired())
                                ?:run {
                                    if(BuildConfig.DEBUG)Log.i("HunterTransport",
                                        "HUNTER_GRID_WALL_SLICE_YIELD band=$band completed=$completed requested=${wanted.gridPoints}")
                                    throw pendingGrid(completed,"TIME_SLICE")
                                }
                            // Renew the existing bounded compute quota locally
                            // after the preceding durable chunk, not another
                            // full WorkManager attempt/re-download. The actual
                            // wall deadline and resource checks stay in force.
                            if(gridWorkChunks.renewals!=previousRenewals){
                                checkResources(256 * 8)
                                resumeContext.ensureActive()
                                state.checkActive()
                                if (BuildConfig.DEBUG) Log.i("HunterTransport",
                                    "HUNTER_GRID_CHUNK_RENEWED band=$band completed=$completed requested=${wanted.gridPoints}")
                            }
                            if(completed<wanted.gridPoints)check(stop>completed)
                            state.analyze(p.tic)
                            val context = currentCoroutineContext()
                            var latest = completed
                            output = engine.scanBoxLeastSquares(residualA, wanted.minimum, wanted.maximum,
                                wanted.gridPoints, stopExclusive = stop, spectrum = spectrum, collectShadowRegions = !shortReview && !denseReview,
                                adaptiveRegions = native && !denseReview, resolution=resolution, onCommit = { count ->
                                    check(count<=stop && count==spectrum.count)
                                    gridWorkChunks.committed(latest,count,costPerPoint)
                                    latest=count
                                    if (count < wanted.gridPoints) {
                                        if (sliceExpired()) {
                                            if(BuildConfig.DEBUG)Log.i("HunterTransport",
                                                "HUNTER_GRID_WALL_SLICE_YIELD band=$band completed=$count requested=${wanted.gridPoints}")
                                            throw pendingGrid(count,"TIME_SLICE")
                                        }
                                        checkResources(256 * 8)
                                    }
                                },
                            ) {
                                context.ensureActive()
                                state.checkActive()
                            }
                            if(output==null){
                                // A partial return is legal only after exact
                                // durable progress to this chunk's stop.
                                check(spectrum.count==stop && stop>completed)
                            }
                        } while (output == null)
                        val returned = requireNotNull(output)
                        if(spectrum.count==wanted.gridPoints)checkResources(16_384+108+76+12)
                        val ordered = spectrum.completedOrderEvidence {
                            resumeContext.ensureActive();state.checkActive()
                            if(sliceExpired())throw pendingGrid(spectrum.count,"ORDER_READBACK_TIME_SLICE")
                        }
                        if (spectrum.count == wanted.gridPoints &&
                            (ordered == null || returned.maximumSignalResidue?.toRawBits() !=
                                ordered.rawMaximumSignalResidue.toRawBits()))
                            throw IOException("Complete grid raw maximum disagrees with durable score order")
                        if(ordered!=null) {
                            windowCounts=spectrum.completedWindowCountEvidence {
                                resumeContext.ensureActive();state.checkActive()
                                if(sliceExpired())throw pendingGrid(spectrum.count,"WINDOW_COUNT_READBACK_TIME_SLICE")
                            }
                            if(windowCounts?.scoreManifestSha256?.let{it!=ordered.commitManifestSha256}==true)
                                throw IOException("Window status and score manifest identity mismatch")
                            // Persist independently of the disposable target checkpoint;
                            // no cursor/precommit may reference unretained new score words.
                            retainedArchive=spectrum.archiveCompletedOrder(
                                File(context.noBackupFilesDir,"hunter-target-outcomes-v1"),ordered,
                                checkSpace={ remaining ->
                                    checkResources()
                                    if (StatFs(context.noBackupFilesDir.absolutePath).availableBytes <
                                        32L*1024*1024+remaining)
                                        throw Unavailable(HunterErrorCode.STORAGE_LOW)
                                },
                                checkReadback={
                                    resumeContext.ensureActive();state.checkActive()
                                    if(sliceExpired())throw pendingGrid(spectrum.count,"RAW_SCORE_ARCHIVE_TIME_SLICE")
                                })
                            // Preserve actual committed status words only when
                            // the live status/score selector verified. Legacy
                            // or damaged sidecars remain unavailable, never backfilled.
                            windowCounts?.let{status->
                                retainedWindowStatus=spectrum.archiveCompletedWindowCounts(
                                    File(context.noBackupFilesDir,"hunter-target-outcomes-v1"),ordered,
                                    checkNotNull(retainedArchive),status,
                                    checkSpace={ remaining ->
                                        checkResources()
                                        if(StatFs(context.noBackupFilesDir.absolutePath).availableBytes <
                                            32L*1024*1024+remaining)throw Unavailable(HunterErrorCode.STORAGE_LOW)
                                    },
                                    checkReadback={
                                        resumeContext.ensureActive();state.checkActive()
                                        if(sliceExpired())throw pendingGrid(spectrum.count,"RAW_WINDOW_STATUS_ARCHIVE_TIME_SLICE")
                                    })
                            }
                        }
                        Triple(returned,spectrum.count,ordered)
                    }
                } catch (e: IOException) {
                    throw HunterResumableTransport.LocalStorage(e)
                }
                if (completeCount == wanted.gridPoints) {
                    val receipt = bindGridScope(gridReceipt(wanted.gridPoints).put("discoverySpanDays", baseline)
                        .put("validationSpanDays", spanB).put("gridDriftDays", wanted.gridDriftDays))
                    val winner = bls.diagnosticBox
                    val ordered = checkNotNull(orderEvidence)
                    val scored=HunterTargetOutcomeReceipt.withCompletedBlsScore(receipt,key,
                        bls.uncensoredSde,bls.maximumSignalResidue,bls.weightingMode,bls.detectionStatus,residualA.size,
                        winner?.periodDays,winner?.epochBtjd,winner?.durationHours,winner?.depthPpm,revision)
                    HunterTargetOutcomeReceipt.withOrderedGridReadback(scored,ordered,checkNotNull(retainedArchive))
                    HunterTargetOutcomeReceipt.withRetainedWindowStatus(scored,windowCounts,retainedWindowStatus)
                    if(state.researchCapture!=null){
                        val contrastContext=currentCoroutineContext()
                        HunterTargetOutcomeReceipt.withResearchDiagonalWeightContrast(scored,residualA){
                            contrastContext.ensureActive();state.checkActive()
                            if(sliceExpired())throw pendingGrid(completeCount,"DIAGONAL_WEIGHT_CUSTODY_TIME_SLICE")
                        }
                    }
                    // Only the standard lane feeds the prior A-ranked
                    // native/alternate refit policy. Hash its existing selected
                    // lists in exact order, without requesting additional trials.
                    if (!shortReview && !denseReview) {
                        val nativePeriods=bls.periodogram.map { it.periodDays }.distinct()
                        val rankContext=currentCoroutineContext()
                        val checkRankRoster={
                            rankContext.ensureActive();state.checkActive()
                            if(sliceExpired())throw pendingGrid(completeCount,"RANK_ROSTER_DIGEST_TIME_SLICE")
                        }
                        scored.put("selectedRankRoster",JSONObject()
                            .put("scope","A_NOMINATIONS_ONLY_NOT_EXECUTION_OR_INDEPENDENT_SEARCH")
                            .put("nativeRequestedRanks",nativePeriods.size)
                            .put("nativeOrderedPeriodBitsSha256",HunterTargetOutcomeReceipt.orderedRankPeriodsSha256(nativePeriods,checkRankRoster))
                            .put("alternateRequestedRanks",bls.shadowRegionTrials.size)
                            .put("alternateOrderedPeriodBitsSha256",HunterTargetOutcomeReceipt.orderedRankPeriodsSha256(bls.shadowRegionTrials,checkRankRoster)))
                    } else scored.put("selectedRankRoster",JSONObject()
                        .put("scope","NOT_APPLICABLE_TO_THIS_GRID_POLICY"))
                    completedGrids += scored
                    state.analysisTrace.grid(scored)
                } else {
                    state.analysisTrace.grid(bindGridScope(gridReceipt(completeCount)
                        .put("detectionStatus",bls.detectionStatus)
                        .put("orderedScoreReadbackStatus","GRID_NOT_COMPLETE_OR_INPUT_UNAVAILABLE")
                        .put("orderedScoreReadback",JSONObject.NULL)))
                }
                return Triple(bls, completeCount, key)
            }
            // Use the frozen A timing and original admitted B FITS errors only on
            // the validated review scope; residual and multisector paths are unchanged.
            // Actual gate operand custody for fixed direct and masked paths.
            // Reuse the existing streamed series identity writer under a distinct domain.
            fun bindGateCapture(capture:HunterFixedBGateCapture,result:SectorCheck,route:String,
                points:List<RawFitsCadence>,epoch:Double,period:Double,hours:Double,depth:Double,
                check:()->Unit):JSONObject {
                val domain="HUNTER_FIXED_GATE_RESEARCH_V1:$route:${epoch.toRawBits()}:${hours.toRawBits()}:${depth.toRawBits()}"
                val series=HunterBlsCheckpoint.identity(domain,pass,period,period,1,points,checkActive=check)
                return capture.receipt(result)
                    .put("researchDiagonalContrast",fixedDiagonalContrastResearch(points,epoch,period,hours,check))
                    .put("scope",if(route=="COHERENT_FIXED_A" || route.startsWith("A_THIRD_ALIAS_")) "ACTUAL_FIXED_A_GATE_OPERANDS_NOT_FAP" else "ACTUAL_FIXED_B_GATE_OPERANDS_NOT_FAP")
                    .put("route",route).put("gateStatus",result.status)
                    .put("epochBits",epoch.toRawBits().toString()).put("periodBits",period.toRawBits().toString())
                    .put("durationHoursBits",hours.toRawBits().toString()).put("relativeDepthBits",depth.toRawBits().toString())
                    .put("inputSeriesSha256",series.joinToString(""){ "%02x".format(it) })
                    .put("inputSeriesScope","REUSED_IDENTITY_WRITER_FIXED_GATE_DOMAIN_NOT_A_BLS_GRID")
                    .put("inputRows",points.size)
            }
            fun directGate(route:String,points:List<RawFitsCadence>,epoch:Double,period:Double,
                hours:Double,depth:Double,check:()->Unit):Pair<SectorCheck,JSONObject?> {
                val cap=if(state.researchCapture!=null)HunterFixedBGateCapture() else null
                val result=predictSector(points,epoch,period,hours,depth,cap?.let { c -> { phase,value -> c.retain(phase,value) } })
                return result to cap?.let { bindGateCapture(it,result,route,points,epoch,period,hours,depth,check) }
            }
            // The split and third-alias gates use the actual original short-circuit visits only.
            fun <T> observedReview(routes:List<String>,period:Double,hours:Double,depth:Double,
                check:()->Unit,run:(com.synthesis.engine.xilon.HunterGateVisitObserver?)->T):Pair<T,JSONObject?> {
                if(state.researchCapture==null)return run(null) to null
                val captures=linkedMapOf<String,HunterFixedBGateCapture>()
                val receipts=linkedMapOf<String,JSONObject>()
                val observer=object:com.synthesis.engine.xilon.HunterGateVisitObserver {
                    override fun retain(route:String,phase:Int,value:com.synthesis.engine.xilon.HunterGateWindowMeasurement) {
                        check()
                        require(route in routes && route !in receipts)
                        captures.getOrPut(route){HunterFixedBGateCapture()}.retain(phase,value)
                    }
                    override fun complete(route:String,rows:List<RawFitsCadence>,epoch:Double,result:SectorCheck) {
                        require(route in routes && route !in receipts)
                        receipts[route]=bindGateCapture(captures.remove(route)?:HunterFixedBGateCapture(),
                            result,route,rows,epoch,period,hours,depth,check)
                    }
                }
                val result=run(observer)
                return result to JSONObject()
                    .put("scope","ACTUAL_REVIEW_GATE_VISITS_NOT_FAP").put("calibrationEligible",false)
                    .put("routes",org.json.JSONArray(routes.map { route -> receipts[route] ?:
                        JSONObject().put("route",route).put("status","NOT_VISITED_BY_EXISTING_GATE") }))
                    .also { require(captures.isEmpty() && receipts.keys.toList()==routes.take(receipts.size)) }
            }
            fun splitReview(rows:List<RawFitsCadence>,e:HunterEphemeris,depth:Double,check:()->Unit) =
                observedReview(listOf("B_SPLIT_LEFT","B_SPLIT_RIGHT"),e.periodDays,e.durationHours,depth,check) {
                    HunterResiduals.splitHoldout(rows,e,depth,it)
                }
            fun aliasReview(aRows:List<RawFitsCadence>,bRows:List<RawFitsCadence>,epoch:Double,period:Double,
                hours:Double,depth:Double,number:Int,check:()->Unit) =
                observedReview(listOf("A_THIRD_ALIAS_1","A_THIRD_ALIAS_2","B_THIRD_ALIAS_1","B_THIRD_ALIAS_2"),
                    period,hours,depth,check) {
                    thirdAliasConflict(aRows,bRows,epoch,period,hours,depth,number,it,check)
                }
            val maskedGateReceipts=java.util.IdentityHashMap<HunterMaskedHoldout.Review,JSONObject>()
            fun maskedHoldout(period: Double, epoch: Double, hours: Double, depth: Double,
                              independent: List<RawFitsCadence>, check: () -> Unit): HunterMaskedHoldout.Review {
                val captures=linkedMapOf<String,HunterFixedBGateCapture>()
                val receipts=linkedMapOf<String,JSONObject>()
                val observer=if(state.researchCapture!=null)object:HunterMaskedHoldout.GateObserver {
                    override fun retain(route:String,phase:Int,value:com.synthesis.engine.xilon.HunterGateWindowMeasurement) {
                        check()
                        require(route !in receipts)
                        captures.getOrPut(route){HunterFixedBGateCapture()}.retain(phase,value)
                    }
                    override fun complete(route:String,rows:List<RawFitsCadence>,epoch:Double,result:SectorCheck) {
                        require(route !in receipts)
                        receipts[route]=bindGateCapture(captures.remove(route)?:HunterFixedBGateCapture(),
                            result,route,rows,epoch,period,hours,depth,check)
                    }
                } else null
                val maskedMorphology=mutableListOf<JSONObject>()
                val review=HunterMaskedHoldout.evaluate(independent,epoch,period,hours,depth,
                    native && pass == 1 && holdout.sectors.size == 1 &&
                        holdout.sectors.single().observation.excludedErrors == 0,
                    morphologyPass = { b ->
                        val shape = morphologyReview(if(b===independent)"MASKED_BASELINE_B" else "MASKED_PRIMARY_B",
                            b,period,epoch,hours,check){maskedMorphology.add(it)}
                        PlanetHunterPolicy.passesVeto(shape.oddEvenSigmaDiff,shape.secondarySnr)
                    }, observer=observer, checkActive = check)
                if(observer!=null) {
                    require(captures.isEmpty() && "BASELINE" in receipts)
                    val routes=listOf("BASELINE","MASKED_PRIMARY","MASKED_CONTROL_25","MASKED_CONTROL_50",
                        "MASKED_CONTROL_75","BASELINE_EXTRA_125","MASKED_EXTRA_125")
                    require(receipts.keys.all { it in routes })
                    maskedGateReceipts[review]=JSONObject().put("scope","ACTUAL_MASKED_GATE_VISITS_NOT_FAP")
                        .put("status",review.status).put("calibrationEligible",false)
                        .put("morphologyResearchEvidence",org.json.JSONArray(maskedMorphology))
                        .put("routes",org.json.JSONArray(routes.map { route -> receipts[route] ?:
                            JSONObject().put("route",route).put("status","NOT_VISITED_BY_EXISTING_SHORT_CIRCUIT") }))
                }
                return review
            }

            fun maskedReceipt(review: HunterMaskedHoldout.Review): JSONObject {
                fun describe(s: SectorCheck) = JSONObject().put("status",s.status)
                    .put("covered",s.covered).put("supported",s.supported).put("control",s.control)
                return JSONObject().put("scope","FIXED_A_MASKED_NATIVE_SINGLE_SECTOR_120S_STRICT_REPEAT")
                    .put("status",review.status).put("applied",review.applied)
                    .put("baseline",describe(review.baseline))
                    .put("maskedPrimary", review.maskedPrimary?.let(::describe) ?: JSONObject.NULL)
                    .put("effective",describe(review.effective))
                    .put("separatelyMaskedControls",org.json.JSONArray(review.separateControls.map { ctl ->
                        JSONObject().put("phase",ctl.percent/100.0).put("covered",ctl.covered).put("hits",ctl.hits)
                    })).put("extraControl",review.extraControl?.let { ctl ->
                        JSONObject().put("phase",ctl.phase).put("covered",ctl.covered).put("hits",ctl.hits)
                    } ?: JSONObject.NULL).put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
                    .also { json -> maskedGateReceipts[review]?.let { json.put("researchGateWindowEvidence",it) } }
            }

            // Native discovery campaigns cover a separate short band without changing
            // any automatic acceptance rule or deriving a mask from that fit.
            if (native) {
                val shortWindow=HunterResiduals.periodWindow(baseline,spanB,pass,shortBand=true)
                val ultraWindow=HunterResiduals.ultraWindow(baseline,spanB,pass)
                if(shortWindow==null){
                    state.analysisTrace.note("SHORT_REVIEW_ONLY","NO_ELIGIBLE_WINDOW",JSONObject()
                        .put("reason","DECLARED_PERIOD_WINDOW_UNAVAILABLE"))
                    state.analysisTrace.note("SHORT_FIXED_B_REVIEW","NOT_RUN_NO_ELIGIBLE_WINDOW")
                }
                if(ultraWindow==null){
                    state.analysisTrace.note("ULTRA_REVIEW_ONLY","NO_ELIGIBLE_WINDOW",JSONObject()
                        .put("reason","DECLARED_PERIOD_WINDOW_UNAVAILABLE"))
                    state.analysisTrace.note("ULTRA_FIXED_B_REVIEW","NOT_RUN_NO_ELIGIBLE_WINDOW")
                }
                val bands=listOfNotNull(shortWindow,ultraWindow)
                for (short in bands) {
                    val fixedLane=if(short.minimum<HunterResiduals.SHORT_MIN_PERIOD_DAYS)
                        "ULTRA_FIXED_B_REVIEW" else "SHORT_FIXED_B_REVIEW"
                    val (fit, count, shortKey) = scanWindow(short, shortReview = true)
                    val box = fit.diagnosticBox
                    val maskContext = currentCoroutineContext()
                    val maskedReview = box?.let {
                        maskedHoldout(it.periodDays,it.epochBtjd,it.durationHours,it.depthPpm/1e6,availableB) {
                            maskContext.ensureActive(); state.checkActive()
                        }
                    }
                    val held = maskedReview?.effective
                    val bandMorphology=mutableListOf<JSONObject>()
                    val checkBand={maskContext.ensureActive();state.checkActive()}
                    val af = box?.let { morphologyReview(fixedLane+"_A",residualA,it.periodDays,it.epochBtjd,it.durationHours,checkBand){ bandMorphology.add(it) } }
                    val bf = box?.let { morphologyReview(fixedLane+"_B",availableB,it.periodDays,it.epochBtjd,it.durationHours,checkBand){ bandMorphology.add(it) } }
                    val aVeto = af?.let { PlanetHunterPolicy.passesVeto(it.oddEvenSigmaDiff,it.secondarySnr) }
                    val bVeto = bf?.let { PlanetHunterPolicy.passesVeto(it.oddEvenSigmaDiff,it.secondarySnr) }
                    val shortSplitReview = if (pass > 1 && box != null && held?.let { HunterResiduals.passesRepeat(pass,it) } == true)
                        splitReview(availableB,HunterEphemeris(p.tic,box.periodDays,box.epochBtjd,box.durationHours),box.depthPpm/1e6) {
                            maskContext.ensureActive(); state.checkActive()
                        } else null
                    val shortSplit=shortSplitReview?.first ?: emptyList()
                    val reviewContext = currentCoroutineContext()
                    val review = JSONObject().put("scope","SHADOW_ONLY_NO_PROMOTION")
                        .put("pass",pass).put("residual",pass > 1)
                        .put("gridDriftDays",short.gridDriftDays)
                        .put("appliedMasks",org.json.JSONArray(masks.map { e -> JSONObject().put("periodDays", e.periodDays)
                            .put("epochBtjd", e.epochBtjd).put("durationHours", e.durationHours) }))
                        .put("status",fit.detectionStatus).put("minimumDays",short.minimum).put("maximumDays",short.maximum)
                        .put("requestedGridPoints",short.gridPoints).put("completedGridPoints",count)
                        .put("spectrumIdentitySha256",shortKey.joinToString(""){"%02x".format(it)})
                        .put("dominantTrial",box?.let {
                            JSONObject().put("trialPeriodDays",it.periodDays).put("epochBtjd",it.epochBtjd)
                                .put("durationHours",it.durationHours).put("depthPpm",it.depthPpm)
                                .put("uncalibratedSde",fit.uncensoredSde ?: JSONObject.NULL)
                        } ?: JSONObject.NULL)
                        .put("supportedEpochsInA",fit.distinctTransitEpochsCount)
                        .put("passesStandardNumericalControlsOnThisBand",qualifies(fit, short) &&
                            HunterResiduals.depthGate(fit.transitDepthPpm) == HunterResiduals.DepthGate.WITHIN &&
                            held?.let { HunterResiduals.passesRepeat(pass,it) } == true && aVeto == true && bVeto == true && (pass == 1 || HunterResiduals.passesSplit(shortSplit)))
                        .put("maskedHoldoutEvidence",maskedReview?.let(::maskedReceipt) ?: JSONObject.NULL)
                        .put("holdoutStatus",held?.status ?: JSONObject.NULL)
                        .put("holdoutSupported",held?.supported ?: JSONObject.NULL)
                        .put("holdoutCovered",held?.covered ?: JSONObject.NULL)
                        .put("holdoutControlHits",held?.control ?: JSONObject.NULL)
                        .put("A_morphologyPass",aVeto ?: JSONObject.NULL).put("B_morphologyPass",bVeto ?: JSONObject.NULL)
                        .also { if(state.researchCapture!=null)it.put("morphologyResearchEvidence",org.json.JSONArray(bandMorphology)) }
                        .put("B_splitPass",if(pass == 1) JSONObject.NULL else HunterResiduals.passesSplit(shortSplit))
                        .also { json -> shortSplitReview?.second?.let { json.put("B_splitResearchGateEvidence",it) } }
                        .put("pooledConditionalEvidence", box?.let { pooledEvidence(it.periodDays,it.epochBtjd,it.durationHours,residualA,availableB) {
                            reviewContext.ensureActive(); state.checkActive()
                        } } ?: JSONObject.NULL)
                        .put("crossTrendEvidence", if (box != null && qualifies(fit,short))
                            referenceEvidence(box.periodDays,box.epochBtjd,box.durationHours,box.depthPpm/1e6) {
                                reviewContext.ensureActive(); state.checkActive()
                            } else JSONObject.NULL)
                        .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
                    if (box != null && count == short.gridPoints) {
                        hasReviewBox = true
                        val retained=retainShortReview(review)
                        review.put("unpromotedReceiptSha256",retained)
                        state.analysisTrace.note(fixedLane,"FIXED_B_REVIEW_RETURNED",JSONObject()
                            .put("reviewReceiptSha256",retained).put("holdoutStatus",held?.status?:JSONObject.NULL)
                            .put("A_morphologyPass",aVeto?:JSONObject.NULL).put("B_morphologyPass",bVeto?:JSONObject.NULL))
                    } else state.analysisTrace.note(fixedLane,
                        if(count==short.gridPoints)"NO_ESTIMABLE_NOMINATION" else "GRID_NOT_COMPLETE",
                        JSONObject().put("completedGridPoints",count).put("requiredGridPoints",short.gridPoints))
                    if (pass == 1 && short.minimum == HunterResiduals.SHORT_MIN_PERIOD_DAYS) {
                        shortBandReview = review
                    } else {
                        val root = shortBandReview ?: JSONObject().also { shortBandReview = it }
                        val extra = root.optJSONArray("additionalReviews") ?: org.json.JSONArray().also {
                            root.put("additionalReviews",it)
                        }
                        extra.put(review)
                    }
                }
            }
            val (bls, completeCount, key) = scanWindow(standard, shortReview = false)
            if (completeCount != standard.gridPoints) {
                // Ineligible input or a collapsed numeric/flat series is not a negative
                // result from an executed search. A real time slice raises PendingGrid.
                return terminal(Kind.RESIDUAL_INSUFFICIENT, JSONObject().put("scope","STANDARD_GRID_NOT_EVALUATED")
                    .put("reason",bls.detectionStatus).put("band","STANDARD")
                    .put("requestedGridPoints",standard.gridPoints).put("completedGridPoints",completeCount)
                    .put("minimumDays",standard.minimum).put("maximumDays",standard.maximum).put("pass",pass))
            }
            // Bind the exact residual B series used by the fixed-rank reviews
            // separately from the already sealed discovery grid identity. This is
            // custody only; no B flux participates in nomination or rank score.
            val actualStandardGrid=completedGrids.last { it.optString("band")=="STANDARD" &&
                it.optInt("pass")==pass && it.optString("spectrumIdentitySha256")==key.joinToString(""){"%02x".format(it)} }
            val rankValidationIdentity=actualStandardGrid.getJSONObject("gridExecutionScope")
                .getString("validationSeriesIdentitySha256")
            fun bindSelectedRankEvidence(progress:HunterAlternativeCheckpoint.Progress,nativeBackend:Boolean):JSONObject {
                val scoreEvidence=progress.discoveryScoreEvidence()
                val roster=actualStandardGrid.getJSONObject("selectedRankRoster")
                val prefix=if(nativeBackend)"native" else "alternate"
                check(scoreEvidence.getInt("requestedRanks")==roster.getInt(prefix+"RequestedRanks"))
                check(scoreEvidence.optString("orderedRequestedPeriodBitsSha256")==
                    roster.getString(prefix+"OrderedPeriodBitsSha256"))
                check(scoreEvidence.optString("validationSeriesIdentitySha256")==rankValidationIdentity)
                return scoreEvidence.put("originGridInputSha256",actualStandardGrid.getString("spectrumIdentitySha256"))
                    .put("originGridExecutionScopeSha256",actualStandardGrid.getString("gridExecutionScopeSha256"))
                    .put("originGridOrdinalScoreSha256",actualStandardGrid.getJSONObject("orderedScoreReadback")
                        .getString("ordinalScoreSha256"))
            }
            fun reviewPending(reason: String, phase: String, progress: JSONObject = JSONObject()): PendingGrid {
                val lane=if(phase=="VETTING") "SPATIAL_AND_EXTERNAL_VETTING" else phase
                state.analysisTrace.note(lane,"PENDING_REVIEW",JSONObject(progress.toString()).put("reason",reason))
                return PendingGrid(HunterTargetOutcomeReceipt.withBlsSpectrumIdentity(progress.put("band","STANDARD").put("pass",pass)
                    .put("minimumDays",standard.minimum).put("maximumDays",standard.maximum)
                    .put("requestedGridPoints",standard.gridPoints).put("completedGridPoints",completeCount)
                    .put("remainingGridPoints",standard.gridPoints-completeCount)
                    .put("executed",completeCount==standard.gridPoints)
                    .put("reason",reason).put("phase",phase).put("shortPeriodReview",shortBandReview ?: JSONObject.NULL),key),
                    completedGrids.toList(),false)
            }
            suspend fun nativePeriodReview(): JSONObject {
                state.analysisTrace.note("ASTROPY_REFIT","STARTED_OUTCOME_UNRESOLVED")
                // All trials are selected by discovery A, before reading their B scores.
                // Keep the historical A-only maximum for compatibility, but do not
                // discard lower ranked fits or choose a replacement by optimizing B.
                val periods = bls.periodogram.map { it.periodDays }.distinct()
                val result = JSONObject().put("backend","ASTROPY_8_0_3_FAST_LIKELIHOOD")
                    .put("scope","DISCOVERY_PEAK_REFIT_REVIEW_ONLY").put("requested",periods.size)
                    .put("trialScope","EXACT_A_SHORTLIST_NOT_INDEPENDENT_FULL_GRID")
                    .put("nomination","DISCOVERY_A_ONLY").put("selectionUsesHoldout",false)
                    .put("promotion",false).put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
                if (periods.isEmpty()) return result.put("status","UNAVAILABLE").put("evaluated",0).also { state.analysisTrace.note("ASTROPY_REFIT","NO_REQUESTED_RANKS",JSONObject().put("requested",0)) }
                val context = currentCoroutineContext()
                val ensureCurrent = { context.ensureActive(); state.checkActive() }
                checkResources()
                ensureCurrent()
                val prepared = com.synthesis.engine.xilon.AstropyBls.prepare(residualA,ensureCurrent)
                    ?: return result.put("status","UNAVAILABLE").put("evaluated",0).also { state.analysisTrace.note("ASTROPY_REFIT","PREPARATION_UNAVAILABLE",JSONObject().put("requested",periods.size)) }
                // Existing durable per-rank journal; distinct reason prevents reuse
                // of a Kotlin box receipt as an Astropy fit.
                val checkpoint = HunterAlternativeCheckpoint(checkpoints, HunterResumableTransport.sha(key),
                    pass,"ASTROPY_NATIVE_REVIEW",periods)
                val progress = try {
                    checkpoint.resumeSealedWithResearch(rankValidationIdentity, "ASTROPY_FIXED_LOGLIKELIHOOD_V1",
                        ensureCurrent,sliceExpired,
                        nominateA = { period ->
                            checkResources()
                            // Same original JNI call, then durable A-only seal
                            // before B. Resuming B never refits discovery A.
                            nativeRankNomination(prepared.fit(period,ensureCurrent))
                        },
                        evaluateB = { geometry ->
                            checkResources()
                            val morphologyEvidence=mutableListOf<JSONObject>()
                            evaluateSealedNativeTrial(geometry,residualA,availableB,ensureCurrent,state.researchCapture!=null) { data, p0, t0, d0 ->
                                val morphology = morphologyReview(if(data===residualA)"RANK_A" else "RANK_B",data,p0,t0,d0,
                                    ensureCurrent){ morphologyEvidence.add(it) }
                                PlanetHunterPolicy.passesVeto(morphology.oddEvenSigmaDiff,morphology.secondarySnr)
                            }.also { if(state.researchCapture!=null)it.put("morphologyResearchEvidence",org.json.JSONArray(morphologyEvidence)) }
                        },
                        nominateResearchA=state.researchCapture?.nativeNominationCapture(prepared,ensureCurrent){checkResources()})
                } catch (e: IOException) {
                    if (e is Unavailable) throw e
                    throw HunterResumableTransport.LocalStorage(e)
                }
                if (!progress.complete) throw reviewPending("ASTROPY_TIME_SLICE","ASTROPY_REFIT",
                    JSONObject().put("completedAlternatives",progress.outcomes.size).put("requiredAlternatives",progress.required))
                val scoreEvidence = bindSelectedRankEvidence(progress,true)
                val nativeStatusResearch=state.researchCapture?.captureNativeRankStatuses(progress,prepared,ensureCurrent)
                return summarizeNativeTrialEvidence(result,progress).put("discoveryScoreEvidence",scoreEvidence)
                    .also {
                        if(nativeStatusResearch!=null)it.put("nativeStatusResearch",nativeStatusResearch)
                        val detail=JSONObject().put("requested",progress.required).put("returned",progress.outcomes.size).put("estimable",progress.outcomes.count{it.optJSONObject("box")!=null})
                            .put("coveredRanks",progress.outcomes.count{HunterTargetOutcomeReceipt.rankHasObservationalCoverage(it,true)})
                            .put("discoveryScoreEvidence",scoreEvidence).put("reviewStatus",it.opt("status") ?: JSONObject.NULL)
                        if(nativeStatusResearch!=null)detail.put("nativeStatusResearch",nativeStatusResearch)
                        state.analysisTrace.note("ASTROPY_REFIT","RANKS_RETURNED",detail)
                    }
            }
            fun coverageReview(period: Double, epoch: Double, hours: Double,
                               checkActive: () -> Unit): JSONObject {
                fun describe(rows: List<RawFitsCadence>) = HunterTransitCoverageReview.evaluate(
                    rows.asSequence().map { it.btjd }, period, epoch, hours, checkActive) ?: JSONObject.NULL
                return JSONObject().put("scope","FIXED_A_CADENCE_COVERAGE_ONLY_NO_VETO_OR_FAP")
                    .put("upstreamRevision","e752373d025efafd764a2534121ff682e6c4b28c")
                    .put("A_used",describe(residualA)).put("B_used",describe(availableB))
            }
            suspend fun unvalidatedAlternatives(reason: String): JSONObject {
                val trace = JSONObject().put("scope","SHADOW_ALTERNATES_NO_PROMOTION")
                    .put("astropyBls",nativePeriodReview())
                    .put("reason",reason).put("pass",pass).put("peakScoreIsNotFap",true)
                    .put("disposition", "NOT_PROMOTED_REQUIRES_INVESTIGATION")
                    .put("weightingMode", bls.weightingMode)
                    .put("peakStatus", bls.detectionStatus)
                    .put("supportedEpochsInA", bls.distinctTransitEpochsCount)
                    .put("dominantTrial", bls.diagnosticBox?.let { box ->
                        JSONObject().put("trialPeriodDays",box.periodDays).put("epochBtjd",box.epochBtjd)
                            .put("durationHours",box.durationHours).put("depthPpm",box.depthPpm)
                            .put("uncalibratedSde",bls.uncensoredSde ?: JSONObject.NULL)
                    } ?: JSONObject.NULL)
                    .put("topGridPowers",org.json.JSONArray(bls.periodogram.map {
                        JSONObject().put("trialPeriodDays",it.periodDays).put("signalResidue",it.signalResidue)
                    }))
                val ctx = currentCoroutineContext()
                val ensureCurrent = { ctx.ensureActive(); state.checkActive() }
                // Even a censored A trial can have useful blinded B evidence. No change
                // to the admission gate or candidate/notification classification.
                bls.diagnosticBox?.let { box ->
                    val (h,gateEvidence) = directGate("STANDARD_DIAGNOSTIC_B",availableB,box.epochBtjd,box.periodDays,box.durationHours,box.depthPpm/1e6,ensureCurrent)
                    val morphologyEvidence=mutableListOf<JSONObject>()
                    val av = morphologyReview("STANDARD_DIAGNOSTIC_A",residualA,box.periodDays,box.epochBtjd,box.durationHours,ensureCurrent){ morphologyEvidence.add(it) }
                    val bv = morphologyReview("STANDARD_DIAGNOSTIC_B",availableB,box.periodDays,box.epochBtjd,box.durationHours,ensureCurrent){ morphologyEvidence.add(it) }
                    trace.put("transitCoverageReview", coverageReview(box.periodDays,box.epochBtjd,box.durationHours,ensureCurrent))
                    trace.put("jointControlStack",jointControlEvidence(box.periodDays,box.epochBtjd,box.durationHours,box.depthPpm/1e6,ensureCurrent))
                    trace.put("dominantFixedBReview",JSONObject().put("status",h.status).put("covered",h.covered)
                        .put("supported",h.supported).put("control",h.control)
                        .put("A_morphologyPass",PlanetHunterPolicy.passesVeto(av.oddEvenSigmaDiff,av.secondarySnr))
                        .put("B_morphologyPass",PlanetHunterPolicy.passesVeto(bv.oddEvenSigmaDiff,bv.secondarySnr))
                        .put("pooledConditionalEvidence",pooledEvidence(box.periodDays,box.epochBtjd,box.durationHours,residualA,availableB,ensureCurrent))
                        .also { json -> gateEvidence?.let { json.put("B_gateWindowEvidence",it) }
                            if(state.researchCapture!=null)json.put("morphologyResearchEvidence",org.json.JSONArray(morphologyEvidence)) })
                }
                // Ranking and trial shape depend only on A; B only scores a frozen box.
                val periods = bls.shadowRegionTrials
                state.analysisTrace.note("ALTERNATE_REFIT","STARTED_OUTCOME_UNRESOLVED",JSONObject().put("requested",periods.size))
                val review = HunterAlternativeCheckpoint(checkpoints, HunterResumableTransport.sha(key), pass, reason, periods)
                val results = try {
                    review.resumeSealed(rankValidationIdentity, "KOTLIN_FIXED_SIGNAL_RESIDUE_V1",
                        ensureCurrent, sliceExpired,
                        nominateA = { period ->
                            checkResources()
                            fixedRankNomination(engine.refitFixedBoxScoreForReview(residualA, period) {
                                ensureCurrent()
                                if (sliceExpired()) throw HunterAlternativeCheckpoint.SliceExpired()
                            })
                        },
                        evaluateB = { geometry ->
                            checkResources()
                            val morphologyEvidence=mutableListOf<JSONObject>()
                            evaluateSealedKotlinTrial(geometry,residualA,availableB,ensureCurrent,state.researchCapture!=null) { data,p0,t0,d0 ->
                                val morphology=morphologyReview(if(data===residualA)"RANK_A" else "RANK_B",data,p0,t0,d0,
                                    ensureCurrent){ morphologyEvidence.add(it) }
                                PlanetHunterPolicy.passesVeto(morphology.oddEvenSigmaDiff,morphology.secondarySnr)
                            }.also { if(state.researchCapture!=null)it.put("morphologyResearchEvidence",org.json.JSONArray(morphologyEvidence)) }
                        })
                } catch (e: IOException) {
                    if (e is Unavailable) throw e
                    throw HunterResumableTransport.LocalStorage(e)
                }
                if (!results.complete) throw reviewPending("ALTERNATE_TIME_SLICE","ALTERNATE_REFIT",
                    JSONObject().put("completedAlternatives",results.outcomes.size).put("requiredAlternatives",results.required))
                val scoreEvidence=bindSelectedRankEvidence(results,false)
                state.analysisTrace.note("ALTERNATE_REFIT","RANKS_RETURNED",JSONObject().put("requested",results.required).put("returned",results.outcomes.size).put("estimable",results.outcomes.count{it.optJSONObject("box")!=null})
                    .put("coveredRanks",results.outcomes.count{HunterTargetOutcomeReceipt.rankHasObservationalCoverage(it,false)})
                    .put("discoveryScoreEvidence",scoreEvidence))
                val shadow = org.json.JSONArray(results.outcomes.mapNotNull { it.optJSONObject("box") })
                return trace.put("alternateBoxTrials",shadow)
                    .put("alternateRankOutcomes",org.json.JSONArray(results.outcomes))
                    .put("alternateDiscoveryScoreEvidence",scoreEvidence)
                    .put("alternateScope",if (native) "FIRST_THREE_THEN_RAYLEIGH_CELL_WINNERS_A_ONLY" else "AT_MOST_THREE_SEPARATED_A_RANKED_REGIONS_FROM_COMPLETE_GRID")
                    .put("alternatePurpose","EXPLORATORY_NOT_VALIDATION_OR_MASK_INPUT")
                    .put("alternateSliceEnded",false)
            }
            // Search the same standard period interval at nested half-cell spacing and
            // twice the phase resolution. The complete score spectrum is independently
            // checkpointed, A-only, and never substituted for the calibrated gate.
            // An unqualified standard seed cannot hide a valid dense-review fit.
            if (native && pass == 1) {
                val denseWindow=HunterResiduals.halfCellReviewWindow(standard,baseline)
                if (denseWindow == null) {
                    state.analysisTrace.note("DENSE_PHASE_REVIEW_ONLY","UNREPRESENTABLE_REVIEW_GRID")
                    state.analysisTrace.note("DENSE_PHASE_FIXED_B_REVIEW","NOT_RUN_NO_ELIGIBLE_WINDOW")
                    retainPassReview(JSONObject().put("scope","DENSE_PHASE_REVIEW_ONLY")
                        .put("status","UNREPRESENTABLE_REVIEW_GRID").put("promotion",false)
                        .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED"),"DENSE_PHASE_A_ONLY_NOMINATION")
                } else {
                    val (dense,denseCount,denseKey)=scanWindow(denseWindow,shortReview=false,
                        resolution=HunterBlsResolution.HALF_CELL_REVIEW)
                    val review = JSONObject().put("scope","DENSE_PHASE_REVIEW_ONLY")
                        .put("algorithmRevision","SINTESYS_BLS_512_PHASE_HALF_CELL_V1")
                        .put("requestedGridPoints",denseWindow.gridPoints).put("completedGridPoints",denseCount)
                        .put("spectrumIdentitySha256",denseKey.joinToString(""){"%02x".format(it)})
                        .put("status",if(denseCount==denseWindow.gridPoints) dense.detectionStatus else "INCOMPLETE_GRID")
                        .put("nominationUsesHoldoutFlux",false).put("promotion",false)
                        .put("uncalibratedSde",dense.uncensoredSde ?: JSONObject.NULL)
                        .put("maximumSignalResidue",dense.maximumSignalResidue ?: JSONObject.NULL)
                        .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
                    val box=dense.diagnosticBox
                    if(box!=null) review.put("periodDays",box.periodDays).put("epochBtjd",box.epochBtjd)
                        .put("durationHours",box.durationHours).put("depthPpm",box.depthPpm)
                    val frozen=retainPassReview(review,"DENSE_PHASE_A_ONLY_NOMINATION")
                    if(denseCount==denseWindow.gridPoints && box!=null) {
                        val reviewContext=currentCoroutineContext()
                        val checked={reviewContext.ensureActive();state.checkActive()}
                        val (h,gateEvidence)=directGate("DENSE_FIXED_B",availableB,box.epochBtjd,box.periodDays,box.durationHours,box.depthPpm/1e6,checked)
                        val morphologyEvidence=mutableListOf<JSONObject>()
                        val av=morphologyReview("DENSE_FIXED_A",residualA,box.periodDays,box.epochBtjd,box.durationHours,checked){ morphologyEvidence.add(it) }
                        val bv=morphologyReview("DENSE_FIXED_B",availableB,box.periodDays,box.epochBtjd,box.durationHours,checked){ morphologyEvidence.add(it) }
                        val aVeto=PlanetHunterPolicy.passesVeto(av.oddEvenSigmaDiff,av.secondarySnr)
                        val bVeto=PlanetHunterPolicy.passesVeto(bv.oddEvenSigmaDiff,bv.secondarySnr)
                        val receipt=JSONObject().put("scope","DENSE_PHASE_FIXED_A_REVIEW_ONLY")
                            .put("status","FIXED_A_REVIEW_RETURNED").put("nominationSha256",frozen).put("promotion",false)
                            .put("B_status",h.status).put("B_supported",h.supported).put("B_covered",h.covered)
                            .put("B_controlHits",h.control).put("B_repeatPass",HunterResiduals.passesRepeat(1,h))
                            .put("A_morphologyPass",aVeto).put("B_morphologyPass",bVeto)
                            .put("jointControlStack",jointControlEvidence(box.periodDays,box.epochBtjd,box.durationHours,box.depthPpm/1e6,checked))
                            .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
                        gateEvidence?.let { receipt.put("B_gateWindowEvidence",it) }
                        if(state.researchCapture!=null)receipt.put("morphologyResearchEvidence",org.json.JSONArray(morphologyEvidence))
                        retainPassReview(receipt,"DENSE_PHASE_FIXED_B_REVIEW")
                    } else state.analysisTrace.note("DENSE_PHASE_FIXED_B_REVIEW",
                        if(denseCount==denseWindow.gridPoints)"NO_ESTIMABLE_NOMINATION" else "GRID_NOT_COMPLETE",
                        JSONObject().put("nominationSha256",frozen))
                }
            }

            // Review the same predeclared single-sector A-only refinement recipe on
            // eligible first-pass seeds, BEFORE standard A qualification or testing B. The B span/quality only
            // defines the baseline eligibility; B flux, catalog ephemerides and B
            // outcomes are never inputs to the nomination. Do not select this lane
            // based on baseline B failure, which would add holdout selection bias.
            val coherentSeed = bls.diagnosticBox
            if (coherentSeed != null && native && pass == 1 && a.sectors.size == 1 && holdout.sectors.size == 1 &&
                a.sectors.single().observation.excludedErrors == 0 &&
                holdout.sectors.single().observation.excludedErrors == 0) {
                state.analysisTrace.note("COHERENT_A_ONLY_NOMINATION","STARTED_OUTCOME_UNRESOLVED")
                val coherentContext = currentCoroutineContext()
                fun checkCoherent() {
                    coherentContext.ensureActive()
                    state.checkActive()
                    if (sliceExpired()) throw CoherentReviewSliceExpired()
                }
                val nomination = JSONObject()
                    .put("scope", "SHADOW_ONLY_NO_PROMOTION")
                    .put("method", "A_ONLY_TWO_TEMPORAL_HALVES_COMMON_DEPTH_V2")
                    .put("seedPeriodDays", coherentSeed.periodDays)
                    .put("seedDurationHours", coherentSeed.durationHours)
                    .put("seedUncalibratedSde", bls.uncensoredSde ?: JSONObject.NULL)
                    .put("seedPassesStandardDiscoveryGate", qualifies(bls, standard))
                    .put("nominationUsesHoldoutFlux",false)
                    .put("parameterUncertaintyStatus", "NOT_ESTIMATED")
                    .put("fapStatus", "UNAVAILABLE_NOT_ESTIMATED")
                var nominationSha: String? = null
                try {
                    checkCoherent()
                    // The original surface stays outside the ordinary nomination receipt.
                    var researchGrid: com.synthesis.engine.xilon.HunterCoherentGridEvidence?=null
                    val gridCapture: ((com.synthesis.engine.xilon.HunterCoherentGridEvidence)->Unit)? =
                        if(state.researchCapture==null) null else { grid -> researchGrid=grid }
                    val shadow = HunterCoherentShadow.searchSingleDiscovery(residualA,
                        coherentSeed.periodDays, standard.minimum, standard.maximum, coherentSeed.durationHours / 24,
                        gridCapture, ::checkCoherent)
                    nomination.put("status", shadow.state).put("trialPeriods", shadow.trialPeriods)
                        .put("rawScoreLane","COHERENT_TWO_A_HALVES_CONDITIONAL_WHITE_GAIN_V1")
                        .put("rawMaximumConditionalWhiteGain",shadow.maximumConditionalWhiteGain ?: JSONObject.NULL)
                        .put("evaluatedFiniteInformationTemplates",shadow.evaluatedFiniteInformationTemplates ?: JSONObject.NULL)
                        .put("nonrepresentableInformationTemplates",shadow.nonrepresentableInformationTemplates ?: JSONObject.NULL)
                        .put("rawScoreStatus",when {
                            shadow.evaluatedFiniteInformationTemplates==null||
                                shadow.nonrepresentableInformationTemplates==null -> "UNAVAILABLE_LOCAL_SEARCH_NOT_COMPLETED"
                            shadow.nonrepresentableInformationTemplates>0L -> "COMPLETED_LOCAL_SEARCH_NONREPRESENTABLE_TEMPLATE"
                            shadow.evaluatedFiniteInformationTemplates==0L -> "COMPLETED_LOCAL_SEARCH_NO_ESTIMABLE_TEMPLATE"
                            shadow.maximumConditionalWhiteGain?.isFinite()==true -> "FINITE_COMPLETED_LOCAL_SEARCH_SCORE"
                            else -> "UNAVAILABLE_LOCAL_SEARCH_NOT_COMPLETED"
                        })
                        .put("rawScoreIsComparableToBlsOrNativeLikelihood",false)
                        // A positive retained gain cannot hide an unresolved
                        // nonrepresentable trial in this local search.
                        .put("conditionalScoreArithmeticComplete",
                            if(shadow.evaluatedFiniteInformationTemplates==null||
                                shadow.nonrepresentableInformationTemplates==null) JSONObject.NULL
                            else shadow.evaluatedFiniteInformationTemplates>0L&&
                                shadow.nonrepresentableInformationTemplates==0L&&
                                shadow.maximumConditionalWhiteGain?.isFinite()==true)
                    researchGrid?.templateEvidence?.let { ev ->
                        nomination.put("orderedTemplateResearchEvidence",JSONObject()
                            .put("scope","COHERENT_A_ONLY_SIGNED_TEMPLATE_CUSTODY_NOT_CALIBRATION")
                            .put("visited",ev.visited).put("structurallyUnavailable",ev.structurallyUnavailable)
                            .put("finite",ev.finite).put("nonrepresentable",ev.nonrepresentable)
                            .put("positive",ev.positive).put("orderedSha256",ev.orderedSha256)
                            .put("minSigned",ev.minSigned?:JSONObject.NULL).put("maxSigned",ev.maxSigned?:JSONObject.NULL)
                            .put("recordBytes",37).put("calibrationEligible",false))
                    }
                    val box = shadow.best
                    if (box != null) {
                        val period = box.periodDays
                        val epoch = box.midTransitBtjd
                        val hours = box.durationDays * 24
                        val depth = box.commonDepth
                        val (ac,gateEvidenceA) = directGate("COHERENT_FIXED_A",residualA,epoch,period,hours,depth,::checkCoherent)
                        val shapeA = morphologyReview("COHERENT_FIXED_A",residualA,period,epoch,hours,::checkCoherent) {
                            nomination.put("morphologyResearchEvidence",it)
                        }
                        val aVeto = PlanetHunterPolicy.passesVeto(shapeA.oddEvenSigmaDiff, shapeA.secondarySnr)
                        val aQualified = HunterResiduals.coveragePass(1, ac.supported) && aVeto &&
                            hours > 0 && hours < 6 * period &&
                            HunterResiduals.depthGate(depth * 1e6) == HunterResiduals.DepthGate.WITHIN
                        nomination.put("periodDays", period).put("epochBtjd", epoch)
                            .put("durationHours", hours).put("depthPpm", (depth * 1e6).takeIf { it.isFinite() } ?: JSONObject.NULL)
                            .put("conditionalWhiteImprovementNotSde", box.improvement)
                            .put("A_supported", ac.supported).put("A_covered", ac.covered)
                            .put("A_morphologyPass", aVeto).put("A_seedQualifiedReview", aQualified)
                        gateEvidenceA?.let { nomination.put("A_gateWindowEvidence",it) }
                        // Seal the A-only nomination even when B subsequently cannot
                        // be checked. The linked second receipt may not refit it.
                        val frozen = retainPassReview(nomination, "COHERENT_A_ONLY_NOMINATION")
                        nominationSha = frozen
                        researchGrid?.let { grid ->
                            state.researchCapture?.captureCoherentGrid(frozen,grid) {
                                coherentContext.ensureActive(); state.checkActive()
                            }
                        }
                        // A weak but physically estimable nomination is still evaluated at its fixed
                        // A ephemeris in B. This is diagnostic only; A qualification remains required
                        // for the numerical-review flag and there is no promotion path.
                        if (period.isFinite() && period > 0 && epoch.isFinite() &&
                            hours.isFinite() && hours > 0 && hours < 6*period &&
                            HunterResiduals.depthGate(depth * 1e6) == HunterResiduals.DepthGate.WITHIN) {
                            state.analysisTrace.note("COHERENT_FIXED_B_REVIEW","STARTED_OUTCOME_UNRESOLVED")
                            checkCoherent()
                            val alternate = maskedHoldout(period, epoch, hours, depth, availableB, ::checkCoherent)
                            var coherentMorphology:JSONObject?=null
                            val altShapeB = morphologyReview("COHERENT_FIXED_B",availableB,period,epoch,hours,::checkCoherent) {
                                coherentMorphology=it
                            }
                            val bVeto = PlanetHunterPolicy.passesVeto(altShapeB.oddEvenSigmaDiff, altShapeB.secondarySnr)
                            val bRepeat = HunterResiduals.passesRepeat(1, alternate.baseline)
                            val aliasResult = aliasReview(residualA, availableB, epoch, period, hours, depth, 1, ::checkCoherent)
                            val alias=aliasResult.first
                            retainPassReview(JSONObject().put("scope", "SHADOW_ONLY_NO_PROMOTION")
                                .put("status", "FIXED_A_REVIEW_COMPLETED")
                                .put("nominationSha256", frozen)
                                .put("heldout", maskedReceipt(alternate))
                                .put("A_seedQualifiedReview",aQualified)
                                .put("B_repeatPass", bRepeat).put("B_morphologyPass", bVeto)
                                .also { json -> coherentMorphology?.let { json.put("morphologyResearchEvidence",it) } }
                                .put("thirdAliasConflict", alias)
                                .also { json -> aliasResult.second?.let { json.put("thirdAliasResearchGateEvidence",it) } }
                                .put("passesNumericalReviewOnly", aQualified && bRepeat && bVeto && !alias)
                                .put("fapStatus", "UNAVAILABLE_NOT_ESTIMATED"), "COHERENT_FIXED_B_REVIEW")
                        } else state.analysisTrace.note("COHERENT_FIXED_B_REVIEW","NO_VALID_FIXED_B_GEOMETRY",
                            JSONObject().put("nominationSha256",frozen))
                    } else {
                        val frozen=retainPassReview(nomination, "COHERENT_A_ONLY_NOMINATION")
                        researchGrid?.let { grid ->
                            state.researchCapture?.captureCoherentGrid(frozen,grid) {
                                coherentContext.ensureActive(); state.checkActive()
                            }
                        }
                        state.analysisTrace.note("COHERENT_FIXED_B_REVIEW","NO_ESTIMABLE_NOMINATION")
                    }
                } catch (_: CoherentReviewSliceExpired) {
                    // The optional review must not stall or alter the existing BLS
                    // search. Explicitly record incomplete diagnostic coverage.
                    retainPassReview(JSONObject().put("scope", "SHADOW_ONLY_NO_PROMOTION")
                        .put("status", "INCOMPLETE_TIME_SLICE")
                        .put("nominationSha256", nominationSha ?: JSONObject.NULL)
                        .put("fapStatus", "UNAVAILABLE_NOT_ESTIMATED"), "COHERENT_REVIEW_INCOMPLETE")
                }
            } else if(native&&pass==1) {
                val why=JSONObject().put("seedPresent",coherentSeed!=null)
                    .put("discoverySectors",a.sectors.size).put("validationSectors",holdout.sectors.size)
                    .put("discoveryExcludedErrorRows",a.sectors.sumOf{it.observation.excludedErrors})
                    .put("validationExcludedErrorRows",holdout.sectors.sumOf{it.observation.excludedErrors})
                state.analysisTrace.note("COHERENT_A_ONLY_NOMINATION","NOT_APPLICABLE_TO_NOMINATION_POLICY",why)
                state.analysisTrace.note("COHERENT_FIXED_B_REVIEW","NOT_APPLICABLE_TO_NOMINATION_POLICY",why)
            }
            if (!qualifies(bls, standard))
                return terminal(Kind.A_BELOW_THRESHOLD,unvalidatedAlternatives("DISCOVERY_GATE"))
            val depth = HunterResiduals.depthGate(bls.transitDepthPpm)
            if (depth != HunterResiduals.DepthGate.WITHIN) {
                val diagnostic = unvalidatedAlternatives("DEPTH_${depth.name}")
                    .put("minimumDepthPpm", HunterResiduals.MIN_DEPTH_PPM)
                    .put("minimumDepthPpmExclusive",true)
                    .put("maximumDepthPpm", HunterResiduals.MAX_DEPTH_PPM)
                    .put("maximumDepthPpmExclusive",true)
                    .put("fittedDepthPpm", bls.transitDepthPpm.takeIf { it.isFinite() } ?: JSONObject.NULL)
                    .put("fittedPeriodDays", bls.bestPeriodDays)
                return terminal(Kind.A_BELOW_THRESHOLD, diagnostic)
            }
            val window = standard
            currentCoroutineContext().ensureActive()
            val local = HunterEphemeris(p.tic, bls.bestPeriodDays, bls.bestEpochBtjd, bls.transitDurationHours)
            val independent = residualB ?: holdout.data
            val activeTimes = residualA.asSequence().map { it.btjd } + independent.asSequence().map { it.btjd }
            val previousMaskMatches = masks.mapNotNull { previous ->
                val match=HunterTceMatcher.compare(local,previous,a.data.first().btjd,holdout.data.last().btjd)
                    ?: return@mapNotNull null
                if(match.multiplier==1 || HunterTceMatcher.hasPairedCoverage(match,local,previous,activeTimes))
                    previous to match else null
            }
            fun dominantTrialEvidence() = JSONObject().put("trialPeriodDays",local.periodDays)
                .put("epochBtjd",local.epochBtjd).put("durationHours",local.durationHours)
                .put("depthPpm",bls.transitDepthPpm).put("uncalibratedSde",bls.uncensoredSde ?: JSONObject.NULL)
            if(previousMaskMatches.isNotEmpty()){
                val matchedMasks=org.json.JSONArray(previousMaskMatches.map{(prior,m)->
                    JSONObject().put("periodDays",prior.periodDays).put("epochBtjd",prior.epochBtjd)
                        .put("durationHours",prior.durationHours).put("multiplier",m.multiplier)
                        .put("relativePeriodError",m.relativePeriodError)
                        .put("phaseErrorDays",m.maximumPhaseErrorDays)
                })
                state.analysisTrace.note("DUPLICATE_MASK_POLICY","MATCHED_PREVIOUS_MASK",
                    JSONObject().put("matchedMasks",matchedMasks).put("dominantTrial",dominantTrialEvidence()))
                return terminal(Kind.DUPLICATE_REVIEW,
                    JSONObject().put("scope","DUPLICATE_RESIDUAL_ORBITAL_REVIEW_NOT_PROMOTED")
                        .put("reason","MATCHES_PREVIOUS_MASK").put("pass",pass)
                        .put("dominantTrial",dominantTrialEvidence()).put("matchedMasks",matchedMasks)
                        .put("alternativeStatus","NOT_EVALUATED_AFTER_DUPLICATE_MASK"))
            }

            state.analysisTrace.note("CATALOG_ASSOCIATION","STARTED_OUTCOME_UNRESOLVED")
            val sources = catalog ?: catalogue(p, state).also { catalog = it }
            state.analysisTrace.note("CATALOG_ASSOCIATION","RETURNED_CATALOG_COVERAGE",sources.coverage(p.tic, local.periodDays))
            val startBtjd = a.data.first().btjd
            val endBtjd = holdout.data.last().btjd
            val matches = sources.events.mapNotNull { event ->
                HunterTceMatcher.compare(local, event.ephemeris, startBtjd, endBtjd)
                    ?.let { event to it }
            }
            val exoMatches = matches.filter { it.first.record.optString("source") == "EXOMAST_TCE" }
            val planetMatches = matches.filter { it.first.record.optString("source") == "NASA_PSCOMPPARS" }
            val coveredMatches = matches.filter { (event, m) ->
                HunterTceMatcher.hasPairedCoverage(m, local, event.ephemeris, activeTimes)
            }
            val coveredEvents = coveredMatches.map { it.first }.toSet()
            val supportedPlanets = planetMatches.filter { (event, m) ->
                m.multiplier == 1 && event in coveredEvents &&
                    event.timing?.supportsDirectMatch(local, startBtjd, endBtjd) == true
            }
            val uniquePlanet = supportedPlanets.singleOrNull()
            // An unsupported or ambiguous NASA candidate match is evidence to
            // review, never a confirmed recovery or input to a catalogue mask.
            val trustedExo = exoMatches.filter { it.first in coveredEvents }
            val trustedMatches = trustedExo + listOfNotNull(uniquePlanet)
            val assessment = assessHunterSignal(
                exactConfirmed = uniquePlanet != null,
                exactTce = trustedExo.any { it.second.multiplier == 1 },
                harmonic = matches.any { it.second.multiplier > 1 },
                confirmedHost = sources.hosts > 0,
                unresolvedHostEvents = sources.toi > 0 || !sources.ctoi.isNullOrEmpty() ||
                    exoMatches.any { it.second.multiplier == 1 && it.first !in coveredEvents } ||
                    (planetMatches.any { it.second.multiplier == 1 } && uniquePlanet == null) ||
                    sources.hosts > sources.events.count {
                        it.record.optString("source") == "NASA_PSCOMPPARS" && it.timing?.errors != null
                    },
                ctoiCheckCompleted = sources.ctoi != null
            )
            val disposition = when (assessment) {
                HunterSignalAssessment.EXACT_CONFIRMED_RECOVERY -> Kind.ARCHIVE_REDETECTED
                HunterSignalAssessment.EXACT_UNCONFIRMED_TCE_RECOVERY -> Kind.TCE_REDETECTED
                HunterSignalAssessment.HARMONIC_REVIEW -> Kind.HARMONIC_REVIEW
                HunterSignalAssessment.HOST_EVENT_NOT_COMPARABLE -> Kind.CATALOG_EVENT_UNRESOLVED
                HunterSignalAssessment.ADDITIONAL_SIGNAL_REVIEW -> Kind.CATALOGUED_HOST
                HunterSignalAssessment.UNMATCHED_IN_CHECKED_SOURCES -> Kind.NO_CATALOG_MATCH
                HunterSignalAssessment.INCOMPLETE_CHECKS -> Kind.CAMPAIGN_UNVERIFIED
            }
            state.analysisTrace.note("STANDARD_FIXED_B_AND_MORPHOLOGY","STARTED_OUTCOME_UNRESOLVED")
            val maskContext = currentCoroutineContext()
            val standardMorphology=mutableListOf<JSONObject>()
            val checkMorphology={maskContext.ensureActive();state.checkActive()}
            val af = morphologyReview("STANDARD_A",residualA,local.periodDays,local.epochBtjd,local.durationHours,
                checkMorphology){ standardMorphology.add(it) }
            val maskedReview = maskedHoldout(local.periodDays,local.epochBtjd,local.durationHours,
                bls.transitDepthPpm / 1e6,independent) {
                maskContext.ensureActive(); state.checkActive()
            }
            // The frozen mask can repair individual held-out detections, but the
            // standard promotion path requires an independent end-to-end benefit.
            // Retain original promotion evidence; publish the separate review.
            val held = maskedReview.baseline
            val splitEvidence = if (pass > 1 && HunterResiduals.passesRepeat(pass, held))
                splitReview(independent,local,bls.transitDepthPpm/1e6) {
                    maskContext.ensureActive(); state.checkActive()
                } else null
            val split=splitEvidence?.first ?: emptyList()
            val bf = morphologyReview("STANDARD_B",independent,local.periodDays,local.epochBtjd,local.durationHours,
                checkMorphology){ standardMorphology.add(it) }
            // Preserve whether the existing short-circuit alias gate actually ran.
            // No extra phase test, no changes to the prior gate order.
            var aliasEvaluation: Boolean? = null
            var aliasEvidence:JSONObject?=null
            val failure = when {
                a.sectors.any { it.observation.excludedErrors > 0 } || holdout.sectors.any { it.observation.excludedErrors > 0 } -> HunterStatus.of(Kind.FITS_UNVERIFIED)
                !PlanetHunterPolicy.passesVeto(af.oddEvenSigmaDiff, af.secondarySnr) -> HunterStatus.of(Kind.A_ECLIPSE_WARNING)
                !HunterResiduals.passesRepeat(pass, held) ->
                    HunterStatus.repeatFailure(if (held.status == "REPEATED") "NO_COVERAGE" else held.status)
                pass > 1 && !HunterResiduals.passesSplit(split) -> HunterStatus.of(Kind.RESIDUAL_SPLIT_FAILED)
                !PlanetHunterPolicy.passesVeto(bf.oddEvenSigmaDiff, bf.secondarySnr) -> HunterStatus.of(Kind.B_ECLIPSE_WARNING)
                aliasReview(residualA,independent,local.epochBtjd,local.periodDays,
                    local.durationHours,bls.transitDepthPpm/1e6,pass) { state.checkActive() }
                    .also { aliasEvidence=it.second; aliasEvaluation=it.first }.first ->
                    HunterStatus.of(Kind.HARMONIC_REVIEW)
                else -> null
            }
            state.analysisTrace.note("STANDARD_FIXED_B_AND_MORPHOLOGY","NUMERICAL_GATE_RETURNED",JSONObject().put("B_status",held.status).put("B_covered",held.covered).put("B_supported",held.supported)
                .put("B_controlCoverage",held.hasControlCoverage).put("B_controlHits",held.control)
                .put("requiredEvents",HunterResiduals.requiredEvents(pass))
                .put("A_oddEvenMeasured",af.oddEvenSigmaDiff?.takeIf{it.isFinite()}?:JSONObject.NULL)
                .put("A_secondaryMeasured",af.secondarySnr?.takeIf{it.isFinite()}?:JSONObject.NULL)
                .put("B_oddEvenMeasured",bf.oddEvenSigmaDiff?.takeIf{it.isFinite()}?:JSONObject.NULL)
                .put("B_secondaryMeasured",bf.secondarySnr?.takeIf{it.isFinite()}?:JSONObject.NULL)
                .put("A_morphologyEvidenceStatus",PlanetHunterPolicy.morphologyEvidenceStatus(af.oddEvenSigmaDiff,af.secondarySnr))
                .put("B_morphologyEvidenceStatus",PlanetHunterPolicy.morphologyEvidenceStatus(bf.oddEvenSigmaDiff,bf.secondarySnr))
                .put("A_morphologyPass",PlanetHunterPolicy.passesVeto(af.oddEvenSigmaDiff,af.secondarySnr))
                .put("B_morphologyPass",PlanetHunterPolicy.passesVeto(bf.oddEvenSigmaDiff,bf.secondarySnr))
                .put("primaryDepthPpm",bls.transitDepthPpm.takeIf{it.isFinite()}?:JSONObject.NULL)
                .put("A_secondaryDepthPpm",af.secondaryDepthPpm?.takeIf{it.isFinite()}?:JSONObject.NULL)
                .put("A_secondaryConditionalErrorPpm",af.secondaryErrorPpm?.takeIf{it.isFinite()}?:JSONObject.NULL)
                .put("B_secondaryDepthPpm",bf.secondaryDepthPpm?.takeIf{it.isFinite()}?:JSONObject.NULL)
                .put("B_secondaryConditionalErrorPpm",bf.secondaryErrorPpm?.takeIf{it.isFinite()}?:JSONObject.NULL)
                .put("thirdAliasConflictReached",failure?.kind==Kind.HARMONIC_REVIEW)
                .put("thirdAliasEvaluationReached",aliasEvaluation != null)
                .put("thirdAliasConflictResult",aliasEvaluation ?: JSONObject.NULL)
                .put("thirdAliasScope","SHORT_CIRCUIT_POLICY_RESULT_NOT_ALL_OFFSETS_CERTIFIED")
                .also { json -> aliasEvidence?.let { json.put("thirdAliasResearchGateEvidence",it) }
                    splitEvidence?.second?.let { json.put("B_splitResearchGateEvidence",it) } }
                .put("B_phaseControls",fixedRankHoldoutControls(held))
                .put("gateFailure",failure?.encode() ?: JSONObject.NULL)
                .also { if(state.researchCapture!=null)it.put("morphologyResearchEvidence",org.json.JSONArray(standardMorphology)) }
                .also { json -> maskedGateReceipts[maskedReview]?.let { json.put("B_researchGateWindowEvidence",it) } })
            val firstHoldoutSector = holdout.sectors.minOf { it.product.sector }
            val maskEligibleMatches = trustedMatches.filter { (event, _) ->
                HunterWindowEvidence.catalogFitPredatesHoldout(event.fitLastSector, firstHoldoutSector)
            }
            val hasTrustedDirect = trustedMatches.any { it.second.multiplier == 1 }
            val uniqueEarlierAlias = if (hasTrustedDirect) null else
                maskEligibleMatches.filter { it.second.multiplier > 1 }.singleOrNull()
            val canContinue = if (campaign == HunterDiscoveryCampaign.INDEX_ROSTER)
                HunterResiduals.canMask(maskEligibleMatches.any { it.second.multiplier == 1 } || uniqueEarlierAlias != null, failure == null)
                else failure == null
            val samplingContext = currentCoroutineContext()
            // A fixed-A competing model comparison on original measured PDCSAP.
            // Every physical selected sector must contribute; a missing result
            // never becomes a negative. This can only extend A-ranked investigation.
            fun rawHarmonic(group: Group): List<HunterFixedBoxHarmonicReview.Measurement?> =
                group.sectors.map { sector ->
                    samplingContext.ensureActive(); state.checkActive()
                    if (!native || pass != 1 || sliceExpired()) null
                    else sector.observation.wotanInput?.fixedBoxHarmonic(local.periodDays,local.epochBtjd,
                        local.durationHours/24) { samplingContext.ensureActive(); state.checkActive() }
                }
            val harmonicA=rawHarmonic(a)
            val harmonicB=rawHarmonic(holdout)
            val harmonicGroup=HunterFixedBoxHarmonicReview.groupReview(harmonicA,harmonicB)
            fun harmonicSide(group: Group, values: List<HunterFixedBoxHarmonicReview.Measurement?>) =
                org.json.JSONArray(group.sectors.zip(values).map { (sector,fit) ->
                    JSONObject().put("sector",sector.product.sector).put("fitsSha256",sector.observation.digest)
                        .put("fit",fit?.let{ v -> JSONObject().put("rows",v.rows).put("inTransitRows",v.inTransitRows)
                            .put("boxDepthPpm",v.boxDepthPpm).put("boxConditionalWhiteErrorPpm",v.boxConditionalWhiteErrorPpm)
                            .put("harmonicAmplitudePpm",v.harmonicAmplitudePpm)
                            .put("harmonicMinusBoxWhiteLogLikelihood",v.harmonicMinusBoxWhiteLogLikelihood)
                        }?:JSONObject.NULL)
                })
            val harmonicEvidence=JSONObject().put("scope","RAW_PDCSAP_FIXED_A_MODEL_CONTRAST_DESCRIPTIVE_NO_VETO_OR_FAP")
                .put("status",harmonicGroup.name)
                .put("method","ASTROPY_8_0_3_BLS_COMPUTE_STATS_HARMONIC")
                .put("A",harmonicSide(a,harmonicA)).put("B",harmonicSide(holdout,harmonicB))
                .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
            fun samplingEvidence(includePooled: Boolean = true): JSONObject {
                fun describe(series: List<RawFitsCadence>) = HunterWindowEvidence.sampling(series, local) {
                    samplingContext.ensureActive()
                    state.checkActive()
                }?.let {
                    JSONObject().put("centerWindows",it.sampledWindows)
                        .put("singleCadenceWindows",it.singleCenterWindows)
                        .put("twoOrMoreCadences",it.atLeastTwoCenters)
                        .put("bothHalvesSampled",it.bothHalvesSampled)
                        .put("bothHalvesAndAdjacentBaseline",it.bothHalvesAndAdjacentBaseline)
                        .put("inWindowCadences",it.inWindowCadences)
                        .put("duplicateTimestamps",it.duplicateTimes).put("invalidRows",it.invalidCadences)
                        .put("conflictingTimestampGroupsExcluded",it.conflictingTimestampGroups)
                        .put("bothHalvesAndTwoBaselineCentersOnEachSide",it.bothHalvesAndTwoBaselineCentersOnEachSide)
                } ?: JSONObject.NULL
                val resolution = HunterWindowEvidence.resolution(standard,baseline,local.periodDays,
                    local.durationHours,HUNTER_BLS_PHASE_BINS)
                val ar = describe(residualA)
                val br = describe(independent)
                return JSONObject().put("scope","FIXED_TIMING_CADENCE_CENTERS_NOT_EXPOSURE_OR_SENSITIVITY")
                    .put("A_beforeMask",if (pass == 1) ar else describe(a.data)).put("A_used",ar)
                    .put("B_beforeMask",if (pass == 1) br else describe(holdout.data)).put("B_used",br)
                    .put("pooledConditionalEvidence",if (includePooled) pooledEvidence(local.periodDays,local.epochBtjd,local.durationHours,residualA,independent) {
                        samplingContext.ensureActive(); state.checkActive()
                    } else JSONObject.NULL)
                    .put("crossTrendEvidence",referenceEvidence(local.periodDays,local.epochBtjd,local.durationHours,
                        bls.transitDepthPpm/1e6) { samplingContext.ensureActive(); state.checkActive() })
                    .put("fixedBoxHarmonicReview",harmonicEvidence)
                    .put("transitCoverageReview",coverageReview(local.periodDays,local.epochBtjd,local.durationHours) {
                        samplingContext.ensureActive(); state.checkActive()
                    })
                    .put("gridResolution",resolution?.let {
                        JSONObject().put("A_nearestLogStepDriftBoundMinutes",it.maxHalfStepTimingDriftMinutes)
                            .put("phaseBinMinutes",it.phaseBinMinutes).put("fitDurationInPhaseBins",it.durationInPhaseBins)
                            .put("A_driftBoundOverFitDuration",it.maxHalfStepDriftOverDuration)
                    } ?: JSONObject.NULL)
            }
            val vettingObservations by lazy(LazyThreadSafetyMode.NONE) {
                a.sectors.map { HunterVettingProduct(it.product,it.observation.digest,"A") } +
                    holdout.sectors.map { HunterVettingProduct(it.product,it.observation.digest,"B") }
            }
            fun beforeVettingStage() {
                if (sliceExpired()) throw reviewPending("VETTING_TIME_SLICE","VETTING")
                checkResources()
            }
            suspend fun spatialReview(): JSONObject {
                state.analysisTrace.note("SPATIAL_AND_EXTERNAL_VETTING","STARTED_OUTCOME_UNRESOLVED")
                return autonomousVetting.review(local, vettingObservations, checkpoints,
                    residualSearch = pass > 1, beforeStage = ::beforeVettingStage, ensureCurrent = state::checkActive,
                    retainResearchFieldOperands=state.researchCapture!=null).also {
                    val pix=it.optJSONArray("pixels")
                    val field=it.optJSONObject("field")
                    state.analysisTrace.note("SPATIAL_AND_EXTERNAL_VETTING","RETURNED_REVIEW",JSONObject()
                        .put("reviewStatus",it.opt("status") ?: JSONObject.NULL)
                        .put("identitySha256",it.opt("identitySha256")?:JSONObject.NULL)
                        .put("reviewBytesSha256",sha(it.toString().toByteArray(Charsets.UTF_8)))
                        .put("canonicalReviewSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(it))
                        .put("pixelStatusReceipts",pix?.let{entries->org.json.JSONArray((0 until entries.length()).map{i->
                            val px=entries.getJSONObject(i)
                            JSONObject().put("sector",px.opt("sector")).put("status",px.opt("status"))
                                .put("pairedLightCurveSha256",px.opt("pairedLightCurveSha256"))
                                .put("targetPixelSha256",px.opt("targetPixelSha256"))
                        })}?:JSONObject.NULL)
                        .put("fieldStatus",field?.opt("status")?:JSONObject.NULL)
                        .put("fieldCrowdingStatus",field?.opt("crowdingStatus")?:JSONObject.NULL)
                        .put("fieldGaiaRosterSha256",field?.opt("gaiaRosterSha256")?:JSONObject.NULL)
                        .also { trace -> field?.optJSONObject("gaiaResearchOperands")?.let { operands ->
                            trace.put("fieldGaiaOperandsStatus",operands.opt("status"))
                                .put("fieldGaiaOperandsCanonicalSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(operands))
                        } }
                        .put("fieldCatalogs",field?.optJSONArray("catalogs")?.let{entries->org.json.JSONArray((0 until entries.length()).map{i->
                            val cat=entries.getJSONObject(i)
                            JSONObject().put("catalog",cat.opt("catalog")).put("status",cat.opt("status"))
                                .put("providerScopeReachedEnd",cat.opt("providerScopeReachedEnd"))
                        })}?:JSONObject.NULL)
                        .put("astrometricEpochPropagation",it.opt("astrometricEpochPropagation")?:JSONObject.NULL))
                }
            }
            if (!canContinue) {
                val reason=checkNotNull(failure).kind
                val evidence=unvalidatedAlternatives(if (reason == Kind.HARMONIC_REVIEW) "BOTH_INTERVENING_THIRDS_REPEAT_A_B" else reason.name)
                    .put("maskedHoldoutEvidence",maskedReceipt(maskedReview).put("promotionPolicy","REVIEW_ONLY_BASELINE_GATES_UNCHANGED"))
                    .put("transitWindowEvidence",samplingEvidence(includePooled = false))
                    .put("postDetectionCatalogAssessmentOnly",assessment.name)
                    .put("catalogAssociationNotIndependentValidation",true)
                    .put("catalogCoverage",sources.coverage(p.tic, local.periodDays))
                    .put("supportedDirectCatalogAssociations",org.json.JSONArray(
                        trustedMatches.filter{it.second.multiplier==1}.map{JSONObject(it.first.record.toString())}))
                val reviewScope = HunterEclipseReviewScope.select(native,pass,reason,
                    HunterResiduals.passesRepeat(pass,held))
                if (reviewScope != HunterEclipseReviewScope.NOT_APPLICABLE) {
                    state.checkActive()
                    // Re-use the exact same fixed A timing, paired FITS lineage and
                    // resumable vetting route as an accepted local review. A true
                    // planetary occultation can raise a contrary indicator; neither
                    // that nor spatial evidence clears a numerical veto here.
                    evidence.put("eclipseWarningReviewScope",reviewScope.name)
                        .put("eclipseWarningRetained",true)
                    evidence.put("occultationPhysicsReview",autonomousVetting.cachedOccultationReview(
                        local,vettingObservations,checkpoints,bls.transitDepthPpm,
                        af.secondaryDepthPpm,af.secondaryErrorPpm,bf.secondaryDepthPpm,bf.secondaryErrorPpm,
                        ::beforeVettingStage,state::checkActive))
                    if (reviewScope == HunterEclipseReviewScope.PHYSICS_AND_SPATIAL_REVIEW_ONLY)
                        evidence.put("pixelAndExternalVetting",spatialReview())
                    else evidence.put("pixelAndExternalVetting",JSONObject()
                        .put("status","NOT_RUN_FIXED_A_HOLDOUT_NOT_REPEATED")
                        .put("fap","UNAVAILABLE_NOT_ESTIMATED"))
                    state.checkActive()
                }
                if(reason in setOf(Kind.A_ECLIPSE_WARNING,Kind.B_ECLIPSE_WARNING)){
                    val physics=evidence.optJSONObject("occultationPhysicsReview")
                    state.analysisTrace.note("ECLIPSE_PHYSICS_POLICY",
                        if(reviewScope==HunterEclipseReviewScope.NOT_APPLICABLE)"NOT_APPLICABLE_TO_DECLARED_POLICY" else "REVIEW_RETURNED",
                        JSONObject().put("scope",reviewScope.name).put("status",physics?.opt("status")?:JSONObject.NULL)
                            .put("responseSha256",physics?.opt("responseSha256")?:JSONObject.NULL)
                            .put("rawReviewSha256",physics?.let{sha(it.toString().toByteArray(Charsets.UTF_8))}?:JSONObject.NULL)
                            .put("canonicalReviewSha256",physics?.let(HunterTargetOutcomeReceipt::canonicalEvidenceSha256)?:JSONObject.NULL))
                }
                if(reason in setOf(Kind.B_NOT_RECOVERED,Kind.B_PARTIAL,Kind.B_CONTROL_ALERT,
                    Kind.A_ECLIPSE_WARNING,Kind.B_ECLIPSE_WARNING,Kind.HARMONIC_REVIEW)){
                    state.analysisTrace.note("TERMINAL_LOCAL_GATE","LOCAL_B_GATE_STOP_NO_MASK",
                        JSONObject().put("gateFailure",reason.name).put("canContinue",false)
                            .put("eclipseReviewScope",reviewScope.name))
                    state.analysisTrace.note("RESIDUAL_CONTINUATION","POLICY_SKIPPED_AFTER_LOCAL_B_GATE",
                        JSONObject().put("reason",reason.name))
                    if(reviewScope!=HunterEclipseReviewScope.PHYSICS_AND_SPATIAL_REVIEW_ONLY)
                        state.analysisTrace.note("SPATIAL_AND_EXTERNAL_VETTING","POLICY_SKIPPED_AFTER_LOCAL_B_GATE",
                            JSONObject().put("reason",reason.name).put("eclipseReviewScope",reviewScope.name))
                }
                return terminal(reason,evidence)
            }
            fun matchRecords(items: List<Pair<CatalogueEvent, com.synthesis.engine.xilon.HunterTceMatch>>) =
                org.json.JSONArray(items.map { (event, m) ->
                    JSONObject(event.record.toString()).put("multiple", m.multiplier)
                        .put("localPeriodIsLonger", m.localPeriodIsLonger)
                        .put("relativePeriodError", m.relativePeriodError)
                        .put("phaseErrorDays", m.maximumPhaseErrorDays).put("phaseToleranceDays", m.allowedPhaseErrorDays)
                        .put("predictedLongEvents", m.predictedLongEvents)
                        .put("atLeastTwoLongCyclesWithPairedTimingCoverage", event in coveredEvents)
                        .put("fitLastSector",event.fitLastSector?:JSONObject.NULL)
                        .put("firstHoldoutSector",firstHoldoutSector)
                        .put("catalogFitPredatesHoldout",HunterWindowEvidence.catalogFitPredatesHoldout(event.fitLastSector,firstHoldoutSector))
                        .put("timingBasis", when {
                            event.timing == null && event in coveredEvents -> "EXOMAST_POINT_EPHEMERIS_REDETECTION_HEURISTIC"
                            event.timing == null -> "EXOMAST_TIMING_COVERAGE_UNRESOLVED"
                            event == uniquePlanet?.first -> "NASA_COMPARABLE_DIRECT_EPHEMERIS"
                            else -> "NASA_TIMING_ASSOCIATION_UNRESOLVED"
                        })
                        .put("catalogTimingMarginDays", event.timing?.errors
                            ?.timingMarginDays(event.ephemeris, startBtjd, endBtjd)?.takeIf { it.isFinite() } ?: JSONObject.NULL)
                })
            fun retainedMaskDecision(reason: String) = JSONObject()
                .put("scope","RESIDUAL_MASK_DECISION_NOT_A_NEW_PLANET").put("reason",reason).put("pass",pass)
                .put("dominantTrial",dominantTrialEvidence())
                .put("localNumericalDecision",failure?.encode() ?: JSONObject.NULL)
                .put("catalogAssessment",assessment.name).put("catalogCoverage",sources.coverage(p.tic, local.periodDays))
                .put("trustedCatalogMatches",matchRecords(trustedMatches))
                .put("maskEligibleMatches",matchRecords(maskEligibleMatches))
                .put("A_oddEven",af.oddEvenSigmaDiff).put("A_secondary",af.secondarySnr)
                .put("B_oddEven",bf.oddEvenSigmaDiff).put("B_secondary",bf.secondarySnr)
                .put("B_status",held.status).put("B_covered",held.covered).put("B_supported",held.supported)
                .put("B_controls",org.json.JSONArray(held.controls.map{c->
                    JSONObject().put("hits",c.hits).put("covered",c.covered)
                }))
                .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
            // A trusted prior event can supply a historical mask despite a local
            // failure. Preserve that failed pass before it can disappear from
            // the next residual iteration; this does not promote or alert it.
            val rejectedPassProof=if(failure!=null) retainPassReview(retainedMaskDecision("LOCAL_GATE_FAILED_PRIOR_EVENT_MASK_POLICY"),
                "REJECTED_RESIDUAL_PASS") else null
            // Even a numerical pass can be a periodic variable. If ALL fixed-A
            // sector model comparisons prefer a sinusoid, perform the same
            // resumable A-ranked alternative search otherwise used after a failed
            // gate. Keep this signal, its normal vetting, and residual path.
            if (failure == null && harmonicGroup == HunterFixedBoxHarmonicReview.GroupReview.ALL_FAVOR_HARMONIC) {
                harmonicEvidence.put("alternativeSearchTriggered",true)
                    .put("alternativeEvidence",unvalidatedAlternatives("COMPETING_HARMONIC_BOTH_GROUPS"))
            } else {
                harmonicEvidence.put("alternativeSearchTriggered",false)
                if(failure==null){
                    val why=when{
                        !native->"NON_NATIVE_HARMONIC_REVIEW_DISABLED"
                        pass>1->"FIRST_PASS_ONLY_HARMONIC_REVIEW"
                        harmonicGroup==HunterFixedBoxHarmonicReview.GroupReview.NOT_ALL_FAVOR_HARMONIC->"HARMONIC_NOT_ALL_FAVOR"
                        else->null
                    }
                    if(why!=null)state.analysisTrace.note("ALTERNATE_REFIT",
                        "NOT_APPLICABLE_TO_NOMINATION_POLICY",JSONObject().put("reason",why))
                    else state.analysisTrace.note("ALTERNATE_REFIT","HARMONIC_MODEL_UNRESOLVED")
                }
            }
            if(native&&failure==null){
                if(pass==1){
                    val sectors=org.json.JSONArray((a.sectors.zip(harmonicA)+holdout.sectors.zip(harmonicB)).map{(sector,fit)->
                        JSONObject().put("sector",sector.product.sector).put("fitsSha256",sector.observation.digest)
                            .put("harmonicMinusBoxWhiteLogLikelihood",fit?.harmonicMinusBoxWhiteLogLikelihood?:JSONObject.NULL)
                    })
                    state.analysisTrace.note("HARMONIC_MODEL_REVIEW","FIXED_A_MODEL_REVIEW_RETURNED",JSONObject()
                        .put("groupReview",harmonicGroup.name).put("sectors",sectors)
                        .put("alternativeSearchTriggered",harmonicEvidence.getBoolean("alternativeSearchTriggered")))
                }else state.analysisTrace.note("HARMONIC_MODEL_REVIEW","NOT_APPLICABLE_TO_DECLARED_POLICY",
                    JSONObject().put("reason","FIRST_PASS_ONLY_HARMONIC_REVIEW"))
            }
            val vettingReceipt = if (failure == null) spatialReview() else null
            if (failure == null) rows += JSONObject()
                    .put("astropyBls",nativePeriodReview())
                .put("tic", p.tic).put("sectorA", p.a.sector).put("sectorB", p.b.sector)
                .put("fileA", p.a.filename).put("fileB", p.b.filename).put("shaA", a.hashes.first()).put("shaB", holdout.hashes.first())
                .put("discoveryProducts", a.receipt()).put("validationProducts", holdout.receipt())
                .put("nA", a.rawCount).put("nB", holdout.rawCount).put("period", local.periodDays)
                .put("epoch", local.epochBtjd).put("startBtjd", a.data.first().btjd).put("endBtjd", holdout.data.last().btjd)
                .put("duration", local.durationHours).put("depth", bls.transitDepthPpm)
                .put("depthEvidence", HunterResiduals.depthEvidence(bls.transitDepthPpm))
                .put("sde", bls.sde).put("B_supported", held.supported).put("B_covered", held.covered)
                .put("maskedHoldoutEvidence",maskedReceipt(maskedReview).put("promotionPolicy","REVIEW_ONLY_BASELINE_GATES_UNCHANGED"))
                .put("B_control_support", held.controls.joinToString("/") { "${it.hits}/${it.covered}" })
                .put("B_split", org.json.JSONArray(split.map { JSONObject().put("status", it.status)
                    .put("covered", it.covered).put("supported", it.supported).put("control", it.control) }))
                .put("A_oddEven", af.oddEvenSigmaDiff).put("B_oddEven", bf.oddEvenSigmaDiff)
                .put("A_secondary", af.secondarySnr).put("B_secondary", bf.secondarySnr)
                .put("catalogDisposition", disposition.name).put("signalAssessment", assessment.name)
                .put("campaign",campaign.name).put("catalogCoverage",sources.coverage(p.tic, local.periodDays))
                .put("catalogs", "NASA TOI; NASA pscomppars; MAST TESS-EBs v1; Exo.MAST TCE; ExoFOP CTOI (see coverage)")
                .put("fapStatus", "UNAVAILABLE_NOT_ESTIMATED").put("fppStatus","UNAVAILABLE_NOT_ESTIMATED")
                .put("nfppStatus","UNAVAILABLE_NOT_ESTIMATED")
                .put("parameterUncertaintyStatus", "NOT_ESTIMATED")
                .put("measurement", "BLIND_BLS_A_HELDOUT_FIXED_EPHEMERIS_B")
                .put("pixelAndExternalVetting", checkNotNull(vettingReceipt))
                .put("tceListUrl", sources.listUrl)
                .put("tceCompared", org.json.JSONArray(sources.events.map { it.record }.filter { it.optString("source") == "EXOMAST_TCE" }))
                .put("confirmedPlanetCompared", org.json.JSONArray(sources.events.map { it.record }.filter { it.optString("source") == "NASA_PSCOMPPARS" }))
                .put("tceMatches", matchRecords(exoMatches)).put("confirmedPlanetMatches", matchRecords(planetMatches))
                .put("toiHostEntries", sources.toi).put("confirmedHostEntries", sources.hosts)
                .put("searchPass", pass).put("minSearchedPeriodDays", window.minimum).put("maxSearchedPeriodDays", window.maximum)
                .put("gridPoints", window.gridPoints).put("gridPointLimit", JSONObject.NULL)
                .put("gridPointLimitScope","FILE_ORDERED_NO_LEGACY_MEMORY_CAP_EXECUTION_SLICED")
                .put("transitWindowEvidence",samplingEvidence())
                .put("minRequiredEpochs", window.events)
                .put("gridWorkSpent", completedGrids.sumOf { it.optLong("requestedWork", 0L) })
                .put("gridWorkLimit", limit).put("gridWorkLimitScope", "DURABLE_COMPUTE_CHUNK_WITH_WALL_TIME_SLICE")
                .put("gridDriftDaysPerStep", window.gridDriftDays)
                .put("holdoutEpochAnchoredGridHalfStepDriftMinutes",
                    HunterWindowEvidence.holdoutGridHalfStepDriftMinutes(window, baseline, local.epochBtjd,
                        independent.first().btjd, independent.last().btjd) ?: JSONObject.NULL)
                .put("holdoutDriftScope", "GRID_ONLY_NOT_EPHEMERIS_UNCERTAINTY")
                .put("holdoutEphemerisCovarianceStatus", "NOT_ESTIMATED")
                .put("retainedA", residualA.size).put("retainedB", independent.size)
                .put("masks", org.json.JSONArray(masks.map { e -> JSONObject().put("periodDays", e.periodDays)
                    .put("epochBtjd", e.epochBtjd).put("durationHours", e.durationHours) }))
                .put("review", "LOCAL_REPEATED_SIGNAL_ONLY_NOT_A_CONFIRMED_PLANET")
                .also { row -> if (campaign.researchOnly) row.put("candidateHostResearch", JSONObject()
                    .put("scope", "EXPERIMENTAL_UNCONFIRMED_HOST_SEARCH")
                    .put("status", when (assessment) {
                        HunterSignalAssessment.EXACT_CONFIRMED_RECOVERY,
                        HunterSignalAssessment.EXACT_UNCONFIRMED_TCE_RECOVERY -> "CATALOG_EVENT_RECOVERED_INDEPENDENTLY"
                        HunterSignalAssessment.HARMONIC_REVIEW -> "HARMONIC_REVIEW_NOT_ADDITIONAL"
                        else -> if (pass > 1) "RESIDUAL_SIGNAL_ASSOCIATION_INCOMPLETE" else "HOST_SIGNAL_ASSOCIATION_INCOMPLETE"
                    })
                    .put("numericalGatesPassed", true)
                    .put("scientificValidation", "UNAVAILABLE_NEW_SEARCH_FAMILY_NOT_CALIBRATED")
                    .put("notificationPolicy", "DISABLED")) }

            if(failure==null){
                val candidate=rows.last()
                candidate.put("reviewedAt",if (publicNative)
                    publicReviewTime(checkpoints,inputDigest,pass,candidate) else System.currentTimeMillis())
                val raw=candidate.toString()
                val alertEligible=HunterExoMast.needsManualReview(disposition)
                val evidence=HunterTargetOutcomeReceipt.prehistoryCandidateEvidence(p.tic,campaign.name,seedPair,inputDigest,
                    HunterDiscoveryCampaign.PERIODIC_REVIEW_REVISION,receiptWriterBuild(),pass,raw,alertEligible,
                    a.receipt(),holdout.receipt())
                val bytes=evidence.toString().toByteArray(Charsets.UTF_8)
                checkResources(bytes.size)
                state.checkActive()
                val proof=try {
                    state.recordUnpromoted(HunterSignalHistory.persistUnpromoted(File(context.noBackupFilesDir,"hunter-unpromoted-v1"),bytes))
                }catch(e:IOException){throw HunterResumableTransport.LocalStorage(e)}
                state.analysisTrace.note("PREHISTORY_CANDIDATE","CANDIDATE_RETURNED",JSONObject()
                    .put("tic",p.tic).put("pass",pass).put("period",local.periodDays)
                    .put("epoch",local.epochBtjd).put("duration",local.durationHours)
                    .put("catalogDisposition",disposition.name).put("alertEligible",alertEligible)
                    .put("candidateBytesSha256",sha(raw.toByteArray(Charsets.UTF_8))).put("candidateProofSha256",proof))
            }

            fun stopHarmonicMask():Search {
                val evidence=retainedMaskDecision("HARMONIC_ONLY_NO_RESIDUAL_MASK")
                state.analysisTrace.note("RESIDUAL_CONTINUATION","POLICY_STOPPED_HARMONIC_ONLY",JSONObject()
                    .put("reason","HARMONIC_ONLY_NO_RESIDUAL_MASK")
                    .put("trustedCatalogMatches",evidence.optJSONArray("trustedCatalogMatches"))
                    .put("dominantTrial",dominantTrialEvidence()))
                return terminal(Kind.HARMONIC_REVIEW,evidence)
            }

            // Externally identified signals may be masked even if the local held-out test
            // cannot confirm them. They are not saved as independently recovered in that case.
            // An unmatched signal supplies a mask only after passing its own held-out check.
            val mask = if (campaign != HunterDiscoveryCampaign.INDEX_ROSTER) {
                // In the blind campaigns the residual series is defined solely by the
                // fit in A, not by catalogue ephemerides or by flux from B.
                if (trustedMatches.any { it.second.multiplier > 1 } && trustedMatches.none { it.second.multiplier == 1 })
                    return stopHarmonicMask()
                local
            } else if (uniqueEarlierAlias == null) {
                if (trustedMatches.any { it.second.multiplier > 1 } && trustedMatches.none { it.second.multiplier == 1 })
                    return stopHarmonicMask()
                local
            } else {
                val (event, match) = uniqueEarlierAlias
                HunterResiduals.knownTransitMask(local, event.ephemeris, match)
            }
            val maskBasis=if(campaign!=HunterDiscoveryCampaign.INDEX_ROSTER||uniqueEarlierAlias==null)
                "LOCAL_A_EPHEMERIS" else "PRIOR_CATALOG_ALIAS"
            if(campaign==HunterDiscoveryCampaign.INDEX_ROSTER&&(failure!=null||uniqueEarlierAlias!=null)){
                val proof=if(failure!=null)checkNotNull(rejectedPassProof) else
                    retainPassReview(retainedMaskDecision("PRIOR_CATALOG_ALIAS_MASK_POLICY"),"CATALOG_ALIAS_MASK_APPLIED")
                state.analysisTrace.note("KNOWN_MASK_POLICY","VERIFIED_PRIOR_CATALOG_MASK_SELECTED",JSONObject()
                    .put("proofSha256",proof).put("localNumericalDecision",failure?.encode()?:JSONObject.NULL)
                    .put("firstHoldoutSector",firstHoldoutSector).put("maskBasis",maskBasis)
                    .put("maskEligibleMatches",matchRecords(maskEligibleMatches))
                    .put("trustedCatalogMatches",matchRecords(trustedMatches))
                    .put("dominantTrial",dominantTrialEvidence()))
                if(failure!=null)for(lane in listOf("ASTROPY_REFIT","ALTERNATE_REFIT","SPATIAL_AND_EXTERNAL_VETTING"))
                    state.analysisTrace.note(lane,"POLICY_SKIPPED_AFTER_KNOWN_CATALOG_MASK",
                        JSONObject().put("reason","LOCAL_GATE_FAILED_PRIOR_EVENT_MASK_POLICY"))
            }
            state.analysisTrace.note("RESIDUAL_CONTINUATION","STARTED_OUTCOME_UNRESOLVED")
            masks += mask
            val captureA=if(state.researchCapture!=null)HunterResidualMaskCapture(masks.size) else null
            val captureB=if(state.researchCapture!=null)HunterResidualMaskCapture(masks.size) else null
            val maskContextCheck={cadenceContext.ensureActive();state.checkActive()}
            val nextA=if(captureA==null)HunterResiduals.apply(a.data,masks)
                else HunterResiduals.apply(a.data,masks,maskContextCheck,captureA::retain)
            val nextB=if(captureB==null)HunterResiduals.apply(holdout.data,masks)
                else HunterResiduals.apply(holdout.data,masks,maskContextCheck,captureB::retain)
            val gateA = HunterResiduals.residualGate(nextA, residualA, a.data.size)
            val gateB = HunterResiduals.residualGate(nextB, independent, holdout.data.size)
            state.analysisTrace.note("RESIDUAL_CONTINUATION","MASK_DATA_POLICY_EVALUATED",JSONObject().put("gateA",gateA.name).put("gateB",gateB.name).put("remainingA",nextA.size).put("remainingB",nextB.size)
                .put("maskBasis",maskBasis)
                .put("mask",JSONObject().put("periodDays",mask.periodDays).put("epochBtjd",mask.epochBtjd)
                    .put("durationHours",mask.durationHours))
                .put("maskBits",JSONObject().put("tic",mask.tic)
                    .put("periodBits",mask.periodDays.toRawBits().toString())
                    .put("epochBits",mask.epochBtjd.toRawBits().toString())
                    .put("durationHoursBits",mask.durationHours.toRawBits().toString()))
                .also { detail ->
                    if(captureA!=null&&captureB!=null) {
                        val maskSequence=org.json.JSONArray(masks.map { e -> JSONObject()
                            .put("tic",e.tic).put("periodBits",e.periodDays.toRawBits().toString())
                            .put("epochBits",e.epochBtjd.toRawBits().toString())
                            .put("durationHoursBits",e.durationHours.toRawBits().toString()) })
                        val previousSequence=org.json.JSONArray((0 until maskSequence.length()-1).map{maskSequence.getJSONObject(it)})
                        val ar=captureA.receipt(a.data,residualA,nextA,gateA,maskContextCheck)
                        val br=captureB.receipt(holdout.data,independent,nextB,gateB,maskContextCheck)
                        require(validResidualMaskOperands(ar,masks.size)&&validResidualMaskOperands(br,masks.size)&&
                            ar.getString("previousCadenceOrderSha256")==passCadenceOrderA&&
                            br.getString("previousCadenceOrderSha256")==passCadenceOrderB)
                        detail.put("maskResearchEvidence",JSONObject().put("scope","ACTUAL_RESIDUAL_TRANSITION_NOT_FAP")
                            .put("calibrationEligible",false).put("pass",pass).put("maskCount",masks.size)
                            .put("maskSequence",maskSequence)
                            .put("maskSequenceSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(maskSequence))
                            .put("previousMaskSequenceSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(previousSequence))
                            .put("A",ar).put("B",br))
                    }
                })
            if (gateA != HunterResiduals.ResidualGate.WITHIN || gateB != HunterResiduals.ResidualGate.WITHIN)
                return terminal(Kind.RESIDUAL_INSUFFICIENT, JSONObject().put("scope", "RESIDUAL_NOT_SEARCHED")
                    .put("reason", "MASK_DATA_POLICY").put("nextPass", pass + 1)
                    .put("requiredFraction", HunterResiduals.MIN_RETAINED_FRACTION)
                    .put("originalA", a.data.size).put("remainingA", nextA.size).put("gateA", gateA.name)
                    .put("originalB", holdout.data.size).put("remainingB", nextB.size).put("gateB", gateB.name))
            state.analysisTrace.closePass("RESIDUAL_MASK_POLICY_WITHIN",continues=true)
            residualA = nextA
            residualB = nextB
            pass++
        }
    }

    private suspend fun screenMono(tic: Long, products: List<HunterProduct>, state: State): Search {
        require(products.isNotEmpty() && products.all { it.tic == tic })
        state.analysisTrace.note("MONO_SCREEN","STARTED_OUTCOME_UNRESOLVED",JSONObject().put("requestedProducts",products.size),0)
        val events = org.json.JSONArray()
        val receipts = org.json.JSONArray()
        var previousEnd = Double.NEGATIVE_INFINITY
        val hashes = mutableSetOf<String>()
        // A single-sector TIC is eligible. Screen one resident product at a time
        // and never invent a held-out sector when its photometry is unavailable.
        for (product in products) {
            state.checkActive()
            currentCoroutineContext().ensureActive()
            val one = photometry(product, state, HunterDownloadProduct.FITS_A, nativeSampling = true)
            if (one.data.first().btjd <= previousEnd || !hashes.add(one.digest)) {
                if(state.researchCapture!=null)state.analysisTrace.note("MONO_SCREEN","SCREEN_INCOMPLETE_OVERLAPPING",
                    HunterMonoReceipt.researchScreenDetail(products.size,receipts,events,false),0)
                return Search(HunterStatus.of(Kind.OVERLAPPING))
            }
            previousEnd = one.data.last().btjd
            val productReceipt = Group(listOf(SectorData(product, one))).receipt().getJSONObject(0)
            receipts.put(productReceipt)
            measureIsolatedDipWithEvidence(one.data, if(state.researchCapture!=null) { operands ->
                fun bits(value: Long?): Any = value?.toString() ?: JSONObject.NULL
                productReceipt.put("researchMonoOperands", JSONObject()
                    .put("schema","HUNTER_MONO_OPERANDS_V1").put("inputRows",operands.inputRows)
                    .put("usableRows",operands.usableRows).put("preparedSeriesSha256",operands.preparedSeriesSha256)
                    .put("baselineBits",bits(operands.baselineBits)).put("scatterBits",bits(operands.scatterBits))
                    .put("cadenceDaysBits",bits(operands.cadenceDaysBits)).put("testedCadences",operands.testedCadences)
                    .put("belowThresholdCadences",operands.belowThresholdCadences)
                    .put("allGroups",operands.allGroups ?: JSONObject.NULL).put("qualifyingGroups",operands.qualifyingGroups ?: JSONObject.NULL)
                    .put("longestGroup",operands.longestGroup ?: JSONObject.NULL).put("groupRosterSha256",operands.groupRosterSha256 ?: JSONObject.NULL)
                    .put("peakFiniteStandardizedDeficitBits",bits(operands.peakFiniteStandardizedDeficitBits))
                    .put("nonfiniteStandardizedDeficits",operands.nonfiniteStandardizedDeficits).put("outcome",operands.outcome.name))
            } else null) { outcome, groups ->
                productReceipt.put("dipScreenOutcome", outcome.name)
                    .put("qualifyingThresholdGroups", groups ?: JSONObject.NULL)
            }?.let { dip ->
                events.put(HunterMonoReceipt.event(product.sector, product.filename, product.url, one.digest, dip))
            }
            state.analysisTrace.note("MONO_PRODUCT","SCREEN_PRODUCT_RETURNED",productReceipt,0)
        }
        val trace = JSONObject().put("scope","SINGLE_DIP_SCREEN_ONLY_NOT_A_CONFIRMED_EVENT")
            .put("tic",tic).put("candidateDips",events).put("products",receipts).put("timeReference","BTJD_TDB")
            .put("periodDays",JSONObject.NULL).put("physicalOrbitStatus", "NOT_INFERRED_FROM_ONE_SCREEN_DIP").put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
            .put("fppStatus","UNAVAILABLE_NOT_ESTIMATED").put("nfppStatus","UNAVAILABLE_NOT_ESTIMATED")
            .put("coverage","SELECTED_PRODUCTS_ONLY").put("reviewedAt",System.currentTimeMillis())
        val screenDetail=if(state.researchCapture!=null)HunterMonoReceipt.researchScreenDetail(products.size,receipts,events,true)
            else JSONObject().put("returnedProducts",receipts.length()).put("candidateDips",events.length())
        state.analysisTrace.note("MONO_SCREEN","SCREEN_RETURNED",screenDetail,0)
        return Search(HunterStatus.of(if (events.length() == 1) Kind.MONO_SCREEN_REVIEW else Kind.MONO_SCREEN_UNRESOLVED),
            monoScreen = trace)
    }

    private suspend fun runSurvey(
        prefs: SharedPreferences, state: State, started: Long, sliceMillis: Long?,
    ): Outcome {
        val pair = state.session?.pair ?: Settings.selected(prefs)
        val campaign = state.session?.campaign ?: Settings.selectedCampaign(prefs)
        val experiment = if (campaign.researchOnly)
            state.researchCapture?.candidateHostScopeOrNull() ?: return Outcome.ABORTED else null
        // Preserve the historical strict-intersection cursor and outcomes.
        // Multi-group periodic campaigns now admit a target with at least one
        // actual seed product in each fixed chronological A/B group.
        val broaden = pair.multi && campaign != HunterDiscoveryCampaign.SINGLE_DIP_REVIEW
        val scope = campaign.checkpoint(HunterResiduals.checkpointScope(pair)) +
            (if (broaden) HunterSurveyCoverage.PAIRED_ROSTER_POLICY + "_" else "") +
            (experiment?.let { "research_${it.planSha256}_${it.tic}_" } ?: "")
        val tokenKey = state.session?.let { "manual_${it.token}_digest" }
        val pendingOutcomeKey = scope + "pending_outcome_commit"
        val researchHandoffKey = scope + "research_terminal_handoff_v1"
        val outcomeRoot = File(context.noBackupFilesDir, "hunter-target-outcomes-v1")
        val custodyContext=currentCoroutineContext()
        fun custodyVerificationCheck():()->Unit {
            var checks=0
            return {
                custodyContext.ensureActive();state.checkActive()
                if(HunterExecutionPolicy.sliceExpired(SystemClock.elapsedRealtime(),started,sliceMillis)) {
                    if(BuildConfig.DEBUG)Log.i("HunterTransport","HUNTER_RAW_GRID_CUSTODY_VERIFICATION_YIELD")
                    throw RawGridCustodySliceExpired()
                }
                // Readback uses bounded 16 KiB blocks. Recheck the existing
                // storage/memory reserve periodically, without loading words.
                if((checks++ and 255)==0)checkResources()
            }
        }
        // The cursor transaction persists a pointer to its verified precommit.
        // Recover the missing terminal record before touching another target,
        // even if new catalogue inputs will subsequently require a fresh scan.
        fun terminalHandoff(precommit:String, tic:Long, digest:String):String? =
            state.researchCapture?.let { capture ->
                "$precommit:" + capture.terminalHandoffIdentity(tic,campaign.name,pair.name,digest,precommit)
            }
        fun finishPendingOutcome(): Boolean {
            val pending = prefs.getString(pendingOutcomeKey, null)
            val marker = prefs.getString(researchHandoffKey,null)
            val capture = state.researchCapture
            // A completed capture may restart after the pending key was cleared,
            // but only the cursor-bound marker and the original receipt can
            // authenticate that terminal manifest. Normal runs ignore old markers.
            val precommit = pending ?: if(capture?.hasTerminalManifest()==true)
                marker?.substringBefore(':') ?: return false else return true
            state.checkActive()
            try {
                val cursor=prefs.getLong(scope + "cursor", 0L)
                val digest=prefs.getString(scope + "digest", null).orEmpty()
                if(capture!=null) {
                    if(marker==null || marker!=terminalHandoff(precommit,cursor,digest))return false
                } else if(marker?.substringBefore(':')==precommit) {
                    // Do not discard another research run's pending custody.
                    return false
                }
                val payload = HunterTargetOutcomeReceipt.committedFromPrecommit(
                    outcomeRoot, precommit, prefs.getLong(scope + "cursor", 0L),
                    campaign.name, pair.name, prefs.getString(scope + "digest", null).orEmpty(),custodyVerificationCheck())
                checkResources(payload.size)
                HunterSignalHistory.persistUnpromoted(outcomeRoot, payload)
                state.researchCapture?.captureTerminal(payload,outcomeRoot,
                    File(context.noBackupFilesDir,"hunter-unpromoted-v1")) {
                    custodyContext.ensureActive();state.checkActive()
                }
            } catch (e: IOException) {
                throw HunterResumableTransport.LocalStorage(e)
            }
            return Settings.commitWhileCurrent(prefs, state.session) { it.remove(pendingOutcomeKey) }
        }
        val recovery=state.researchCapture!=null &&
            (prefs.contains(pendingOutcomeKey) || state.researchCapture.hasTerminalManifest())
        if (!finishPendingOutcome()) return Outcome.ABORTED
        if(recovery) {
            // The authorized frame contained one remaining TIC. Its science
            // was committed already; never restart the search or re-alert it.
            if(tokenKey!=null)Settings.commitWhileCurrent(prefs,state.session){it.remove(tokenKey)}
            Settings.finish(prefs,state.session,state.current.copy(phase=HunterRunPhase.COMPLETE,tic=null,
                product=null,bytesDownloaded=0,bytesTotal=null))
            return Outcome.COMPLETE
        }
        Settings.commitWhileCurrent(prefs, state.session) {
            it.putString(Settings.STATUS, HunterStatus.of(Kind.INDEX, pair.a.toLong(), pair.b.toLong()).encode())
        }
        fun indexReceipt(sector: Int, parsed: HunterMastIndexCache.Parsed, cached: Boolean) =
            JSONObject().put("sector",sector).put("sha256",parsed.sha).put("bytes",parsed.size)
                .put("resultCount",parsed.products.size).put("delivery",if(cached) "CACHE" else "LIVE")
                .put("sourceUrl",parsed.sourceUrl ?: JSONObject.NULL)
                .put("retrievedAtDeviceEpochMillis",parsed.retrievedAtMillis ?: JSONObject.NULL)
                .put("sourceStatus",if(parsed.sourceUrl == null) "LEGACY_URL_NOT_RECORDED" else "EXACT_ARCHIVE_URL")
        suspend fun loadAndReadIndex(sector: Int, product: HunterDownloadProduct): Triple<Map<Long, HunterProduct>, String, JSONObject> {
            checkResources()
            val ctx = currentCoroutineContext()
            val active = { ctx.ensureActive(); state.checkActive() }
            indexes.cached(sector,active)?.let { cached ->
                state.analyze(tic = null, product = product)
                if (BuildConfig.DEBUG) Log.i("HunterTransport", "VALIDATED_INDEX_CACHE_HIT sector=$sector bytes=${cached.size}")
                return Triple(cached.products,cached.sha,indexReceipt(sector,cached,true))
            }
            val delivery = loadIndex(sector,state,product)
            val body = delivery.value as? HunterResumableTransport.Result.FileData
                ?: error("Expected file-backed sector index")
            return body.use { owned ->
                state.analyze(tic = null, product = product)
                val parsed = indexes.downloaded(sector,owned.file,owned.sha256,delivery.sourceUrl,active)
                active()
                try {
                    indexes.store(sector,owned.file,parsed,active)
                } catch (e: IOException) {
                    if (BuildConfig.DEBUG) Log.w("HunterTransport", "INDEX_CACHE_WRITE_FAILED type=${diagnostic(e)}")
                }
                Triple(parsed.products,parsed.sha,indexReceipt(sector,parsed,false))
            }
        }
        val ixA = pair.discovery.map { loadAndReadIndex(it, HunterDownloadProduct.INDEX_A) }
        val ixB = pair.validation.map { loadAndReadIndex(it, HunterDownloadProduct.INDEX_B) }
        val indexesAll = ixA + ixB
        val seedIndexes = org.json.JSONArray(indexesAll.map { it.third })
        val coverageRoster = HunterSurveyCoverage.roster(indexesAll.map { it.first.keys })
        val common = coverageRoster.matchingSeedTics
        val mono = campaign == HunterDiscoveryCampaign.SINGLE_DIP_REVIEW
        val indexRoster = when {
            mono -> indexesAll.asSequence().flatMap { it.first.keys.asSequence() }.toSet()
            broaden -> HunterSurveyCoverage.pairedRoster(ixA.map { it.first.keys }, ixB.map { it.first.keys })
            else -> common
        }
        val roster = experiment?.let { if (it.tic in indexRoster) setOf(it.tic) else emptySet() } ?: indexRoster
        val rosterScope = when {
            experiment != null -> "EXACT_RESEARCH_CANDIDATE_HOST_FROM_NATIVE_AB_ROSTER"
            mono -> "SELECTED_INDEX_UNION"
            broaden -> "AT_LEAST_ONE_PRODUCT_PER_CONFIGURED_AB_GROUP"
            else -> "SELECTED_INDEX_INTERSECTION"
        }
        if (experiment != null && roster.isEmpty()) {
            Settings.commitWhileCurrent(prefs, state.session) {
                it.putString(Settings.STATUS, HunterStatus.of(Kind.CAMPAIGN_UNVERIFIED).encode())
            }
            return Outcome.ABORTED
        }
        require(roster.isNotEmpty())
        val eb = bytes(EB_CSV, 6 * 1024 * 1024, state, HunterDownloadProduct.ECLIPSING_BINARY_CATALOGUE)
        val ebSha = sha(eb)
        val bad = PlanetHunterPolicy.ebCatalog(eb.toString(Charsets.UTF_8))
        val planningDigest = if (pair.adaptive) listOf(HunterSectorPlanner.POLICY, HunterSectorPlanner.MANIFEST_SHA256,
            HunterSectorPlanner.CADENCE_INDEX_SHA256)
            else emptyList()
        val rosterPolicy = if (broaden) listOf(HunterSurveyCoverage.PAIRED_ROSTER_POLICY) else emptyList()
        val digest = (indexesAll.map { it.second } + ebSha + planningDigest + rosterPolicy +
            (experiment?.let { listOf("CANDIDATE_HOST_RESEARCH_V1", it.planSha256, it.tic.toString()) }
                ?: emptyList())).joinToString(":")
        val pinned = tokenKey?.let { prefs.getString(it, null) }
        if (pinned != null && pinned != digest) {
            Settings.commitWhileCurrent(prefs, state.session) {
                it.putString(Settings.STATUS, HunterStatus.of(Kind.SOURCE_CHANGED).encode())
                if (tokenKey != null) it.remove(tokenKey)
            }
            Settings.finish(prefs, state.session, state.current.copy(phase = HunterRunPhase.FAILED,
                errorCode = HunterErrorCode.SOURCE_CHANGED))
            return Outcome.FAILED
        }
        if (tokenKey != null) Settings.commitWhileCurrent(prefs, state.session) { it.putString(tokenKey, digest) }
        val initialCursor = HunterResiduals.resumeCursor(prefs.getString(scope + "digest", null), digest,
            prefs.getLong(scope + "cursor", 0))
        // Build the deterministic ordered list once. No number-of-targets limit for a session.
        val (withheld, eligible) = roster.sorted().partition { it in bad }
        // Do not change the normal cursor, roster, or target ordering. Refuse
        // capture before target-specific metadata, photometry, or catalog calls.
        if (state.researchCapture?.acceptsOnlyRemainingFrame(eligible,initialCursor) == false)
            return Outcome.ABORTED
        checkResources()
        val rosterContext=currentCoroutineContext()
        val rosterIdentity=try {
            HunterTargetOutcomeReceipt.rosterIdentity(eligible,withheld,digest,
                campaign.name,pair.name,rosterScope,
                if(mono) "SINGLE_DIP_SCREEN" else HunterDiscoveryCampaign.PERIODIC_REVIEW_REVISION,
                receiptWriterBuild(),outcomeRoot) { rosterContext.ensureActive();state.checkActive() }
        } catch(e: IOException) { throw HunterResumableTransport.LocalStorage(e) }
        // A separate frozen analysis-priority plan is observational metadata,
        // not an ordering change to the monotone durable scientific cursor.
        val priorityPlan=try {
            HunterTargetOutcomeReceipt.coveragePriorityPlan(eligible,ixA.map{it.first.keys},
                digest,campaign.name,pair.name,rosterIdentity.getString("identitySha256"),outcomeRoot) {
                rosterContext.ensureActive();state.checkActive()
            }
        } catch(e:IOException){throw HunterResumableTransport.LocalStorage(e)}
        val queue = eligible.asSequence().filter { it > initialCursor }.chunked(24).flatMap { batch ->
            // The archive scan is by TIC shard; retain metadata for one small batch only.
            val metadata = if (pair.adaptive && !mono) HunterSectorPlanner.snapshotProducts(batch.toSet()) else emptyMap()
            val supplement = if (pair.adaptive && !mono) HunterSectorPlanner.cadenceInventory(batch.toSet()) else emptyMap()
            batch.asSequence().map { tic -> Triple(tic, metadata[tic].orEmpty(), supplement[tic]) }
        }.iterator()
        val legacyScopes = when (campaign) {
            HunterDiscoveryCampaign.INDEX_ROSTER -> HunterResiduals.previousCheckpointScopes(pair) +
                campaign.previousCheckpoint(HunterResiduals.checkpointScope(pair))
            HunterDiscoveryCampaign.SINGLE_DIP_REVIEW, HunterDiscoveryCampaign.UNCONFIRMED_HOST_RESIDUALS_RESEARCH -> emptyList()
            else -> listOf(campaign.previousCheckpoint(HunterResiduals.checkpointScope(pair)))
        }
        val exactLegacyScopes = legacyScopes.filter { prefs.getString(it + "digest", null) == digest }
        val legacyCursor = exactLegacyScopes.maxOfOrNull { prefs.getLong(it + "cursor", 0) } ?: 0L
        val sameLegacyInputs = exactLegacyScopes.isNotEmpty()
        val replayProgress = if (sameLegacyInputs && legacyCursor > 0)
            HunterResiduals.replayProgress(eligible, legacyCursor, initialCursor) else HunterResiduals.ReplayProgress(0, 0)
        val snapshot = JSONObject().put("pair", pair.name).put("campaign", campaign.name)
            .put("archivesSha", digest).put("previousCursor", initialCursor)
            .put("seedIndexReceipts",seedIndexes)
            .put("analysisRevision",if (mono) JSONObject.NULL else HunterDiscoveryCampaign.PERIODIC_REVIEW_REVISION)
            .put("discoverySectors", org.json.JSONArray(pair.discovery)).put("validationSectors", org.json.JSONArray(pair.validation))
            .put("indexIntersection", common.size).put("ebExcluded", withheld.size)
            .put("seedIndexUnion",coverageRoster.unionCount)
            .put("notInEverySeedIndex",coverageRoster.outsideSeedIntersection)
            .put("seedTargetScope",rosterScope)
            .put("seedTargetCount",roster.size).put("operationalRosterIdentity",rosterIdentity)
            .put("coveragePriorityPlan",priorityPlan)
            .put("eligibleAfterEbPolicy",eligible.size)
            .put("ebWithheld", JSONObject().put("scope", "NOT_SEARCHED_BY_EB_POLICY")
                .put("source", EB_CSV).put("sha256", ebSha).put("count", withheld.size)
                .put("ticIds", org.json.JSONArray(withheld)))
            .put("legacyCursor", legacyCursor).put("legacySameInputs", sameLegacyInputs)
            .put("replayOldCohortSize", replayProgress.cohortSize).put("replayOldCohortDone", replayProgress.finished)
            .put("replayOldCohortMeaning","CURSOR_CONSIDERED_ONLY_NOT_COMPLETE_GRID_COVERAGE")
        val noTargets = !queue.hasNext()
        while (queue.hasNext()) {
            currentCoroutineContext().ensureActive()
            state.checkActive()
            if (HunterExecutionPolicy.sliceExpired(SystemClock.elapsedRealtime(), started, sliceMillis)) {
                state.publish(state.current.copy(phase = HunterRunPhase.PAUSED))
                return Outcome.YIELDED
            }
            val (tic, indexedProducts, cadenceInventory) = queue.next()
            if (BuildConfig.DEBUG) Log.i("HunterTransport","HUNTER_TARGET_BEGIN campaign=${campaign.name} pair=${pair.name} tic=$tic")
            val monoProducts = if (mono) indexesAll.mapNotNull { it.first[tic] }.sortedBy { it.sector } else emptyList()
            // The chosen products, rather than nominal configured sectors,
            // define the A/B observation span. HunterPair still checks nonempty
            // disjoint chronological groups and one TIC. FITS gates are unchanged.
            val seed = if (mono) null else HunterPair(ixA.mapNotNull { it.first[tic] }, ixB.mapNotNull { it.first[tic] })
            val plan = if (pair.adaptive && seed != null) HunterSectorPlanner.choose(
                seed, indexedProducts + cadenceInventory?.standardSupplement.orEmpty(),
            ) else null
            val p = plan?.pair ?: seed
            fun selectedPlan() = JSONObject()
                .put("discoveryFiles",org.json.JSONArray((p?.discovery ?: monoProducts).map { it.filename }))
                .put("validationFiles",org.json.JSONArray(p?.validation.orEmpty().map { it.filename }))
                .put("cadenceSeconds",120).put("seedIndexReceipts",seedIndexes)
                .put("seedTargetScope",rosterScope).put("seedTargetCount",roster.size)
                .put("operationalRosterIdentity",rosterIdentity).put("coveragePriorityPlan",priorityPlan)
                .put("eligibleRosterOrdinal",eligible.binarySearch(tic).takeIf{it>=0}?:JSONObject.NULL)
                .put("rosterRecordOrdinal",eligible.binarySearch(tic).takeIf{it>=0}?.let{rank->
                    val blocked=withheld.binarySearch(tic)
                    if(blocked<0)rank.toLong()+(-blocked.toLong()-1L) else null
                }?:JSONObject.NULL)
                .put("eligibleRosterMemberTic",eligible.binarySearch(tic).takeIf{it>=0}?.let{eligible[it]}?:JSONObject.NULL)
                .put("adaptiveSelectionEnabled",pair.adaptive)
            state.startTargetEvidence(tic)
            // Content-addressed records survive last-summary replacement. They
            // are not candidate history and never enter a FAP denominator.
            fun outcomeRecord(event: String, result: Search? = null,
                              cursor: HunterStatus? = null, savedCount: Int? = null,
                              alertEligible: Int? = null, pending: PendingGrid? = null,
                              diagnosticType: String? = null, adaptive: JSONObject? = null): String {
                val record = HunterTargetOutcomeReceipt.build(tic,campaign.name,pair.name,digest,
                    receiptWriterBuild(),selectedPlan(),state.targetProductEvidence(),
                    result?.completedGrids?.takeIf{it.isNotEmpty()} ?: pending?.completed ?: state.analysisTrace.completedGrids(),pending?.receipt,event,
                    result?.status?.encode(),cursor?.encode(),result?.rows?.size,savedCount,
                    alertEligible,result?.campaignSelection,diagnosticType)
                    .put("unpromotedEvidenceSha256",org.json.JSONArray(state.unpromotedEvidence()))
                val trace=state.analysisTrace.snapshot()
                record.put("analysisLaneTrace",trace)
                // Measure the actual policy decision before historical dedup
                // without claiming notification, scientific truth, or rank FAP.
                val preHistoryEligible=result?.rows?.count{row ->
                    HunterExoMast.needsManualReview(Kind.valueOf(row.getString("catalogDisposition")))
                }
                record.put("terminalFamilyEndpoint",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(
                    record,trace,preHistoryEligible,adaptive,File(context.noBackupFilesDir,"hunter-unpromoted-v1"),
                    state::checkActive,reviewTimeAvailable={
                        !HunterExecutionPolicy.sliceExpired(SystemClock.elapsedRealtime(),started,sliceMillis)
                    },reviewResourcesAvailable={size->
                        try {
                            checkResources(size)
                            val runtime=Runtime.getRuntime()
                            val spare=runtime.maxMemory()-(runtime.totalMemory()-runtime.freeMemory())
                            // Parser, decoded strings and byte buffers need
                            // headroom; defer this verification, not science.
                            spare>=size.toLong()*8+4L*1024*1024
                        } catch(_:Unavailable){false}
                    }))
                record.put("preHistoryOperationalAlertEligibleCount",preHistoryEligible?:JSONObject.NULL)
                val operational=HunterTargetOutcomeReceipt.operationalBinaryEndpoint(record){opportunity->
                    record.put("conditionalTerminalOpportunity",opportunity)
                }
                record.put("operationalBinaryEndpoint",operational)
                if(event=="WORKER_RETURNED_PRECOMMIT"){
                    record.put("rawGridCustodyProtocol","HUNTER_BLS_RETAINED_RAW_V1")
                        .put("rawWindowStatusCustodyProtocol","HUNTER_BLS_RETAINED_WINDOW_COUNTS_V1")
                    // Validate all complete score/status grids referenced by the terminal
                    // record before publishing precommit or advancing cursor.
                    try {
                        HunterTargetOutcomeReceipt.verifyDurableGridCustody(outcomeRoot,record,custodyVerificationCheck())
                    } catch(e:IOException) {throw HunterResumableTransport.LocalStorage(e)}
                }
                val payload = record.toString().toByteArray(Charsets.UTF_8)
                checkResources(payload.size)
                return try {
                    HunterSignalHistory.persistUnpromoted(outcomeRoot,payload)
                } catch (e: IOException) {
                    throw HunterResumableTransport.LocalStorage(e)
                }
            }
            val describeAdaptiveCoverage: (Int) -> JSONObject? = if (plan == null || p == null || seed == null) { { null } } else {
                val standard = indexedProducts + cadenceInventory?.standardSupplement.orEmpty() + seed.discovery + seed.validation
                val fast = cadenceInventory?.fastProducts.orEmpty()
                val metadataSpace = runCatching { HunterChronologicalSpace.from(standard, fast) }.getOrNull()
                val selected = metadataSpace?.ordinalOf(p)
                val alternateCount = HunterChronologicalWindows.windows(standard,fast).count()
                val describe: (Int) -> JSONObject = { completedGridCount ->
                    JSONObject()
                        .put("policy", HunterSectorPlanner.POLICY)
                        .put("source", HunterSectorPlanner.SNAPSHOT)
                        .put("manifestSha256", HunterSectorPlanner.MANIFEST_SHA256)
                        .put("cadenceSupplementSha256", HunterSectorPlanner.CADENCE_INDEX_SHA256)
                        .put("alternateChronologicalCuts", alternateCount)
                        .put("chronologicalMetadataSpace", metadataSpace?.let {
                            val coverage = HunterSurveyCoverage.planGridCoverage(it.count,selected,completedGridCount)
                            JSONObject().put("policy", HunterChronologicalSpace.POLICY)
                                .put("scope", "METADATA_ONLY_NOT_OBSERVED_OR_SCORED")
                                .put("metadataFilenamePreimage",JSONObject()
                                    .put("schema","HUNTER_CHRONOLOGICAL_FILENAME_PREIMAGE_V1")
                                    .put("scope","EXACT_DISTINCT_SORTED_METADATA_INPUTS_NOT_OBSERVATIONS")
                                    .put("standardFilenames",org.json.JSONArray(standard.distinct().map{p->p.filename}.sorted()))
                                    .put("fastFilenames",org.json.JSONArray(fast.distinct().map{p->p.filename}.sorted())))
                                .put("identitySha256", it.identity)
                                .put("sectorCount", it.sectorCount)
                                .put("distinctCadenceProducts", it.productCount)
                                .put("ambiguousCadenceSlotsNotSelected", it.ambiguousCadenceSlots)
                                .put("clockOrCampaignProductsNotSelected", it.excludedCampaignProducts)
                                .put("plansDecimal", it.count.toString())
                                .put("currentProductionPlanOrdinalDecimal",selected?.toString() ?: JSONObject.NULL)
                                .put("plansWithAtLeastOneCompletedGridInThisAttempt",
                                    coverage.completedMetadataPlans)
                                .put("plansWithoutACompletedGridInThisAttemptDecimal",
                                    coverage.metadataPlansWithoutFullGrid.toString())
                        } ?: JSONObject().put("scope", "UNVERIFIED_METADATA"))
                        .put("alternateCutStatus", "RESEARCH_NOT_EVALUATED")
                        .put("fast20sMetadataOnly", org.json.JSONArray(cadenceInventory?.fastIndexedSectors.orEmpty()))
                        .put("nonChronologicalMetadataOnly", org.json.JSONArray(cadenceInventory?.unsequencedCampaigns.orEmpty()))
                        .put("unprocessedIndexed120sSectors", org.json.JSONArray(plan.indexedSectors -
                            (p.discovery + p.validation).map { it.sector }.toSet()))
                        .put("indexedSectors", org.json.JSONArray(plan.indexedSectors))
                        .put("ambiguousSectors", org.json.JSONArray(plan.ambiguousSectors))
                        .put("maximumFits", 2 * HunterSectorPlanner.PRODUCTION_PRODUCTS_PER_GROUP)
                        .put("discoverySectors", org.json.JSONArray(p.discovery.map { it.sector }))
                        .put("validationSectors", org.json.JSONArray(p.validation.map { it.sector }))
                        .put("discoveryFiles",org.json.JSONArray(p.discovery.map { it.filename }))
                        .put("validationFiles",org.json.JSONArray(p.validation.map { it.filename }))
                        .put("selectedPlanCompletedGridCount",completedGridCount)
                }
                describe
            }
            state.analyze(tic)
            Settings.commitWhileCurrent(prefs, state.session) {
                it.putString(Settings.STATUS, HunterStatus.of(Kind.ANALYZING, tic).encode())
            }
            val historyKey = "signal_reviews_$tic"
            val hotJson = prefs.getString(historyKey, null)
            val latestJson = prefs.getString("review_$tic", null)
            val history = HunterSignalHistory.read(hotJson,latestJson,expectedTic = tic)
            // Legacy digest-only keys are not indexed by TIC. Use the cheap
            // hot path first and read the complete snapshot at most once only
            // when a signal survives the science path and is not in hot cache.
            val completeHistory by lazy(LazyThreadSafetyMode.NONE) {
                HunterSignalHistory.read(hotJson,latestJson,prefs.all,expectedTic = tic)
            }
            val checkpoints = File(context.noBackupFilesDir, "hunter-bls-v1/$scope")
            val targetCheckpoints = File(checkpoints, tic.toString())
            // One unfinished target per scope. Delete completed/obsolete targets only.
            checkpoints.listFiles()?.filter { it.isDirectory && it.name.toLongOrNull() != tic }
                ?.forEach { it.deleteRecursively() }
            val result = try {
                if (mono) screenMono(tic, monoProducts, state)
                else classify(requireNotNull(p), state, targetCheckpoints, digest, campaign, pair.name) {
                    HunterExecutionPolicy.sliceExpired(SystemClock.elapsedRealtime(), started, sliceMillis)
                }
            } catch (pending: PendingGrid) {
                val pendingSummary = JSONObject(snapshot.toString()).put("lastTic", tic).put("gridStop", pending.receipt)
                    .put("coverageClaim","EVALUATED_GRIDS_ONLY")
                    .put("selectedPlan",selectedPlan())
                    .put("completedGrids",org.json.JSONArray(pending.completed))
                    .put("adaptivePlan",describeAdaptiveCoverage(pending.completed.size))
                pendingSummary.put("targetOutcomeSha256",outcomeRecord("UNRESOLVED_PENDING_GRID",pending=pending,adaptive=describeAdaptiveCoverage(pending.completed.size)))
                if (!Settings.commitWhileCurrent(prefs, state.session) {
                    it.putString(Settings.STATUS, HunterStatus.of(Kind.RESIDUAL_WORK_LIMIT).encode())
                        .putString(Settings.INDEX, pendingSummary.toString())
                }) return Outcome.ABORTED
                val phase = if (pending.blocked) HunterRunPhase.FAILED else HunterRunPhase.PAUSED
                if (pending.blocked) Settings.finish(prefs, state.session, state.current.copy(phase = phase))
                else state.publish(state.current.copy(phase = phase))
                return if (pending.blocked) Outcome.FAILED else Outcome.YIELDED
            } catch (e: UnusableCurve) {
                    // A previously started numerical scan is not a terminal negative.
                    if (targetCheckpoints.listFiles()?.any { it.name.endsWith(".bin") || it.name.endsWith(".spectrum") } == true) {
                        try { outcomeRecord("UNRESOLVED_WORKER_EXCEPTION",Search(e.status),diagnosticType="SOURCE_CHANGED_AFTER_CHECKPOINT") }
                        catch (_: Exception) { /* Original failure takes priority. */ }
                        throw Unavailable(HunterErrorCode.SOURCE_CHANGED)
                    }
                    val http = e.status.arguments.firstOrNull()?.toInt()
                    val code = if (http == null) HunterErrorCode.INVALID_DATA else HunterErrorCode.HTTP
                    state.publish(state.current.copy(errorCode = code, httpCode = http))
                    Settings.commitWhileCurrent(prefs, state.session) { tx ->
                        tx.putString(Settings.LAST_FAILURE, JSONObject().put("errorCode", code.name)
                            .put("httpCode", http ?: JSONObject.NULL).put("product", state.current.product?.name)
                            .put("tic", tic).put("decision", e.status.encode()).put("at", System.currentTimeMillis()).toString())
                    }
                    Search(e.status)
                } catch (e: Exception) {
                    // Preserve failure evidence when storage permits. Never hide
                    // the original exception, or count this as a quiet target.
                    if (e !is CancellationException) {
                        try { outcomeRecord("UNRESOLVED_WORKER_EXCEPTION",diagnosticType=diagnostic(e)) }
                        catch (_: Exception) { /* Original failure takes priority. */ }
                    }
                    throw e
                }
            currentCoroutineContext().ensureActive()
            var updatedHistory = history
            val saved = result.rows.filter { candidate ->
                candidate.put("analysisRevision",HunterDiscoveryCampaign.PERIODIC_REVIEW_REVISION)
                candidate.put("receiptWriterBuild", receiptWriterBuild())
                if (HunterSignalHistory.alreadyReviewed(candidate, updatedHistory) ||
                    HunterSignalHistory.alreadyReviewed(candidate, completeHistory)) false
                else { updatedHistory = listOf(candidate) + updatedHistory; true }
            }
            val reason = if (result.rows.isNotEmpty() && saved.isEmpty()) HunterStatus.of(Kind.DUPLICATE_REVIEW)
                else result.status
            val summary = JSONObject(snapshot.toString()).put("receiptWriterBuild", receiptWriterBuild()).put("lastTic", tic).put("decision", reason.encode())
                .put("completedGrids", org.json.JSONArray(result.completedGrids))
                .put("coverageClaim", "EVALUATED_GRIDS_ONLY")
                .put("shortBandPromoted", false)
            summary.put("selectedPlan",selectedPlan())
                .put("adaptivePlan",describeAdaptiveCoverage(result.completedGrids.size))
            result.unvetted?.let { evidence ->
                if (evidence.has("discoveryProducts") && evidence.has("validationProducts")) {
                    // Independent from accepted-signal history and notifications. Write first;
                    // a storage interruption must not move this target's scientific cursor.
                    val record = JSONObject().put("schema","SINTESYS_HUNTER_UNPROMOTED_V1")
                        .put("receiptWriterBuild", receiptWriterBuild())
                        .put("tic", tic).put("campaign", campaign.name).put("seedPair",pair.name)
                        .put("analysisRevision",HunterDiscoveryCampaign.PERIODIC_REVIEW_REVISION)
                        .put("inputIdentity",digest).put("inputIdentitySha256",sha(digest.toByteArray(Charsets.UTF_8)))
                        .put("searchTermination",result.status.kind.name).put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
                        .put("completedGrids",org.json.JSONArray(result.completedGrids)).put("diagnostic",evidence)
                    val payload = record.toString().toByteArray(Charsets.UTF_8)
                    checkResources(payload.size)
                    state.checkActive()
                    val sha = try {
                        state.recordUnpromoted(HunterSignalHistory.persistUnpromoted(File(context.noBackupFilesDir, "hunter-unpromoted-v1"), payload))
                    } catch (e: IOException) {
                        throw HunterResumableTransport.LocalStorage(e)
                    }
                    evidence.put("unpromotedReceiptSha256",sha)
                }
                summary.put("scopeNotEvaluated", evidence)
            }
            result.campaignSelection?.let { summary.put("campaignSelection",it) }
            result.monoScreen?.let { monoTrace ->
                summary.put("monoScreen",monoTrace)
                // Previously only exactly-one-dip screens entered persistent
                // history. Zero/multiple screens were overwritten by the next
                // TIC. Conserve them separately without inferring a period,
                // or counting them as empirically adjudicated null controls.
                HunterMonoReceipt.unresolvedArchive(monoTrace,tic,campaign.name,pair.name,digest,
                    receiptWriterBuild())?.let { archive ->
                    val payload=archive.toString().toByteArray(Charsets.UTF_8)
                    checkResources(payload.size)
                    state.checkActive()
                    val hash=try {
                        state.recordUnpromoted(HunterSignalHistory.persistUnpromoted(
                            File(context.noBackupFilesDir,"hunter-unpromoted-v1"),payload))
                    } catch(e:IOException) {throw HunterResumableTransport.LocalStorage(e)}
                    monoTrace.put("unpromotedReceiptSha256",hash)
                }
            }
            val catalogAlertEligibleCount = saved.count { row ->
                HunterExoMast.needsManualReview(Kind.valueOf(row.getString("catalogDisposition")))
            }
            if (reason.kind == Kind.CAMPAIGN_UNVERIFIED && result.campaignSelection != null &&
                result.completedGrids.isEmpty()) {
                summary.put("targetOutcomeSha256",outcomeRecord("UNRESOLVED_CAMPAIGN_PREFLIGHT",
                    result,reason,saved.size,catalogAlertEligibleCount,adaptive=describeAdaptiveCoverage(result.completedGrids.size)))
                // It is neither eligible nor excluded. Keep the same target for the
                // next worker retry, and do not advance the scientific cursor.
                if (!Settings.commitWhileCurrent(prefs, state.session) { tx ->
                    tx.putString(Settings.STATUS,reason.encode()).putString(Settings.INDEX,summary.toString())
                }) return Outcome.ABORTED
                state.publish(state.current.copy(phase = HunterRunPhase.PAUSED))
                return Outcome.RETRYABLE
            }
            if (replayProgress.cohortSize > 0)
                summary.put("replayOldCohortDone", HunterResiduals.replayProgress(eligible, legacyCursor, tic).finished)
            val sameCampaignSources = prefs.getString(scope + "digest", null) == digest
            val considered = (if (sameCampaignSources) prefs.getLong(scope + "considered",0) else 0L) + 1
            val searched = (if (sameCampaignSources) prefs.getLong(scope + "searched",0) else 0L) +
                if (reason.kind == Kind.CAMPAIGN_OUT_OF_SCOPE || (result.completedGrids.isEmpty() && result.monoScreen == null)) 0 else 1
            summary.put("campaignTargetsProcessed",considered).put("campaignTargetsScored",searched)
            // Persist scientific terminal outcome before advancing the cursor,
            // including no-signal/invalid-FITS and policy-excluded targets.
            val targetOutcomeSha = outcomeRecord("WORKER_RETURNED_PRECOMMIT",result,reason,saved.size,catalogAlertEligibleCount,adaptive=describeAdaptiveCoverage(result.completedGrids.size))
            summary.put("targetOutcomeSha256",targetOutcomeSha)
            // Research input custody must succeed before the cursor moves.
            // A failed index/copy remains retryable on the same target.
            state.researchCapture?.requireOpenCapture()
            val custodyMarker=terminalHandoff(targetOutcomeSha,tic,digest)
            if (!Settings.commitWhileCurrent(prefs, state.session) { tx ->
                if(custodyMarker!=null)tx.putString(researchHandoffKey,custodyMarker)
                else tx.remove(researchHandoffKey)
                tx.putString(scope + "digest", digest).putLong(scope + "cursor", tic)
                    .putString(pendingOutcomeKey,targetOutcomeSha)
                    .putLong(scope + "considered",considered).putLong(scope + "searched",searched)
                    .putLong(Settings.PROCESSED, prefs.getLong(Settings.PROCESSED, 0) + 1)
                    .putString(Settings.INDEX, summary.toString()).putString(Settings.STATUS, reason.encode())
                result.monoScreen?.let { mono ->
                    mono.put("receiptWriterBuild", receiptWriterBuild())
                        .put("seedIndexReceipts",seedIndexes)
                    if (mono.optJSONArray("candidateDips")?.length() == 1) {
                        val raw = mono.toString()
                        val key = HunterSignalHistory.monoReceiptKey(scope,digest,tic,raw)
                        // A content-addressed re-evaluation is separate history, not a
                        // replacement of the earlier campaign receipt. Keep the legacy key.
                        if (!prefs.contains(key)) tx.putString(key,raw)
                        else {
                            val existing = HunterEvidenceIdentity.obj(prefs.getString(key,null))
                            val incoming = HunterEvidenceIdentity.obj(raw)
                            check(existing != null && incoming != null &&
                                HunterEvidenceIdentity.canonicalHash(existing) == HunterEvidenceIdentity.canonicalHash(incoming)) {
                                "Mono archive digest collision or corruption"
                            }
                        }
                    }
                }
                if (saved.isNotEmpty()) {
                    // Conserve legacy rows and rejected raw data in the same commit
                    // before replacing the bounded cache and global latest pointer.
                    HunterSignalHistory.preserveBeforeReplacement(hotJson, latestJson,
                        prefs.getString(Settings.LATEST, null), tic, prefs.all)
                        .forEach { (key, value) -> tx.putString(key, value) }
                    val compactRoster = JSONObject(summary.toString())
                    compactRoster.optJSONObject("ebWithheld")?.remove("ticIds")
                    saved.forEach { receipt ->
                        receipt.put("roster", compactRoster).put("ebSha", ebSha)
                        val json = receipt.toString()
                        // The recent per-host cache stays bounded for matching; this append-only
                        // receipt key keeps older evidence available for complete exports.
                        tx.putString("signal_archive_" + sha(json.toByteArray(Charsets.UTF_8)), json)
                    }
                    val row = saved.last()
                    tx.putString("review_$tic", row.toString())
                        .putString(historyKey, HunterSignalHistory.prepend(row, updatedHistory.drop(1)))
                        .putLong(Settings.REVIEWS, prefs.getLong(Settings.REVIEWS, 0) + saved.size)
                        .putString(Settings.LATEST, row.toString())
                }
            }) return Outcome.ABORTED
            if (BuildConfig.DEBUG) HunterTransportAcceptance.afterTargetCursorCommit?.invoke(tic,targetOutcomeSha)
            // The second record is linked to the persisted cursor transaction.
            // If storage fails, retry repairs that record, not the completed target.
            if (!finishPendingOutcome()) return Outcome.ABORTED
            targetCheckpoints.deleteRecursively()
            // Persist the signal receipt first; explicit STOP prevents a later alert.
            if (!campaign.researchOnly) saved.filter { row ->
                val kind = Kind.valueOf(row.getString("catalogDisposition"))
                HunterExoMast.needsManualReview(kind) && !HunterSignalHistory.previouslyAlertable(row, completeHistory)
            }.forEach { row ->
                Settings.whileCurrent(prefs, state.session) { alert(row, prefs) }
            }
        }
        if (noTargets) Settings.commitWhileCurrent(prefs, state.session) { tx ->
            tx.putString(scope + "digest", digest).putLong(scope + "cursor", initialCursor)
                .putString(Settings.STATUS, HunterStatus.of(Kind.EXHAUSTED).encode())
                .putString(Settings.INDEX, snapshot.toString())
        }
        if (tokenKey != null) Settings.commitWhileCurrent(prefs, state.session) { it.remove(tokenKey) }
        Settings.finish(prefs, state.session, state.current.copy(phase = HunterRunPhase.COMPLETE, tic = null,
            product = null, bytesDownloaded = 0, bytesTotal = null))
        return Outcome.COMPLETE
    }

    private fun alert(row: JSONObject, prefs: SharedPreferences) {
        val tic = row.getLong("tic")
        val tag = "hunter:$tic:${row.getDouble("period")}:${row.getDouble("epoch")}"
        if (!prefs.getBoolean(Settings.ALERTS, false) ||
            Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val manager=context.getSystemService(NotificationManager::class.java) ?: return
        val localized = localizedAppContext(context)
        // Recreate with the same ID to update its localized name while preserving user settings.
        manager.createNotificationChannel(NotificationChannel(CHANNEL,
            localized.getString(R.string.hunter_notification_channel), NotificationManager.IMPORTANCE_DEFAULT))
        if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return
        val intent=PendingIntent.getActivity(context,98218,Intent(context,MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        try {
            NotificationManagerCompat.from(context).notify(tag,98218,NotificationCompat.Builder(context,CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info).setOnlyAlertOnce(false).setAutoCancel(true)
                .setContentTitle(localized.getString(R.string.hunter_notification_title, tic))
                    .setSubText(java.text.NumberFormat.getNumberInstance(localized.resources.configuration.locales[0])
                        .apply { maximumFractionDigits = 5 }.format(row.getDouble("period")) + " d")
                .setContentText(localized.getString(R.string.hunter_notification_body))
                .setContentIntent(intent).build())
        } catch (_: SecurityException) {
            // Local result remains available after a platform permission race.
        }
    }

    companion object {
        private const val CHANNEL="synthesis_hunter_local_review_v1"
        const val EB_CSV="https://archive.stsci.edu/hlsps/tess-ebs/hlsp_tess-ebs_tess_lcf-ffi_s0001-s0026_tess_v1.0_cat.csv"
    }
}
