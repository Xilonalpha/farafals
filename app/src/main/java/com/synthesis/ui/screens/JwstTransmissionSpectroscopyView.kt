package com.synthesis.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.components.ScientificExportButton
import com.synthesis.ui.components.ScientificActionGroup
import com.synthesis.ui.i18n.tr
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synthesis.R
import com.synthesis.domain.model.exoplanet.*
import com.synthesis.ui.theme.*
import com.synthesis.viewmodel.exoplanet.AdvancedDiscoveryViewModel

@Composable
fun JwstTransmissionSpectroscopyView(
    spectra: List<JwstTransmissionSpectrumResult>,
    viewModel: AdvancedDiscoveryViewModel? = null,
    inputProvenance: String? = null
) {
    var activeSubTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Spectral Anomaly Comparator, 1 = JWST Models

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
    ) {
        // Top Segmented Mode Selector
        Box(
            Modifier.fillMaxWidth()
                .background(Color(0xFF0F131C), RoundedCornerShape(12.dp))
                .selectableGroup().padding(2.dp)
        ) {
            ScientificActionGroup("jwst_segmented_modes", minimumInlineWidth = 328.dp) { action ->
                Surface(
                    modifier = action.testTag("jwst_select_comparator")
                        .selectable(selected = activeSubTab == 0, role = Role.Tab, onClick = { activeSubTab = 0 }),
                    shape = RoundedCornerShape(10.dp),
                    color = if (activeSubTab == 0) AccentCyan.copy(alpha = 0.25f) else Color.Transparent,
                    border = if (activeSubTab == 0) BorderStroke(1.dp, AccentCyan) else null
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 4.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Default.CompareArrows,
                            contentDescription = null,
                            tint = if (activeSubTab == 0) AccentCyan else TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            "Comparator Registru & Anomalii",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (activeSubTab == 0) FontWeight.Bold else FontWeight.Normal,
                            color = if (activeSubTab == 0) Color.White else TextSecondary
                        )
                    }
                }

                Surface(
                    modifier = action.testTag("jwst_select_models")
                        .selectable(selected = activeSubTab == 1, role = Role.Tab, onClick = { activeSubTab = 1 }),
                    shape = RoundedCornerShape(10.dp),
                    color = if (activeSubTab == 1) AccentAmber.copy(alpha = 0.25f) else Color.Transparent,
                    border = if (activeSubTab == 1) BorderStroke(1.dp, AccentAmber) else null
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 4.dp, horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Default.BlurOn,
                            contentDescription = null,
                            tint = if (activeSubTab == 1) AccentAmber else TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            "Modele Transmisie JWST",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (activeSubTab == 1) FontWeight.Bold else FontWeight.Normal,
                            color = if (activeSubTab == 1) Color.White else TextSecondary
                        )
                    }
                }
            }
        }

        if (activeSubTab == 0 && viewModel != null) {
            PlanetarySpectralAnomalyComparatorSection(viewModel = viewModel, inputProvenance = inputProvenance)
        } else {
            JwstTransmissionModelsSection(spectra = spectra, inputProvenance = inputProvenance)
        }
    }
}

@Composable
fun PlanetarySpectralAnomalyComparatorSection(viewModel: AdvancedDiscoveryViewModel, inputProvenance: String? = null) {
    val curatedSpectra by viewModel.curatedRetrievedSpectra.collectAsState()
    val selectedSpectrum by viewModel.selectedRetrievedSpectrum.collectAsState()
    val benchmarks by viewModel.publicRegistryBenchmarks.collectAsState()
    val selectedBenchmarkId by viewModel.selectedBenchmarkId.collectAsState()
    val comparisonResult by viewModel.spectralComparisonResult.collectAsState()
    val isComparing by viewModel.isComparingSpectra.collectAsState()
    val nasaDisposition by viewModel.nasaArchiveDisposition.collectAsState()
    val isQueryingArchive by viewModel.isQueryingNasaArchive.collectAsState()

    val context = androidx.compose.ui.platform.LocalContext.current
    var decoder by remember { mutableStateOf<List<com.synthesis.data.repository.exoplanet.AtmosphereDecoderBin>?>(null) }
    var invalid by remember { mutableStateOf(false) }
    var selectedOrder by remember { mutableIntStateOf(1) }
    var picked by remember { mutableIntStateOf(0) }
    LaunchedEffect(context) {
        try {
            decoder = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val catalog = com.synthesis.data.repository.exoplanet.AtmosphereDecoderCatalog
                context.assets.open(catalog.asset).use { catalog.readPinned(it.readBytes()) }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            invalid = true
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("jwst_comparator_content"),
        contentPadding = PaddingValues(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        inputProvenance?.let { note -> item { Text(note, color = TextSecondary, style = MaterialTheme.typography.bodySmall) } }
        // 1. Mission / Service Header Card
        item {
            val uriHandler = LocalUriHandler.current
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = BorderStroke(1.dp, AccentCyan)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Analytics, contentDescription = null, tint = AccentCyan)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "Comparație spectrală exploratorie",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "În comparator, șabloanele locale sunt exemple numerice nevalidate, nu tabele observaționale JWST. Tabelul publicat este separat. Linkurile deschid sursele externe; interogarea catalogului verifică metadatele țintei, nu descarcă spectrul. Reziduurile de comparație sunt exploratorii, nu semnificații calibrate sau detecții moleculare.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val links = listOf(
                            "NASA Exoplanet Archive" to "https://exoplanetarchive.ipac.caltech.edu/",
                            "STScI MAST JWST" to "https://mast.stsci.edu/portal/Mashup/Clients/Mast/Portal.html",
                            "WASP-39b Nature (2023)" to "https://doi.org/10.1038/s41586-022-05591-3"
                        )
                        links.forEach { (label, url) ->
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

        item {
            val context = androidx.compose.ui.platform.LocalContext.current
            var bins by remember { mutableStateOf<List<com.synthesis.data.repository.exoplanet.PublishedTransmissionBin>?>(null) }
            var unavailable by remember { mutableStateOf(false) }
            var expanded by remember { mutableStateOf(false) }
            var page by remember { mutableIntStateOf(0) }
            LaunchedEffect(context) {
                try {
                    bins = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val archive = com.synthesis.data.repository.exoplanet.PublishedWasp39Transmission
                        context.assets.open(archive.asset).use { archive.readPinned(it.readBytes()) }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    unavailable = true
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = DarkSurface)) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("WASP-39 b • spectru de transmisie publicat", color = AccentCyan)
                    Text("JWST NIRSpec/G395H, Alderson et al. (2023), doi:10.1038/s41586-022-05591-3. Copie locală verificată din NASA Exoplanet Archive; nu descărcare live și nu detecție moleculară în aplicație.", color = TextSecondary)
                    if (unavailable) Text("Tabelul observațional local nu a putut fi verificat.", color = AccentAmber)
                    val rows = bins
                    if (rows != null) {
                        Text(tr("%1\$s benzi măsurate • adâncime (Rp/R*)² în ppm").format(java.util.Locale.US,rows.size), color = Color.White)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { expanded = !expanded; page = 0 }) {
                                Text(if (expanded) "Ascunde punctele" else "Arată punctele")
                            }
                            TextButton(onClick = {
                                val csv = com.synthesis.data.repository.exoplanet.PublishedWasp39Transmission.toCsv(rows)
                                val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                    as android.content.ClipboardManager
                                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("WASP-39 b G395H CSV", csv))
                            }) { Text("Copiază CSV") }
                        }
                    }
                }
            }
            val points = bins.orEmpty()
            if (expanded && points.isNotEmpty()) {
                val pageSize = 25
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { page-- }, enabled = page > 0) { Text("‹") }
                    Text("${page * pageSize + 1}–${minOf((page + 1) * pageSize, points.size)} / ${points.size}", color = TextSecondary)
                    TextButton(onClick = { page++ }, enabled = (page + 1) * pageSize < points.size) { Text("›") }
                }
                points.drop(page * pageSize).take(pageSize).forEach { bin ->
                    Text(String.format(java.util.Locale.US, "%.5f µm (bandă %.5f µm): %.2f +%.2f/−%.2f ppm", bin.wavelengthMicrons, bin.bandwidthMicrons, bin.depthPpm, bin.errorUpperPpm, bin.errorLowerPpm), fontSize = 11.sp, color = TextSecondary)
                }
            }
        }

        item(key = "atmosphere-decoder-provenance") {
            Card(
                modifier = Modifier.testTag("atmosphere_decoder"),
                colors = CardDefaults.cardColors(containerColor = DarkSurface)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Atmosphere Decoder • WASP-39 b • JWST NIRISS/SOSS", color = AccentCyan)
                    Text("Feinstein et al. (2023), doi:10.1038/s41586-022-05674-1. Set separat de observația G395H. Modelele publicate sunt comparate descriptiv în binuri comune.", color = TextSecondary)
                    Text("± indică numai incertitudinea măsurată pe bin. Nu este publicată aici o incertitudine pe punct a modelului sau covarianța măsurătorilor: fără semnificație, detecție moleculară ori abundență estimată de aplicație.", color = TextSecondary)
                    if (invalid) {
                        Text("Comparație indisponibilă: nu s-a putut verifica fișierul publicat.", color = AccentAmber)
                    } else if (decoder == null) {
                        Text("Se verifică datele și modelele publicate…", color = TextSecondary)
                    } else {
                        Text("327 binuri măsurate utilizabile • calitate 0", color = Color.White)
                        val exportRows = decoder.orEmpty()
                        ScientificExportButton(
                            tr("Exportă spectrul și modelele"), "wasp39b-niriss-decoder.csv", "text/csv",
                            modifier = Modifier.testTag("atmosphere_decoder_export")
                        ) {
                            buildString {
                                appendLine("wavelength_um,bin_half_width_um,order,observed_depth_ppm,observed_sigma_ppm,reference_model_ppm,without_h2o_ppm,without_co2_ppm,observation_minus_reference_ppm,observation_doi,model_repository_tree,model_sigma_ppm,observational_covariance")
                                exportRows.forEach { bin ->
                                    appendLine("${bin.wavelengthMicrons},${bin.halfWidthMicrons},${bin.order},${bin.observationPpm},${bin.observationErrorPpm},${bin.referencePpm},${bin.withoutWaterPpm},${bin.withoutCarbonDioxidePpm},${bin.residualPpm},10.1038/s41586-022-05674-1,0608071e1e70ec7ff12707774ea03ace4b52ea85,,unavailable")
                                }
                            }.toByteArray(Charsets.UTF_8)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            (1..2).forEach { order ->
                                FilterChip(selected = selectedOrder == order, onClick = {
                                    selectedOrder = order
                                    picked = 0
                                }, label = { Text(tr("Ordin %1\$s").format(java.util.Locale.US,order)) })
                            }
                        }
                    }
                }
            }
        }

        if (decoder != null) {
            item(key = "atmosphere-decoder-measurement") {
                val bins = decoder.orEmpty().filter { it.order == selectedOrder }
                val bin = bins.getOrNull(picked)
                if (bin != null) {
                    Card(colors = CardDefaults.cardColors(containerColor = DarkSurface)) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Slider(
                                value = picked.toFloat(),
                                onValueChange = { picked = kotlin.math.round(it).toInt() },
                                valueRange = 0f..bins.lastIndex.toFloat(),
                                modifier = Modifier.testTag("atmosphere_decoder_bin")
                            )
                            fun number(x: Double) = String.format(java.util.Locale.US,"%.2f",x)
                            Text(String.format(java.util.Locale.US, "%.5f ± %.5f µm • bin %d/%d", bin.wavelengthMicrons, bin.halfWidthMicrons, picked + 1, bins.size), color = Color.White)
                            Text(tr("Observat: %1\$s ± %2\$s ppm").format(java.util.Locale.US,number(bin.observationPpm),number(bin.observationErrorPpm)), color = Color.White)
                            Text(tr("Model de referință: %1\$s ppm • reziduu: %2\$s ppm").format(java.util.Locale.US,number(bin.referencePpm),number(bin.residualPpm)), color = TextSecondary)
                            Text(tr("Modele de contribuție: fără H₂O %1\$s ppm; fără CO₂ %2\$s ppm.").format(java.util.Locale.US,number(bin.withoutWaterPpm),number(bin.withoutCarbonDioxidePpm)), color = TextSecondary)
                        }
                    }
                }
            }
        }

        // 2. Select Retrieved Spectrum Target
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = BorderStroke(1.dp, Color(0xFF2A2E3D))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        "1. Alege un spectru pentru comparație; verifică proveniența:",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = AccentCyan
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        curatedSpectra.forEach { spec ->
                            val isSelected = spec.id == selectedSpectrum?.id
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.selectRetrievedSpectrum(spec) },
                                label = {
                                    Text(
                                        spec.targetName.take(28),
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Explore,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = if (isSelected) AccentCyan else TextSecondary
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AccentCyan.copy(alpha = 0.2f),
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Selected Target Parameters
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF0F131C),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    selectedSpectrum?.targetName ?: "",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = AccentAmber.copy(alpha = 0.2f)
                                ) {
                                    Text(
                                        "FĂRĂ PROVENIENȚĂ OBSERVAȚIONALĂ VERIFICATĂ",
                                        color = AccentAmber,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "Instrument: ${selectedSpectrum?.instrumentFacility ?: ""} | Gazdă: ${selectedSpectrum?.hostStar ?: ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                val teqStr = selectedSpectrum?.equilibriumTempK?.takeIf { it > 0.0 }?.let { "${it.toInt()} K" } ?: "N/A"
                                val radStr = selectedSpectrum?.planetRadiusEarth?.takeIf { it > 0.0 }?.let { "$it R_⊕" } ?: "N/A"
                                val hStr = selectedSpectrum?.scaleHeightKm?.takeIf { it > 0.0 }?.let { "${it.toInt()} km" } ?: "N/A"
                                Text("T_eq: $teqStr", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                Text(tr("Raza: %1\$s").format(java.util.Locale.US,radStr), style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                Text(tr("Scară H: %1\$s").format(java.util.Locale.US,hStr), style = MaterialTheme.typography.labelSmall, color = AccentCyan)
                                Text(tr("Canale: %1\$s puncte").format(java.util.Locale.US,selectedSpectrum?.spectralPoints?.size ?: 0), style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                        }
                    }
                }
            }
        }

        // 3. Select Public Dataset Registry Baseline
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = BorderStroke(1.dp, Color(0xFF2A2E3D))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        "2. Spectre locale de referință • puncte incluse în aplicație, fără descărcare JWST în această comparație",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = AccentAmber
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Auto match option
                        FilterChip(
                            selected = selectedBenchmarkId.isNullOrEmpty(),
                            onClick = { viewModel.selectBenchmarkId("") },
                            label = { Text("Auto-Match (Model / referință locală)", fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AccentAmber.copy(alpha = 0.25f),
                                selectedLabelColor = Color.White
                            )
                        )

                        benchmarks.forEach { bench ->
                            val isSelected = selectedBenchmarkId == bench.benchmarkId
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.selectBenchmarkId(bench.benchmarkId) },
                                label = { Text(bench.targetName.take(24), fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AccentAmber.copy(alpha = 0.25f),
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Action Buttons Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { viewModel.runSpectralAnomalyComparison() },
                            modifier = Modifier.weight(1f),
                            enabled = !isComparing,
                            colors = ButtonDefaults.buttonColors(containerColor = AccentCyan)
                        ) {
                            if (isComparing) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.Black, strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.Refresh, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Rulează Comparare", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }

                        OutlinedButton(
                            onClick = { viewModel.queryNasaArchiveForCurrentTarget() },
                            modifier = Modifier.weight(1f),
                            enabled = !isQueryingArchive,
                            border = BorderStroke(1.dp, AccentAmber)
                        ) {
                            if (isQueryingArchive) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), color = AccentAmber, strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.CloudSync, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Verifică TAP NASA", color = AccentAmber, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // NASA TAP Disposition Result Card (if queried)
        if (nasaDisposition != null) {
            val isPresent = nasaDisposition["isPresentInNasaArchive"] == true
            val querySucceeded = nasaDisposition["archiveQuerySucceeded"] == true
            val notes = nasaDisposition["archiveNotes"]?.toString() ?: "No notes"
            val facility = nasaDisposition["discoveryFacility"]?.toString()
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF131926)),
                    border = BorderStroke(1.dp, if (isPresent) AccentCyan else AccentGreen)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (isPresent) Icons.Default.LibraryBooks else Icons.Default.FiberNew,
                                contentDescription = null,
                                tint = if (isPresent) AccentCyan else AccentGreen,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                when {
                                    !querySucceeded -> "Verificare catalog NASA indisponibilă"
                                    isPresent -> "Verificare catalog NASA: obiect indexat"
                                    else -> "Nicio potrivire exactă în catalogul planetelor confirmate"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            notes,
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        if (facility != null) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                tr("Facilitate înregistrată: %1\$s").format(java.util.Locale.US,facility),
                                style = MaterialTheme.typography.labelSmall,
                                color = AccentCyan
                            )
                        }
                    }
                }
            }
        }

        // 4. Comparison Results & Novelty Index Card
        if (comparisonResult != null) {
            val res = comparisonResult!!
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    border = BorderStroke(
                        1.5.dp,
                        when {
                            res.noveltyIndexPercent >= 80.0 -> AccentGreen
                            res.noveltyIndexPercent >= 50.0 -> AccentAmber
                            else -> AccentCyan
                        }
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "3. Rezultat Comparativ & Indice de Noutate",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )

                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = when {
                                    res.noveltyIndexPercent >= 80.0 -> AccentGreen.copy(alpha = 0.25f)
                                    res.noveltyIndexPercent >= 50.0 -> AccentAmber.copy(alpha = 0.25f)
                                    else -> AccentCyan.copy(alpha = 0.2f)
                                }
                            ) {
                                Text(
                                    "Noutate: ${String.format(java.util.Locale.US, "%.1f", res.noveltyIndexPercent)}%",
                                    color = when {
                                        res.noveltyIndexPercent >= 80.0 -> AccentGreen
                                        res.noveltyIndexPercent >= 50.0 -> AccentAmber
                                        else -> AccentCyan
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Novelty Progress Bar
                        LinearProgressIndicator(
                            progress = { (res.noveltyIndexPercent / 100.0).toFloat().coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp),
                            color = when {
                                res.noveltyIndexPercent >= 80.0 -> AccentGreen
                                res.noveltyIndexPercent >= 50.0 -> AccentAmber
                                else -> AccentCyan
                            },
                            trackColor = Color(0xFF1B2030)
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            res.scientificVerdict,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Metrics Grid
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF0F131C), RoundedCornerShape(8.dp))
                                .padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Deviație Maximă", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontSize = 9.sp)
                                Text("${String.format(java.util.Locale.US, "%.1f", res.maxDeviationSigma)}σ", color = AccentAmber, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("χ² redus", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontSize = 9.sp)
                                Text(String.format(java.util.Locale.US, "%.2f", res.reducedChiSquared), color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Puncte Testate", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontSize = 9.sp)
                                Text("${res.totalDataPointsAnalyzed}", color = AccentCyan, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Reziduuri semnalate", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontSize = 9.sp)
                                Text("${res.anomaliesCount}", color = if (res.anomaliesCount > 0) AccentGreen else TextSecondary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(res.publicArchiveStatus, color = TextSecondary, fontSize = 11.sp)
                    }
                }
            }

            // 5. List of Identified Unique Anomalies
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.WarningAmber, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        tr("Reziduuri Spectrale Exploratorii (%1\$s):").format(java.util.Locale.US,res.identifiedAnomalies.size),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            if (res.identifiedAnomalies.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = DarkSurface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Nu s-au semnalat reziduuri după pragurile acestei comparații. Acest lucru nu validează observația sau modelul.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(res.identifiedAnomalies) { anomaly ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = DarkSurface),
                        border = BorderStroke(
                            1.dp,
                            when (anomaly.noveltyLevel) {
                                AnomalyNoveltyLevel.BREAKTHROUGH_CANDIDATE -> AccentGreen
                                AnomalyNoveltyLevel.HIGH_SIGNIFICANCE -> AccentAmber
                                else -> Color(0xFF2A2E3D)
                            }
                        )
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        anomaly.anomalyType.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    Text(
                                        "Lungime de undă: ${anomaly.wavelengthMicrons} μm | Reziduu în unități de eroare: ${String.format(java.util.Locale.US, "%.1f", anomaly.statisticalSignificanceSigma)}σ",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = AccentCyan
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = when (anomaly.noveltyLevel) {
                                        AnomalyNoveltyLevel.BREAKTHROUGH_CANDIDATE -> AccentGreen.copy(alpha = 0.25f)
                                        AnomalyNoveltyLevel.HIGH_SIGNIFICANCE -> AccentAmber.copy(alpha = 0.25f)
                                        else -> Color.Gray.copy(alpha = 0.2f)
                                    }
                                ) {
                                    Text(
                                        stringResource(when (anomaly.noveltyLevel) {
                                            AnomalyNoveltyLevel.BREAKTHROUGH_CANDIDATE -> R.string.jwst_residual_large
                                            AnomalyNoveltyLevel.HIGH_SIGNIFICANCE -> R.string.jwst_residual_above_comparison_threshold
                                            AnomalyNoveltyLevel.MODERATE_DEVIATION -> R.string.jwst_residual_moderate
                                            AnomalyNoveltyLevel.MARGINAL_OUTLIER -> R.string.jwst_residual_marginal
                                        }),
                                        color = when (anomaly.noveltyLevel) {
                                            AnomalyNoveltyLevel.BREAKTHROUGH_CANDIDATE -> AccentGreen
                                            AnomalyNoveltyLevel.HIGH_SIGNIFICANCE -> AccentAmber
                                            else -> Color.LightGray
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            // Numerical Residual Box
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFF0F131C), RoundedCornerShape(6.dp))
                                    .padding(8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(tr("Observat: %1\$s ppm").format(java.util.Locale.US,anomaly.observedValuePpm.toInt()), color = Color.White, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                                Text(tr("Așteptat: %1\$s ppm").format(java.util.Locale.US,anomaly.registryExpectedValuePpm.toInt()), color = TextSecondary, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                                Text("Reziduu: ${if (anomaly.residualDeviationPpm > 0) "+" else ""}${anomaly.residualDeviationPpm.toInt()} ppm", color = AccentAmber, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                            }

                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                anomaly.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )

                            if (anomaly.candidateMoleculesOrMechanism.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    anomaly.candidateMoleculesOrMechanism.forEach { mol ->
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = AccentCyan.copy(alpha = 0.2f)
                                        ) {
                                            Text(
                                                mol,
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 6. Scientific Follow-Up Recommendations
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF101622)),
                    border = BorderStroke(1.dp, Color(0xFF253046))
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.FactCheck, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                "Protocol Științific de Validare & Raportare:",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        res.followUpRecommendations.forEach { rec ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text("• ", color = AccentCyan, fontWeight = FontWeight.Bold)
                                Text(rec, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun JwstTransmissionModelsSection(spectra: List<JwstTransmissionSpectrumResult>, inputProvenance: String? = null) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        inputProvenance?.let { note -> item { Text(note, color = TextSecondary, style = MaterialTheme.typography.bodySmall) } }
        item {
            val uriHandler = LocalUriHandler.current
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = BorderStroke(1.dp, AccentAmber)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.BlurOn, contentDescription = null, tint = AccentAmber)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.theory_jwst_wasp39_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.theory_jwst_wasp39_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AssistChip(
                            onClick = { runCatching { uriHandler.openUri("https://mast.stsci.edu/portal/Mashup/Clients/Mast/Portal.html") } },
                            label = { Text("STScI MAST Archive", color = AccentAmber, fontSize = 11.sp) },
                            leadingIcon = { Icon(Icons.Default.OpenInNew, contentDescription = tr("MAST"), tint = AccentAmber, modifier = Modifier.size(13.dp)) }
                        )
                        AssistChip(
                            onClick = { runCatching { uriHandler.openUri("https://exoplanetarchive.ipac.caltech.edu/cgi-bin/TblView/nph-tblView?app=ExoTbls&config=atmospheres") } },
                            label = { Text("NASA Atmospheres", color = AccentCyan, fontSize = 11.sp) },
                            leadingIcon = { Icon(Icons.Default.OpenInNew, contentDescription = tr("NASA Atmospheres"), tint = AccentCyan, modifier = Modifier.size(13.dp)) }
                        )
                    }
                }
            }
        }

        items(spectra) { result ->
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = BorderStroke(1.dp, Color(0xFF2A2E3D))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(result.planetName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                            Text("Stea: ${result.hostStar} | T_eq: ${result.equilibriumTempK.toInt()} K | g: ${String.format(java.util.Locale.US, "%.1f", result.surfaceGravityMs2)} m/s²", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }

                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (result.transmissionSpectroscopyMetric.isFinite() && result.transmissionSpectroscopyMetric >= 50.0) AccentAmber.copy(alpha = 0.2f) else AccentCyan.copy(alpha = 0.2f)
                        ) {
                            val tsmLabel = if (result.transmissionSpectroscopyMetric.isFinite()) {
                                "TSM: ${String.format(java.util.Locale.US, "%.1f", result.transmissionSpectroscopyMetric)}"
                            } else {
                                "TSM: N/A"
                            }
                            Text(
                                tsmLabel,
                                color = if (result.transmissionSpectroscopyMetric.isFinite() && result.transmissionSpectroscopyMetric >= 50.0) AccentAmber else AccentCyan,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (result.isScenarioModel) {
                            Surface(
                                color = AccentAmber.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(4.dp),
                                border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.45f))
                            ) {
                                Text(
                                    "MODEL TEORETIC",
                                    color = AccentAmber,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            "μ scenariu = ${String.format(java.util.Locale.US, "%.1f", result.assumedMeanMolecularWeightAmu)} amu",
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(result.jwstFollowUpPriority, color = AccentGreen, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)

                    if (!result.hasMeasuredMagnitudes) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "Magnitudini J/K nemăsurate — zgomot estimat pe scenariu de referință J=9.5 (nu ETC).",
                            color = AccentAmber,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }

                    if (!result.isThinAtmosphereApproxValid && !result.thinAtmosphereWarning.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            color = AccentRed.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                result.thinAtmosphereWarning,
                                color = AccentRed,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Physical metrics row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Înălțime Scară H", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontSize = 9.sp)
                            Text("${String.format(java.util.Locale.US, "%.1f", result.scaleHeightKm)} km", color = AccentCyan, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Metrică ESM", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontSize = 9.sp)
                            val esmLabel = if (result.emissionSpectroscopyMetric.isFinite()) {
                                String.format(java.util.Locale.US, "%.1f", result.emissionSpectroscopyMetric)
                            } else "N/A"
                            Text(esmLabel, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Fotochimie UV", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontSize = 9.sp)
                            Text(if (result.photochemistryModeled) "SO2 (Model Fotochimic)" else "Fără SO2", color = if (result.photochemistryModeled) AccentAmber else TextSecondary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    Text("Benzi Moleculare Modelate (Teoretic):", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        result.modeledAbsorptionFeatures.forEach { mol ->
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = when {
                                    mol.contains("SO2") -> AccentAmber.copy(alpha = 0.25f)
                                    mol.contains("CO2") -> AccentCyan.copy(alpha = 0.25f)
                                    mol.contains("H2O") -> AccentCyan.copy(alpha = 0.4f)
                                    else -> AccentGreen.copy(alpha = 0.25f)
                                }
                            ) {
                                Text(
                                    mol,
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Spectral Table Sample
                    Text("Spectrogramă de Transmisie Modelată (± eroare euristică, nu JWST ETC):", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF0F131C), RoundedCornerShape(8.dp))
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        result.spectrumPoints.filter { it.absorbingMolecule != null }.take(5).forEach { pt ->
                            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("${pt.wavelengthMicrons} µm", modifier = Modifier.weight(1f), color = AccentCyan, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                                    Text("${pt.transitDepthPpm.toInt()} ppm (±${pt.instrumentalErrorPpm.toInt()} euristic)", modifier = Modifier.weight(2f), color = Color.White, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                                }
                                Text(pt.absorbingMolecule.orEmpty(), color = AccentAmber, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(result.instrumentalNoiseModelNote, color = AccentAmber, style = MaterialTheme.typography.labelSmall)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(result.atmosphericSummary, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
