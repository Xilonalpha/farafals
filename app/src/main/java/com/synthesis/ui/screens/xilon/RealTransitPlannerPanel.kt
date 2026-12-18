package com.synthesis.ui.screens.xilon

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.synthesis.engine.exoplanet.ObservableTransitEvent
import com.synthesis.engine.exoplanet.TransitPlannerSnapshot
import com.synthesis.ui.theme.*
import java.util.Locale

private data class ObserverPreset(val label: String, val lat: Double, val lon: Double)

private val ROMANIA_OBSERVER_PRESETS = listOf(
    ObserverPreset("București", 44.4268, 26.1025),
    ObserverPreset("Cluj-Napoca", 46.7712, 23.6236),
    ObserverPreset("Timișoara", 45.7489, 21.2087),
    ObserverPreset("Iași", 47.1585, 27.6014),
    ObserverPreset("Brașov", 45.6579, 25.6012)
)

@Composable
fun RealTransitPlannerPanel(
    snapshot: TransitPlannerSnapshot?,
    isLoading: Boolean,
    errorMessage: String?,
    onComputeForLocation: (lat: Double, lon: Double, label: String) -> Unit
) {
    val context = LocalContext.current
    var selectedLabel by remember { mutableStateOf(snapshot?.observerLabel ?: "București") }
    var selectedLat by remember { mutableDoubleStateOf(snapshot?.observerLatDeg ?: 44.4268) }
    var selectedLon by remember { mutableDoubleStateOf(snapshot?.observerLonDeg ?: 26.1025) }
    var locationFallbackNotice by remember { mutableStateOf<String?>(null) }

    val resolveDeviceLocationAndLoad: (Boolean) -> Unit = { userInitiated ->
        val loc = readLastKnownLocation(context)
        if (loc != null) {
            selectedLat = loc.first
            selectedLon = loc.second
            selectedLabel = "GPS (${formatLatLonHemisphere(loc.first, loc.second, decimals = 2)})"
            locationFallbackNotice = null
            onComputeForLocation(selectedLat, selectedLon, selectedLabel)
        } else {
            locationFallbackNotice = if (userInitiated) {
                "Semnal GPS recent indisponibil (>15 min sau fără fix). Se folosește locația presetată: $selectedLabel."
            } else {
                "Fără fix GPS recent — se folosește locația implicită: $selectedLabel."
            }
            onComputeForLocation(selectedLat, selectedLon, selectedLabel)
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            resolveDeviceLocationAndLoad(true)
        } else {
            locationFallbackNotice = "Permisiunea GPS a fost refuzată. Se utilizează locația presetată: $selectedLabel."
        }
    }

    LaunchedEffect(Unit) {
        if (snapshot == null && !isLoading) {
            val hasPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            if (hasPerm) {
                resolveDeviceLocationAndLoad(false)
            } else {
                locationFallbackNotice = "Locația GPS nu este autorizată — se folosește locația implicită: $selectedLabel."
                onComputeForLocation(selectedLat, selectedLon, selectedLabel)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF0E1726)),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.NightsStay, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                "PLANIFICATOR REAL TRANZITURI (7 ZILE)",
                                color = AccentCyan,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp
                            )
                            Text(
                                "Efemeride NASA pscomppars • Noapte reală (Soare < -12°) • Alt > 25°",
                                color = TextSecondary,
                                fontSize = 10.sp
                            )
                        }
                    }
                    IconButton(
                        onClick = { onComputeForLocation(selectedLat, selectedLon, selectedLabel) },
                        enabled = !isLoading,
                        modifier = Modifier.testTag("refresh_transit_planner_button")
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AccentCyan)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = tr("Recalculează tranzituri"), tint = AccentCyan)
                        }
                    }
                }

                // GPS + Romanian city presets
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                            val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                            if (hasFine || hasCoarse) {
                                resolveDeviceLocationAndLoad(true)
                            } else {
                                permLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_COARSE_LOCATION,
                                        Manifest.permission.ACCESS_FINE_LOCATION
                                    )
                                )
                            }
                        },
                        enabled = !isLoading,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("use_gps_planner_button")
                    ) {
                        Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("GPS", fontWeight = FontWeight.ExtraBold, fontSize = 11.sp)
                    }

                    ROMANIA_OBSERVER_PRESETS.forEach { preset ->
                        val active = selectedLabel == preset.label
                        Surface(
                            modifier = Modifier.clickable(enabled = !isLoading) {
                                selectedLat = preset.lat
                                selectedLon = preset.lon
                                selectedLabel = preset.label
                                locationFallbackNotice = null
                                onComputeForLocation(preset.lat, preset.lon, preset.label)
                            },
                            color = if (active) AccentCyan.copy(alpha = 0.2f) else Color(0xFF162033),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (active) AccentCyan else Color(0xFF334155))
                        ) {
                            Text(
                                preset.label,
                                color = if (active) AccentCyan else TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                val displayedLabel = snapshot?.observerLabel ?: selectedLabel
                val displayedLat = snapshot?.observerLatDeg ?: selectedLat
                val displayedLon = snapshot?.observerLonDeg ?: selectedLon
                val isSnapshotStale = snapshot != null && (snapshot.observerLabel != selectedLabel || snapshot.observerLatDeg != selectedLat || snapshot.observerLonDeg != selectedLon)

                Text(
                    "Observator rezultat: $displayedLabel (${formatLatLonHemisphere(displayedLat, displayedLon, decimals = 4)})" +
                        (snapshot?.let { " • ${it.events.size} tranzituri observabile din subsetul de ${it.planetsEvaluated} ținte NASA" } ?: ""),
                    color = TextSecondary,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace
                )

                if (isSnapshotStale) {
                    Text(
                        "Rezultatele afișate corespund locației $displayedLabel, nu selecției $selectedLabel.",
                        color = AccentAmber,
                        fontSize = 10.5.sp
                    )
                }

                if (!locationFallbackNotice.isNullOrBlank()) {
                    Text(
                        locationFallbackNotice!!,
                        color = AccentAmber,
                        fontSize = 10.5.sp
                    )
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(errorMessage, color = Color(0xFFFF8A80), fontSize = 11.sp)
                }
            }
        }

        if (isLoading && snapshot == null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = AccentCyan, strokeWidth = 2.dp)
                    Text("Se interoghează efemeridele NASA și se calculează altitudinea + faza Lunii...", color = TextSecondary, fontSize = 12.sp)
                }
            }
        } else if (snapshot != null && snapshot.events.isEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    "Nu există tranzituri observabile în subsetul evaluat (${snapshot.planetsEvaluated} ținte NASA filtrate V < 12.8, Alt > 25°, noapte astronomică) în următoarele 7 zile pentru ${snapshot.observerLabel}.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            snapshot?.events.orEmpty().forEach { ev ->
                ObservableTransitCard(event = ev)
            }
        }
    }
}

@Composable
private fun ObservableTransitCard(event: ObservableTransitEvent) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.dp,
            if (event.isFullTransitDark) AccentGreen.copy(alpha = 0.5f) else DarkBorder
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(event.planetName, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    Text(
                        "${event.localWindowLabel} (estimare, ora locală) • Durată ${String.format(Locale.US, "%.2f", event.durationHours)}h",
                        color = AccentCyan,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.5.sp
                    )
                }
                Surface(
                    color = if (event.isFullTransitDark) AccentGreen.copy(alpha = 0.18f) else AccentAmber.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        if (event.isFullTransitDark) "COMPLET NOAPTE (EST.)" else "PARȚIAL (EST.)",
                        color = if (event.isFullTransitDark) AccentGreen else AccentAmber,
                        fontWeight = FontWeight.Bold,
                        fontSize = 9.5.sp,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "V=${String.format(Locale.US, "%.2f", event.vMag)}",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    "Adâncime ${String.format(Locale.US, "%.1f", event.depthMmag)} mmag (${event.depthPpm.toInt()} ppm)",
                    color = AccentAmber,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            Text(event.bjdInverseNote, color = TextSecondary, fontSize = 10.sp)
            Text(
                "Altitudine: ${event.ingressAltDeg.toInt()}° → ${event.midAltDeg.toInt()}° → ${event.egressAltDeg.toInt()}° (Az ${event.midAzDeg.toInt()}°) | " +
                    "Soare: ${event.sunAltAtMidDeg.toInt()}° | Lună: ${event.moonIlluminationPct.toInt()}% la ${event.moonSeparationDeg.toInt()}°",
                color = TextSecondary,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

internal const val MAX_LOCATION_FIX_AGE_MS: Long = 15L * 60L * 1000L

internal data class LocationFixCandidate(
    val latitude: Double,
    val longitude: Double,
    val timestampMs: Long,
    val accuracyMeters: Float
)

internal fun selectBestLocationCandidate(
    candidates: List<LocationFixCandidate>,
    nowMs: Long = System.currentTimeMillis(),
    maxAgeMs: Long = MAX_LOCATION_FIX_AGE_MS
): Pair<Double, Double>? {
    val fresh = candidates.filter { cand ->
        cand.latitude.isFinite() && cand.longitude.isFinite() &&
            cand.latitude in -90.0..90.0 && cand.longitude in -180.0..180.0 &&
            cand.timestampMs > 0L && (nowMs - cand.timestampMs) in 0L..maxAgeMs &&
            cand.accuracyMeters.isFinite() && cand.accuracyMeters > 0f && cand.accuracyMeters <= 10000f
    }
    val best = fresh.minWithOrNull(
        compareBy<LocationFixCandidate> { it.accuracyMeters.takeIf { acc -> acc.isFinite() && acc > 0f } ?: Float.MAX_VALUE }
            .thenByDescending { it.timestampMs }
    ) ?: return null
    return Pair(best.latitude, best.longitude)
}

internal fun formatLatLonHemisphere(latDeg: Double, lonDeg: Double, decimals: Int = 4): String {
    val latHem = if (latDeg < 0.0) "S" else "N"
    val lonHem = if (lonDeg < 0.0) "W" else "E"
    val pattern = "%.${decimals}f°%s, %.${decimals}f°%s"
    return String.format(Locale.US, pattern, kotlin.math.abs(latDeg), latHem, kotlin.math.abs(lonDeg), lonHem)
}

@SuppressLint("MissingPermission")
private fun readLastKnownLocation(context: Context): Pair<Double, Double>? {
    return try {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        val candidates = providers.mapNotNull { p ->
            val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull() ?: return@mapNotNull null
            LocationFixCandidate(
                latitude = loc.latitude,
                longitude = loc.longitude,
                timestampMs = loc.time,
                accuracyMeters = if (loc.hasAccuracy()) loc.accuracy else Float.MAX_VALUE
            )
        }
        selectBestLocationCandidate(candidates)
    } catch (_: Exception) {
        null
    }
}
