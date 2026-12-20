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
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.synthesis.MainActivity
import com.synthesis.R
import com.synthesis.service.worker.HunterStatus.Kind
import com.synthesis.ui.i18n.localizedAppContext
import com.synthesis.data.remote.api.ExoplanetArchiveApi
import com.synthesis.engine.xilon.HunterPair
import com.synthesis.engine.xilon.HunterProduct
import com.synthesis.engine.xilon.HunterSectorPair
import com.synthesis.engine.xilon.PlanetHunterPolicy
import com.synthesis.engine.xilon.RawFitsCadence
import com.synthesis.engine.xilon.TessFitsLightCurveEngine
import com.synthesis.engine.xilon.matchesTessCadence
import com.synthesis.engine.xilon.predictSector
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

@HiltWorker
class AutonomousPlanetHunterWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted workerParameters: WorkerParameters,
    private val engine: TessFitsLightCurveEngine,
    private val archiveApi: ExoplanetArchiveApi,
    http: OkHttpClient,
) : CoroutineWorker(context,workerParameters) {
    private val client = http.newBuilder().followRedirects(false).followSslRedirects(false)
        .connectTimeout(12,TimeUnit.SECONDS).readTimeout(20,TimeUnit.SECONDS)
        .callTimeout(35,TimeUnit.SECONDS).build()

    override suspend fun doWork(): Result = mutex.withLock {
        val prefs = AutonomousPlanetHunterSettings.prefs(context)
        val immediate = tags.contains(AutonomousPlanetHunterSettings.NOW_TAG)
        if (!immediate && !prefs.getBoolean(AutonomousPlanetHunterSettings.ENABLED,false)) {
            return@withLock Result.success()
        }
        try {
            withTimeout(6 * 60 * 1000L) { withContext(Dispatchers.IO) { runBatch(prefs,immediate) } }
            Result.success()
        } catch (_: TimeoutCancellationException) {
            prefs.edit().putString(AutonomousPlanetHunterSettings.STATUS,HunterStatus.of(Kind.TIMEOUT).encode()).apply()
            if (runAttemptCount < 1) Result.retry() else Result.failure()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            prefs.edit().putString(AutonomousPlanetHunterSettings.STATUS,
                HunterStatus.of(Kind.SOURCE_FAILED).encode()).apply()
            if (runAttemptCount < 1) Result.retry() else Result.failure()
        }
    }

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it) }

    private suspend fun bytes(url: String, max: Int, filename: String? = null): ByteArray {
        var next = url
        repeat(2) { hop ->
            currentCoroutineContext().ensureActive()
            client.newCall(Request.Builder().url(next).get().build()).execute().use { response ->
                if (response.code in setOf(302,307) && hop == 0 && filename != null) {
                    val u=response.header("Location")?.toHttpUrlOrNull() ?: throw IOException("Redirect absent.")
                    if (!u.isHttps || u.host != "stpubdata.s3.us-east-1.amazonaws.com" ||
                        u.port != 443 || u.username.isNotEmpty() || u.password.isNotEmpty() ||
                        u.query != null || u.fragment != null || !u.encodedPath.startsWith("/tess/public/tid/") ||
                        u.encodedPath.substringAfterLast('/') != filename ||
                        !u.encodedPath.split('/').drop(1).all { it.matches(Regex("[A-Za-z0-9._-]+")) && it !in setOf(".","..") }) {
                        throw IOException("Redirect neautorizat.")
                    }
                    next=u.toString()
                } else {
                    if (!response.isSuccessful) {
                        if (filename != null && response.code in setOf(404,410))
                            throw UnusableCurve(HunterStatus.of(Kind.FITS_GONE, response.code.toLong()))
                        throw IOException("Arhivă HTTP ${response.code}")
                    }
                    val body=response.body ?: throw IOException("Fără răspuns.")
                    if (body.contentLength() > max) throw IOException("Produs prea mare.")
                    val output=ByteArrayOutputStream()
                    val buffer=ByteArray(16384)
                    body.byteStream().use { input ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val n=input.read(buffer)
                            if (n<0) break
                            if (n>max-output.size()) throw IOException("Produs prea mare.")
                            output.write(buffer,0,n)
                        }
                    }
                    return output.toByteArray()
                }
            }
        }
        throw IOException("Mai mult de un redirect.")
    }

    private suspend fun loadIndex(sector: Int) = bytes(
        "https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_${sector}_lc.sh",
        10 * 1024 * 1024
    )

    private class UnusableCurve(val status: HunterStatus): Exception(status.encode())
    private data class Observed(val data: List<RawFitsCadence>,val digest: String,val rawCadences: Int)

    private suspend fun photometry(p: HunterProduct): Observed {
        val file=bytes(p.url,18*1024*1024,p.filename)
        val table=engine.parseTessFitsLightCurve(file) ?: throw UnusableCurve(HunterStatus.of(Kind.FITS_INVALID))
        if (!(table.sector == p.sector && table.headerTicId?.trim()?.toLongOrNull() == p.tic &&
            table.fluxColumnName == "PDCSAP_FLUX" && table.qualityFlagStatus == "FILTERED_QUALITY_ZERO" &&
            matchesTessCadence(table.nativeCadenceSeconds,120) && table.times.size in 1200..50_000 &&
            table.fluxErrors != null && table.fluxErrors.all { it.isFinite() && it > 0.0 })) throw UnusableCurve(HunterStatus.of(Kind.FITS_UNVERIFIED))
        val points=engine.detrendLightCurve(table.times,table.fluxes,table.fluxErrors)
        if (points.size !in 200..3800 || points.first().btjd >= points.last().btjd)
            throw UnusableCurve(HunterStatus.of(Kind.FITS_TOO_FEW))
        return Observed(points,sha(file),table.times.size)
    }

    private suspend fun classify(p: HunterPair): Pair<HunterStatus,JSONObject?> {
        val a=photometry(p.a)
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
        val b=photometry(p.b)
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
        val toi=archiveApi.queryToiTable("SELECT tid,toi,tfopwg_disp FROM toi WHERE tid=$expected")
        val hosts=archiveApi.queryConfirmedTable("SELECT pl_name,hostname,tic_id FROM pscomppars WHERE tic_id='TIC $expected' OR tic_id='$expected'")
        require(toi.all { it.tid == expected } && hosts.all {
            it.ticId?.trim()?.removePrefix("TIC")?.trim()?.toLongOrNull() == expected
        }) { "Identitate de catalog invalidă." }
        if (toi.isNotEmpty() || hosts.isNotEmpty()) return HunterStatus.of(Kind.KNOWN_TARGET) to null
        return HunterStatus.of(Kind.REVIEW_SAVED) to JSONObject()
            .put("tic",p.tic).put("sectorA",p.a.sector).put("sectorB",p.b.sector)
            .put("fileA",p.a.filename).put("fileB",p.b.filename).put("shaA",a.digest).put("shaB",b.digest)
            .put("nA",a.rawCadences).put("nB",b.rawCadences).put("period",bls.bestPeriodDays)
            .put("epoch",bls.bestEpochBtjd).put("duration",bls.transitDurationHours).put("depth",bls.transitDepthPpm)
            .put("sde",bls.sde).put("B_supported",held.supported).put("B_covered",held.covered)
            .put("B_control_support",held.controls.joinToString("/") { "${it.hits}/${it.covered}" })
            .put("A_oddEven",af.oddEvenSigmaDiff).put("B_oddEven",bf.oddEvenSigmaDiff)
            .put("A_secondary",af.secondarySnr).put("B_secondary",bf.secondarySnr)
            .put("catalogs","NASA TOI and pscomppars: no TIC match; MAST TESS-EBs v1: no TIC match")
            .put("review","LOCAL_REPEATED_SIGNAL_ONLY_NOT_A_CONFIRMED_PLANET").put("reviewedAt",System.currentTimeMillis())
    }

    private suspend fun runBatch(prefs: SharedPreferences,immediate: Boolean) {
        val workKey="wm_${id}_"
        val requested=inputData.getString(AutonomousPlanetHunterSettings.ONCE_PAIR)
            ?: AutonomousPlanetHunterSettings.selected(prefs).name
        val prior=prefs.getString(workKey+"pair",null)?.let {
            PlanetHunterRunResume.Checkpoint(it,prefs.getInt(workKey+"resolved",0),prefs.getLong(workKey+"done",0L))
        }
        val checkpoint=PlanetHunterRunResume.resume(prior,requested,immediate,System.currentTimeMillis()) ?: return
        val pair=HunterSectorPair.entries.first { it.name==checkpoint.pair }
        check(prefs.edit().putString(workKey+"pair",pair.name).putInt(workKey+"resolved",checkpoint.resolved)
            .apply { if (prior?.doneAt != 0L) remove(workKey+"digest") }
            .putLong(workKey+"done",0L).commit())
        var used=checkpoint.resolved
        if (used>=PlanetHunterPolicy.BATCH_SIZE) {
            check(prefs.edit().putLong(workKey+"done",System.currentTimeMillis()).commit()); return
        }
        prefs.edit().putString(AutonomousPlanetHunterSettings.STATUS,HunterStatus.of(Kind.INDEX, pair.a.toLong(), pair.b.toLong()).encode()).apply()
        val a=loadIndex(pair.a); val b=loadIndex(pair.b)
        val ixA=PlanetHunterPolicy.index(a.toString(Charsets.UTF_8),pair.a)
        val ixB=PlanetHunterPolicy.index(b.toString(Charsets.UTF_8),pair.b)
        require(ixA.keys.any { it in ixB }) { "Nicio stea comună între indicii aleși." }
        val eb=bytes(EB_CSV,6*1024*1024)
        val ebSha=sha(eb)
        val bad=PlanetHunterPolicy.ebCatalog(eb.toString(Charsets.UTF_8))
        val digest="${sha(a)}:${sha(b)}:$ebSha"
        val previousWorkDigest=prefs.getString(workKey+"digest",null)
        if (previousWorkDigest!=null && previousWorkDigest!=digest && used>0) {
            check(prefs.edit().putString(AutonomousPlanetHunterSettings.STATUS,
                HunterStatus.of(Kind.SOURCE_CHANGED).encode())
                .putLong(workKey+"done",System.currentTimeMillis()).commit())
            return
        }
        check(prefs.edit().putString(workKey+"digest",digest).commit())
        val prefix="scope_${pair.name}_"
        val previous=prefs.getLong(prefix+"cursor",0)
        val changed=prefs.getString(prefix+"digest",null)!=digest
        val cursor=if (changed) 0 else previous
        val picks=PlanetHunterPolicy.batch(ixA,ixB,cursor) { it !in bad }
            .take(PlanetHunterPolicy.BATCH_SIZE-used)
        val snapshot=JSONObject().put("pair",pair.name).put("archivesSha",digest).put("previousCursor",cursor)
            .put("indexIntersection",ixA.keys.count { it in ixB }).put("ebExcluded",ixA.keys.count { it in ixB && it in bad })
        if (picks.isEmpty()) {
            check(prefs.edit().putString(prefix+"digest",digest).putLong(workKey+"done",System.currentTimeMillis())
                .putString(AutonomousPlanetHunterSettings.STATUS,HunterStatus.of(Kind.EXHAUSTED).encode())
                .putString(AutonomousPlanetHunterSettings.INDEX,snapshot.toString()).commit())
            return
        }
        for (p in picks) {
            currentCoroutineContext().ensureActive()
            prefs.edit().putString(AutonomousPlanetHunterSettings.STATUS,HunterStatus.of(Kind.ANALYZING, p.tic).encode()).apply()
            val flag="seen_review_${p.tic}"
            val (reason,row)=if (prefs.getBoolean(flag,false)) HunterStatus.of(Kind.DUPLICATE_REVIEW) to null
                else try { classify(p) } catch (e: UnusableCurve) { e.status to null }
            currentCoroutineContext().ensureActive()
            val processed=prefs.getLong(AutonomousPlanetHunterSettings.PROCESSED,0L)
            val summary=snapshot.put("lastTic",p.tic).put("decision",reason.encode())
            used++
            val transaction=prefs.edit().putString(prefix+"digest",digest).putLong(prefix+"cursor",p.tic)
                .putInt(workKey+"resolved",used)
                .putLong(AutonomousPlanetHunterSettings.PROCESSED,processed+1)
                .putString(AutonomousPlanetHunterSettings.INDEX,summary.toString())
                .putString(AutonomousPlanetHunterSettings.STATUS,reason.encode())
            if (row!=null) {
                val count=prefs.getLong(AutonomousPlanetHunterSettings.REVIEWS,0L)
                row.put("roster",snapshot).put("ebSha",ebSha)
                transaction.putString("review_${p.tic}",row.toString()).putBoolean(flag,true)
                    .putLong(AutonomousPlanetHunterSettings.REVIEWS,count+1)
                    .putString(AutonomousPlanetHunterSettings.LATEST,row.toString())
            }
            // Persist first. A denied notification permission does not discard the result,
            // and reserving the TIC before notify prevents repeat alerts after restarts.
            check(transaction.commit())
            // No alert after explicit WorkManager cancellation. The saved receipt is retained.
            if (row!=null && !isStopped) alert(p.tic,prefs)
        }
        check(prefs.edit().putLong(workKey+"done",System.currentTimeMillis()).commit())
    }

    private fun alert(tic: Long,prefs: SharedPreferences) {
        if (!prefs.getBoolean(AutonomousPlanetHunterSettings.ALERTS,false) ||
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
        private val mutex=Mutex()
        private const val CHANNEL="synthesis_hunter_local_review_v1"
        const val EB_CSV="https://archive.stsci.edu/hlsps/tess-ebs/hlsp_tess-ebs_tess_lcf-ffi_s0001-s0026_tess_v1.0_cat.csv"
    }
}
