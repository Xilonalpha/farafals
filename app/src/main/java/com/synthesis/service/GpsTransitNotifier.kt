package com.synthesis.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.synthesis.MainActivity
import com.synthesis.ui.i18n.localizedAppContext
import com.synthesis.ui.i18n.AppLanguageManager
import com.synthesis.ui.i18n.SynthesisTranslator
import com.synthesis.R
import com.synthesis.domain.model.exoplanet.LiveTransitTarget
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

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

    private fun createNotificationChannel(strings: Context = localizedAppContext(context)) {
        val name = strings.getString(R.string.notif_transit_channel)
        val descriptionText = strings.getString(R.string.notif_transit_channel_description)
        val importance = NotificationManager.IMPORTANCE_HIGH
        val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
            description = descriptionText
            enableVibration(true)
        }
        val notificationManager: NotificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.createNotificationChannel(channel)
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
        val strings = localizedAppContext(context)
        if (target == null) {
            return Pair(false, strings.getString(R.string.notif_transit_no_target))
        }
        val targetName = target.candidateName
        val constellation = target.constellation
        val ra = target.rightAscension
        val dec = target.declination
        val durationH = target.transitDurationHours
        if (target.timeScale != "BTJD" || !durationH.isFinite() || durationH <= 0.0 ||
            !target.nextTransitEpochBtjd.isFinite() || !target.periodDays.isFinite() || target.periodDays <= 0.0) {
            return Pair(false, strings.getString(R.string.notif_transit_invalid_ephemeris, targetName))
        }
        val radar = com.synthesis.engine.exoplanet.TransitSkyRadarEngine()
        fun forward(millis: Long) = radar.computeTargetBtjdOrNull(millis, ra, dec)
        if (forward(nowMillis) == null) {
            return Pair(false, strings.getString(R.string.notif_transit_invalid_coordinates, targetName))
        }
        val halfDurationDays = durationH / 48.0
        val ingressMillis = TransitAlertPolicy.estimateEpochMillis(
            target.nextTransitEpochBtjd - halfDurationDays, nowMillis, ::forward,
        )
        val egressMillis = TransitAlertPolicy.estimateEpochMillis(
            target.nextTransitEpochBtjd + halfDurationDays, nowMillis, ::forward,
        )
        if (ingressMillis == null || egressMillis == null || ingressMillis >= egressMillis) {
            return Pair(false, strings.getString(R.string.notif_transit_missing_ingress, targetName))
        }
        val hours = (ingressMillis.toDouble() - nowMillis.toDouble()) / 3_600_000.0

        val localTimeFormat = java.text.SimpleDateFormat("HH:mm (d MMM)", strings.resources.configuration.locales[0])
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
                strings.getString(R.string.notif_transit_above, altDeg, azDeg)
            } else {
                strings.getString(R.string.notif_transit_below, altDeg, azDeg)
            }
        } else {
            strings.getString(R.string.notif_transit_no_altitude)
        }

        val isPastEgress = durationH > 0.0 && nowMillis > egressMillis
        val isInPredictedWindow = !isPastEgress && nowMillis in ingressMillis..egressMillis

        val totalMinsUntil = kotlin.math.round(kotlin.math.max(0.0, hours) * 60.0).toInt()
        val hoursInt = totalMinsUntil / 60
        val minsInt = totalMinsUntil % 60
        val countdownStr = when {
            hoursInt > 0 -> strings.getString(R.string.notif_transit_countdown_hours, hoursInt, minsInt)
            minsInt > 0 -> strings.getString(R.string.notif_transit_countdown_minutes, minsInt)
            else -> strings.getString(R.string.notif_transit_imminent)
        }

        createNotificationChannel(strings)
        val title = strings.getString(R.string.notif_transit_title)
        val estimate = when {
            isPastEgress -> strings.getString(R.string.notif_transit_ended, targetName, visibilityNote)
            isInPredictedWindow -> strings.getString(
                R.string.notif_transit_in_window, targetName, constellation, ra, dec,
                target.apparentVisualMag.toString(), target.transitDurationHours.toString(), visibilityNote,
            )
            else -> strings.getString(
                R.string.notif_transit_upcoming, countdownStr, localClockTime, targetName,
                constellation, ra, dec, target.apparentVisualMag.toString(),
                SynthesisTranslator.translate(
                    target.amateurTelescopeFeasibility,
                    AppLanguageManager.readEffectiveLanguage(context),
                ),
                visibilityNote,
            )
        }

        val message = strings.getString(R.string.notif_transit_model_estimate, estimate)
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

        val notificationManager = NotificationManagerCompat.from(context)
        val systemManager = context.getSystemService(NotificationManager::class.java)
        val permissionGranted = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        val channel = systemManager?.getNotificationChannel(CHANNEL_ID)
        if (!permissionGranted || !notificationManager.areNotificationsEnabled() ||
            channel == null || channel.importance == NotificationManager.IMPORTANCE_NONE) {
            return Pair(false, strings.getString(R.string.notif_transit_post_blocked))
        }
        val sent = try {
            notificationManager.notify(
                TransitAlertPolicy.eventTag(target.ticId, targetName, target.periodDays, target.nextTransitEpochBtjd),
                NOTIFICATION_ID, builder.build(),
            )
            true
        } catch (_: RuntimeException) {
            false
        }

        return if (sent) Pair(true, strings.getString(R.string.notif_transit_post_requested, message))
        else Pair(false, strings.getString(R.string.notif_transit_post_failed))
    }
}
