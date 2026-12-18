package com.synthesis.ui.components.terra

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synthesis.domain.model.terra.*
import com.synthesis.ui.theme.*
import kotlin.math.roundToInt

@Composable
fun AntarcticaSubglacialDashboard(
    modifier: Modifier = Modifier,
    subglacialLakes: List<AntarcticSubglacialLake> = emptyList(),
    selectedLake: AntarcticSubglacialLake? = null,
    bedrockFeatures: List<AntarcticBedrockFeature> = emptyList(),
    selectedFeature: AntarcticBedrockFeature? = null,
    polarAltimetry: PolarAltimetryState? = null,
    iceMeltFraction: Float = 0f,
    isostaticRebound: IsostaticReboundSimulation? = null,
    onSelectLake: (AntarcticSubglacialLake?) -> Unit = {},
    onSelectFeature: (AntarcticBedrockFeature?) -> Unit = {},
    onIceMeltChange: (Float) -> Unit = {},
) {
    val uriHandler = LocalUriHandler.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Satellite Altimetry Header & Official Archives
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    "ANTARCTICA SUBGLACIARĂ • BEDMACHINE & ICESat-2",
                    style = MaterialTheme.typography.titleSmall,
                    color = AccentCyan,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                if (polarAltimetry != null) {
                    Text(
                        "${polarAltimetry.activeMission} • ${polarAltimetry.sensorType}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "VALORI DE REFERINȚĂ ISTORICE (NU TELEMETRIE LIVE) • Repetiție: ${polarAltimetry.pulseRepetitionRateHz}",
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentAmber,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 9.5.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(color = Color(0xFF0F172A), shape = RoundedCornerShape(8.dp), modifier = Modifier.weight(1f)) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text("VOLUM (REF.)", color = TextSecondary, fontSize = 9.sp)
                                Text(
                                    "${String.format(java.util.Locale.US, "%.1f", polarAltimetry.totalIceVolumeKm3 / 1_000_000.0)}M km³",
                                    color = AccentCyan,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                        Surface(color = Color(0xFF0F172A), shape = RoundedCornerShape(8.dp), modifier = Modifier.weight(1f)) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text("BILANȚ (IMBIE)", color = TextSecondary, fontSize = 9.sp)
                                Text("${polarAltimetry.annualIceMassBalanceGtYear.toInt()} Gt/an", color = AccentRed, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        Surface(color = Color(0xFF0F172A), shape = RoundedCornerShape(8.dp), modifier = Modifier.weight(1f)) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text("SLE (REF.)", color = TextSecondary, fontSize = 9.sp)
                                Text("+${polarAltimetry.seaLevelEquivalentTotalMeters} m", color = AccentAmber, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        polarAltimetry.referenceEpochAndSources,
                        color = TextSecondary,
                        fontSize = 9.5.sp
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val links = listOf(
                        "NASA ICESat-2" to "https://icesat-2.gsfc.nasa.gov/",
                        "BAS Bedmap" to "https://www.bas.ac.uk/project/bedmap/",
                        "NSIDC BedMachine" to "https://nsidc.org/data/nsidc-0756"
                    )
                    links.forEach { (label, url) ->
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

        // 2. Subglacial Lakes Catalog
        if (subglacialLakes.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, DarkBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        "LACURI SUBGLACIARE IZOLATE (${subglacialLakes.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = AccentGreen,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        subglacialLakes.forEach { lake ->
                            val isSelected = selectedLake?.id == lake.id
                            FilterChip(
                                selected = isSelected,
                                onClick = { onSelectLake(lake) },
                                label = { Text(lake.name, fontSize = 11.sp) }
                            )
                        }
                    }
                    selectedLake?.let { lake ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Column(
                            modifier = Modifier.fillMaxWidth().background(Color(0xFF0F172A), RoundedCornerShape(8.dp)).padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("${lake.name} • ${lake.region}", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                            Text("Grosime gheață: ${lake.iceThicknessMeters} m • Presiune: ${lake.pressureAtmospheres} atm • Izolare: ${lake.isolationAgeYears}", color = AccentCyan, style = MaterialTheme.typography.labelSmall)
                            Text(lake.extremaType, color = AccentGreen, style = MaterialTheme.typography.bodySmall)
                            Text(lake.scientificSignificance, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        // 3. Subglacial Bedrock Features
        if (bedrockFeatures.isNotEmpty()) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, DarkBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        "RELIEF CONTINENTAL ÎNGROPAT (${bedrockFeatures.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = AccentAmber,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        bedrockFeatures.forEach { feat ->
                            val isSelected = selectedFeature?.id == feat.id
                            FilterChip(
                                selected = isSelected,
                                onClick = { onSelectFeature(feat) },
                                label = { Text(feat.name.take(24), fontSize = 11.sp) }
                            )
                        }
                    }
                    selectedFeature?.let { feat ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Column(
                            modifier = Modifier.fillMaxWidth().background(Color(0xFF0F172A), RoundedCornerShape(8.dp)).padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("${feat.name} (${feat.type})", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                            Text("Altitudine rocă: ${feat.bedrockElevationMeters} m • Acoperire gheață: ${feat.iceCoverThicknessMeters} m • Metodă: ${feat.discoveryMethod}", color = AccentAmber, style = MaterialTheme.typography.labelSmall)
                            Text(feat.description, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        // 4. Deterministic Isostatic Rebound Calculator
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.4f))
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    "SIMULATOR IZOSTAZIE CRUSTALĂ (ρ_ice / ρ_mantle ≈ 0.278)",
                    style = MaterialTheme.typography.labelMedium,
                    color = AccentCyan,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Fracție topire calotă antarctică: ${(iceMeltFraction * 100).roundToInt()}%",
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold
                )
                Slider(
                    value = iceMeltFraction.coerceIn(0f, 1f),
                    onValueChange = onIceMeltChange,
                    valueRange = 0f..1f
                )
                isostaticRebound?.let { reb ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Ridicare crustală: +${reb.crustalReboundMaxMeters} m", color = AccentGreen, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        Text("Nivel mări: +${reb.globalSeaLevelRiseMeters} m", color = AccentAmber, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
