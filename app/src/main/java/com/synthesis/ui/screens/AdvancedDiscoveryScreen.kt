@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.synthesis.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import com.synthesis.ui.i18n.trNow
import androidx.compose.runtime.*
import java.util.Locale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.synthesis.ui.components.ScientificActionGroup
import com.synthesis.ui.components.ScientificActionPadding
import com.synthesis.ui.components.ScientificResultHeading
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.synthesis.R
import com.synthesis.ui.components.exoplanet.ExtraterrestrialLifeView
import com.synthesis.ui.components.exoplanet.MastBatchProcessingView
import com.synthesis.ui.components.exoplanet.RomanMicrolensingView
import com.synthesis.ui.components.exoplanet.SmartScopeView
import com.synthesis.ui.components.exoplanet.SpaceWeatherMagnetosphereView
import com.synthesis.ui.screens.billing.LockScreenPaywall
import com.synthesis.ui.screens.cosmology.BigBangUniverseScreen
import com.synthesis.ui.screens.cosmology.BlackHoleRelativityScreen
import androidx.hilt.navigation.compose.hiltViewModel
import com.synthesis.domain.model.exoplanet.*
import com.synthesis.engine.exoplanet.climateCo2PartialPressureBar
import com.synthesis.service.*
import com.synthesis.ui.theme.*
import com.synthesis.viewmodel.exoplanet.AdvancedDiscoveryViewModel
import com.synthesis.viewmodel.exoplanet.AdvancedModuleGroup
import com.synthesis.viewmodel.exoplanet.AdvancedTab
import com.synthesis.viewmodel.exoplanet.inputNote
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdvancedDiscoveryScreen(
    onNavigateBack: () -> Unit,
    initialTab: AdvancedTab? = null,
    viewModel: AdvancedDiscoveryViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val selectedTab by viewModel.selectedTab.collectAsState()
    var appliedInitialTab by remember(initialTab) { mutableStateOf(false) }

    LaunchedEffect(initialTab) {
        if (initialTab != null) {
            viewModel.selectTab(initialTab)
        }
        appliedInitialTab = true
    }

    var showAllModulesDialog by remember { mutableStateOf(false) }
    var showTopMenu by remember { mutableStateOf(false) }
    val biosignatures by viewModel.biosignatures.collectAsState()
    val technosignatures by viewModel.technosignatures.collectAsState()
    val dilutionRescues by viewModel.dilutionRescues.collectAsState()
    val harmonicStitches by viewModel.harmonicStitches.collectAsState()
    val liveTransits by viewModel.liveTransits.collectAsState()
    val climateResult by viewModel.climateResult.collectAsState()

    val isPro by viewModel.isPro.collectAsState()
    val hasProAccess by viewModel.hasProAccess.collectAsState()
    val remainingTrialSeconds by viewModel.remainingTrialSeconds.collectAsState()
    val exportModalContent by viewModel.exportModalContent.collectAsState()
    val alertSuccessMessage by viewModel.alertSuccessMessage.collectAsState()
    val mountTelemetry by viewModel.mountTelemetry.collectAsState()
    val liveSession by viewModel.liveSession.collectAsState()

    // 2026 Modules State
    val smartScopeTelemetry by viewModel.smartScopeTelemetry.collectAsState()
    val platoTargets by viewModel.platoTargets.collectAsState()
    val jwstSpectra by viewModel.jwstSpectra.collectAsState()
    val exomoons by viewModel.exomoons.collectAsState()
    val spaceWeatherAssessments by viewModel.spaceWeatherAssessments.collectAsState()
    val liveSpaceWeather by viewModel.liveSpaceWeather.collectAsState()
    val telescopeVisionState by viewModel.telescopeVisionState.collectAsState()
    val telescopeViewfinderBitmap by viewModel.telescopeViewfinderBitmap.collectAsState()
    val periodicTransitResult by viewModel.periodicTransitResult.collectAsState()
    val exportedPdfFile by viewModel.exportedPdfFile.collectAsState()
    val templates by viewModel.templates.collectAsState()
    val selectedTemplate by viewModel.selectedTemplate.collectAsState()
    val templateMatchScores by viewModel.templateMatchScores.collectAsState()
    val isTemplateOverlayActive by viewModel.isTemplateOverlayActive.collectAsState()
    val mastSyncState by viewModel.mastSyncState.collectAsState()
    val lastMastResult by viewModel.lastMastResult.collectAsState()
    val curatedMastTargets = viewModel.curatedMastTargets
    val batchJobs by viewModel.batchJobs.collectAsState()
    val batchSummary by viewModel.batchSummary.collectAsState()
    val isBatchRunning by viewModel.isBatchRunning.collectAsState()
    val batchCampaigns = viewModel.batchCampaigns
    val extraterrestrialTargets by viewModel.extraterrestrialTargets.collectAsState()
    val activeTelescopeFeeds by viewModel.activeTelescopeFeeds.collectAsState()
    val liveAstrobiologySyncResult by viewModel.liveAstrobiologySyncResult.collectAsState()
    val isSyncingAstrobiology by viewModel.isSyncingAstrobiology.collectAsState()

    var showDeblendDialog by remember { mutableStateOf(false) }

    var pendingAlertTarget by remember { mutableStateOf<LiveTransitTarget?>(null) }
    var showGpsAlertRationaleDialog by remember { mutableStateOf(false) }

    val fitsPdfExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri -> uri?.let { viewModel.exportFitsSummaryPdf(context, it) } }

    val gpsAlertPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        pendingAlertTarget?.let { target ->
            viewModel.triggerGpsTransitNotification(target)
        }
        pendingAlertTarget = null
        showGpsAlertRationaleDialog = false
    }

    val remainingDays = ((remainingTrialSeconds + 86_399L) / 86_400L).toInt().coerceAtLeast(0)
    val remainingHours = (remainingTrialSeconds / 3_600L).toInt().coerceAtLeast(0)
    val trialBadgeText = when {
        remainingDays >= 2 -> "PRO TRIAL: ${remainingDays}z"
        remainingHours >= 1 -> "PRO TRIAL: ${remainingHours}h"
        remainingTrialSeconds > 0 -> "PRO TRIAL: ${(remainingTrialSeconds / 60L).coerceAtLeast(1)}m"
        else -> "FREE"
    }

    if (showGpsAlertRationaleDialog) {
        AlertDialog(
            onDismissRequest = {
                showGpsAlertRationaleDialog = false
                pendingAlertTarget?.let { viewModel.triggerGpsTransitNotification(it) }
                pendingAlertTarget = null
            },
            icon = {
                Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(32.dp))
            },
            title = {
                Text(
                    stringResource(R.string.perm_gps_notif_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            },
            text = {
                Text(
                    stringResource(R.string.perm_gps_notif_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val permsToRequest = mutableListOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            permsToRequest.add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        gpsAlertPermissionLauncher.launch(permsToRequest.toTypedArray())
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentAmber),
                    modifier = Modifier.testTag("grant_gps_notif_button")
                ) {
                    Text(
                        stringResource(R.string.perm_btn_grant_gps_notif),
                        color = DarkBackground,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showGpsAlertRationaleDialog = false
                        pendingAlertTarget?.let { viewModel.triggerGpsTransitNotification(it) }
                        pendingAlertTarget = null
                    },
                    modifier = Modifier.testTag("use_estimated_coords_button")
                ) {
                    Text(
                        stringResource(R.string.perm_btn_use_estimated_coords),
                        color = TextSecondary
                    )
                }
            },
            containerColor = Color(0xFF0F172A),
            modifier = Modifier.testTag("gps_transit_alert_dialog")
        )
    }

    val activeTab = if (!appliedInitialTab && initialTab != null) initialTab else selectedTab
    if (!hasProAccess && !activeTab.isFreeTier) {
        val fallbackFreeTab = initialTab?.takeIf { it.isFreeTier } ?: AdvancedTab.BLACK_HOLES
        LockScreenPaywall(
            subscriptionManager = viewModel.subscriptionManager,
            featureTitle = activeTab.title,
            onUnlocked = { /* unlocks reactively via hasProAccess */ },
            onContinueFree = {
                if (initialTab?.isFreeTier == true) {
                    viewModel.selectTab(fallbackFreeTab)
                } else {
                    onNavigateBack()
                }
            }
        )
        return
    }

    if (activeTab == AdvancedTab.AR_SKY_CAMERA) {
        ArSkyCameraScreen(
            arService = viewModel.arSkyTrackerService,
            onNavigateBack = {
                if (initialTab == AdvancedTab.AR_SKY_CAMERA) {
                    onNavigateBack()
                } else {
                    viewModel.selectTab(AdvancedTab.SMART_SCOPE)
                }
            },
            onSlewTelescope = viewModel::requestSkyGoto
        )
        return
    }

    val defaultBackTab = if (hasProAccess) {
        initialTab ?: AdvancedTab.PLATO_ASTEROSEISMOLOGY
    } else {
        initialTab?.takeIf { it.isFreeTier } ?: AdvancedTab.BLACK_HOLES
    }
    BackHandler(enabled = activeTab != defaultBackTab) {
        viewModel.selectTab(defaultBackTab)
    }

    val screenWidth = LocalConfiguration.current.screenWidthDp
    val scaledNarrowLab = screenWidth <= 420 && LocalDensity.current.fontScale > 1.15f
    val compactCatalogButton = screenWidth <= 360 || scaledNarrowLab
    val fullLabTitle = tr("DISCOVERY & GOTO LAB")
    val accessLabel = if (isPro) tr("PRO") else tr(trialBadgeText)
    val accessTint = if (isPro) AccentGreen else if (remainingTrialSeconds > 0) AccentAmber else AccentCyan

    val titleMeasurer = rememberTextMeasurer()
    val fullTitleStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
    val compactTitleStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
    val badgeTextStyle = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
    val compactLabTitle = tr("Lab")

    val accessBadge: @Composable () -> Unit = {
        Surface(color = accessTint.copy(alpha = 0.2f), shape = RoundedCornerShape(4.dp)) {
            Text(
                if (isPro) "PRO" else trialBadgeText,
                color = accessTint, style = badgeTextStyle,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    .testTag("advanced_access_badge")
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    // Material's title slot is narrower than the window: the four controls
                    // reserve space first. Compare actual translated labels at the active font scale.
                    BoxWithConstraints(Modifier.fillMaxWidth().testTag("advanced_lab_header")) {
                        val density = LocalDensity.current
                        val availablePx = constraints.maxWidth
                        val badgePx = titleMeasurer.measure(accessLabel, badgeTextStyle, softWrap = false, maxLines = 1).size.width +
                            with(density) { 14.dp.roundToPx() }
                        val gapPx = with(density) { 8.dp.roundToPx() }
                        val fullPx = titleMeasurer.measure(fullLabTitle, fullTitleStyle, softWrap = false, maxLines = 1).size.width
                        val compactPx = titleMeasurer.measure(compactLabTitle, compactTitleStyle, softWrap = false, maxLines = 1).size.width
                        val full = fullPx + gapPx + badgePx <= availablePx
                        val showBadge = full || compactPx + gapPx + badgePx <= availablePx
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (full) "DISCOVERY & GOTO LAB" else "Lab",
                                style = if (full) fullTitleStyle else compactTitleStyle,
                                color = AccentCyan,
                                maxLines = 1,
                                softWrap = false,
                                modifier = if (full) Modifier else Modifier.testTag("advanced_compact_title")
                                    .semantics { contentDescription = if (showBadge) fullLabTitle else "$fullLabTitle, $accessLabel" }
                            )
                            if (showBadge) {
                                Spacer(Modifier.width(8.dp))
                                accessBadge()
                            }
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = tr("Back"),
                            tint = Color.White
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            viewModel.refreshActiveModuleData()
                            Toast.makeText(context, trNow("Modulul '${selectedTab.title}' a fost reîmprospătat!"), Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = tr("Reîmprospătează date modul"),
                            tint = Color.White
                        )
                    }
                    IconButton(
                        onClick = {
                            viewModel.saveCurrentModuleToResearchArchive(activeTab)
                        }
                    ) {
                        Icon(
                            Icons.Default.Save,
                            contentDescription = tr(if (activeTab == AdvancedTab.BIG_BANG_COSMOLOGY ||
                                activeTab == AdvancedTab.BLACK_HOLES) "Salvează sinteza de referință în Arhivă Room"
                                else "Salvează în Arhivă Room"),
                            tint = AccentCyan
                        )
                    }
                    Box {
                        IconButton(onClick = { showTopMenu = true }) {
                            Icon(
                                Icons.Default.MoreVert,
                                contentDescription = tr("Mai multe opțiuni"),
                                tint = Color.White
                            )
                        }
                        DropdownMenu(
                            expanded = showTopMenu,
                            onDismissRequest = { showTopMenu = false }
                        ) {
                            Text(
                                if (isPro) "PRO" else trialBadgeText,
                                color = accessTint,
                                style = badgeTextStyle,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                            DropdownMenuItem(
                                text = { Text("Catalog Toate Modulele (${AdvancedTab.catalogModules.size})", color = AccentCyan) },
                                leadingIcon = { Icon(Icons.Default.GridView, contentDescription = null, tint = AccentCyan) },
                                onClick = {
                                    showTopMenu = false
                                    showAllModulesDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Analiză De-blendare Centroid", color = AccentGreen) },
                                leadingIcon = { Icon(Icons.Default.FilterCenterFocus, contentDescription = null, tint = AccentGreen) },
                                onClick = {
                                    showTopMenu = false
                                    showDeblendDialog = true
                                }
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(DarkBackground)
                .testTag("advanced_panel_${activeTab.name}")
        ) {
            val canonicalTabs = AdvancedTab.catalogModules
            val hasYearSubset = canonicalTabs.any { it.isYear2026 } && canonicalTabs.any { !it.isYear2026 }
            var showOnly2026 by remember { mutableStateOf(false) }
            val displayedTabs = if (hasYearSubset && showOnly2026) canonicalTabs.filter { it.isYear2026 } else canonicalTabs
            val currentTabIndex = displayedTabs.indexOf(activeTab).coerceAtLeast(0)
            if (hasYearSubset) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = showOnly2026,
                        onClick = {
                            showOnly2026 = true
                            if (!selectedTab.isYear2026) {
                                viewModel.selectTab(canonicalTabs.first { it.isYear2026 })
                            }
                        },
                        label = { Text("🚀 Noi 2026/27", fontWeight = FontWeight.Bold, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = AccentCyan,
                            selectedLabelColor = Color.Black
                        )
                    )

                    FilterChip(
                        selected = !showOnly2026,
                        onClick = { showOnly2026 = false },
                        label = { Text("🔬 Toate (${canonicalTabs.size})", fontSize = 11.sp) }
                    )
                }
            }
            // One strip preserves the complete catalog and direct tab navigation.
            // A year filter is displayed only when it selects a real subset.
            Row(
                modifier = Modifier.fillMaxWidth().background(DarkSurface).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val catalogLabel = "MENIU TOATE MODULELE (${canonicalTabs.size})"
                if (compactCatalogButton) {
                    IconButton(
                        onClick = { showAllModulesDialog = true },
                        modifier = Modifier.size(48.dp).testTag("advanced_modules_open")
                    ) {
                        Icon(Icons.Default.GridView, contentDescription = tr(catalogLabel), tint = AccentCyan)
                    }
                } else {
                    Button(
                        onClick = { showAllModulesDialog = true },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("advanced_modules_open"),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentCyan.copy(alpha = 0.2f),
                            contentColor = AccentCyan
                        ),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Text(catalogLabel, fontSize = 11.sp,
                            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    }
                }
                ScrollableTabRow(
                    selectedTabIndex = currentTabIndex,
                    modifier = Modifier.weight(1.35f),
                    containerColor = DarkSurface,
                    contentColor = AccentCyan,
                    edgePadding = 0.dp
                ) {
                    displayedTabs.forEach { tab ->
                        val requiresPro = !hasProAccess && !tab.isFreeTier
                        val title = if (scaledNarrowLab) when (tab) {
                            AdvancedTab.PLATO_SEISMOLOGY, AdvancedTab.PLATO_ASTEROSEISMOLOGY -> "Asteroseismology"
                            AdvancedTab.ROMAN_MICROLENSING -> "Microlensing"
                            AdvancedTab.SPACE_WEATHER -> "Magnetosphere"
                            else -> tab.title
                        } else tab.title
                        val fullTitle = tr(tab.title)
                        Tab(
                            selected = activeTab == tab,
                            onClick = { viewModel.selectTab(tab) },
                            modifier = Modifier.testTag("advanced_selected_tab_${tab.name}")
                                .then(if (title != tab.title) Modifier.semantics { contentDescription = fullTitle }
                                    else Modifier),
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (requiresPro) {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = tr("Necesită Synthesis Pro"),
                                            tint = AccentAmber,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                    Text(
                                        title,
                                        color = if (activeTab == tab) AccentCyan else TextSecondary,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (activeTab == tab) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        )
                    }
                }
            }

            activeTab.inputNote()?.takeUnless {
                activeTab == AdvancedTab.JWST_SPECTROSCOPY || activeTab == AdvancedTab.JWST_SPECTRA
            }?.let { note ->
                Text(note, color = TextSecondary, style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp))
            }
            when (activeTab) {
                AdvancedTab.EXTRATERRESTRIAL_LIFE -> ExtraterrestrialLifeView(
                    targets = extraterrestrialTargets,
                    telescopeFeeds = activeTelescopeFeeds,
                    liveSyncResult = liveAstrobiologySyncResult,
                    isSyncing = isSyncingAstrobiology,
                    onTriggerLiveNasaSync = { viewModel.triggerLiveNasaAstrobiologySync() },
                    onSlewToTarget = { targetQuery ->
                        val famousMatch = viewModel.arSkyTrackerService.getFamousTargets().singleOrNull {
                            it.name.contains(targetQuery, ignoreCase = true) ||
                                targetQuery.contains(it.name.substringBefore(" ("), ignoreCase = true)
                        }
                        if (famousMatch == null) {
                            Toast.makeText(
                                context,
                                trNow("Ținta '$targetQuery' nu are coordonate GoTo în catalog."),
                                Toast.LENGTH_SHORT
                            ).show()
                            return@ExtraterrestrialLifeView
                        }
                        viewModel.arSkyTrackerService.slewCameraToTarget(famousMatch)
                        val message = viewModel.requestSkyGoto(famousMatch.id)
                        viewModel.selectTab(AdvancedTab.AR_SKY_CAMERA)
                        Toast.makeText(context, trNow(message), Toast.LENGTH_SHORT).show()
                    }
                )
                AdvancedTab.BIOSIGNATURES,
                AdvancedTab.TECHNOSIGNATURES -> AstrobiologyView(
                    biosignatures = biosignatures,
                    technosignatures = technosignatures,
                    showTechnosignatures = activeTab == AdvancedTab.TECHNOSIGNATURES
                )
                AdvancedTab.DILUTION_RESCUE,
                AdvancedTab.FALSE_POSITIVE_RESCUE -> FalsePositiveRescueView(
                    rescues = dilutionRescues,
                    onOpenDeblender = { showDeblendDialog = true }
                )
                AdvancedTab.HARMONIC_STITCH,
                AdvancedTab.HARMONIC_STITCHER -> HarmonicStitcherView(harmonicStitches, viewModel.harmonicStatus.collectAsState().value, viewModel::scanHarmonicTarget)
                AdvancedTab.CLIMATE_SIMULATOR -> ClimateSimulatorView(
                    result = climateResult,
                    onSimulate = { name, insolation, co2, press ->
                        viewModel.updateClimate(name, insolation, co2, press)
                    }
                )
                AdvancedTab.LIVE_SKY_RADAR,
                AdvancedTab.SKY_RADAR -> SkyRadarView(
                    transits = liveTransits,
                    onSendGpsAlert = { target ->
                        val hasLoc = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.ACCESS_FINE_LOCATION
                        ) == PackageManager.PERMISSION_GRANTED
                        val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) == PackageManager.PERMISSION_GRANTED
                        } else true

                        if (!hasLoc || !hasNotif) {
                            pendingAlertTarget = target
                            showGpsAlertRationaleDialog = true
                        } else {
                            viewModel.triggerGpsTransitNotification(target)
                        }
                    },
                    onExport = { target, format ->
                        viewModel.exportTargetFormat(target, format)
                    },
                    onSlewMount = { target ->
                        viewModel.selectTab(AdvancedTab.TELESCOPE_CONTROL)
                        if (!mountTelemetry.isConnected) {
                            Toast.makeText(
                                context,
                                trNow("Conectează montura (USB-OTG / WiFi / Simulator) înainte de GoTo."),
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            viewModel.slewMountToTarget(target.candidateName)
                            Toast.makeText(context, trNow("GoTo solicitat pentru ${target.candidateName}. Verifică starea monturii."), Toast.LENGTH_SHORT).show()
                        }
                    }
                )
                AdvancedTab.MAST_BATCH -> MastBatchProcessingView(
                    jobs = batchJobs,
                    summary = batchSummary,
                    isRunning = isBatchRunning,
                    campaigns = batchCampaigns,
                    onStartProcessing = { viewModel.startBatchProcessing(context) },
                    onPauseProcessing = { viewModel.pauseBatchProcessing() },
                    onEnqueueCampaign = { camp -> viewModel.enqueueBatchCampaign(camp) },
                    onEnqueueBulkText = { text, mission -> viewModel.enqueueBulkByText(text, mission) },
                    onCancelJob = { jobId -> viewModel.cancelBatchJob(jobId) },
                    onClearQueue = { viewModel.clearBatchQueue() },
                    onRetryFailed = { viewModel.retryFailedBatchJobs() },
                    onInspectJobInLightCurve = { job -> viewModel.inspectBatchJobInLightCurve(job) }
                )
                AdvancedTab.MAST_SYNC -> MastSyncView(
                    syncState = mastSyncState,
                    lastResult = lastMastResult,
                    curatedTargets = curatedMastTargets,
                    onSyncTarget = viewModel::syncMastData
                )
                AdvancedTab.FITS_SUMMARY -> {
                    val fitsSummaryText = telescopeVisionState.lastLoadedFitsHeader?.let(::formatFitsSummary).orEmpty()
                    FitsHeaderSummaryScreen(
                        headerSummary = fitsSummaryText,
                        onExportPdf = { fitsPdfExportLauncher.launch("sintesys-fits-summary.pdf") },
                        onSharePdf = { viewModel.shareFitsSummaryPdf(context) },
                        onOpenPdf = { viewModel.openFitsSummaryPdf(context) },
                        onLoadFitsFile = { file -> viewModel.ingestTelescopeFitsFileSuspending(file) },
                        onOpenTelescopeVision = { viewModel.selectTab(AdvancedTab.TELESCOPE_VISION) }
                    )
                }
                AdvancedTab.TELESCOPE_VISION -> TelescopeCameraVisionView(
                    visionState = telescopeVisionState,
                    viewfinderBitmap = telescopeViewfinderBitmap,
                    onStartPipeline = { src -> viewModel.startTelescopeVision(src) },
                    onStopPipeline = { viewModel.stopTelescopeVision() },
                    onResetPhotometry = { viewModel.resetTelescopeVisionPhotometry() },
                    onSelectStarAt = { x, y, isTarget -> viewModel.selectTelescopeVisionStar(x, y, isTarget) },
                    onIngestFitsBytes = { bytes -> viewModel.ingestTelescopeFitsBytes(bytes) },
                    onUpdateApertureRadii = { ap, skyIn, skyOut -> viewModel.updateTelescopeApertureRadii(ap, skyIn, skyOut) },
                    onTransferToOfficialSession = {
                        viewModel.transferVisionDataToOfficialSession()
                        viewModel.selectTab(AdvancedTab.LIVE_PHOTOMETRY)
                    },
                    onRunPeriodicBlsScan = { pMin, pMax, rStar, mStar ->
                        viewModel.runPeriodicBlsScanOnVision(pMin ?: 0.5, pMax ?: 30.0, rStar, mStar)
                    },
                    onOpenFitsSummary = { viewModel.selectTab(AdvancedTab.FITS_SUMMARY) }
                )
                AdvancedTab.TELESCOPE_CONTROL -> TelescopeControlView(
                    telemetry = mountTelemetry,
                    transits = liveTransits,
                    onConnectUsb = { viewModel.connectMountUsb() },
                    onConnectWifi = { ip, port -> viewModel.connectMountWifi(ip, port) },
                    onConnectSim = { viewModel.connectMountSim() },
                    onDisconnect = { viewModel.disconnectMount() },
                    onSelectProtocol = { proto -> viewModel.setMountProtocol(proto.name) },
                    onSlewTarget = { target -> viewModel.slewMountToTarget(target.candidateName) },
                    onJog = { dir, rate -> viewModel.jogMount(dir.name, rate.multiplier.toFloat()) },
                    onEmergencyStop = { viewModel.emergencyStopMount() },
                    onPark = { viewModel.parkMount() },
                    onToggleTracking = { viewModel.toggleMountTracking() }
                )
                AdvancedTab.LIVE_PHOTOMETRY -> LivePhotometryView(
                    session = liveSession,
                    onImportRealData = { text, target, host, timeUnit, ownGround ->
                        viewModel.importRealPhotometricFile(text, target ?: "", host ?: "", timeUnit, ownGround)
                    },
                    onLoadArchiveDataset = viewModel::loadWasp12ArchivePhotometry,
                    onUpdateObserver = { name, code, loc, tel, cam, filt, cStar, cMag, kStar, kMag ->
                        viewModel.updateObserverSettings(
                            name = name,
                            code = code,
                            loc = loc,
                            telescope = tel,
                            camera = cam,
                            filter = filt,
                            cStar = cStar,
                            cMag = cMag,
                            kStar = kStar,
                            kMag = kMag
                        )
                    },
                    onReset = { viewModel.resetPhotometrySession() },
                    onGenerateEtd = { viewModel.generateOfficialEtdReport() },
                    onGenerateAavso = { viewModel.generateOfficialAavsoReport() },
                    onGenerateAavsoExoplanet = { viewModel.generateAavsoExoplanetReport(it) },
                    onGenerateNasaTfop = { viewModel.generateOfficialNasaTfopReport() },
                    onGenerateVoTable = { viewModel.generateOfficialVoTableXml() },
                    onOpenVisionEngine = { viewModel.selectTab(AdvancedTab.TELESCOPE_VISION) },
                    periodicResult = periodicTransitResult,
                    onRunPeriodicBlsScan = { pMin, pMax, rStar, mStar ->
                        viewModel.runBlsAnalysisOnCurrentData(pMin ?: 0.5, pMax ?: 30.0, rStar, mStar)
                    }
                )
                AdvancedTab.SMART_SCOPE -> SmartScopeView(
                    telemetry = smartScopeTelemetry,
                    transits = liveTransits,
                    onConnect = { model, ip, port -> viewModel.connectSmartScope(model, ip, port) },
                    onDisconnect = { viewModel.disconnectSmartScope() },
                    onSelectModel = { model -> viewModel.selectSmartScopeModel(model) },
                    onSlewTarget = { target -> viewModel.slewSmartScopeToTarget(target) },
                    onStartSequence = { exp, gain, filter -> viewModel.startSmartScopeSequence(exp, gain, filter) },
                    onStopSequence = { viewModel.stopSmartScopeSequence() },
                    onOpenVisionEngine = { viewModel.selectTab(AdvancedTab.TELESCOPE_VISION) },
                    onOpenTelescopeControl = { viewModel.selectTab(AdvancedTab.TELESCOPE_CONTROL) }
                )
                AdvancedTab.BIG_BANG_COSMOLOGY -> BigBangUniverseScreen(
                    engine = viewModel.bigBangCosmologyEngine
                )
                AdvancedTab.BLACK_HOLES -> BlackHoleRelativityScreen(
                    engine = viewModel.blackHoleRelativityEngine
                )
                AdvancedTab.PLATO_SEISMOLOGY,
                AdvancedTab.PLATO_ASTEROSEISMOLOGY -> PlatoAsteroseismologyView(
                    targets = platoTargets
                )
                AdvancedTab.JWST_SPECTRA,
                AdvancedTab.JWST_SPECTROSCOPY -> JwstTransmissionSpectroscopyView(
                    spectra = jwstSpectra,
                    viewModel = viewModel,
                    inputProvenance = activeTab.inputNote()
                )
                AdvancedTab.ROMAN_MICROLENSING -> RomanMicrolensingView(
                    engine = viewModel.romanMicrolensingEngine
                )
                AdvancedTab.AR_SKY_CAMERA -> ArSkyCameraScreen(
                    arService = viewModel.arSkyTrackerService,
                    onNavigateBack = { viewModel.selectTab(AdvancedTab.SMART_SCOPE) },
                    onSlewTelescope = viewModel::requestSkyGoto
                )
                AdvancedTab.EXOMOON_OCEANS -> ExomoonTidalOceanView(
                    exomoons = exomoons
                )
                AdvancedTab.SPACE_WEATHER -> SpaceWeatherMagnetosphereView(
                    assessments = spaceWeatherAssessments,
                    liveSwpc = liveSpaceWeather
                )
            }
        }
    }

    if (showDeblendDialog) {
        CustomDeblendDialog(
            onDismiss = { showDeblendDialog = false },
            onDeblend = { name, tic, depth, tMag, nMag, sep, rad ->
                viewModel.rescueCustomCandidate(
                    name = name,
                    ticId = tic,
                    status = "User-entered dilution scenario; no archive disposition",
                    depthPpm = depth,
                    targetMag = tMag,
                    neighborMag = nMag,
                    sepArcsec = sep,
                    radSun = rad
                )
                showDeblendDialog = false
            }
        )
    }

    if (exportModalContent != null) {
        val content = exportModalContent!!
        val formatTitle = "Export Data"
        AlertDialog(
            onDismissRequest = { viewModel.dismissExportModal() },
            title = { Text(formatTitle, color = AccentCyan) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        content,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = Color(0xFFE2E8F0),
                        lineHeight = 16.sp
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Telescope Target", content))
                        Toast.makeText(context, trNow("Fișier copiat în clipboard!"), Toast.LENGTH_SHORT).show()
                        viewModel.dismissExportModal()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("COPIAZĂ ÎN CLIPBOARD")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissExportModal() }) {
                    Text("ÎNCHIDE", color = TextSecondary)
                }
            }
        )
    }

    if (showAllModulesDialog) {
        AllModulesCatalogDialog(
            currentTab = selectedTab,
            onSelectTab = { tab ->
                viewModel.selectTab(tab)
                showAllModulesDialog = false
            },
            onDismiss = { showAllModulesDialog = false },
            contextStatus = if (scaledNarrowLab) {
                {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("DISCOVERY & GOTO LAB", color = TextSecondary, style = MaterialTheme.typography.labelMedium)
                        accessBadge()
                    }
                }
            } else null
        )
    }

    if (alertSuccessMessage != null) {
        AlertDialog(
            onDismissRequest = { viewModel.clearAlertMessage() },
            icon = { Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = AccentAmber) },
            title = { Text("Notificare & Status Laborator", color = AccentAmber) },
            text = { Text(alertSuccessMessage!!, color = Color.White,
                modifier = Modifier.testTag("advanced_lab_alert_message")) },
            confirmButton = {
                Button(
                    onClick = { viewModel.clearAlertMessage() },
                    colors = ButtonDefaults.buttonColors(containerColor = AccentAmber, contentColor = Color.Black)
                ) {
                    Text("AM ÎNȚELES")
                }
            }
        )
    }
}

@Composable
private fun TelescopeControlView(
    telemetry: MountTelemetry,
    transits: List<LiveTransitTarget>,
    onConnectUsb: () -> Unit,
    onConnectWifi: (String, Int) -> Unit,
    onConnectSim: () -> Unit,
    onDisconnect: () -> Unit,
    onSelectProtocol: (MountProtocol) -> Unit = {},
    onSlewTarget: (LiveTransitTarget) -> Unit,
    onJog: (SlewDirection, SlewRate) -> Unit,
    onEmergencyStop: () -> Unit,
    onPark: () -> Unit,
    onToggleTracking: () -> Unit
) {
    var selectedRate by remember { mutableStateOf(SlewRate.CENTER_8X) }
    var wifiIp by remember { mutableStateOf("192.168.4.1") }
    var wifiPort by remember { mutableStateOf("4030") }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // PANOU CONEXIUNE & PROTOCOL
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, if (telemetry.isConnected) AccentGreen else AccentCyan.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Surface(
                                shape = CircleShape,
                                color = if (telemetry.isConnected) AccentGreen else Color(0xFFEF4444),
                                modifier = Modifier.size(10.dp)
                            ) {}
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    if (telemetry.isConnected) "MONTURĂ CONECTATĂ: ${telemetry.connectionMode.displayName}"
                                    else "MONTURĂ DECONECTATĂ",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (telemetry.isConnected) AccentGreen else Color.White
                                )
                                Text(
                                    "Protocol activ: ${telemetry.protocol.displayName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AccentCyan
                                )
                            }
                        }
                        if (telemetry.isConnected) {
                            TextButton(onClick = onDisconnect) {
                                Text("DECONECTEAZĂ", color = Color(0xFFEF4444), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        "SELECTEAZĂ TIPUL DE TELESCOP / MONTURĂ MOTORIZATĂ:",
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentAmber,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MountProtocol.values().forEach { proto ->
                            FilterChip(
                                selected = telemetry.protocol == proto,
                                onClick = {
                                    onSelectProtocol(proto)
                                    if (proto == MountProtocol.ASCOM_ALPACA) {
                                        wifiPort = "11123"
                                    } else {
                                        wifiPort = "4030"
                                    }
                                },
                                label = {
                                    Text(
                                        proto.shortLabel,
                                        fontSize = 11.sp,
                                        fontWeight = if (telemetry.protocol == proto) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        "Compatibil nativ cu Celestron NexStar 6SE / 8SE / Evolution (comenzi hexazecimale r/e/P#), " +
                                "Meade LX200 (:Sr/:Sd/:MS#), Sky-Watcher SynScan / OnStep (R/P#) și ASCOM Alpaca REST. " +
                                "Apasă pe orice țintă de mai jos pentru a roti montura direct la coordonate.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    ScientificActionGroup("telescope_mount_actions") { actionModifier ->
                        Button(
                            onClick = onConnectUsb,
                            colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black),
                            modifier = actionModifier.testTag("mount_connect_usb"),
                            contentPadding = ScientificActionPadding,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.Usb, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("CABLU USB-OTG", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }

                        val mountContext = LocalContext.current
                        Button(
                            onClick = {
                                val p = wifiPort.toIntOrNull()?.takeIf { it in 1..65535 }
                                if (p == null) {
                                    Toast.makeText(mountContext, trNow("Port WiFi invalid (introdu 1–65535)."), Toast.LENGTH_SHORT).show()
                                } else {
                                    onConnectWifi(wifiIp.trim(), p)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentAmber, contentColor = Color.Black),
                            modifier = actionModifier.testTag("mount_connect_wifi"),
                            contentPadding = ScientificActionPadding,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.Wifi, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("WIFI ($wifiPort)", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = onConnectSim,
                            modifier = actionModifier.testTag("mount_connect_sim"),
                            contentPadding = ScientificActionPadding,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("SIMULATOR", fontSize = 11.sp, color = AccentGreen)
                        }
                    }

                    if (!telemetry.isConnected) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFF1E293B).copy(alpha = 0.6f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    "💡 GHID ADAPTOR PROLIFIC PL2303 & CELESTRON NEXSTAR:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AccentCyan,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    "1. Dacă ai testat cu 'Serial USB Terminal', închide complet acea aplicație (Swipe Up din Recente), altfel portul USB e blocat de Android!\n" +
                                            "2. Activează 'Conexiune OTG' în Setările telefonului dacă adaptorul nu este alimentat.\n" +
                                            "3. Asigură-te că telecomanda NexStar+ este aprinsă și a trecut de ecranul de inițializare.\n" +
                                            "4. Apasă 'CABLU USB-OTG' și 'Permite' la dialogul de sistem Android.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    fontSize = 10.sp,
                                    lineHeight = 14.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // TELEMETRIE COORDONATE CURENTE & OPRIRE DE URGENȚĂ
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, if (telemetry.isSlewing) AccentAmber else DarkBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val isSimulation = telemetry.connectionMode == MountConnectionMode.SIMULATION_MODE
                            Text(if (isSimulation) "SIMULATED POSITION" else "PHYSICAL POSITION UNCONFIRMED",
                                style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            Text(
                                "Țintă: ${telemetry.targetName ?: "Stea / Coordonate Curente"}",
                                style = MaterialTheme.typography.titleSmall,
                                color = if (telemetry.isSlewing) AccentAmber else AccentGreen,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text("RA: ${if (isSimulation) telemetry.currentRaFormatted else "N/A"}", style = MaterialTheme.typography.titleMedium, color = AccentCyan)
                            Text("Dec: ${if (isSimulation) telemetry.currentDecFormatted else "N/A"}", style = MaterialTheme.typography.titleMedium, color = AccentCyan)
                            val altText = telemetry.currentAltitudeDeg?.takeIf { isSimulation }?.let { String.format(java.util.Locale.US, "%.1f°", it) } ?: "N/A"
                            val azText = telemetry.currentAzimuthDeg?.takeIf { isSimulation }?.let { String.format(java.util.Locale.US, "%.1f°", it) } ?: "N/A"
                            Text(
                                "Alt: $altText • Az: $azText",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }

                        Surface(
                            color = (if (telemetry.isSlewing) AccentAmber else if (telemetry.isTracking) AccentGreen else Color.Gray).copy(alpha = 0.2f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                if (telemetry.connectionMode != MountConnectionMode.SIMULATION_MODE) "STARE MECANICĂ NECONFIRMATĂ"
                                else if (telemetry.isSlewing) "⚡ ROTAȚIE MOTOARE (GoTo)"
                                else if (telemetry.isTracking) "★ URMARE SIDERALE ACTIVĂ"
                                else "MOTOARE OPRITE",
                                color = if (telemetry.isSlewing) AccentAmber else if (telemetry.isTracking) AccentGreen else Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // VIZOR GRAFIC ÎN TIMP REAL PENTRU POZIȚIA TELESCOPULUI PE BOLTA CEREASCĂ
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF040814))
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            // Grid lines
                            for (i in 1..3) {
                                val gx = w * (i / 4f)
                                val gy = h * (i / 4f)
                                drawLine(Color(0xFF1E293B), Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
                                drawLine(Color(0xFF1E293B), Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
                            }
                            // The service only generates positions for the simulator.
                            // Connection/command state is not measured physical pointing.
                            if (telemetry.connectionMode != MountConnectionMode.SIMULATION_MODE) return@Canvas
                            // Map RA (0..24h) to X and Dec (-90..+90°) to Y
                            val normX = ((telemetry.currentRaHours.coerceIn(0.0, 24.0) / 24.0) * (w - 32f) + 16f).toFloat()
                            val normY = (((90.0 - telemetry.currentDecDegrees.coerceIn(-90.0, 90.0)) / 180.0) * (h - 32f) + 16f).toFloat()
                            val reticleColor = if (telemetry.isSlewing) AccentAmber else AccentGreen

                            // Outer ring & crosshair
                            drawCircle(
                                color = reticleColor.copy(alpha = 0.25f),
                                radius = 22f,
                                center = Offset(normX, normY)
                            )
                            drawCircle(
                                color = reticleColor,
                                radius = 14f,
                                center = Offset(normX, normY),
                                style = Stroke(width = 2.5f)
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 3.5f,
                                center = Offset(normX, normY)
                            )
                            drawLine(reticleColor, Offset(normX - 24f, normY), Offset(normX - 8f, normY), strokeWidth = 2f)
                            drawLine(reticleColor, Offset(normX + 8f, normY), Offset(normX + 24f, normY), strokeWidth = 2f)
                            drawLine(reticleColor, Offset(normX, normY - 24f), Offset(normX, normY - 8f), strokeWidth = 2f)
                            drawLine(reticleColor, Offset(normX, normY + 8f), Offset(normX, normY + 24f), strokeWidth = 2f)
                        }
                    }
                    Text(
                        if (telemetry.connectionMode == MountConnectionMode.SIMULATION_MODE) "SIMULATION ONLY"
                        else "SELECTED TARGET • MECHANICAL STATE UNCONFIRMED",
                        color = if (telemetry.isSlewing) AccentAmber else AccentCyan,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .padding(8.dp)
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // BUTON MARE OPRIRE DE URGENȚĂ
                    Button(
                        onClick = onEmergencyStop,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626), contentColor = Color.White),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Default.StopCircle, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("⚠️ SOLICITĂ OPRIREA", fontWeight = FontWeight.Black)
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onPark,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("PARCHEAZĂ (HOME)")
                        }

                        OutlinedButton(
                            onClick = onToggleTracking,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (telemetry.isTracking) "OPREȘTE TRACKING" else "PORNEȘTE TRACKING")
                        }
                    }
                }
            }
        }

        // TELECOMANDĂ VIRTUALĂ D-PAD (MANUAL JOGGING PAD)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, DarkBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "TELECOMANDĂ MANUALĂ MOTOARE (VIRTUAL D-PAD)",
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Mișcă manual axele RA (Est/Vest) și Dec (Nord/Sud) pentru centrarea stelei în câmpul vizual.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // SELECTOR VITEZA MOTOARE
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SlewRate.values().forEach { rate ->
                            FilterChip(
                                selected = selectedRate == rate,
                                onClick = { selectedRate = rate },
                                label = { Text(rate.label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // D-PAD CONTROLLER
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        IconButton(
                            onClick = { onJog(SlewDirection.NORTH, selectedRate) },
                            modifier = Modifier.size(54.dp).background(AccentCyan.copy(alpha = 0.2f), CircleShape)
                        ) {
                            Icon(Icons.Default.KeyboardArrowUp, contentDescription = tr("North"), tint = AccentCyan, modifier = Modifier.size(32.dp))
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(32.dp)
                        ) {
                            IconButton(
                                onClick = { onJog(SlewDirection.WEST, selectedRate) },
                                modifier = Modifier.size(54.dp).background(AccentCyan.copy(alpha = 0.2f), CircleShape)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = tr("West"), tint = AccentCyan, modifier = Modifier.size(32.dp))
                            }

                            Surface(
                                shape = CircleShape,
                                color = DarkBorder,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text("GoTo", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                }
                            }

                            IconButton(
                                onClick = { onJog(SlewDirection.EAST, selectedRate) },
                                modifier = Modifier.size(54.dp).background(AccentCyan.copy(alpha = 0.2f), CircleShape)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = tr("East"), tint = AccentCyan, modifier = Modifier.size(32.dp))
                            }
                        }

                        IconButton(
                            onClick = { onJog(SlewDirection.SOUTH, selectedRate) },
                            modifier = Modifier.size(54.dp).background(AccentCyan.copy(alpha = 0.2f), CircleShape)
                        ) {
                            Icon(Icons.Default.KeyboardArrowDown, contentDescription = tr("South"), tint = AccentCyan, modifier = Modifier.size(32.dp))
                        }
                    }
                }
            }
        }

        // ȚINTE EXOPLANETARE PENTRU ORIENTARE AUTOMATĂ (GoTo SLEW)
        item {
            Text(
                "ORIENTARE AUTOMATĂ LA ȚINTE ACTIVE (GoTo - ${telemetry.protocol.shortLabel}):",
                style = MaterialTheme.typography.labelMedium,
                color = AccentGreen
            )
        }

        items(transits) { t ->
            val isCurrentTarget = telemetry.targetName == t.candidateName
            val isSimulation = telemetry.connectionMode == MountConnectionMode.SIMULATION_MODE
            val isSlewingThis = isCurrentTarget && isSimulation && telemetry.isSlewing
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (isCurrentTarget) Color(0xFF0A1D37) else DarkSurface
                ),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(
                    if (isCurrentTarget) 1.5.dp else 1.dp,
                    if (isSlewingThis) AccentAmber else if (isCurrentTarget) AccentGreen else DarkBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSlewTarget(t) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            t.candidateName,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (isCurrentTarget) AccentCyan else Color.White,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "RA: ${t.rightAscension} • Dec: ${t.declination} • V = ${t.apparentVisualMag ?: "N/A"} mag",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        if (isCurrentTarget) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                if (isSimulation) "SIMULATION ONLY"
                                else "SELECTED TARGET • MECHANICAL STATE UNCONFIRMED",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSlewingThis) AccentAmber else AccentGreen,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Button(
                        onClick = { onSlewTarget(t) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isSlewingThis) AccentAmber else if (isCurrentTarget) AccentCyan else AccentGreen,
                            contentColor = Color.Black
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(
                            Icons.Default.Navigation,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            if (isSlewingThis) "ÎN MIȘCARE (${telemetry.slewProgressPercent}%)"
                            else if (isCurrentTarget) "SELECTED TARGET"
                            else "ROTEȘTE AICI",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // TERMINAL SERIAL COMMAND LOG
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF030508)),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, Color(0xFF1E293B))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "TERMINAL PROTOCOL (${telemetry.protocol.shortLabel}):",
                            style = MaterialTheme.typography.labelSmall,
                            color = AccentCyan
                        )
                        Text("Baud: 9600 8N1", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    telemetry.statusLog.take(8).forEach { log ->
                        Text(
                            log,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = if (log.contains("⚠️") || log.contains("Eroare")) Color(0xFFEF4444) else Color(0xFF94A3B8),
                            lineHeight = 16.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AstrobiologyView(
    biosignatures: List<BiosignatureAssessment>,
    technosignatures: List<TechnosignatureCandidate>,
    showTechnosignatures: Boolean
) {
    val window = LocalConfiguration.current
    val shortWideViewport = window.screenWidthDp >= 600 && window.screenHeightDp <= 420
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp)
            .testTag(if (showTechnosignatures) "technosignature_results" else "biosignature_results"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (!showTechnosignatures) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Biotech, contentDescription = null, tint = AccentGreen)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "ATMOSPHERIC CHEMICAL DISEQUILIBRIUM",
                                style = MaterialTheme.typography.titleSmall,
                                color = AccentGreen
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "Spectral features depend on the retrieval model. Methane and oxidants can have abiotic sources. A screening score cannot establish the presence of life.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            items(biosignatures) { bio ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bio.planetName, style = MaterialTheme.typography.titleMedium, color = Color.White)
                                Text("Host: ${bio.hostStar} • Teq = ${bio.equilibriumTempK.takeIf { it.isFinite() && it > 0.0 }?.let { "${it.roundToInt()} K" } ?: "N/A"}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                            Surface(
                                color = AccentGreen.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    bio.biosignatureScore.takeIf { it.isFinite() }?.let { "INDEX ${it.roundToInt()}/100" } ?: "INDEX N/A",
                                    color = AccentGreen,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            bio.thermodynamicDisequilibriumMetric.takeIf { it.isFinite() }?.let { String.format(Locale.US, "CH4 + O2 initial-affinity proxy: %.3g J/mol-atm", it) } ?: "CH4 + O2 initial-affinity proxy: N/A",
                            style = MaterialTheme.typography.labelMedium,
                            color = AccentCyan
                        )

                        Spacer(modifier = Modifier.height(8.dp))
                        Text(if (bio.detectedMolecules.isEmpty()) "No eligible bands in this dataset" else "Reported bands ≥ 3σ", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            bio.detectedMolecules.forEach { mol ->
                                Surface(
                                    color = (if (mol.isBiosignatureCandidate) AccentGreen else AccentCyan).copy(alpha = 0.15f),
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        "${mol.formula} (${mol.detectionSigma}σ)",
                                        color = if (mol.isBiosignatureCandidate) AccentGreen else AccentCyan,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        listOf(bio.thermodynamicAssumptions, bio.retrievalAssumptionsNote, bio.abioticAlternativeRisk)
                            .filter { it.isNotBlank() && it != "N/A" }.forEach { note ->
                                Text(note, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                        Text(bio.biologicalExplanation, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                }
            }
        } else {
            item {
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, AccentMagenta.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AutoMode, contentDescription = null, tint = AccentMagenta)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "PHOTOMETRIC ANOMALIES",
                                style = MaterialTheme.typography.titleSmall,
                                color = AccentMagenta
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "Dust, starspots and blending can distort transit profiles. An asymmetric dip alone cannot establish an artificial origin.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                }
            }

            itemsIndexed(technosignatures, key = { index, _ -> "technosignature_$index" }) { index, tech ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, DarkBorder)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        ScientificResultHeading("technosignature_heading_$index",
                            minimumInlineWidth = if (shortWideViewport) 340.dp else 420.dp,
                            title = { titleModifier ->
                            Column(modifier = titleModifier) {
                                Text(tech.candidateName, style = MaterialTheme.typography.titleMedium, color = Color.White)
                                Text("Host Star: ${tech.hostStar}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                        }, badge = {
                            Surface(
                                color = AccentMagenta.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    tech.heuristicAnomalyIndex.takeIf { it.isFinite() }?.let { "ANOMALY IDX ${it.roundToInt()}/100" } ?: "ANOMALY IDX N/A",
                                    color = AccentMagenta,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                        .testTag("technosignature_badge_$index")
                                )
                            }
                        })

                        Spacer(modifier = Modifier.height(10.dp))
                        FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            maxItemsInEachRow = if (LocalDensity.current.fontScale >= 1.3f) 2 else 3) {
                            AstroMetricItem("Transit Asymmetry", tech.transitAsymmetryIndex.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.2f%%", it * 100) } ?: "N/A")
                            AstroMetricItem("Ingress vs Egress", if (tech.transitAsymmetryIndex.isFinite()) "${tech.ingressDurationHours}h / ${tech.egressDurationHours}h" else "N/A")
                            AstroMetricItem("Depth variation", tech.depthVariancePpm.takeIf { tech.transitAsymmetryIndex.isFinite() && it.isFinite() && it >= 0.0 }?.let { "${it.roundToInt()} ppm" } ?: "N/A")
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        if (tech.eventSegmentAndVarianceDefinition.isNotBlank()) {
                            Text(tech.eventSegmentAndVarianceDefinition, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                        Text(tech.physicalDescription, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Natural Hypothesis: ${tech.naturalPhenomenaHypothesis}", style = MaterialTheme.typography.bodySmall, color = AccentCyan)
                    }
                }
            }
        }
    }
}

@Composable
private fun FalsePositiveRescueView(
    rescues: List<DilutionRescueCandidate>,
    onOpenDeblender: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.FilterCenterFocus, contentDescription = null, tint = AccentAmber)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "DILUTION SCENARIO • TWO-SOURCE MODEL",
                            style = MaterialTheme.typography.titleSmall,
                            color = AccentAmber
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Enter same-passband magnitudes and angular separation. The model assumes a Gaussian aperture response; it does not query Gaia, measure contamination, establish composition or classify false positives.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onOpenDeblender,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("ENTER DILUTION SCENARIO")
                    }
                }
            }
        }

        items(rescues) { res ->
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    if (res.isRescuedToRockyPlanet) AccentGreen else DarkBorder
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(res.candidateName, style = MaterialTheme.typography.titleMedium, color = Color.White)
                            Text("TIC ${res.ticId} • Original: ${res.originalNasaStatus}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                        if (res.isRescuedToRockyPlanet) {
                            Surface(
                                color = AccentGreen.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    "★ RESCUED ROCKY PLANET",
                                    color = AccentGreen,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            maxItemsInEachRow = if (LocalDensity.current.fontScale >= 1.3f) 2 else 3) {
                        AstroMetricItem("Input depth", res.observedTransitDepthPpm.takeIf { it.isFinite() }?.let { "${it.roundToInt()} ppm" } ?: "N/A")
                        AstroMetricItem("Modeled blend fraction", res.dilutionCorrectionFactor.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.1f%%", it * 100.0) } ?: "N/A", highlightColor = AccentAmber)
                        AstroMetricItem("Modeled depth", res.trueTransitDepthPpm.takeIf { it.isFinite() }?.let { "${it.roundToInt()} ppm" } ?: "N/A", highlightColor = AccentGreen)
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            maxItemsInEachRow = if (LocalDensity.current.fontScale >= 1.3f) 2 else 3) {
                        AstroMetricItem("Apparent Radius", "${String.format(Locale.US, "%.2f", res.apparentRadiusEarth)} R⊕")
                        AstroMetricItem("Modeled radius", res.trueCorrectedRadiusEarth.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.2f R⊕", it) } ?: "N/A", highlightColor = AccentCyan)
                        AstroMetricItem("Input separation", "${String.format(Locale.US, "%.1f", res.angularSeparationArcsec)}\"")
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(res.rescueVerdict, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun HarmonicStitcherView(stitches: List<HarmonicStitchCandidate>, status: String, onScan: (String) -> Unit) {
    var tic by remember { mutableStateOf("") }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Timeline, contentDescription = null, tint = AccentCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "CROSS-YEAR MULTI-SECTOR STITCHING",
                            style = MaterialTheme.typography.titleSmall,
                            color = AccentCyan
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Scan verified TESS FITS for isolated dips in distinct sectors. P = ΔT / k gives possible periods, not a confirmed orbit.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }

        item {
            OutlinedTextField(value = tic, onValueChange = { tic = it }, label = { Text("TIC ID") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = { onScan(tic) }, enabled = tic.isNotBlank()) { Text("Scan MAST FITS") }
            Text(status, color = TextSecondary)
        }
        items(stitches) { stitch ->
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, DarkBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(stitch.candidateName, style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text("TIC ${stitch.ticId} • Sector ${stitch.sector1} to Sector ${stitch.sector2} (ΔT = ${String.format(Locale.US, "%.1f", stitch.deltaDays)} days)", style = MaterialTheme.typography.bodySmall, color = TextSecondary)

                    Spacer(modifier = Modifier.height(12.dp))

                    FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            maxItemsInEachRow = if (LocalDensity.current.fontScale >= 1.3f) 2 else 3) {
                        AstroMetricItem("Reference alias (k=1)", if (stitch.referenceAliasPeriodDays.isFinite()) "${String.format(Locale.US, "%.2f", stitch.referenceAliasPeriodDays)} days" else "N/A", highlightColor = AccentCyan)
                        AstroMetricItem("Modeled axis (k=1)", stitch.referenceSemiMajorAxisAu.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.3f AU", it) } ?: "N/A")
                        if (stitch.observedRecipe == null)
                            AstroMetricItem("Preview aliases", stitch.candidateHarmonics.size.takeIf { it > 0 }?.toString() ?: "N/A", highlightColor = AccentGreen)
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text(when (stitch.coverageStatus) {
                        "THIRD_SECTOR_TIMING_ONLY_NOT_CONFIRMED" -> "Third-sector timing only, unconfirmed"
                        "OBSERVED_DIP_PAIR_NOT_VALIDATED" -> "Unverified pair of dips"
                        else -> stitch.coverageStatus
                    }, color = TextSecondary)
                    Text(stitch.preconfiguredWindowsNote.orEmpty(), color = TextSecondary)
                    Text("Harmonic Period Aliases (P = ΔT / k):", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Spacer(modifier = Modifier.height(6.dp))

                    val observed = stitch.observedRecipe != null
                    var firstK by androidx.compose.runtime.saveable.rememberSaveable(
                        stitch.ticId, stitch.epoch1Btjd, stitch.epoch2Btjd
                    ) { mutableIntStateOf(1) }
                    var jump by remember(firstK) { mutableStateOf(firstK.toString()) }
                    val pageSize = com.synthesis.engine.exoplanet.MultiSectorHarmonicStitcherEngine.ALIAS_PAGE_SIZE
                    val aliases = remember(stitch, firstK) {
                        if (observed) com.synthesis.engine.exoplanet.observedHarmonicPage(stitch, firstK)
                        else stitch.candidateHarmonics
                    }
                    if (observed) {
                        Text("Only the displayed aliases are computed. O−C uses the nearest cycle; timing errors are unavailable. No alias is selected or excluded.",
                            color = TextSecondary)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween) {
                            androidx.compose.material3.TextButton(onClick = { firstK = (firstK - pageSize).coerceAtLeast(1) },
                                enabled = firstK > 1) { Text("‹") }
                            Text("k = ${aliases.first().harmonicIndexK}–${aliases.last().harmonicIndexK}", color = TextSecondary)
                            androidx.compose.material3.TextButton(
                                onClick = { firstK = (firstK.toLong() + pageSize).coerceAtMost(Int.MAX_VALUE.toLong()).toInt() },
                                enabled = aliases.last().harmonicIndexK < Int.MAX_VALUE
                            ) { Text("›") }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(jump, { jump = it }, label = { Text("First k") },
                                singleLine = true, modifier = Modifier.weight(1f))
                            val requested = jump.trim().toIntOrNull()?.takeIf { it > 0 }
                            androidx.compose.material3.TextButton(onClick = { requested?.let { firstK = it } },
                                enabled = requested != null) { Text("Go") }
                        }
                    }
                    aliases.forEach { h ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val axis = h.semiMajorAxisAu.takeIf { it.isFinite() }?.let { String.format(Locale.US, " (%.3f AU)", it) }.orEmpty()
                            Text("k=${h.harmonicIndexK} • P = ${String.format(Locale.US, "%.9g", h.periodDays)} d$axis", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = Color.White)
                            Text(if (h.timingResidualsMinutes.isEmpty()) "NO TIMING TEST"
                                else h.timingResidualsMinutes.entries.joinToString("\n") { (s, residual) ->
                                    String.format(Locale.US, "S%d O−C %+.2f min", s, residual)
                                }, color = AccentAmber, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ClimateSimulatorView(
    result: ClimateSimulationResult?,
    onSimulate: (name: String, insolation: Double, co2: Double, press: Double) -> Unit
) {
    var insolation by remember { mutableFloatStateOf(1.0f) }
    var co2Ppm by remember { mutableFloatStateOf(400f) }
    var pressureBar by remember { mutableFloatStateOf(1.0f) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "1D BUDYKO-SELLERS ENERGY BALANCE SIMULATOR",
                        style = MaterialTheme.typography.titleSmall,
                        color = AccentCyan
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Simulates ice-albedo feedback, greenhouse warming, and runaway climate bifurcations in real time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Stellar Insolation: ${String.format(Locale.US, "%.2f", insolation)} S☉", style = MaterialTheme.typography.labelSmall, color = Color.White)
                    Slider(
                        value = insolation,
                        onValueChange = {
                            insolation = it
                            onSimulate("Custom Exoplanet", insolation.toDouble(), climateCo2PartialPressureBar(co2Ppm.toDouble(), pressureBar.toDouble()), pressureBar.toDouble())
                        },
                        valueRange = 0.4f..1.8f
                    )

                    Text("Atmospheric CO2: ${co2Ppm.roundToInt()} ppm", style = MaterialTheme.typography.labelSmall, color = Color.White)
                    Slider(
                        value = co2Ppm,
                        onValueChange = {
                            co2Ppm = it
                            onSimulate("Custom Exoplanet", insolation.toDouble(), climateCo2PartialPressureBar(co2Ppm.toDouble(), pressureBar.toDouble()), pressureBar.toDouble())
                        },
                        valueRange = 10f..50000f
                    )

                    Text("Surface Pressure: ${String.format(Locale.US, "%.1f", pressureBar)} bar", style = MaterialTheme.typography.labelSmall, color = Color.White)
                    Slider(
                        value = pressureBar,
                        onValueChange = {
                            pressureBar = it
                            onSimulate("Custom Exoplanet", insolation.toDouble(), climateCo2PartialPressureBar(co2Ppm.toDouble(), pressureBar.toDouble()), pressureBar.toDouble())
                        },
                        valueRange = 0.1f..10.0f
                    )
                }
            }
        }

        if (result != null) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(
                        1.dp,
                        when (result.climateRegime) {
                            ClimateRegime.TROPICAL_SUPER_HABITABLE, ClimateRegime.TEMPERATE_EARTH_LIKE -> AccentGreen
                            ClimateRegime.RUNAWAY_GREENHOUSE -> Color(0xFFEF4444)
                            ClimateRegime.SNOWBALL_GLACIATED -> AccentCyan
                            ClimateRegime.AIRLESS_RADIATIVE_REFERENCE -> TextSecondary
                        }
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Heuristic scenario", style = MaterialTheme.typography.titleMedium, color = Color.White)
                            Surface(
                                color = AccentCyan.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    result.effectiveRadiativeTemperatureK?.let { String.format(Locale.US, "T_eff %.1f K", it) }
                                        ?: result.meanSurfaceTempC.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.1f °C", it) }
                                        ?: "N/A",
                                    color = AccentCyan,
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            maxItemsInEachRow = if (LocalDensity.current.fontScale >= 1.3f) 2 else 3) {
                            AstroMetricItem("Ice Line Latitude", result.polarIceLatitudeDeg.takeIf { it.isFinite() }?.let { "${it.roundToInt()}°" } ?: "N/A")
                            AstroMetricItem("Ice-Free Lat. Fraction", result.iceFreeSurfaceFractionPercent.takeIf { it.isFinite() }?.let { "${it.roundToInt()}%" } ?: "N/A", highlightColor = AccentGreen)
                            AstroMetricItem("Bond Albedo", "${String.format(Locale.US, "%.2f", result.bondAlbedo)}")
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(result.climateSummary, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun SkyRadarView(
    transits: List<LiveTransitTarget>,
    onSendGpsAlert: (LiveTransitTarget) -> Unit,
    onExport: (LiveTransitTarget, String) -> Unit,
    onSlewMount: (LiveTransitTarget) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "Transit radar and GPS alerts",
                        modifier = Modifier.fillMaxWidth().testTag("sky_radar_heading"),
                        style = MaterialTheme.typography.titleSmall,
                        color = AccentAmber
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.transit_radar_model_scope),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "Apasă pe butonul de alertă pentru notificare pe telefon sau pe butonul de orientare fizică pentru a roti telescopul la țintă.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }

        itemsIndexed(transits) { index, t ->
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, DarkBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    ScientificResultHeading("sky_radar_target_$index", minimumInlineWidth = 315.dp,
                        title = { titleModifier ->
                            Column(modifier = titleModifier) {
                                Text(t.candidateName, style = MaterialTheme.typography.titleMedium, color = Color.White)
                                Text("Constelație: ${t.constellation} • V = ${t.apparentVisualMag ?: "N/A"} mag", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                        }, badge = {
                            Surface(
                                color = AccentAmber.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    when {
                                        t.isInProgress -> stringResource(R.string.transit_radar_window_open)
                                        t.hoursUntilIngress != null && t.hoursUntilIngress.isFinite() ->
                                            stringResource(R.string.transit_radar_countdown, t.hoursUntilIngress.roundToInt())
                                        else -> stringResource(R.string.transit_radar_unavailable)
                                    },
                                    color = AccentAmber,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    FlowRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            maxItemsInEachRow = if (LocalDensity.current.fontScale >= 1.3f) 2 else 3) {
                        AstroMetricItem("Ascensie Dreaptă", t.rightAscension)
                        AstroMetricItem("Declinație", t.declination)
                        AstroMetricItem("Adâncime Tranzit", t.transitDepthPpm?.takeIf { it.isFinite() }?.let { "${it.roundToInt()} ppm" } ?: "N/A")
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(t.ephemerisReferenceDate, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Text(
                        stringResource(R.string.transit_radar_feasibility_hint, tr(t.amateurTelescopeFeasibility)),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // BUTON ORIENTARE FIZICĂ MOTOARE (GoTo)
                    Button(
                        onClick = { onSlewMount(t) },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Navigation, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("⚡ ROTEȘTE TELESCOPUL FIZIC AICI (GoTo Slew)", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // BUTON ALERTA GPS
                    OutlinedButton(
                        onClick = { onSendGpsAlert(t) },
                        enabled = t.nextTransitEpochBtjd != null,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("TRIMITE ALERTĂ GPS PE TELEFON", color = AccentAmber, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // BUTOANE EXPORT TELESCOP
                    Text("Export fișiere de telescop:", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onExport(t, "NINA") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(6.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text("N.I.N.A.", fontSize = 11.sp, color = AccentCyan)
                        }
                        OutlinedButton(
                            onClick = { onExport(t, "STELLARIUM") },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(6.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text("Stellarium", fontSize = 11.sp, color = AccentCyan)
                        }
                        OutlinedButton(
                            onClick = { onExport(t, "ASTROIMAGEJ") },
                            modifier = Modifier.weight(1.1f),
                            shape = RoundedCornerShape(6.dp),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp)
                        ) {
                            Text("AstroImageJ", fontSize = 11.sp, color = AccentCyan)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AstroMetricItem(label: String, value: String, highlightColor: Color = Color.White) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = highlightColor)
    }
}

@Composable
private fun CustomDeblendDialog(
    onDismiss: () -> Unit,
    onDeblend: (name: String, tic: String, depth: Double, tMag: Double, nMag: Double, sep: Double, rad: Double) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var tic by remember { mutableStateOf("") }
    var depth by remember { mutableStateOf("") }
    var targetMag by remember { mutableStateOf("") }
    var neighborMag by remember { mutableStateOf("") }
    var sepArcsec by remember { mutableStateOf("") }
    var radSun by remember { mutableStateOf("") }

    val parsedDepth = depth.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val parsedTargetMag = targetMag.toDoubleOrNull()?.takeIf { it.isFinite() }
    val parsedNeighborMag = neighborMag.toDoubleOrNull()?.takeIf { it.isFinite() }
    val parsedSep = sepArcsec.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
    val parsedRad = radSun.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val canDeblend = parsedDepth != null && parsedTargetMag != null && parsedNeighborMag != null && parsedSep != null && parsedRad != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("DILUTION SCENARIO • TWO-SOURCE MODEL", color = AccentGreen) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = if (LocalDensity.current.fontScale >= 1.3f) 1 else 2) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Candidate Name") },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = tic,
                        onValueChange = { tic = it },
                        label = { Text("TIC ID") },
                        modifier = Modifier.weight(1f)
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = if (LocalDensity.current.fontScale >= 1.3f) 1 else 2) {
                    OutlinedTextField(
                        value = depth,
                        onValueChange = { depth = it },
                        label = { Text("Obs Depth (ppm)") },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = sepArcsec,
                        onValueChange = { sepArcsec = it },
                        label = { Text("Separation (\")") },
                        modifier = Modifier.weight(1f)
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = if (LocalDensity.current.fontScale >= 1.3f) 1 else 2) {
                    OutlinedTextField(
                        value = targetMag,
                        onValueChange = { targetMag = it },
                        label = { Text("Target Gaia Mag") },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = neighborMag,
                        onValueChange = { neighborMag = it },
                        label = { Text("Neighbor Gaia Mag") },
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = radSun,
                    onValueChange = { radSun = it },
                    label = { Text("Host Star Radius R* (R☉)") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = canDeblend,
                onClick = {
                    val d = parsedDepth ?: return@Button
                    val tm = parsedTargetMag ?: return@Button
                    val nm = parsedNeighborMag ?: return@Button
                    val s = parsedSep ?: return@Button
                    val r = parsedRad ?: return@Button
                    onDeblend(name.trim().ifBlank { "Manual dilution scenario" }, tic.trim(), d, tm, nm, s, r)
                },
                colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black)
            ) {
                Text("EVALUATE DILUTION")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("CANCEL", color = TextSecondary) }
        }
    )
}

@Composable
fun AllModulesCatalogDialog(
    currentTab: AdvancedTab,
    onSelectTab: (AdvancedTab) -> Unit,
    onDismiss: () -> Unit,
    contextStatus: (@Composable () -> Unit)? = null
) {
    val registry = AdvancedTab.catalogModules
    val obsTabs = registry.filter { it.catalogGroup == AdvancedModuleGroup.OBSERVATION }
    val specTabs = registry.filter { it.catalogGroup == AdvancedModuleGroup.PLANETARY }
    val cosmoTabs = registry.filter { it.catalogGroup == AdvancedModuleGroup.COSMOLOGY }
    val totalModules = registry.size

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier.fillMaxSize().windowInsetsPadding(
                WindowInsets.safeDrawing.union(WindowInsets(top = 24.dp, bottom = 32.dp))
            ),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    .widthIn(max = 520.dp).fillMaxWidth().heightIn(max = 520.dp),
                color = DarkSurface,
                shape = RoundedCornerShape(24.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                    // All catalog content scrolls together. At 200% in a short
                    // viewport the title and description cannot collapse the list.
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false)
                            .testTag("advanced_modules_list"),
                        contentPadding = PaddingValues(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        item(key = "catalog_heading") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.GridView, contentDescription = null, tint = AccentCyan)
                                Text(
                                    "CATALOG MODULE LABORATOARE",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                        item(key = "catalog_count") {
                            Surface(color = AccentCyan.copy(alpha = 0.2f), shape = RoundedCornerShape(4.dp)) {
                                Text(
                                    "$totalModules MODULE",
                                    modifier = Modifier.testTag("advanced_modules_count").padding(horizontal = 6.dp, vertical = 2.dp),
                                    color = AccentCyan,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (contextStatus != null) {
                            item(key = "catalog_lab_context") { contextStatus() }
                        }
                        // Group 1: Observații & Hardware
                        item {
                            Text(
                                "🔭 OBSERVAȚII & HARDWARE TELESCOP",
                                color = AccentGreen,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                            )
                        }
                        items(obsTabs, key = { it.name }) { tab ->
                            ModuleItemRow(
                                tab = tab,
                                isSelected = tab == currentTab,
                                onClick = { onSelectTab(tab) }
                            )
                        }

                        // Group 2: Spectroscopie & Laborator
                        item {
                            Text(
                                "🔬 SPECTROSCOPIE & ASTROFIZICĂ PLANETARĂ",
                                color = AccentCyan,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                            )
                        }
                        items(specTabs, key = { it.name }) { tab ->
                            ModuleItemRow(
                                tab = tab,
                                isSelected = tab == currentTab,
                                onClick = { onSelectTab(tab) }
                            )
                        }

                        // Group 3: Cosmologie & Relativitate
                        item {
                            Text(
                                "🌌 COSMOLOGIE & FIZICĂ RELATIVISTĂ",
                                color = AccentMagenta,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                            )
                        }
                        items(cosmoTabs, key = { it.name }) { tab ->
                            ModuleItemRow(
                                tab = tab,
                                isSelected = tab == currentTab,
                                onClick = { onSelectTab(tab) }
                            )
                        }
                        item(key = "catalog_guide") {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    "Selectează direct oricare dintre cele $totalModules instrumente științifice fără a mai naviga orizontal prin tab-uri:",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                                Text(
                                    "Biosignatures, De-blender, GPS Radar & Physical Telescope GoTo",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary
                                )
                            }
                        }
                    }
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp)
                            .testTag("advanced_modules_close")
                    ) {
                        Text("ÎNCHIDE", color = AccentCyan)
                    }
                }
            }
        }
    }
}

@Composable
private fun ModuleItemRow(
    tab: AdvancedTab,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = if (isSelected) AccentCyan.copy(alpha = 0.2f) else Color(0xFF1E293B),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(
            1.dp,
            if (isSelected) AccentCyan else Color(0xFF334155)
        ),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("advanced_module_${tab.name}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    tab.title,
                    color = if (isSelected) AccentCyan else Color.White,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 13.sp
                )
                if (tab.isYear2026) {
                    Text(
                        "Modul Avansat 2026/27",
                        color = TextSecondary,
                        fontSize = 10.sp
                    )
                }
            }
            if (isSelected) {
                Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = tr("Selectat"),
                    tint = AccentCyan,
                    modifier = Modifier.size(18.dp)
                )
            } else {
                Icon(
                    Icons.Default.ArrowForwardIos,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

@Composable
private fun MastSyncView(
    syncState: String,
    lastResult: String?,
    curatedTargets: List<String>,
    onSyncTarget: (String, String, String) -> Unit
) {
    var sector by remember { mutableStateOf("") }
    var cadence by remember { mutableStateOf("120") }
    var customTarget by remember { mutableStateOf(curatedTargets.firstOrNull() ?: "TOI-700") }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "SINCRONIZARE ARHIVĂ NASA / MAST TAP",
                        style = MaterialTheme.typography.titleSmall,
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Preseturi locale • NASA TAP → MAST TESS FITS → BLS",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = customTarget,
                        onValueChange = { customTarget = it },
                        label = { Text("Archive target") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("mast_sync_target")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        curatedTargets.forEach { preset ->
                            FilterChip(
                                selected = customTarget == preset,
                                onClick = { customTarget = preset },
                                label = { Text(preset, fontSize = 11.sp) }
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        maxItemsInEachRow = if (LocalDensity.current.fontScale >= 1.3f) 1 else 2) {
                        OutlinedTextField(value = sector,
                            onValueChange = { if (it.isEmpty() || (it.toIntOrNull() ?: 0) > 0) sector = it },
                            label = { Text("SECTOR") }, placeholder = { Text("AUTO") },
                            singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = cadence,
                            onValueChange = { if (it.isEmpty() || (it.toIntOrNull() ?: 0) > 0) cadence = it },
                            label = { Text("TIMEDEL [s]") }, placeholder = { Text("AUTO") },
                            singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Button(
                        onClick = { onSyncTarget(customTarget.trim(), sector, cadence) },
                        enabled = customTarget.isNotBlank() && syncState != "SYNCING",
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (syncState == "SYNCING") "MAST FITS…" else "NASA TAP / MAST FITS + BLS", fontWeight = FontWeight.Bold)
                    }
                    Surface(
                        color = Color(0xFF0F172A),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            val badgeColor = when (syncState) {
                                "FITS_ANALYZED" -> AccentGreen
                                "NOT_FOUND" -> AccentAmber
                                "SYNCING" -> AccentCyan
                                else -> TextSecondary
                            }
                            Text("Status: $syncState", style = MaterialTheme.typography.labelMedium, color = badgeColor, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                lastResult ?: "Selectează o țintă și apasă butonul pentru interogare live.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}
