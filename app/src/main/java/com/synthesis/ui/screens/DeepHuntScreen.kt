package com.synthesis.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.text.font.FontWeight
import androidx.hilt.navigation.compose.hiltViewModel
import com.synthesis.domain.model.exoplanet.*
import com.synthesis.ui.components.exoplanet.AtmosphericTsmEnhancedView
import com.synthesis.ui.components.exoplanet.AtmosphericTsmSimulatorDialog
import com.synthesis.ui.components.exoplanet.TtvOrbitD3VisualizerView
import com.synthesis.ui.theme.*
import com.synthesis.viewmodel.exoplanet.DeepHuntTab
import com.synthesis.viewmodel.exoplanet.DeepHuntViewModel
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeepHuntScreen(
    onNavigateBack: () -> Unit,
    viewModel: DeepHuntViewModel = hiltViewModel()
) {
    val selectedTab by viewModel.selectedTab.collectAsState()
    val monoTransits by viewModel.monoTransits.collectAsState()
    val ttvSystems by viewModel.ttvSystems.collectAsState()
    val atmosphericScores by viewModel.atmosphericScores.collectAsState()
    val neglectedJewels by viewModel.neglectedJewels.collectAsState()
    val scoutStatus by viewModel.scoutStatus.collectAsState()
    val surveyCriteria by viewModel.surveyCriteria.collectAsState()
    val tsmDataSource by viewModel.tsmDataSource.collectAsState()
    val tsmTierFilter by viewModel.tsmTierFilter.collectAsState()
    val tsmSearchQuery by viewModel.tsmSearchQuery.collectAsState()
    val isLoadingLiveTsm by viewModel.isLoadingLiveTsm.collectAsState()
    val liveTsmError by viewModel.liveTsmError.collectAsState()
    val context = LocalContext.current
    val notifications = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) Toast.makeText(context, trNow("Scout active without notifications"), Toast.LENGTH_LONG).show()
    }

    var showSolverDialog by remember { mutableStateOf(false) }
    var showCriteriaDialog by remember { mutableStateOf(false) }
    var showTsmSimulatorDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.loadScoutStatus(context)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "DEEP HUNT: NASA PIPELINE BLINDSPOTS",
                            style = MaterialTheme.typography.titleMedium,
                            color = AccentCyan
                        )
                        Text(
                            "Unvetted Exoplanets & Long-Period Mono-Transits",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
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
                    IconButton(onClick = {
                        viewModel.loadData()
                        Toast.makeText(context, trNow("Date TESS & Blindspots reîmprospătate din arhivă!"), Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = tr("Reîmprospătează date TESS"),
                            tint = Color.White
                        )
                    }
                    IconButton(onClick = { showSolverDialog = true }) {
                        Icon(
                            Icons.Default.Calculate,
                            contentDescription = tr("Single-Transit Solver"),
                            tint = AccentCyan
                        )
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
        ) {
            ScrollableTabRow(
                selectedTabIndex = selectedTab.ordinal,
                containerColor = DarkSurface,
                contentColor = AccentCyan,
                edgePadding = 16.dp
            ) {
                DeepHuntTab.values().forEach { tab ->
                    Tab(
                        selected = selectedTab == tab,
                        onClick = { viewModel.selectTab(tab) },
                        text = {
                            Text(
                                tab.title,
                                color = if (selectedTab == tab) AccentCyan else TextSecondary,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    )
                }
            }

            when (selectedTab) {
                DeepHuntTab.MONO_TRANSITS -> MonoTransitsView(
                    candidates = monoTransits,
                    onOpenSolver = { showSolverDialog = true },
                    onSaveCandidate = { candidate ->
                        viewModel.saveCandidateToResearchArchive(candidate) { saved ->
                            Toast.makeText(context, trNow(if (saved) "Sinteza '${candidate.candidateName}' a fost salvată în Baza de Date Room!" else "Salvarea în arhivă a eșuat."), Toast.LENGTH_SHORT).show()
                        }
                    }
                )
                DeepHuntTab.TESS_SURVEY_SCOUT -> TessSurveyScoutView(
                    status = scoutStatus,
                    criteria = surveyCriteria,
                    onTriggerImmediate = {
                        viewModel.triggerImmediateSurvey(context)
                        Toast.makeText(context, trNow("Sondaj TESS inițiat în fundal prin WorkManager!"), Toast.LENGTH_SHORT).show()
                    },
                    onOpenCriteria = { showCriteriaDialog = true },
                    onTogglePeriodic = { enabled ->
                        viewModel.togglePeriodicScout(context, enabled)
                        if (enabled && android.os.Build.VERSION.SDK_INT >= 33 &&
                            androidx.core.content.ContextCompat.checkSelfPermission(context,
                                android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }
                        Toast.makeText(context, trNow(if (enabled) "Sondaj periodic TESS activat (la fiecare 6 ore)" else "Sondaj periodic oprit"), Toast.LENGTH_SHORT).show()
                    }
                )
                DeepHuntTab.TTV_INVERSION -> TtvInversionView(ttvSystems)
                DeepHuntTab.ATMOSPHERIC_TSM -> AtmosphericTsmEnhancedView(
                    scores = atmosphericScores,
                    selectedSource = tsmDataSource,
                    onSelectSource = { viewModel.setTsmDataSource(it) },
                    tierFilter = tsmTierFilter,
                    onSelectTierFilter = { viewModel.setTsmTierFilter(it) },
                    searchQuery = tsmSearchQuery,
                    onSearchQueryChange = { viewModel.setTsmSearchQuery(it) },
                    isLoadingLive = isLoadingLiveTsm,
                    liveError = liveTsmError,
                    onRefreshLive = { viewModel.refreshTsmData() },
                    onOpenSimulator = { showTsmSimulatorDialog = true },
                    onSaveTarget = { score ->
                        viewModel.saveAtmosphericScoreToArchive(score) { saved ->
                            Toast.makeText(context, trNow(if (saved) "Ținta ${score.candidateName} salvată în arhiva de cercetare!" else "Salvarea în arhivă a eșuat."), Toast.LENGTH_SHORT).show()
                        }
                    }
                )
                DeepHuntTab.NEGLECTED_JEWELS -> NeglectedJewelsView(neglectedJewels)
            }
        }
    }

    if (showCriteriaDialog) {
        TessSurveyCriteriaDialog(
            initialCriteria = surveyCriteria,
            onDismiss = { showCriteriaDialog = false },
            onSave = { updatedCriteria ->
                viewModel.updateSurveyCriteria(context, updatedCriteria)
                showCriteriaDialog = false
                Toast.makeText(context, trNow("Criterii de filtrare TESS salvate!"), Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showSolverDialog) {
        SingleTransitSolverDialog(
            onDismiss = { showSolverDialog = false },
            onSolve = { tic, name, sec, epoch, dur, dep, teff, rad, mass, dist, vmag ->
                viewModel.solveCustomSingleTransit(
                    ticId = tic,
                    candidateName = name,
                    sector = sec,
                    epochBtjd = epoch,
                    durationHours = dur,
                    depthPpm = dep,
                    teffK = teff,
                    radSun = rad,
                    massSun = mass,
                    distPc = dist,
                    vMag = vmag
                )
                showSolverDialog = false
            }
        )
    }

    if (showTsmSimulatorDialog) {
        AtmosphericTsmSimulatorDialog(
            onDismiss = { showTsmSimulatorDialog = false },
            onCalculate = { name, tic, rE, mE, teq, rSun, jMag, kMag ->
                viewModel.simulateCustomAtmosphericTarget(
                    candidateName = name,
                    ticId = tic,
                    planetRadiusEarth = rE,
                    measuredMassEarth = mE,
                    equilibriumTempK = teq,
                    stellarRadiusSun = rSun,
                    jMagnitude = jMag,
                    kMagnitude = kMag
                )
                viewModel.customTsmScore.value
            }
        )
    }
}

@Composable
private fun MonoTransitsView(
    candidates: List<MonoTransitCandidate>,
    onOpenSolver: () -> Unit,
    onSaveCandidate: (MonoTransitCandidate) -> Unit = {}
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, AccentAmber.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = AccentAmber)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "THE 27.4-DAY SECTOR BLINDSPOT",
                            style = MaterialTheme.typography.titleSmall,
                            color = AccentAmber
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "NASA's SPOC automated pipeline requires >= 2 or 3 transits in a 27.4-day sector. " +
                                "Temperate exoplanets in the Habitable Zone of solar-type stars orbit in 100–365+ days, " +
                                "meaning they transit strictly ONCE per sector and are discarded as noise. " +
                                "Below are single-transit candidates and confirmed long-period discoveries inverted into circular orbital estimates using Seager & Mallén-Ornelas dynamics.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onOpenSolver,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.Calculate, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("INVERT CUSTOM SINGLE TRANSIT", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        items(candidates) { candidate ->
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (candidate.isHabitableZone) AccentGreen.copy(alpha = 0.7f) else DarkBorder
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                candidate.candidateName,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White
                            )
                            val sectorLabel = if (candidate.sector.isNotBlank()) "Sector ${candidate.sector}" else "Custom"
                            val magLabel = if (candidate.apparentMagV > 0.0) "V = ${candidate.apparentMagV} mag" else "V = N/A"
                            Text(
                                "TIC ${candidate.ticId.ifBlank { "N/A" }} • $sectorLabel • $magLabel",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        if (candidate.isHabitableZone) {
                            Surface(
                                color = AccentGreen.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(4.dp)
                            ) {
                                Text(
                                    "★ HABITABLE ZONE",
                                    color = AccentGreen,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricItem("Transit Duration", "${String.format(Locale.US, "%.1f", candidate.transitDurationHours)} h", modifier = Modifier.weight(1f))
                        MetricItem("Transit Depth", "${candidate.transitDepthPpm.roundToInt()} ppm", modifier = Modifier.weight(1f))
                        MetricItem("Derived Radius", "${String.format(Locale.US, "%.2f", candidate.planetRadiusEarth)} R⊕", modifier = Modifier.weight(1f))
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricItem("Estimated Period", "~${candidate.circularEstimatedPeriodDays.roundToInt()} d", highlightColor = AccentCyan, modifier = Modifier.weight(1f))
                        MetricItem("Semi-Major Axis", "${String.format(Locale.US, "%.3f", candidate.semiMajorAxisAu)} AU", modifier = Modifier.weight(1f))
                        MetricItem("Equilibrium Temp", "${candidate.equilibriumTempK.roundToInt()} K", modifier = Modifier.weight(1f))
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = DarkBorder)
                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        candidate.detectionNotes,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        OutlinedButton(
                            onClick = { onSaveCandidate(candidate) },
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, AccentCyan.copy(alpha = 0.6f)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("SALVEAZĂ ÎN ROOM DB", fontSize = 11.sp, color = AccentCyan)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TtvInversionView(systems: List<TtvCompanionAnalysis>) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, AccentCyan.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AllInclusive, contentDescription = null, tint = AccentCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "GRAVITATIONAL INVERSION OF UNSEEN WORLDS",
                            style = MaterialTheme.typography.titleSmall,
                            color = AccentCyan
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "Planets whose orbits do not align with Earth's line of sight will NEVER transit their host star. " +
                                "However, their gravity pulls on transiting inner planets, shifting their arrival times by minutes to hours (TTV). " +
                                "By analyzing O-C (Observed minus Calculated) residuals, we mathematically reconstruct the mass, orbit, and habitability of hidden companion exoplanets.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }

        items(systems) { sys ->
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, AccentCyan.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(sys.primaryCandidateName, style = MaterialTheme.typography.titleMedium, color = Color.White)
                            Text("Primary Planet: P = ${String.format(Locale.US, "%.2f", sys.primaryPeriodDays)} d, R = ${String.format(Locale.US, "%.2f", sys.primaryRadiusEarth)} R⊕", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                        Surface(
                            color = AccentCyan.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                sys.resonanceRatio,
                                color = AccentCyan,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricItem("TTV Amplitude", "±${String.format(Locale.US, "%.1f", sys.ttvAmplitudeMinutes)} min", highlightColor = AccentAmber, modifier = Modifier.weight(1f))
                        MetricItem("Super-Period", "${sys.superPeriodDays.roundToInt()} d", modifier = Modifier.weight(1f))
                        MetricItem("Respingere nul (aprox.)", "${String.format(Locale.US, "%.1f", sys.confidenceSigma)}σ", highlightColor = AccentAmber, modifier = Modifier.weight(1f))
                    }
                    Text(
                        "Notă: σ măsoară respingerea efemeridei liniare (test nul aproximativ); nu confirmă gravitațional companionul.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        fontSize = 10.sp
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricItem("Companion Mass", "~${String.format(Locale.US, "%.1f", sys.estimatedCompanionMassEarth)} M⊕", highlightColor = AccentCyan, modifier = Modifier.weight(1f))
                        MetricItem("Period", "${String.format(Locale.US, "%.2f", sys.estimatedCompanionPeriodDays)} d", modifier = Modifier.weight(1f))
                        MetricItem("Teq", "${sys.companionEquilibriumTempK.roundToInt()} K", modifier = Modifier.weight(1f))
                    }

                    if (sys.companionHabitableZone) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = AccentGreen.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(4.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "★ UNSEEN COMPANION CANDIDATE IN CIRCUMSTELLAR HABITABLE ZONE (TTV MODEL)",
                                color = AccentGreen,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(sys.theoreticalExplanation, style = MaterialTheme.typography.bodySmall, color = TextSecondary)

                    Spacer(modifier = Modifier.height(12.dp))
                    var showOrbitVisualization by remember { mutableStateOf(false) }
                    OutlinedButton(
                        onClick = { showOrbitVisualization = !showOrbitVisualization },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentCyan),
                        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.6f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Public,
                            contentDescription = tr("Visualizer D3 Orbits"),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (showOrbitVisualization) "Ascunde Orbita D3" else "Vizualizează Orbitele Rezonante (D3.js / Canvas)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (showOrbitVisualization) {
                        Spacer(modifier = Modifier.height(10.dp))
                        TtvOrbitD3VisualizerView(system = sys)
                    }
                }
            }
        }
    }
}


@Composable
private fun NeglectedJewelsView(jewels: List<NeglectedJewelTarget>) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, AccentAmber.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.History, contentDescription = null, tint = AccentAmber)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "TFOP FOLLOW-UP & LONG-PERIOD BACKLOG",
                            style = MaterialTheme.typography.titleSmall,
                            color = AccentAmber
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        "NASA's TESS Follow-up Observing Program (TFOP) tracks thousands of unconfirmed planet candidates (PC) " +
                                "as well as confirmed long-period or faint M-dwarf systems still awaiting dynamical RV masses or JWST atmospheric characterization.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }

        items(jewels) { j ->
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(j.candidateName, style = MaterialTheme.typography.titleMedium, color = Color.White)
                            Text("TIC ${j.ticId} • V = ${j.stellarMag} mag • ESI = ${j.esi}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                        Surface(
                            color = AccentAmber.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                "${j.yearsInBacklog} YRS SINCE TOI",
                                color = AccentAmber,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val snrText = if (j.snr > 0.0) "${String.format(java.util.Locale.US, "%.1f", j.snr)}σ" else "N/A (MAST)"
                        MetricItem("SNR", snrText, highlightColor = if (j.snr > 0.0) AccentGreen else TextSecondary, modifier = Modifier.weight(1f))
                        MetricItem("Period", "${String.format(java.util.Locale.US, "%.2f", j.periodDays)} d", modifier = Modifier.weight(1f))
                        MetricItem("Radius", "${String.format(java.util.Locale.US, "%.2f", j.planetRadiusEarth)} R⊕", modifier = Modifier.weight(1f))
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text("Follow-up bottleneck: ${j.whyNasaIgnoredIt}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Validation Path: ${j.validationPath}", style = MaterialTheme.typography.bodySmall, color = AccentCyan)
                }
            }
        }
    }
}

@Composable
private fun MetricItem(
    label: String,
    value: String,
    highlightColor: Color = Color.White,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xFF0A0F1D),
        shape = RoundedCornerShape(8.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF1E293B)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = highlightColor,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary,
                fontSize = 9.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SingleTransitSolverDialog(
    onDismiss: () -> Unit,
    onSolve: (tic: String, name: String, sec: String, epoch: Double, dur: Double, dep: Double, teff: Double, rad: Double, mass: Double, dist: Double?, vmag: Double) -> Unit
) {
    var tic by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var duration by remember { mutableStateOf("") }
    var depth by remember { mutableStateOf("") }
    var teff by remember { mutableStateOf("") }
    var rad by remember { mutableStateOf("") }
    var mass by remember { mutableStateOf("") }

    val parsedDur = duration.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val parsedDep = depth.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val parsedTeff = teff.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val parsedRad = rad.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val parsedMass = mass.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val canSolve = parsedDur != null && parsedDep != null && parsedTeff != null && parsedRad != null && parsedMass != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Single-Transit Inversion Solver", color = AccentCyan) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Inverts single transit duration and depth into semi-major axis, period, and habitability.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Target Name") },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = tic,
                        onValueChange = { tic = it },
                        label = { Text("TIC ID") },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = duration,
                        onValueChange = { duration = it },
                        label = { Text("Duration (h)") },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = depth,
                        onValueChange = { depth = it },
                        label = { Text("Depth (ppm)") },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = teff,
                        onValueChange = { teff = it },
                        label = { Text("Teff (K)") },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = rad,
                        onValueChange = { rad = it },
                        label = { Text("R* (R☉)") },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = mass,
                        onValueChange = { mass = it },
                        label = { Text("M* (M☉)") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = canSolve,
                onClick = {
                    val dur = parsedDur ?: return@Button
                    val dep = parsedDep ?: return@Button
                    val t = parsedTeff ?: return@Button
                    val r = parsedRad ?: return@Button
                    val m = parsedMass ?: return@Button
                    onSolve(tic.trim(), name.trim().ifBlank { "Mono-Transit Target" }, "", 0.0, dur, dep, t, r, m, null, 0.0)
                },
                colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black)
            ) {
                Text("RUN INVERSION")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("CANCEL", color = TextSecondary) }
        }
    )
}

@Composable
fun TessSurveyScoutView(
    status: TessSurveyScoutStatus?,
    criteria: TessSurveyCriteria,
    onTriggerImmediate: () -> Unit,
    onOpenCriteria: () -> Unit,
    onTogglePeriodic: (Boolean) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, AccentCyan.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "TESS AUTONOMOUS ARCHIVE SCOUT",
                                style = MaterialTheme.typography.titleMedium,
                                color = AccentCyan
                            )
                            Text(
                                "Sondaj continuu în fundal • Android WorkManager",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }

                        val isPeriodicActive = status?.isPeriodicEnabled == true
                        val badgeColor = if (isPeriodicActive) AccentGreen else AccentAmber
                        Column(horizontalAlignment = Alignment.End) {
                            Surface(
                                color = badgeColor.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(6.dp),
                                border = androidx.compose.foundation.BorderStroke(1.dp, badgeColor)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        if (isPeriodicActive) Icons.Default.CheckCircle else Icons.Default.PauseCircle,
                                        contentDescription = null,
                                        tint = badgeColor,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        if (isPeriodicActive) "SCOUT ACTIV (6h)" else "SCOUT OPRIT",
                                        color = badgeColor,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 10.sp
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Switch(
                                checked = isPeriodicActive,
                                onCheckedChange = onTogglePeriodic
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        "Modulul rulează periodic în fundal (chiar dacă aplicația este închisă), interoghează arhivele TESS și STScI/MAST pentru stele ce îndeplinesc criteriile fizice alese, rulează detectoarele fotometrice și emite alerte prin notificări de sistem dacă identifică un potențial tranzit exoplanetar.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary,
                        lineHeight = 18.sp
                    )

                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onTriggerImmediate,
                            colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("SCANARE ACUM", fontSize = 11.sp)
                        }

                        OutlinedButton(
                            onClick = onOpenCriteria,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentCyan),
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, AccentCyan),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("CRITERII FILTRARE", fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // Telemetry Grid
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("TELEMETRIE SONDAJ WORKMANAGER", style = MaterialTheme.typography.labelMedium, color = AccentCyan)
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = Color(0xFF111827),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("ULTIMUL CICLU", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontSize = 9.sp)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(status?.formattedLastRun ?: "Neexecutat", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                            }
                        }

                        Surface(
                            color = Color(0xFF111827),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            val runStatusText = status?.lastRunStatus ?: "STANDBY (Oprit)"
                            val runStatusColor = when {
                                runStatusText.startsWith("SUCCESS") -> AccentGreen
                                runStatusText.startsWith("FAILED") || runStatusText.startsWith("NETWORK_ERROR") -> Color(0xFFEF4444)
                                runStatusText.contains("BLOCAT", ignoreCase = true) || runStatusText.contains("Dezactivat") || runStatusText.contains("Oprit") -> AccentAmber
                                else -> AccentCyan
                            }
                            Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("STATUS EXECUȚIE", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontSize = 9.sp)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(runStatusText, color = runStatusColor, style = MaterialTheme.typography.bodyMedium)
                                val immStatus = status?.immediateRunStatus
                                if (!immStatus.isNullOrBlank() && immStatus != "IDLE") {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    val immColor = when {
                                        immStatus.startsWith("SUCCESS") -> AccentGreen
                                        immStatus.startsWith("FAILED") || immStatus.startsWith("NETWORK_ERROR") -> Color(0xFFEF4444)
                                        immStatus.contains("BLOCAT", ignoreCase = true) || immStatus.contains("ANULAT", ignoreCase = true) -> AccentAmber
                                        else -> AccentCyan
                                    }
                                    Text(
                                        "Imediat: $immStatus",
                                        color = immColor,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = Color(0xFF111827),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("STELE EVALUATE", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontSize = 9.sp)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("${status?.totalStarsEvaluated ?: 0}", color = AccentAmber, style = MaterialTheme.typography.bodyLarge)
                            }
                        }

                        Surface(
                            color = Color(0xFF111827),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("TRANZITE DETECTATE", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontSize = 9.sp)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("${status?.discoveriesCount ?: 0}", color = AccentCyan, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }

                    if (status?.lastDiscoveredTic != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Surface(
                            color = Color(0xFF0F172A),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Ultimul semnal notificat: TIC ${status.lastDiscoveredTic}", style = MaterialTheme.typography.bodySmall, color = Color.White)
                            }
                        }
                    }
                }
            }
        }

        // Active Criteria Summary Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("CRITERII ACTIVE DE FILTRARE ASTROFIZICĂ", style = MaterialTheme.typography.labelMedium, color = AccentCyan)
                        IconButton(onClick = onOpenCriteria) {
                            Icon(Icons.Default.Edit, contentDescription = tr("Modifică"), tint = AccentCyan, modifier = Modifier.size(18.dp))
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text("• Prag Strălucire: Tmag ≤ ${criteria.maxTmag} (Stele luminoase pentru fotometrie curată)", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("• Semnificație Statistică: SNR ≥ ${criteria.minSnr}σ (Standardul de aur NASA)", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("• Adâncime Minimă Tranzit: ≥ ${criteria.minDepthPpm.toInt()} ppm (Exoplanete superioare zgomotului)", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("• Tip Stelar: ${if (criteria.dwarfStarsOnly) "Doar Stele Pitice M/K/G (R* ≤ 1.35 R☉)" else "Orice rază stelară"}", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("• Ținte Prioritare: ${if (criteria.unvettedNonToiPreferred) "Candidat Virgin din Arhiva TESS / Blindspots" else "Catalog Mixt"}", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("• Cadență Scanare: ${criteria.scanBatchSize} stele per ciclu de fundal", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
            }
        }
    }
}

@Composable
fun TessSurveyCriteriaDialog(
    initialCriteria: TessSurveyCriteria,
    onDismiss: () -> Unit,
    onSave: (TessSurveyCriteria) -> Unit
) {
    var maxMag by remember { mutableStateOf(initialCriteria.maxTmag.toString()) }
    var minSnr by remember { mutableStateOf(initialCriteria.minSnr.toString()) }
    var minDepth by remember { mutableStateOf(initialCriteria.minDepthPpm.toString()) }
    var dwarfOnly by remember { mutableStateOf(initialCriteria.dwarfStarsOnly) }
    var unvettedOnly by remember { mutableStateOf(initialCriteria.unvettedNonToiPreferred) }

    val parsedMaxMag = maxMag.toDoubleOrNull()?.takeIf { it > 0.0 && it.isFinite() }
    val parsedMinSnr = minSnr.toDoubleOrNull()?.takeIf { it > 0.0 && it.isFinite() }
    val parsedMinDepth = minDepth.toDoubleOrNull()?.takeIf { it > 0.0 && it < 1_000_000.0 && it.isFinite() }
    val isValidInput = parsedMaxMag != null && parsedMinSnr != null && parsedMinDepth != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configurare Criterii Sondaj TESS", color = AccentCyan) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Configurează parametrii astrofizici după care robotul WorkManager va scana noile arhive TESS în fundal:",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                OutlinedTextField(
                    value = maxMag,
                    onValueChange = { maxMag = it },
                    label = { Text("Magnitudine Maximă (Tmag)") },
                    isError = parsedMaxMag == null,
                    supportingText = { Text("Implicit 12.0 (mai mic = stea mai strălucitoare)") }
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = minSnr,
                        onValueChange = { minSnr = it },
                        label = { Text("Min SNR (σ)") },
                        isError = parsedMinSnr == null,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = minDepth,
                        onValueChange = { minDepth = it },
                        label = { Text("Min Adâncime (ppm)") },
                        isError = parsedMinDepth == null,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (!isValidInput) {
                    Text(
                        "Introdu valori numerice valide și pozitive pentru toate criteriile.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFEF4444)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = dwarfOnly, onCheckedChange = { dwarfOnly = it })
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Doar stele pitice (R* ≤ 1.35 R☉)", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = unvettedOnly, onCheckedChange = { unvettedOnly = it })
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Prioritizează stele virgine / Non-TOI", style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = isValidInput,
                onClick = {
                    val criteria = TessSurveyCriteria(
                        maxTmag = parsedMaxMag ?: initialCriteria.maxTmag,
                        minSnr = parsedMinSnr ?: initialCriteria.minSnr,
                        minDepthPpm = parsedMinDepth ?: initialCriteria.minDepthPpm,
                        dwarfStarsOnly = dwarfOnly,
                        unvettedNonToiPreferred = unvettedOnly,
                        scanBatchSize = initialCriteria.scanBatchSize
                    )
                    onSave(criteria)
                },
                colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black)
            ) {
                Text("SALVEAZĂ CRITERII")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("ANULEAZĂ", color = TextSecondary) }
        }
    )
}
