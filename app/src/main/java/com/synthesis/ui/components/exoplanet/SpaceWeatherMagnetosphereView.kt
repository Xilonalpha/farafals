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
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.components.ScientificMetricGrid
import com.synthesis.ui.components.ScientificMetricContent
import com.synthesis.ui.i18n.tr
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synthesis.domain.model.exoplanet.MagnetosphereShieldingResult
import com.synthesis.domain.model.exoplanet.ShieldingVerdict
import com.synthesis.ui.theme.*
import com.synthesis.viewmodel.exoplanet.LiveNoaaSpaceWeatherState
import java.util.Locale

@Composable
fun SpaceWeatherMagnetosphereView(
    modifier: Modifier = Modifier,
    assessments: List<MagnetosphereShieldingResult> = emptyList(),
    liveSwpc: LiveNoaaSpaceWeatherState = LiveNoaaSpaceWeatherState(),
) {
    val uriHandler = LocalUriHandler.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Live Solar & Space Weather Card (NOAA SWPC + NASA DONKI)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.55f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.WbSunny, contentDescription = null, tint = AccentAmber)
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                "TELEMETRIE SOLARĂ LIVE (NOAA SWPC)",
                                style = MaterialTheme.typography.titleSmall,
                                color = AccentAmber,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                liveSwpc.statusLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    ScientificMetricGrid("noaa_solar_metrics", count = 3) { index, cell, compact ->
                        when (index) {
                            0 -> Surface(color = Color(0xFF0F172A), shape = RoundedCornerShape(8.dp), modifier = cell) {
                                ScientificMetricContent(compact, Modifier.padding(8.dp)) {
                                    Text("INDICE Kp", color = TextSecondary, fontSize = 9.sp)
                                    Text(
                                        liveSwpc.kpIndex?.let { String.format(Locale.US, "%.1f", it) } ?: "N/A",
                                        color = AccentCyan,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                }
                            }
                            1 -> Surface(color = Color(0xFF0F172A), shape = RoundedCornerShape(8.dp), modifier = cell) {
                                ScientificMetricContent(compact, Modifier.padding(8.dp)) {
                                    Text("VÂNT SOLAR", color = TextSecondary, fontSize = 9.sp)
                                    Text(
                                        liveSwpc.solarWindSpeedKms?.let { "${it.toInt()} km/s" } ?: "N/A",
                                        color = AccentGreen,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                }
                            }
                            else -> Surface(color = Color(0xFF0F172A), shape = RoundedCornerShape(8.dp), modifier = cell) {
                                ScientificMetricContent(compact, Modifier.padding(8.dp)) {
                                    Text("FLUX X GOES", color = TextSecondary, fontSize = 9.sp)
                                    Text(
                                        liveSwpc.goesXrayFluxWm2 ?: "N/A",
                                        color = AccentAmber,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "Buletine listate NOAA SWPC: ${liveSwpc.bulletinCount ?: "N/A"}",
                        color = if ((liveSwpc.bulletinCount ?: 0) > 0) AccentAmber else TextSecondary,
                        style = MaterialTheme.typography.labelSmall
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AssistChip(
                            onClick = { runCatching { uriHandler.openUri("https://www.swpc.noaa.gov/") } },
                            label = { Text("NOAA SWPC Portal", color = AccentAmber, fontSize = 11.sp) },
                            leadingIcon = { Icon(Icons.Default.OpenInNew, contentDescription = tr("NOAA SWPC"), tint = AccentAmber, modifier = Modifier.size(14.dp)) }
                        )
                        AssistChip(
                            onClick = { runCatching { uriHandler.openUri("https://kauai.ccmc.gsfc.nasa.gov/DONKI/") } },
                            label = { Text("NASA CCMC DONKI", color = AccentCyan, fontSize = 11.sp) },
                            leadingIcon = { Icon(Icons.Default.OpenInNew, contentDescription = tr("NASA DONKI"), tint = AccentCyan, modifier = Modifier.size(14.dp)) }
                        )
                    }
                }
            }
        }

        // 2. Magnetospheric Shielding Assessments for M-Dwarf Exoplanets
        item {
            Text(
                "REZILIENȚA MAGNETOSFERELOR EXOPLANETARE (${assessments.size})",
                style = MaterialTheme.typography.titleSmall,
                color = AccentCyan,
                fontWeight = FontWeight.Bold
            )
        }

        items(assessments) { res ->
            val verdictColor = when (res.shieldingVerdict) {
                ShieldingVerdict.MODELED_LOW_EROSION_RISK -> AccentGreen
                ShieldingVerdict.CRITICAL_STRIPPING_WARNING -> AccentAmber
                ShieldingVerdict.MODELED_SEVERE_EROSION_RISK -> AccentRed
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, verdictColor.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Default.Shield, contentDescription = null, tint = verdictColor, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Column {
                                Text(res.planetName, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                Text("${res.hostStar} • a=${res.semiMajorAxisAu} AU", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Surface(color = verdictColor.copy(alpha = 0.18f), shape = RoundedCornerShape(6.dp)) {
                            Text(
                                res.exteriorMagnetopauseRp?.let { String.format(Locale.US, "R_mp=%.2f Rp", it) } ?: "R_mp: N/A",
                                color = verdictColor,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(res.shieldingVerdict.title, color = verdictColor, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF0F172A), RoundedCornerShape(8.dp))
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("B_surf", color = TextSecondary, fontSize = 9.sp)
                            Text("${String.format(Locale.US, "%.2f", res.surfaceMagneticFieldGauss)} G", color = AccentCyan, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("P_ram Vânt", color = TextSecondary, fontSize = 9.sp)
                            Text("${String.format(Locale.US, "%.1f", res.solarWindRamPressureNanoPa)} nPa", color = AccentAmber, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Flux XUV", color = TextSecondary, fontSize = 9.sp)
                            Text("${res.stellarXuvFluxEarthUnits.toInt()}× S⊕", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    listOf(res.spaceWeatherAnalysis, res.scenarioInputValues, res.assumedScenarioInputsNote,
                        res.modelAssumptionsNote, res.interpretationLimit).forEach { note ->
                        Text(note, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
