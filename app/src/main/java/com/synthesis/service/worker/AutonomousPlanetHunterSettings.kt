package com.synthesis.service.worker

import android.content.Context
import android.content.SharedPreferences
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.synthesis.engine.xilon.HunterSectorPair
import java.util.concurrent.TimeUnit

internal object AutonomousPlanetHunterSettings {
    private const val PREFS="autonomous_planet_hunter_v1"
    private const val PAIR="pair"
    private const val PERIODIC="autonomous_planet_hunter_periodic_v1"
    private const val IMMEDIATE="autonomous_planet_hunter_once_v1"
    const val ONCE_PAIR="requested_sector_pair"
    const val NOW_TAG="autonomous_planet_hunter_clicked_once_v1"
    const val ENABLED="enabled"
    const val ALERTS="opt_in_android_alerts"
    const val STATUS="status"
    const val INDEX="index_receipt"
    const val LATEST="latest_local_review"
    const val REVIEWS="reviews"
    const val PROCESSED="processed"

    fun prefs(c: Context): SharedPreferences = c.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
    fun selected(p: SharedPreferences): HunterSectorPair = HunterSectorPair.entries.firstOrNull {
        it.name==p.getString(PAIR,null)
    } ?: HunterSectorPair.SOUTH_97_98
    fun select(c: Context,pair: HunterSectorPair) {
        prefs(c).edit().putString(PAIR,pair.name).apply()
    }
    fun setAlerts(c: Context,enabled: Boolean) {
        prefs(c).edit().putBoolean(ALERTS,enabled).apply()
    }
    private fun constraints()=Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true).build()

    fun repeat(c: Context,enabled: Boolean) {
        val p=prefs(c)
        p.edit().putBoolean(ENABLED,enabled).putString(STATUS,
            if (enabled) "PROGRAMAT • Android execută atunci când permite sistemul" else "SONDAJ PERIODIC OPRIT").apply()
        val manager=WorkManager.getInstance(c)
        if (enabled) {
            val request=PeriodicWorkRequestBuilder<AutonomousPlanetHunterWorker>(12,TimeUnit.HOURS)
                .setConstraints(constraints()).build()
            manager.enqueueUniquePeriodicWork(PERIODIC,ExistingPeriodicWorkPolicy.KEEP,request)
        } else manager.cancelUniqueWork(PERIODIC)
    }

    fun runOnce(c: Context) {
        prefs(c).edit().putString(STATUS,"LOT ÎN AȘTEPTARE • rețea, baterie și spațiu suficiente").apply()
        val request=OneTimeWorkRequestBuilder<AutonomousPlanetHunterWorker>()
            .setInputData(workDataOf(ONCE_PAIR to selected(prefs(c)).name))
            .setConstraints(constraints()).addTag(NOW_TAG).build()
        WorkManager.getInstance(c).enqueueUniqueWork(IMMEDIATE,ExistingWorkPolicy.KEEP,request)
    }

    fun stopOnce(c: Context) {
        WorkManager.getInstance(c).cancelUniqueWork(IMMEDIATE)
        prefs(c).edit().putString(STATUS,"LOT MANUAL OPRIT • sondajul periodic nu este modificat").apply()
    }
}
