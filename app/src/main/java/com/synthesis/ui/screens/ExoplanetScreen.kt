package com.synthesis.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import com.synthesis.ui.i18n.LocalAppLanguage
import com.synthesis.ui.i18n.localizedAppContext
import com.synthesis.data.repository.exoplanet.ExoplanetCatalogRepository.CatalogRefreshPhase
import com.synthesis.data.repository.exoplanet.ExoplanetCatalogRepository.CatalogRefreshProgress
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import androidx.compose.material3.pulltorefresh.PullToRefreshContainer
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.synthesis.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.URLEncoder
import java.util.Locale
import androidx.hilt.navigation.compose.hiltViewModel
import com.synthesis.domain.model.ExoplanetCandidate
import com.synthesis.domain.model.ExoplanetCatalogSource
import com.synthesis.domain.model.TfopwgDisposition
import com.synthesis.domain.model.archivePopulationFlags
import com.synthesis.domain.model.archiveRadiusTemperatureSimilarity
import com.synthesis.ui.theme.*
import com.synthesis.viewmodel.exoplanet.ExoplanetFilter
import com.synthesis.viewmodel.exoplanet.ExoplanetSyncBadgeState
import com.synthesis.viewmodel.exoplanet.ExoplanetUiState
import com.synthesis.viewmodel.exoplanet.ExoplanetViewModel
import com.synthesis.viewmodel.exoplanet.resolveExoplanetSyncBadge

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExoplanetScreen(
    onNavigateBack: () -> Unit,
    onViewDashboard: () -> Unit = {},
    onViewXilonDiscovery: (String?) -> Unit = {},
    onViewDeepHunt: () -> Unit = {},
    onViewAdvancedLab: () -> Unit = {},
    onViewTerraFrontier: () -> Unit = {},
    viewModel: ExoplanetViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val archiveLanguage = LocalAppLanguage.current
    val uiState by viewModel.uiState.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val progress by viewModel.refreshProgress.collectAsState(initial = null)
    val failureProgress by viewModel.refreshFailureProgress.collectAsState(initial = null)
    val syncBusy = isRefreshing || progress != null
    val archiveLocalized = remember(context, archiveLanguage) { localizedAppContext(context) }
    val selectedFilter by viewModel.selectedFilter.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val archiveGeneration by viewModel.archiveGeneration.collectAsState()
    val browseOffset by viewModel.browseOffset.collectAsState()
    val browsePage by viewModel.browsePage.collectAsState()
    val browseLoading by viewModel.browseLoading.collectAsState()
    val syncInfo by viewModel.syncInfo.collectAsState()
    var syncClock by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(syncInfo) {
        syncClock = System.currentTimeMillis()
        while (true) {
            kotlinx.coroutines.delay(30_000L)
            syncClock = System.currentTimeMillis()
        }
    }


    LaunchedEffect(viewModel) { viewModel.loadCandidates() }

    val catalogLoaded = uiState is ExoplanetUiState.Success
    LaunchedEffect(catalogLoaded) {
        if (catalogLoaded) {
            val connectivity = context.getSystemService(android.net.ConnectivityManager::class.java)
            val capabilities = connectivity?.activeNetwork?.let { connectivity.getNetworkCapabilities(it) }
            if (capabilities?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true) {
                viewModel.refreshInitialCatalogIfMissing()
            }
        }
    }

    val pullToRefreshState = rememberPullToRefreshState()
    if (pullToRefreshState.isRefreshing) {
        LaunchedEffect(true) {
            viewModel.refreshCandidates()
        }
    }
    LaunchedEffect(syncBusy) {
        if (!syncBusy) {
            pullToRefreshState.endRefresh()
        }
    }

    val compactArchive = LocalConfiguration.current.screenWidthDp <= 400 &&
        LocalDensity.current.fontScale > 1.15f
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (compactArchive) {
                        Text(
                            "Archive", color = AccentCyan, style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.testTag("archive_compact_toolbar")
                        )
                    } else {
                        Column {
                            Text("EXOPLANET ARCHIVE", color = AccentCyan, style = MaterialTheme.typography.titleMedium)
                            Text("NASA Multi-Catalog Explorer", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("exoplanet_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Back"), tint = TextPrimary)
                    }
                },
                actions = {
                    IconButton(onClick = onViewDashboard, modifier = Modifier.testTag("exoplanet_dashboard")) {
                        Icon(Icons.Default.Timeline, contentDescription = tr("Population Dashboard"), tint = AccentCyan)
                    }
                    IconButton(
                        onClick = { viewModel.refreshCandidates() },
                        enabled = !syncBusy,
                        modifier = Modifier.testTag("refresh_archive_button")
                    ) {
                        if (syncBusy) CircularProgressIndicator(Modifier.size(20.dp), color = AccentCyan, strokeWidth = 2.dp)
                        else Icon(Icons.Default.Refresh, contentDescription = tr("Refresh Archive"), tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground)
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().background(DarkBackground).padding(padding)
                .nestedScroll(pullToRefreshState.nestedScrollConnection)
                .testTag("pull_to_refresh_box")
        ) {
            // Test/automation marker only; the same UI success renders the counts below.
            if (catalogLoaded && browseOffset == null) {
                Box(Modifier.matchParentSize().testTag("archive_combined_ready"))
            }
            // Search, source scope, filters, and records share a single vertical scroll.
            // At large fonts the provenance remains complete without consuming the list viewport.
            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag("archive_scroll_content"),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                if (compactArchive) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)
                                .testTag("archive_scroll_identity")
                        ) {
                            Text("EXOPLANET ARCHIVE", color = AccentCyan, style = MaterialTheme.typography.titleMedium)
                            Text("NASA Multi-Catalog Explorer", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                item {
                    // Compact Quick-Navigation Row (Scrollable, 5 primary research hubs)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AssistChip(
                            onClick = onViewTerraFrontier,
                            label = { Text("🌍 Terra Lab", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold) },
                            colors = AssistChipDefaults.assistChipColors(containerColor = Color(0xFF0F2B48))
                        )
                        AssistChip(
                            onClick = onViewAdvancedLab,
                            label = { Text("🔬 Lab 2026", color = AccentGreen) },
                            colors = AssistChipDefaults.assistChipColors(containerColor = DarkSurface)
                        )
                        AssistChip(
                            onClick = onViewDeepHunt,
                            label = { Text("⚡ Deep Hunt", color = AccentAmber) },
                            colors = AssistChipDefaults.assistChipColors(containerColor = DarkSurface)
                        )
                        AssistChip(
                            onClick = { onViewXilonDiscovery(null) },
                            label = { Text("★ Xilon", color = AccentCyan) },
                            colors = AssistChipDefaults.assistChipColors(containerColor = DarkSurface)
                        )
                        AssistChip(
                            onClick = onViewDashboard,
                            label = { Text("📊 Recharts", color = AccentCyan) },
                            colors = AssistChipDefaults.assistChipColors(containerColor = DarkSurface)
                        )
                    }
                }
                item {
                    // Catalog refresh status (not a JPL ephemeris check)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.6f)),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))
                    ) {
                        val (badgeState, syncDetail) = resolveExoplanetSyncBadge(syncInfo, nowMillis = syncClock)
                        val badgeColor = when (badgeState) {
                            ExoplanetSyncBadgeState.SINCRONIZAT -> AccentGreen
                            ExoplanetSyncBadgeState.EROARE_SYNC -> AccentRed
                            ExoplanetSyncBadgeState.EXPIRAT,
                            ExoplanetSyncBadgeState.LOCAL -> AccentAmber
                        }
                        val badgeLabel = when (badgeState) {
                            ExoplanetSyncBadgeState.LOCAL -> "LOCAL CATALOGUE"
                            ExoplanetSyncBadgeState.SINCRONIZAT -> "SYNCED"
                            ExoplanetSyncBadgeState.EXPIRAT -> "STALE"
                            ExoplanetSyncBadgeState.EROARE_SYNC -> "SYNC ERROR"
                        }
                        val syncStatusText = when {
                            syncDetail == "Nesincronizat" -> tr("Not synced")
                            syncDetail.startsWith("Copie locală • ") ->
                                tr("Local copy") + " • " + syncDetail.removePrefix("Copie locală • ")
                                    .let { if (it == "Nesincronizat") tr("Not synced") else it }
                            syncDetail.startsWith("Eroare sincronizare") ->
                                tr("SYNC ERROR") + syncDetail.removePrefix("Eroare sincronizare")
                                    .replace(" • ultim ok: ", " • ${tr("Last successful sync")}: ")
                            else -> syncDetail
                        }
                        val title: @Composable (Modifier) -> Unit = {
                            Column(modifier = it) {
                                Text(
                                    "LAST CATALOG FETCH", color = AccentCyan,
                                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold
                                )
                                Surface(
                                    color = badgeColor.copy(alpha = 0.2f),
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        badgeLabel, color = badgeColor,
                                        style = MaterialTheme.typography.labelSmall, fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }
                        val details: @Composable () -> Unit = {
                            ArchiveRefreshStatus(
                                context = archiveLocalized, busy = syncBusy, progress = progress,
                                failure = failureProgress, error = syncInfo?.lastErrorMessage,
                                localCacheUnverified = syncInfo?.localCacheUnverified == true,
                                legacyCacheRetained = syncInfo?.legacyCacheRetained == true,
                                idleText = "${tr("Fetch status")}: $syncStatusText • ${tr("Not a freshness check for every row")}",
                            )
                            val sessionRows = syncInfo?.liveCount ?: 0
                            val cachedRows = syncInfo?.cachedCount ?: 0
                            val cachedScope = if (cachedRows == 0 && archiveGeneration != null)
                                tr("Available on disk") else cachedRows.toString()
                            val rawRows = syncInfo?.rawTableCounts.orEmpty().toSortedMap()
                            Text(
                                "${tr("Official import this session")}: $sessionRows • ${tr("Verified cached import")}: $cachedScope",
                                color = TextSecondary, style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp, modifier = Modifier.testTag("archive_fetch_scope")
                            )
                            if (rawRows.isNotEmpty()) {
                                Text(
                                    "${tr("Source rows before exclusions and merging")}: " +
                                        rawRows.entries.joinToString(" · ") { (table, count) -> "$table $count" },
                                    color = TextSecondary, style = MaterialTheme.typography.labelSmall, fontSize = 10.sp
                                )
                            }
                        }
                        if (compactArchive) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    title(Modifier.weight(1f))
                                    IconButton(
                                        onClick = { viewModel.refreshCandidates() },
                                        enabled = !syncBusy,
                                        modifier = Modifier.size(48.dp).testTag("trigger_ephemeris_sync_button")
                                    ) {
                                        if (syncBusy) CircularProgressIndicator(Modifier.size(20.dp), color = AccentCyan, strokeWidth = 2.dp)
                                        else Icon(Icons.Default.Sync, contentDescription = tr("Sync"), tint = AccentCyan)
                                    }
                                }
                                details()
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("🛰️", fontSize = 18.sp)
                                Column(modifier = Modifier.weight(1f)) {
                                    title(Modifier)
                                    details()
                                }
                                FilledTonalButton(
                                    onClick = { viewModel.refreshCandidates() },
                                    enabled = !syncBusy,
                                    shape = RoundedCornerShape(6.dp),
                                    colors = ButtonDefaults.filledTonalButtonColors(
                                        containerColor = AccentCyan.copy(alpha = 0.25f),
                                        contentColor = AccentCyan
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("trigger_ephemeris_sync_button")
                                ) {
                                    if (syncBusy) CircularProgressIndicator(Modifier.size(14.dp), color = AccentCyan, strokeWidth = 2.dp)
                                    else Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(12.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(if (syncBusy) archiveLocalized.getString(R.string.archive_sync_running)
                                        else if (syncInfo?.syncSucceeded == false) archiveLocalized.getString(R.string.archive_sync_retry)
                                        else tr("Sync"), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
                if (archiveGeneration != null || browseOffset != null) {
                    item {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag("archive_disk_scope")) {
                            Text(
                                if (browseOffset == null) "NASA snapshot is available to browse from storage."
                                else "NASA archive only (cached). Excludes other catalogs; dashboard remains separate.",
                                color = TextSecondary, style = MaterialTheme.typography.labelMedium
                            )
                            OutlinedButton(onClick = {
                                viewModel.setArchiveBrowseOffset(if (browseOffset == null) 0L else null)
                            }, modifier = Modifier.testTag("archive_disk_toggle")) {
                                Text(if (browseOffset == null) "Browse NASA snapshot" else "Back to combined catalog")
                            }
                        }
                    }
                }
                item {
                    // Search Bar
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { viewModel.setSearchQuery(it) },
                        placeholder = { Text("Search", color = TextSecondary) },
                        supportingText = {
                            Text(
                                "Name, TIC/KIC, or method", color = TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.testTag("archive_search_scope")
                            )
                        },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = AccentCyan) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                    Icon(Icons.Default.Clear, contentDescription = tr("Clear"), tint = TextSecondary)
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                            .testTag("archive_search_field"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentCyan,
                            unfocusedBorderColor = TextSecondary.copy(alpha = 0.3f),
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            cursorColor = AccentCyan
                        ),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
                item {
                    // Catalog Filter Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ExoplanetFilter.values().forEach { filter ->
                            val isSelected = selectedFilter == filter
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.setFilter(filter) },
                                label = {
                                    Text(
                                        when (filter) {
                                            ExoplanetFilter.ALL -> filter.title
                                            ExoplanetFilter.PURE_TIC_NO_TOI -> "TIC records"
                                            else -> filter.title
                                        },
                                        color = if (isSelected) DarkBackground else TextPrimary,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = when (filter) {
                                        ExoplanetFilter.PHL_HABITABLE -> AccentGreen
                                        ExoplanetFilter.HABITABLE_ZONE -> AccentCyan
                                        ExoplanetFilter.UNVETTED_NEW_WORLDS -> Color(0xFFE040FB)
                                        ExoplanetFilter.CHEOPS_GAIA -> Color(0xFF00B0FF)
                                        ExoplanetFilter.KEPLER -> Color(0xFFFF9100)
                                        else -> AccentAmber
                                    },
                                    containerColor = DarkSurface
                                ),
                                shape = RoundedCornerShape(8.dp)
                            )
                        }
                    }
                }
                item {
                    // Scientific Transparency Banner
                    Surface(
                        color = when (selectedFilter) {
                            ExoplanetFilter.UNVETTED_NEW_WORLDS -> AccentGreen.copy(alpha = 0.12f)
                            ExoplanetFilter.HABITABLE_ZONE -> AccentCyan.copy(alpha = 0.12f)
                            else -> AccentAmber.copy(alpha = 0.10f)
                        },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        val bannerText = when (selectedFilter) {
                            ExoplanetFilter.UNVETTED_NEW_WORLDS ->
                                "Unvetted Candidates: Transit candidates flagged in archival pipelines (PC/APC status) without confirmed planetary disposition in this snapshot. Individual follow-up history (ExoFOP/TRES/JWST) requires live catalog verification."
                            ExoplanetFilter.HABITABLE_ZONE ->
                                "Circumstellar Habitable Zone Screening: Incident stellar flux and stellar effective temperature satisfy the optimistic reference HZ screening model. Equilibrium temperature alone does NOT establish surface liquid water, which depends on atmospheric pressure, composition, albedo, and greenhouse forcing."
                            ExoplanetFilter.CONFIRMED ->
                                "Confirmation status comes from the indicated catalog or bundled reference, not from this app's screening."
                            ExoplanetFilter.PURE_TIC_NO_TOI ->
                                "A TIC identifier alone does not establish whether the same star has a TOI. Check the source and epoch."
                            else ->
                                "Archive view may combine bundled snapshots and catalog or cached records. A successful fetch does not update every displayed record."
                        }
                        Text(
                            bannerText,
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                if (browseOffset != null) {
                    val page = browsePage?.takeIf { it.retrievedMillis == archiveGeneration && it.offset == browseOffset }
                    when {
                        browseLoading -> item {
                            LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 16.dp))
                        }
                        page == null -> item {
                            Text("NASA snapshot could not be read. The combined catalog is unchanged.",
                                color = AccentAmber, modifier = Modifier.padding(horizontal = 16.dp))
                        }
                        else -> {
                            item {
                                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                                    .testTag("archive_disk_counts")) {
                                    val instant = java.time.Instant.ofEpochMilli(page.retrievedMillis).toString()
                                    val start = if (page.rows.isEmpty()) 0L else page.offset + 1
                                    Text("${tr("NASA snapshot (UTC)")}: $instant", color = TextSecondary,
                                        style = MaterialTheme.typography.labelMedium)
                                    Text("${tr("Matching NASA rows")}: ${page.matchingRows} / ${page.totalRows}", color = TextSecondary)
                                    Text("${tr("Records shown")}: $start–${page.offset + page.rows.size}", color = TextSecondary)
                                    ArchiveDiskPageActions(page.offset, page.nextOffset, viewModel::setArchiveBrowseOffset)
                                }
                            }
                            if (page.matchingRows > 0) item {
                                ArchiveDiskPeriodChart(page.periodBins, page.missingPeriodRows)
                            }
                            items(page.rows, key = { "disk:${it.archiveObjectKey}" }) { candidate ->
                                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp)) {
                                    ExoplanetCandidateCard(candidate, onScanXilon = { tic -> onViewXilonDiscovery(tic) })
                                }
                            }
                            if (page.rows.isNotEmpty()) item {
                                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                                    ArchiveDiskPageActions(page.offset, page.nextOffset, viewModel::setArchiveBrowseOffset)
                                }
                            }
                        }
                    }
                } else when (val state = uiState) {
                    ExoplanetUiState.Loading -> item {
                        Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = AccentCyan)
                                Spacer(modifier = Modifier.height(12.dp))
                                Text("Preparing the combined catalog from storage…", color = TextSecondary)
                            }
                        }
                    }
                    is ExoplanetUiState.Error -> item {
                        Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                                Text("Could not prepare the combined catalog", color = AccentRed, style = MaterialTheme.typography.titleMedium)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(state.message, color = TextSecondary, style = MaterialTheme.typography.labelMedium)
                                Spacer(modifier = Modifier.height(16.dp))
                                Button(
                                    onClick = { viewModel.loadCandidates() },
                                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan)
                                ) {
                                    Text("Retry", color = DarkBackground)
                                }
                            }
                        }
                    }
                    is ExoplanetUiState.Success -> {
                        val displayed = state.displayedCandidates
                        val originCounts = displayed.groupingBy(RechartsDashboardHtmlBuilder::archiveOrigin).eachCount()
                        val originSummary = RechartsDashboardHtmlBuilder.ArchiveOrigin.entries.joinToString(" • ") {
                            RechartsDashboardHtmlBuilder.archiveOriginLabel(it, archiveLanguage) + ": " + (originCounts[it] ?: 0)
                        }
                        val displayedUnvetted = displayed.count { archivePopulationFlags(it).unvetted }
                        item {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                                    .testTag("archive_combined_counts"),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    "${tr("Records shown")}: ${if (displayed.isEmpty()) 0L else state.offset + 1}–${state.offset + displayed.size}",
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Text("${tr("Matching combined records")}: ${state.matchingCount} / ${state.allCount}",
                                    color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                                ArchiveCombinedPageActions(state.offset, state.nextOffset, viewModel::setCombinedArchiveOffset)
                                Text(
                                    originSummary,
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.labelSmall
                                )
                                if (displayedUnvetted > 0) {
                                    Text(
                                        "${tr("Unvetted rows shown")}: $displayedUnvetted",
                                        color = AccentGreen,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }

                        items(displayed, key = { com.synthesis.data.repository.exoplanet.mixedCatalogIdentity(it) }) { candidate ->
                            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp)) {
                                ExoplanetCandidateCard(
                                    candidate = candidate,
                                    onScanXilon = { tic -> onViewXilonDiscovery(tic) }
                                )
                            }
                        }

                        if (displayed.isNotEmpty() && (state.offset > 0L || state.nextOffset != null)) {
                            item {
                                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                                    ArchiveCombinedPageActions(state.offset, state.nextOffset,
                                        viewModel::setCombinedArchiveOffset, footer = true)
                                }
                            }
                        }
                        if (displayed.isEmpty()) {
                            item {
                                Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp), contentAlignment = Alignment.Center) {
                                    Text("No exoplanets match your current search or filter.", color = TextSecondary)
                                }
                            }
                        }
                    }
                }
            }

            if (pullToRefreshState.isRefreshing) {
                PullToRefreshContainer(
                    state = pullToRefreshState,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .testTag("pull_to_refresh_indicator"),
                    containerColor = Color(0xFF0F172A),
                    contentColor = AccentCyan
                )
            }
        }
    }
}

private fun archiveSyncPhaseLabel(context: android.content.Context, phase: CatalogRefreshPhase): String =
    context.getString(when (phase) {
        CatalogRefreshPhase.CHECKING_LOCAL_RECOVERY -> R.string.archive_sync_checking
        CatalogRefreshPhase.COUNTING -> R.string.archive_sync_counting
        CatalogRefreshPhase.FETCHING -> R.string.archive_sync_fetching
        CatalogRefreshPhase.RECHECKING_COUNT -> R.string.archive_sync_rechecking
        CatalogRefreshPhase.SEALING -> R.string.archive_sync_sealing
        CatalogRefreshPhase.MERGING -> R.string.archive_sync_merging
    })

@Composable
internal fun ArchiveRefreshStatus(
    context: android.content.Context,
    busy: Boolean,
    progress: CatalogRefreshProgress?,
    failure: CatalogRefreshProgress?,
    error: String?,
    idleText: String,
    localCacheUnverified: Boolean = false,
    legacyCacheRetained: Boolean = false,
) {
    val progressStyle = MaterialTheme.typography.labelMedium
    if (busy) {
        val phase = progress?.phase?.let { archiveSyncPhaseLabel(context, it) }
            ?: context.getString(R.string.archive_sync_starting)
        val stage = listOfNotNull(phase, progress?.table).joinToString(" · ")
        Text(stage, modifier = Modifier.testTag("archive_refresh_phase")
            .semantics { liveRegion = LiveRegionMode.Polite }, color = AccentCyan, style = progressStyle)
        if (progress != null) {
            val fetched = progress.fetchedRows
            val expected = progress.expectedRows
            if (fetched != null && expected != null)
                Text(context.getString(R.string.archive_sync_rows, fetched, expected),
                    modifier = Modifier.testTag("archive_refresh_row_counts"), color = TextSecondary, style = progressStyle)
            Text(context.getString(R.string.archive_sync_tables, progress.completedTables, progress.totalTables),
                color = TextSecondary, style = MaterialTheme.typography.labelSmall)
        }
    } else if (error != null) {
        Text(idleText, color = TextSecondary, style = MaterialTheme.typography.labelSmall)
        val stage = failure?.phase?.let { archiveSyncPhaseLabel(context, it) }
        val detail = listOfNotNull(stage, failure?.table, error.take(260)).joinToString(" · ")
        Text(context.getString(R.string.archive_sync_failed_detail, detail),
            modifier = Modifier.testTag("archive_refresh_failure").semantics { liveRegion = LiveRegionMode.Polite }, color = AccentRed, style = progressStyle)
    } else {
        Text(idleText, color = TextSecondary, style = MaterialTheme.typography.labelSmall)
        if (localCacheUnverified) Text(context.getString(R.string.archive_sync_unverified_cache),
            modifier = Modifier.testTag("archive_refresh_unverified_cache").semantics { liveRegion = LiveRegionMode.Polite },
            color = AccentAmber, style = progressStyle)
    }
    if (legacyCacheRetained && !busy) Text(context.getString(R.string.archive_sync_legacy_retained),
        modifier = Modifier.testTag("archive_refresh_legacy_cache"), color = AccentAmber, style = progressStyle)
}

@Composable
internal fun ArchiveDiskPeriodChart(counts: List<Long>, missing: Long) {
    val labels = listOf("<1", "1–<10", "10–<100", "100–<1,000", "≥1,000")
    require(counts.size == labels.size)
    val largest = (counts.maxOrNull() ?: 0L).coerceAtLeast(1L).toDouble()
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
        .testTag("archive_disk_period_distribution"), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text("Orbital periods across NASA matches (days)", color = AccentCyan,
            style = MaterialTheme.typography.titleSmall)
        Text("Bars relative to the most populated interval", color = TextSecondary,
            style = MaterialTheme.typography.labelSmall)
        counts.forEachIndexed { index, count ->
            Text("${labels[index]}: $count", color = TextPrimary, style = MaterialTheme.typography.labelMedium)
            LinearProgressIndicator(progress = { (count / largest).toFloat() },
                modifier = Modifier.fillMaxWidth())
        }
        Text("${tr("Unknown or invalid period")}: $missing", color = TextSecondary,
            style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ArchiveCombinedPageActions(offset: Long, next: Long?, setOffset: (Long) -> Unit, footer: Boolean = false) {
    if (offset == 0L && next == null) return
    val suffix = if (footer) "_footer" else ""
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (offset > 0L) OutlinedButton(
            onClick = { setOffset((offset - com.synthesis.viewmodel.exoplanet.ARCHIVE_BROWSE_PAGE_SIZE).coerceAtLeast(0L)) },
            modifier = Modifier.weight(1f).testTag("archive_combined_previous$suffix")
        ) { Text("Previous catalog page") }
        if (next != null) OutlinedButton(
            onClick = { setOffset(next) }, modifier = Modifier.weight(1f).testTag("archive_combined_next$suffix")
        ) { Text("Next catalog page") }
    }
}

@Composable
private fun ArchiveDiskPageActions(offset: Long, next: Long?, setOffset: (Long) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        if (offset > 0) OutlinedButton(
            onClick = { setOffset((offset - com.synthesis.viewmodel.exoplanet.ARCHIVE_BROWSE_PAGE_SIZE).coerceAtLeast(0L)) },
            modifier = Modifier.testTag("archive_disk_previous")
        ) { Text("Previous NASA page") }
        if (next != null) OutlinedButton(
            onClick = { setOffset(next) }, modifier = Modifier.testTag("archive_disk_next")
        ) { Text("Next NASA page") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExoplanetCandidateCard(
    candidate: ExoplanetCandidate,
    onScanXilon: (String) -> Unit = {}
) {
    var expanded by remember(candidate.archiveObjectKey, candidate.toiId, candidate.ticId) { mutableStateOf(false) }
    val populationFlags = archivePopulationFlags(candidate, applySingleStarHabitableZone = !candidate.isCircumbinary)
    val similarity = archiveRadiusTemperatureSimilarity(candidate)
    val radius = presentedArchiveRadius(candidate)
    val provenanceLabel = RechartsDashboardHtmlBuilder.archiveOriginLabel(
        RechartsDashboardHtmlBuilder.archiveOrigin(candidate), LocalAppLanguage.current,
    )

    Card(
        modifier = Modifier.fillMaxWidth().testTag("archive_record_card"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {

            // The title and identifiers own all available width. Provenance and
            // disposition never compete with them for horizontal space.
            Text(
                candidate.toiId, color = TextPrimary, style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth().testTag("archive_record_title")
            )
            val identifiers = archiveCardIdentifiers(candidate)
            if (identifiers.isNotEmpty()) {
                Text(
                    identifiers.joinToString(" • "), color = TextSecondary,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.fillMaxWidth().testTag("archive_record_identifiers")
                )
            }

            Spacer(Modifier.height(6.dp))
            // Give provenance and disposition definite widths instead of
            // FlowRow's intrinsic badge constraints (a clipped label was
            // reproduced by the API 31/32 instrumented 320 dp test).
            // On narrow layouts or large fonts, each text can use an entire row.
            val sourceLabel = archiveCardSourceLabel(candidate)
            val originText = listOfNotNull(tr(provenanceLabel), sourceLabel?.let { tr(it) }).joinToString(" • ")
            BoxWithConstraints(Modifier.fillMaxWidth().testTag("archive_record_badges")) {
                val sideBySide = maxWidth / LocalDensity.current.fontScale >= 360.dp
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (sideBySide) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ArchiveStatusLabel(originText, Color(candidate.catalogSource.badgeColorHex),
                                containerModifier = Modifier.weight(2f), textModifier = Modifier.testTag("archive_record_provenance"))
                            DispositionBadge(candidate.disposition, Modifier.testTag("archive_record_disposition"),
                                containerModifier = Modifier.weight(1f), fullWidthText = true)
                        }
                    } else {
                        ArchiveStatusLabel(originText, Color(candidate.catalogSource.badgeColorHex),
                            containerModifier = Modifier.fillMaxWidth(), textModifier = Modifier.testTag("archive_record_provenance"))
                        DispositionBadge(candidate.disposition, Modifier.testTag("archive_record_disposition"),
                            containerModifier = Modifier.fillMaxWidth(), fullWidthText = true)
                    }
                    if (candidate.catalogSource == ExoplanetCatalogSource.PURE_TIC_CATALOG) {
                        ArchiveStatusLabel(if (candidate.officialToiId == null) "TIC • TOI status not established" else "TIC with catalog TOI match",
                            Color(0xFFFF5252), containerModifier = Modifier.fillMaxWidth(), bold = true)
                    }
                    if (populationFlags.inHabitableZone) {
                        ArchiveStatusLabel("HABITABLE ZONE", AccentCyan, containerModifier = Modifier.fillMaxWidth())
                    }
                    similarity?.let { esi ->
                        if (esi >= 0.70f) {
                            ArchiveStatusLabel("${tr("Radius–Teq similarity")}: ${String.format(Locale.US, "%.2f", esi)} / 1",
                                AccentGreen, containerModifier = Modifier.fillMaxWidth())
                        }
                    }
                    if (populationFlags.unvetted && candidate.catalogSource != ExoplanetCatalogSource.PURE_TIC_CATALOG) {
                        ArchiveStatusLabel("UNVETTED SIGNAL", AccentAmber, containerModifier = Modifier.fillMaxWidth())
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Preserve a readable minimum width instead of forcing four tiny
            // weighted columns on narrow displays or at larger font scales.
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = if (maxWidth / LocalDensity.current.fontScale >= 360.dp) 4 else 2
                FlowRow(
                    modifier = Modifier.fillMaxWidth().testTag("archive_record_metrics"),
                    maxItemsInEachRow = columns,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MetricColumn(
                        if (radius.estimated) "EST. RADIUS" else "RADIUS",
                        radius.formattedValue,
                        if (radius.estimated) AccentAmber else if (radius.valueEarth != null) AccentCyan else TextSecondary,
                        Modifier.weight(1f)
                    )

                    candidate.orbitalPeriodDays?.takeIf { it.isFinite() && it > 0.0 }?.let {
                        MetricColumn("PERIOD", "${String.format(Locale.US, "%.1f", it)} d", AccentAmber, Modifier.weight(1f))
                    } ?: MetricColumn("PERIOD", "N/A", TextSecondary, Modifier.weight(1f))

                    candidate.equilibriumTempK?.takeIf { it.isFinite() && it > 0.0 }?.let {
                        MetricColumn("TEMP", "${it.toInt()} K", if (candidate.isInHabitableZone) AccentCyan else TextPrimary, Modifier.weight(1f))
                    } ?: MetricColumn(
                        if (candidate.effectiveTempK != null || candidate.discoveryMethod.equals("Imaging", true))
                            stringResource(R.string.exoplanet_temperature_effective_model) else "TEMP",
                        candidate.effectiveTempK?.takeIf { it.isFinite() && it > 0 }?.let { "${it.toInt()} K" } ?: "N/A",
                        TextSecondary, Modifier.weight(1f)
                    )

                    MetricColumn("TRIAGE", tr("Not rated"), TextSecondary, Modifier.weight(1f))
                }
            }

            // Expand / Collapse Action & Direct Scan Button
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth().testTag("archive_record_actions"),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TextButton(
                    onClick = { expanded = !expanded },
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Text(if (expanded) "Hide Analysis" else "View Astrophysical Analysis", color = AccentCyan, style = MaterialTheme.typography.labelMedium)
                }

                candidate.stellarTessMagnitude?.takeIf { it.isFinite() }?.let {
                    Text("${if (candidate.photometricBand in setOf("UNKNOWN", "Catalog_Mag")) tr("Mag (band unknown)") else candidate.photometricBand}: ${String.format(Locale.US, "%.1f", it)}", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                }

                val rawTic = candidate.ticId.replace("TIC", "", ignoreCase = true).trim()
                if (rawTic.matches(Regex("[0-9]+")) && (rawTic.toLongOrNull() ?: 0L) > 0L) {
                    FilledTonalButton(
                        onClick = { onScanXilon(rawTic) },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (candidate.catalogSource == ExoplanetCatalogSource.PURE_TIC_CATALOG) Color(0xFFFF1744).copy(alpha = 0.25f) else AccentCyan.copy(alpha = 0.2f),
                            contentColor = if (candidate.catalogSource == ExoplanetCatalogSource.PURE_TIC_CATALOG) Color(0xFFFF5252) else AccentCyan
                        ),
                        shape = RoundedCornerShape(6.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(12.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("SCAN XILON", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Expanded Astrophysical Details
            if (expanded) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = TextSecondary.copy(alpha = 0.15f))

                Text(
                    "${tr("Radius source")}: ${tr(radius.sourceLabel)}",
                    color = TextSecondary, style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "${tr("Record source")}: ${candidate.catalogSource.displayName} · ${tr(provenanceLabel)}",
                    color = TextSecondary, style = MaterialTheme.typography.bodySmall
                )
                candidate.archiveTable?.takeIf { it.isNotBlank() }?.let {
                    Text("${tr("Archive table")}: $it", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                candidate.archiveRetrievedAtMillis?.takeIf { it > 0L }?.let { capturedAt ->
                    val utc = java.time.Instant.ofEpochMilli(capturedAt).toString()
                    Text("${tr("Record retrieved")}: $utc", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                candidate.planetMassEarth?.takeIf { it.isFinite() && it > 0 }?.let {
                    Text("${tr("Mass reference")}: ${String.format(Locale.US, "%.3f", it)} M⊕ • ${candidate.nasaMassProvenance.orEmpty()}",
                        color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                if (candidate.planetMassEarth == null && !candidate.nasaMassProvenance.isNullOrBlank()) {
                    Text("${tr("No measured mass")}: ${candidate.nasaMassProvenance}",
                        color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                if (candidate.isCircumbinary) {
                    Text(tr("Single-star habitable zone not applicable"), color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                candidate.parameterReferences.toSortedMap().forEach { (field, reference) ->
                    Text("$field: $reference", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                if (similarity != null) {
                    Text(
                        "Radius–Teq similarity compares catalog radius and equilibrium temperature against 1 Earth radius and 255 K. It is not a probability of habitability.",
                        color = TextSecondary, style = MaterialTheme.typography.bodySmall
                    )
                }
                Text(
                    "No calibrated triage probability is available. Catalog values and independent estimates can differ.",
                    color = TextSecondary, style = MaterialTheme.typography.bodySmall
                )

                Spacer(modifier = Modifier.height(8.dp))
                candidate.stellarDistancePc?.let {
                    Text("Distance from Earth: ${String.format(Locale.US, "%.1f", it)} parsecs (~${(it * 3.26156).toInt()} light-years)", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                }
                candidate.stellarEffTempK?.let {
                    Text("Host Star Teff: ${it.toInt()} K (${spectralTypeEstimate(it)})", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                }
                candidate.transitDepthPpm?.takeIf { it.isFinite() && it > 0.0 && it < 1_000_000.0 }?.let {
                    Text("Transit Depth: ${it.toInt()} ppm (dimming fraction: ${String.format(Locale.US, "%.4f", it / 10000.0)}%)", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                }
                candidate.discoveryMethod?.let {
                    Text("Method: $it", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                }

                Spacer(modifier = Modifier.height(10.dp))
                val uriHandler = LocalUriHandler.current
                val cleanTicForLink = candidate.ticId.replace("TIC", "", ignoreCase = true).trim()
                val encodedName = remember(candidate.toiId) {
                    runCatching { URLEncoder.encode(candidate.toiId, "UTF-8") }.getOrDefault(candidate.toiId)
                }
                val encodedIdent = remember(cleanTicForLink, candidate.toiId) {
                    val q = if (cleanTicForLink.isNotBlank() && cleanTicForLink.all { it.isDigit() }) "TIC $cleanTicForLink" else candidate.toiId
                    runCatching { URLEncoder.encode(q, "UTF-8") }.getOrDefault(q)
                }
                val archiveLinks = buildList {
                    if (cleanTicForLink.isNotBlank() && cleanTicForLink.all { it.isDigit() }) {
                        add("ExoFOP-TESS" to "https://exofop.ipac.caltech.edu/tess/target.php?id=$cleanTicForLink")
                    }
                    add("NASA Archive" to "https://exoplanetarchive.ipac.caltech.edu/overview/$encodedName")
                    add("MAST Portal" to "https://mast.stsci.edu/portal/Mashup/Clients/Mast/Portal.html?searchQuery=$encodedIdent")
                    add("SIMBAD" to "https://simbad.cds.unistra.fr/simbad/sim-id?Ident=$encodedIdent")
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    archiveLinks.forEach { (label, url) ->
                        AssistChip(
                            onClick = { runCatching { uriHandler.openUri(url) } },
                            label = { Text(label, color = AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                            leadingIcon = {
                                Icon(
                                    Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = tr(label),
                                    tint = AccentCyan,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.45f))
                        )
                    }
                }
            }
        }
    }
}

/** Presentation only; never change catalogue identity or filter membership. */
internal fun archiveCardIdentifiers(candidate: ExoplanetCandidate): List<String> {
    val title = candidate.toiId.trim()
    val tic = candidate.ticId.trim().takeIf { it.isNotBlank() }?.let {
        if (it.all(Char::isDigit)) "TIC $it" else it
    }
    val kic = candidate.kicId?.trim()?.takeIf { it.isNotBlank() }?.let {
        if (it.all(Char::isDigit)) "KIC $it" else it
    }
    fun key(value: String) = value.trim().uppercase(Locale.ROOT).replace(Regex("\\s+"), "")
    return listOfNotNull(tic, candidate.officialToiId, kic, candidate.officialKoiId)
        .filter { it.isNotBlank() && key(it) != key(title) }.distinctBy(::key)
}

internal fun archiveCardSourceLabel(candidate: ExoplanetCandidate): String? {
    val confirmedBadge = candidate.disposition in setOf(
        TfopwgDisposition.CONFIRMED, TfopwgDisposition.CP, TfopwgDisposition.KP,
        TfopwgDisposition.CONFIRMED_BENCHMARK
    )
    return when {
        confirmedBadge && candidate.catalogSource == ExoplanetCatalogSource.CONFIRMED -> null
        confirmedBadge && candidate.catalogSource == ExoplanetCatalogSource.CONFIRMED_BENCHMARK -> "Benchmark"
        else -> candidate.catalogSource.displayName
    }
}

@Composable
private fun ArchiveStatusLabel(
    label: String,
    color: Color,
    containerModifier: Modifier,
    textModifier: Modifier = Modifier,
    bold: Boolean = false
) {
    Surface(modifier = containerModifier, color = color.copy(alpha = 0.2f), shape = RoundedCornerShape(6.dp)) {
        Text(
            label,
            color = color,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp).then(textModifier),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (bold) FontWeight.Bold else null
        )
    }
}

@Composable
fun DispositionBadge(
    disposition: TfopwgDisposition,
    modifier: Modifier = Modifier,
    containerModifier: Modifier = Modifier,
    fullWidthText: Boolean = false
) {
    val (color, label) = when (disposition) {
        TfopwgDisposition.PC, TfopwgDisposition.CANDIDATE -> AccentCyan to "CANDIDATE"
        TfopwgDisposition.APC -> AccentAmber to "AMBIGUOUS"
        TfopwgDisposition.CONFIRMED, TfopwgDisposition.CP, TfopwgDisposition.KP,
        TfopwgDisposition.CONFIRMED_BENCHMARK -> AccentGreen to "CONFIRMED"
        TfopwgDisposition.FP, TfopwgDisposition.FA -> AccentRed to "FALSE POSITIVE"
        else -> TextSecondary to disposition.name
    }
    Surface(modifier = containerModifier, color = color.copy(alpha = 0.2f), shape = RoundedCornerShape(6.dp)) {
        Text(
            label,
            color = color,
            modifier = (if (fullWidthText) Modifier.fillMaxWidth() else Modifier).padding(horizontal = 6.dp, vertical = 2.dp).then(modifier),
            style = MaterialTheme.typography.labelSmall
        )
    }
}

private fun spectralTypeEstimate(teff: Double): String = when {
    teff > 7500 -> "A-type star"
    teff > 6000 -> "F-type star"
    teff > 5200 -> "G-type star (Sun-like)"
    teff > 3700 -> "K-type dwarf"
    else -> "M-type red dwarf"
}
