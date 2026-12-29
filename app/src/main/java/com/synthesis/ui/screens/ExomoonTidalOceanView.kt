package com.synthesis.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.synthesis.ui.components.ScientificResultHeading
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synthesis.domain.model.exoplanet.ExomoonTidalOceanResult
import com.synthesis.domain.model.exoplanet.TidalOceanRegime
import com.synthesis.ui.theme.*
import java.util.Locale

@Composable
fun ExomoonTidalOceanView(
    exomoons: List<ExomoonTidalOceanResult>
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = androidx.compose.foundation.BorderStroke(1.dp, AccentCyan)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.WaterDrop, contentDescription = null, tint = AccentCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "EXOMOON INVERSION & TIDAL OCEANS (2026)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "Scenarii teoretice de exoluni: estimăm TTV, TDV și încălzirea mareică. Defazajul de π/2 din modelul cinematic idealizat este o predicție, nu o măsurătoare. Nu confirmăm o lună sau un ocean.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }

        items(exomoons) { result ->
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF2A2E3D))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    ScientificResultHeading("exomoon_result_heading", title = { titleModifier ->
                            Column(modifier = titleModifier) {
                                Text(result.moonName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                                Text("Planetă: ${result.hostPlanet} | Stea: ${result.hostStar}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                    }, badge = {
                            val (badgeText, badgeColor) = formatTidalOceanRegimeBadge(result.oceanRegime)
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = badgeColor.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    badgeText,
                                    color = badgeColor,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                    })

                    Spacer(modifier = Modifier.height(12.dp))

                    BoxWithConstraints(
                        modifier = Modifier.fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                            .padding(10.dp)
                    ) {
                        val ttv = "${String.format(Locale.US, "%.1f", result.ttvAmplitudeSeconds)} s"
                        val tdv = "${String.format(Locale.US, "%.1f", result.tdvAmplitudeSeconds)} s"
                        val compact = maxWidth < 360.dp ||
                            androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f
                        if (compact) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ExomoonScenarioMetric("Estimare TTV", ttv)
                                ExomoonScenarioMetric("Estimare TDV", tdv)
                                ExomoonScenarioMetric("Defazaj observat", "Nemăsurat")
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ExomoonScenarioMetric("Estimare TTV", ttv, Modifier.weight(1f))
                                ExomoonScenarioMetric("Estimare TDV", tdv, Modifier.weight(1f))
                                ExomoonScenarioMetric("Defazaj observat", "Nemăsurat", Modifier.weight(1f))
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Geophysics & Tidal Ocean Card
                    Surface(
                        color = Color(0xFF141923),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Căldură Mareică:", color = TextSecondary, style = MaterialTheme.typography.bodySmall, fontSize = 11.sp)
                                Text("${String.format(Locale.US, "%.3f", result.tidalHeatFluxWattsM2)} W/m²", color = AccentAmber, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Grosime Crustă Gheață:", color = TextSecondary, style = MaterialTheme.typography.bodySmall, fontSize = 11.sp)
                                Text("${String.format(Locale.US, "%.1f", result.estimatedIceShellThicknessKm)} km", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("Volum Ocean Lichid:", color = TextSecondary, style = MaterialTheme.typography.bodySmall, fontSize = 11.sp)
                                Text("${String.format(Locale.US, "%.1f", result.oceanVolumeEarthOceans)}x Terra", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(result.astrobiologicalPotential, color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "Stabilitate sferă Hill: R_Hill = ${result.hillRadiusKm.toInt()} km | Orbită Lună: ${result.semiMajorAxisMoonKm.toInt()} km (Stabilă: ${if (result.isDynamicallyStable) "DA" else "NU"})",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ExomoonScenarioMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        Text(value, color = AccentCyan, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * SYN-412: Maps each distinct modeled TidalOceanRegime to an explicit, non-collapsing badge label
 * so magma, frozen ice, and desiccated rock regimes are never conflated under one generic label.
 */
internal fun formatTidalOceanRegimeBadge(regime: TidalOceanRegime): Pair<String, Color> = when (regime) {
    TidalOceanRegime.SUSTAINED_SUB_SURFACE_OCEAN -> "SCENARIU MODELAT: OCEAN SUBGLACIAR" to AccentGreen
    TidalOceanRegime.HYPER_VOLCANIC_MAGMA_OCEAN -> "SCENARIU MODELAT: OCEAN DE MAGMĂ" to AccentAmber
    TidalOceanRegime.FROZEN_SOLID_ICE -> "SCENARIU MODELAT: GHEAȚĂ SOLIDĂ" to AccentCyan
    TidalOceanRegime.TIDALLY_LOCKED_DRY_ROCK -> "SCENARIU MODELAT: ROCĂ USCATĂ" to TextSecondary
}

