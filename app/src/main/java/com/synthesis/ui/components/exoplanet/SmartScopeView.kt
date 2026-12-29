package com.synthesis.ui.components.exoplanet

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import com.synthesis.ui.i18n.trNow
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import com.synthesis.ui.components.ScientificActionGroup
import com.synthesis.ui.components.ScientificResultHeading
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synthesis.domain.model.exoplanet.LiveTransitTarget
import com.synthesis.domain.model.exoplanet.SmartScopeModel
import com.synthesis.domain.model.exoplanet.SmartTelescopeTelemetry
import com.synthesis.ui.theme.*
import java.util.Locale

@Composable
fun SmartScopeView(
    modifier: Modifier = Modifier,
    telemetry: SmartTelescopeTelemetry = SmartTelescopeTelemetry(),
    transits: List<LiveTransitTarget> = emptyList(),
    onConnect: (String, String, Int) -> Unit = { _, _, _ -> },
    onDisconnect: () -> Unit = {},
    onSelectModel: (String) -> Unit = {},
    onSlewTarget: (String) -> Unit = {},
    onStartSequence: (Double, Int, String) -> Unit = { _, _, _ -> },
    onStopSequence: () -> Unit = {},
    onOpenVisionEngine: () -> Unit = {},
    onOpenTelescopeControl: () -> Unit = {},
) {
    val uriHandler = LocalUriHandler.current
    var ipInput by remember(telemetry.ipAddress) { mutableStateOf(telemetry.ipAddress) }
    var portInput by remember(telemetry.port) { mutableStateOf(telemetry.port.toString()) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Connection & Protocol Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, if (telemetry.isConnected) AccentGreen else AccentCyan.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ScientificResultHeading("smart_scope_connection_heading", minimumInlineWidth = 295.dp,
                        title = { headingModifier ->
                            Column(modifier = headingModifier.testTag("smart_scope_protocol")) {
                                Text(
                                    "SMART SCOPE • ASCOM ALPACA / DIRECT LAN",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = AccentCyan,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(telemetry.model.protocol, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                        }, badge = {
                            Surface(
                                color = (if (telemetry.isConnected) AccentGreen else AccentRed).copy(alpha = 0.2f),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.testTag("smart_scope_connection_badge")
                            ) {
                                Text(
                                    if (telemetry.isConnected) "CONECTAT" else "DECONECTAT",
                                    color = if (telemetry.isConnected) AccentGreen else AccentRed,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SmartScopeModel.values().forEach { model ->
                            FilterChip(
                                selected = telemetry.model == model,
                                onClick = { onSelectModel(model.name) },
                                label = { Text(model.label, fontSize = 11.sp) }
                            )
                        }
                    }

                    ScientificActionGroup("smart_scope_endpoints", minimumInlineWidth = 300.dp) { field ->
                        OutlinedTextField(
                            value = ipInput,
                            onValueChange = { ipInput = it },
                            label = { Text("IP LAN") },
                            singleLine = true,
                            modifier = field.testTag("smart_scope_ip")
                        )
                        OutlinedTextField(
                            value = portInput,
                            onValueChange = { portInput = it },
                            label = { Text("Port") },
                            singleLine = true,
                            modifier = field.testTag("smart_scope_port")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!telemetry.isConnected) {
                            val smartScopeContext = androidx.compose.ui.platform.LocalContext.current
                            val parsedPort = portInput.toIntOrNull()?.takeIf { it in 1..65535 }
                            Button(
                                onClick = {
                                    if (ipInput.isBlank() || parsedPort == null) {
                                        android.widget.Toast.makeText(
                                            smartScopeContext,
                                            trNow("Introdu o adresă IP validă și un port (1–65535)."),
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        onConnect(telemetry.model.name, ipInput.trim(), parsedPort)
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = AccentCyan)
                            ) {
                                Text("Conectează Telescop", color = Color.Black, fontWeight = FontWeight.Bold)
                            }
                        } else {
                            OutlinedButton(
                                onClick = onDisconnect,
                                modifier = Modifier.weight(1f),
                                border = BorderStroke(1.dp, AccentRed)
                            ) {
                                Text("Deconectează", color = AccentRed)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AssistChip(
                            onClick = { runCatching { uriHandler.openUri("https://ascom-standards.org/Developer/Alpaca.htm") } },
                            label = { Text("ASCOM Alpaca API", color = AccentCyan, fontSize = 11.sp) },
                            leadingIcon = { Icon(Icons.Default.OpenInNew, contentDescription = tr("ASCOM"), tint = AccentCyan, modifier = Modifier.size(14.dp)) }
                        )
                        AssistChip(
                            onClick = onOpenVisionEngine,
                            label = { Text("Vision Engine", color = AccentGreen, fontSize = 11.sp) }
                        )
                        AssistChip(
                            onClick = onOpenTelescopeControl,
                            label = { Text("Montură USB/WiFi", color = AccentAmber, fontSize = 11.sp) }
                        )
                    }
                }
            }
        }

        // 2. Telemetry & Capture Sequence
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, DarkBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("TELEMETRIE ȘI ACHIZIȚIE FITS", style = MaterialTheme.typography.labelMedium, color = AccentAmber, fontWeight = FontWeight.Bold)
                    val (commandedLine, measuredLine) = formatSmartScopeCoordinates(telemetry)
                    Text(
                        commandedLine,
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        measuredLine,
                        color = TextPrimary,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { onStartSequence(10.0, 60, "Luminance") },
                            enabled = telemetry.isConnected && !telemetry.isStacking,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentGreen)
                        ) {
                            Text("Start 60×10s", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onStopSequence,
                            enabled = telemetry.isStacking,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Stop Achiziție", color = AccentAmber)
                        }
                    }
                }
            }
        }

        // 3. Real Transit Targets for Quick Slew
        if (transits.isNotEmpty()) {
            item {
                Text("ȚINTE DE TRANZIT DISPONIBILE PENTRU GoTo (${transits.size})", style = MaterialTheme.typography.labelMedium, color = AccentCyan, fontWeight = FontWeight.Bold)
            }
            items(transits.take(6)) { t ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    border = BorderStroke(1.dp, DarkBorder)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(t.candidateName, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            Text("RA ${t.rightAscension} • Dec ${t.declination} • Mag ${t.apparentVisualMag}", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(onClick = { onSlewTarget(t.candidateName) }) {
                            Text("GoTo", color = AccentCyan, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        if (telemetry.liveLog.isNotEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A)), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("JURNAL TELESCOP", color = AccentCyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        telemetry.liveLog.takeLast(6).forEach { line ->
                            Text("> $line", color = TextSecondary, style = MaterialTheme.typography.labelSmall, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }
    }
}

/**
 * SYN-498: Keep commanded target coordinates strictly separate from measured mount telemetry
 * so unread RA/Dec never silently displays commanded target coordinates as live mount position.
 */
internal fun formatSmartScopeCoordinates(telemetry: SmartTelescopeTelemetry): Pair<String, String> {
    val commanded = "Țintă comandată: ${telemetry.targetName ?: "Neselectată"} • RA ${telemetry.targetRa ?: "N/A"} • Dec ${telemetry.targetDec ?: "N/A"}"
    val measuredRa = telemetry.currentRaHours?.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.4fh", it) } ?: "N/A (necitit)"
    val measuredDec = telemetry.currentDecDegrees?.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%+.2f°", it) } ?: "N/A (necitit)"
    val measured = "Poziție montură măsurată: RA $measuredRa • Dec $measuredDec"
    return commanded to measured
}
