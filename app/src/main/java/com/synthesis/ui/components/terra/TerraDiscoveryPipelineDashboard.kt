package com.synthesis.ui.components.terra

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synthesis.domain.model.terra.FrontierProgressMetric
import com.synthesis.ui.theme.*
import com.synthesis.viewmodel.terra.EonetLiveEvent
import com.synthesis.viewmodel.terra.TerraLiveSpaceWeather
import com.synthesis.viewmodel.terra.TerraPipelineStage
import com.synthesis.viewmodel.terra.TerraTelemetryFeed
import java.util.Locale

@Composable
fun TerraDiscoveryPipelineDashboard(
    modifier: Modifier = Modifier,
    overviewLabel: String = "Modele geofizice active",
    isSynthesizing: Boolean = false,
    stages: List<TerraPipelineStage> = emptyList(),
    telemetryFeeds: List<TerraTelemetryFeed> = emptyList(),
    frontierMetrics: List<FrontierProgressMetric> = emptyList(),
    liveSwpc: TerraLiveSpaceWeather = TerraLiveSpaceWeather(),
    liveEonetEvents: List<EonetLiveEvent> = emptyList(),
    onTriggerSynthesis: () -> Unit = {},
) {
    val uriHandler = LocalUriHandler.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Live Pipeline Control & Status Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val hasLiveData = telemetryFeeds.any { it.isLiveApi && it.isConnected } ||
                        liveSwpc.kpIndex != null ||
                        liveEonetEvents.isNotEmpty()
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (hasLiveData) "TERRA DISCOVERY PIPELINE (LIVE)" else "TERRA DISCOVERY PIPELINE",
                            style = MaterialTheme.typography.titleSmall,
                            color = AccentCyan,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            overviewLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Button(
                        onClick = onTriggerSynthesis,
                        enabled = !isSynthesizing,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCyan),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        if (isSynthesizing) {
                            CircularProgressIndicator(
                                color = Color.Black,
                                modifier = Modifier.size(15.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sync...", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.Sync, contentDescription = null, tint = Color.Black, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Actualizează", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Quick official portal links
                val portalLinks = listOf(
                    "USGS Seisme" to "https://earthquake.usgs.gov/earthquakes/map/",
                    "NOAA SWPC" to "https://www.swpc.noaa.gov/",
                    "NASA EONET" to "https://eonet.gsfc.nasa.gov/",
                    "GEBCO 2030" to "https://www.gebco.net/",
                    "NOAA WMM" to "https://www.ncei.noaa.gov/products/world-magnetic-model"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    portalLinks.forEach { (label, url) ->
                        AssistChip(
                            onClick = { runCatching { uriHandler.openUri(url) } },
                            label = { Text(label, color = AccentCyan, fontSize = 10.sp, fontWeight = FontWeight.SemiBold) },
                            leadingIcon = {
                                Icon(Icons.Default.OpenInNew, contentDescription = tr(label), tint = AccentCyan, modifier = Modifier.size(13.dp))
                            },
                            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.45f))
                        )
                    }
                }
            }
        }

        // 2. NOAA SWPC Live Space Weather & Geomagnetic Readout
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, DarkBorder)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    "NOAA SWPC • MONITORIZARE GEOMAGNETICĂ REAL-TIME",
                    style = MaterialTheme.typography.labelMedium,
                    color = AccentAmber,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(color = Color(0xFF0F172A), shape = RoundedCornerShape(8.dp), modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text("INDICE Kp", color = TextSecondary, fontSize = 9.sp)
                            Text(
                                liveSwpc.kpIndex?.let { String.format(Locale.US, "%.1f", it) } ?: "N/A",
                                color = AccentCyan,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                    }
                    Surface(color = Color(0xFF0F172A), shape = RoundedCornerShape(8.dp), modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text("VÂNT SOLAR", color = TextSecondary, fontSize = 9.sp)
                            Text(
                                liveSwpc.solarWindKms?.let { "${it.toInt()} km/s" } ?: "N/A",
                                color = AccentGreen,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                    }
                    Surface(color = Color(0xFF0F172A), shape = RoundedCornerShape(8.dp), modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text("ALERTE NOAA", color = TextSecondary, fontSize = 9.sp)
                            val alertsCount = liveSwpc.alertsCount
                            Text(
                                alertsCount?.toString() ?: "N/A",
                                color = when {
                                    alertsCount == null -> TextSecondary
                                    alertsCount > 0 -> AccentAmber
                                    else -> TextPrimary
                                },
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                    }
                }
                val tsParts = buildList {
                    liveSwpc.kpTimestampUtc?.let { add("Kp: $it UTC") }
                    liveSwpc.plasmaTimestampUtc?.let { add("DSCOVR: $it UTC") }
                }
                if (tsParts.isNotEmpty() || liveSwpc.alertsStatusNote != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    val mismatchNote = if (liveSwpc.kpTimestampUtc != null && liveSwpc.plasmaTimestampUtc != null && liveSwpc.kpTimestampUtc != liveSwpc.plasmaTimestampUtc) {
                        " • Epoci diferite între serii"
                    } else ""
                    Text(
                        (tsParts.joinToString(" • ") + mismatchNote + (liveSwpc.alertsStatusNote?.let { " • $it" } ?: "")).trim(' ', '•'),
                        color = TextSecondary,
                        fontSize = 9.5.sp
                    )
                }
            }
        }

        // 3. NASA EONET Live Earth Events
        if (liveEonetEvents.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "NASA EONET • EVENIMENTE PLANETARE ACTIVE (${liveEonetEvents.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = AccentGreen,
                        fontWeight = FontWeight.Bold
                    )
                    liveEonetEvents.take(5).forEach { ev ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { runCatching { uriHandler.openUri(ev.url) } }
                                .background(Color(0xFF0F172A), RoundedCornerShape(8.dp))
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(ev.title, color = Color.White, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                Text("${ev.category} • ${ev.date}", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                            }
                            Icon(Icons.Default.OpenInNew, contentDescription = tr(ev.title), tint = AccentCyan, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        // 4. Connected Telemetry Feeds & Citations (Clickable)
        if (telemetryFeeds.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, DarkBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "SURSE DE ALIMENTARE & REFERINȚE (${telemetryFeeds.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold
                    )
                    telemetryFeeds.forEach { feed ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(
                                    if (feed.sourceUrl.isNotBlank()) {
                                        Modifier.clickable { runCatching { uriHandler.openUri(feed.sourceUrl) } }
                                    } else Modifier
                                )
                                .background(Color(0xFF0F172A), RoundedCornerShape(8.dp))
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val dotColor = when {
                                !feed.isLiveApi -> AccentCyan
                                feed.isConnected -> AccentGreen
                                else -> AccentRed
                            }
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        feed.feedName,
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Surface(
                                        color = dotColor.copy(alpha = 0.18f),
                                        shape = RoundedCornerShape(4.dp)
                                    ) {
                                        Text(
                                            text = when {
                                                !feed.isLiveApi -> "LITERATURĂ"
                                                feed.isConnected -> "LIVE"
                                                else -> "OFFLINE"
                                            },
                                            color = dotColor,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                if (feed.summary.isNotBlank()) {
                                    Text(feed.summary, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            if (feed.sourceUrl.isNotBlank()) {
                                Icon(Icons.Default.OpenInNew, contentDescription = tr(feed.feedName), tint = AccentCyan, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }
            }
        }

        // 5. Pipeline Stages & Frontier Mapping Progress
        if (stages.isNotEmpty() || frontierMetrics.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, DarkBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (stages.isNotEmpty()) {
                        Text(
                            "ETAPE SOLVER GEOFIZIC",
                            style = MaterialTheme.typography.labelMedium,
                            color = AccentCyan,
                            fontWeight = FontWeight.Bold
                        )
                        stages.forEach { st ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(st.stageName, color = Color.White, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    if (st.subtitle.isNotBlank()) {
                                        Text(st.subtitle, color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                Text(st.status, color = AccentGreen, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    if (frontierMetrics.isNotEmpty()) {
                        HorizontalDivider(color = DarkBorder, modifier = Modifier.padding(vertical = 4.dp))
                        Text(
                            "GRAD DE CARTOGRAFIERE ȘTIINȚIFICĂ GLOBALĂ",
                            style = MaterialTheme.typography.labelMedium,
                            color = AccentAmber,
                            fontWeight = FontWeight.Bold
                        )
                        frontierMetrics.forEach { m ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(m.title, color = TextPrimary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                                    Text(m.targetLabel, color = Color(m.badgeColorHex), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                }
                                LinearProgressIndicator(
                                    progress = { m.currentPercent.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                                    color = Color(m.badgeColorHex),
                                    trackColor = Color(0xFF0F172A)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
