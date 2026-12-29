package com.synthesis.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.synthesis.domain.model.*
import com.synthesis.ui.theme.*
import com.synthesis.viewmodel.InvestigationViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvestigationDetailScreen(
    investigationId: String,
    onNavigateBack: () -> Unit,
    onViewEvidenceGraph: () -> Unit,
    onViewAnomalies: () -> Unit,
    onViewHypotheses: () -> Unit,
    onViewDiscoveries: () -> Unit,
    viewModel: InvestigationViewModel = hiltViewModel()
) {
    val investigation by viewModel.investigation.collectAsState()
    val observations by viewModel.observations.collectAsState()
    val anomalies by viewModel.anomalies.collectAsState()
    val hypotheses by viewModel.hypotheses.collectAsState()
    val discoveries by viewModel.discoveries.collectAsState()
    val analysisState by viewModel.analysisState.collectAsState()
    val progress by viewModel.progress.collectAsState()
    val dataSources by viewModel.dataSources.collectAsState()
    val logs by viewModel.logs.collectAsState()
    var showAllObservations by remember { mutableStateOf(false) }
    var showAllAnomalies by remember { mutableStateOf(false) }

    val archiveLanguage = com.synthesis.ui.i18n.LocalAppLanguage.current
    val appContext = androidx.compose.ui.platform.LocalContext.current
    val archiveLabels = remember(appContext, archiveLanguage) { com.synthesis.ui.i18n.localizedAppContext(appContext) }
    val archives by viewModel.catalogArchives.collectAsState()
    var selectedArchive by rememberSaveable { mutableStateOf<String?>(null) }
    val archiveExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-ndjson")) { uri ->
        selectedArchive?.let { name -> if (uri != null) viewModel.exportCatalogArchive(name, uri) }
        selectedArchive = null
    }

    Scaffold(
        modifier = Modifier.testTag("investigation_detail_$investigationId"),
        topBar = {
            TopAppBar(
                title = { Text(investigation?.title ?: "Investigation", color = TextPrimary) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = tr("Back"), tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().background(DarkBackground).padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                InvestigationHeader(
                    investigation = investigation,
                    analysisState = analysisState,
                    progress = progress,
                    onStartAnalysis = { viewModel.startAnalysis() }
                )
            }

            item {
                ActionButtons(
                    onEvidenceGraph = onViewEvidenceGraph,
                    onAnomalies = onViewAnomalies,
                    onHypotheses = onViewHypotheses,
                    onDiscoveries = onViewDiscoveries,
                    hasData = observations.isNotEmpty(),
                    hasDiscoveries = discoveries.isNotEmpty()
                )
            }

            if (archives.isNotEmpty()) item {
                androidx.compose.material3.Text(archiveLabels.getString(com.synthesis.R.string.investigation_catalog_archives), style = MaterialTheme.typography.titleLarge, color = AccentCyan)
                androidx.compose.material3.Text(archiveLabels.getString(com.synthesis.R.string.investigation_catalog_preview),
                    color = TextSecondary)
            }
            items(archives, key = { "catalog_archive_${it.name}" }) { archive ->
                OutlinedButton(onClick = {
                    selectedArchive = archive.name
                    archiveExport.launch(when {
                        archive.provider.contains("Gaia") -> "gaia-catalog.jsonl"
                        archive.provider.contains("SIMBAD") -> "simbad-catalog.jsonl"
                        else -> "horizons-catalog.jsonl"
                    })
                }) {
                    androidx.compose.material3.Text(archiveLabels.getString(
                        com.synthesis.R.string.investigation_catalog_export, archive.provider, archive.retrievedAtUtc))
                }
            }

            // Data Source Status
            item {
                val onlineCount = dataSources.count { it.status == SourceStatus.ONLINE }
                Text("DATA SOURCE STATUS ($onlineCount/${dataSources.size})", style = MaterialTheme.typography.titleLarge, color = AccentCyan)
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    dataSources.forEach { source ->
                        SourceStatusRow(source = source)
                    }
                }
            }

            // Analysis Logs
            if (logs.isNotEmpty()) {
                item {
                    Text("ANALYSIS LOG", style = MaterialTheme.typography.titleLarge, color = AccentAmber)
                    Spacer(modifier = Modifier.height(8.dp))
                    Card(colors = CardDefaults.cardColors(containerColor = DarkSurface)) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            logs.takeLast(8).forEach { log ->
                                Text("> $log", color = TextSecondary, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }

            if (observations.isNotEmpty()) {
                val visibleObs = if (showAllObservations) observations else observations.take(10)
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            formatSubsetHeader("OBSERVATIONS", visibleObs.size, observations.size),
                            style = MaterialTheme.typography.titleLarge,
                            color = AccentCyan
                        )
                        if (observations.size > 10) {
                            TextButton(onClick = { showAllObservations = !showAllObservations }) {
                                Text(
                                    if (showAllObservations) "Restrânge" else "Afișează toate (${observations.size})",
                                    color = AccentCyan
                                )
                            }
                        }
                    }
                }
                items(visibleObs) { obs -> ObservationCard(observation = obs) }
            }
            if (anomalies.isNotEmpty()) {
                val visibleAnomalies = if (showAllAnomalies) anomalies else anomalies.take(5)
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            formatSubsetHeader("ANOMALIES", visibleAnomalies.size, anomalies.size),
                            style = MaterialTheme.typography.titleLarge,
                            color = AccentRed
                        )
                        if (anomalies.size > 5) {
                            TextButton(onClick = { showAllAnomalies = !showAllAnomalies }) {
                                Text(
                                    if (showAllAnomalies) "Restrânge" else "Afișează toate (${anomalies.size})",
                                    color = AccentRed
                                )
                            }
                        }
                    }
                }
                items(visibleAnomalies) { anomaly -> AnomalyCard(anomaly = anomaly) }
            }
            if (hypotheses.isNotEmpty()) {
                item { Text("HYPOTHESES", style = MaterialTheme.typography.titleLarge, color = AccentGreen) }
                items(hypotheses) { hypothesis -> HypothesisCard(hypothesis = hypothesis) }
            }
            if (discoveries.isNotEmpty()) {
                item { Text("TOP DISCOVERY", style = MaterialTheme.typography.titleLarge, color = AccentGreen) }
                item { DiscoveryCard(discovery = discoveries.first()) }
            }
        }
    }
}

@Composable
fun SourceStatusRow(source: DataSource) {
    val uriHandler = LocalUriHandler.current
    val hasValidEndpoint = source.endpoint.startsWith("http://") || source.endpoint.startsWith("https://")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (hasValidEndpoint) {
                    Modifier.clickable { runCatching { uriHandler.openUri(source.endpoint) } }
                } else Modifier
            )
            .heightIn(min = if (hasValidEndpoint) 48.dp else 0.dp)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(
                    when (source.status) {
                        SourceStatus.ONLINE -> AccentGreen
                        SourceStatus.DEGRADED -> AccentAmber
                        SourceStatus.OFFLINE -> AccentRed
                        SourceStatus.MAINTENANCE -> TextSecondary
                    }
                )
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                source.name,
                color = TextPrimary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (hasValidEndpoint) {
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    Icons.Default.OpenInNew,
                    contentDescription = tr("Deschide ${source.name}"),
                    tint = AccentCyan,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            "${source.status.name} | ${source.apiLatency}ms | Q:${source.dataQuality.takeIf { it.isFinite() && it in 0f..1f }?.let { "${(it * 100).toInt()}%" } ?: "N/A"}",
            color = TextSecondary,
            style = MaterialTheme.typography.labelSmall,
            fontSize = 11.sp,
            modifier = Modifier.weight(0.65f)
        )
    }
}

@Composable
fun InvestigationHeader(
    investigation: Investigation?,
    analysisState: InvestigationViewModel.AnalysisState,
    progress: Float,
    onStartAnalysis: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = DarkSurface)) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(investigation?.query ?: "", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
            Spacer(modifier = Modifier.height(8.dp))
            Text("Status: ${investigation?.status?.name ?: "PENDING"}", style = MaterialTheme.typography.labelLarge,
                color = when (investigation?.status) {
                    InvestigationStatus.COMPLETED -> AccentGreen
                    InvestigationStatus.ACTIVE -> AccentAmber
                    InvestigationStatus.FAILED -> AccentRed
                    else -> TextSecondary
                }
            )
            if (analysisState != InvestigationViewModel.AnalysisState.IDLE && analysisState != InvestigationViewModel.AnalysisState.COMPLETED) {
                Spacer(modifier = Modifier.height(12.dp))
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = AccentCyan, trackColor = DarkBackground)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    when (analysisState) {
                        InvestigationViewModel.AnalysisState.HEALTH_CHECK -> "Checking source health..."
                        InvestigationViewModel.AnalysisState.FETCHING -> "Fetching data from real sources..."
                        InvestigationViewModel.AnalysisState.ANALYZING -> "Analyzing observations..."
                        InvestigationViewModel.AnalysisState.CORRELATING -> "Cross-domain correlation..."
                        else -> "Processing..."
                    },
                    style = MaterialTheme.typography.labelLarge, color = TextSecondary
                )
            }
            if (analysisState == InvestigationViewModel.AnalysisState.IDLE) {
                Spacer(modifier = Modifier.height(12.dp))
                Button(onClick = onStartAnalysis, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = AccentCyan)) {
                    Text("START REAL DATA ANALYSIS", color = Color.Black)
                }
            }
        }
    }
}

@Composable
fun ActionButtons(
    onEvidenceGraph: () -> Unit,
    onAnomalies: () -> Unit,
    onHypotheses: () -> Unit,
    onDiscoveries: () -> Unit,
    hasData: Boolean,
    hasDiscoveries: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("Evidence Graph", Icons.Default.AccountTree, onEvidenceGraph, Modifier.weight(1f), hasData)
            ActionButton("Anomalies", Icons.Default.Warning, onAnomalies, Modifier.weight(1f), hasData)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionButton("Hypotheses", Icons.Default.Psychology, onHypotheses, Modifier.weight(1f), hasData)
            ActionButton("Discoveries", Icons.Default.EmojiObjects, onDiscoveries, Modifier.weight(1f), hasDiscoveries)
        }
    }
}

@Composable
fun ActionButton(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit, modifier: Modifier, enabled: Boolean) {
    OutlinedButton(onClick = onClick, modifier = modifier, enabled = enabled, colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentCyan)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = tr(text))
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

private val OBSERVATION_URL_REGEX = Regex("""https?://\S+""")

@Composable
fun ObservationCard(observation: Observation) {
    val uriHandler = LocalUriHandler.current
    val sourceUrl = remember(observation.rawData) {
        OBSERVATION_URL_REGEX.find(observation.rawData)
            ?.value
            ?.trimEnd('|', ',', ';', '.', ')', ']')
    }

    Card(colors = CardDefaults.cardColors(containerColor = DarkSurface)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(observation.sourceName, color = AccentCyan, style = MaterialTheme.typography.labelLarge)
            Text(observation.entity, color = TextPrimary, style = MaterialTheme.typography.bodyLarge)
            Text(
                "${observation.measurement.value} ${observation.measurement.unit} | Uncertainty: ±${observation.uncertainty}",
                color = TextSecondary, style = MaterialTheme.typography.labelLarge
            )
            if (sourceUrl != null) {
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(
                    onClick = { runCatching { uriHandler.openUri(sourceUrl) } },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(
                        Icons.Default.OpenInNew,
                        contentDescription = tr("Deschide sursă oficială"),
                        tint = AccentCyan,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Deschide Sursă Oficială", color = AccentCyan, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
fun AnomalyCard(anomaly: Anomaly) {
    Card(colors = CardDefaults.cardColors(containerColor = DarkSurface)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Scor Anomalie: ${formatAnomalyScoreValue(anomaly.anomalyScore)}", color = AccentRed)
                Text(anomaly.severity.name, color = when (anomaly.severity) {
                    AnomalySeverity.CRITICAL -> AccentRed
                    AnomalySeverity.HIGH -> AccentAmber
                    else -> TextSecondary
                })
            }
            Text("Expected: ${String.format(java.util.Locale.US, "%.2f", anomaly.expectedValue)} | Observed: ${String.format(java.util.Locale.US, "%.2f", anomaly.observedValue)}", color = TextPrimary)
            Text(if (anomaly.deviationPercentDefined && anomaly.deviationPercent.isFinite()) "Deviation: ${String.format(java.util.Locale.US, "%.1f", anomaly.deviationPercent)}%" else "Deviation: N/A", color = TextSecondary)
        }
    }
}

@Composable
fun HypothesisCard(hypothesis: Hypothesis) {
    Card(colors = CardDefaults.cardColors(containerColor = DarkSurface)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(hypothesis.title, color = AccentGreen, style = MaterialTheme.typography.titleLarge)
            Text(hypothesis.description, color = TextSecondary, style = MaterialTheme.typography.bodyLarge)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Dovezi: ${hypothesis.evidenceCount}", color = TextPrimary)
                Text("Scor euristic: ${formatHypothesisHeuristicScore(hypothesis.confidence, hypothesis.status)}", color = AccentCyan)
            }
        }
    }
}

internal fun formatSubsetHeader(title: String, shownCount: Int, totalCount: Int): String {
    return if (shownCount < totalCount) "$title (afișate $shownCount din $totalCount)" else "$title ($totalCount)"
}

internal fun formatAnomalyScoreValue(scoreZeroToHundred: Double): String {
    if (!scoreZeroToHundred.isFinite() || scoreZeroToHundred !in 0.0..100.0) return "N/A"
    return "${String.format(java.util.Locale.US, "%.1f", scoreZeroToHundred)}/100"
}
