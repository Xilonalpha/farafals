package com.synthesis.ui.components.exoplanet

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.synthesis.ui.components.ScientificResultHeading
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synthesis.domain.model.exoplanet.*
import com.synthesis.ui.theme.*
import kotlin.math.roundToInt

@Composable
fun ExtraterrestrialLifeView(
    targets: List<ExtraterrestrialTarget>,
    telescopeFeeds: List<ActiveTelescopeTelemetry>,
    liveSyncResult: LiveAstrobiologySyncResult,
    isSyncing: Boolean,
    onTriggerLiveNasaSync: () -> Unit,
    modifier: Modifier = Modifier,
    onSlewToTarget: (String) -> Unit = {},
) {
    var selectedDomain by remember { mutableStateOf(LifeDetectionDomain.ALL) }
    var selectedTargetForDetail by remember { mutableStateOf<ExtraterrestrialTarget?>(null) }
    var showColdScaleExplainer by remember { mutableStateOf(false) }

    val filteredTargets = remember(targets, selectedDomain) {
        if (selectedDomain == LifeDetectionDomain.ALL) {
            targets
        } else {
            targets.filter { it.domain == selectedDomain }
        }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("extraterrestrial_life_view")
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. HERO BANNER: REAL TELESCOPES & FLEET CONNECTIVITY
        item {
            RealTelescopeFleetHeroBanner(
                telescopeFeeds = telescopeFeeds,
                liveSyncResult = liveSyncResult,
                isSyncing = isSyncing,
                onTriggerLiveNasaSync = onTriggerLiveNasaSync,
                onSelectFeedTarget = { feed ->
                    onSlewToTarget(feed.currentTarget)
                }
            )
        }

        // 2. MARS RECENT LIFE DISCOVERY & NASA COLD CRITERIA BANNER
        item {
            MarsDiscoveryContextCard(
                onOpenColdGuide = { showColdScaleExplainer = !showColdScaleExplainer }
            )
        }

        // 2b. OPTIONAL NASA COLD SCALE DETAIL EXPLAINER
        if (showColdScaleExplainer) {
            item {
                NasaColdScaleInteractiveExplainer()
            }
        }

        // 3. LIVE NASA HABITABLE ZONE SYNC PREVIEW (Real API Data)
        if (liveSyncResult.liveQueriedExoplanets.isNotEmpty()) {
            item {
                LiveNasaHabitableZoneSection(
                    syncResult = liveSyncResult,
                    onSlewToTarget = onSlewToTarget
                )
            }
        }

        // 4. DOMAIN FILTER CHIPS
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LifeDetectionDomain.values().forEach { domain ->
                    FilterChip(
                        selected = selectedDomain == domain,
                        onClick = { selectedDomain = domain },
                        label = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(domain.icon, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(domain.title)
                            }
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentGreen.copy(alpha = 0.2f),
                            selectedLabelColor = AccentGreen
                        )
                    )
                }
            }
        }

        // 5. EXTATERRESTRIAL TARGETS LIST
        items(filteredTargets, key = { it.id }) { target ->
            ExtraterrestrialTargetCard(
                target = target,
                isExpanded = selectedTargetForDetail?.id == target.id,
                onToggleExpand = {
                    selectedTargetForDetail = if (selectedTargetForDetail?.id == target.id) null else target
                },
                onSlewToTarget = { onSlewToTarget(target.targetName) }
            )
        }

        // FOOTER SCIENTIFIC CITATION NOTICE
        item {
            val uriHandler = LocalUriHandler.current
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = BorderStroke(1.dp, DarkBorder),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Verified, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            "Proveniență și referințe: Țintele live sunt interogate din NASA Exoplanet Archive (TAP pscomppars), iar rezumatele bibliografice și curbele ilustrative indică individual sursa DOI, misiunea și nivelul COLD de confirmare. Verificați proveniența fiecărei înregistrări înainte de utilizare științifică.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val portals = listOf(
                            "NASA PDS" to "https://pds.nasa.gov/",
                            "STScI MAST" to "https://mast.stsci.edu/",
                            "NASA Exoplanet Archive" to "https://exoplanetarchive.ipac.caltech.edu/",
                            "NASA Astrobiology" to "https://astrobiology.nasa.gov/"
                        )
                        portals.forEach { (label, url) ->
                            AssistChip(
                                onClick = { runCatching { uriHandler.openUri(url) } },
                                label = { Text(label, color = AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                                leadingIcon = {
                                    Icon(Icons.Default.OpenInNew, contentDescription = tr(label), tint = AccentCyan, modifier = Modifier.size(13.dp))
                                },
                                border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.45f))
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RealTelescopeFleetHeroBanner(
    telescopeFeeds: List<ActiveTelescopeTelemetry>,
    liveSyncResult: LiveAstrobiologySyncResult,
    isSyncing: Boolean,
    onTriggerLiveNasaSync: () -> Unit,
    onSelectFeedTarget: (ActiveTelescopeTelemetry) -> Unit = {}
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            ScientificResultHeading("life_references_heading", title = { titleModifier ->
                Row(modifier = titleModifier, verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = AccentGreen.copy(alpha = 0.2f),
                        shape = CircleShape,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Biotech, contentDescription = null, tint = AccentGreen, modifier = Modifier.size(20.dp))
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            "TELESCOAPE ȘI ROVERE • REFERINȚE",
                            style = MaterialTheme.typography.labelSmall,
                            color = AccentGreen,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Căutare Activă de Viață Extraterestră",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }, badge = {
                Button(
                    onClick = onTriggerLiveNasaSync,
                    enabled = !isSyncing,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentGreen),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("live_nasa_sync_button")
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(color = Color.Black, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sincronizare...", color = Color.Black, style = MaterialTheme.typography.labelMedium)
                    } else {
                        Icon(Icons.Default.Sync, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sincronizează NASA TAP", color = Color.Black, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
            })

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                "Exemple locale de misiuni și ținte. Sincronizarea NASA TAP este separată.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            Spacer(modifier = Modifier.height(10.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(telescopeFeeds) { feed ->
                    Surface(
                        color = Color(0xFF1E293B),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (feed.isLiveConnected) AccentGreen.copy(alpha = 0.4f) else DarkBorder),
                        modifier = Modifier.clickable(enabled = feed.isLiveConnected) { onSelectFeedTarget(feed) }
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (feed.isLiveConnected) AccentGreen else AccentAmber)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(feed.telescopeName, style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(feed.primaryAstrobiologyInstrument, style = MaterialTheme.typography.bodySmall, color = AccentCyan)
                            Text("Exemplu: ${feed.currentTarget}", style = MaterialTheme.typography.labelSmall, color = AccentGreen)
                            Text(feed.status, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MarsDiscoveryContextCard(
    onOpenColdGuide: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1C1318)),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🔴", fontSize = 20.sp)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "DESCOPERIREA PE MARTE: RÂPA CHEYAVA",
                        style = MaterialTheme.typography.titleSmall,
                        color = AccentAmber,
                        fontWeight = FontWeight.Bold
                    )
                }
                TextButton(onClick = onOpenColdGuide) {
                    Text("Ghid Scara CoLD ℹ️", color = AccentCyan, style = MaterialTheme.typography.labelSmall)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                "Roverul NASA Perseverance a forat proba 'Sapphire Canyon' din roca 'Cheyava Falls' (Sol 1215, iulie 2024), identificând compuși organici și 'pete de leopard' milimetrice cu vivianit (fosfat de fier) și greigit (sulfură de fier). " +
                        "Analizele publicate în Nature (septembrie 2025, Hurowitz et al.) și Science Advances (iunie 2026) clasifică structurile ca potențială biosemnătură redox, dar originea abiotică rămâne posibilă.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White
            )

            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                color = AccentAmber.copy(alpha = 0.15f),
                shape = RoundedCornerShape(8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.HelpOutline, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "De ce sunt încă necesare confirmări? Reacțiile abiotice de serpentinizare pot imita aceste pete. " +
                                "Analizele independente, inclusiv izotopii și microstructura probelor, pot testa ipotezele biologice și abiotice; niciun test singular nu garantează confirmarea vieții.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AccentAmber
                    )
                }
            }
        }
    }
}

@Composable
private fun NasaColdScaleInteractiveExplainer() {
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Timeline, contentDescription = null, tint = AccentCyan)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    "SCARA NASA CoLD (Confidence of Life Detection)",
                    style = MaterialTheme.typography.titleSmall,
                    color = AccentCyan,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "Publicată în Nature (2021) de NASA Chief Scientist James Green, scara CoLD propune șapte niveluri de încredere pentru evaluarea dovezilor, nu o certificare automată:",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            Spacer(modifier = Modifier.height(10.dp))
            ColdLevel.values().forEach { level ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Surface(
                        color = when (level.levelNumber) {
                            1, 2 -> AccentCyan
                            3, 4 -> AccentAmber
                            5, 6 -> AccentMagenta
                            else -> AccentGreen
                        }.copy(alpha = 0.2f),
                        shape = CircleShape,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                "${level.levelNumber}",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            level.title,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            level.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveNasaHabitableZoneSection(
    syncResult: LiveAstrobiologySyncResult,
    onSlewToTarget: (String) -> Unit = {}
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.3f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Public, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        "SELECȚIE DUPĂ FLUX ȘI RAZĂ (NASA TAP)",
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    "${syncResult.totalLiveTargetsQueried} exoplanete",
                    style = MaterialTheme.typography.labelSmall,
                    color = AccentGreen
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                syncResult.statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            Spacer(modifier = Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(syncResult.liveQueriedExoplanets) { planet ->
                    Surface(
                        color = Color(0xFF1E293B),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.2f)),
                        modifier = Modifier.clickable { onSlewToTarget(planet.candidateName) }
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(planet.candidateName, style = MaterialTheme.typography.labelMedium, color = Color.White, fontWeight = FontWeight.Bold)
                            val teqLabel = planet.equilibriumTempK?.takeIf { it.isFinite() && it > 0.0 }?.let { "${it.toInt()} K" } ?: "N/A"
                            val radLabel = planet.planetRadiusEarth?.takeIf { it > 0.0 }?.let { "${String.format(java.util.Locale.US, "%.2f", it)} R⊕" } ?: "N/A"
                            val esiLabel = planet.earthSimilarityIndex?.takeIf { it > 0f }?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "N/A"
                            Text("Teq: $teqLabel • R: $radLabel", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            if (planet.radiusProvenance == "NASA_CALCULATED") {
                                Text("NASA calculated radius", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("ESI (R, Teq): $esiLabel", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            Text(planet.disposition.name, style = MaterialTheme.typography.labelSmall, color = AccentCyan)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtraterrestrialTargetCard(
    target: ExtraterrestrialTarget,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onSlewToTarget: () -> Unit = {}
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (isExpanded) AccentGreen else DarkBorder),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .clickable { onToggleExpand() }
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(target.targetName, style = MaterialTheme.typography.titleMedium, color = Color.White, fontWeight = FontWeight.Bold)
                    Text(
                        "${target.missionFacility} • ${target.locationOrCoordinates}",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }

                // CoLD Level Badge
                Surface(
                    color = when (target.currentColdLevel) {
                        ColdLevel.LEVEL_1 -> AccentCyan
                        ColdLevel.LEVEL_2 -> AccentAmber
                        ColdLevel.LEVEL_3 -> AccentGreen
                        else -> AccentPurple
                    }.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        "NIVEL CoLD ${target.currentColdLevel.levelNumber}",
                        color = when (target.currentColdLevel) {
                            ColdLevel.LEVEL_1 -> AccentCyan
                            ColdLevel.LEVEL_2 -> AccentAmber
                            ColdLevel.LEVEL_3 -> AccentGreen
                            else -> AccentPurple
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            // Signal preview
            Text(
                "Semnal Primar: ${target.primaryCandidateSignal}",
                style = MaterialTheme.typography.bodySmall,
                color = AccentCyan,
                fontWeight = FontWeight.Medium
            )

            Spacer(modifier = Modifier.height(8.dp))
            // Molecules Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                target.detectedMolecules.forEach { mol ->
                    Surface(
                        color = (if (mol.isBiosignatureCandidate) AccentGreen else AccentCyan).copy(alpha = 0.15f),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            "${mol.formula}: ${mol.name} (${if (mol.detectionSigma.isFinite()) "${mol.detectionSigma}σ" else "N/A"})",
                            color = if (mol.isBiosignatureCandidate) AccentGreen else AccentCyan,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            // EXPANDED CONTENT
            AnimatedVisibility(visible = isExpanded) {
                Column(modifier = Modifier.padding(top = 14.dp)) {
                    Divider(color = DarkBorder)
                    Spacer(modifier = Modifier.height(12.dp))

                    Text("Explicație Științifică & Detecție:", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Text(target.scientificExplanation, style = MaterialTheme.typography.bodySmall, color = Color.White)

                    Spacer(modifier = Modifier.height(10.dp))
                    // WHY CONFIRMATIONS ARE NEEDED (Direct User Answer)
                    Surface(
                        color = Color(0xFF26191B),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.4f))
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.PriorityHigh, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("DE CE SUNT NECESARE CONFIRMĂRI?", style = MaterialTheme.typography.labelSmall, color = AccentAmber, fontWeight = FontWeight.Bold)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(target.whyConfirmationsNeeded, style = MaterialTheme.typography.bodySmall, color = Color.White)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        "Următorul Pas de Confirmare: ${target.nextConfirmationStep}",
                        style = MaterialTheme.typography.bodySmall,
                        color = AccentGreen,
                        fontWeight = FontWeight.Bold
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    // Interactive Spectrum Canvas
                    Text(
                        "Profil Schematic de Referință (${target.spectralAxisUnit}):",
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentCyan
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(target.spectralProvenanceNote ?: "Proveniență numerică indisponibilă", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    SpectralTelemetryGraph(
                        points = target.spectralProfile,
                        unit = target.spectralAxisUnit
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    // 7-Step CoLD Status Tracker
                    Text("Progres Scara NASA CoLD (7 Niveluri de Rigoare):", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Spacer(modifier = Modifier.height(6.dp))
                    target.coldSteps.forEach { step ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (step.isAchieved) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (step.isAchieved) AccentGreen else TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    "Nivel ${step.levelNumber}: ${step.title} - ${step.statusSummary}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (step.isAchieved) Color.White else TextSecondary,
                                    fontWeight = if (step.isAchieved) FontWeight.Bold else FontWeight.Normal
                                )
                                Text(step.evidenceDetails, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    val doiRaw = target.officialNasaSourceDoi
                    if (!doiRaw.isNullOrBlank()) {
                        val doiUriHandler = LocalUriHandler.current
                        val resolvedUrl = remember(doiRaw) {
                            when {
                                doiRaw.startsWith("http://") || doiRaw.startsWith("https://") -> doiRaw
                                doiRaw.startsWith("doi:", ignoreCase = true) -> "https://doi.org/${doiRaw.substringAfter(":").trim()}"
                                doiRaw.startsWith("10.") -> "https://doi.org/$doiRaw"
                                else -> "https://ui.adsabs.harvard.edu/search/q=${doiRaw.replace(" ", "%20")}"
                            }
                        }
                        AssistChip(
                            onClick = { runCatching { doiUriHandler.openUri(resolvedUrl) } },
                            label = {
                                Text(
                                    "Sursă Oficială: $doiRaw",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AccentCyan
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.OpenInNew,
                                    contentDescription = tr("Deschide sursă oficială"),
                                    tint = AccentCyan,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.5f))
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onSlewToTarget,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.6f)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Default.Navigation, contentDescription = null, tint = AccentGreen, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        "ORIENTEAZĂ TELESCOP (GoTo)",
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentGreen,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    if (isExpanded) "Ascunde detalii ▲" else "Afișează analiză & spectru ▼",
                    style = MaterialTheme.typography.labelSmall,
                    color = AccentCyan
                )
            }
        }
    }
}

@Composable
private fun SpectralTelemetryGraph(
    points: List<RealTelemetryPoint>,
    unit: String
) {
    if (points.isEmpty()) return

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(140.dp)
            .background(Color(0xFF0D121D), RoundedCornerShape(8.dp))
            .padding(8.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val padL = 35f
            val padB = 25f
            val graphW = w - padL - 10f
            val graphH = h - padB - 10f

            val minVal = points.minOfOrNull { it.signalIntensity } ?: 0.0
            val maxVal = points.maxOfOrNull { it.signalIntensity } ?: 1.0
            val valRange = (maxVal - minVal).coerceAtLeast(1.0)

            // Draw baseline / grid
            drawLine(
                color = Color.DarkGray,
                start = Offset(padL, graphH + 5f),
                end = Offset(w - 10f, graphH + 5f),
                strokeWidth = 1f
            )

            val path = Path()
            points.forEachIndexed { idx, pt ->
                val x = padL + (idx.toFloat() / (points.size - 1).coerceAtLeast(1)) * graphW
                val normY = ((pt.signalIntensity - minVal) / valRange).toFloat()
                val y = (graphH + 5f) - (normY * graphH)

                if (idx == 0) {
                    path.moveTo(x, y)
                } else {
                    path.lineTo(x, y)
                }

                // Draw peak dot if biomarker
                if (pt.isBiomarkerPeak) {
                    drawCircle(
                        color = AccentGreen,
                        radius = 5f,
                        center = Offset(x, y)
                    )
                }
            }

            drawPath(
                path = path,
                color = AccentCyan,
                style = Stroke(width = 3f, cap = StrokeCap.Round)
            )
        }

        // Overlay peak molecule text
        val peakPoint = points.firstOrNull { it.isBiomarkerPeak }
        if (peakPoint != null) {
            Text(
                "Biomarker: ${peakPoint.moleculeName ?: peakPoint.xLabel}",
                style = MaterialTheme.typography.labelSmall,
                color = AccentGreen,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopEnd)
            )
        }
    }
}
