package com.synthesis.service.worker

import android.content.Context
import android.os.Build
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.synthesis.service.worker.AutonomousPlanetHunterSettings as Settings
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException

@HiltWorker
internal class AutonomousPlanetHunterWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted workerParameters: WorkerParameters,
    private val runner: HunterSurveyRunner,
) : CoroutineWorker(context, workerParameters) {

    override suspend fun doWork(): Result {
        val prefs = Settings.prefs(context)
        val manual = Settings.NOW_TAG in tags
        val session = if (manual) {
            Settings.recoverySession(prefs, id.toString(), inputData.getString(Settings.TOKEN),
                inputData.getString(Settings.ONCE_PAIR), inputData.getString(Settings.ONCE_CAMPAIGN))
                ?: return Result.success()
        } else null
        if (!Settings.current(prefs, session)) return Result.success()
        val source = if (manual) HunterRunSource.MANUAL_WORK else HunterRunSource.PERIODIC_WORK
        return try {
            when (runner.run(session, source, sliceMillis = 4L * 60 * 1000, progress = { update ->
                setProgress(workDataOf("phase" to update.phase.name, "tic" to update.tic,
                    "product" to update.product?.name, "bytesDownloaded" to update.bytesDownloaded,
                    "bytesTotal" to update.bytesTotal))
            })) {
                HunterSurveyRunner.Outcome.BUSY -> if (manual) Result.retry() else Result.success()
                HunterSurveyRunner.Outcome.YIELDED -> {
                    if (session != null) {
                        Settings.enqueueRecovery(context, session, delaySeconds = 10, replace = false)
                        Result.success()
                    } else Result.retry()
                }
                HunterSurveyRunner.Outcome.RETRYABLE -> Result.retry()
                HunterSurveyRunner.Outcome.FAILED -> Result.failure()
                HunterSurveyRunner.Outcome.COMPLETE, HunterSurveyRunner.Outcome.ABORTED -> Result.success()
            }
        } catch (e: CancellationException) {
            if ((session == null || Settings.recoverySession(prefs, id.toString(), inputData.getString(Settings.TOKEN),
                    inputData.getString(Settings.ONCE_PAIR), inputData.getString(Settings.ONCE_CAMPAIGN)) == session) &&
                Settings.snapshot(prefs).source == source) Settings.update(prefs, session,
                Settings.snapshot(prefs).copy(phase = HunterRunPhase.PAUSED,
                    errorCode = HunterErrorCode.WORK_INTERRUPTED,
                    stopReason = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) stopReason else null))
            throw e
        }
    }

    companion object {
        const val EB_CSV = HunterSurveyRunner.EB_CSV
    }
}
