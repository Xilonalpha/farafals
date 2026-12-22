package com.synthesis.ui.screens

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.synthesis.domain.model.*
import com.synthesis.service.worker.CelestialSyncInfo
import com.synthesis.ui.components.ApiKeysSettingsDialog
import android.app.Activity
import com.synthesis.ui.i18n.AppLanguageManager
import com.synthesis.ui.i18n.LanguagePickerDialog
import com.synthesis.ui.i18n.LocalAppLanguage
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import com.synthesis.ui.i18n.trNow
import com.synthesis.ui.theme.*
import com.synthesis.viewmodel.HomeViewModel
import java.text.NumberFormat
import java.util.Locale

/**
 * Departamente științifice clare pentru organizarea intuitivă a meniului principal.
 */
enum class ScientificDepartment(val label: String, val icon: String, val subtitle: String) {
    EXOPLANETS("Exoplanete", "🪐", "Detecție tranzite, BLS & Arhive"),
    TELESCOPES("Observator", "🔭", "Smart Scopes, Monturi GoTo & Radar"),
    LABORATORY("Laborator", "🔬", "Spectroscopie JWST & Astrofizică"),
    COSMOLOGY("Cosmologie", "🌌", "Terra Frontier & Găuri Negre"),
    ALL("Toate", "🔍", "Căutare completă în toate modulele")
}

data class AppModuleItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: String,
    val department: ScientificDepartment,
    val badge: String? = null,
    val onClick: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onInvestigationClick: (String) -> Unit,
    onNewInvestigation: () -> Unit,
    onViewExoplanets: () -> Unit,
    onViewXilonDiscovery: () -> Unit = {},
    onViewDeepHunt: () -> Unit = {},
    onViewAdvancedLab: (String?) -> Unit = {},
    onViewTerraFrontier: () -> Unit = {},
    onViewResearchArchive: () -> Unit = {},
    isPro: Boolean = false,
    remainingTrialDays: Int = 7,
    onOpenProUpgrade: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel()
) {
    val investigations by viewModel.investigations.collectAsState()
    val discoveries by viewModel.discoveries.collectAsState()
    val activeTasks by viewModel.activeTasks.collectAsState()
    val syncInfo by viewModel.syncInfo.collectAsState()
    val apiKeysState by viewModel.apiKeysState.collectAsState()
    val context = LocalContext.current

    var selectedDepartment by rememberSaveable { mutableStateOf(ScientificDepartment.EXOPLANETS) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showApiKeysSettings by remember { mutableStateOf(false) }
    var showLanguagePicker by remember { mutableStateOf(false) }
    val selectedLanguage by AppLanguageManager.selectedLanguage.collectAsState()
    val effectiveLanguage = LocalAppLanguage.current
    val compactHome = LocalDensity.current.fontScale <= 1.15f

    if (showLanguagePicker) {
        LanguagePickerDialog(
            selectedLanguage = selectedLanguage,
            effectiveLanguage = effectiveLanguage,
            onSelectLanguage = { lang ->
                AppLanguageManager.setLanguage(context, lang)
                showLanguagePicker = false
                (context as? Activity)?.recreate()
            },
            onDismiss = { showLanguagePicker = false }
        )
    }

    if (showApiKeysSettings) {
        ApiKeysSettingsDialog(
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
            onDismiss = { showApiKeysSettings = false }
        )
    }

    LaunchedEffect(Unit) {
        viewModel.loadSyncInfo(context)
    }

    // Catalog organizat pe departamente științifice coerente
    val allModules = remember(onViewAdvancedLab, onViewXilonDiscovery, onViewDeepHunt, onViewExoplanets, onViewTerraFrontier, onViewResearchArchive) {
        listOf(
            // 1. DEPARTAMENTUL EXOPLANETE & TRANZIT
            AppModuleItem(
                id = "xilon_ai",
                title = "Xilon AI: Detecție Autonomă",
                subtitle = "Fotometrie MAST, BLS & validare fotometrică tranzit",
                icon = "✨",
                department = ScientificDepartment.EXOPLANETS,
                badge = "AI LIVE",
                onClick = onViewXilonDiscovery
            ),
            AppModuleItem(
                id = "deep_hunt",
                title = "Deep Hunt: Blindspots TESS",
                subtitle = "Scanare arhive periodice, mono-tranzite cu perioadă lungă",
                icon = "⚡",
                department = ScientificDepartment.EXOPLANETS,
                badge = "TESS",
                onClick = onViewDeepHunt
            ),
            AppModuleItem(
                id = "fits_summary",
                title = "FITS Header & Curbe de Lumină",
                subtitle = "Metadate observator, fotometrie, slider SNR & export PDF",
                icon = "📊",
                department = ScientificDepartment.EXOPLANETS,
                badge = "FITS + PDF",
                onClick = { onViewAdvancedLab("FITS_SUMMARY") }
            ),
            AppModuleItem(
                id = "nasa_archive",
                title = "Catalog Exoplanete NASA (TAP)",
                subtitle = "Baze de date oficiale NASA Exoplanet Archive, Kepler & TESS",
                icon = "🪐",
                department = ScientificDepartment.EXOPLANETS,
                badge = "NASA TAP",
                onClick = onViewExoplanets
            ),
            AppModuleItem(
                id = "live_photometry",
                title = "Fotometrie Live & Protocoale NASA / CAS",
                subtitle = "Extracție flux diferențial și export oficial NASA TFOP, ESA VOTable & AAVSO",
                icon = "📉",
                department = ScientificDepartment.EXOPLANETS,
                badge = "NASA / ESA",
                onClick = { onViewAdvancedLab("LIVE_PHOTOMETRY") }
            ),
            AppModuleItem(
                id = "gaia_rescue",
                title = "Salvare Fals-Pozitive (Gaia De-Blender)",
                subtitle = "Separare fotometrică stele de fundal blenduite și validare",
                icon = "🎯",
                department = ScientificDepartment.EXOPLANETS,
                onClick = { onViewAdvancedLab("FALSE_POSITIVE_RESCUE") }
            ),
            AppModuleItem(
                id = "harmonic_stitcher",
                title = "Multi-Sector Harmonic Stitcher",
                subtitle = "Cusătură armonică între sectoare fotometrice TESS multiple",
                icon = "🔄",
                department = ScientificDepartment.EXOPLANETS,
                onClick = { onViewAdvancedLab("HARMONIC_STITCHER") }
            ),

            // 2. DEPARTAMENTUL OBSERVATOR & TELESCOAPE
            AppModuleItem(
                id = "smart_scope",
                title = "Smart Scope Sync (Seestar & DWARF)",
                subtitle = "Protocol auto-discovery rețea, ASCOM Alpaca & telemetrie",
                icon = "📡",
                department = ScientificDepartment.TELESCOPES,
                badge = "HARDWARE",
                onClick = { onViewAdvancedLab("SMART_SCOPE") }
            ),
            AppModuleItem(
                id = "telescope_goto",
                title = "Control Montură Telescop GoTo",
                subtitle = "Comenzi fizice motoare, slew rate și aliniere coordonate RA/DEC",
                icon = "🔭",
                department = ScientificDepartment.TELESCOPES,
                onClick = { onViewAdvancedLab("TELESCOPE_CONTROL") }
            ),
            AppModuleItem(
                id = "sky_radar",
                title = "Radar Cer & Numărătoare Tranzite",
                subtitle = "Efemeride GPS locale: orare de intrare/ieșire și altitudine",
                icon = "🛰️",
                department = ScientificDepartment.TELESCOPES,
                badge = "GPS LIVE",
                onClick = { onViewAdvancedLab("SKY_RADAR") }
            ),
            AppModuleItem(
                id = "ar_sky_camera",
                title = "AR Sky Camera (Live Cer)",
                subtitle = "Hartă cerească suprapusă în timp real peste camera dispozitivului",
                icon = "📷",
                department = ScientificDepartment.TELESCOPES,
                onClick = { onViewAdvancedLab("AR_SKY_CAMERA") }
            ),
            AppModuleItem(
                id = "telescope_vision",
                title = "Viziune Artificială & Focalizare",
                subtitle = "Focalizare automată FWHM și centrare centroid stea de ghidaj",
                icon = "👁️",
                department = ScientificDepartment.TELESCOPES,
                onClick = { onViewAdvancedLab("TELESCOPE_VISION") }
            ),

            // 3. DEPARTAMENTUL LABORATOR & SPECTROSCOPIE
            AppModuleItem(
                id = "jwst_spectroscopy",
                title = "Spectroscopie Transmisie JWST",
                subtitle = "Profile de absorbție NIRSpec & NIRISS: H₂O, CO₂, CH₄ și CO",
                icon = "🌈",
                department = ScientificDepartment.LABORATORY,
                badge = "JWST",
                onClick = { onViewAdvancedLab("JWST_SPECTROSCOPY") }
            ),
            AppModuleItem(
                id = "plato_astero",
                title = "Asteroseismologie Kepler / TESS",
                subtitle = "Oscilații p-mode stelare reale (Δν, νmax), determinare masă & rază",
                icon = "⭐",
                department = ScientificDepartment.LABORATORY,
                badge = "KEPLER/TESS",
                onClick = { onViewAdvancedLab("PLATO_ASTEROSEISMOLOGY") }
            ),
            AppModuleItem(
                id = "roman_microlensing",
                title = "Microlentile OGLE / MOA (NASA)",
                subtitle = "Catalog live NASA Microlensing + ecuații Paczyński (inel Einstein)",
                icon = "🔍",
                department = ScientificDepartment.LABORATORY,
                badge = "OGLE / MOA",
                onClick = { onViewAdvancedLab("ROMAN_MICROLENSING") }
            ),
            AppModuleItem(
                id = "climate_simulator",
                title = "Simulator Climatic 1D",
                subtitle = "Model 1D Budyko-Sellers de bilanț energetic: insolație & albedo",
                icon = "☀️",
                department = ScientificDepartment.LABORATORY,
                onClick = { onViewAdvancedLab("CLIMATE_SIMULATOR") }
            ),
            AppModuleItem(
                id = "exomoon_tidal",
                title = "Exoluni & Oceane Mareice",
                subtitle = "Disipare termică mareică și habitabilitate în oceane subglaciare",
                icon = "🌕",
                department = ScientificDepartment.LABORATORY,
                badge = "EXOLUNI",
                onClick = { onViewAdvancedLab("EXOMOON_OCEANS") }
            ),
            AppModuleItem(
                id = "biosignatures",
                title = "Căutare Viață Extraterestră & Referințe Telescoape",
                subtitle = "Marte (Cheyava Falls / SAM), JWST (K2-18 b CH₄/CO₂), SETI & Scara NASA CoLD",
                icon = "🧬",
                department = ScientificDepartment.LABORATORY,
                badge = "ARHIVE TELESCOAPE",
                onClick = { onViewAdvancedLab("EXTRATERRESTRIAL_LIFE") }
            ),

            // 4. DEPARTAMENTUL COSMOLOGIE & ȘTIINȚE TERESTRE
            AppModuleItem(
                id = "terra_frontier",
                title = "TERRA INCOGNITA: Deep Earth",
                subtitle = "Anomalia Magnetică SAA, structura mantalei & fose oceanice",
                icon = "🌍",
                department = ScientificDepartment.COSMOLOGY,
                badge = "GEODINAMICĂ",
                onClick = onViewTerraFrontier
            ),
            AppModuleItem(
                id = "black_holes",
                title = "Găuri Negre & Relativitate Kerr",
                subtitle = "Metrica Kerr, orizontul evenimentelor, orbita ISCO & raza umbrei",
                icon = "🕳️",
                department = ScientificDepartment.COSMOLOGY,
                badge = "RELATIVITATE",
                onClick = { onViewAdvancedLab("BLACK_HOLES") }
            ),
            AppModuleItem(
                id = "big_bang",
                title = "Modelul Cosmologic Big Bang (FLRW)",
                subtitle = "Metrica Friedmann, radiație cosmică de fond (CMB) & reionizare",
                icon = "💥",
                department = ScientificDepartment.COSMOLOGY,
                badge = "COSMOLOGIE",
                onClick = { onViewAdvancedLab("BIG_BANG_COSMOLOGY") }
            ),
            AppModuleItem(
                id = "space_weather",
                title = "Vreme Spațială & Magnetosferă",
                subtitle = "Indici geomagnetici Kp, vânt solar și comprimare magnetopauză",
                icon = "🛡️",
                department = ScientificDepartment.COSMOLOGY,
                badge = "NOAA SWPC",
                onClick = { onViewAdvancedLab("SPACE_WEATHER") }
            ),
            AppModuleItem(
                id = "research_archive",
                title = "Arhivă Cercetări & Rapoarte (Room DB)",
                subtitle = "Bază de date locală persistentă pentru rapoarte de analiză",
                icon = "💾",
                department = ScientificDepartment.COSMOLOGY,
                badge = "ROOM DB",
                onClick = onViewResearchArchive
            )
        )
    }

    val localizedModules = remember(effectiveLanguage, allModules) {
        allModules.map { module ->
            val label = HomeCatalogLabels.label(module.id, effectiveLanguage)
            module.copy(
                title = label?.title ?: module.title,
                subtitle = label?.subtitle ?: module.subtitle,
                badge = HomeCatalogLabels.badge(module.badge, effectiveLanguage)
            )
        }
    }
    val aliasesById = remember(allModules) { allModules.associateBy { it.id } }
    val visibleModules = remember(selectedDepartment, searchQuery, localizedModules, aliasesById) {
        if (selectedDepartment == ScientificDepartment.ALL || searchQuery.isNotBlank()) {
            if (searchQuery.isBlank()) {
                localizedModules
            } else {
                val q = searchQuery.trim().lowercase()
                localizedModules.filter {
                    it.title.lowercase().contains(q) ||
                            it.subtitle.lowercase().contains(q) ||
                            (it.badge?.lowercase()?.contains(q) ?: false) ||
                            (aliasesById[it.id]?.let { source ->
                                source.title.lowercase().contains(q) || source.subtitle.lowercase().contains(q)
                            } ?: false)
                }
            }
        } else {
            localizedModules.filter { it.department == selectedDepartment }
        }
    }

    // Scaffold places a floating action over content rather than reserving its height.
    // Keep catalog touch targets outside that overlay, including at a larger font scale.
    var fabHeightPx by remember { mutableIntStateOf(0) }
    val fabClearance = with(LocalDensity.current) { fabHeightPx.toDp() }.coerceAtLeast(56.dp) + 16.dp
    val screenWidth = LocalConfiguration.current.screenWidthDp
    val currentFontScale = LocalDensity.current.fontScale
    val compactToolbar = screenWidth <= 360 || (screenWidth < 480 && currentFontScale > 1.15f)
    val shortToolbarTitle = currentFontScale > 1.4f && screenWidth < 400
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (compactToolbar) {
                        Text(
                            if (shortToolbarTitle) "SYN" else "SYNTHESIS",
                            modifier = Modifier.testTag("home_toolbar_title").then(
                                if (shortToolbarTitle) Modifier.semantics { contentDescription = "SYNTHESIS" }
                                else Modifier
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = CircleShape,
                                color = AccentCyan.copy(alpha = 0.2f),
                                modifier = Modifier.size(34.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .background(AccentCyan, CircleShape)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "SYNTHESIS",
                                        modifier = Modifier.testTag("home_toolbar_title"),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        letterSpacing = 1.2.sp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Surface(
                                        color = (if (syncInfo.isOnline) AccentGreen else AccentAmber).copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(4.dp)
                                    ) {
                                        Text(
                                            androidx.compose.ui.res.stringResource(if (syncInfo.isOnline) com.synthesis.R.string.home_online_version else com.synthesis.R.string.home_standby_version, com.synthesis.AppBuildIdentity.current.versionName),
                                            color = if (syncInfo.isOnline) AccentGreen else AccentAmber,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 9.sp,
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    androidx.compose.ui.res.stringResource(com.synthesis.R.string.home_observatory_version, com.synthesis.AppBuildIdentity.current.versionName),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showLanguagePicker = true },
                        modifier = Modifier.testTag("top_language_button")
                    ) {
                        Icon(
                            Icons.Default.Language,
                            contentDescription = tr("Language / Limbă / Lingua / Sprache"),
                            tint = AccentCyan
                        )
                    }
                    IconButton(
                        onClick = {
                            viewModel.triggerLiveSync(context)
                            viewModel.loadSyncInfo(context)
                            Toast.makeText(
                                context,
                                trNow("Sincronizare arhive astrofizice inițiată!"),
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        modifier = Modifier.testTag("top_refresh_button")
                    ) {
                        Icon(
                            Icons.Default.Sync,
                            contentDescription = tr("Sync"),
                            tint = AccentCyan
                        )
                    }
                    IconButton(
                        onClick = { showApiKeysSettings = true },
                        modifier = Modifier.testTag("top_api_keys_settings_button")
                    ) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = tr("API Keys"),
                            tint = if (apiKeysState.configuredCount > 0) AccentGreen else AccentAmber
                        )
                    }
                    IconButton(
                        onClick = onNewInvestigation,
                        modifier = Modifier.testTag("top_new_investigation")
                    ) {
                        Icon(Icons.Default.AddCircleOutline, contentDescription = tr("New Project"), tint = AccentGreen)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground)
            )
        },
        bottomBar = {
            val compactLabels = LocalConfiguration.current.screenWidthDp < 400 &&
                LocalDensity.current.fontScale > 1.3f
            val archiveShort = if (LocalAppLanguage.current.code == "ro") "Arh." else "Arc."
            NavigationBar(
                containerColor = DarkSurface,
                contentColor = AccentCyan,
                modifier = Modifier.navigationBarsPadding().testTag("home_bottom_navigation")
            ) {
                NavigationBarItem(
                    selected = true,
                    onClick = { /* Dej pe Home */ },
                    icon = { Icon(Icons.Default.Home, contentDescription = tr("Hub Principal")) },
                    label = { Text("Hub", style = MaterialTheme.typography.labelSmall) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = AccentCyan,
                        indicatorColor = AccentCyan.copy(alpha = 0.2f)
                    )
                )
                NavigationBarItem(
                    selected = false,
                    onClick = onViewExoplanets,
                    modifier = Modifier.testTag("home_nav_exoplanets"),
                    icon = { Icon(Icons.Default.Public, contentDescription = tr("Exoplanete"), tint = TextSecondary) },
                    label = {
                        Text(
                            if (compactLabels) "Exo" else "Exoplanete",
                            modifier = Modifier.testTag("home_nav_label_exoplanets"),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = { onViewAdvancedLab("SMART_SCOPE") },
                    icon = { Icon(Icons.Default.Explore, contentDescription = tr("Observator"), tint = TextSecondary) },
                    label = {
                        Text(
                            if (compactLabels) "Obs." else "Observator",
                            modifier = Modifier.testTag("home_nav_label_observatory"),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = { onViewAdvancedLab(null) },
                    icon = { Icon(Icons.Default.Biotech, contentDescription = tr("Laborator"), tint = TextSecondary) },
                    label = {
                        Text(
                            if (compactLabels) "Lab" else "Laborator",
                            modifier = Modifier.testTag("home_nav_label_laboratory"),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                )
                NavigationBarItem(
                    selected = false,
                    onClick = onViewResearchArchive,
                    modifier = Modifier.testTag("home_nav_research"),
                    icon = { Icon(Icons.Default.Inventory2, contentDescription = tr("Arhivă"), tint = TextSecondary) },
                    label = {
                        Text(
                            if (compactLabels) archiveShort else "Arhivă",
                            modifier = Modifier.testTag("home_nav_label_research"),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                )
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNewInvestigation,
                containerColor = AccentCyan,
                contentColor = Color.Black,
                shape = RoundedCornerShape(16.dp),
                icon = { Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(20.dp)) },
                text = { Text("PROIECT NOU", fontWeight = FontWeight.Bold, fontSize = 12.sp) },
                modifier = Modifier.testTag("fab_new_investigation")
                    .onSizeChanged { fabHeightPx = it.height }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(DarkBackground)
                .padding(bottom = fabClearance)
                .clipToBounds()
                .padding(horizontal = 16.dp)
                .testTag("home_content"),
            contentPadding = PaddingValues(top = if (compactHome) 8.dp else 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(if (compactHome) 10.dp else 14.dp)
        ) {

            if (compactToolbar) {
                item(key = "home_identity_and_status") {
                    Column(
                        Modifier.fillMaxWidth().testTag("home_identity_and_status"),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (shortToolbarTitle) {
                            Text(
                                "SYNTHESIS",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                        }
                        Text(
                            androidx.compose.ui.res.stringResource(com.synthesis.R.string.home_observatory_version, com.synthesis.AppBuildIdentity.current.versionName),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Text(
                            androidx.compose.ui.res.stringResource(if (syncInfo.isOnline) com.synthesis.R.string.home_online_version else com.synthesis.R.string.home_standby_version, com.synthesis.AppBuildIdentity.current.versionName),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (syncInfo.isOnline) AccentGreen else AccentAmber,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            item(key = "home_build_identity") {
                val build = com.synthesis.AppBuildIdentity.current
                val state = when (build.sourceState) {
                    "CLEAN" -> com.synthesis.R.string.build_source_clean
                    "DIRTY" -> com.synthesis.R.string.build_source_dirty
                    "CI_HEAD_MISMATCH" -> com.synthesis.R.string.build_source_ci_mismatch
                    else -> com.synthesis.R.string.build_source_unknown
                }
                androidx.compose.foundation.text.selection.SelectionContainer {
                    androidx.compose.material3.Text(
                        text = androidx.compose.ui.res.stringResource(com.synthesis.R.string.build_identity_label,
                            build.versionName, build.versionCode,
                            androidx.compose.ui.res.stringResource(state), build.head ?: "UNKNOWN", build.applicationId),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.fillMaxWidth().testTag("home_build_identity"),
                        softWrap = true
                    )
                }
            }

            // =========================================================================
            // 1. PANOU TELEMETRIE & STATUS EXECUTIV (Simplificat, Elegant, Fără Haos)
            // =========================================================================
            item {
                ExecutiveMissionControlCard(
                    syncInfo = syncInfo,
                    onSyncNow = {
                        viewModel.triggerLiveSync(context)
                        viewModel.loadSyncInfo(context)
                        Toast.makeText(context, trNow("Sincronizare arhive astrofizice inițiată!"), Toast.LENGTH_SHORT).show()
                    }
                )
            }

            item {
                ProMembershipBanner(
                    isPro = isPro,
                    remainingTrialDays = remainingTrialDays,
                    onClick = onOpenProUpgrade
                )
            }

            // =========================================================================
            // 2. ACCES RAPID LA CELE 2 INSTRUMENTE FLAGSHIP (Direct, Fără Ocolișuri)
            // =========================================================================
            item {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "INSTRUMENTE PRINCIPALE",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Card 1: XILON AI
                        HeroQuickActionCard(
                            title = "Xilon AI",
                            subtitle = "Scaner Tranzite BLS",
                            icon = "✨",
                            badge = "AUTONOM",
                            accentColor = AccentCyan,
                            modifier = Modifier.weight(1f),
                            onClick = onViewXilonDiscovery
                        )

                        // Card 2: DEEP HUNT TESS
                        HeroQuickActionCard(
                            title = "Deep Hunt",
                            subtitle = "Blindspots TESS",
                            icon = "⚡",
                            badge = "ARHIVĂ",
                            accentColor = AccentAmber,
                            modifier = Modifier.weight(1f),
                            onClick = onViewDeepHunt
                        )
                    }
                }
            }

            // =========================================================================
            // 3. SELECTOR DEPARTAMENTE ȘTIINȚIFICE (Meniul Organizat Impecabil)
            // =========================================================================
            item(key = "home_department_selector") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "DEPARTAMENTE ȘTIINȚIFICE",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Text(
                            "${allModules.size} Module Active",
                            style = MaterialTheme.typography.labelSmall,
                            color = AccentCyan,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Pills departamente
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().selectableGroup().testTag("home_departments")
                    ) {
                        items(ScientificDepartment.values()) { dept ->
                            val isSelected = selectedDepartment == dept
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) AccentCyan else DarkSurface,
                                border = BorderStroke(1.dp, if (isSelected) AccentCyan else DarkBorder),
                                modifier = Modifier.selectable(
                                    selected = isSelected,
                                    onClick = {
                                        selectedDepartment = dept
                                        if (dept != ScientificDepartment.ALL) searchQuery = ""
                                    }
                                ).testTag("home_department_${dept.name}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(dept.icon, fontSize = 14.sp)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        dept.label,
                                        color = if (isSelected) Color.Black else Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }

                    // Căutare doar dacă e selectat 'Toate' sau dacă a căutat ceva
                    if (selectedDepartment == ScientificDepartment.ALL || searchQuery.isNotBlank()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Caută modul (ex: FITS, JWST, Seestar, Gaia, GoTo...)", fontSize = 13.sp) },
                            leadingIcon = {
                                Icon(Icons.Default.Search, contentDescription = tr("Caută"), tint = AccentCyan, modifier = Modifier.size(18.dp))
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = tr("Șterge"), tint = TextSecondary, modifier = Modifier.size(16.dp))
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = DarkSurface,
                                unfocusedContainerColor = DarkSurface,
                                focusedBorderColor = AccentCyan,
                                unfocusedBorderColor = DarkBorder,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary
                            ),
                            modifier = Modifier.fillMaxWidth().testTag("home_module_search")
                        )
                    }
                }
            }

            // =========================================================================
            // 4. LISTA DE MODULE COERENTĂ ȘI AERISITĂ
            // =========================================================================
            if (visibleModules.isEmpty()) {
                item(key = "home_modules_empty") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = DarkSurface),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, DarkBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("Niciun modul găsit pentru căutare", color = TextSecondary, fontSize = 13.sp)
                            Spacer(modifier = Modifier.height(6.dp))
                            TextButton(onClick = { searchQuery = ""; selectedDepartment = ScientificDepartment.EXOPLANETS }, modifier = Modifier.testTag("home_module_search_reset")) {
                                Text("Reveniți la Exoplanete", color = AccentCyan, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                items(visibleModules, key = { "catalog_item_${it.id}" }) { module ->
                    DepartmentModuleCard(module = module)
                }
            }

            // =========================================================================
            // 5. SECȚIUNE CERCETĂRI & SARCINI ACTIVE (Sintetică, Elegantă)
            // =========================================================================
            item(key = "home_research_overview") {
                ResearchOverviewSection(
                    activeTasks = activeTasks,
                    discoveriesCount = discoveries.size,
                    onTaskClick = { onInvestigationClick(it.id) },
                    onNewTask = onNewInvestigation,
                    onViewArchive = onViewResearchArchive
                )
            }

        }
    }
}

/**
 * Card executiv compact pentru telemetrie și starea observatorului.
 */
@Composable
private fun ExecutiveMissionControlCard(
    syncInfo: CelestialSyncInfo,
    onSyncNow: () -> Unit
) {
    val configuration = LocalConfiguration.current
    val scale = LocalDensity.current.fontScale
    val stackedMetrics = configuration.screenWidthDp <= 480 && scale > 1.15f
    val iconSync = configuration.screenWidthDp <= 360 || stackedMetrics
    val sourcesText = when {
        syncInfo.isSnapshotStale -> "Snapshot expirat"
        syncInfo.totalSourcesCount > 0 && syncInfo.lastHealthCheckMillis > 0L ->
            "${syncInfo.onlineSourcesCount}/${syncInfo.totalSourcesCount} Online"
        syncInfo.totalSourcesCount > 0 -> "${syncInfo.totalSourcesCount} Surse API"
        else -> "Pregătit"
    }
    // Zero is a valid sidereal hour.
    val gmst = if (syncInfo.gmstHours.isFinite() && syncInfo.gmstHours >= 0.0) {
        String.format(Locale.US, "%.1fh", syncInfo.gmstHours)
    } else {
        "N/A"
    }
    val sourceColor = if (syncInfo.isOnline && !syncInfo.isSnapshotStale) AccentGreen else AccentAmber
    Card(
        modifier = Modifier.fillMaxWidth().testTag("executive_mission_control_card"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!stackedMetrics) Text("🛰️", fontSize = 16.sp)
                    Column {
                        Text(
                            "STATUS OBSERVATOR & DATE LIVE",
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        )
                        Text(
                            "WorkManager 1h • JPL, NASA TAP & Gaia DR3",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.sp,
                            lineHeight = 14.sp
                        )
                    }
                }
                if (iconSync) {
                    IconButton(onClick = onSyncNow, modifier = Modifier.size(48.dp).testTag("sync_now_button")) {
                        Icon(Icons.Default.Sync, contentDescription = tr("Sync"), tint = AccentCyan)
                    }
                } else {
                    FilledTonalButton(
                        onClick = onSyncNow,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = AccentCyan.copy(alpha = 0.15f),
                            contentColor = AccentCyan
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.heightIn(min = 48.dp).testTag("sync_now_button")
                    ) {
                        Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(13.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("SYNC", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            if (stackedMetrics) {
                Surface(
                    color = Color(0xFF0F172A),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        MissionMetric("SURSE DATE", sourcesText, sourceColor, "mission_metric_sources", inline = true)
                        MissionMetric("GMST (UTC≈UT1)", gmst, AccentCyan, "mission_metric_gmst", inline = true)
                        MissionMetric("ULTIMA VERIF.", syncInfo.formattedLastSync, TextPrimary, "mission_metric_last", inline = true)
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MissionMetric("SURSE DATE", sourcesText, sourceColor, "mission_metric_sources", Modifier.weight(1f))
                    MissionMetric("GMST (UTC≈UT1)", gmst, AccentCyan, "mission_metric_gmst", Modifier.weight(1f))
                    MissionMetric("ULTIMA VERIF.", syncInfo.formattedLastSync, TextPrimary, "mission_metric_last", Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun MissionMetric(
    label: String,
    value: String,
    valueColor: Color,
    tag: String,
    modifier: Modifier = Modifier,
    inline: Boolean = false
) {
    val title: @Composable (Modifier) -> Unit = {
        Text(label, modifier = it, color = TextSecondary, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold)
    }
    val reading: @Composable (Modifier) -> Unit = {
        Text(value, modifier = it, color = valueColor, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold)
    }
    if (inline) {
        Row(
            modifier = modifier.fillMaxWidth().testTag(tag),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            title(Modifier.weight(1f))
            reading(Modifier.weight(1f))
        }
    } else {
        Surface(color = Color(0xFF0F172A), shape = RoundedCornerShape(8.dp), modifier = modifier.testTag(tag)) {
            Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
                title(Modifier)
                reading(Modifier)
            }
        }
    }
}

/**
 * Card cu acțiune directă pentru instrumentele principale (Hero).
 */
@Composable
private fun HeroQuickActionCard(
    title: String,
    subtitle: String,
    icon: String,
    badge: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier
                .background(
                    Brush.verticalGradient(
                        listOf(accentColor.copy(alpha = 0.08f), Color.Transparent)
                    )
                )
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(icon, fontSize = 20.sp)
                Surface(
                    color = accentColor.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        badge,
                        color = accentColor,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        fontSize = 8.5.sp,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                title,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                subtitle,
                color = TextSecondary,
                style = MaterialTheme.typography.bodySmall,
                fontSize = 11.sp
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Deschide",
                    color = accentColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
                Icon(
                    Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

/**
 * Card elegant și aerisit pentru fiecare modul din departament.
 */
@Composable
private fun DepartmentModuleCard(module: AppModuleItem) {
    val compact = LocalDensity.current.fontScale <= 1.15f
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = module.onClick)
            .testTag("catalog_item_${module.id}"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = if (compact) 8.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF1E293B),
                modifier = Modifier.size(if (compact) 36.dp else 42.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(module.icon, fontSize = 20.sp)
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    module.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
                if (module.badge != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        color = AccentCyan.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            module.badge,
                            color = AccentCyan,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.5.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    module.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            Icon(
                Icons.Default.ChevronRight,
                contentDescription = tr("Deschide"),
                tint = TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * Secțiune compactă și clară pentru proiecte de cercetare și sarcini active.
 */
@Composable
private fun ResearchOverviewSection(
    activeTasks: List<Investigation>,
    discoveriesCount: Int,
    onTaskClick: (Investigation) -> Unit,
    onNewTask: () -> Unit,
    onViewArchive: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val stacked = maxWidth < 280.dp && LocalDensity.current.fontScale > 1.15f
                val heading: @Composable (Modifier) -> Unit = { headingModifier ->
                    Row(
                        modifier = headingModifier,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(8.dp).background(AccentGreen, CircleShape))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "PROIECTE & INVESTIGAȚII (${activeTasks.size})",
                            modifier = Modifier.testTag("home_research_heading"),
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        )
                    }
                }
                val archive: @Composable () -> Unit = {
                    TextButton(
                        onClick = onViewArchive,
                        modifier = Modifier.heightIn(min = 48.dp)
                            .testTag("home_research_archive"),
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text(
                            "Arhivă ($discoveriesCount) →",
                            color = AccentCyan,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                if (stacked) {
                    Column {
                        heading(Modifier.fillMaxWidth())
                        archive()
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        heading(Modifier.weight(1f))
                        archive()
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (activeTasks.isEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0F172A), RoundedCornerShape(8.dp))
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Nicio investigație activă în curs",
                            color = TextPrimary,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Inițiază o cercetare nouă pentru sinteză de date cross-domain",
                            color = TextSecondary,
                            fontSize = 10.sp
                        )
                    }

                    OutlinedButton(
                        onClick = onNewTask,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, AccentCyan),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentCyan),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Crează", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    activeTasks.take(3).forEach { task ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFF0F172A),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onTaskClick(task) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        task.title,
                                        color = Color.White,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        "Status: ${task.status.name} • ${task.sourcesConsulted} surse",
                                        color = TextSecondary,
                                        fontSize = 10.sp
                                    )
                                }
                                Icon(
                                    Icons.Default.ChevronRight,
                                    contentDescription = null,
                                    tint = AccentCyan,
                                    modifier = Modifier.size(16.dp)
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
private fun ProMembershipBanner(
    isPro: Boolean,
    remainingTrialDays: Int,
    onClick: () -> Unit
) {
    val accent = when {
        isPro -> AccentGreen
        remainingTrialDays > 0 -> AccentCyan
        else -> AccentAmber
    }
    val title = when {
        isPro -> "Synthesis Pro Activ"
        remainingTrialDays > 0 -> "Probă Pro: $remainingTrialDays ${if (remainingTrialDays == 1) "zi rămasă" else "zile rămase"}"
        else -> "Synthesis Free • Activează Pro"
    }
    val subtitle = when {
        isPro -> "Toate modulele de observator, GoTo și export NASA/AAVSO sunt deblocate."
        remainingTrialDays > 0 -> "Toate uneltele de observator sunt deschise. Vezi planurile Synthesis Pro în Google Play."
        else -> "Cataloagele NASA & Xilon rămân gratuite. Activează Synthesis Pro pentru GoTo & Fotometrie."
    }
    val ctaLabel = when {
        isPro -> "DETALII"
        else -> "PRO"
    }

    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_pro_status_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = accent.copy(alpha = 0.16f),
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isPro) Icons.Default.Verified else Icons.Default.Star,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Surface(
                color = accent.copy(alpha = 0.2f),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = ctaLabel,
                    color = accent,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

