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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synthesis.domain.model.terra.FrontierProgressMetric
import com.synthesis.domain.model.terra.TerraEarthquake
import com.synthesis.domain.model.terra.TerraFeedCoverage
import com.synthesis.domain.model.terra.TerraFeedOrigin
import com.synthesis.ui.theme.*
import com.synthesis.viewmodel.terra.EonetLiveEvent
import com.synthesis.viewmodel.terra.TerraLiveSpaceWeather
import com.synthesis.viewmodel.terra.TerraPipelineStage
import com.synthesis.viewmodel.terra.TerraTelemetryFeed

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
    eonetCoverage: TerraFeedCoverage = TerraFeedCoverage(),
    usgsCoverage: TerraFeedCoverage = TerraFeedCoverage(),
    usgsRecentEvents: List<TerraEarthquake> = emptyList(),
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
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "TERRA DISCOVERY PIPELINE",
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
                        modifier = Modifier.testTag("terra_pipeline_refresh"),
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
                    portalLinks.forEachIndexed { index, (label, url) ->
                        AssistChip(
                            onClick = { runCatching { uriHandler.openUri(url) } },
                            modifier = Modifier.testTag("terra_portal_$index"),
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

        // 2. NOAA SWPC: three independently dated and qualified feeds.
        Card(
            modifier = Modifier.fillMaxWidth().testTag("terra_noaa_status"),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, DarkBorder)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    "NOAA SWPC • DATE ȘI STAREA SURSELOR",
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
                            Text("Kp • ${terraOriginLabel(liveSwpc.kpOrigin.name)}", color = TextSecondary, fontSize = 9.sp)
                            Text(
                                terraMeasurement(liveSwpc.kpIndex, 1),
                                color = AccentCyan,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                    }
                    Surface(color = Color(0xFF0F172A), shape = RoundedCornerShape(8.dp), modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text("VÂNT SOLAR • ${terraOriginLabel(liveSwpc.plasmaOrigin.name)}", color = TextSecondary, fontSize = 9.sp)
                            Text(
                                terraMeasurement(liveSwpc.solarWindKms, 1, "km/s"),
                                color = AccentGreen,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                    }
                    Surface(color = Color(0xFF0F172A), shape = RoundedCornerShape(8.dp), modifier = Modifier.weight(1f)) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text("BULETINE • ${terraOriginLabel(liveSwpc.alertsOrigin.name)}", color = TextSecondary, fontSize = 9.sp)
                            val alertsCount = liveSwpc.alertsCount?.takeIf { it >= 0 }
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
                    liveSwpc.kpTimestampUtc?.let { add("Kp: $it") }
                    liveSwpc.plasmaTimestampUtc?.let { add("${liveSwpc.solarWindSource ?: "Vânt solar"}: $it") }
                    liveSwpc.alertsLatestIssueUtc?.let { add("Ultimul buletin: $it") }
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

        // Provider totals describe only their declared query; the compact preview shows up to five.
        val earthquakes = usgsRecentEvents.take(5)
        val eonetEvents = liveEonetEvents.take(5)
        Card(
            modifier = Modifier.fillMaxWidth().testTag("terra_usgs_status"),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, DarkBorder)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("USGS • SEISME DIN INTEROGARE", color = AccentCyan,
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                TerraCoverageLine(usgsCoverage, earthquakes.size)
                earthquakes.forEach { event ->
                    Column(
                        modifier = Modifier.fillMaxWidth().background(Color(0xFF0F172A), RoundedCornerShape(8.dp)).padding(8.dp)
                    ) {
                        Text(event.place ?: event.id, color = TextPrimary, style = MaterialTheme.typography.bodySmall)
                        Text(
                            "${event.dateUtc ?: "N/A"} • M ${terraMeasurement(event.magnitude, 1)} • adâncime ${terraMeasurement(event.depthKm, 1, "km")}",
                            color = TextSecondary, style = MaterialTheme.typography.labelSmall
                        )
                        Text(
                            "Lat. ${terraMeasurement(event.latitude, 3, "°")} • Lon. ${terraMeasurement(event.longitude, 3, "°")}",
                            color = TextSecondary, style = MaterialTheme.typography.labelSmall
                        )
                        event.url?.takeIf { it.startsWith("https://earthquake.usgs.gov/") }?.let { url ->
                            TextButton(onClick = { runCatching { uriHandler.openUri(url) } }, contentPadding = PaddingValues(0.dp)) {
                                Text("Sursa evenimentului USGS", fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth().testTag("terra_eonet_status"),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.4f))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("NASA EONET • EVENIMENTE DIN INTEROGARE",
                    color = AccentGreen, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                TerraCoverageLine(eonetCoverage, eonetEvents.size)
                eonetEvents.forEach { ev ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { runCatching { uriHandler.openUri(ev.url) } }
                            .background(Color(0xFF0F172A), RoundedCornerShape(8.dp)).padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val eventStatus = when (ev.isOpen) { true -> "Deschis"; false -> "Închis"; null -> "Statut N/A" }
                            Text(ev.title, color = Color.White, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            Text("${ev.id} • ${ev.category} • $eventStatus • ${ev.date}", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                            ev.closedAtUtc?.let { Text("Închidere: $it", color = TextSecondary, style = MaterialTheme.typography.labelSmall) }
                            Text("Lat. ${terraMeasurement(ev.latitude, 3, "°")} • Lon. ${terraMeasurement(ev.longitude, 3, "°")} • ${ev.geometryType ?: "N/A"}",
                                color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                            Text("Geometrii valide: ${ev.verifiedGeometryCount} • excluse: ${ev.invalidGeometryCount}",
                                color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                            if (ev.sourceIds.isNotEmpty()) Text("Surse: ${ev.sourceIds.joinToString()}", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                            ev.sourceUrls.firstOrNull { it.startsWith("https://") }?.let { source ->
                                TextButton(onClick = { runCatching { uriHandler.openUri(source) } }, contentPadding = PaddingValues(0.dp)) {
                                    Text("Referința evenimentului", fontSize = 10.sp)
                                }
                            }
                        }
                        Icon(Icons.Default.OpenInNew, contentDescription = tr(ev.title), tint = AccentCyan, modifier = Modifier.size(16.dp))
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
                            val dotColor = when (feed.origin) {
                                TerraFeedOrigin.LIVE -> AccentGreen
                                TerraFeedOrigin.CACHE, TerraFeedOrigin.ESTIMATE -> AccentAmber
                                TerraFeedOrigin.LITERATURE, TerraFeedOrigin.MODEL -> AccentCyan
                                TerraFeedOrigin.UNAVAILABLE -> TextSecondary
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
                                            text = terraOriginLabel(feed.origin.name),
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
                            "ACOPERIRE CARTOGRAFICĂ ȘI REFERINȚE",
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
                                if (m.unitValue.isNotBlank()) Text(m.unitValue, color = TextSecondary,
                                    style = MaterialTheme.typography.labelSmall)
                                terraProgress(m.currentPercent)?.let { measuredFraction ->
                                    LinearProgressIndicator(
                                        progress = { measuredFraction },
                                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).testTag("terra_verified_progress"),
                                        color = Color(m.badgeColorHex),
                                        trackColor = Color(0xFF0F172A)
                                    )
                                } ?: Text("LITERATURĂ • proporție de progres indisponibilă", color = TextSecondary,
                                    style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TerraCoverageLine(coverage: TerraFeedCoverage, visibleRows: Int) {
    val total = coverage.total?.takeIf { it >= 0 }
    val shownText = if (total == null) "N/A" else visibleRows.toString()
    Text(
        "${terraOriginLabel(coverage.origin.name)} • afișate $shownText / ${total?.toString() ?: "N/A"} • total în interogare, nu total global",
        color = TextSecondary, style = MaterialTheme.typography.bodySmall
    )
    coverage.acquiredAtUtc?.let { Text("Descărcat la: $it", color = TextSecondary, style = MaterialTheme.typography.labelSmall) }
    if (coverage.scopeStartUtc != null || coverage.scopeEndUtc != null) {
        Text("Fereastra sursei: ${coverage.scopeStartUtc ?: "N/A"} → ${coverage.scopeEndUtc ?: "N/A"}",
            color = TextSecondary, style = MaterialTheme.typography.labelSmall)
    }
    if (coverage.invalidGeometryCount > 0) Text("Geometrii excluse: ${coverage.invalidGeometryCount}",
        color = AccentAmber, style = MaterialTheme.typography.labelSmall)
}
