package com.synthesis.service.worker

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
import com.synthesis.data.repository.exoplanet.TessArchiveSurveyRepository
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
import java.util.Locale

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

            val scanResult = tessArchiveSurveyRepository.executeArchiveSurveyScan(criteria)
            coroutineContext.ensureActive()
            val nowMs = System.currentTimeMillis()

            if (scanResult.status == com.synthesis.data.repository.exoplanet.SurveyScanStatus.INVALID_CRITERIA) {
                prefs.edit().putLong(KEY_LAST_RUN_TIMESTAMP, nowMs)
                    .putString(KEY_LAST_RUN_STATUS, "INVALID_CRITERIA")
                    .apply { if (immediate) putString(TessSurveyWorkManager.KEY_IMMEDIATE_RUN_STATUS, "INVALID_CRITERIA") }.apply()
                return@withContext Result.failure()
            }

            if (scanResult.status == com.synthesis.data.repository.exoplanet.SurveyScanStatus.NETWORK_ERROR) {
                Log.w(TAG, "TESS archive survey network error: ${scanResult.errorMessage}")
                val errStatus = "NETWORK_ERROR: ${scanResult.errorMessage ?: "Archive unreachable"}"
                prefs.edit()
                    .putLong(KEY_LAST_RUN_TIMESTAMP, nowMs)
                    .putString(KEY_LAST_RUN_STATUS, errStatus)
                    .apply { if (immediate) putString(TessSurveyWorkManager.KEY_IMMEDIATE_RUN_STATUS, errStatus) }
                    .apply()
                return@withContext if (runAttemptCount < 3) Result.retry() else Result.failure()
            }

            val discoveries = scanResult.discoveries
            val seenKeys = prefs.getStringSet(KEY_SEEN_DISCOVERY_KEYS, emptySet())?.toMutableSet() ?: mutableSetOf()
            val newDiscoveries = discoveries.filter { d ->
                val key = "${d.ticId}|${d.starName}"
                seenKeys.add(key)
            }

            if (newDiscoveries.isNotEmpty()) {
                Log.i(TAG, "Scout selected ${newDiscoveries.size} new NASA TOI catalog entries! Posting system notification...")
                postTransitAlertNotification(newDiscoveries)
            } else {
                Log.d(TAG, "Scout completed. No newly unseen NASA TOI entries above criteria thresholds in this batch.")
            }

            // Save telemetry using actual evaluated count and deduplicated new discovery count
            val currentTotal = prefs.getInt(KEY_TOTAL_STARS_EVALUATED, 0) + scanResult.evaluatedCount
            val currentDiscTotal = prefs.getInt(KEY_DISCOVERIES_COUNT, 0) + newDiscoveries.size

            prefs.edit()
                .putLong(KEY_LAST_RUN_TIMESTAMP, nowMs)
                .putString(KEY_LAST_RUN_STATUS, "SUCCESS")
                .apply { if (immediate) putString(TessSurveyWorkManager.KEY_IMMEDIATE_RUN_STATUS, "SUCCESS") }
                .putInt(KEY_TOTAL_STARS_EVALUATED, currentTotal)
                .putInt(KEY_DISCOVERIES_COUNT, currentDiscTotal)
                .putStringSet(KEY_SEEN_DISCOVERY_KEYS, seenKeys)
                .apply {
                    if (newDiscoveries.isNotEmpty()) {
                        putString(KEY_LAST_DISCOVERED_TIC, newDiscoveries.first().ticId)
                    }
                }
                .apply()

            Result.success()
        } catch (e: CancellationException) {
            Log.d(TAG, "TESS survey scanner background task cancelled by WorkManager.")
            prefs.edit()
                .putString(KEY_LAST_RUN_STATUS, "STANDBY (Anulat/Oprit)")
                .apply { if (immediate) putString(TessSurveyWorkManager.KEY_IMMEDIATE_RUN_STATUS, "ANULAT") }
                .apply()
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "TESS survey scanner background task failed: ${e.message}", e)
            val failStatus = "FAILED: ${e.localizedMessage}"
            prefs.edit()
                .putLong(KEY_LAST_RUN_TIMESTAMP, System.currentTimeMillis())
                .putString(KEY_LAST_RUN_STATUS, failStatus)
                .apply { if (immediate) putString(TessSurveyWorkManager.KEY_IMMEDIATE_RUN_STATUS, failStatus) }
                .apply()

            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    private fun postTransitAlertNotification(discoveries: List<TessSurveyDiscovery>) {
        ensureNotificationChannelExists()

        val primary = discoveries.first()
        val title = "🔭 Selectare Catalog NASA TOI: TIC ${primary.ticId}"
        val shortContent = "Candidat selectat din catalogul NASA TOI (${primary.depthPpm.toInt()} ppm, SNR modelat estimat ${String.format(Locale.US, "%.1f", primary.snr)}σ — nu detecție fotometrică nouă)."

        val bigText = buildString {
            append("★ ${primary.starName}\n")
            append("• Adâncime catalog: ${primary.depthPpm.toInt()} ppm (Δm: ${String.format(Locale.US, "%.4f", primary.depthMagnitudeDelta)} mag)\n")
            append("• Perioadă orbitală (catalog): ${String.format(Locale.US, "%.3f", primary.orbitalPeriodDays)} zile\n")
            append("• Durată tranzit (catalog): ${String.format(Locale.US, "%.1f", primary.transitDurationHours)} ore\n")
            append("• SNR modelat estimat: ${String.format(Locale.US, "%.1f", primary.snr)}σ (model fotometric TESS, nu măsurătoare directă pe curba de lumină)\n")
            append("• Diagnostic: ${primary.verdictLabel}\n")
            if (discoveries.size > 1) {
                append("\n+ încă ${discoveries.size - 1} intrări selectate din catalogul NASA TOI în acest lot.")
            }
            append("\nSursă: catalog NASA TOI. Deschide Deep Hunt pentru evaluare FITS/vetting.")
        }

        val intent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("target_tic_id", primary.ticId)
            putExtra("open_screen", "xilon")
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

    private fun ensureNotificationChannelExists() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "TESS Exoplanet Discovery Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerte automate pentru tranzite exoplanetare identificate de sondajul de fundal"
                enableLights(true)
                enableVibration(true)
            }
            val notificationManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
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

        const val KEY_CRITERIA_MAX_TMAG = "key_criteria_max_tmag"
        const val KEY_CRITERIA_MIN_SNR = "key_criteria_min_snr"
        const val KEY_CRITERIA_MIN_DEPTH_PPM = "key_criteria_min_depth_ppm"
        const val KEY_CRITERIA_DWARF_ONLY = "key_criteria_dwarf_only"
        const val KEY_CRITERIA_UNVETTED_ONLY = "key_criteria_unvetted_only"
        const val KEY_CRITERIA_BATCH_SIZE = "key_criteria_batch_size"
    }
}
