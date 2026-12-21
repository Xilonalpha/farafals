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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.LocalAppLanguage
import com.synthesis.ui.i18n.tr
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.synthesis.R
import java.time.ZoneId
import com.synthesis.engine.exoplanet.formatTransitObserverWindow
import com.synthesis.engine.exoplanet.parseObserverCoordinates
import com.synthesis.engine.exoplanet.parseObserverZone
import com.synthesis.engine.exoplanet.transitObserverPresets
import com.synthesis.engine.exoplanet.transitObserverZone
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.synthesis.engine.exoplanet.ObservableTransitEvent
import com.synthesis.engine.exoplanet.TransitPlannerSnapshot
import com.synthesis.engine.exoplanet.TransitPlannerFilter
import com.synthesis.engine.exoplanet.TransitTwilight
import com.synthesis.ui.theme.*
import java.util.Locale

@Composable
fun RealTransitPlannerPanel(
    snapshot: TransitPlannerSnapshot?,
    isLoading: Boolean,
    errorMessage: String?,
    onComputeForLocation: (lat: Double, lon: Double, label: String, filter: TransitPlannerFilter, zone: String?) -> Unit
) {
    val context = LocalContext.current
    var selectedLabel by remember { mutableStateOf(snapshot?.observerLabel ?: "București") }
    var selectedLat by remember { mutableDoubleStateOf(snapshot?.observerLatDeg ?: 44.4268) }
    var selectedLon by remember { mutableDoubleStateOf(snapshot?.observerLonDeg ?: 26.1025) }
    var selectedZone by remember { mutableStateOf(snapshot?.observerZoneId) }
    var editSite by remember { mutableStateOf(false) }
    var locationFallbackNotice by remember { mutableStateOf<String?>(null) }

    val filterWords = when (LocalAppLanguage.current.code) {
        "ro" -> listOf("Filtre de observație", "Gol înseamnă fără limită.", "Magnitudine vizuală maximă (V)",
            "Perioadă minimă (zile)", "Perioadă maximă (zile)", "Adâncime minimă (%)",
            "Durată minimă (minute)", "Valori de filtru nevalide", "Aplică", "Anulează")
        "it" -> listOf("Filtri di osservazione", "Lascia vuoto per nessun limite.", "Magnitudine visiva massima (V)",
            "Periodo minimo (giorni)", "Periodo massimo (giorni)", "Profondità minima (%)",
            "Durata minima (minuti)", "Valori dei filtri non validi", "Applica", "Annulla")
        "de" -> listOf("Beobachtungsfilter", "Leer lassen für keine Begrenzung.", "Maximale visuelle Magnitude (V)",
            "Minimale Periode (Tage)", "Maximale Periode (Tage)", "Minimale Tiefe (%)",
            "Minimale Dauer (Minuten)", "Ungültige Filterwerte", "Anwenden", "Abbrechen")
        else -> listOf("Observation filters", "Leave blank for no limit.", "Maximum visual magnitude (V)",
            "Minimum period (days)", "Maximum period (days)", "Minimum depth (%)",
            "Minimum duration (minutes)", "Invalid filter values", "Apply", "Cancel")
    }
    val twilightWords = when (LocalAppLanguage.current.code) {
        "ro" -> listOf("Amurg civil", "Amurg nautic", "Amurg astronomic")
        "it" -> listOf("Crepuscolo civile", "Crepuscolo nautico", "Crepuscolo astronomico")
        "de" -> listOf("Bürgerliche Dämmerung", "Nautische Dämmerung", "Astronomische Dämmerung")
        else -> listOf("Civil twilight", "Nautical twilight", "Astronomical twilight")
    }
    fun twilightLabel(mode: TransitTwilight) = "${twilightWords[mode.ordinal]} (≤ ${mode.solarAltitudeLimitDeg.toInt()}°)"
    var filter by remember { mutableStateOf(snapshot?.filter ?: TransitPlannerFilter()) }
    var editFilter by remember { mutableStateOf(false) }
    var inputError by remember { mutableStateOf(false) }
    val applyLocation: (Double, Double, String) -> Unit = { lat, lon, label ->
        onComputeForLocation(lat, lon, label, filter, selectedZone)
    }
    if (editFilter) {
        var twilight by remember { mutableStateOf(filter.twilight) }
        val fields = remember { mutableStateListOf(
            filter.maxVisualMagnitude?.toString().orEmpty(),
            filter.minPeriodDays?.toString().orEmpty(),
            filter.maxPeriodDays?.toString().orEmpty(),
            filter.minDepthPercent?.toString().orEmpty(),
            filter.minDurationMinutes?.toString().orEmpty(),
        ) }
        fun parse(index: Int): Double? = fields[index].trim().takeIf(String::isNotEmpty)?.let {
            requireNotNull(it.replace(',', '.').toDoubleOrNull())
        }
        AlertDialog(
            onDismissRequest = { editFilter = false },
            title = { Text(filterWords[0]) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(filterWords[1])
                    val labels = filterWords.subList(2, 7)
                    labels.forEachIndexed { index, label ->
                        OutlinedTextField(fields[index], { fields[index] = it; inputError = false },
                            modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text(label) })
                    }
                    TransitTwilight.entries.forEach { option ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.RadioButton(
                                selected = twilight == option,
                                onClick = { twilight = option },
                            )
                            Text(twilightLabel(option))
                        }
                    }
                    if (inputError) Text(filterWords[7], color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    runCatching { TransitPlannerFilter(parse(0), parse(1), parse(2), parse(3), parse(4), twilight) }
                        .onSuccess { next ->
                            filter = next
                            editFilter = false
                            onComputeForLocation(selectedLat, selectedLon, selectedLabel, next, selectedZone)
                        }.onFailure { inputError = true }
                }) { Text(filterWords[8]) }
            },
            dismissButton = { TextButton(onClick = { editFilter = false }) { Text(filterWords[9]) } }
        )
    }

    if (editSite) {
        var latitude by remember { mutableStateOf(selectedLat.toString()) }
        var longitude by remember { mutableStateOf(selectedLon.toString()) }
        var timeZone by remember { mutableStateOf(selectedZone.orEmpty()) }
        var badSite by remember { mutableStateOf(false) }
        val manualLabel = stringResource(R.string.transit_planner_manual_site)
        AlertDialog(
            onDismissRequest = { editSite = false },
            title = { Text(manualLabel) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(latitude, { latitude = it; badSite = false }, Modifier.fillMaxWidth(),
                        singleLine = true, label = { Text(stringResource(R.string.transit_planner_latitude)) })
                    OutlinedTextField(longitude, { longitude = it; badSite = false }, Modifier.fillMaxWidth(),
                        singleLine = true, label = { Text(stringResource(R.string.transit_planner_longitude)) })
                    OutlinedTextField(timeZone, { timeZone = it; badSite = false }, Modifier.fillMaxWidth(),
                        singleLine = true, label = { Text(stringResource(R.string.transit_planner_zone_hint)) })
                    if (badSite) Text(stringResource(R.string.transit_planner_invalid_site), color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val coords = parseObserverCoordinates(latitude, longitude)
                    val zone = parseObserverZone(timeZone)
                    if (coords == null || zone == null) {
                        badSite = true
                    } else {
                        selectedLat = coords.first
                        selectedLon = coords.second
                        selectedLabel = manualLabel
                        selectedZone = zone.id
                        locationFallbackNotice = null
                        editSite = false
                        onComputeForLocation(selectedLat, selectedLon, selectedLabel, filter, zone.id)
                    }
                }) { Text(filterWords[8]) }
            },
            dismissButton = { TextButton(onClick = { editSite = false }) { Text(filterWords[9]) } },
        )
    }

    val resolveDeviceLocationAndLoad: (Boolean) -> Unit = { userInitiated ->
        val loc = readLastKnownLocation(context)
        if (loc != null) {
            selectedLat = loc.first
            selectedLon = loc.second
            selectedLabel = "GPS (${formatLatLonHemisphere(loc.first, loc.second, decimals = 2)})"
            locationFallbackNotice = null
            selectedZone = "UTC"
            onComputeForLocation(selectedLat, selectedLon, selectedLabel, filter, selectedZone)
        } else {
            locationFallbackNotice = if (userInitiated) {
                "Semnal GPS recent indisponibil (>15 min sau fără fix). Se folosește locația presetată: $selectedLabel."
            } else {
                "Fără fix GPS recent — se folosește locația implicită: $selectedLabel."
            }
            applyLocation(selectedLat, selectedLon, selectedLabel)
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
                applyLocation(selectedLat, selectedLon, selectedLabel)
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
                                stringResource(R.string.transit_planner_heading, snapshot?.lookaheadDays ?: 7),
                                color = AccentCyan,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp
                            )
                            Text(
                                stringResource(R.string.transit_planner_source_altitude, (snapshot?.minMidpointAltitudeDeg ?: 25.0).toString()),
                                color = TextSecondary,
                                fontSize = 10.sp
                            )
                        }
                    }
                    IconButton(
                        onClick = { applyLocation(selectedLat, selectedLon, selectedLabel) },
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

                    transitObserverPresets.forEach { preset ->
                        val active = selectedLabel == preset.label
                        Surface(
                            modifier = Modifier.clickable(enabled = !isLoading) {
                                selectedLat = preset.lat
                                selectedLon = preset.lon
                                selectedLabel = preset.label
                                locationFallbackNotice = null
                                selectedZone = preset.zoneId
                                onComputeForLocation(preset.lat, preset.lon, preset.label, filter, preset.zoneId)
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

                TextButton(onClick = { editSite = true }, enabled = !isLoading) {
                    Text(stringResource(R.string.transit_planner_manual_site))
                }
                TextButton(onClick = { inputError = false; editFilter = true }) { Text(filterWords[0]) }
                val displayedLabel = snapshot?.observerLabel ?: selectedLabel
                val displayedLat = snapshot?.observerLatDeg ?: selectedLat
                val displayedLon = snapshot?.observerLonDeg ?: selectedLon
                val requestedZone = selectedZone ?: transitObserverZone(selectedLabel, selectedLat, selectedLon).id
                val displayedZone = snapshot?.observerZoneId ?: requestedZone
                val isSnapshotStale = snapshot != null && (snapshot.observerLabel != selectedLabel || snapshot.observerLatDeg != selectedLat || snapshot.observerLonDeg != selectedLon || snapshot.filter != filter || snapshot.observerZoneId != requestedZone)

                Text(
                    stringResource(R.string.transit_planner_observer_result, displayedLabel,
                        formatLatLonHemisphere(displayedLat, displayedLon, decimals = 4), displayedZone),
                    color = TextSecondary,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace
                )

                snapshot?.let {
                    Text(stringResource(R.string.transit_planner_catalog_scope, it.events.size, it.planetsEvaluated,
                        it.archiveRowsRead, it.archiveRowsRead - it.planetsEvaluated), color = TextSecondary, fontSize = 10.5.sp)
                }
                Text(twilightLabel(snapshot?.filter?.twilight ?: filter.twilight), color = TextSecondary)
                if (isSnapshotStale) {
                    Text(
                        "Rezultatele afișate provin dintr-o locație sau din filtre anterioare.",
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
                    "Nu există tranzituri observabile în selecția evaluată (${snapshot.planetsEvaluated} ținte NASA) în următoarele ${snapshot.lookaheadDays} zile pentru ${snapshot.observerLabel}.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
    }
}

@Composable
internal fun ObservableTransitCard(event: ObservableTransitEvent, observerZoneId: String) {
    val displayZone = parseObserverZone(observerZoneId) ?: ZoneId.of("UTC")
    val window = remember(event.ingressEpochMs, event.egressEpochMs, displayZone) {
        formatTransitObserverWindow(event.ingressEpochMs, event.egressEpochMs, displayZone)
    }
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
                        stringResource(R.string.transit_planner_event_window, window, String.format(Locale.US, "%.2f", event.durationHours)),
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
                        stringResource(if (event.isFullTransitDark) R.string.transit_planner_all_samples else R.string.transit_planner_partial_samples),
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
                    "V=${event.vMag?.let { String.format(Locale.US, "%.2f", it) } ?: "N/A"}",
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

            Text(stringResource(R.string.transit_planner_timing_model), color = TextSecondary, fontSize = 10.sp)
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
