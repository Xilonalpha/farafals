package com.synthesis.service.worker

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.synthesis.MainActivity
import com.synthesis.R
import com.synthesis.service.worker.AutonomousPlanetHunterSettings as Settings
import com.synthesis.ui.i18n.localizedAppContext
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Explicit foreground start from the visible Hunter screen; the durable watchdog never starts this service. */
@AndroidEntryPoint
class HunterForegroundService : Service() {
    @Inject internal lateinit var runner: HunterSurveyRunner

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var running: Job? = null
    private var token: String? = null
    private var foregroundLease: Any? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val prefs = Settings.prefs(this)
        val requested = Settings.activeSession(prefs)
        if (intent?.action == ACTION_STOP) {
            if (requested != null && requested.token == intent.getStringExtra(Settings.TOKEN)) Settings.stopOnce(this, expected = requested)
            if (requested == null) stopSelfResult(startId)
            return START_NOT_STICKY
        }
        if (requested == null || !PlanetHunterRunResume.accepts(requested.scope(),
                intent?.getStringExtra(Settings.TOKEN), intent?.getStringExtra(Settings.ONCE_PAIR),
                intent?.getStringExtra(Settings.ONCE_CAMPAIGN), legacy = false)) {
            if (running?.isActive != true) stopSelfResult(startId)
            return START_NOT_STICKY
        }
        if (token == requested.token && running?.isActive == true) return START_NOT_STICKY
        running?.cancel()
        foregroundLease?.let(Settings::releaseForeground)
        val lease = Settings.claimForeground(prefs, requested)
        if (lease == null) {
            stopSelfResult(startId)
            return START_NOT_STICKY
        }
        foregroundLease = lease
        token = requested.token
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(requested.token),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } catch (_: IllegalStateException) {
            defer(requested, HunterErrorCode.FOREGROUND_START_DENIED)
            stopSelfResult(startId)
            return START_NOT_STICKY
        } catch (_: SecurityException) {
            defer(requested, HunterErrorCode.FOREGROUND_START_DENIED)
            stopSelfResult(startId)
            return START_NOT_STICKY
        }
        running = scope.launch {
            try {
                when (runner.run(requested, HunterRunSource.MANUAL_FOREGROUND, sliceMillis = null, wait = true)) {
                    HunterSurveyRunner.Outcome.RETRYABLE ->
                        Settings.enqueueRecovery(this@HunterForegroundService, requested, delaySeconds = 30, replace = true)
                    else -> Unit
                }
            } finally {
                Settings.releaseForeground(lease)
                if (foregroundLease === lease) {
                    foregroundLease = null
                    token = null
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun defer(session: Settings.Session, reason: HunterErrorCode) {
        val prefs = Settings.prefs(this)
        Settings.update(prefs, session, Settings.snapshot(prefs).copy(phase = HunterRunPhase.PAUSED,
            errorCode = reason, source = HunterRunSource.MANUAL_WORK))
        Settings.enqueueRecovery(this, session, delaySeconds = 0, replace = true)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        val prefs = Settings.prefs(this)
        Settings.activeSession(prefs)?.takeIf { it.token == token }?.let {
            defer(it, HunterErrorCode.FOREGROUND_TIMEOUT)
        }
        foregroundLease?.let(Settings::releaseForeground)
        foregroundLease = null
        token = null
        running?.cancel()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        foregroundLease?.let(Settings::releaseForeground)
        foregroundLease = null
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(expectedToken: String): Notification {
        val localized = localizedAppContext(this)
        val manager = checkNotNull(getSystemService(NotificationManager::class.java))
        manager.createNotificationChannel(NotificationChannel(CHANNEL,
            localized.getString(R.string.hunter_foreground_channel), NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 98219, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        // The token is part of PendingIntent identity: a stale notification cannot stop a later run.
        val stopIntent = Intent(this, HunterForegroundService::class.java).setAction(ACTION_STOP)
            .setData(android.net.Uri.parse("sintesys://hunter/stop/$expectedToken")).putExtra(Settings.TOKEN, expectedToken)
        val stop = PendingIntent.getService(this, 98220, stopIntent, PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(localized.getString(R.string.hunter_foreground_title))
            .setContentText(localized.getString(R.string.hunter_foreground_body))
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .addAction(0, localized.getString(R.string.hunter_foreground_stop), stop).build()
    }

    private companion object {
        const val ACTION_STOP = "com.synthesis.hunter.STOP"
        const val CHANNEL = "synthesis_hunter_processing_v1"
        const val NOTIFICATION_ID = 98219
    }
}
