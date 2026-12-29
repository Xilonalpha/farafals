package com.synthesis.ui.screens.xilon

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import com.synthesis.ui.i18n.trNow
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.synthesis.data.local.entity.XilonDiscoveryEntity
import com.synthesis.data.service.ai.AstrophysicsAiService
import com.synthesis.domain.model.validation.PreReportValidationDossier
import com.synthesis.domain.model.validation.ValidationStatus
import com.synthesis.domain.model.xilon.*
import com.synthesis.ui.components.exoplanet.Tic141913165RechartsView
import com.synthesis.ui.components.exoplanet.Tic167418703RechartsView
import com.synthesis.ui.theme.*
import com.synthesis.viewmodel.xilon.XilonUiState
import com.synthesis.viewmodel.xilon.XilonViewModel
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

enum class ChartEngine(val label: String) {
    RECHARTS("Recharts (Web)"),
    NATIVE_CANVAS("Canvas Nativ")
}

enum class BinningMode(val binCount: Int) {
    RAW(0), BIN_64(64), BIN_32(32)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XilonDiscoveryScreen(
    onNavigateBack: () -> Unit,
    initialScanTic: String? = null,
    scanInitialTic: Boolean = true,
    viewModel: XilonViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val fontScale = LocalDensity.current.fontScale
    val compactInput = fontScale <= 1.15f
    // Keep the fixed toolbar to one line on the narrow, enlarged layout.
    // The full brand remains immediately available in the scrollable details.
    val shortTitle = fontScale > 1.3f && LocalConfiguration.current.screenWidthDp < 420

    val uiState by viewModel.uiState.collectAsState()
    val savedDiscoveries by viewModel.savedDiscoveries.collectAsState()
    val aiAnalysis by viewModel.aiAnalysis.collectAsState()
    val isAnalyzingWithAi by viewModel.isAnalyzingWithAi.collectAsState()
    val chatMessages by viewModel.chatMessages.collectAsState()
    val isChatResponding by viewModel.isChatResponding.collectAsState()
    val isApiKeySet by viewModel.isApiKeySet.collectAsState()
    val isGroqConfigured by viewModel.isGroqConfigured.collectAsState()
    val isMistralConfigured by viewModel.isMistralConfigured.collectAsState()
    val activeAiModel by viewModel.activeAiModel.collectAsState()
    val sparkReport by viewModel.sparkReport.collectAsState()
    val sparkFailed by viewModel.sparkFailed.collectAsState()
    val isSparkRunning by viewModel.isSparkRunning.collectAsState()

    val dipScanReport by viewModel.dipScanReport.collectAsState()
    val selectedDip by viewModel.selectedDip.collectAsState()
    val dipSensitivitySigma by viewModel.dipSensitivitySigma.collectAsState()
    val isDipHighlightActive by viewModel.isDipHighlightActive.collectAsState()

    val isLiveStreamActive by viewModel.isLiveStreamActive.collectAsState()
    val liveScanSector by viewModel.liveScanSector.collectAsState()
    val livePhotonsPerSec by viewModel.livePhotonsPerSec.collectAsState()
    val lastDiscoveredCandidate by viewModel.lastDiscoveredCandidate.collectAsState()
    val sessionDetectionsCount by viewModel.sessionDetectionsCount.collectAsState()

    val ticPage by viewModel.ticPage.collectAsState()
    val filteredTicCandidates = ticPage.rows
    val ticSearchQuery by viewModel.ticSearchQuery.collectAsState()
    val ticHabitableOnly by viewModel.ticHabitableOnly.collectAsState()
    val ticTypeFilter by viewModel.ticTypeFilter.collectAsState()
    val ticSortOption by viewModel.ticSortOption.collectAsState()
    val mastWorkManagerStatus by viewModel.mastWorkManagerStatus.collectAsState()

    val trl9Dossier by viewModel.trl9Dossier.collectAsState()
    val isTrl9Running by viewModel.isTrl9Running.collectAsState()

    val fitsBlsResult by viewModel.fitsBlsResult.collectAsState()
    val isFitsBlsRunning by viewModel.isFitsBlsRunning.collectAsState()
    val fitsBlsError by viewModel.fitsBlsError.collectAsState()
    val realVettingAudit by viewModel.realVettingAudit.collectAsState()
    val isRealVettingLoading by viewModel.isRealVettingLoading.collectAsState()
    val skyCutout by viewModel.skyCutout.collectAsState()
    val isSkyCutoutLoading by viewModel.isSkyCutoutLoading.collectAsState()
    val activeSkySurvey by viewModel.activeSkySurvey.collectAsState()
    val transitPlannerSnapshot by viewModel.transitPlannerSnapshot.collectAsState()
    val isTransitPlannerLoading by viewModel.isTransitPlannerLoading.collectAsState()
    val transitPlannerError by viewModel.transitPlannerError.collectAsState()
    val apiKeysState by viewModel.apiKeysState.collectAsState()

    var ticInput by remember { mutableStateOf(initialScanTic ?: "25155310") }
    var targetListTab by remember { mutableIntStateOf(0) } // 0 = CATALOG TIC / TOI, 1 = RECOMANDĂRI NASA, 2 = TRANZITURI AZI


    var showApiKeyDialog by remember { mutableStateOf(false) }
    var showKeysSettingsDialog by remember { mutableStateOf(false) }
    var showTrl9Dialog by remember { mutableStateOf(false) }
    var showFullscreenChat by remember { mutableStateOf(false) }
    var fullscreenAiInitialTab by remember { mutableIntStateOf(0) }
    var exoFopPreviewPayload by remember { mutableStateOf<Pair<String, String>?>(null) }

    LaunchedEffect(initialScanTic) {
        if (!initialScanTic.isNullOrBlank()) {
            ticInput = initialScanTic
            if (scanInitialTic) viewModel.runScan(initialScanTic)
        }
    }

    if (showApiKeyDialog) {
        AiModelConfigDialog(
            isGroqConfigured = isGroqConfigured,
            isMistralConfigured = isMistralConfigured,
            isNasaConfigured = apiKeysState.isNasaConfigured,
            activeModelId = activeAiModel,
            availableModels = viewModel.availableAiModels,
            onSelectModel = { viewModel.selectAiModel(it) },
            onOpenApiKeysSettings = {
                showApiKeyDialog = false
                showKeysSettingsDialog = true
            },
            onDismiss = { showApiKeyDialog = false }
        )
    }

    if (showKeysSettingsDialog) {
        com.synthesis.ui.components.ApiKeysSettingsDialog(
            currentState = apiKeysState,
            onSaveKeys = { groq, mistral, nasa, onResult ->
                viewModel.saveApiKeys(groq, mistral, nasa) { ok ->
                    if (ok) {
                        Toast.makeText(context, trNow("Cheile API personale au fost salvate local!"), Toast.LENGTH_SHORT).show()
                    }
                    onResult(ok)
                }
            },
            onClearAll = { onResult ->
                viewModel.clearApiKeys { ok ->
                    if (ok) {
                        Toast.makeText(context, trNow("Cheile API salvate au fost șterse."), Toast.LENGTH_SHORT).show()
                    }
                    onResult(ok)
                }
            },
            onDismiss = { showKeysSettingsDialog = false }
        )
    }

    if (showTrl9Dialog) {
        Trl9FlightReadinessDialog(
            dossier = trl9Dossier,
            isRunning = isTrl9Running,
            onRunSuite = { viewModel.runTrl9Qualification() },
            onExportMarkdown = {
                val md = viewModel.exportTrl9DossierMarkdown()
                exoFopPreviewPayload = Pair("VALIDARE ASTROFIZICĂ V&V (MARKDOWN)", md)
            },
            onExportJson = {
                val js = viewModel.exportTrl9DossierJson()
                exoFopPreviewPayload = Pair("VALIDARE ASTROFIZICĂ V&V (JSON)", js)
            },
            onDismiss = { showTrl9Dialog = false }
        )
    }

    val currentActiveResult: XilonDetectionResult? = when (val st = uiState) {
        is XilonUiState.Success -> st.result
        is XilonUiState.Idle -> st.lastResult
        else -> null
    }

    if (showFullscreenChat && currentActiveResult != null) {
        AiFullscreenChatDialog(
            res = currentActiveResult,
            messages = chatMessages,
            isResponding = isChatResponding,
            onSendMessage = { viewModel.askAi(it) },
            onDismiss = { showFullscreenChat = false },
            analysis = aiAnalysis,
            isAnalyzing = isAnalyzingWithAi,
            initialTab = fullscreenAiInitialTab,
            onReAnalyze = { viewModel.runAiAnalysis(currentActiveResult) }
        )
    }

    exoFopPreviewPayload?.let { (formatTitle, content) ->
        ExoFopExportPreviewDialog(
            title = formatTitle,
            content = content,
            onCopy = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText(formatTitle, content))
                Toast.makeText(context, trNow("Raportul a fost copiat în Clipboard!"), Toast.LENGTH_SHORT).show()
            },
            onShare = {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, formatTitle)
                    putExtra(Intent.EXTRA_TEXT, content)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Distribuie Raportul Științific"))
            },
            onDismiss = { exoFopPreviewPayload = null }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (shortTitle) "XILON" else "XILON DISCOVERY",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = AccentCyan,
                        fontSize = 15.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.testTag("xilon_title")
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("xilon_back_button")
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = tr("Înapoi"),
                            tint = TextPrimary
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            showTrl9Dialog = true
                            if (trl9Dossier == null) {
                                viewModel.runTrl9Qualification()
                            }
                        },
                        modifier = Modifier.testTag("xilon_trl9_button")
                    ) {
                        Icon(
                            Icons.Default.Verified,
                            contentDescription = tr("Validare Astrofizică V&V"),
                            tint = Color(0xFF00E676)
                        )
                    }
                    IconButton(
                        onClick = { showApiKeyDialog = true },
                        modifier = Modifier.testTag("xilon_ai_model_button")
                    ) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = tr("Configurare Groq & Mistral AI"),
                            tint = if (isApiKeySet) AccentCyan else AccentAmber
                        )
                    }
                    IconButton(
                        onClick = { viewModel.runScan(ticInput) },
                        modifier = Modifier.testTag("xilon_refresh_button")
                    ) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = tr("Rescanează TIC"),
                            tint = TextPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground)
            )
        },
        containerColor = DarkBackground
    ) { padding ->
        val list = androidx.compose.foundation.lazy.rememberLazyListState()
        var pendingTicStart by remember { mutableStateOf<Int?>(null) }
        fun anchorPage() {
            pendingTicStart = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "tic_navigation" }
                ?.let { (it.index - filteredTicCandidates.size).coerceAtLeast(0) }
        }
        LaunchedEffect(ticPage.offset, ticPage.loading, ticPage.failed) {
            if (!ticPage.loading) {
                pendingTicStart?.let { list.scrollToItem(it) }
                pendingTicStart = null
            }
        }
        LazyColumn(
            state = list,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
                .testTag("xilon_content"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 36.dp)
        ) {
            if (savedDiscoveries.isNotEmpty()) {
                item {
                    SavedDiscoveriesCard(
                        discoveries = savedDiscoveries,
                        onSelect = { entity ->
                            ticInput = entity.ticId
                            viewModel.runScan(entity.ticId, entity.periodDays)
                        },
                        onDelete = { id -> viewModel.deleteSaved(id) },
                        onExportAllJson = {
                            coroutineScope.launch {
                                val json = viewModel.exportAllDiscoveriesExoFopJson()
                                exoFopPreviewPayload = Pair("NASA ExoFOP-TESS JSON DOSSIER", json)
                            }
                        },
                        onExportAllCsv = {
                            coroutineScope.launch {
                                val csv = viewModel.exportAllDiscoveriesExoFopCsv()
                                exoFopPreviewPayload = Pair("NASA ExoFOP-TESS CSV TABLE", csv)
                            }
                        }
                    )
                }
            }

            // Target Star Input & Mode Selection Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, DarkBorder)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = ticInput,
                                onValueChange = { ticInput = it },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("xilon_tic_input"),
                                singleLine = true,
                                label = { Text("TESS Input Catalog (TIC ID)", fontSize = 11.sp) },
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = AccentCyan,
                                    unfocusedBorderColor = DarkBorder,
                                    focusedTextColor = TextPrimary,
                                    unfocusedTextColor = TextPrimary,
                                    focusedContainerColor = DarkBackground,
                                    unfocusedContainerColor = DarkBackground
                                ),
                                shape = RoundedCornerShape(8.dp)
                            )

                            Button(
                                onClick = { viewModel.runScan(ticInput) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AccentCyan,
                                    contentColor = Color.Black
                                ),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = if (compactInput) 12.dp else 16.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("xilon_scan_button")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("SCAN", fontWeight = FontWeight.ExtraBold)
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        val scrollTabs = LocalDensity.current.fontScale > 1.3f
                        Row(
                            modifier = Modifier.fillMaxWidth().then(
                                if (scrollTabs) Modifier.horizontalScroll(rememberScrollState()) else Modifier
                            ),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val isPureSelected = targetListTab == 0
                            Surface(
                                modifier = Modifier
                                    .then(if (scrollTabs) Modifier else Modifier.weight(1f))
                                    .heightIn(min = 48.dp)
                                    .selectable(selected = isPureSelected, role = Role.Tab, onClick = { targetListTab = 0 })
                                    .testTag("tab_pure_tic"),
                                color = if (isPureSelected) Color(0xFF3B1219) else DarkBackground,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isPureSelected) Color(0xFFFF1744) else DarkBorder
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "🪐 TIC / TOI (${ticPage.total})",
                                        color = if (isPureSelected) Color(0xFFFF5252) else TextSecondary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            val isNasaSelected = targetListTab == 1
                            Surface(
                                modifier = Modifier
                                    .then(if (scrollTabs) Modifier else Modifier.weight(1f))
                                    .heightIn(min = 48.dp)
                                    .selectable(selected = isNasaSelected, role = Role.Tab, onClick = { targetListTab = 1 })
                                    .testTag("tab_nasa_curated"),
                                color = if (isNasaSelected) AccentCyan.copy(alpha = 0.16f) else DarkBackground,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isNasaSelected) AccentCyan else DarkBorder
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "🛰️ ${tr("Local presets")} (${viewModel.curatedTargets.size})",
                                        color = if (isNasaSelected) AccentCyan else TextSecondary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.5.sp
                                    )
                                }
                            }

                            val isPlannerSelected = targetListTab == 2
                            Surface(
                                modifier = Modifier
                                    .then(if (scrollTabs) Modifier else Modifier.weight(1f))
                                    .heightIn(min = 48.dp)
                                    .selectable(selected = isPlannerSelected, role = Role.Tab, onClick = { targetListTab = 2 })
                                    .testTag("tab_transit_planner"),
                                color = if (isPlannerSelected) AccentGreen.copy(alpha = 0.18f) else DarkBackground,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (isPlannerSelected) AccentGreen else DarkBorder
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "🔭 TRANZITURI",
                                        color = if (isPlannerSelected) AccentGreen else TextSecondary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.5.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Active Detection Results Section (Scanning / Error / Success / LastResult)
            when (val state = uiState) {
                is XilonUiState.Scanning -> {
                    item {
                        ScanningProgressCard(state = state)
                    }
                }
                is XilonUiState.Error -> {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth().testTag("xilon_scan_error"),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF2D0E14)),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFFFF1744))
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = Color(0xFFFF5252))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        trNow(if (state.eventChoices.isNotEmpty()) "SELECTARE SEMNAL MAST" else "SCANARE NECONCLUDENTĂ / XILON"),
                                        color = Color(0xFFFF5252),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(state.message, color = TextPrimary, fontSize = 12.sp)
                                state.eventChoices.forEach { event ->
                                    OutlinedButton(onClick = {
                                        ticInput = event.tic
                                        viewModel.runScan(event.tic, event.periodDays, selectedEvent = event)
                                    }, modifier = Modifier.fillMaxWidth()) {
                                        Text("${event.sector} / TCE ${event.tce} • ${event.periodDays} d • BTJD ${event.epochBtjd}")
                                    }
                                }
                            }
                        }
                    }
                }
                is XilonUiState.Success -> {
                    val res = state.result
                    val isAlreadySaved = savedDiscoveries.any { it.ticId == res.star.ticId }

                    item {
                        VerdictReportCard(
                            res = res,
                            isSaved = isAlreadySaved,
                            onSave = {
                                viewModel.saveCurrentResult()
                                viewModel.saveXilonToResearchArchive(res) { saved ->
                                    Toast.makeText(context, trNow(if (saved) "Descoperirea TIC ${res.star.ticId} a fost salvată în Room DB!" else "Salvarea în arhivă a eșuat."), Toast.LENGTH_SHORT).show()
                                }
                            },
                            onExportExoFop = {
                                val reportText = buildNasaExoFopCtoiText(res, aiAnalysis)
                                exoFopPreviewPayload = Pair("NASA ExoFOP-TESS CTOI REPORT • TIC ${res.star.ticId}", reportText)
                            }
                        )
                    }

                    item {
                        val fixedSector = if (res.tceName.startsWith("TCE_"))
                            com.synthesis.engine.xilon.singleTessSector(res.sector) else null
                        var sectorInput by remember(res) { mutableStateOf(fixedSector?.toString().orEmpty()) }
                        var secondsInput by remember(res) { mutableStateOf("") }
                        Column {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = sectorInput,
                                    onValueChange = { if (it.isEmpty() || (it.toIntOrNull() ?: 0) > 0) sectorInput = it },
                                    label = { Text("FITS · SECTOR") },
                                    placeholder = { Text("AUTO") }, singleLine = true,
                                    enabled = fixedSector == null && !isFitsBlsRunning, modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = secondsInput,
                                    onValueChange = { if (it.isEmpty() || (it.toIntOrNull() ?: 0) > 0) secondsInput = it },
                                    label = { Text("TIMEDEL [s]") },
                                    placeholder = { Text("AUTO") }, singleLine = true,
                                    enabled = !isFitsBlsRunning, modifier = Modifier.weight(1f)
                                )
                            }
                            fitsBlsResult?.let { curve ->
                                Text("FITS • S${curve.headerSector ?: "?"} • TIMEDEL = ${curve.nativeCadenceSeconds?.let { String.format(java.util.Locale.US, "%.3f", it).trimEnd('0').trimEnd('.') } ?: "?"} s",
                                    color = TextPrimary, fontSize = 12.sp)
                                Text("Individual and survey false-alarm probabilities are unavailable: the null population has not been independently validated.",
                                    color = TextPrimary, fontSize = 12.sp)
                                if (curve.residualPeaks.isNotEmpty()) {
                                    Text("Residual signals after transit masking. Aliases and false positives remain possible.",
                                        color = TextPrimary, fontSize = 12.sp)
                                    Text("Nearest integer period ratio • drift over the observing span. Check aliases and secondary eclipses. Phase is relative to the earlier ephemeris.", color = TextPrimary, fontSize = 12.sp)
                                    curve.residualPeaks.forEach { p ->
                                        Text(curve.aliasReview(p), color = TextPrimary, fontSize = 12.sp)
                                        Text(String.format(java.util.Locale.US,
                                            "BLS #%d • P %.6f d • BTJD %.6f • Δt %.3f h • SDE %.2f • N %d • Nₜ %d",
                                            p.pass, p.periodDays, p.epochBtjd, p.durationHours, p.sde, p.samples, p.epochs),
                                            color = TextPrimary, fontSize = 12.sp)
                                    }
                                }
                            }
                        RealFitsBlsCard(
                            ticId = res.star.ticId,
                            fitsResult = fitsBlsResult,
                            isLoading = isFitsBlsRunning,
                            errorMessage = fitsBlsError,
                            onDownloadAndRunBls = { viewModel.runRawFitsBlsForCurrent(sectorInput.toIntOrNull(), secondsInput.toIntOrNull()) },
                            onPixels = { viewModel.auditCurrentPixels() }
                        )
                        }
                    }

                    item {
                        RealVettingAndSkyCutoutCard(
                            detection = res,
                            vetting = realVettingAudit,
                            isVettingLoading = isRealVettingLoading,
                            skyCutout = skyCutout,
                            isSkyLoading = isSkyCutoutLoading,
                            activeSurvey = activeSkySurvey,
                            onSelectSurvey = { viewModel.selectSkySurvey(it) },
                            onRefreshVetting = { viewModel.runRealVetting(res) },
                            onExportPdf = { viewModel.exportAndShareVettingFile(context, sharePdf = true) },
                            onExportCsv = { viewModel.exportAndShareVettingFile(context, sharePdf = false) }
                        )
                    }

                    item {
                        val validationDossier = remember(res) { viewModel.validateCandidate(res) }
                        TessHeasarcValidationCard(validation = validationDossier)
                    }

                    if (res.archivalCrossMatch.status == ArchivalCatalogStatus.CONFIRMED_PLANET_VALIDATION) {
                        item {
                            BenchmarkValidationCard(res = res)
                        }
                    }

                    item {
                        AiEvaluationCard(
                            res = res,
                            analysis = aiAnalysis,
                            isLoading = isAnalyzingWithAi,
                            onReAnalyze = { viewModel.runAiAnalysis(res) },
                            onConfigureModel = { showApiKeyDialog = true },
                            onExpandFullscreen = {
                                fullscreenAiInitialTab = 1
                                showFullscreenChat = true
                            }
                        )
                    }

                    item {
                        AiAstrophysicistChatCard(
                            res = res,
                            messages = chatMessages,
                            isResponding = isChatResponding,
                            onSendMessage = { viewModel.askAi(it) },
                            onExpandFullscreen = {
                                fullscreenAiInitialTab = 0
                                showFullscreenChat = true
                            }
                        )
                    }

                    item {
                        SynthesisSparkEngineCard(
                            report = sparkReport,
                            isRunning = isSparkRunning,
                            failed = sparkFailed,
                            hasFullSeries = res.foldedPhotometry?.points?.isNotEmpty() == true,
                            onRunSpark = { viewModel.runSparkAnalysis() }
                        )
                    }

                    if (res.star.ticId == "167418703") {
                        item {
                            Tic167418703RechartsView()
                        }
                    } else if (res.star.ticId == "141913165") {
                        item {
                            Tic141913165RechartsView()
                        }
                    }

                    item {
                        LightCurveVisualizerCard(
                            res = res,
                            dipScanReport = dipScanReport,
                            selectedDip = selectedDip,
                            dipSensitivitySigma = dipSensitivitySigma,
                            isDipHighlightActive = isDipHighlightActive,
                            onSelectDip = { viewModel.selectDip(it) },
                            onToggleHighlight = { viewModel.toggleDipHighlight() },
                            onSensitivityChange = { viewModel.setDipSensitivity(it) }
                        )
                    }

                    item {
                        AstrophysicalMetricsCard(res = res)
                    }

                    item {
                        PlanetaryInteriorPhysicsCard(res = res)
                    }

                    item {
                        AstrometryAndLiteratureCard(res = res)
                    }

                    item {
                        PipelineAuditCard(res = res)
                    }

                    item {
                        DossierExportActionRow(
                            res = res,
                            isSaved = isAlreadySaved,
                            onSaveRoom = {
                                viewModel.saveCurrentResult()
                                viewModel.saveXilonToResearchArchive(res) { saved ->
                                    Toast.makeText(context, trNow(if (saved) "Salvat în Arhiva Științifică Room DB!" else "Salvarea în arhivă a eșuat."), Toast.LENGTH_SHORT).show()
                                }
                            },
                            onExportDossier = {
                                val dossier = buildDiscoveryDossierText(res, aiAnalysis)
                                exoFopPreviewPayload = Pair("SYNTHESIS XILON SCIENTIFIC DOSSIER • TIC ${res.star.ticId}", dossier)
                            },
                            onExportCtoi = {
                                val ctoi = buildNasaExoFopCtoiText(res, aiAnalysis)
                                exoFopPreviewPayload = Pair("NASA ExoFOP / CTOI SUBMISSION • TIC ${res.star.ticId}", ctoi)
                            }
                        )
                    }
                }
                is XilonUiState.Idle -> {
                    state.lastResult?.let { res ->
                        item {
                            VerdictReportCard(
                                res = res,
                                isSaved = savedDiscoveries.any { it.ticId == res.star.ticId },
                                onSave = { viewModel.saveCurrentResult() },
                                onExportExoFop = {
                                    exoFopPreviewPayload = Pair(
                                        "NASA ExoFOP-TESS CTOI REPORT • TIC ${res.star.ticId}",
                                        buildNasaExoFopCtoiText(res, aiAnalysis)
                                    )
                                }
                            )
                        }
                        if (aiAnalysis != null || isAnalyzingWithAi) {
                            item {
                                AiEvaluationCard(
                                    res = res,
                                    analysis = aiAnalysis,
                                    isLoading = isAnalyzingWithAi,
                                    onReAnalyze = { viewModel.runAiAnalysis(res) },
                                    onConfigureModel = { showApiKeyDialog = true },
                                    onExpandFullscreen = {
                                        fullscreenAiInitialTab = 1
                                        showFullscreenChat = true
                                    }
                                )
                            }
                        }
                        if (chatMessages.isNotEmpty() || isChatResponding) {
                            item {
                                AiAstrophysicistChatCard(
                                    res = res,
                                    messages = chatMessages,
                                    isResponding = isChatResponding,
                                    onSendMessage = { viewModel.askAi(it) },
                                    onExpandFullscreen = {
                                        fullscreenAiInitialTab = 0
                                        showFullscreenChat = true
                                    }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "xilon_service_information") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = DarkSurface,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                        if (shortTitle) {
                            Text(
                                "XILON DISCOVERY",
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.titleSmall,
                                color = AccentCyan
                            )
                        }
                        Text(
                            "Transit Detector • MAST Archive & Groq/Mistral",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        TextButton(
                            onClick = { showApiKeyDialog = true },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("xilon_ai_status"),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Text(
                                AstrophysicsAiService.displayLabelFor(activeAiModel).uppercase(Locale.US),
                                color = AccentGreen,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            item(key = "official_spoc_dv") { OfficialSpocDvCard() }
            item(key = "official_roman_discovery") { OfficialRomanDiscoveryCard() }
            item(key = "autonomous_planet_hunter") { AutonomousPlanetHunterCard() }

            // Tab 0: Dynamic Pure TIC Catalog & Live Stream
            if (targetListTab == 0) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth().testTag("xilon_pane_pure_tic"),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF2B1218)),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color(0xFF88202B))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("⚡", fontSize = 15.sp)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    "CATALOG DINAMIC: ȚINTE TIC ȘI TOI",
                                    color = Color(0xFFFF6E40),
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.sp
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "Instantanee locale și rezultate ale interogărilor de catalog. Lista include TOI oficiale și ținte cu statut TOI neverificat. Desemnarea și sursa se afișează separat pentru fiecare țintă.",
                                color = Color(0xFFE2E8F0),
                                fontSize = 12.sp,
                                lineHeight = 17.sp
                            )
                        }
                    }
                }

                // Live Stream & WorkManager Monitor Card
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF0E1726)),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color(0xFF1E293B))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    LivePulseDot(isActive = isLiveStreamActive)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            if (isLiveStreamActive) "SINCRONIZARE CATALOAGE ACTIVĂ" else "⏸️ MONITORIZARE LIVE OPRITĂ",
                                            color = if (isLiveStreamActive) Color(0xFF00E676) else Color(0xFFCBD5E1),
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 13.sp
                                        )
                                        Text(
                                            if (isLiveStreamActive) "Se scanează serii temporale TESS (MAST TAP) în timp real"
                                            else "Apasă pentru flux live continuu de noi ținte TIC",
                                            color = TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                Button(
                                    onClick = { viewModel.toggleLiveStream() },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isLiveStreamActive) Color(0xFFFF1744) else Color(0xFF00C853),
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        if (isLiveStreamActive) "PAUZĂ" else "PORNEȘTE LIVE",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 11.sp
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LiveStreamMetricBox(
                                    topLabel = "SECTOR",
                                    bottomLabel = "CATALOG",
                                    value = liveScanSector,
                                    valueColor = AccentCyan,
                                    modifier = Modifier.weight(1f)
                                )
                                LiveStreamMetricBox(
                                    topLabel = "DEBIT",
                                    bottomLabel = "PROCESARE",
                                    value = if (livePhotonsPerSec > 0L) "$livePhotonsPerSec pct/s" else if (isLiveStreamActive) "N/A" else "Standby",
                                    valueColor = if (livePhotonsPerSec > 0L || isLiveStreamActive) Color(0xFF00E676) else TextSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                                LiveStreamMetricBox(
                                    topLabel = "NOI ÎN SESIUNE",
                                    bottomLabel = "",
                                    value = "+$sessionDetectionsCount",
                                    valueColor = Color(0xFFFFB300),
                                    modifier = Modifier.weight(1f)
                                )
                                LiveStreamMetricBox(
                                    topLabel = "TOTAL",
                                    bottomLabel = tr("Matches"),
                                    value = if (ticPage.failed || ticPage.loading) "—" else ticPage.total.toString(),
                                    valueColor = Color.White,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            val bannerCandidate = lastDiscoveredCandidate
                            if (bannerCandidate != null) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            ticInput = bannerCandidate.ticId
                                            viewModel.runScan(bannerCandidate.ticId, bannerCandidate.estimatedPeriodDays, bannerCandidate)
                                        },
                                    color = Color(0xFF062E1E),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, Color(0xFF00C853))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("✨", fontSize = 14.sp)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            "Semnal nou recepționat: ${bannerCandidate.name}",
                                            color = Color(0xFF00E676),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            // WorkManager Periodic MAST Polling Card
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = Color(0xFF171430),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, Color(0xFF5C4B99))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("🛰️", fontSize = 16.sp)
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                "WORKMANAGER: POLLING PERIODIC MAST (4h)",
                                                color = Color(0xFFB388FF),
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 11.sp
                                            )
                                            val mastStatusDetail = if (mastWorkManagerStatus.immediateRunStatus != "IDLE") {
                                                "Periodic: ${mastWorkManagerStatus.lastRunStatus} • Imediat: ${mastWorkManagerStatus.immediateRunStatus}"
                                            } else {
                                                "Actualizează baza Room în fundal • ${mastWorkManagerStatus.lastRunStatus}"
                                            }
                                            Text(
                                                mastStatusDetail,
                                                color = TextSecondary,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    Button(
                                        onClick = {
                                            viewModel.triggerMastPollNow()
                                            viewModel.triggerManualSectorScan()
                                            Toast.makeText(context, trNow("Sincronizare MAST WorkManager pornită!"), Toast.LENGTH_SHORT).show()
                                        },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFF6366F1),
                                            contentColor = Color.White
                                        ),
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp),
                                            tint = Color.Black
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            "POLL MAST",
                                            color = Color.Black,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Search Bar
                item {
                    OutlinedTextField(
                        value = ticSearchQuery,
                        onValueChange = { viewModel.setTicSearchQuery(it) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        placeholder = {
                            Text(
                                "Caută după TIC ID, sector, nume sau tip...",
                                color = TextSecondary,
                                fontSize = 13.sp
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary)
                        },
                        trailingIcon = {
                            if (ticSearchQuery.isNotBlank()) {
                                IconButton(onClick = { viewModel.setTicSearchQuery("") }) {
                                    Icon(Icons.Default.Clear, contentDescription = tr("Șterge"), tint = TextSecondary)
                                }
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentCyan,
                            unfocusedBorderColor = Color(0xFF1E293B),
                            focusedContainerColor = Color(0xFF0E1726),
                            unfocusedContainerColor = Color(0xFF0E1726),
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        shape = RoundedCornerShape(10.dp)
                    )
                }

                // Filter Chips & Sort Options
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val filterItems = listOf(
                            "ALL" to androidx.compose.ui.res.stringResource(com.synthesis.R.string.tic_filter_all),
                            "LIVE" to androidx.compose.ui.res.stringResource(com.synthesis.R.string.tic_filter_live),
                            "HABITABLE" to androidx.compose.ui.res.stringResource(com.synthesis.R.string.tic_filter_hz),
                            "SUPER_EARTH" to "R < 2 R⊕",
                            "NEPTUNE" to "2 R⊕ ≤ R < 4 R⊕",
                            "JOVIAN" to "R ≥ 4 R⊕",
                            "UNKNOWN_PERIOD" to androidx.compose.ui.res.stringResource(com.synthesis.R.string.tic_filter_unknown)
                        )
                        Text(androidx.compose.ui.res.stringResource(com.synthesis.R.string.tic_filter_count, ticPage.total),
                            color = TextSecondary, fontSize = 12.sp)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(filterItems) { (key, label) ->
                                val isSelected = if (key == "HABITABLE") ticHabitableOnly else (ticTypeFilter == key && (key != "ALL" || !ticHabitableOnly))
                                Surface(
                                    modifier = Modifier.clickable {
                                        if (key == "HABITABLE") {
                                            viewModel.setTicHabitableOnly(!ticHabitableOnly)
                                        } else {
                                            viewModel.setTicHabitableOnly(false)
                                            viewModel.setTicTypeFilter(key)
                                        }
                                    },
                                    color = if (isSelected) Color(0xFF4A1525) else Color(0xFF0E1726),
                                    shape = RoundedCornerShape(20.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) Color(0xFFFF1744) else Color(0xFF334155)
                                    )
                                ) {
                                    Text(
                                        label,
                                        color = if (isSelected) Color(0xFFFF5252) else TextPrimary,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Sortare:", color = TextSecondary, fontSize = 12.sp)
                            val primarySorts = listOf(
                                TicSortOption.LIVE_NEWEST,
                                TicSortOption.SNR_DESC,
                                TicSortOption.DEPTH_DESC,
                                TicSortOption.PERIOD_ASC,
                                TicSortOption.DISTANCE_ASC
                            )
                            primarySorts.forEach { opt ->
                                val isSelected = ticSortOption == opt
                                Surface(
                                    modifier = Modifier.clickable { viewModel.setTicSortOption(opt) },
                                    color = if (isSelected) Color(0xFF3B1219) else Color(0xFF161F30),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) Color(0xFFFF1744) else Color(0xFF1E293B)
                                    )
                                ) {
                                    Text(
                                        opt.label,
                                        color = if (isSelected) Color(0xFFFF5252) else TextSecondary,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Pure TIC Candidate Cards (or clear empty state when filters return 0 results)
                if (ticPage.loading) {
                    item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                } else if (ticPage.failed) {
                    item {
                        OutlinedButton(onClick = viewModel::retryTicPage, modifier = Modifier.fillMaxWidth()) {
                            Text("TIC unavailable · Retry")
                        }
                    }
                } else if (filteredTicCandidates.isEmpty()) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = DarkSurface),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, DarkBorder)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Default.SearchOff,
                                    contentDescription = null,
                                    tint = AccentAmber,
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    "Niciun candidat TIC pentru filtrele selectate",
                                    color = TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                                Text(
                                    "Încearcă să resetezi filtrele active sau pornește sincronizarea live MAST pentru a ingesta noi ținte.",
                                    color = TextSecondary,
                                    fontSize = 12.sp
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.setTicSearchQuery("")
                                            viewModel.setTicHabitableOnly(false)
                                            viewModel.setTicTypeFilter("ALL")
                                        },
                                        border = BorderStroke(1.dp, AccentCyan)
                                    ) {
                                        Text("Resetează filtrele", color = AccentCyan, fontSize = 12.sp)
                                    }
                                    Button(
                                        onClick = { viewModel.triggerManualSectorScan() },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = AccentGreen,
                                            contentColor = Color.Black
                                        )
                                    ) {
                                        Text("Scanează MAST", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    items(
                        items = filteredTicCandidates,
                        key = { "pure:${it.candidateKey}" }
                    ) { cand ->
                        PureTicCandidateCard(
                            cand = cand,
                            isSelected = currentActiveResult?.star?.ticId == cand.ticId && viewModel.selectedCandidateKey == cand.candidateKey,
                            onSelect = {
                                ticInput = cand.ticId
                                viewModel.runScan(cand.ticId, cand.estimatedPeriodDays, cand)
                            }
                        )
                    }
                }

                if (ticPage.offset > 0 || ticPage.end < ticPage.total) {
                    item(key = "tic_navigation") {
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${ticPage.offset + 1}–${ticPage.end} / ${ticPage.total}", color = TextPrimary)
                            if (ticPage.offset > 0) {
                                OutlinedButton(onClick = { anchorPage(); viewModel.previousTicPage() }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Previous TIC page")
                                }
                            }
                            if (ticPage.end < ticPage.total) {
                                OutlinedButton(onClick = { anchorPage(); viewModel.nextTicPage() }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Next TIC page")
                                }
                            }
                        }
                    }
                }
            } else if (targetListTab == 1) {
                // Tab 1: NASA Curated Targets
                itemsIndexed(
                    items = viewModel.curatedTargets,
                    key = { _, target -> target.ticId }
                ) { index, target ->
                    Box(if (index == 0) Modifier.testTag("xilon_pane_nasa_curated") else Modifier) {
                        CuratedTargetCard(
                            target = target,
                            isSelected = currentActiveResult?.star?.ticId == target.ticId,
                            onSelect = {
                                ticInput = target.ticId
                                viewModel.runScan(target.ticId)
                            }
                        )
                    }
                }
            } else {
                // Tab 2: Real GPS / Local Dark-Sky Transit Observation Planner
                item {
                    Box(Modifier.fillMaxWidth().testTag("xilon_pane_transit_planner")) {
                        RealTransitPlannerPanel(
                            snapshot = transitPlannerSnapshot,
                            isLoading = isTransitPlannerLoading,
                            errorMessage = transitPlannerError,
                            onComputeForLocation = { lat, lon, label, filter, zone ->
                                viewModel.computeUpcomingTransits(lat, lon, label, filter, zone)
                            }
                        )
                    }
                }
                items(transitPlannerSnapshot?.events.orEmpty(),
                    key = { event -> "planner:${event.planetName}:${event.midTransitEpochMs}" }) { event ->
                    ObservableTransitCard(event, transitPlannerSnapshot?.observerZoneId ?: "UTC")
                }
            }
        }
    }
}

@Composable
private fun LiveStreamMetricBox(
    topLabel: String,
    bottomLabel: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val compact = LocalDensity.current.fontScale <= 1.15f
    Surface(
        modifier = modifier.heightIn(min = if (compact) 62.dp else 78.dp),
        color = Color(0xFF161F30),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    topLabel,
                    color = TextSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
                if (bottomLabel.isNotBlank()) {
                    Text(
                        bottomLabel,
                        color = TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            Text(
                value,
                color = valueColor,
                fontSize = 13.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
fun LivePulseDot(isActive: Boolean) {
    val infiniteTransition = rememberInfiniteTransition(label = "live_pulse")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isActive) 0.25f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )
    Box(
        modifier = Modifier
            .size(12.dp)
            .clip(CircleShape)
            .background(
                if (isActive) Color(0xFFFF1744).copy(alpha = alpha)
                else Color(0xFF64748B)
            )
    )
}

@Composable
fun PureTicCandidateCard(
    cand: PureTicCandidate,
    isSelected: Boolean,
    onSelect: () -> Unit
) {
    var showInlineRecharts by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect() }
            .testTag("pure_tic_card_${cand.ticId}"),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) Color(0xFF16243A) else Color(0xFF0E1726)
        ),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) AccentCyan else Color(0xFF334155)
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    if (cand.isLiveIngested) {
                        Surface(
                            color = Color(0xFF00E676).copy(alpha = 0.16f),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, Color(0xFF00E676))
                        ) {
                            Text(
                                "IMPORT DIN CATALOG",
                                color = Color(0xFF00E676),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    } else {
                        Surface(
                            color = Color(0xFFFF1744).copy(alpha = 0.18f),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, Color(0xFFFF1744))
                        ) {
                            Text(
                                "CATALOG LOCAL",
                                color = Color(0xFFFF5252),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    if (cand.isInHabitableZone) {
                        Surface(
                            color = Color(0xFF00E5FF).copy(alpha = 0.15f),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, Color(0xFF00E5FF))
                        ) {
                            Text(
                                "ZONĂ LOCUIBILĂ ESTIMATĂ",
                                color = Color(0xFF00E5FF),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                val snrLabel = if (cand.snrMeasured && cand.snrSigma.isFinite() && cand.snrSigma > 0.0) "SNR ${String.format(Locale.US, "%.1f", cand.snrSigma)}σ" else "SNR N/A"
                val symLabel = if (cand.symmetryMeasured && cand.profileSymmetryDeltaSigma.isFinite() && cand.profileSymmetryDeltaSigma >= 0.0) "Δσ ${String.format(Locale.US, "%.2f", cand.profileSymmetryDeltaSigma)}" else "Δσ N/A"
                Text(
                    "$snrLabel • $symLabel",
                    color = AccentCyan,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                cand.name,
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 15.sp
            )

            Spacer(modifier = Modifier.height(2.dp))

            val tmagText = if (cand.tmagAvailable && cand.apparentMag.isFinite()) "Tmag ${String.format(Locale.US, "%.2f", cand.apparentMag)}" else "Tmag N/A"
            val distText = if (cand.distancePc.isFinite() && cand.distancePc > 0.0) "Distanță ${String.format(Locale.US, "%.1f", cand.distancePc)} pc" else "Distanță N/A"
            Text(
                "${cand.sector} • $tmagText • $distText",
                color = TextSecondary,
                fontSize = 11.sp
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CandidateMiniMetric(
                    label = "ADÂNCIME",
                    value = if (cand.transitDepthPpm.isFinite() && cand.transitDepthPpm > 0.0) "${cand.transitDepthPpm.toInt()} ppm" else "N/A",
                    color = Color(0xFFFF5252),
                    modifier = Modifier.weight(1f)
                )
                CandidateMiniMetric(
                    label = "PERIOADĂ",
                    value = cand.estimatedPeriodDays?.takeIf { it.isFinite() && it > 0.0 }?.let { "${String.format(Locale.US, "%.1f", it)} d" } ?: "N/A",
                    color = AccentCyan,
                    modifier = Modifier.weight(1f)
                )
                CandidateMiniMetric(
                    label = "DURATĂ",
                    value = if (cand.transitDurationHours.isFinite() && cand.transitDurationHours > 0.0) "${String.format(Locale.US, "%.1f", cand.transitDurationHours)} h" else "N/A",
                    color = Color(0xFF00E676),
                    modifier = Modifier.weight(1f)
                )
                CandidateMiniMetric(
                    label = "TEFF STEA",
                    value = if (cand.stellarTeffK.isFinite() && cand.stellarTeffK > 0.0) "${cand.stellarTeffK.toInt()} K" else "N/A",
                    color = Color(0xFFFFD600),
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                "Tip estimat: ${cand.potentialPlanetaryType}",
                color = AccentCyan,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                "Statut în catalog: ${cand.whyNoToi}",
                color = Color(0xFFCBD5E1),
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                "Sursă: ${cand.discoveryOrigin}" + if (cand.isLiveIngested && cand.ingestionTimestamp > 0L)
                    " • Import: ${java.time.Instant.ofEpochMilli(cand.ingestionTimestamp)}" else "",
                color = TextSecondary,
                fontSize = 10.sp
            )

            if (cand.ticId == "167418703" || cand.ticId == "141913165") {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showInlineRecharts = !showInlineRecharts },
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, AccentCyan),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.ShowChart, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    val symButtonStr = if (cand.symmetryMeasured && cand.profileSymmetryDeltaSigma.isFinite() && cand.profileSymmetryDeltaSigma >= 0.0) {
                        " & SIMETRIE Δσ = ${cand.profileSymmetryDeltaSigma}"
                    } else ""
                    Text(
                        if (showInlineRecharts) "ASCUNDE ANALIZA RECHARTS (TRANZIT & SIMETRIE)"
                        else "VEZI GRAFIC RECHARTS (${cand.transitDepthPpm.toInt()} PPM$symButtonStr)",
                        color = AccentCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                AnimatedVisibility(visible = showInlineRecharts) {
                    Column(modifier = Modifier.padding(top = 8.dp)) {
                        if (cand.ticId == "167418703") {
                            Tic167418703RechartsView(onOpenInXilonScan = { onSelect() })
                        } else {
                            Tic141913165RechartsView(onOpenInXilonScan = { onSelect() })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CandidateMiniMetric(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = Color(0xFF161F30),
        shape = RoundedCornerShape(6.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(label, color = TextSecondary, fontSize = 8.sp, fontWeight = FontWeight.Bold)
            Text(
                value,
                color = color,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
fun CuratedTargetCard(
    target: TargetStarCandidate,
    isSelected: Boolean,
    onSelect: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelect() }
            .testTag("curated_target_card_${target.ticId}"),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) Color(0xFF15273D) else DarkSurface
        ),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (isSelected) AccentCyan else DarkBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = AccentCyan.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, AccentCyan)
                ) {
                    Text(
                        target.advisoryPriority,
                        color = AccentCyan,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    "Tmag ${String.format(Locale.US, "%.2f", target.estimatedMag)}",
                    color = Color(0xFFFFD600),
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                target.name,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            Text(
                "${target.sector} • ${target.knownClassification}",
                color = AccentGreen,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                target.description,
                color = TextPrimary,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "Motiv științific: ${target.scientificReason}",
                color = TextSecondary,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
fun CuratedTargetChip(
    target: TargetStarCandidate,
    isSelected: Boolean,
    onSelect: () -> Unit
) {
    Surface(
        modifier = Modifier.clickable { onSelect() },
        color = if (isSelected) AccentCyan.copy(alpha = 0.2f) else DarkSurface,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (isSelected) AccentCyan else DarkBorder)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text("TIC ${target.ticId}", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            Text(target.targetType, color = TextSecondary, fontSize = 9.sp)
        }
    }
}

@Composable
fun SavedDiscoveriesCard(
    discoveries: List<XilonDiscoveryEntity>,
    onSelect: (XilonDiscoveryEntity) -> Unit,
    onDelete: (Int) -> Unit,
    onExportAllJson: () -> Unit,
    onExportAllCsv: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0E1B2A)),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Storage, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "ARHIVA LOCALĂ ROOM DB (${discoveries.size} SALVATE)",
                        color = AccentCyan,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        modifier = Modifier.clickable { onExportAllJson() },
                        color = AccentCyan.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, AccentCyan)
                    ) {
                        Text(
                            "ExoFOP JSON",
                            color = AccentCyan,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        modifier = Modifier.clickable { onExportAllCsv() },
                        color = AccentGreen.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, AccentGreen)
                    ) {
                        Text(
                            "ExoFOP CSV",
                            color = AccentGreen,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            discoveries.take(5).forEach { item ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clickable { onSelect(item) },
                    color = DarkBackground,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, DarkBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "TIC ${item.ticId} • ${item.canonicalName}",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            val periodLabel = if (item.periodDays > 0.0) "P=${String.format(Locale.US, "%.2f", item.periodDays)}d" else "Mono-tranzit"
                            val snrLabel = if (item.snr > 0.0) "SNR ${String.format(Locale.US, "%.1f", item.snr)}σ" else "SNR N/A"
                            Text(
                                "${item.sector} • $periodLabel • ${item.depthPpm.toInt()} ppm • $snrLabel",
                                color = TextSecondary,
                                fontSize = 10.sp
                            )
                        }
                        IconButton(
                            onClick = { onDelete(item.id) }
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = tr("Șterge"), tint = Color(0xFFFF5252), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ScanningProgressCard(state: XilonUiState.Scanning) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, AccentCyan)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    color = AccentCyan,
                    strokeWidth = 2.5.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        "SCANARE FOTOMETRICĂ AUTONOMĂ: TIC ${state.ticId}",
                        color = AccentCyan,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp
                    )
                    Text(
                        "Etapa ${state.stageIndex} din ${state.totalStages}",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { state.stageIndex.toFloat() / state.totalStages.coerceAtLeast(1).toFloat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = AccentCyan,
                trackColor = DarkBackground
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                state.stage,
                color = TextPrimary,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
fun VerdictReportCard(
    res: XilonDetectionResult,
    isSaved: Boolean,
    onSave: () -> Unit,
    onExportExoFop: () -> Unit
) {
    val verdictColor = Color(res.verdict.colorHex)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("xilon_verdict_card"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.5.dp, verdictColor)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = verdictColor.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, verdictColor)
                ) {
                    Text(
                        res.verdict.label,
                        color = verdictColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Text(
                    "SNR ${String.format(Locale.US, "%.2f", res.signalToNoiseRatio)}σ",
                    color = verdictColor,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 13.sp
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                res.verdictTitle,
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 17.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "TIC ${res.star.ticId} • ${res.archivalCrossMatch.canonicalName} • ${res.sector}",
                color = AccentCyan,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                res.verdictSummary,
                color = TextPrimary,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onSave,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isSaved) Color(0xFF1E293B) else AccentGreen,
                        contentColor = if (isSaved) AccentGreen else Color.Black
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(
                        if (isSaved) Icons.Default.CheckCircle else Icons.Default.Save,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        if (isSaved) "SALVAT ÎN ROOM" else "SALVEAZĂ DESCOPERIREA",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 11.sp
                    )
                }

                OutlinedButton(
                    onClick = onExportExoFop,
                    border = BorderStroke(1.dp, AccentCyan),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.Share, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("ExoFOP CTOI", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
fun TessHeasarcValidationCard(validation: PreReportValidationDossier) {
    val badgeColor = when (validation.overallStatus) {
        ValidationStatus.VALIDATED_HIGH_CONFIDENCE -> Color(0xFF00E676)
        ValidationStatus.SECTOR_CORRECTED -> AccentCyan
        ValidationStatus.SUSPECTED_ECLIPSING_BINARY -> Color(0xFFFF1744)
        ValidationStatus.NEEDS_FOLLOW_UP -> Color(0xFFFFB300)
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = badgeColor, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "AUDIT GEOMETRIC TESS FOV & SCREENING PRE-RAPORTARE",
                        color = badgeColor,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp
                    )
                }
                Text(
                    "Scor: ${(validation.overallConfidenceScore * 100).toInt()}%",
                    color = badgeColor,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(validation.dossierSummary, color = TextPrimary, fontSize = 11.sp)
            Spacer(modifier = Modifier.height(8.dp))

            validation.checks.forEach { chk ->
                Row(
                    modifier = Modifier.padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (chk.passed) Icons.Default.CheckCircle else Icons.Default.Warning,
                        contentDescription = null,
                        tint = if (chk.passed) Color(0xFF00E676) else Color(0xFFFFB300),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        "${chk.checkName}: ${chk.summary}",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
fun BenchmarkValidationCard(res: XilonDetectionResult) {
    val cm = res.archivalCrossMatch
    val litPer = cm.literaturePeriodDays?.takeIf { it > 0.0 }
    val litRad = cm.literatureRadiusEarth?.takeIf { it > 0.0 }
    val perErr = if (litPer != null && res.orbitalPeriodDays > 0.0) abs(res.orbitalPeriodDays - litPer) / litPer * 100.0 else null
    val radErr = if (litRad != null && res.derivedPlanetRadiusEarth != null && res.derivedPlanetRadiusEarth > 0.0) {
        abs(res.derivedPlanetRadiusEarth - litRad) / litRad * 100.0
    } else null

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0A241A)),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Color(0xFF00E676))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "🎯 CALIBRARE PE PLANETĂ CONFIRMATĂ NASA (${cm.canonicalName})",
                color = Color(0xFF00E676),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "Dispoziție oficială: ${cm.officialDisposition} • Descoperire: ${cm.discoveryFacility ?: "N/A"} (${cm.discoveryYear?.toString() ?: "N/A"})",
                color = TextPrimary,
                fontSize = 11.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val periodText = if (res.orbitalPeriodDays > 0.0) {
                    val deltaText = perErr?.let { " (Δ ${String.format(Locale.US, "%.2f", it)}%)" } ?: ""
                    "${String.format(Locale.US, "%.3f", res.orbitalPeriodDays)}d$deltaText"
                } else "N/A"
                val shownRad = res.derivedPlanetRadiusEarth?.takeIf { it > 0.0 } ?: litRad
                val radText = if (shownRad != null) {
                    val deltaText = radErr?.let { " (Δ ${String.format(Locale.US, "%.2f", it)}%)" } ?: ""
                    "${String.format(Locale.US, "%.2f", shownRad)} R⊕$deltaText"
                } else "N/A"
                CandidateMiniMetric(
                    label = "P (XILON vs NASA)",
                    value = periodText,
                    color = Color(0xFF00E676),
                    modifier = Modifier.weight(1f)
                )
                CandidateMiniMetric(
                    label = "Rp (XILON vs NASA)",
                    value = radText,
                    color = AccentCyan,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
