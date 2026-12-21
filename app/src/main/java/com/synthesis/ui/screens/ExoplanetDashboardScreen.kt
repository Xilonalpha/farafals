package com.synthesis.ui.screens

import android.annotation.SuppressLint
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.saveable.rememberSaveable
import com.synthesis.data.repository.exoplanet.NasaArchiveDiskSnapshot
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import com.synthesis.ui.i18n.AppLanguageManager
import com.synthesis.ui.i18n.LocalAppLanguage
import com.synthesis.ui.theme.AccentCyan
import com.synthesis.ui.theme.DarkBackground
import com.synthesis.ui.theme.TextSecondary
import com.synthesis.viewmodel.exoplanet.ExoplanetUiState
import com.synthesis.viewmodel.exoplanet.ExoplanetViewModel

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExoplanetDashboardScreen(
    onNavigateBack: () -> Unit,
    viewModel: ExoplanetViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val generation by viewModel.archiveGeneration.collectAsState()
    val generationChecked by viewModel.archiveGenerationChecked.collectAsState()
    var preferNasa by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val isNasa = preferNasa ?: (generation != null)
    LaunchedEffect(viewModel, generationChecked, isNasa) {
        if (generationChecked) {
            if (isNasa) viewModel.stopCombinedCatalog() else viewModel.loadCandidates()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Tablou de Bord Exoplanetar", color = AccentCyan) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("exoplanet_dashboard_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Înapoi"), tint = Color.White)
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.refreshCandidates() }, enabled = !isRefreshing) {
                        Icon(Icons.Default.Refresh, contentDescription = tr("Reîmprospătează"), tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground)
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBackground)
                .padding(innerPadding)
        ) {
            Column(Modifier.fillMaxSize()) {
                if (generation != null || isNasa) {
                    OutlinedButton(
                        onClick = { preferNasa = !isNasa },
                        modifier = Modifier.padding(horizontal = 12.dp).testTag(if (isNasa) "dashboard_combined_scope" else "dashboard_nasa_scope_switch")
                    ) { Text(if (isNasa) "Show combined catalog" else "Show cached NASA catalog") }
                }
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    if (!generationChecked) {
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    } else if (isNasa) {
                        val pinnedGeneration = generation
                        val result by produceState<Pair<Long, NasaArchiveDiskSnapshot.BrowsePage?>?>(null, pinnedGeneration) {
                            value = pinnedGeneration?.let { it to viewModel.summarizeNasaDashboard(it) }
                        }
                        when {
                            pinnedGeneration == null ->
                                Text("NASA dashboard snapshot is unavailable.", modifier = Modifier.padding(16.dp))
                            result?.first != pinnedGeneration ->
                                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                            else -> result?.second?.let { NasaDiskDashboard(it) }
                                ?: Text("NASA dashboard snapshot is unavailable.", modifier = Modifier.padding(16.dp))
                        }
                    } else when (val state = uiState) {
                        is ExoplanetUiState.Loading -> {
                            CircularProgressIndicator(
                                color = AccentCyan,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        }
                        is ExoplanetUiState.Error -> {
                            Text(
                                text = state.message,
                                color = TextSecondary,
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(16.dp)
                            )
                        }
                        is ExoplanetUiState.Success -> {
                            if (state.catalogCandidates.isEmpty()) {
                                Text(
                                    text = "Nu există candidați cu date fizice complete pentru grafic.",
                                    color = TextSecondary,
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .padding(16.dp)
                                )
                            } else {
                                val effectiveLang = AppLanguageManager.resolveEffective(LocalAppLanguage.current)
                                val html by produceState<String?>(null, state.catalogCandidates, effectiveLang) {
                                    value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                        RechartsDashboardHtmlBuilder.buildHtml(state.catalogCandidates, effectiveLang)
                                    }
                                }
                                val loadedHtml = html
                                if (loadedHtml == null) {
                                    CircularProgressIndicator(color = AccentCyan, modifier = Modifier.align(Alignment.Center))
                                } else AndroidView(
                                    factory = { ctx ->
                                        WebView(ctx).apply {
                                            setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                                            settings.apply {
                                                javaScriptEnabled = true
                                                domStorageEnabled = true
                                                loadWithOverviewMode = true
                                                useWideViewPort = true
                                                setSupportZoom(true)
                                                builtInZoomControls = true
                                                displayZoomControls = false
                                                cacheMode = WebSettings.LOAD_NO_CACHE
                                            }
                                            setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                            webViewClient = object : WebViewClient() {
                                                override fun onRenderProcessGone(
                                                    view: WebView?,
                                                    detail: RenderProcessGoneDetail?
                                                ): Boolean = true
                                            }
                                            // The update block owns loading so recompositions do not reset chart controls.
                                        }
                                    },
                                    update = { webView ->
                                        if (webView.tag != loadedHtml) {
                                            webView.tag = loadedHtml
                                            webView.loadDataWithBaseURL(null, loadedHtml, "text/html", "UTF-8", null)
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NasaDiskDashboard(summary: NasaArchiveDiskSnapshot.BrowsePage) {
    val radiusLabels = listOf("<0.5", "0.5–<1", "1–<2", "2–<4", "≥4")
    val radiusLargest = (summary.radiusBins.maxOrNull() ?: 0L).coerceAtLeast(1L).toDouble()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)
        .testTag("dashboard_nasa_disk_scope")) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Cached NASA population (not a survey completeness estimate)", color = AccentCyan)
            Text("${tr("NASA snapshot (UTC)")}: ${java.time.Instant.ofEpochMilli(summary.retrievedMillis)}",
                color = TextSecondary)
            Text("${tr("NASA archive rows")}: ${summary.totalRows}", color = TextSecondary)
            Text("${tr("Rows with confirmed disposition")}: ${summary.confirmedRows}", color = TextSecondary)
            Text("${tr("Unvetted catalogue rows")}: ${summary.unvettedRows}", color = TextSecondary)
        }
        ArchiveDiskPeriodChart(summary.periodBins, summary.missingPeriodRows)
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("dashboard_nasa_radius_distribution"), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("Catalogue radii (Earth radii)", color = AccentCyan, style = MaterialTheme.typography.titleSmall)
            Text("Bars relative to the most populated interval", color = TextSecondary,
                style = MaterialTheme.typography.labelSmall)
            summary.radiusBins.forEachIndexed { index, count ->
                Text("${radiusLabels[index]}: $count", color = TextSecondary)
                LinearProgressIndicator(progress = { (count / radiusLargest).toFloat() },
                    modifier = Modifier.fillMaxWidth())
            }
            Text("${tr("Unknown or invalid radius")}: ${summary.missingRadiusRows}", color = TextSecondary)
        }
        NasaDiskPeriodRadiusDensity(summary.periodRadiusDensity)

    }
}

@Composable
private fun NasaDiskPeriodRadiusDensity(density: NasaArchiveDiskSnapshot.PeriodRadiusDensity) {
    val periods = listOf("<1", "1–<10", "10–<100", "100–<1,000", "≥1,000")
    val radii = listOf("<0.5", "0.5–<1", "1–<2", "2–<4", "≥4")
    val maximum = density.cells.take(5).maxOf { it.take(5).maxOrNull() ?: 0L }.coerceAtLeast(1L).toDouble()
    val days = tr("Orbital period (days)")
    val earthRadii = tr("Radius (Earth radii)")
    Column(Modifier.fillMaxWidth().padding(16.dp).testTag("dashboard_nasa_period_radius_density"),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("NASA period–radius counts", color = AccentCyan, style = MaterialTheme.typography.titleSmall)
        Text("$days × $earthRadii", color = TextSecondary)
        Text("Cells show row counts, not occurrence rates.", color = TextSecondary)
        Text("Scroll the table horizontally.", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
        if (density.pairedRows > 0) {
            Column(Modifier.horizontalScroll(rememberScrollState())) {
                Row {
                    Spacer(Modifier.width(110.dp))
                    radii.forEach { label ->
                        Box(Modifier.width(86.dp).padding(4.dp), contentAlignment = Alignment.Center) {
                            Text(label, color = TextSecondary)
                        }
                    }
                }
                periods.forEachIndexed { p, period ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(period, color = TextSecondary, modifier = Modifier.width(110.dp).padding(4.dp))
                        radii.forEachIndexed { r, radius ->
                            val count = density.cells[p][r]
                            val label = "$days $period, $earthRadii $radius: $count"
                            Box(Modifier.width(86.dp).padding(2.dp)
                                .background(AccentCyan.copy(alpha = (0.28 * count / maximum).toFloat()))
                                .semantics { contentDescription = label }
                                .padding(4.dp), contentAlignment = Alignment.Center) {
                                Text(count.toString(), color = Color.White)
                            }
                        }
                    }
                }
            }
        }
        Text("${tr("Rows with both chart values")}: ${density.pairedRows}", color = TextSecondary)
        Text("${tr("Period only")}: ${density.periodOnlyRows} • ${tr("Chart radius only")}: ${density.radiusOnlyRows}",
            color = TextSecondary)
        Text("${tr("Neither chart value")}: ${density.neitherRows}", color = TextSecondary)
        Text("Chart radius requires supported catalogue provenance.", color = TextSecondary,
            style = MaterialTheme.typography.labelSmall)
    }
}
