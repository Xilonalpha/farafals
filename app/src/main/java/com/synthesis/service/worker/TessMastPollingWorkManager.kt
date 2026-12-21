package com.synthesis.service.worker

import androidx.core.content.edit

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

data class TessMastPollingStatus(
    val isPeriodicEnabled: Boolean? = null,
    val lastRunTimestampMs: Long = 0L,
    val lastRunStatus: String = "STANDBY (Neprogramat)",
    val immediateRunStatus: String = "IDLE",
    val totalCandidatesPolled: Int = 0,
    val lastScoutedSector: Int = -1,
    val latestPolledTic: String = ""
)

@Singleton
class TessMastPollingWorkManager @Inject constructor() {

    fun schedulePeriodicPolling(context: Context, repeatHours: Long = 4L) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val intervalHours = repeatHours.coerceAtLeast(1L)
        val periodicRequest = PeriodicWorkRequestBuilder<TessMastPollingWorker>(
            intervalHours, TimeUnit.HOURS,
            30L, TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.MINUTES)
            .addTag(TAG_MAST_POLLING)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            periodicRequest
        )
        val prefs = context.getSharedPreferences(TessMastPollingWorker.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit {
            putBoolean(KEY_PERIODIC_ENABLED, true)
            putString(TessMastPollingWorker.KEY_LAST_MAST_POLL_STATUS, "STANDBY (Programat la ${intervalHours}h)")
        }
        Log.i(TAG, "Scheduled/updated periodic $intervalHours-hour MAST polling WorkManager task.")
    }

    fun triggerImmediatePoll(context: Context) {
        val prefs = context.getSharedPreferences(TessMastPollingWorker.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit {
            putString(KEY_IMMEDIATE_STATUS, "ÎN AȘTEPTARE (Programat imediat)")
        }

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val oneTimeRequest = OneTimeWorkRequestBuilder<TessMastPollingWorker>()
            .setConstraints(constraints)
            .addTag(TAG_MAST_POLLING)
            .addTag(TAG_IMMEDIATE)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            oneTimeRequest
        )
        Log.i(TAG, "Enqueued immediate MAST polling WorkManager task.")
    }

    fun cancelPeriodicPolling(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_PERIODIC_WORK_NAME)
        val prefs = context.getSharedPreferences(TessMastPollingWorker.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit {
            putBoolean(KEY_PERIODIC_ENABLED, false)
            putString(TessMastPollingWorker.KEY_LAST_MAST_POLL_STATUS, "STANDBY (Oprit)")
        }
        Log.i(TAG, "Cancelled periodic MAST polling task.")
    }

    fun cancelImmediatePolling(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_IMMEDIATE_WORK_NAME)
        val prefs = context.getSharedPreferences(TessMastPollingWorker.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit {
            putString(KEY_IMMEDIATE_STATUS, "CANCELLED")
        }
        Log.i(TAG, "Cancelled immediate MAST polling task.")
    }

    suspend fun getPollingStatus(context: Context): TessMastPollingStatus {
        val prefs = context.getSharedPreferences(TessMastPollingWorker.PREFS_NAME, Context.MODE_PRIVATE)
        val ts = prefs.getLong(TessMastPollingWorker.KEY_LAST_MAST_POLL_TIMESTAMP, 0L)
        val storedStatus = prefs.getString(TessMastPollingWorker.KEY_LAST_MAST_POLL_STATUS, "STANDBY (Neprogramat)") ?: "STANDBY"
        val storedImmediate = prefs.getString(KEY_IMMEDIATE_STATUS, "IDLE") ?: "IDLE"
        val total = prefs.getInt(TessMastPollingWorker.KEY_TOTAL_MAST_CANDIDATES, 0)
        val sector = prefs.getInt(TessMastPollingWorker.KEY_LAST_SCOUTED_SECTOR, -1)
        val latestTic = prefs.getString(TessMastPollingWorker.KEY_LATEST_POLLED_TIC, "") ?: ""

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
        val periodicActive = workManagerEnabled ?: false

        val resolvedPeriodicStatus = when (periodicInfos?.firstOrNull { !it.state.isFinished }?.state) {
            WorkInfo.State.RUNNING -> "POLLING PERIODIC ÎN CURS..."
            WorkInfo.State.BLOCKED -> "BLOCAT (Dependențe nefinalizate)"
            WorkInfo.State.ENQUEUED -> "ÎN AȘTEPTARE (Programat)"
            else -> if (periodicInfos == null) "STARE NECONFIRMATĂ" else if (!periodicActive) "STANDBY (Oprit)" else storedStatus
        }

        val resolvedImmediateStatus = when ((immediateInfos?.firstOrNull { !it.state.isFinished } ?: immediateInfos?.singleOrNull())?.state) {
            WorkInfo.State.RUNNING -> "POLLING MAST ÎN CURS (WorkManager)..."
            WorkInfo.State.BLOCKED -> "BLOCAT (Dependențe nefinalizate)"
            WorkInfo.State.ENQUEUED -> "ÎN AȘTEPTARE (Programat imediat)"
            WorkInfo.State.CANCELLED -> "CANCELLED"
            WorkInfo.State.FAILED -> if (storedImmediate.contains("ERROR", ignoreCase = true) || storedImmediate.contains("FAILED", ignoreCase = true)) {
                storedImmediate
            } else {
                "FAILED (WorkManager)"
            }
            WorkInfo.State.SUCCEEDED -> {
                if (storedImmediate.startsWith("POLLING MAST ÎN CURS") ||
                    storedImmediate.startsWith("ÎN AȘTEPTARE") ||
                    storedImmediate.startsWith("BLOCAT")
                ) {
                    storedStatus
                } else {
                    storedImmediate
                }
            }
            null -> if (immediateInfos == null) "STARE NECONFIRMATĂ" else if (storedImmediate.startsWith("POLLING MAST ÎN CURS")) "STARE NECONFIRMATĂ" else storedImmediate
        }

        return TessMastPollingStatus(
            isPeriodicEnabled = workManagerEnabled,
            lastRunTimestampMs = ts,
            lastRunStatus = resolvedPeriodicStatus,
            immediateRunStatus = resolvedImmediateStatus,
            totalCandidatesPolled = total,
            lastScoutedSector = sector,
            latestPolledTic = latestTic
        )
    }

    companion object {
        const val TAG_IMMEDIATE = "TessMastPollingWorker_immediate"
        private const val TAG = "TessMastPollingWorkMgr"
        const val UNIQUE_PERIODIC_WORK_NAME = "periodic_tess_mast_polling_work"
        const val UNIQUE_IMMEDIATE_WORK_NAME = "immediate_tess_mast_polling_work"
        const val TAG_MAST_POLLING = "tess_mast_polling_tag"
        const val KEY_PERIODIC_ENABLED = "key_mast_periodic_enabled"
        const val KEY_IMMEDIATE_STATUS = "key_mast_immediate_status"
    }
}
