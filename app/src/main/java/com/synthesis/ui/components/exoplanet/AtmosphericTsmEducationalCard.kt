package com.synthesis.ui.components.exoplanet

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synthesis.ui.theme.*

/**
 * Educational Card explaining Kempton et al. (2018) Transmission Spectroscopy Metric (TSM)
 * and Emission Spectroscopy Metric (ESM) for JWST and Ariel space telescopes.
 */
@Composable
fun AtmosphericTsmEducationalCard(
    modifier: Modifier = Modifier
) {
    var isExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, AccentMagenta.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header with toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { isExpanded = !isExpanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(AccentMagenta.copy(alpha = 0.15f), RoundedCornerShape(8.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Biotech,
                            contentDescription = null,
                            tint = AccentMagenta,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "GHID ȘTIINȚIFIC: CUM FUNCȚIONEAZĂ TSM?",
                            style = MaterialTheme.typography.titleSmall,
                            color = AccentMagenta,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Metrica Kempton et al. (2018) pentru James Webb (JWST)",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
                IconButton(onClick = { isExpanded = !isExpanded }) {
                    Icon(
                        imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = tr(if (isExpanded) "Restrânge" else "Extinde"),
                        tint = AccentMagenta
                    )
                }
            }

            // Summary teaser
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Telescopul Spațial James Webb costă peste 10 miliarde de dolari, iar timpul său de observare este cea mai scumpă resursă din astrofizică. TSM măsoară exact care exoplanete oferă cel mai puternic semnal spectral pentru detectarea apei (H₂O), metanului (CH₄) și dioxidului de carbon (CO₂) în cel mai mic număr de tranzite.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                lineHeight = 18.sp
            )

            AnimatedVisibility(
                visible = isExpanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Divider(color = DarkBorder)

                    // Formula Box
                    Surface(
                        color = Color(0xFF140D1D),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, AccentMagenta.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "FORMULA MATEMATICĂ OFICIALĂ (Kempton et al. 2018):",
                                style = MaterialTheme.typography.labelMedium,
                                color = AccentMagenta,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "TSM = C × [ (Rp³ × Teq) / (Mp × R*² × 10^(m_J / 5)) ]",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = Color.White
                            )
                        }
                    }

                    // Breakdown of components
                    Text(
                        text = "DE CE ARATĂ FORMULA AȘA? (ANATOMIA FIZICĂ):",
                        style = MaterialTheme.typography.labelLarge,
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold
                    )

                    TsmFormulaTerm(
                        term = "Rp³ (Raza planetei la cub)",
                        role = "Numărător",
                        explanation = "Aria inelului de atmosferă prin care trece lumina este 2π·Rp·5H. Deoarece înălțimea de scară H depinde de 1/g ∝ Rp²/Mp, multiplicarea Rp × Rp² produce Rp³. Planetele mai mari oferă o „fereastră” de filtrare atmosferică proporțional uriașă."
                    )

                    TsmFormulaTerm(
                        term = "Teq (Temperatura de echilibru)",
                        role = "Numărător",
                        explanation = "Căldura umflă atmosfera. O atmosferă mai fierbinte are o înălțime de scară H mai mare (gazul este mai rarefiat și mai extins în spațiu), lăsând mai multă lumină stelară să o traverseze."
                    )

                    TsmFormulaTerm(
                        term = "Mp (Masa planetei)",
                        role = "Numitor",
                        explanation = "Masa mare generează o gravitație puternică la suprafață. Gravitația mare strivește atmosfera spre sol, transformând-o într-un strat extrem de subțire și greu de detectat la tranzit."
                    )

                    TsmFormulaTerm(
                        term = "R*² (Aria stelei gazdă)",
                        role = "Numitor",
                        explanation = "O stea uriașă diluează semnalul de tranzit. Piticele roșii (stele M mici, ex. TRAPPIST-1 sau TOI-700) au o suprafață minusculă, făcând ca atmosfera planetei să ocupe o fracțiune mult mai mare din lumina totală (TSM crește spectaculos)."
                    )

                    TsmFormulaTerm(
                        term = "10^(m_J / 5) = 10^(0.2·m_J) (Scalarea cu magnitudinea J)",
                        role = "Numitor (∝ 1/√Flux ≈ 1/SNR)",
                        explanation = "m_J este magnitudinea în banda infraroșie J (1.25 µm). Fluxul fotonic relativ scalează ca 10^(-0.4·m_J) (Δm = 5 mag ⇒ flux de 100×), iar raportul semnal-zgomot în regim limitat de fotoni (SNR ∝ √Flux) scalează ca 10^(-0.2·m_J) = 1 / 10^(m_J / 5) (Δm = 5 mag ⇒ factor SNR de 10×)."
                    )

                    TsmFormulaTerm(
                        term = "Factorul de scară C",
                        role = "Factor empiric",
                        explanation = "Ajustat după compoziția atmosferică tipică: Terestre (<1.5 R⊕) au C = 0.19 (atmosfere grele de CO₂/N₂), în timp ce Sub-Neptunienii (1.5–4 R⊕) au C ≈ 1.26–1.28 (anvelope bogate în H₂/He ușor)."
                    )

                    Divider(color = DarkBorder)

                    // Tier explanation
                    Text(
                        text = "PRAGURI DE SCREENING Kempton et al. (2018) & CLASIFICARE INTERNĂ:",
                        style = MaterialTheme.typography.labelLarge,
                        color = AccentAmber,
                        fontWeight = FontWeight.Bold
                    )

                    TsmTierExplainer(
                        tier = "★ TIER 1 TERRESTRIAL (Rp < 1.5 R⊕, TSM > 10)",
                        color = AccentGreen,
                        description = "Prag de selecție Kempton et al. (2018) Tabel 1 specific planetelor terestre (C = 0.190). Evaluarea timpului de expunere necesită JWST ETC/PandExo."
                    )

                    TsmTierExplainer(
                        tier = "★ TIER 1 GOLD (1.5 ≤ Rp < 10 R⊕, TSM > 90)",
                        color = AccentMagenta,
                        description = "Prag de screening Kempton et al. (2018) pentru sub-Neptuni și sub-Jovieni; în afara eșantionului Rp ≥ 10 nu se aplică pragul (C = 1.26 / 1.28 / 1.15). Numărul real de tranzite JWST depinde de nori și zgomot (verificați cu ETC/PandExo)."
                    )

                    TsmTierExplainer(
                        tier = "TIER 2 SILVER (45 ≤ TSM ≤ 90; 1.5 ≤ Rp < 10)",
                        color = AccentCyan,
                        description = "Clasificare internă de triaj inițial; bugetul exact de tranzite necesită modelare instrumentală dedicată (ETC/PandExo)."
                    )

                    TsmTierExplainer(
                        tier = "TIER 3 BRONZE (15 ≤ TSM < 45; 1.5 ≤ Rp < 10)",
                        color = AccentAmber,
                        description = "Clasificare internă moderată de screening; fezabilitatea observațională trebuie verificată cu simulatorul oficial JWST ETC."
                    )

                    TsmTierExplainer(
                        tier = "SUB-PRAG (TSM < 15, sau ≤ 10 dacă Rp < 1.5 R⊕)",
                        color = TextSecondary,
                        description = "Indice TSM de ordinul I scăzut (atmosferă compactă sau stea slabă); nefavorabil fără campanii extinse validate ETC."
                    )

                    Divider(color = DarkBorder)

                    // Difference between TSM and ESM
                    Text(
                        text = "CARE ESTE DIFERENȚA ÎNTRE TSM ȘI ESM?",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "• TSM (Transmission Spectroscopy Metric): Metrică predictivă de screening (nu observație măsurată) care estimează raportul semnal-zgomot așteptat în tranzitul primar pentru absorbția atmosferică.\n" +
                                "• ESM (Emission Spectroscopy Metric): Metrică predictivă de screening (nu observație măsurată) care estimează raportul semnal-zgomot așteptat la eclipsa secundară în infraroșu mediu (~7.5 µm, MIRI), din temperatura de zi modelată 1.10·Teq.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        lineHeight = 18.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun TsmFormulaTerm(
    term: String,
    role: String,
    explanation: String
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = term,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.width(6.dp))
            Surface(
                color = AccentCyan.copy(alpha = 0.15f),
                shape = RoundedCornerShape(4.dp)
            ) {
                Text(
                    text = role,
                    style = MaterialTheme.typography.labelSmall,
                    color = AccentCyan,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = explanation,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            lineHeight = 16.sp
        )
    }
}

@Composable
private fun TsmTierExplainer(
    tier: String,
    color: Color,
    description: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 4.dp)
                .size(8.dp)
                .background(color, RoundedCornerShape(4.dp))
        )
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = tier,
                style = MaterialTheme.typography.labelMedium,
                color = color,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
                lineHeight = 16.sp
            )
        }
    }
}
