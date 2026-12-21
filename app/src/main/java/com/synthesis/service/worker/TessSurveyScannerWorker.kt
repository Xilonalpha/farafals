package com.synthesis.service.worker

import com.synthesis.ui.navigation.ScoutNotificationRoute
import androidx.core.content.edit

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.synthesis.MainActivity
import com.synthesis.ui.i18n.localizedAppContext
import com.synthesis.R
import com.synthesis.data.repository.exoplanet.TessArchiveSurveyRepository
import com.synthesis.data.repository.exoplanet.toiSurveyCoverageKey
import com.synthesis.data.repository.exoplanet.ToiInterval
import com.synthesis.domain.model.exoplanet.TessSurveyCriteria
import com.synthesis.domain.model.exoplanet.TessSurveyDiscovery
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

@HiltWorker
class TessSurveyScannerWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val tessArchiveSurveyRepository: TessArchiveSurveyRepository
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = scanMutex.withLock {
        executeScan()
    }

    private suspend fun executeScan(): Result = withContext(Dispatchers.IO) {
        val immediate = tags.contains(TessSurveyWorkManager.TAG_IMMEDIATE)
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        try {
            Log.d(TAG, "Starting background periodic TESS survey scan...")

            // Read configured criteria from preferences
            val maxTmag = prefs.getFloat(KEY_CRITERIA_MAX_TMAG, 12.0f).toDouble()
            val minSnr = prefs.getFloat(KEY_CRITERIA_MIN_SNR, 7.1f).toDouble()
            val minDepth = prefs.getFloat(KEY_CRITERIA_MIN_DEPTH_PPM, 400.0f).toDouble()
            val dwarfOnly = prefs.getBoolean(KEY_CRITERIA_DWARF_ONLY, true)
            val unvettedOnly = prefs.getBoolean(KEY_CRITERIA_UNVETTED_ONLY, true)
            val batchSize = prefs.getInt(KEY_CRITERIA_BATCH_SIZE, 6)

            val criteria = TessSurveyCriteria(
                maxTmag = maxTmag,
                minSnr = minSnr,
                minDepthPpm = minDepth,
                dwarfStarsOnly = dwarfOnly,
                unvettedNonToiPreferred = unvettedOnly,
                scanBatchSize = batchSize
            )

            val coverageKey = toiSurveyCoverageKey(criteria)
            val knownExpected = prefs.getLong(KEY_TOI_EXPECTED, -1L)
            val knownExamined = prefs.getLong(KEY_TOI_EXAMINED, -1L)
            val storedLower = prefs.getLong(KEY_TOI_LOWER, -1L)
            val storedUpper = prefs.getLong(KEY_TOI_UPPER, -1L)
            val resume = knownExpected > 0L && knownExamined in 1L until knownExpected &&
                storedLower >= 0L && storedLower < storedUpper && storedUpper <= 1_000_000_000_000L &&
                prefs.getString(KEY_TOI_CRITERIA, null) == coverageKey
            val (pending, expected) = when {
                !criteria.isValid() -> null to -1L
                resume -> ToiInterval(storedLower, storedUpper) to knownExpected
                else -> tessArchiveSurveyRepository.initialCountedToiScope(criteria)
            }
            val previousExamined = if (resume) knownExamined else 0L
            val scanResult = if (!criteria.isValid()) tessArchiveSurveyRepository.executeArchiveSurveyScan(criteria)
                else tessArchiveSurveyRepository.scanCountedToiInterval(criteria, pending, expected - previousExamined)
            coroutineContext.ensureActive()
            val nowMs = System.currentTimeMillis()

            if (scanResult.status == com.synthesis.data.repository.exoplanet.SurveyScanStatus.INVALID_CRITERIA) {
                prefs.edit {
                    putLong(KEY_LAST_RUN_TIMESTAMP, nowMs)
                    putString(KEY_LAST_RUN_STATUS, "INVALID_CRITERIA")
                    .apply { if (immediate) putString(TessSurveyWorkManager.KEY_IMMEDIATE_RUN_STATUS, "INVALID_CRITERIA") }
                }
                return@withContext Result.failure()
            }

            if (scanResult.status == com.synthesis.data.repository.exoplanet.SurveyScanStatus.NETWORK_ERROR) {
                Log.w(TAG, "TESS archive survey network error: ${scanResult.errorMessage}")
                val errStatus = "NETWORK_ERROR: ${scanResult.errorMessage ?: "Archive unreachable"}"
                prefs.edit {
                    putLong(KEY_LAST_RUN_TIMESTAMP, nowMs)
                    putString(KEY_LAST_RUN_STATUS, errStatus)
                    .apply { if (immediate) putString(TessSurveyWorkManager.KEY_IMMEDIATE_RUN_STATUS, errStatus) }
                }
                return@withContext if (runAttemptCount < 3) Result.retry() else Result.failure()
            }

            val examined = Math.addExact(previousExamined, scanResult.evaluatedCount.toLong())
            val terminalCount = if (scanResult.reachedEnd) tessArchiveSurveyRepository.qualifiedArchiveCount(criteria) else null
            if (examined > expected || scanResult.reachedEnd && (examined != expected || terminalCount != expected)) {
                val status = "TOI_INCOMPLETE_FAILURE (seen=$examined, expected=$expected, final=" +
                    (terminalCount ?: "N/A") + ")"
                check(prefs.edit().apply {
                    putLong(KEY_LAST_RUN_TIMESTAMP, nowMs)
                    putString(KEY_LAST_RUN_STATUS, status)
                    if (immediate) putString(TessSurveyWorkManager.KEY_IMMEDIATE_RUN_STATUS, status)
                }.commit()) { "TOI inconsistent coverage could not be recorded" }
                // Provider disagreement must not mark completion or advance the durable cursor.
                return@withContext Result.failure()
            }

            val discoveries = scanResult.discoveries
            val seenKeys = prefs.getStringSet(KEY_SEEN_DISCOVERY_KEYS, emptySet())?.toMutableSet() ?: mutableSetOf()
            val newDiscoveries = discoveries.filter { d ->
                val key = "${d.ticId}|${d.starName}"
                seenKeys.add(key)
            }

            // WorkManager may restart the worker. Persist the page cursor and dedup keys together
            // only after a fully fetched/validated page. An empty page ends this pass; later
            // scheduled checks start a new pass to catch edited or newly inserted catalogue rows.
            val currentTotal = prefs.getInt(KEY_TOTAL_STARS_EVALUATED, 0) + scanResult.evaluatedCount
            val currentDiscTotal = prefs.getInt(KEY_DISCOVERIES_COUNT, 0) + newDiscoveries.size

            val coverageStatus = if (scanResult.reachedEnd) "TOI_PASS_COMPLETE ($examined/$expected)"
                else "TOI_PAGE_SAVED ($examined/$expected TOI; interval checkpoint saved)"
            check(prefs.edit().apply {
                putLong(KEY_LAST_RUN_TIMESTAMP, nowMs)
                putString(KEY_LAST_RUN_STATUS, coverageStatus)
                if (immediate) putString(TessSurveyWorkManager.KEY_IMMEDIATE_RUN_STATUS, coverageStatus)
                putInt(KEY_TOTAL_STARS_EVALUATED, currentTotal)
                putInt(KEY_DISCOVERIES_COUNT, currentDiscTotal)
                putStringSet(KEY_SEEN_DISCOVERY_KEYS, seenKeys)
                putString(KEY_TOI_CRITERIA, coverageKey)
                if (scanResult.reachedEnd) {
                    remove(KEY_TOI_LOWER)
                    remove(KEY_TOI_UPPER)
                    remove(KEY_TOI_EXPECTED)
                    remove(KEY_TOI_EXAMINED)
                } else {
                    putLong(KEY_TOI_LOWER, checkNotNull(scanResult.nextIntervalStart))
                    putLong(KEY_TOI_UPPER, checkNotNull(pending).endExclusive)
                    putLong(KEY_TOI_EXPECTED, expected)
                    putLong(KEY_TOI_EXAMINED, examined)
                }
                if (newDiscoveries.isNotEmpty()) putString(KEY_LAST_DISCOVERED_TIC, newDiscoveries.first().ticId)
            }.commit()) { "TOI survey checkpoint was not saved" }

            if (newDiscoveries.isNotEmpty()) {
                Log.i(TAG, "Scout selected ${newDiscoveries.size} previously unseen NASA TOI catalogue entries.")
                postTransitAlertNotification(newDiscoveries)
            }

            Result.success()
        } catch (e: CancellationException) {
            Log.d(TAG, "TESS survey scanner background task cancelled by WorkManager.")
            prefs.edit {
                putString(KEY_LAST_RUN_STATUS, "STANDBY (Anulat/Oprit)")
                .apply { if (immediate) putString(TessSurveyWorkManager.KEY_IMMEDIATE_RUN_STATUS, "ANULAT") }
            }
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "TESS survey scanner background task failed: ${e.message}", e)
            val failStatus = "FAILED: ${e.localizedMessage}"
            prefs.edit {
                putLong(KEY_LAST_RUN_TIMESTAMP, System.currentTimeMillis())
                putString(KEY_LAST_RUN_STATUS, failStatus)
                .apply { if (immediate) putString(TessSurveyWorkManager.KEY_IMMEDIATE_RUN_STATUS, failStatus) }
            }

            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    private fun postTransitAlertNotification(discoveries: List<TessSurveyDiscovery>) {
        val strings = localizedAppContext(appContext)
        ensureNotificationChannelExists(strings)

        val primary = discoveries.first()
        val title = strings.getString(R.string.notif_toi_title, primary.ticId)
        val shortContent = strings.getString(R.string.notif_toi_summary, primary.depthPpm.toInt(), primary.snr)
        val bigText = buildString {
            appendLine("★ ${primary.starName}")
            appendLine("• " + strings.getString(R.string.notif_toi_depth, primary.depthPpm.toInt(), primary.depthMagnitudeDelta))
            appendLine("• " + strings.getString(R.string.notif_toi_period, primary.orbitalPeriodDays))
            appendLine("• " + strings.getString(R.string.notif_toi_duration, primary.transitDurationHours))
            appendLine("• " + strings.getString(R.string.notif_toi_snr, primary.snr))
            appendLine("• " + strings.getString(R.string.notif_toi_diagnostic, primary.verdictLabel))
            if (discoveries.size > 1) {
                appendLine()
                appendLine(strings.getString(R.string.notif_toi_more, discoveries.size - 1))
            }
            appendLine()
            append(strings.getString(R.string.notif_toi_source))
        }

        val intent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(ScoutNotificationRoute.TIC_EXTRA, primary.ticId)
            putExtra(ScoutNotificationRoute.SCREEN_EXTRA, ScoutNotificationRoute.XILON)
        }

        val pendingIntent = PendingIntent.getActivity(
            appContext,
            NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(shortContent)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        try {
            val notificationManager = NotificationManagerCompat.from(appContext)
            notificationManager.notify(NOTIFICATION_ID, builder.build())
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification permission not granted for background transit alert.")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send transit alert notification: ${e.message}")
        }
    }

    private fun ensureNotificationChannelExists(strings: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            strings.getString(R.string.notif_toi_channel),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = strings.getString(R.string.notif_toi_channel_description)
            enableLights(true)
            enableVibration(true)
        }
        val notificationManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.createNotificationChannel(channel)
    }

    companion object {
        private val scanMutex = Mutex()
        const val TAG = "TessSurveyScannerWorker"
        const val PREFS_NAME = "synthesis_tess_survey_scout"
        const val CHANNEL_ID = "channel_tess_transit_alerts"
        const val NOTIFICATION_ID = 8841

        const val KEY_IS_PERIODIC_ENABLED = "key_is_periodic_enabled"
        const val KEY_LAST_RUN_TIMESTAMP = "key_last_run_timestamp"
        const val KEY_LAST_RUN_STATUS = "key_last_run_status"
        const val KEY_TOTAL_STARS_EVALUATED = "key_total_stars_evaluated"
        const val KEY_DISCOVERIES_COUNT = "key_discoveries_count"
        const val KEY_LAST_DISCOVERED_TIC = "key_last_discovered_tic"
        const val KEY_SEEN_DISCOVERY_KEYS = "key_seen_discovery_keys"
        private const val KEY_TOI_LOWER = "key_toi_counted_lower_v1"
        private const val KEY_TOI_UPPER = "key_toi_counted_upper_v1"
        private const val KEY_TOI_CRITERIA = "key_toi_criteria_v1"
        private const val KEY_TOI_EXPECTED = "key_toi_expected_v1"
        private const val KEY_TOI_EXAMINED = "key_toi_examined_v1"

        const val KEY_CRITERIA_MAX_TMAG = "key_criteria_max_tmag"
        const val KEY_CRITERIA_MIN_SNR = "key_criteria_min_snr"
        const val KEY_CRITERIA_MIN_DEPTH_PPM = "key_criteria_min_depth_ppm"
        const val KEY_CRITERIA_DWARF_ONLY = "key_criteria_dwarf_only"
        const val KEY_CRITERIA_UNVETTED_ONLY = "key_criteria_unvetted_only"
        const val KEY_CRITERIA_BATCH_SIZE = "key_criteria_batch_size"
    }
}
