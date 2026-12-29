package com.synthesis.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import com.synthesis.R
import com.synthesis.ui.i18n.LocalAppLanguage
import com.synthesis.ui.i18n.localizedAppContext
import com.synthesis.ui.components.ScientificResultHeading
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synthesis.domain.model.exoplanet.PlatoAsteroseismicResult
import com.synthesis.ui.theme.*
import java.util.Locale

@Composable
fun PlatoAsteroseismologyView(
    targets: List<PlatoAsteroseismicResult>
) {
    val language = LocalAppLanguage.current
    val context = LocalContext.current
    val localized = androidx.compose.runtime.remember(context, language) { localizedAppContext(context) }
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
                    Text(
                        "Asteroseismology",
                        modifier = Modifier.fillMaxWidth().testTag("plato_panel_title"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.GraphicEq, contentDescription = null, tint = AccentCyan)
                        Text("Kepler & TESS", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "Calculează masa, raza, densitatea și vârsta stelară folosind relațiile de scalare asteroseismică (p-modes: ν_max și Δν) aplicate strict pe observabile reale publicate din arhivele active NASA Kepler și TESS.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }

        items(targets) { result ->
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF2A2E3D))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    ScientificResultHeading("plato_result_heading", title = { titleModifier ->
                            Column(modifier = titleModifier) {
                                Text(result.starName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                                Text("TIC ${result.ticId} | T_eff: ${result.teffK.toInt()} K | [Fe/H]: ${result.metallicityFeH}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                    }, badge = {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (result.isOldEnoughForLife) AccentGreen.copy(alpha = 0.2f) else AccentAmber.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    if (result.isOldEnoughForLife) "PROXY PESTE PRAGUL DE SCENARIU" else "PRAG DE SCENARIU NEATINS",
                                    color = if (result.isOldEnoughForLife) AccentGreen else AccentAmber,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                    })

                    Spacer(modifier = Modifier.height(12.dp))

                    // Asteroseismic Frequencies Grid
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Frecvență ν_max", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontSize = 9.sp)
                            Text("${String.format(Locale.US, "%.1f", result.nuMaxMicroHz)} µHz", color = AccentCyan, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Separare Δν", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontSize = 9.sp)
                            Text("${String.format(Locale.US, "%.2f", result.deltaNuMicroHz)} µHz", color = AccentCyan, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Densitate medie", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontSize = 9.sp)
                            Text("${String.format(Locale.US, "%.3f", result.meanStellarDensitySun)} ρ_☉", color = AccentAmber, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Solved Properties
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Masă Stelară M*:", style = MaterialTheme.typography.bodySmall, color = TextSecondary, fontSize = 9.sp)
                            Text("${String.format(Locale.US, "%.3f", result.stellarMassSun)} M_☉", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Rază Stelară R*:", style = MaterialTheme.typography.bodySmall, color = TextSecondary, fontSize = 9.sp)
                            Text("${String.format(Locale.US, "%.3f", result.stellarRadiusSun)} R_☉", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Gravitație log(g):", style = MaterialTheme.typography.bodySmall, color = TextSecondary, fontSize = 9.sp)
                            Text("${String.format(Locale.US, "%.2f", result.surfaceGravityLogG)} cgs", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Age & Planetary Precision Card
                    Surface(
                        color = Color(0xFF141923),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            ScientificResultHeading("plato_age_heading", title = { captionModifier ->
                                val age = result.stellarAgeGyr
                                Text(
                                    modifier = captionModifier,
                                    text = age?.let { localized.getString(R.string.plato_age_proxy_value, it) }
                                        ?: localized.getString(R.string.plato_age_proxy_unavailable),
                                    color = if (age == null) AccentAmber else AccentGreen,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }, badge = {
                                Text("Durată estimată a secvenței principale: ${String.format(Locale.US, "%.1f", result.mainSequenceLifetimeGyr)} Gyr", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                            })
                            Spacer(modifier = Modifier.height(8.dp))
                            ScientificResultHeading("plato_radius_heading", title = { captionModifier ->
                                Text(modifier = captionModifier, text = "Rază Planetă: ${String.format(Locale.US, "%.2f", result.planetRadiusEarth)} R⊕", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            }, badge = {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = if (result.isUncertaintyNominalScenario) AccentAmber.copy(alpha = 0.2f) else AccentCyan.copy(alpha = 0.2f)
                                ) {
                                    Text(
                                        formatAsteroseismicUncertaintyBadge(result),
                                        color = if (result.isUncertaintyNominalScenario) AccentAmber else AccentCyan,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            })
                            if (result.uncertaintyProvenanceNote.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(result.uncertaintyProvenanceNote, color = TextSecondary, fontSize = 10.sp)
                            }
                            if (result.literatureProvenance.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(result.literatureProvenance, color = AccentCyan.copy(alpha = 0.85f), fontSize = 10.sp)
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(result.habitabilityVerdict, color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(result.asteroseismicMethodSummary, color = TextSecondary, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 10.sp))
                }
            }
        }
    }
}

internal fun formatAsteroseismicUncertaintyBadge(result: PlatoAsteroseismicResult): String {
    val pct = String.format(Locale.US, "%.2f", result.planetRadiusErrorPercent)
    return if (result.isUncertaintyNominalScenario) {
        "±$pct% (SCENARIU PLATO)"
    } else {
        "±$pct% (ERORI PROPAGATE)"
    }
}
