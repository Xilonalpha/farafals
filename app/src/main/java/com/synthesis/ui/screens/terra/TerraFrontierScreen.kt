package com.synthesis.ui.screens.terra

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.synthesis.domain.model.terra.*
import com.synthesis.ui.components.terra.AntarcticaSubglacialDashboard
import com.synthesis.ui.components.terra.TerraDiscoveryPipelineDashboard
import com.synthesis.ui.components.terra.terraMeasurement
import com.synthesis.ui.components.terra.terraOriginLabel
import com.synthesis.ui.theme.*
import com.synthesis.viewmodel.terra.TerraFrontierViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TerraFrontierScreen(
    onNavigateBack: () -> Unit,
    viewModel: TerraFrontierViewModel = hiltViewModel()
) {
    val uriHandler = LocalUriHandler.current
    val selectedDomain by viewModel.selectedDomain.collectAsState()
    val mysteries by viewModel.filteredMysteries.collectAsState()
    val trenches by viewModel.hadalTrenches.collectAsState()
    val selectedTrench by viewModel.selectedTrench.collectAsState()
    val mantleWaterWt by viewModel.mantleWaterWtPercent.collectAsState()
    val mantleState by viewModel.mantleHydrationState.collectAsState()
    val simYear by viewModel.simulationYear.collectAsState()
    val geomagneticState by viewModel.geomagneticState.collectAsState()
    val deepEarthquakeCount by viewModel.deepSubductionEventsCount.collectAsState()
    val missingDepthEarthquakesCount by viewModel.missingDepthEarthquakesCount.collectAsState()
    val usgsCoverage by viewModel.usgsFeedCoverage.collectAsState()
    val eonetCoverage by viewModel.eonetFeedCoverage.collectAsState()
    val usgsRecentEvents by viewModel.usgsRecentEvents.collectAsState()

    val pipelineStages by viewModel.pipelineStages.collectAsState()
    val telemetryFeeds by viewModel.telemetryFeeds.collectAsState()
    val frontierProgressList by viewModel.frontierProgressList.collectAsState()
    val pipelineOverview by viewModel.pipelineOverview.collectAsState()
    val isSynthesizing by viewModel.isSynthesizing.collectAsState()
    val liveSwpc by viewModel.liveSwpcSummary.collectAsState()
    val liveEonetEvents by viewModel.liveEonetEvents.collectAsState()
    val liveTrenchMarine by viewModel.liveTrenchMarine.collectAsState()

    val subglacialLakes by viewModel.subglacialLakes.collectAsState()
    val selectedLake by viewModel.selectedSubglacialLake.collectAsState()
    val bedrockFeatures by viewModel.bedrockFeatures.collectAsState()
    val selectedFeature by viewModel.selectedBedrockFeature.collectAsState()
    val polarAltimetryState by viewModel.polarAltimetryState.collectAsState()
    val iceMeltFraction by viewModel.iceMeltFraction.collectAsState()
    val isostaticReboundSimulation by viewModel.isostaticReboundSimulation.collectAsState()

    var activeTab by remember { mutableIntStateOf(0) } // 0: Pipeline, 1: Antarctica, 2: Mituri, 3: Hadal, 4: Manta

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("🌍", fontSize = 18.sp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "TERRA INCOGNITA",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = AccentCyan
                            )
                        }
                        Text(
                            "Frontierele Neștiute ale Pământului & Oceanelor Abisale",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("terra_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Back"), tint = TextPrimary)
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.refreshData() }, modifier = Modifier.testTag("terra_header_refresh")) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = tr("Reîmprospătează telemetrie"),
                            tint = AccentCyan
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBackground)
                .padding(padding)
                .padding(horizontal = 16.dp)
                .testTag("terra_content"),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item { Spacer(modifier = Modifier.height(4.dp)) }
            item(key = "official_neo_monitor") { OfficialNearEarthObjectsCard() }
            item(key = "official_neo_ephemerides") { OfficialNeoEphemerisCard() }
            item(key = "official_gravitational_waves") { OfficialGravitationalWaveCard() }

            // 1. HERO CARD: CE NU ȘTIM DESPRE PLANETA TERRA
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Brush.horizontalGradient(listOf(AccentCyan, AccentGreen, AccentAmber))),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))
                ) {
                    Column(
                        modifier = Modifier
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color(0xFF0F2B48), Color(0xFF061426))
                                )
                            )
                            .padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = AccentCyan.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    "PLANETARY FRONTIER LAB",
                                    color = AccentCyan,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    "${terraOriginLabel(usgsCoverage.origin.name)} • USGS: adâncime ≥300 km: ${deepEarthquakeCount?.toString() ?: "N/A"}",
                                    color = if (usgsCoverage.origin == TerraFeedOrigin.LIVE) AccentGreen else AccentAmber,
                                    modifier = Modifier.testTag("terra_usgs_headline"),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                val usgsMetaParts = buildList {
                                    usgsCoverage.total?.let { add("$it seisme în interogare") }
                                    usgsCoverage.acquiredAtUtc?.let { add("descărcat: $it") }
                                    missingDepthEarthquakesCount?.takeIf { it > 0 }?.let { add("$it fără adâncime") }
                                }
                                if (usgsMetaParts.isNotEmpty()) {
                                    Text(usgsMetaParts.joinToString(" • "), color = TextSecondary,
                                        style = MaterialTheme.typography.labelSmall, fontSize = 9.5.sp)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            "Frontierele Terrei: observații, referințe și modele",
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            "GEBCO_2026 raportează 28,7% din fundul oceanic cartografiat la standarde moderne. Restul nu este în mod necesar lipsit de hărți, ci sub acel standard. Referințele publicate și scenariile sunt separate de fluxurile observaționale.",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodySmall,
                            lineHeight = 19.sp
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        // Metric Pills Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                color = Color(0xFF021024),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text("FUNDUL OCEANIC", color = TextSecondary, style = MaterialTheme.typography.labelSmall, fontSize = 9.sp)
                                    Text("LITERATURĂ • 28,7% la standarde moderne", color = AccentAmber, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                }
                            }
                            Surface(
                                color = Color(0xFF021024),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text("APA DIN MANTA", color = TextSecondary, style = MaterialTheme.typography.labelSmall, fontSize = 9.sp)
                                    Text("LITERATURĂ • probă locală de ringwoodit", color = AccentGreen, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                }
                            }
                            Surface(
                                color = Color(0xFF021024),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text("SCUT GEOMAGNETIC", color = TextSecondary, style = MaterialTheme.typography.labelSmall, fontSize = 9.sp)
                                    Text("LITERATURĂ • anomalia Atlanticului de Sud", color = AccentRed, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // 2. PRIMARY TAB SELECTOR
            item(key = "terra_tab_selector") {
                TabRow(
                    selectedTabIndex = activeTab,
                    containerColor = DarkSurface,
                    contentColor = AccentCyan,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp))
                ) {
                    Tab(
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                        modifier = Modifier.testTag("terra_tab_pipeline"),
                        text = { Text("Pipeline", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) }
                    )
                    Tab(
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                        modifier = Modifier.testTag("terra_tab_antarctica"),
                        text = { Text("🧊 Antarctica", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) }
                    )
                    Tab(
                        selected = activeTab == 2,
                        onClick = { activeTab = 2 },
                        modifier = Modifier.testTag("terra_tab_myths"),
                        text = { Text("Mituri", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) }
                    )
                    Tab(
                        selected = activeTab == 3,
                        onClick = { activeTab = 3 },
                        modifier = Modifier.testTag("terra_tab_hadal"),
                        text = { Text("Oceane Hadale", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) }
                    )
                    Tab(
                        selected = activeTab == 4,
                        onClick = { activeTab = 4 },
                        modifier = Modifier.testTag("terra_tab_mantle"),
                        text = { Text("Manta & SAA", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) }
                    )
                }
            }

            // TAB 0: PIPELINE DE SINTEZĂ ȘI DESCOPERIRE TERRA
            if (activeTab == 0) {
                item {
                    TerraDiscoveryPipelineDashboard(
                        overviewLabel = pipelineOverview,
                        isSynthesizing = isSynthesizing,
                        stages = pipelineStages,
                        telemetryFeeds = telemetryFeeds,
                        frontierMetrics = frontierProgressList,
                        liveSwpc = liveSwpc,
                        liveEonetEvents = liveEonetEvents,
                        eonetCoverage = eonetCoverage,
                        usgsCoverage = usgsCoverage,
                        usgsRecentEvents = usgsRecentEvents,
                        onTriggerSynthesis = { viewModel.triggerSynthesisScan() }
                    )
                }
            }

            // TAB 1: ANTARCTICA SUBGLACIARĂ (BEDMACHINE & LACURI SUBGLACIARE)
            if (activeTab == 1) {
                item {
                    AntarcticaSubglacialDashboard(
                        subglacialLakes = subglacialLakes,
                        selectedLake = selectedLake,
                        bedrockFeatures = bedrockFeatures,
                        selectedFeature = selectedFeature,
                        polarAltimetry = polarAltimetryState,
                        iceMeltFraction = iceMeltFraction.toFloat(),
                        isostaticRebound = isostaticReboundSimulation,
                        onSelectLake = { viewModel.selectSubglacialLake(it) },
                        onSelectFeature = { viewModel.selectBedrockFeature(it) },
                        onIceMeltChange = { viewModel.updateIceMeltSlider(it.toDouble()) }
                    )
                }
            }

            // TAB 2: MITURI VS REALITĂȚI ȘTIINȚIFICE
            if (activeTab == 2) {
                // Domain Filter Chips
                item(key = "terra_myth_domains") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()).testTag("terra_domains"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TerraDomain.values().forEach { domain ->
                            FilterChip(
                                selected = selectedDomain == domain,
                                onClick = { viewModel.selectDomain(domain) },
                                modifier = Modifier.testTag("terra_domain_${domain.name}"),
                                label = { Text(domain.displayName) }
                            )
                        }
                    }
                }

                items(mysteries) { mystery ->
                    MysteryCard(mystery = mystery)
                }
            }

            // TAB 3: OCEANELE HADALE & ADÂNCIMILE NECARTOGRAFIATE
            if (activeTab == 3) {
                item {
                    Text(
                        "GROPILE HADALE (> 6.000M ADÂNCIME) & PRESIUNEA EXTREMĂ",
                        style = MaterialTheme.typography.titleSmall,
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold
                    )
                }

                item(key = "terra_trench_selector") {
                    // Horizontal Trench Selector
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .selectableGroup().testTag("terra_trench_controls"),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        trenches.forEachIndexed { index, trench ->
                            val isSelected = selectedTrench?.name == trench.name
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isSelected) AccentCyan.copy(alpha = 0.25f) else DarkSurface,
                                border = BorderStroke(1.dp, if (isSelected) AccentCyan else Color(0xFF1E293B)),
                                modifier = Modifier.selectable(selected = isSelected, onClick = { viewModel.selectTrench(trench) }).testTag("terra_trench_$index")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(if (isSelected) "🌊 " else "⚓ ", fontSize = 14.sp)
                                    Text(
                                        trench.name.take(24),
                                        color = if (isSelected) AccentCyan else Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }
                    }
                }

                selectedTrench?.let { trench ->
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.6f)),
                            colors = CardDefaults.cardColors(containerColor = DarkSurface)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(trench.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
                                        Text(trench.location, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                    }
                                    Surface(color = Color(0xFF0F2B48), shape = RoundedCornerShape(6.dp)) {
                                        Text(
                                            "LITERATURĂ • -${trench.maxDepthMeters} m",
                                            color = AccentCyan,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                trench.depthReference?.let { source ->
                                    val uncertainty = trench.depthUncertaintyMeters?.let { " ± $it m" }.orEmpty()
                                    Text("BATIMETRIE • ${trench.maxDepthMeters} m$uncertainty • $source",
                                        color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                                }
                                Text(if (trench.latitude == null) "Presiune MODEL • ocean de referință, latitudine de 0° (nu evaluare locală)"
                                    else "Presiune MODEL • ocean de referință la latitudinea ${trench.latitude}°",
                                    color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                                Spacer(modifier = Modifier.height(14.dp))

                                // Trench Metrics Grid
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(color = Color(0xFF0B192C), shape = RoundedCornerShape(6.dp), modifier = Modifier.weight(1f)) {
                                        Column(modifier = Modifier.padding(8.dp)) {
                                            Text("PRESIUNE (ESTIMARE)", color = TextSecondary, style = MaterialTheme.typography.labelSmall, fontSize = 9.sp)
                                            Text(terraMeasurement(trench.pressureAtmospheres, unit = "atm"), color = AccentAmber, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                            Text(terraMeasurement(trench.pressureAtmospheres * 1.01325, unit = "bar"), color = TextSecondary, fontSize = 9.sp)
                                        }
                                    }
                                    Surface(color = Color(0xFF0B192C), shape = RoundedCornerShape(6.dp), modifier = Modifier.weight(1f)) {
                                        Column(modifier = Modifier.padding(8.dp)) {
                                            Text("NECARTOGRAFIAT", color = TextSecondary, style = MaterialTheme.typography.labelSmall, fontSize = 9.sp)
                                            Text(terraMeasurement(trench.unmappedFloorPercent, 1, "%"), color = AccentRed, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                            Text("GEBCO_2026: global, nu local", color = TextSecondary, fontSize = 9.sp)
                                        }
                                    }
                                    Surface(color = Color(0xFF0B192C), shape = RoundedCornerShape(6.dp), modifier = Modifier.weight(1f)) {
                                        Column(modifier = Modifier.padding(8.dp)) {
                                            Text("TEMPERATURĂ", color = TextSecondary, style = MaterialTheme.typography.labelSmall, fontSize = 9.sp)
                                            Text(terraMeasurement(trench.temperatureCelsius, 1, "°C"), color = AccentCyan, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                            Text("Măsurare locală indisponibilă", color = TextSecondary, fontSize = 9.sp)
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))

                                Text("Sursă de Energie Chimică (Fără Lumină):", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                                Text(trench.chemicalEnergySource, color = Color.White, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)

                                Spacer(modifier = Modifier.height(10.dp))

                                Text("Organisme raportate în fosă, nu la adâncimea maximă:", color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                                if (trench.primaryEndemicOrganisms.isEmpty()) {
                                    Text("N/A", color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                                }
                                trench.primaryEndemicOrganisms.forEach { organism ->
                                    Row(modifier = Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(AccentGreen))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(organism, color = TextPrimary, style = MaterialTheme.typography.bodySmall)
                                    }
                                }

                                Spacer(modifier = Modifier.height(12.dp))
                                Surface(
                                    color = Color(0xFF0B192C),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(10.dp).testTag("terra_marine_data")) {
                                        val marine = liveTrenchMarine.takeIf { it.trenchName == trench.name }
                                        Text(
                                            "OPEN-METEO • SUPRAFAȚĂ (${terraOriginLabel(marine?.origin?.name)})",
                                            color = AccentCyan,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            "Valuri: ${terraMeasurement(marine?.waveHeightM, 2, "m")} • Perioadă: ${terraMeasurement(marine?.wavePeriodS, 1, "s")} • SST: ${terraMeasurement(marine?.sstCelsius, 1, "°C")}",
                                            color = TextPrimary,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        if (marine?.modelTimestampUtc != null) {
                                            Text(
                                                "Epocă model: ${marine.modelTimestampUtc} • celulă: ${terraMeasurement(marine.modelLatitude, 3, "°")} / ${terraMeasurement(marine.modelLongitude, 3, "°")}",
                                                color = TextSecondary, style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                        Text("Model la suprafață, nu măsurare pe fundul fosei. Curent modelat: ${terraMeasurement(marine?.currentVelocityMs, 2, "m/s")}",
                                            color = TextSecondary, style = MaterialTheme.typography.labelSmall)

                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    AssistChip(
                                        onClick = { runCatching { uriHandler.openUri("https://www.gebco.net/") } },
                                        label = { Text("GEBCO Batimetrie", color = AccentCyan, fontSize = 11.sp) },
                                        leadingIcon = { Icon(Icons.Default.OpenInNew, contentDescription = tr("GEBCO"), tint = AccentCyan, modifier = Modifier.size(14.dp)) }
                                    )
                                    AssistChip(
                                        onClick = { runCatching { uriHandler.openUri("https://open-meteo.com/en/docs/marine-weather-api") } },
                                        label = { Text("Open-Meteo Marine", color = AccentGreen, fontSize = 11.sp) },
                                        leadingIcon = { Icon(Icons.Default.OpenInNew, contentDescription = tr("Open-Meteo"), tint = AccentGreen, modifier = Modifier.size(14.dp)) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // TAB 4: SIMULATOR MANTA TERRESTRĂ & GEODINAM SAA
            if (activeTab == 4) {
                // Simulator 1: Ringwoodite Mantle Water
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.5f)),
                        colors = CardDefaults.cardColors(containerColor = DarkSurface)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("💎", fontSize = 18.sp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    "MODEL • SCENARIU DE HIDRATARE A MANTALEI",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = AccentGreen
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "Introdu o fracție masică ipotetică pentru un model omogen al zonei de tranziție (410–660 km). Proba locală de ringwoodit nu stabilește un inventar global.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Apă, intrare model: ${terraMeasurement(mantleWaterWt, 1, "wt%")}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = AccentGreen)
                                Surface(color = Color(0xFF042F1A), shape = RoundedCornerShape(4.dp)) {
                                    Text(
                                        terraMeasurement(mantleState?.ratioToSurfaceOceans, 2, "× oceanele de suprafață (model)"),
                                        color = AccentGreen,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            Slider(
                                value = mantleWaterWt.takeIf { it.isFinite() }?.toFloat()?.coerceIn(0.1f, 3f) ?: 0.1f,
                                enabled = mantleWaterWt.isFinite(),
                                modifier = Modifier.testTag("terra_mantle_scenario_slider"),
                                onValueChange = { viewModel.updateMantleWaterSlider(it.toDouble()) },
                                valueRange = 0.1f..3.0f,
                                steps = 28,
                                colors = SliderDefaults.colors(
                                    thumbColor = AccentGreen,
                                    activeTrackColor = AccentGreen,
                                    inactiveTrackColor = Color(0xFF1E293B)
                                )
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("0,1 wt% (scenariu)", color = TextSecondary, fontSize = 9.sp)
                                Text("Ipoteză, nu măsurare", color = TextSecondary, fontSize = 9.sp)
                                Text("3,0 wt% (scenariu)", color = TextSecondary, fontSize = 9.sp)
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            val pumpRateText = terraMeasurement(mantleState?.subductionWaterPumpRateMtYear, unit = "Mt/an")
                            Text(
                                "Flux de apă prin subducție: $pumpRateText (nu rezultă din acest scenariu).",
                                color = Color.White,
                                style = MaterialTheme.typography.bodySmall,
                                fontSize = 11.sp
                            )
                        }
                    }
                }

                // Simulator 2: SAA Geomagnetic Field Decay
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.5f)),
                        colors = CardDefaults.cardColors(containerColor = DarkSurface)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("🧭", fontSize = 18.sp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    "SAA • REFERINȚĂ ISTORICĂ ȘI SCENARIU",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = AccentRed
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                geomagneticState?.takeIf { it.isProjectionModel }?.modelBasis
                                    ?: "LITERATURĂ • ESA Swarm: aproximativ 22 µT în 2020. Nu este o măsurare curentă și nu s-a evaluat un model IGRF pentru locul și anul selectate.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("An ales (scenariu): $simYear", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = AccentAmber)
                                Text(
                                    "Intensitate numerică: ${terraMeasurement(geomagneticState?.currentIntensityMicroTesla, 1, "µT")}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = AccentRed
                                )
                            }

                            Slider(
                                value = simYear.toFloat().coerceIn(1976f, 2076f),
                                modifier = Modifier.testTag("terra_saa_year_slider"),
                                onValueChange = { viewModel.updateSimulationYear(it.roundToInt()) },
                                valueRange = 1976f..2076f,
                                steps = 99,
                                colors = SliderDefaults.colors(
                                    thumbColor = AccentRed,
                                    activeTrackColor = AccentRed,
                                    inactiveTrackColor = Color(0xFF1E293B)
                                )
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Surface(color = Color(0xFF2B0A0D), shape = RoundedCornerShape(6.dp), modifier = Modifier.weight(1f)) {
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        Text("DERIVĂ POL NORD (MODEL)", color = TextSecondary, style = MaterialTheme.typography.labelSmall, fontSize = 9.sp)
                                        Text(
                                            terraMeasurement(geomagneticState?.northMagneticDriftKmPerYear, 1, "km/an"),
                                            color = AccentAmber,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Surface(color = Color(0xFF2B0A0D), shape = RoundedCornerShape(6.dp), modifier = Modifier.weight(1f)) {
                                    Column(modifier = Modifier.padding(8.dp)) {
                                        Text("RISC SATELIȚI LEO (MODEL)", color = TextSecondary, style = MaterialTheme.typography.labelSmall, fontSize = 9.sp)
                                        Text("N/A", color = TextSecondary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                "Riscul operațional pentru sateliți nu este calculat; intensitatea câmpului nu este o estimare de doză.",
                                color = TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                                fontSize = 10.sp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                color = Color(0xFF0F172A),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        "NOAA SWPC: Kp ${terraOriginLabel(liveSwpc.kpOrigin.name)}=${terraMeasurement(liveSwpc.kpIndex, 1)} • Vânt ${terraOriginLabel(liveSwpc.plasmaOrigin.name)}=${terraMeasurement(liveSwpc.solarWindKms, unit = "km/s")} • Buletine ${terraOriginLabel(liveSwpc.alertsOrigin.name)}=${liveSwpc.alertsCount?.toString() ?: "N/A"}",
                                        color = AccentCyan,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    val tsParts = buildList {
                                        liveSwpc.kpTimestampUtc?.let { add("Kp: $it") }
                                        liveSwpc.plasmaTimestampUtc?.let { add("${liveSwpc.solarWindSource ?: "Vânt solar"}: $it") }
                                        liveSwpc.alertsLatestIssueUtc?.let { add("Ultimul buletin: $it") }
                                    }
                                    val mismatchNote = if (
                                        liveSwpc.kpTimestampUtc != null &&
                                        liveSwpc.plasmaTimestampUtc != null &&
                                        liveSwpc.kpTimestampUtc != liveSwpc.plasmaTimestampUtc
                                    ) {
                                        " • Epoci diferite între serii"
                                    } else ""
                                    val metaLine = (tsParts.joinToString(" • ") + mismatchNote + (liveSwpc.alertsStatusNote?.let { " • $it" } ?: ""))
                                        .trim(' ', '•')
                                    if (metaLine.isNotEmpty()) {
                                        Text(
                                            metaLine,
                                            color = TextSecondary,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = 9.5.sp
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AssistChip(
                                    onClick = { runCatching { uriHandler.openUri("https://www.ncei.noaa.gov/products/world-magnetic-model") } },
                                    label = { Text("NOAA WMM", color = AccentCyan, fontSize = 11.sp) },
                                    leadingIcon = { Icon(Icons.Default.OpenInNew, contentDescription = tr("NOAA WMM"), tint = AccentCyan, modifier = Modifier.size(14.dp)) }
                                )
                                AssistChip(
                                    onClick = { runCatching { uriHandler.openUri("https://www.swpc.noaa.gov/") } },
                                    label = { Text("NOAA SWPC Live", color = AccentAmber, fontSize = 11.sp) },
                                    leadingIcon = { Icon(Icons.Default.OpenInNew, contentDescription = tr("NOAA SWPC"), tint = AccentAmber, modifier = Modifier.size(14.dp)) }
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
fun MysteryCard(mystery: TerraFrontierMystery) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Color(0xFF1E293B)),
        colors = CardDefaults.cardColors(containerColor = DarkSurface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Header Domain Badge + Readiness Progress
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = Color(mystery.domain.badgeColorHex).copy(alpha = 0.2f),
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        mystery.domain.displayName.uppercase(),
                        color = Color(mystery.domain.badgeColorHex),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                Text(
                    "LITERATURĂ / IPOTEZĂ",
                    color = TextSecondary,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Title
            Text(
                mystery.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )

            Spacer(modifier = Modifier.height(10.dp))

            // MISCONCEPTION (Percepție Eronată)
            Surface(
                color = Color(0xFF2A1517),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("❌", fontSize = 12.sp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            "PERCEPȚIE ERONATĂ COMUNĂ",
                            color = AccentRed,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        mystery.misconception,
                        color = Color(0xFFFFCDD2),
                        style = MaterialTheme.typography.bodySmall,
                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // SCIENTIFIC DISCOVERY (Realitate Științifică)
            Surface(
                color = Color(0xFF07271D),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("🔬", fontSize = 12.sp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            "DESCOPERIRE & REALITATE ȘTIINȚIFICĂ",
                            color = AccentGreen,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        mystery.scientificDiscovery,
                        color = Color(0xFFC8E6C9),
                        style = MaterialTheme.typography.bodySmall,
                        lineHeight = 18.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Formula Pill
            Surface(
                color = Color(0xFF0F172A),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("📐 ", fontSize = 12.sp)
                    Text(
                        mystery.physicalPrinciple,
                        color = AccentCyan,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Implication for Life & Astrobiology
            Row(verticalAlignment = Alignment.Top) {
                Text("🌱 ", fontSize = 12.sp)
                Column {
                    Text("Implicație pentru Viață & Astrobiologie:", color = TextSecondary, style = MaterialTheme.typography.labelSmall, fontSize = 9.sp)
                    Text(mystery.implicationsForLife, color = TextPrimary, style = MaterialTheme.typography.bodySmall, fontSize = 11.sp)
                }
            }
        }
    }
}
