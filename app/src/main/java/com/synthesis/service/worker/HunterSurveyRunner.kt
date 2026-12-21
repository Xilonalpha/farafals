package com.synthesis.service.worker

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
import com.synthesis.engine.xilon.HunterEphemeris
import com.synthesis.engine.xilon.HunterTceMatcher
import com.synthesis.engine.xilon.HunterPair
import com.synthesis.engine.xilon.HunterProduct
import com.synthesis.engine.xilon.HunterSectorPair
import com.synthesis.engine.xilon.PlanetHunterPolicy
import com.synthesis.engine.xilon.RawFitsCadence
import com.synthesis.engine.xilon.TessFitsLightCurveEngine
import com.synthesis.engine.xilon.matchesTessCadence
import com.synthesis.engine.xilon.predictSector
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

@Singleton
internal class HunterSurveyRunner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val engine: TessFitsLightCurveEngine,
    private val archiveApi: ExoplanetArchiveApi,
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
        .take(6).joinToString("/") { it.javaClass.simpleName }


    enum class Outcome { BUSY, YIELDED, COMPLETE, ABORTED, RETRYABLE, FAILED }

    class Unavailable(val code: HunterErrorCode, val http: Int? = null) : IOException(code.name)

    private class State(
        private val prefs: SharedPreferences,
        val session: Session?,
        private val source: HunterRunSource,
        private val progress: suspend (HunterExecutionSnapshot) -> Unit,
    ) {
        var current = HunterExecutionSnapshot(HunterRunPhase.STARTING, source = source)
            private set
        private var lastBytesMs = 0L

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

        fun recordVerified(product: HunterProduct, file: ByteArray, sha256: String, raw: Int, retained: Int) {
            val receipt = JSONObject().put("tic", product.tic).put("sector", product.sector)
                .put("filename", product.filename).put("sha256", sha256)
                .put("downloadBytes", file.size).put("rawCadences", raw).put("retainedCadences", retained)
                .put("verifiedAt", System.currentTimeMillis())
                .put("source", source.name).put("sessionToken", session?.token ?: JSONObject.NULL)
            if (!Settings.commitWhileCurrent(prefs, session) { it.putString(Settings.LAST_VERIFIED_FITS, receipt.toString()) })
                throw CancellationException("Hunter scope no longer active")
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
        progress: suspend (HunterExecutionSnapshot) -> Unit = {},
    ): Outcome {
        if (wait) mutex.lock() else if (!mutex.tryLock()) return Outcome.BUSY
        try {
            val prefs = Settings.prefs(context)
            if (!Settings.current(prefs, session)) return Outcome.ABORTED
            val state = State(prefs, session, source, progress)
            val started = SystemClock.elapsedRealtime()
            state.publish(state.current)
            return try {
                withContext(Dispatchers.IO) { runSurvey(prefs, state, started, sliceMillis) }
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
        url: String, max: Int, state: State, product: HunterDownloadProduct,
        filename: String? = null, tic: Long? = null,
    ): ByteArray {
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
                    checkResources(max)
                    firstProgress = true
                    latestCount = null
                    latestTotal = null
                }, afterChunk = { call, count, total ->
                    if (BuildConfig.DEBUG) HunterTransportAcceptance.afterChunk?.invoke(product, call, count, total)
                })
            } catch (e: HunterResumableTransport.Http) {
                if (filename != null && e.status in setOf(404, 410))
                    throw UnusableCurve(HunterStatus.of(Kind.FITS_GONE, e.status.toLong()))
                throw e
            }
            when (result) {
                is HunterResumableTransport.Result.Data -> {
                    state.publish(state.current)
                    return result.body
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

    private suspend fun loadIndex(sector: Int, state: State, product: HunterDownloadProduct) = bytes(
        "https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_${sector}_lc.sh",
        INDEX_MAX, state, product,
    )

    private class UnusableCurve(val status: HunterStatus): Exception(status.encode())
    private data class Observed(val data: List<RawFitsCadence>,val digest: String,val rawCadences: Int)

    private suspend fun photometry(p: HunterProduct, state: State, product: HunterDownloadProduct): Observed {
        val file=bytes(p.url,18*1024*1024,state, product, p.filename, p.tic)
        state.analyze(p.tic, product)
        val table=engine.parseTessFitsLightCurve(file) ?: throw UnusableCurve(HunterStatus.of(Kind.FITS_INVALID))
        if (!(table.sector == p.sector && table.headerTicId?.trim()?.toLongOrNull() == p.tic &&
            table.fluxColumnName == "PDCSAP_FLUX" && table.qualityFlagStatus == "FILTERED_QUALITY_ZERO" &&
            matchesTessCadence(table.nativeCadenceSeconds,120) && table.times.size in 1200..50_000 &&
            table.fluxErrors != null && table.fluxErrors.all { it.isFinite() && it > 0.0 })) throw UnusableCurve(HunterStatus.of(Kind.FITS_UNVERIFIED))
        val points=engine.detrendLightCurve(table.times,table.fluxes,table.fluxErrors)
        if (points.size !in 200..3800 || points.first().btjd >= points.last().btjd)
            throw UnusableCurve(HunterStatus.of(Kind.FITS_TOO_FEW))
        val digest = sha(file)
        state.recordVerified(p, file, digest, table.times.size, points.size)
        return Observed(points,digest,table.times.size)
    }

    private suspend fun classify(p: HunterPair, state: State): Pair<HunterStatus,JSONObject?> {
        val a=photometry(p.a, state, HunterDownloadProduct.FITS_A)
        val baseline=a.data.last().btjd-a.data.first().btjd
        val bls=engine.runBoxLeastSquares(a.data,.6,minOf(8.0,baseline*.9))
        currentCoroutineContext().ensureActive()
        if (!bls.isSignificant || bls.weightingMode != "WEIGHTED_FLUX_ERR" ||
            bls.distinctTransitEpochsCount < 3 || !bls.sde.isFinite() || bls.sde < 6.0 ||
            !bls.transitDepthPpm.isFinite() || bls.transitDepthPpm !in 100.0..30_000.0 ||
            !bls.bestPeriodDays.isFinite() || bls.bestPeriodDays !in .6..8.0 ||
            !bls.bestEpochBtjd.isFinite() || !bls.transitDurationHours.isFinite() ||
            bls.transitDurationHours <= 0.0 || bls.transitDurationHours >= 6*bls.bestPeriodDays) {
            return HunterStatus.of(Kind.A_BELOW_THRESHOLD) to null
        }
        val af=engine.computeOddEvenAndSecondary(a.data,bls.bestPeriodDays,bls.bestEpochBtjd,bls.transitDurationHours)
        if (!PlanetHunterPolicy.passesVeto(af.oddEvenSigmaDiff,af.secondarySnr))
            return HunterStatus.of(Kind.A_ECLIPSE_WARNING) to null
        val b=photometry(p.b, state, HunterDownloadProduct.FITS_B)
        if (b.data.first().btjd <= a.data.last().btjd || a.digest == b.digest)
            return HunterStatus.of(Kind.OVERLAPPING) to null
        val held=predictSector(b.data,bls.bestEpochBtjd,bls.bestPeriodDays,
            bls.transitDurationHours,bls.transitDepthPpm/1e6)
        if (!PlanetHunterPolicy.repeatPass(held.status,held.covered,held.supported,held.hasControlCoverage,held.control))
            return HunterStatus.repeatFailure(held.status) to null
        val bf=engine.computeOddEvenAndSecondary(b.data,bls.bestPeriodDays,bls.bestEpochBtjd,bls.transitDurationHours)
        if (!PlanetHunterPolicy.passesVeto(bf.oddEvenSigmaDiff,bf.secondarySnr))
            return HunterStatus.of(Kind.B_ECLIPSE_WARNING) to null
        val expected=p.tic
        state.data(HunterDownloadProduct.NASA_TOI, expected)
        val toi=withTimeout(35_000) { archiveApi.queryToiTable("SELECT tid,toi,tfopwg_disp FROM toi WHERE tid=$expected") }
        state.data(HunterDownloadProduct.NASA_CONFIRMED, expected)
        val hosts=withTimeout(35_000) { archiveApi.queryConfirmedTable("SELECT pl_name,hostname,tic_id FROM pscomppars WHERE tic_id='TIC $expected' OR tic_id='$expected'") }
        require(toi.all { it.tid == expected } && hosts.all {
            it.ticId?.trim()?.removePrefix("TIC")?.trim()?.toLongOrNull() == expected
        }) { "Identitate de catalog invalidă." }
        val local = HunterEphemeris(expected, bls.bestPeriodDays, bls.bestEpochBtjd, bls.transitDurationHours)
        val matched = org.json.JSONArray()
        val compared = org.json.JSONArray()
        val tceListUrl = HunterExoMast.listUrl(expected)
        withTimeout(95_000) {
            val listing = bytes(tceListUrl, 64 * 1024, state, HunterDownloadProduct.EXOMAST_TCE, tic = expected)
            val refs = HunterExoMast.parseChecked { HunterExoMast.list(listing.toString(Charsets.UTF_8)) }
            for (ref in refs) {
                val url = HunterExoMast.infoUrl(expected, ref)
                val body = bytes(url, 512 * 1024, state, HunterDownloadProduct.EXOMAST_TCE, tic = expected)
                val ephemeris = HunterExoMast.parseChecked {
                    HunterExoMast.ephemeris(body.toString(Charsets.UTF_8), expected, ref)
                }
                val record = JSONObject().put("event", ref.label).put("url", url)
                    .put("periodDays", ephemeris.periodDays).put("epochBtjd", ephemeris.epochBtjd)
                    .put("durationHours", ephemeris.durationHours).put("sha256", sha(body))
                compared.put(record)
                HunterTceMatcher.compare(local, ephemeris, a.data.first().btjd, b.data.last().btjd)?.let { match ->
                    matched.put(JSONObject(record.toString()).put("multiple", match.multiplier)
                        .put("localPeriodIsLonger", match.localPeriodIsLonger)
                        .put("relativePeriodError", match.relativePeriodError)
                        .put("phaseErrorDays", match.maximumPhaseErrorDays).put("phaseToleranceDays", match.allowedPhaseErrorDays))
                }
            }
        }
        // Host matches are not signal identifications. Keep them separate from a matching event.
        val disposition = HunterExoMast.disposition(matched.length(), toi.size, hosts.size)
        return HunterStatus.of(disposition) to JSONObject()
            .put("tic",p.tic).put("sectorA",p.a.sector).put("sectorB",p.b.sector)
            .put("fileA",p.a.filename).put("fileB",p.b.filename).put("shaA",a.digest).put("shaB",b.digest)
            .put("nA",a.rawCadences).put("nB",b.rawCadences).put("period",bls.bestPeriodDays)
            .put("epoch",bls.bestEpochBtjd).put("startBtjd",a.data.first().btjd).put("endBtjd",b.data.last().btjd)
            .put("duration",bls.transitDurationHours).put("depth",bls.transitDepthPpm)
            .put("sde",bls.sde).put("B_supported",held.supported).put("B_covered",held.covered)
            .put("B_control_support",held.controls.joinToString("/") { "${it.hits}/${it.covered}" })
            .put("A_oddEven",af.oddEvenSigmaDiff).put("B_oddEven",bf.oddEvenSigmaDiff)
            .put("A_secondary",af.secondarySnr).put("B_secondary",bf.secondarySnr)
            .put("catalogDisposition", disposition.name).put("catalogs","NASA TOI; NASA pscomppars; MAST TESS-EBs v1; Exo.MAST TCE")
            .put("tceListUrl", tceListUrl).put("tceCompared", compared).put("tceMatches", matched)
            .put("toiHostEntries", toi.size).put("confirmedHostEntries", hosts.size)
            .put("review","LOCAL_REPEATED_SIGNAL_ONLY_NOT_A_CONFIRMED_PLANET").put("reviewedAt",System.currentTimeMillis())
    }

    private suspend fun runSurvey(
        prefs: SharedPreferences, state: State, started: Long, sliceMillis: Long?,
    ): Outcome {
        val pair = state.session?.pair ?: Settings.selected(prefs)
        val scope = "scope_${pair.name}_"
        val tokenKey = state.session?.let { "manual_${it.token}_digest" }
        Settings.commitWhileCurrent(prefs, state.session) {
            it.putString(Settings.STATUS, HunterStatus.of(Kind.INDEX, pair.a.toLong(), pair.b.toLong()).encode())
        }
        suspend fun loadAndReadIndex(sector: Int, product: HunterDownloadProduct): Pair<Map<Long, HunterProduct>, String> {
            checkResources()
            indexes.read(sector, INDEX_MAX)?.let { cached ->
                val parsed = runCatching { PlanetHunterPolicy.index(cached.toString(Charsets.UTF_8), sector) }.getOrNull()
                if (parsed != null) {
                    state.analyze(tic = null, product = product)
                    if (BuildConfig.DEBUG) Log.i("HunterTransport", "VALIDATED_INDEX_CACHE_HIT sector=$sector bytes=${cached.size}")
                    return parsed to sha(cached)
                }
                indexes.invalidate(sector)
            }
            val body = loadIndex(sector, state, product)
            state.analyze(tic = null, product = product)
            val index = PlanetHunterPolicy.index(body.toString(Charsets.UTF_8), sector)
            state.checkActive()
            val hash = sha(body)
            try {
                indexes.writeValidated(sector, body, hash)
            } catch (e: IOException) {
                if (BuildConfig.DEBUG) Log.w("HunterTransport", "INDEX_CACHE_WRITE_FAILED type=${diagnostic(e)}")
            }
            return index to hash
        }
        val (ixA, shaA) = loadAndReadIndex(pair.a, HunterDownloadProduct.INDEX_A)
        val (ixB, shaB) = loadAndReadIndex(pair.b, HunterDownloadProduct.INDEX_B)
        val common = ixA.keys.filter { it in ixB }
        require(common.isNotEmpty())
        val eb = bytes(EB_CSV, 6 * 1024 * 1024, state, HunterDownloadProduct.ECLIPSING_BINARY_CATALOGUE)
        val ebSha = sha(eb)
        val bad = PlanetHunterPolicy.ebCatalog(eb.toString(Charsets.UTF_8))
        val digest = "$shaA:$shaB:$ebSha"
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
        val previous = prefs.getLong(scope + "cursor", 0)
        val changed = prefs.getString(scope + "digest", null) != digest
        val initialCursor = if (changed) 0 else previous
        // Build the deterministic ordered list once. No number-of-targets limit for a session.
        val queue = common.asSequence().filter { it > initialCursor && it !in bad }.sorted().iterator()
        val snapshot = JSONObject().put("pair", pair.name).put("archivesSha", digest).put("previousCursor", initialCursor)
            .put("indexIntersection", common.size).put("ebExcluded", common.count { it in bad })
        val noTargets = !queue.hasNext()
        while (queue.hasNext()) {
            currentCoroutineContext().ensureActive()
            state.checkActive()
            if (HunterExecutionPolicy.sliceExpired(SystemClock.elapsedRealtime(), started, sliceMillis)) {
                state.publish(state.current.copy(phase = HunterRunPhase.PAUSED))
                return Outcome.YIELDED
            }
            val tic = queue.next()
            val p = HunterPair(ixA.getValue(tic), ixB.getValue(tic))
            state.analyze(tic)
            Settings.commitWhileCurrent(prefs, state.session) {
                it.putString(Settings.STATUS, HunterStatus.of(Kind.ANALYZING, tic).encode())
            }
            val historyKey = "signal_reviews_$tic"
            val history = HunterSignalHistory.read(prefs.getString(historyKey, null), prefs.getString("review_$tic", null))
            val (classified, candidate) = try { classify(p, state) } catch (e: UnusableCurve) {
                    val http = e.status.arguments.firstOrNull()?.toInt()
                    val code = if (http == null) HunterErrorCode.INVALID_DATA else HunterErrorCode.HTTP
                    state.publish(state.current.copy(errorCode = code, httpCode = http))
                    Settings.commitWhileCurrent(prefs, state.session) { tx ->
                        tx.putString(Settings.LAST_FAILURE, JSONObject().put("errorCode", code.name)
                            .put("httpCode", http ?: JSONObject.NULL).put("product", state.current.product?.name)
                            .put("tic", tic).put("decision", e.status.encode()).put("at", System.currentTimeMillis()).toString())
                    }
                    e.status to null
                }
            currentCoroutineContext().ensureActive()
            val duplicate = candidate != null && HunterSignalHistory.alreadyReviewed(candidate, history)
            val reason = if (duplicate) HunterStatus.of(Kind.DUPLICATE_REVIEW) else classified
            val row = candidate.takeUnless { duplicate }
            val summary = snapshot.put("lastTic", tic).put("decision", reason.encode())
            if (!Settings.commitWhileCurrent(prefs, state.session) { tx ->
                tx.putString(scope + "digest", digest).putLong(scope + "cursor", tic)
                    .putLong(Settings.PROCESSED, prefs.getLong(Settings.PROCESSED, 0) + 1)
                    .putString(Settings.INDEX, summary.toString()).putString(Settings.STATUS, reason.encode())
                if (row != null) {
                    row.put("roster", snapshot).put("ebSha", ebSha)
                    tx.putString("review_$tic", row.toString())
                        .putString(historyKey, HunterSignalHistory.prepend(row, history))
                        .putLong(Settings.REVIEWS, prefs.getLong(Settings.REVIEWS, 0) + 1)
                        .putString(Settings.LATEST, row.toString())
                }
            }) return Outcome.ABORTED
            // Persist the signal receipt first; explicit STOP prevents a later alert.
            if (row != null && HunterExoMast.needsManualReview(reason.kind)) Settings.whileCurrent(prefs, state.session) { alert(tic, prefs) }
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

    private fun alert(tic: Long,prefs: SharedPreferences) {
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
            NotificationManagerCompat.from(context).notify(98218,NotificationCompat.Builder(context,CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info).setOnlyAlertOnce(false).setAutoCancel(true)
                .setContentTitle(localized.getString(R.string.hunter_notification_title, tic))
                .setContentText(localized.getString(R.string.hunter_notification_body))
                .setContentIntent(intent).build())
        } catch (_: SecurityException) {
            // Local result remains available after a platform permission race.
        }
    }

    companion object {
        private const val INDEX_MAX = 10 * 1024 * 1024
        private const val CHANNEL="synthesis_hunter_local_review_v1"
        const val EB_CSV="https://archive.stsci.edu/hlsps/tess-ebs/hlsp_tess-ebs_tess_lcf-ffi_s0001-s0026_tess_v1.0_cat.csv"
    }
}
