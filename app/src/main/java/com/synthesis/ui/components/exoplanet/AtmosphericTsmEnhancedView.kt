@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.synthesis.ui.components.exoplanet

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synthesis.domain.model.exoplanet.AtmosphericCharacterizationScore
import com.synthesis.ui.theme.*
import com.synthesis.viewmodel.exoplanet.TsmDataSource
import com.synthesis.viewmodel.exoplanet.TsmTierFilter
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AtmosphericTsmEnhancedView(
    scores: List<AtmosphericCharacterizationScore>,
    selectedSource: TsmDataSource,
    onSelectSource: (TsmDataSource) -> Unit,
    tierFilter: TsmTierFilter,
    onSelectTierFilter: (TsmTierFilter) -> Unit,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    isLoadingLive: Boolean,
    liveError: String?,
    onRefreshLive: () -> Unit,
    onOpenSimulator: () -> Unit,
    onSaveTarget: (AtmosphericCharacterizationScore) -> Unit
) {
    // Filter and search
    val filteredScores = remember(scores, tierFilter, searchQuery) {
        scores.filter { score ->
            val tsmFinite = score.isInputValid && score.tsmScore.isFinite()
            val matchesTier = when (tierFilter) {
                TsmTierFilter.ALL -> true
                TsmTierFilter.TIER_1_GOLD -> tsmFinite && score.tsmScore >= 90.0
                TsmTierFilter.TIER_2_SILVER -> tsmFinite && score.tsmScore >= 45.0 && score.tsmScore < 90.0
                TsmTierFilter.TIER_3_BRONZE -> tsmFinite && score.tsmScore >= 20.0 && score.tsmScore < 45.0
            }
            val matchesQuery = if (searchQuery.isBlank()) true else {
                score.candidateName.contains(searchQuery, ignoreCase = true) ||
                        score.ticId.contains(searchQuery, ignoreCase = true)
            }
            matchesTier && matchesQuery
        }
    }

    val compact = LocalDensity.current.fontScale <= 1.15f
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = if (compact) 12.dp else 16.dp, vertical = if (compact) 8.dp else 12.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 14.dp)
    ) {
        // 1. Educational scientific guide card
        item {
            AtmosphericTsmEducationalCard()
        }

        // 2. Data source toggle and sync actions
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, DarkBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SURSA DE DATE & ARHIVĂ",
                            style = MaterialTheme.typography.labelMedium,
                            color = AccentCyan,
                            fontWeight = FontWeight.Bold
                        )
                        if (isLoadingLive) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = AccentCyan,
                                    strokeWidth = 2.dp
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    "Descărcare TAP...",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AccentCyan
                                )
                            }
                        } else {
                            IconButton(
                                onClick = onRefreshLive
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = tr("Reîmprospătează datele live"),
                                    tint = AccentCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Wrap whole labels rather than clipping the final option.
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TsmDataSource.values().forEach { src ->
                            FilterChip(
                                selected = selectedSource == src,
                                onClick = { onSelectSource(src) },
                                label = {
                                    Text(
                                        text = when (src) {
                                            TsmDataSource.CURATED -> "Exemple locale"
                                            TsmDataSource.LIVE_NASA_ARCHIVE -> "NASA Archive TAP"
                                            TsmDataSource.LIVE_TESS_TOI -> "TESS TOI Live"
                                        },
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                leadingIcon = if (selectedSource == src) {
                                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                                } else null,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AccentCyan.copy(alpha = 0.2f),
                                    selectedLabelColor = AccentCyan
                                )
                            )
                        }
                    }

                    if (liveError != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = liveError,
                            color = AccentAmber,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Simulator button
                    Button(
                        onClick = onOpenSimulator,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentMagenta),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Calculate, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("SIMULEAZĂ / CALCULEAZĂ TSM PERSONALIZAT", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        // 3. Search and tier filters
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Caută după planetă sau TIC ID...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary) },
                    trailingIcon = if (searchQuery.isNotEmpty()) {
                        {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(Icons.Default.Close, contentDescription = tr("Șterge"), tint = TextSecondary)
                            }
                        }
                    } else null,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = DarkBorder
                    ),
                    shape = RoundedCornerShape(8.dp)
                )

                // Tier options can wrap independently of their label language.
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TsmTierFilter.values().forEach { filter ->
                        FilterChip(
                            selected = tierFilter == filter,
                            onClick = { onSelectTierFilter(filter) },
                            label = { Text(filter.label, style = MaterialTheme.typography.labelSmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentMagenta.copy(alpha = 0.2f),
                                selectedLabelColor = AccentMagenta
                            )
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Rezultate: ${filteredScores.size} planete analizate",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Text(
                        text = "Ordonare: TSM Descrescător",
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentCyan
                    )
                }
            }
        }

        // 4. Planet list items
        if (filteredScores.isEmpty() && !isLoadingLive) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(if (compact) 14.dp else 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Default.SearchOff, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(36.dp))
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Niciun corp ceresc găsit pentru filtrul selectat",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White
                        )
                        Text(
                            text = "Încearcă să schimbi filtrul de Tier sau reîmprospătează datele live din NASA Archive.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        } else {
            items(filteredScores, key = { it.candidateName + it.ticId }) { score ->
                AtmosphericTsmCard(
                    score = score,
                    onSave = { onSaveTarget(score) }
                )
            }
        }
    }
}

@Composable
fun AtmosphericTsmCard(
    score: AtmosphericCharacterizationScore,
    onSave: () -> Unit
) {
    var isExpanded by remember { mutableStateOf(false) }

    val isValidTsm = score.isInputValid && score.tsmScore.isFinite()
    val tierLabel = resolveTsmTierLabel(score)
    val tierColor = when {
        !isValidTsm -> AccentRed
        tierLabel.startsWith("TIER 1") -> AccentMagenta
        tierLabel.startsWith("TIER 2") -> AccentCyan
        tierLabel.startsWith("TIER 3") -> AccentAmber
        else -> TextSecondary
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.dp,
            when {
                !isValidTsm -> AccentRed.copy(alpha = 0.7f)
                tierLabel.startsWith("TIER 1") -> tierColor
                else -> DarkBorder
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { isExpanded = !isExpanded }
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = score.candidateName,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "TIC ${score.ticId} • J = ${formatFiniteDecimal(score.jMagnitude, 2)} mag • Teq = ${formatFiniteRoundedInt(score.equilibriumTempK, " K")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }

                Surface(
                    color = tierColor.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, tierColor.copy(alpha = 0.5f))
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = formatTsmScoreBadge(score),
                            color = tierColor,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = tierLabel,
                            color = tierColor,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 9.sp
                        )
                    }
                }
            }

            if (!score.isInputValid && !score.validationError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    color = AccentRed.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = score.validationError,
                        color = AccentRed,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Primary metrics
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TsmMetricChip("Rază Planetă", formatFiniteDecimal(score.planetRadiusEarth, 2, " R⊕"), modifier = Modifier.weight(1f))
                TsmMetricChip("Înălțime Scară H", formatFiniteRoundedInt(score.atmosphericScaleHeightKm, " km"), highlightColor = AccentCyan, modifier = Modifier.weight(1f))
                TsmMetricChip("Semnal Tranzit", formatFiniteRoundedInt(score.transitFeatureAmplitudePpm, " ppm"), modifier = Modifier.weight(1f))
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = score.jwstRecommendation,
                style = MaterialTheme.typography.bodySmall,
                color = tierColor,
                fontWeight = FontWeight.Medium
            )

            if (!score.massProvenance.isNullOrBlank() || !score.rankingScopeNote.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                score.massProvenance?.takeIf { it.isNotBlank() }?.let { prov ->
                    Text(
                        text = "Proveniență masă: $prov",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (prov.startsWith("MASURATA")) AccentGreen else AccentAmber
                    )
                }
                score.rankingScopeNote?.takeIf { it.isNotBlank() }?.let { note ->
                    Text(
                        text = note,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
            }

            // Expandable details
            AnimatedVisibility(visible = isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Divider(color = DarkBorder)

                    Text(
                        text = "PARAMETRI DETALIAȚI PENTRU SPECTROSCOPIE JWST:",
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TsmMetricChip(
                            if (score.isMassEstimated) "Masă (Est. M-R)" else "Masă Planetă",
                            formatFiniteDecimal(score.planetMassEarth, 1, " M⊕"),
                            modifier = Modifier.weight(1f)
                        )
                        TsmMetricChip("Rază Stea", formatFiniteDecimal(score.stellarRadiusSun, 2, " R☉"), modifier = Modifier.weight(1f))
                        TsmMetricChip(
                            "Scor ESM (Emisie)",
                            score.esmScore?.takeIf { it.isFinite() }?.let { "${it.roundToInt()}" } ?: "N/A",
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TsmMetricChip(
                            "K-Band Mag",
                            score.kMagnitude?.takeIf { it.isFinite() }?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "N/A",
                            modifier = Modifier.weight(1f)
                        )
                        TsmMetricChip("Indice TSM Relativ", formatFiniteRoundedInt(score.thresholdRelativeIndex, "/100"), highlightColor = AccentMagenta, modifier = Modifier.weight(1f))
                        TsmMetricChip(
                            "Sugestie Euristică (ETC)",
                            suggestHeuristicInstrumentLabel(score.tsmScore, score.esmScore, score.planetRadiusEarth),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        OutlinedButton(
                            onClick = onSave,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentMagenta),
                            border = BorderStroke(1.dp, AccentMagenta.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("SALVEAZĂ ÎN ARHIVA DE CERCETARE", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TsmMetricChip(
    label: String,
    value: String,
    highlightColor: Color = Color.White,
    modifier: Modifier = Modifier
) {
    Surface(
        color = DarkSurfaceVariant,
        shape = RoundedCornerShape(6.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(6.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontSize = 10.sp)
            Text(value, style = MaterialTheme.typography.bodySmall, color = highlightColor, fontWeight = FontWeight.Bold)
        }
    }
}

internal fun formatFiniteRoundedInt(value: Double, suffix: String = ""): String =
    if (value.isFinite()) "${value.roundToInt()}$suffix" else "N/A"

internal fun formatFiniteDecimal(value: Double, decimals: Int = 2, suffix: String = ""): String =
    if (value.isFinite()) "${String.format(java.util.Locale.US, "%.${decimals}f", value)}$suffix" else "N/A"

internal fun formatTsmScoreBadge(score: AtmosphericCharacterizationScore): String =
    if (score.isInputValid && score.tsmScore.isFinite()) "TSM ${score.tsmScore.roundToInt()}" else "TSM N/A"

internal fun resolveTsmTierLabel(score: AtmosphericCharacterizationScore): String =
    if (!score.isInputValid) "DATE INVALIDE" else
        com.synthesis.domain.model.exoplanet.tsmScreeningTier(score.planetRadiusEarth, score.tsmScore)

/**
 * SYN-413: Heuristic JWST instrument screening suggestion based on TSM/ESM thresholds;
 * actual instrument selection requires JWST ETC/PandExo saturation, bandpass, and visibility checks.
 */
internal fun suggestHeuristicInstrumentLabel(tsmScore: Double, esmScore: Double?, radius: Double? = null): String {
    if (!tsmScore.isFinite()) return "Indisponibil (date invalide)"
    if (radius != null && (!radius.isFinite() || radius <= 0.0 || radius >= 10.0)) return "În afara domeniului TSM"
    val high = tsmScore > (if (radius != null && radius < 1.5) 10.0 else 90.0)
    val esm = esmScore?.takeIf { it.isFinite() } ?: 0.0
    return when {
        high && esm > 15.0 -> "NIRSpec/NIRISS + MIRI (verif. ETC)"
        high -> "NIRSpec/NIRISS (verif. ETC)"
        esm > 15.0 -> "MIRI LRS (verif. ETC)"
        else -> "NIRSpec (preliminar, verif. ETC)"
    }
}

