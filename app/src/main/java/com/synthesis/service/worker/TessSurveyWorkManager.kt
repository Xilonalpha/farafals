package com.synthesis.service.worker

import androidx.core.content.edit

import android.content.Context
import android.util.Log
import androidx.work.*
import com.synthesis.domain.model.exoplanet.TessSurveyCriteria
import com.synthesis.domain.model.exoplanet.TessSurveyScoutStatus
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TessSurveyWorkManager @Inject constructor() {

    fun initializePeriodicSurveyIfEnabled(
        context: Context,
        repeatHours: Long = 6
    ) {
        val prefs = context.getSharedPreferences(TessSurveyScannerWorker.PREFS_NAME, Context.MODE_PRIVATE)
        val hasAutoInitDone = prefs.getBoolean(KEY_AUTO_INIT_DONE, false)
        if (!hasAutoInitDone) {
            prefs.edit {
                putBoolean(KEY_AUTO_INIT_DONE, true)
            }
            val shouldDefaultEnable = prefs.getBoolean(TessSurveyScannerWorker.KEY_IS_PERIODIC_ENABLED, false)
            if (shouldDefaultEnable) {
                schedulePeriodicSurvey(
                    context = context,
                    repeatHours = repeatHours,
                    criteria = loadCriteria(context),
                    existingPolicy = ExistingPeriodicWorkPolicy.KEEP
                )
            }
            return
        }

        val isEnabled = prefs.getBoolean(TessSurveyScannerWorker.KEY_IS_PERIODIC_ENABLED, false)
        if (isEnabled) {
            schedulePeriodicSurvey(
                context = context,
                repeatHours = repeatHours,
                criteria = loadCriteria(context),
                existingPolicy = ExistingPeriodicWorkPolicy.KEEP
            )
        }
    }

    fun schedulePeriodicSurvey(
        context: Context,
        repeatHours: Long = 6,
        criteria: TessSurveyCriteria = TessSurveyCriteria(),
        existingPolicy: ExistingPeriodicWorkPolicy = ExistingPeriodicWorkPolicy.UPDATE
    ) {
        if (existingPolicy != ExistingPeriodicWorkPolicy.KEEP) saveCriteria(context, criteria)
        val prefs = context.getSharedPreferences(TessSurveyScannerWorker.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit {
            putBoolean(KEY_AUTO_INIT_DONE, true)
            putBoolean(TessSurveyScannerWorker.KEY_IS_PERIODIC_ENABLED, true)
            putString(TessSurveyScannerWorker.KEY_LAST_RUN_STATUS, "STANDBY (Programat)")
        }

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val intervalHours = repeatHours.coerceAtLeast(1L)
        val periodicRequest = PeriodicWorkRequestBuilder<TessSurveyScannerWorker>(
            repeatInterval = intervalHours,
            repeatIntervalTimeUnit = TimeUnit.HOURS,
            flexTimeInterval = 15,
            flexTimeIntervalUnit = TimeUnit.MINUTES
        )
            .setInputData(surveyWorkCriteriaData(criteria))
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS
            )
            .addTag(TAG_TESS_SCOUT)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_WORK_NAME,
            existingPolicy,
            periodicRequest
        )
        Log.i(TAG, "Scheduled/updated periodic $intervalHours-hour TESS survey scout task (policy=$existingPolicy).")
    }

    fun triggerImmediateSurvey(
        context: Context,
        criteria: TessSurveyCriteria = TessSurveyCriteria()
    ) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val oneTimeRequest = OneTimeWorkRequestBuilder<TessSurveyScannerWorker>()
            .setInputData(surveyWorkCriteriaData(criteria))
            .setConstraints(constraints)
            .addTag(TAG_TESS_SCOUT)
            .addTag(TAG_IMMEDIATE)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            oneTimeRequest
        )
        Log.i(TAG, "Enqueued immediate TESS survey scan task.")
    }

    fun cancelPeriodicSurvey(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_PERIODIC_WORK_NAME)
        val prefs = context.getSharedPreferences(TessSurveyScannerWorker.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit {
            putBoolean(TessSurveyScannerWorker.KEY_IS_PERIODIC_ENABLED, false)
            putString(TessSurveyScannerWorker.KEY_LAST_RUN_STATUS, "STANDBY (Dezactivat)")
        }
        Log.i(TAG, "Cancelled periodic TESS survey scout task.")
    }

    fun cancelImmediateSurvey(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_IMMEDIATE_WORK_NAME)
        val prefs = context.getSharedPreferences(TessSurveyScannerWorker.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit {
            putString(KEY_IMMEDIATE_RUN_STATUS, "ANULAT")
        }
        Log.i(TAG, "Cancelled immediate TESS survey scan task.")
    }

    suspend fun getScoutStatus(context: Context): TessSurveyScoutStatus {
        val prefs = context.getSharedPreferences(TessSurveyScannerWorker.PREFS_NAME, Context.MODE_PRIVATE)
        val storedLastStatus = prefs.getString(TessSurveyScannerWorker.KEY_LAST_RUN_STATUS, "STANDBY (Oprit)") ?: "STANDBY (Oprit)"
        val storedImmediateStatus = prefs.getString(KEY_IMMEDIATE_RUN_STATUS, "IDLE") ?: "IDLE"

        val wm = WorkManager.getInstance(context)
        val (periodicInfos,immediateInfos) = coroutineScope {
            fun lookup(name: String) = async {
                try { withTimeoutOrNull(500L) { wm.getWorkInfosForUniqueWorkFlow(name).first() } }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { null }
            }
            val periodic=lookup(UNIQUE_PERIODIC_WORK_NAME)
            val immediate=lookup(UNIQUE_IMMEDIATE_WORK_NAME)
            periodic.await() to immediate.await()
        }

        val workManagerEnabled: Boolean? = periodicInfos?.any {
            it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.BLOCKED
        }
        val isEnabled = workManagerEnabled ?: false

        val resolvedLastStatus = when (periodicInfos?.firstOrNull { !it.state.isFinished }?.state) {
            WorkInfo.State.RUNNING -> "SCANARE PERIODICĂ ÎN CURS..."
            WorkInfo.State.BLOCKED -> "BLOCAT (Dependențe nefinalizate)"
            WorkInfo.State.ENQUEUED -> "ÎN AȘTEPTARE (Programat)"
            else -> if (periodicInfos == null) "STARE NECONFIRMATĂ" else if (!isEnabled) "STANDBY (Oprit)" else storedLastStatus
        }

        val resolvedImmediateStatus = when ((immediateInfos?.firstOrNull { !it.state.isFinished } ?: immediateInfos?.singleOrNull())?.state) {
            WorkInfo.State.RUNNING -> "SCANARE IMEDIATĂ ÎN CURS (Activ)..."
            WorkInfo.State.BLOCKED -> "BLOCAT (Dependențe nefinalizate)"
            WorkInfo.State.ENQUEUED -> "ÎN AȘTEPTARE (Programat imediat)"
            WorkInfo.State.CANCELLED -> "ANULAT"
            WorkInfo.State.FAILED -> if (storedImmediateStatus.contains("ERROR", ignoreCase = true) || storedImmediateStatus.contains("FAILED", ignoreCase = true) || storedImmediateStatus.startsWith("TOI_INCOMPLETE_FAILURE")) {
                storedImmediateStatus
            } else {
                "FAILED (WorkManager)"
            }
            WorkInfo.State.SUCCEEDED -> {
                if (storedImmediateStatus.startsWith("SCANARE IMEDIATĂ") ||
                    storedImmediateStatus.startsWith("ÎN AȘTEPTARE") ||
                    storedImmediateStatus.startsWith("BLOCAT")
                ) {
                    storedLastStatus
                } else {
                    storedImmediateStatus
                }
            }
            null -> if (immediateInfos == null) "STARE NECONFIRMATĂ" else if (storedImmediateStatus.startsWith("SCANARE IMEDIATĂ")) "STARE NECONFIRMATĂ" else storedImmediateStatus
        }

        return TessSurveyScoutStatus(
            isPeriodicEnabled = workManagerEnabled,
            lastRunTimestampMs = prefs.getLong(TessSurveyScannerWorker.KEY_LAST_RUN_TIMESTAMP, 0L),
            lastRunStatus = resolvedLastStatus,
            totalStarsEvaluated = prefs.getInt(TessSurveyScannerWorker.KEY_TOTAL_STARS_EVALUATED, 0),
            discoveriesCount = prefs.getInt(TessSurveyScannerWorker.KEY_DISCOVERIES_COUNT, 0),
            lastDiscoveredTic = prefs.getString(TessSurveyScannerWorker.KEY_LAST_DISCOVERED_TIC, null),
            immediateRunStatus = resolvedImmediateStatus
        )
    }

    fun saveCriteria(context: Context, criteria: TessSurveyCriteria) {
        val prefs = context.getSharedPreferences(TessSurveyScannerWorker.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit {
            putFloat(TessSurveyScannerWorker.KEY_CRITERIA_MAX_TMAG, criteria.maxTmag.toFloat())
            putFloat(TessSurveyScannerWorker.KEY_CRITERIA_MIN_SNR, criteria.minSnr.toFloat())
            putFloat(TessSurveyScannerWorker.KEY_CRITERIA_MIN_DEPTH_PPM, criteria.minDepthPpm.toFloat())
            putBoolean(TessSurveyScannerWorker.KEY_CRITERIA_DWARF_ONLY, criteria.dwarfStarsOnly)
            putBoolean(TessSurveyScannerWorker.KEY_CRITERIA_UNVETTED_ONLY, criteria.unvettedNonToiPreferred)
            putInt(TessSurveyScannerWorker.KEY_CRITERIA_BATCH_SIZE, criteria.scanBatchSize)
        }
    }

    fun loadCriteria(context: Context): TessSurveyCriteria {
        val prefs = context.getSharedPreferences(TessSurveyScannerWorker.PREFS_NAME, Context.MODE_PRIVATE)
        return TessSurveyCriteria(
            maxTmag = prefs.getFloat(TessSurveyScannerWorker.KEY_CRITERIA_MAX_TMAG, 12.0f).toDouble(),
            minSnr = prefs.getFloat(TessSurveyScannerWorker.KEY_CRITERIA_MIN_SNR, 7.1f).toDouble(),
            minDepthPpm = prefs.getFloat(TessSurveyScannerWorker.KEY_CRITERIA_MIN_DEPTH_PPM, 400.0f).toDouble(),
            dwarfStarsOnly = prefs.getBoolean(TessSurveyScannerWorker.KEY_CRITERIA_DWARF_ONLY, true),
            unvettedNonToiPreferred = prefs.getBoolean(TessSurveyScannerWorker.KEY_CRITERIA_UNVETTED_ONLY, true),
            scanBatchSize = prefs.getInt(TessSurveyScannerWorker.KEY_CRITERIA_BATCH_SIZE, 6)
        )
    }

    companion object {
        const val TAG_IMMEDIATE = "TessSurveyScannerWorker_immediate"
        const val TAG = "TessSurveyWorkManager"
        const val UNIQUE_PERIODIC_WORK_NAME = "synthesis_tess_periodic_survey"
        const val UNIQUE_IMMEDIATE_WORK_NAME = "synthesis_tess_immediate_survey"
        const val TAG_TESS_SCOUT = "tess_survey_scout"
        const val KEY_IMMEDIATE_RUN_STATUS = "key_immediate_run_status"
        const val KEY_AUTO_INIT_DONE = "key_auto_init_done_v1"
    }
}


internal fun surveyWorkCriteriaData(c: TessSurveyCriteria): Data = workDataOf(
    "scout_snapshot_version" to 1, "tmag" to c.maxTmag, "snr" to c.minSnr,
    "depth" to c.minDepthPpm, "dwarf" to c.dwarfStarsOnly,
    "unvetted" to c.unvettedNonToiPreferred, "batch" to c.scanBatchSize,
)

internal fun surveyWorkCriteria(data: Data, legacy: () -> TessSurveyCriteria): TessSurveyCriteria =
    if (data.getInt("scout_snapshot_version",0)==1) TessSurveyCriteria(
        maxTmag=data.getDouble("tmag",Double.NaN), minSnr=data.getDouble("snr",Double.NaN),
        minDepthPpm=data.getDouble("depth",Double.NaN), dwarfStarsOnly=data.getBoolean("dwarf",true),
        unvettedNonToiPreferred=data.getBoolean("unvetted",true), scanBatchSize=data.getInt("batch",0),
    ) else legacy()
