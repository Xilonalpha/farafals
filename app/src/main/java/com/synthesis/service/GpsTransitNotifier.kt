package com.synthesis.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.synthesis.MainActivity
import com.synthesis.domain.model.exoplanet.LiveTransitTarget
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.cos
import kotlin.math.sin

@Singleton
class GpsTransitNotifier @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        const val CHANNEL_ID = "synthesis_gps_transits"
        const val NOTIFICATION_ID = 4201
    }

    init {
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = "SYNTHESIS Live Transit Alerts"
            val descriptionText = "High-priority alerts when exoplanet transits pass above your GPS coordinates."
            val importance = NotificationManager.IMPORTANCE_HIGH
            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
                enableVibration(true)
            }
            val notificationManager: NotificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    /**
     * Dispatches a transit ephemeris alert using real observer coordinates when available.
     * Computes local ingress clock time, ingress-to-egress window state, and altitude above horizon.
     */
    fun sendGpsTransitAlert(
        target: LiveTransitTarget? = null,
        userLatitude: Double? = null,
        userLongitude: Double? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<Boolean, String> {
        if (target == null) {
            return Pair(false, "Nu există nicio țintă de tranzit selectată pentru alertă.")
        }
        val targetName = target.candidateName
        val constellation = target.constellation
        val ra = target.rightAscension
        val dec = target.declination
        val durationH = target.transitDurationHours
        if (target.timeScale != "BTJD" || !durationH.isFinite() || durationH <= 0.0 ||
            !target.nextTransitEpochBtjd.isFinite()) {
            return Pair(false, "Efemeridă sau durată nevalidată pentru $targetName.")
        }
        val currentBtjd = com.synthesis.engine.exoplanet.TransitSkyRadarEngine()
            .computeTargetBtjdOrNull(nowMillis, ra, dec)
            ?: return Pair(false, "Coordonate ICRS nevalide pentru $targetName.")
        val hours = (target.nextTransitEpochBtjd - durationH / 48.0 - currentBtjd) * 24.0
        if (!hours.isFinite() || kotlin.math.abs(hours) > 24.0 * 36525.0) {
            return Pair(false, "Efemeridă indisponibilă pentru $targetName (timp până la ingres nevalid).")
        }

        val ingressMillis = nowMillis + kotlin.math.round(hours * 3_600_000.0).toLong()
        val egressMillis = ingressMillis + kotlin.math.round(durationH * 3_600_000.0).toLong()

        val localTimeFormat = java.text.SimpleDateFormat("HH:mm (d MMM)", java.util.Locale.getDefault())
        val localClockTime = localTimeFormat.format(java.util.Date(ingressMillis))

        // Evaluate observer sky altitude at predicted ingress epoch when valid GPS coords are provided
        val hasValidObserverCoords = userLatitude != null && userLongitude != null &&
            userLatitude.isFinite() && userLongitude.isFinite() &&
            userLatitude in -90.0..90.0 && userLongitude in -180.0..180.0
        val raHours = TelescopeMotorControlService.parseRaToHoursOrNull(ra)
        val decDeg = TelescopeMotorControlService.parseDecToDegreesOrNull(dec)

        val visibilityNote = if (hasValidObserverCoords && raHours != null && decDeg != null) {
            val (altDeg, azDeg) = ArSkyTrackerService.computeHorizontalCoordinates(
                raDeg = raHours * 15.0,
                decDeg = decDeg,
                latDeg = userLatitude!!,
                lonDeg = userLongitude!!,
                epochMillis = if (nowMillis in ingressMillis..egressMillis) nowMillis else ingressMillis
            )
            if (altDeg >= 0.0) {
                String.format(java.util.Locale.US, "Deasupra orizontului geometric: Alt %.1f°, Az %.1f°.", altDeg, azDeg)
            } else {
                String.format(java.util.Locale.US, "SUB ORIZONT la locația observatorului (Alt %.1f°, Az %.1f°).", altDeg, azDeg)
            }
        } else {
            "Coordonate observator/țintă indisponibile — altitudinea locală nu a fost calculată."
        }

        val isPastEgress = durationH > 0.0 && nowMillis > egressMillis
        val isInPredictedWindow = !isPastEgress && nowMillis in ingressMillis..egressMillis

        val totalMinsUntil = kotlin.math.round(kotlin.math.max(0.0, hours) * 60.0).toInt()
        val hoursInt = totalMinsUntil / 60
        val minsInt = totalMinsUntil % 60
        val countdownStr = when {
            hoursInt > 0 -> "${hoursInt}h ${minsInt}m"
            minsInt > 0 -> "$minsInt minute"
            else -> "imminent"
        }

        val title = "⏱️ EFEMERIDĂ TRANZIT PREZIS — GPS SKY RADAR"
        val message = when {
            isPastEgress ->
                "Fereastra de tranzit prezisă prin efemeride pentru $targetName s-a încheiat (egres depășit). $visibilityNote"
            isInPredictedWindow ->
                "Fereastră de tranzit prezisă prin efemeride ÎN CURS pentru $targetName în $constellation (RA: $ra, Dec: $dec, V_mag: ${target.apparentVisualMag}, durată: ${target.transitDurationHours}h; neconfirmată fotometric live). $visibilityNote"
            else ->
                "Peste $countdownStr (la ora $localClockTime), începe fereastra de tranzit prezisă prin efemeride pentru $targetName în $constellation (RA $ra, Dec $dec, V_mag: ${target.apparentVisualMag}, Fezabilitate: ${target.amateurTelescopeFeasibility}). $visibilityNote"
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent: PendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        val sent = try {
            val notificationManager = NotificationManagerCompat.from(context)
            notificationManager.notify(NOTIFICATION_ID, builder.build())
            true
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }

        return Pair(sent, message)
    }
}
