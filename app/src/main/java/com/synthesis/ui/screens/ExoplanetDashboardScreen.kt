package com.synthesis.ui.screens

import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebSettings
import android.webkit.WebResourceRequest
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
import com.synthesis.viewmodel.exoplanet.ExoplanetViewModel
import kotlinx.coroutines.flow.collect

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExoplanetDashboardScreen(
    onNavigateBack: () -> Unit,
    viewModel: ExoplanetViewModel = hiltViewModel()
) {
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val generation by viewModel.archiveGeneration.collectAsState()
    val generationChecked by viewModel.archiveGenerationChecked.collectAsState()
    var preferNasa by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val isNasa = preferNasa ?: (generation != null)
    LaunchedEffect(viewModel) { viewModel.stopCombinedCatalog() }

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
                    } else {
                        MixedDiskDashboard(viewModel, generation)
                    }
                }
            }
        }
    }
}

@Composable
private fun MixedDiskDashboard(viewModel: ExoplanetViewModel, generation: Long?) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val directory = context.cacheDir
    val persisted = remember(context.filesDir) { context.filesDir.resolve("mixed-dashboard-index") }
    val revision by produceState<Long?>(null, viewModel) {
        var next = 0L
        viewModel.mixedSourcesChanged.collect { value = ++next }
    }
    val plan by produceState<Result<MixedDashboardDiskChart>?>(null, generation, revision, directory) {
        value = null
        if (revision == null) return@produceState
        var built: MixedDashboardDiskChart? = null
        try {
            viewModel.readMixedDashboard(
                directory, generation,
                reuse = { scope, checkActive ->
                    MixedDashboardDiskChart.reopen(persisted, scope, checkActive)?.also { built = it }
                }
            ) { scope, candidates, checkActive ->
                MixedDashboardDiskChart.publish(persisted, scope, candidates, checkActive).also { built = it }
            }
            value = Result.success(checkNotNull(built))
            kotlinx.coroutines.awaitCancellation()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            value = Result.failure(e)
        } finally {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable + kotlinx.coroutines.Dispatchers.IO) { built?.close() }
        }
    }
    val chart = plan?.getOrNull()
    if (chart == null) {
        if (plan == null) CircularProgressIndicator(modifier = Modifier.padding(16.dp))
        else Text("Combined chart could not be prepared.", modifier = Modifier.padding(16.dp))
        return
    }
    if (chart.rows == 0L) {
        Text("Combined catalog is empty.", modifier = Modifier.padding(16.dp).testTag("dashboard_mixed_empty"))
        return
    }
    var pageOffset by remember(chart) { mutableStateOf<Long?>(null) }
    val offset = pageOffset
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            Text("${tr("Loaded records")}: ${chart.rows} • ${tr("Chart-eligible records")}: ${chart.eligible}", color = TextSecondary)
            if (chart.eligible > 0L) OutlinedButton(
                onClick = { pageOffset = if (offset == null) 0L else null },
                modifier = Modifier.testTag("dashboard_mixed_detail_toggle")
            ) { Text(if (offset == null) "Browse individual chart points" else "Back to distributions") }
        }
        if (offset == null) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("dashboard_mixed_density")) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text("${tr("Local records")}: ${chart.bundled}", color = TextSecondary)
                    Text("${tr("Rows with confirmed disposition")}: ${chart.confirmed}", color = TextSecondary)
                    Text("${tr("Unvetted catalogue rows")}: ${chart.unvetted}", color = TextSecondary)
                    Text("${tr("Periods under one day")}: ${chart.screening}", color = TextSecondary)
                    Text("${tr("Habitable Zone")}: ${chart.habitableZone}", color = TextSecondary)
                }
                NasaDiskPeriodRadiusDensity(NasaArchiveDiskSnapshot.PeriodRadiusDensity(chart.radius),
                    title = "Combined period–radius counts", tag = "dashboard_mixed_radius_density")
                NasaDiskPeriodRadiusDensity(NasaArchiveDiskSnapshot.PeriodRadiusDensity(chart.mass),
                    title = "Combined period–mass counts", tag = "dashboard_mixed_mass_density", mass = true)
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                val end = minOf(chart.eligible, offset + MixedDashboardDiskChart.PAGE_SIZE)
                Text("${tr("Points on current page")}: ${offset + 1}–$end / ${chart.eligible}", color = TextSecondary)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (offset > 0L) OutlinedButton(
                        onClick = { pageOffset = (offset - MixedDashboardDiskChart.PAGE_SIZE).coerceAtLeast(0L) },
                        modifier = Modifier.weight(1f).testTag("dashboard_mixed_previous")
                    ) { Text("Previous chart page") }
                    if (end < chart.eligible) OutlinedButton(onClick = { pageOffset = end },
                        modifier = Modifier.weight(1f).testTag("dashboard_mixed_next")) { Text("Next chart page") }
                }
            }
            Box(Modifier.fillMaxWidth().weight(1f)) {
                val effectiveLang = AppLanguageManager.resolveEffective(LocalAppLanguage.current)
                val result by produceState<Pair<Long, Result<String>>?>(null, chart, offset, effectiveLang) {
                    value = offset to try {
                        Result.success(kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            RechartsDashboardHtmlBuilder.buildHtml(chart.page(offset), effectiveLang)
                        })
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: Exception) { Result.failure(e) }
                }
                val html = result?.takeIf { it.first == offset }?.second
                if (html?.isFailure == true) {
                    Text("Combined chart could not be prepared.", modifier = Modifier.padding(16.dp))
                } else {
                    val loadedHtml = html?.getOrNull()
                    var rendererUnavailable by remember(loadedHtml) { mutableStateOf(false) }
                    if (loadedHtml == null) {
                        CircularProgressIndicator(color = AccentCyan, modifier = Modifier.align(Alignment.Center))
                    } else if (rendererUnavailable) {
                        Column(Modifier.padding(16.dp)) {
                            Text("Combined chart could not be prepared.")
                            OutlinedButton(onClick = { rendererUnavailable = false }) { Text("Reload chart") }
                        }
                    } else AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                                settings.apply {
                                    // The chart draws using its own inline script and SVG only.
                                    javaScriptEnabled = true
                                    blockNetworkLoads = true
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    domStorageEnabled = false
                                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                    loadWithOverviewMode = true
                                    useWideViewPort = true
                                    setSupportZoom(true)
                                    builtInZoomControls = true
                                    displayZoomControls = false
                                    cacheMode = WebSettings.LOAD_NO_CACHE
                                }
                                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView,
                                        request: WebResourceRequest
                                    ): Boolean = true

                                    override fun onRenderProcessGone(
                                        view: WebView,
                                        detail: RenderProcessGoneDetail
                                    ): Boolean {
                                        // Remove the unusable view from the composition; onRelease destroys it.
                                        rendererUnavailable = true
                                        return true
                                    }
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
                        onRelease = WebView::destroy,
                        modifier = Modifier.fillMaxSize()
                    )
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
private fun NasaDiskPeriodRadiusDensity(
    density: NasaArchiveDiskSnapshot.PeriodRadiusDensity,
    title: String = "NASA period–radius counts",
    tag: String = "dashboard_nasa_period_radius_density",
    mass: Boolean = false,
) {
    val periods = listOf("<1", "1–<10", "10–<100", "100–<1,000", "≥1,000")
    val radii = if (mass) periods else listOf("<0.5", "0.5–<1", "1–<2", "2–<4", "≥4")
    val maximum = density.cells.take(5).maxOf { it.take(5).maxOrNull() ?: 0L }.coerceAtLeast(1L).toDouble()
    val days = tr("Orbital period (days)")
    val earthRadii = if (mass) tr("Mass (Earth masses)") else tr("Radius (Earth radii)")
    Column(Modifier.fillMaxWidth().padding(16.dp).testTag(tag),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = AccentCyan, style = MaterialTheme.typography.titleSmall)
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
        Text("${tr("Period only")}: ${density.periodOnlyRows} • ${tr(if (mass) "Chart mass only" else "Chart radius only")}: ${density.radiusOnlyRows}",
            color = TextSecondary)
        Text("${tr("Neither chart value")}: ${density.neitherRows}", color = TextSecondary)
        Text(if (mass) "Chart mass requires measured-mass catalogue provenance." else "Chart radius requires supported catalogue provenance.", color = TextSecondary,
            style = MaterialTheme.typography.labelSmall)
    }
}
