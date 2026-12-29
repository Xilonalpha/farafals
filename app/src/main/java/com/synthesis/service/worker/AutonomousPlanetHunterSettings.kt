package com.synthesis.service.worker

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.synthesis.engine.xilon.HunterSectorPair
import com.synthesis.service.worker.HunterStatus.Kind
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.ExperimentalCoroutinesApi

internal object AutonomousPlanetHunterSettings {
    private const val PREFS = "autonomous_planet_hunter_v1"
    private const val PAIR = "pair"
    private const val CAMPAIGN = "discovery_campaign"
    private const val ACTIVE_CAMPAIGN = "active_discovery_campaign"
    private const val PERIODIC = "autonomous_planet_hunter_periodic_v1"
    private const val IMMEDIATE = "autonomous_planet_hunter_once_v1"
    private const val MIGRATED = "execution_constraints_v2_migrated"
    private const val ACTIVE_TOKEN = "manual_active_token"
    private const val ACTIVE_PAIR = "manual_active_pair"
    private const val MANUAL_WORK_ID = "manual_recovery_work_id"
    private const val PROGRESS = "execution_"
    const val ONCE_PAIR = "requested_sector_pair"
    const val ONCE_CAMPAIGN = "requested_discovery_campaign"
    const val TOKEN = "hunter_execution_token"
    const val NOW_TAG = "autonomous_planet_hunter_clicked_once_v1"
    const val ENABLED = "enabled"
    const val ALERTS = "opt_in_android_alerts"
    const val STATUS = "status"
    const val INDEX = "index_receipt"
    const val LATEST = "latest_local_review"
    const val REVIEWS = "reviews"
    const val PROCESSED = "processed"
    const val LAST_VERIFIED_FITS = "last_verified_fits"
    const val LAST_FAILURE = "last_execution_failure"
    private val gate = Any()
    private var foregroundClaim: Pair<String, Any>? = null // Never persisted as live across restart.

    data class Session(val token: String, val pair: HunterSectorPair,
                       val campaign: HunterDiscoveryCampaign = HunterDiscoveryCampaign.INDEX_ROSTER) {
        fun scope() = PlanetHunterRunResume.Scope(token, pair.name, campaign.name)
    }

    fun prefs(c: Context): SharedPreferences = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun selected(p: SharedPreferences): HunterSectorPair = parsePair(p.getString(PAIR, null))
        ?: HunterSectorPair.SOUTH_97_98
    fun parsePair(value: String?): HunterSectorPair? = HunterSectorPair.entries.firstOrNull { it.name == value }
    fun select(c: Context, pair: HunterSectorPair): Boolean = synchronized(gate) {
        val p=prefs(c)
        if (activeSession(p)!=null) return@synchronized false
        p.edit().putString(PAIR,pair.name).apply()
        true
    }
    fun selectedCampaign(p: SharedPreferences): HunterDiscoveryCampaign =
        HunterDiscoveryCampaign.fromStored(p.getString(CAMPAIGN, null))
    fun selectCampaign(c: Context, campaign: HunterDiscoveryCampaign) {
        require(!campaign.researchOnly)
        prefs(c).edit().putString(CAMPAIGN, campaign.name).apply()
    }
    // Dedicated, immutable per-plan preferences, never the normal settings or WorkManager scheduler.
    fun candidateHostResearchPrefs(c: Context, plan: String, pair: HunterSectorPair): SharedPreferences = synchronized(gate) {
        require(com.synthesis.BuildConfig.APPLICATION_ID == "com.synthesis.research.offline")
        require(plan.matches(Regex("[0-9a-f]{64}")))
        val p = c.getSharedPreferences("candidate_host_research_$plan", Context.MODE_PRIVATE)
        check(activeSession(p) == null)
        check(p.getString(PAIR, null) in listOf(null, pair.name))
        check(p.getString(CAMPAIGN, null) in listOf(null, HunterDiscoveryCampaign.UNCONFIRMED_HOST_RESIDUALS_RESEARCH.name))
        check(p.edit().putString(PAIR, pair.name)
            .putString(CAMPAIGN, HunterDiscoveryCampaign.UNCONFIRMED_HOST_RESIDUALS_RESEARCH.name)
            .putBoolean(ENABLED, true).putBoolean(ALERTS, false).commit())
        p
    }
    fun setAlerts(c: Context, enabled: Boolean) { prefs(c).edit().putBoolean(ALERTS, enabled).apply() }

    internal fun constraints() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED)
        .setRequiresStorageNotLow(true).build()

    fun migrate(c: Context) {
        val p = prefs(c)
        synchronized(gate) {
            val session = activeSession(p)
            if (!p.getBoolean(MIGRATED, false)) {
                val manager = WorkManager.getInstance(c)
                if (session == null) manager.cancelUniqueWork(IMMEDIATE)
                if (p.getBoolean(ENABLED, false)) updatePeriodic(manager)
                p.edit().putBoolean(MIGRATED, true).apply()
            }
            if (session != null) {
                val prior = snapshot(p)
                if (prior.phase != HunterRunPhase.PAUSED && prior.phase != HunterRunPhase.QUEUED)
                    update(p, session, prior.copy(phase = HunterRunPhase.PAUSED, errorCode = HunterErrorCode.WORK_INTERRUPTED,
                        source = HunterRunSource.MANUAL_WORK))
                repairRecovery(c, session, p.getString(MANUAL_WORK_ID, null))
            }
        }
    }

    /** The SharedPreferences reservation and WorkManager DB enqueue aren't one transaction. */
    private fun repairRecovery(c: Context, session: Session, expectedId: String?) {
        val p = prefs(c)
        fun repairIfStillUncovered() = synchronized(gate) {
            if (current(p, session) && foregroundClaim?.first != session.token &&
                p.getString(MANUAL_WORK_ID, null) == expectedId) {
                enqueueRecovery(c, session, delaySeconds = 0, replace = true)
            }
        }
        val id = expectedId?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        if (id == null) {
            repairIfStillUncovered()
            return
        }
        val lookup = WorkManager.getInstance(c).getWorkInfoById(id)
        lookup.addListener({
            // ListenableFuture is complete before invoking this listener. Never wait on the DB thread.
            val outcome = runCatching { lookup.get() }
            if (outcome.isSuccess) {
                val info = outcome.getOrNull()
                if (info == null || info.state.isFinished) repairIfStillUncovered()
            }
        }, ContextCompat.getMainExecutor(c))
    }

    fun claimForeground(p: SharedPreferences, session: Session): Any? = synchronized(gate) {
        if (!current(p, session)) return@synchronized null
        Any().also { foregroundClaim = session.token to it }
    }

    fun releaseForeground(lease: Any) = synchronized(gate) {
        if (foregroundClaim?.second === lease) foregroundClaim = null
    }

    private fun updatePeriodic(manager: WorkManager) {
        val request = PeriodicWorkRequestBuilder<AutonomousPlanetHunterWorker>(12, TimeUnit.HOURS)
            .setConstraints(constraints()).build()
        manager.enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun repeat(c: Context, enabled: Boolean) {
        val p = prefs(c)
        synchronized(gate) {
            val edit = p.edit().putBoolean(ENABLED, enabled)
            if (activeSession(p) == null) edit.putString(STATUS,
                HunterStatus.of(if (enabled) Kind.SCHEDULED else Kind.PERIODIC_OFF).encode())
            edit.apply()
            val manager = WorkManager.getInstance(c)
            if (enabled) updatePeriodic(manager) else manager.cancelUniqueWork(PERIODIC)
        }
    }

    fun activeSession(p: SharedPreferences): Session? = synchronized(gate) {
        val token = p.getString(ACTIVE_TOKEN, null) ?: return@synchronized null
        parsePair(p.getString(ACTIVE_PAIR, null))?.let { Session(token, it, HunterDiscoveryCampaign.fromStored(p.getString(ACTIVE_CAMPAIGN, null))) }
    }

    fun current(p: SharedPreferences, session: Session?): Boolean = synchronized(gate) {
        val active = activeSession(p)
        if (session != null) active == session
        else active == null && p.getBoolean(ENABLED, false)
    }

    fun recoverySession(p: SharedPreferences, id: String, token: String?, pair: String?, campaign: String?): Session? =
        synchronized(gate) {
            if (p.getString(MANUAL_WORK_ID, null) != id) return@synchronized null
            activeSession(p)?.takeIf { PlanetHunterRunResume.accepts(it.scope(), token, pair, campaign, legacy = true) }
        }

    /** Candidate receipt, cursor and counters all commit under the same token check as STOP. */
    fun commitWhileCurrent(p: SharedPreferences, session: Session?, edit: (SharedPreferences.Editor) -> Unit): Boolean =
        synchronized(gate) {
            if (!current(p, session)) return@synchronized false
            val tx = p.edit()
            edit(tx)
            check(tx.commit())
            true
        }

    fun whileCurrent(p: SharedPreferences, session: Session?, action: () -> Unit) = synchronized(gate) {
        if (current(p, session)) action()
    }

    fun runOnce(c: Context) {
        val p = prefs(c)
        val session = synchronized(gate) {
            if (selectedCampaign(p).researchOnly) return
            val prior = activeSession(p)
            // A retry/explicit start for the same scope preserves the cursor rather than duplicating a run.
            if (prior != null) return@synchronized prior
            val next = Session(UUID.randomUUID().toString(), selected(p), selectedCampaign(p))
            val tx = p.edit().putString(ACTIVE_TOKEN, next.token).putString(ACTIVE_PAIR, next.pair.name)
                .putString(ACTIVE_CAMPAIGN, next.campaign.name)
                .putString(STATUS, HunterStatus.of(Kind.QUEUED).encode())
            encode(tx, HunterExecutionSnapshot(phase = HunterRunPhase.STARTING,
                source = HunterRunSource.MANUAL_FOREGROUND, updatedAtMillis = System.currentTimeMillis()))
            check(tx.commit())
            next
        }
        try {
            // Persist a delayed recovery without waiting for WorkManager's database/constraints.
            enqueueRecovery(c, session, delaySeconds = 90, replace = true)
            // Start immediately from the visible screen's tap, not from the delayed Worker.
            ContextCompat.startForegroundService(c, Intent(c, HunterForegroundService::class.java).putExtra(TOKEN, session.token)
                .putExtra(ONCE_PAIR, session.pair.name).putExtra(ONCE_CAMPAIGN, session.campaign.name))
        } catch (_: IllegalStateException) {
            enqueueAfterDeniedForeground(c, p, session)
        } catch (_: SecurityException) {
            enqueueAfterDeniedForeground(c, p, session)
        }
    }

    private fun enqueueAfterDeniedForeground(c: Context, p: SharedPreferences, session: Session) {
        update(p, session, HunterExecutionSnapshot(HunterRunPhase.QUEUED,
            errorCode = HunterErrorCode.FOREGROUND_START_DENIED, source = HunterRunSource.MANUAL_WORK))
        enqueueRecovery(c, session, delaySeconds = 0, replace = true)
    }

    fun enqueueRecovery(c: Context, session: Session, delaySeconds: Long, replace: Boolean) = synchronized(gate) {
        val p = prefs(c)
        if (!current(p, session)) return@synchronized
        val req = OneTimeWorkRequestBuilder<AutonomousPlanetHunterWorker>()
            .setInputData(workDataOf(TOKEN to session.token, ONCE_PAIR to session.pair.name, ONCE_CAMPAIGN to session.campaign.name))
            .setConstraints(constraints()).setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS).addTag(NOW_TAG).build()
        check(p.edit().putString(MANUAL_WORK_ID, req.id.toString()).commit())
        WorkManager.getInstance(c).enqueueUniqueWork(IMMEDIATE,
            if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }

    fun stopOnce(c: Context, expected: Session? = null) {
        val p = prefs(c)
        synchronized(gate) {
            val session = activeSession(p) ?: return
            if (expected != null && expected != session) return
            val tx = p.edit().remove(ACTIVE_TOKEN).remove(ACTIVE_PAIR).remove(ACTIVE_CAMPAIGN).remove(MANUAL_WORK_ID)
                .remove("manual_${session.token}_digest")
                .putString(STATUS, HunterStatus.of(Kind.MANUAL_STOPPED).encode())
            encode(tx, HunterExecutionSnapshot(HunterRunPhase.STOPPED, updatedAtMillis = System.currentTimeMillis()))
            check(tx.commit())
            WorkManager.getInstance(c).cancelUniqueWork(IMMEDIATE)
            c.stopService(Intent(c, HunterForegroundService::class.java))
        }
    }

    fun update(p: SharedPreferences, session: Session?, value: HunterExecutionSnapshot) = synchronized(gate) {
        if (!current(p, session)) return@synchronized
        val tx = p.edit()
        encode(tx, value.copy(updatedAtMillis = System.currentTimeMillis()))
        tx.apply()
    }

    fun finish(p: SharedPreferences, session: Session?, value: HunterExecutionSnapshot) =
        commitWhileCurrent(p, session) { tx ->
            if (session != null) tx.remove(ACTIVE_TOKEN).remove(ACTIVE_PAIR).remove(ACTIVE_CAMPAIGN).remove("manual_${session.token}_digest")
            encode(tx, value.copy(updatedAtMillis = System.currentTimeMillis()))
        }

    private fun encode(tx: SharedPreferences.Editor, value: HunterExecutionSnapshot) {
        tx.putString(PROGRESS + "phase", value.phase.name)
            .putLong(PROGRESS + "tic", value.tic ?: -1).putLong(PROGRESS + "bytes", value.bytesDownloaded)
            .putLong(PROGRESS + "total", value.bytesTotal ?: -1).putInt(PROGRESS + "http", value.httpCode ?: -1)
            .putString(PROGRESS + "error", value.errorCode?.name).putString(PROGRESS + "product", value.product?.name)
            .putString(PROGRESS + "source", value.source?.name).putInt(PROGRESS + "stop", value.stopReason ?: Int.MIN_VALUE)
            .putLong(PROGRESS + "ts", value.updatedAtMillis)
            .putString(PROGRESS + "diagnostic", value.transportDiagnostic)
    }

    fun snapshot(prefs: SharedPreferences): HunterExecutionSnapshot {
        val a = prefs.all
        fun long(key: String) = a[PROGRESS + key] as? Long
        fun int(key: String) = a[PROGRESS + key] as? Int
        fun text(key: String) = a[PROGRESS + key] as? String
        return HunterExecutionSnapshot(
            phase = HunterRunPhase.entries.firstOrNull { it.name == text("phase") } ?: HunterRunPhase.IDLE,
            tic = long("tic")?.takeIf { it > 0 },
            bytesDownloaded = long("bytes") ?: 0,
            bytesTotal = long("total")?.takeIf { it >= 0 },
            httpCode = int("http")?.takeIf { it >= 100 },
            errorCode = HunterErrorCode.entries.firstOrNull { it.name == text("error") },
            product = HunterDownloadProduct.entries.firstOrNull { it.name == text("product") },
            source = HunterRunSource.entries.firstOrNull { it.name == text("source") },
            stopReason = int("stop")?.takeIf { it != Int.MIN_VALUE },
            updatedAtMillis = long("ts") ?: 0,
            transportDiagnostic = text("diagnostic"),
        )
    }

    fun periodicWorkInfo(context: Context): Flow<WorkInfo?> = WorkManager.getInstance(context)
        .getWorkInfosForUniqueWorkFlow(PERIODIC).map { jobs ->
            jobs.firstOrNull { it.state == WorkInfo.State.RUNNING }
                ?: jobs.firstOrNull { !it.state.isFinished }
                ?: jobs.firstOrNull()
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun manualWorkInfo(context: Context): Flow<WorkInfo?> = callbackFlow {
        val p = prefs(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == MANUAL_WORK_ID) trySend(p.getString(MANUAL_WORK_ID, null))
        }
        p.registerOnSharedPreferenceChangeListener(listener)
        trySend(p.getString(MANUAL_WORK_ID, null))
        awaitClose { p.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged().flatMapLatest { raw ->
        val id = raw?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        if (id == null) flowOf(null) else WorkManager.getInstance(context).getWorkInfoByIdFlow(id)
    }
}
