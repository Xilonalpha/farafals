package com.synthesis.service.worker

import androidx.core.content.edit

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.synthesis.MainActivity
import com.synthesis.ui.i18n.localizedAppContext
import com.synthesis.R
import com.synthesis.data.remote.api.ExoplanetArchiveApi
import com.synthesis.data.remote.api.MastExoApi
import com.synthesis.data.remote.api.MastPortalApi
import com.synthesis.data.repository.xilon.PureTicCatalogRepository
import com.synthesis.data.repository.xilon.PureTicToiPaging
import com.synthesis.data.repository.xilon.XilonRepository
import com.synthesis.domain.model.xilon.PureTicCandidate
import com.synthesis.engine.physics.AstrophysicsConstants
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import java.util.Locale

@HiltWorker
class TessMastPollingWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val pureTicCatalogRepo: PureTicCatalogRepository,
    private val xilonRepository: XilonRepository,
    private val mastExoApi: MastExoApi,
    private val mastPortalApi: MastPortalApi,
    private val exoplanetArchiveApi: ExoplanetArchiveApi
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = scanMutex.withLock {
        executeScan()
    }

    private suspend fun executeScan(): Result = withContext(Dispatchers.IO) {
        val immediate = tags.contains(TessMastPollingWorkManager.TAG_IMMEDIATE)
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        Log.d(TAG, "Starting periodic MAST & NASA TAP background polling worker...")

        try {
            val prevSector = prefs.getInt(KEY_LAST_SCOUTED_SECTOR, 0)
            val nextSector = if (prevSector <= 0) 1 else prevSector + 1
            // Do not resume a historic numeric cursor in a textual ordering.
            // Retain old preference and stored results; restart exact sweep.
            val lastToiCursor = prefs.getString(KEY_LAST_TOI_CURSOR_LEXICAL_V2, null)
            val discoveredCandidates = mutableListOf<PureTicCandidate>()
            val seenCandidateKeys = prefs.getStringSet(KEY_SEEN_CANDIDATE_KEYS, emptySet())?.toMutableSet() ?: mutableSetOf()
            var tapError: String? = null
            var vizierError: String? = null
            var lastVisitedToi: String? = null
            var tapReturnedRows = 0

            try {
                val fields = "tid,toi,toi as archive_toi_key,tfopwg_disp,ra,dec,st_tmag,st_dist,st_rad,st_teff,pl_orbper,pl_trandep,pl_trandurh,pl_rade,pl_insol,pl_eqt,rowupdate"
                val query=PureTicToiPaging.pollingQuery(fields,lastToiCursor)
                val toiRows=exoplanetArchiveApi.queryToiTable(query)
                tapReturnedRows=toiRows.size
                val keys=PureTicToiPaging.verifiedDescendingKeys(toiRows.map { it.archiveToiKey },lastToiCursor)

                for ((index,dto) in toiRows.withIndex()) {
                    val rawToi=keys[index]
                    lastVisitedToi=rawToi
                    val toiNum=dto.toi
                    val tidStr = dto.tid?.takeIf { it > 0 }?.toString() ?: continue
                    if (toiNum == null || !toiNum.isFinite() || toiNum <= 0.0 ||
                        rawToi.toDoubleOrNull()!=toiNum) continue
                    val candidateKey = "${tidStr}_TOI_$toiNum"
                    if (pureTicCatalogRepo.containsPolledToiKey(candidateKey) ||
                        candidateKey in seenCandidateKeys || "TIC:$tidStr:TOI:$toiNum" in seenCandidateKeys) continue
                    val raVal = dto.ra?.takeIf { it.isFinite() && it >= 0.0 && it < 360.0 } ?: continue
                    val decVal = dto.dec?.takeIf { it.isFinite() && it in -90.0..90.0 } ?: continue
                    val depthPpm = dto.plTranDep?.takeIf { it.isFinite() && it > 0.0 && it < 1_000_000.0 } ?: continue
                    val periodDays = dto.plOrbPer?.takeIf { it.isFinite() && it > 0.0 } ?: continue

                    var sectorLabel = "TESS Archive (neidentificat)"
                    try {
                        val tceJson = mastExoApi.getTces(tidStr)
                        val tceArr = tceJson.getAsJsonArray("TCE")
                        if (tceArr != null && tceArr.size() > 0) {
                            // Even a single TCE on the TIC is only host evidence.
                            // This polling route has no event-level ephemeris comparison.
                            sectorLabel = "MAST • listă la nivel TIC, sector neverificat"
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.d(TAG, "Non-fatal error querying MAST for TIC $tidStr: ${e.message}")
                    }

                    val durHours = dto.plTranDurH?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
                    val teff = dto.stTeff?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
                    val rad = dto.stRad?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
                    val dist = dto.stDist?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
                    val tmag = dto.stTmag?.takeIf { it.isFinite() } ?: Double.NaN
                    val disp = dto.tfopwgDisp?.trim()?.uppercase(Locale.US)?.takeIf { it.isNotEmpty() } ?: "UNKNOWN"
                    val inHz = AstrophysicsConstants.habitableZoneFluxStatus(dto.plInsol, teff) == "IN_HZ"
                    val rpEarth = dto.plRadE?.takeIf { it.isFinite() && it > 0.0 }
                        ?: if (rad > 0.0) AstrophysicsConstants.earthRadiusFromTransitDepth(rad, depthPpm) else 0.0

                    val candidate = PureTicCandidate(
                        ticId = tidStr,
                        name = "TIC $tidStr • TOI-$rawToi ($disp)",
                        sector = sectorLabel,
                        apparentMag = tmag,
                        estimatedPeriodDays = periodDays,
                        transitDurationHours = durHours,
                        transitDepthPpm = depthPpm,
                        stellarTeffK = teff,
                        stellarRadiusSun = rad,
                        stellarMassSun = 0.0,
                        distancePc = dist,
                        discoveryOrigin = "NASA Exoplanet Archive TAP Live Polling",
                        whyNoToi = "Sincronizat live din NASA TOI table (TOI-$rawToi, dispoziție $disp).",
                        potentialPlanetaryType = if (rpEarth > 0.0) {
                            val radiusLabel = String.format(Locale.US, "%.2f", rpEarth)
                            if (dto.plRadE?.let { it.isFinite() && it > 0.0 } == true)
                                "TOI $disp ($radiusLabel R⊕)"
                            else "TOI $disp (~$radiusLabel R⊕, model)"
                        } else "TOI $disp",
                        isInHabitableZone = inHz,
                        scientificPriority = "NASA TAP LIVE • $disp",
                        scientificNotes = "TIC $tidStr (RA=${String.format(Locale.US, "%.4f", raVal)}°, Dec=${String.format(Locale.US, "%.4f", decVal)}°).",
                        isLiveIngested = true,
                        ingestionTimestamp = System.currentTimeMillis(),
                        snrSigma = Double.NaN,
                        profileSymmetryDeltaSigma = Double.NaN,
                        raDeg = raVal,
                        decDeg = decVal,
                        candidateKey = candidateKey, // Legacy numeric dedup key retained.
                        officialToiId = rawToi,
                        toiCatalogRadiusEarth = dto.plRadE?.takeIf { it.isFinite() && it > 0.0 },
                        toiCatalogTeqK = dto.plEqt?.takeIf { it.isFinite() && it > 0.0 },
                        toiCatalogInsolation = dto.plInsol?.takeIf { it.isFinite() && it > 0.0 },
                        toiCatalogRowUpdated = dto.rowUpdate,
                        hasValidCoordinates = true,
                        tmagAvailable = tmag.isFinite(),
                        snrMeasured = false,
                        symmetryMeasured = false
                    )
                    discoveredCandidates.add(candidate)
                    seenCandidateKeys.add(candidateKey)
                    if (discoveredCandidates.size >= 2) break
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tapError = e.localizedMessage ?: e.javaClass.simpleName
                Log.w(TAG, "Transient error querying NASA TAP in polling worker: $tapError")
            }

            if (discoveredCandidates.isEmpty()) {
                try {
                    val liveVizieR = pureTicCatalogRepo.fetchNextLiveCandidate(nextSector)
                    if (liveVizieR != null) {
                        val key = liveVizieR.candidateKey.ifBlank { "TIC:${liveVizieR.ticId}" }
                        if (key !in seenCandidateKeys) {
                            discoveredCandidates.add(liveVizieR)
                            seenCandidateKeys.add(key)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    vizierError = e.localizedMessage ?: e.javaClass.simpleName
                    Log.w(TAG, "Transient error querying VizieR fallback: $vizierError")
                }
            }

            // Advance TOI cursor independently of whether rows were filtered/duplicated; wrap to top if exhausted
            val nextCursorValue = when {
                tapError != null -> lastToiCursor
                lastVisitedToi != null -> lastVisitedToi
                tapReturnedRows == 0 -> null
                else -> lastToiCursor
            }

            coroutineContext.ensureActive()
            val editor = prefs.edit()
                .putLong(KEY_LAST_MAST_POLL_TIMESTAMP, System.currentTimeMillis())
                .putString(KEY_LAST_TOI_CURSOR_LEXICAL_V2, nextCursorValue)
                .putStringSet(KEY_SEEN_CANDIDATE_KEYS, seenCandidateKeys)

            if (discoveredCandidates.isNotEmpty()) {
                pureTicCatalogRepo.savePolledCandidatesToRoom(discoveredCandidates)
                val totalSoFar = prefs.getInt(KEY_TOTAL_MAST_CANDIDATES, 0) + discoveredCandidates.size
                val msg = "SUCCESS (+${discoveredCandidates.size} noi ținte reale)"
                editor
                    .putString(KEY_LAST_MAST_POLL_STATUS, msg)
                    .apply { if (immediate) putString(TessMastPollingWorkManager.KEY_IMMEDIATE_STATUS, msg) }
                    .putInt(KEY_LAST_SCOUTED_SECTOR, nextSector)
                    .putInt(KEY_TOTAL_MAST_CANDIDATES, totalSoFar)
                    .putString(KEY_LATEST_POLLED_TIC, discoveredCandidates.firstOrNull()?.ticId ?: "")
                    .apply()
                postNotification(discoveredCandidates)
                Result.success()
            } else if (tapError != null && vizierError != null) {
                val msg = "ERROR (TAP: $tapError; VizieR: $vizierError)"
                editor
                    .putString(KEY_LAST_MAST_POLL_STATUS, msg)
                    .apply { if (immediate) putString(TessMastPollingWorkManager.KEY_IMMEDIATE_STATUS, msg) }
                    .apply()
                if (runAttemptCount < 3) Result.retry() else Result.failure()
            } else if (tapError != null || vizierError != null) {
                val msg = "DEGRADED (TAP: ${tapError ?: "OK"}; VizieR: ${vizierError ?: "OK"})"
                editor
                    .putString(KEY_LAST_MAST_POLL_STATUS, msg)
                    .apply { if (immediate) putString(TessMastPollingWorkManager.KEY_IMMEDIATE_STATUS, msg) }
                    .apply()
                Result.success()
            } else {
                val msg = "NO_NEW_TARGETS_IN_BATCH (nu reprezintă întregul catalog)"
                editor
                    .putString(KEY_LAST_MAST_POLL_STATUS, msg)
                    .apply { if (immediate) putString(TessMastPollingWorkManager.KEY_IMMEDIATE_STATUS, msg) }
                    .apply()
                Result.success()
            }
        } catch (e: CancellationException) {
            prefs.edit {
                putString(KEY_LAST_MAST_POLL_STATUS, "CANCELLED")
                .apply { if (immediate) putString(TessMastPollingWorkManager.KEY_IMMEDIATE_STATUS, "CANCELLED") }
            }
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "MAST Polling Worker failed: ${e.message}", e)
            val msg = "FAILED: ${e.localizedMessage}"
            prefs.edit {
                putLong(KEY_LAST_MAST_POLL_TIMESTAMP, System.currentTimeMillis())
                putString(KEY_LAST_MAST_POLL_STATUS, msg)
                .apply { if (immediate) putString(TessMastPollingWorkManager.KEY_IMMEDIATE_STATUS, msg) }
            }
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    private fun postNotification(candidates: List<PureTicCandidate>) {
        try {
            val strings = localizedAppContext(appContext)
            ensureNotificationChannelExists(strings)
            val intent = Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            val pendingIntent = PendingIntent.getActivity(
                appContext,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val title = strings.getString(R.string.notif_mast_title, candidates.size)
            val first = candidates.firstOrNull()
            val body = if (first != null) {
                strings.getString(R.string.notif_mast_added, first.name, first.transitDepthPpm.toInt())
            } else {
                strings.getString(R.string.notif_mast_catalog_updated)
            }

            val notification = NotificationCompat.Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .build()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            NotificationManagerCompat.from(appContext).notify(NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            Log.w(TAG, "Could not post background notification: ${e.message}")
        }
    }

    private fun ensureNotificationChannelExists(strings: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            strings.getString(R.string.notif_mast_channel),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = strings.getString(R.string.notif_mast_channel_description)
        }
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(channel)
    }

    companion object {
        private val scanMutex = Mutex()
        const val TAG = "TessMastPollingWorker"
        const val PREFS_NAME = "tess_mast_polling_prefs"
        const val KEY_LAST_MAST_POLL_TIMESTAMP = "key_last_mast_poll_ts"
        const val KEY_LAST_MAST_POLL_STATUS = "key_last_mast_poll_status"
        const val KEY_TOTAL_MAST_CANDIDATES = "key_total_mast_candidates"
        const val KEY_LAST_SCOUTED_SECTOR = "key_last_scouted_sector"
        const val KEY_LAST_TOI_CURSOR_EXACT = "key_last_toi_cursor_exact"
        const val KEY_LAST_TOI_CURSOR_LEXICAL_V2 = "key_last_toi_cursor_lexical_v2"
        const val KEY_LAST_TOI_CURSOR = "key_last_toi_cursor"
        const val KEY_SEEN_CANDIDATE_KEYS = "key_seen_candidate_keys"
        const val KEY_LATEST_POLLED_TIC = "key_latest_polled_tic"
        private const val CHANNEL_ID = "channel_tess_mast_polling"
        private const val NOTIFICATION_ID = 4040
    }
}
