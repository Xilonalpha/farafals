@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.synthesis.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import com.synthesis.ui.components.ScientificActionPadding
import com.synthesis.ui.components.ScientificActionGroup
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.synthesis.domain.model.exoplanet.ImportTimeUnit
import com.synthesis.domain.model.exoplanet.PhotometryOriginPolicy
import com.synthesis.domain.model.exoplanet.PhotometricOrigin
import com.synthesis.domain.model.exoplanet.LiveObservationSession
import com.synthesis.domain.model.exoplanet.PeriodicTransitDetectionResult
import com.synthesis.ui.components.exoplanet.PeriodicTransitAnalysisCard
import com.synthesis.ui.theme.*
import kotlin.math.roundToInt

@Composable
fun LivePhotometryView(
    session: LiveObservationSession,
    onImportRealData: (String, String?, String?, ImportTimeUnit, Boolean) -> Unit,
    onLoadArchiveDataset: () -> Unit,
    onUpdateObserver: (String, String, String, String, String, String, String, Double?, String, Double?) -> Unit,
    onReset: () -> Unit,
    onGenerateEtd: () -> Unit,
    onGenerateAavso: () -> Unit,
    onGenerateAavsoExoplanet: (com.synthesis.service.AavsoExoplanetMetadata) -> Unit,
    onGenerateNasaTfop: () -> Unit = {},
    onGenerateVoTable: () -> Unit = {},
    onOpenVisionEngine: () -> Unit = {},
    periodicResult: PeriodicTransitDetectionResult? = null,
    onRunPeriodicBlsScan: (Double?, Double?, Double?, Double?) -> Unit = { _, _, _, _ -> }
) {
    var showAavsoDialog by remember(session) { mutableStateOf(false) }
    if (showAavsoDialog) {
        var detector by remember { mutableStateOf("") }
        var binning by remember { mutableStateOf("") }
        var exposure by remember { mutableStateOf("") }
        var filter by remember { mutableStateOf("") }
        var fluxConfirmed by remember { mutableStateOf(false) }
        var timeConfirmed by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showAavsoDialog = false },
            title = { Text("Export AAVSO exoplanete") },
            text = { Column {
                OutlinedTextField(detector, { detector = it }, label = { Text("CCD / DSLR (CMOS = CCD)") }, singleLine = true)
                OutlinedTextField(binning, { binning = it }, label = { Text("Binning (1x1–4x4)") }, singleLine = true)
                OutlinedTextField(exposure, { exposure = it }, label = { Text("Expunere (secunde)") }, singleLine = true)
                OutlinedTextField(filter, { filter = it }, label = { Text("Cod filtru AAVSO") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(fluxConfirmed, { fluxConfirmed = it }); Text("Flux diferențial normalizat confirmat")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(timeConfirmed, { timeConfirmed = it }); Text("Timpi BJD_TDB la mijlocul expunerii confirmați")
                }
            } },
            confirmButton = { TextButton(enabled = fluxConfirmed && timeConfirmed && detector in setOf("CCD", "DSLR") && binning in setOf("1x1", "2x2", "3x3", "4x4") && exposure.toDoubleOrNull()?.let { it.isFinite() && it > 0 } == true && filter.isNotBlank(), onClick = {
                onGenerateAavsoExoplanet(com.synthesis.service.AavsoExoplanetMetadata("SINTESYS ${com.synthesis.AppBuildIdentity.current.label()}", detector, binning, exposure.toDouble(), filter, fluxConfirmed, timeConfirmed))
                showAavsoDialog = false
            }) { Text("Generează") } },
            dismissButton = { TextButton(onClick = { showAavsoDialog = false }) { Text("Anulează") } }
        )
    }
    var showImportDialog by remember { mutableStateOf(false) }
    var showConfigDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("live_photometry_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // HEADER STATUS OBSERVATOR & APARATURĂ
        item(key = "photometry-provenance") {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, if (session.isRealImportedData) AccentGreen else AccentCyan.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().testTag("live_photometry_status"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Surface(
                            color = if (session.isRealImportedData) AccentGreen.copy(alpha = 0.2f) else AccentCyan.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, if (session.isRealImportedData) AccentGreen else AccentCyan)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = if (session.isRealImportedData) AccentGreen else AccentCyan,
                                    modifier = Modifier.size(8.dp)
                                ) {}
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    when {
                                        session.photometricOrigin == PhotometricOrigin.TESS_ARCHIVE && session.archiveDataUri != null ->
                                            "OBSERVAȚII TESS VERIFICATE DIN ARHIVĂ"
                                        session.isTessPhotometry -> "Photometry with TESS provenance markers"
                                        session.isRealImportedData -> "MĂSURĂTORI IMPORTATE DE UTILIZATOR"
                                        session.dataPoints.isEmpty() -> "SESIUNE GOALĂ (FĂRĂ DATE)"
                                        else -> "MODEL SINTETIC / BENCHMARK (WASP-12 b)"
                                    },
                                    modifier = Modifier.testTag("live_photometry_provenance_badge"),
                                    color = if (session.isRealImportedData) AccentGreen else AccentCyan,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        Surface(
                            color = if (session.signalToNoiseRatio > 0.0) AccentGreen.copy(alpha = 0.2f) else DarkBorder,
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                if (session.signalToNoiseRatio > 0.0) "SNR ${String.format(java.util.Locale.US, "%.1f", session.signalToNoiseRatio)}σ" else "SNR N/A",
                                color = if (session.signalToNoiseRatio > 0.0) AccentGreen else TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    val target = listOf(session.reportedCandidateName, session.reportedHostStar)
                        .filter { it.isNotBlank() }.joinToString(" • ")
                    if (session.sourceIdentity.isUnverifiedVision) {
                        Spacer(Modifier.height(6.dp))
                        Text("Vision source identity unverified; raw photometry is exploratory and cannot be attributed to the intended target.",
                            modifier = Modifier.testTag("live_photometry_source_identity"),
                            color = AccentAmber, style = MaterialTheme.typography.bodyMedium)
                        session.sourceIdentity.intendedFitsObject?.let { intended ->
                            Text("FITS OBJECT (intended target, unverified)", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            androidx.compose.material3.Text(intended, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        }
                    }
                    val observerLabel = tr("Observer Name")
                    val observatoryLabel = tr("Observing site")
                    val opticsLabel = tr("Optics")
                    val cameraLabel = tr("Camera model")
                    val filterLabel = tr("Filter band")
                    val observerFields = listOf(
                        session.observerName.takeIf { it.isNotBlank() }?.let { "$observerLabel: $it" },
                        session.aavsoObserverCode.takeIf { it.isNotBlank() }?.let { "AAVSO: $it" },
                        session.observatoryLocation.takeIf { it.isNotBlank() }?.let { "$observatoryLabel: $it" }
                    ).filterNotNull()
                    val instrumentFields = listOf(
                        session.telescopeSpecs.takeIf { it.isNotBlank() }?.let { "$opticsLabel: $it" },
                        session.cameraModel.takeIf { it.isNotBlank() }?.let { "$cameraLabel: $it" },
                        session.filterBand.takeIf { it.isNotBlank() }?.let { "$filterLabel: $it" }
                    ).filterNotNull()
                    if (target.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(target, modifier = Modifier.testTag("live_photometry_target"),
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    val metadata = listOf(observerFields, instrumentFields).filter { it.isNotEmpty() }
                    if (metadata.isNotEmpty()) {
                        Column(Modifier.testTag("live_photometry_metadata"),
                            verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            for (fields in metadata) {
                                Text(fields.joinToString(" • "), style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))

                    Surface(
                        color = Color(0xFF0F172A),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, Color(0xFF1E293B)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Timelapse, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "Stare: ${session.currentPhase}",
                                style = MaterialTheme.typography.bodySmall,
                                color = AccentCyan,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        // BUTOANE DE IMPORT ȘI CONFIGURARE REALĂ
        item(key = "photometry-actions") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onOpenVisionEngine,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Telescope camera / live FITS analysis", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }

                ScientificActionGroup("photometry_actions", minimumInlineWidth = 340.dp) { actionModifier ->
                    Button(
                        onClick = { showImportDialog = true },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black),
                        modifier = actionModifier.testTag("photometry_import"),
                        contentPadding = ScientificActionPadding,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("ÎNCARCĂ DATE REALE", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = { showConfigDialog = true },
                        modifier = actionModifier.testTag("photometry_settings"),
                        contentPadding = ScientificActionPadding,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("SETĂRI OBSERVATOR", fontSize = 11.sp, color = Color.White)
                    }
                }
            }
        }

        // GRAFIC NATIV CANVAS: CURBA DE LUMINĂ A TRANZITULUI
        item(key = "light-curve") {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, DarkBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            if (session.dataPoints.isEmpty()) "Light curve"
                            else if (session.isRealImportedData) "CURBA DE LUMINĂ MĂSURATĂ (FLUX RELATIV)"
                            else "Modelled light curve (relative flux)",
                            style = MaterialTheme.typography.labelSmall,
                            color = AccentCyan
                        )
                        Text(
                            "Puncte valide: ${session.dataPoints.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                    if (session.dataPoints.isEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "No photometric measurements to plot.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            modifier = Modifier.testTag("live_photometry_empty_plot")
                        )
                        if (session.calculatedMidTransitBjd > 0.0) {
                            Text(
                                "Mid-Transit BJD: ${String.format(java.util.Locale.US, "%.4f", session.calculatedMidTransitBjd)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = AccentGreen
                            )
                        }
                        return@Column
                    }

                    Spacer(Modifier.height(8.dp))
                    PhotometryMeasuredPlot(session)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().testTag("live_photometry_transit_labels"),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("Pre-Tranzit", fontSize = 10.sp, color = TextSecondary)
                        if (session.calculatedMidTransitBjd > 0.0) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Mid-Transit BJD:", fontSize = 10.sp, color = AccentGreen)
                                Text(formatPhotometry(session.calculatedMidTransitBjd, 4), fontSize = 10.sp,
                                    color = AccentGreen, fontWeight = FontWeight.Bold,
                                    maxLines = 1, softWrap = false, modifier = Modifier.testTag("photometry_mid_bjd"))
                            }
                        } else {
                            Text("Mid-Transit BJD: N/A", fontSize = 10.sp, color = TextSecondary)
                        }
                        Text("Post-Tranzit", fontSize = 10.sp, color = TextSecondary)
                    }
                }
            }
        }

        // The labels and their measured values stay paired as the grid reflows.
        item(key = "measured-metrics") {
            val depth = session.measuredDepthPpm
            val radius = session.measuredRadiusEarth
            val metrics = listOf(
                PhotometryMetric("Adâncime (δ)", if (depth > 0.0) "${depth.roundToInt()} ppm" else "N/A",
                    if (depth > 0.0) AccentGreen else TextSecondary),
                PhotometryMetric("Scădere Mag", if (depth > 0.0) {
                    val depthFrac = (depth / 1_000_000.0).coerceIn(0.0, 0.99999)
                    String.format(java.util.Locale.US, "%.4f mag", -2.5 * kotlin.math.log10(1.0 - depthFrac))
                } else "N/A", if (depth > 0.0) AccentAmber else TextSecondary),
                PhotometryMetric("Rază Planetă",
                    radius?.takeIf { it > 0.0 }?.let { String.format(java.util.Locale.US, "%.2f R⊕", it) } ?: "N/A",
                    if ((radius ?: 0.0) > 0.0) AccentCyan else TextSecondary),
                PhotometryMetric("T0 Mid-Transit",
                    if (session.calculatedMidTransitBjd > 0.0) String.format(java.util.Locale.US, "%.4f", session.calculatedMidTransitBjd) else "N/A"),
                PhotometryMetric("Durată Tranzit",
                    if (session.expectedDurationMinutes > 0.0) "${session.expectedDurationMinutes.roundToInt()} min" else "N/A"),
                PhotometryMetric("Calitate Fit",
                    session.chiSquaredPerDofNullable?.takeIf { it.isFinite() && it >= 0.0 }?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "N/A")
            )
            Card(
                modifier = Modifier.fillMaxWidth().testTag("live_photometry_measured_metrics"),
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, DarkBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (session.sourceIdentity.isUnverifiedVision) "Exploratory photometric diagnostics (source unverified)" else "PARAMETRI PLANETARI MĂSURAȚI DIRECT:",
                        style = MaterialTheme.typography.labelSmall, color = AccentGreen)
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                        val cellMin = (80f + 40f * (scale - 1f)).dp
                        val columns = ((maxWidth.value + 8f) / (cellMin.value + 8f)).toInt().coerceIn(1, 3)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            metrics.chunked(columns).forEachIndexed { rowIndex, row ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    row.forEachIndexed { columnIndex, metric ->
                                        PhotometryMetricItem(metric.label, metric.value, metric.color,
                                            Modifier.weight(1f).testTag("live_photometry_metric_${rowIndex * columns + columnIndex}"))
                                    }
                                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            PeriodicTransitAnalysisCard(
                result = periodicResult,
                onRunPeriodicBlsScan = { onRunPeriodicBlsScan(0.5, 30.0, session.stellarRadiusSun, null) }
            )
        }

        item(key = "photometry-exports") {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF05101A)),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Article, contentDescription = null, tint = AccentAmber)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "Photometry exports and diagnostics",
                            style = MaterialTheme.typography.titleSmall,
                            color = AccentAmber
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    val canExportObservational = session.isRealImportedData && session.dataPoints.isNotEmpty()
                    val canSubmitGround = session.isGroundSubmissionEligible
                    Text(
                        when {
                            session.sourceIdentity.isUnverifiedVision -> "Ground export blocked: measured source identity is unverified."
                            session.isTessPhotometry ->
                                "Arhivă TESS: export VOTable cu proveniență. Trimiterea ca observație proprie ETD/AAVSO/TFOP este dezactivată."
                            canSubmitGround ->
                                "Declared ground observation. Diagnostic exports do not certify portal acceptance."
                            canExportObservational ->
                                "Ground export requires your own observation, declared at import, and observer, site, telescope and camera metadata."
                            else -> "Import photometry for analysis. Synthetic models cannot be observation reports."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (canExportObservational) TextSecondary else AccentAmber
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onGenerateEtd,
                            enabled = canSubmitGround,
                            colors = ButtonDefaults.buttonColors(containerColor = AccentAmber, contentColor = Color.Black),
                            modifier = Modifier.weight(1f).testTag("photometry_ground_etd"),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("RAPORT ETD (CAS)", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = onGenerateAavso,
                            enabled = canSubmitGround,
                            colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                            modifier = Modifier.weight(1f).testTag("photometry_ground_aavso_diag"),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("AAVSO DIAGNOSTIC", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    OutlinedButton(onClick = { showAavsoDialog = true },
                        enabled = canSubmitGround && session.timeScale == com.synthesis.domain.model.exoplanet.PhotometricTimeScale.BJD_TDB,
                        modifier = Modifier.fillMaxWidth().testTag("photometry_ground_aavso_exoplanet")) { Text("Export AAVSO exoplanete (BJD_TDB)") }
                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onGenerateNasaTfop,
                            enabled = canSubmitGround,
                            colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black),
                            modifier = Modifier.weight(1f).testTag("photometry_ground_tfop"),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("NASA TFOP (SG1)", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = onGenerateVoTable,
                            enabled = canExportObservational,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF818CF8), contentColor = Color.Black),
                            modifier = Modifier.weight(1f).testTag("photometry_archive_votable"),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Icon(Icons.Default.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("ESA / VOTable XML", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    // DIALOG IMPORT DATE REALE (CSV / TSV / AstroImageJ)
    if (showImportDialog) {
        RealDataImportDialog(
            onDismiss = { showImportDialog = false },
            onImport = { text, target, host, timeUnit, ownGround ->
                onImportRealData(text, target, host, timeUnit, ownGround)
                showImportDialog = false
            },
            onLoadVerifiedArchive = {
                onLoadArchiveDataset()
                showImportDialog = false
            }
        )
    }

    // DIALOG CONFIGURARE OBSERVATOR REAL
    if (showConfigDialog) {
        RealObserverConfigDialog(
            session = session,
            onDismiss = { showConfigDialog = false },
            onSave = { name, code, loc, tel, cam, filt, cStar, cMag, kStar, kMag ->
                onUpdateObserver(name, code, loc, tel, cam, filt, cStar, cMag, kStar, kMag)
                showConfigDialog = false
            }
        )
    }
}

@Composable
private fun RealDataImportDialog(
    onDismiss: () -> Unit,
    onImport: (String, String, String, ImportTimeUnit, Boolean) -> Unit,
    onLoadVerifiedArchive: () -> Unit
) {
    var rawText by remember { mutableStateOf("") }
    var targetName by remember { mutableStateOf("WASP-12 b") }
    var hostStar by remember { mutableStateOf("WASP-12") }
    var selectedTimeUnit by remember { mutableStateOf(ImportTimeUnit.BJD_TDB) }
    var declaresOwnGround by remember(rawText, selectedTimeUnit) { mutableStateOf(false) }
    val archiveJson = remember(rawText) { PhotometryOriginPolicy.isArchivePhotometryJson(rawText) }
    val recognizableTess = remember(rawText, selectedTimeUnit) {
        PhotometryOriginPolicy.fromTabularImport(rawText, selectedTimeUnit, false) == PhotometricOrigin.TESS_MARKED_IMPORT
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, AccentCyan),
            modifier = Modifier.fillMaxWidth().heightIn(max = 620.dp)
        ) {
            Column(
                modifier = Modifier.imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "IMPORTĂ DATE FOTOMETRICE REALE",
                    style = MaterialTheme.typography.titleMedium,
                    color = AccentCyan,
                    fontWeight = FontWeight.Bold
                )
                OutlinedButton(
                    onClick = onLoadVerifiedArchive,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .testTag("photometry_import_wasp12"),
                    contentPadding = ScientificActionPadding
                ) {
                    Text("TESS S20: WASP-12 b", style = MaterialTheme.typography.labelLarge)
                }
                Text(
                    "Lipește fotometria AstroImageJ, Siril, N.I.N.A., CSV/TSV/AAVSO sau JSON Exoplanet Watch și selectează explicit unitatea timpului.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ImportTimeUnit.values().forEach { unit ->
                        FilterChip(
                            selected = selectedTimeUnit == unit,
                            onClick = { selectedTimeUnit = unit },
                            label = {
                                Text(
                                    when (unit) {
                                        ImportTimeUnit.BJD_TDB -> "BJD_TDB"
                                        ImportTimeUnit.BTJD -> "BTJD"
                                        ImportTimeUnit.RELATIVE_MINUTES -> "Minute rel."
                                    },
                                    fontSize = 10.sp
                                )
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                ScientificActionGroup("photometry_import_identity", minimumInlineWidth = 250.dp) { fieldModifier ->
                    OutlinedTextField(
                        value = targetName,
                        onValueChange = { targetName = it },
                        label = { Text("Nume Țintă") },
                        modifier = fieldModifier
                    )
                    OutlinedTextField(
                        value = hostStar,
                        onValueChange = { hostStar = it },
                        label = { Text("Stea Gazdă") },
                        modifier = fieldModifier
                    )
                }

                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    label = { Text("Tabel CSV / TSV / AAVSO / JSON") },
                    placeholder = { Text("2460218.320, 1.0002, 0.0008\n2460218.325, 0.9998, 0.0008\n2460218.330, 0.9862, 0.0008...") },
                    modifier = Modifier.fillMaxWidth().height(150.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(declaresOwnGround && !recognizableTess && !archiveJson, { declaresOwnGround = it },
                        enabled = rawText.isNotBlank() && !recognizableTess && !archiveJson,
                        modifier = Modifier.testTag("photometry_import_own_ground"))
                    Text("I acquired these data with my own ground telescope; they are not space, archive, third-party or simulated data.",
                        style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    onClick = { onImport(rawText, targetName, hostStar, selectedTimeUnit, declaresOwnGround && !recognizableTess && !archiveJson) },
                    enabled = rawText.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                ) {
                    Text("PROCESEAZĂ", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun RealObserverConfigDialog(
    session: LiveObservationSession,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, String, String, String, Double?, String, Double?) -> Unit
) {
    var obsName by remember { mutableStateOf(session.observerName) }
    var aavsoCode by remember { mutableStateOf(session.aavsoObserverCode) }
    var location by remember { mutableStateOf(session.observatoryLocation) }
    var telescope by remember { mutableStateOf(session.telescopeSpecs) }
    var camera by remember { mutableStateOf(session.cameraModel) }
    var filter by remember { mutableStateOf(session.filterBand) }
    var compStar by remember { mutableStateOf(session.comparisonStarName) }
    var compMag by remember { mutableStateOf(session.comparisonStarMag?.toString() ?: "") }
    var checkStar by remember { mutableStateOf(session.checkStarName) }
    var checkMag by remember { mutableStateOf(session.checkStarMag?.toString() ?: "") }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, AccentAmber),
            modifier = Modifier.fillMaxWidth().heightIn(max = 600.dp)
        ) {
            LazyColumn(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Text(
                        "SETĂRI OBSERVATOR REALE",
                        style = MaterialTheme.typography.titleMedium,
                        color = AccentAmber,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Aceste date vor apărea exact în raportul oficial ETD/AAVSO în locul valorilor implicite.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }

                item {
                    OutlinedTextField(
                        value = obsName,
                        onValueChange = { obsName = it },
                        label = { Text("Nume Observator") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    OutlinedTextField(
                        value = aavsoCode,
                        onValueChange = { aavsoCode = it },
                        label = { Text("Cod AAVSO (ex: LYNO)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    OutlinedTextField(
                        value = location,
                        onValueChange = { location = it },
                        label = { Text("Coordonate / Oraș Observator") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    OutlinedTextField(
                        value = telescope,
                        onValueChange = { telescope = it },
                        label = { Text("Optică Telescop") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    OutlinedTextField(
                        value = camera,
                        onValueChange = { camera = it },
                        label = { Text("Model Senzor / Cameră") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    OutlinedTextField(
                        value = filter,
                        onValueChange = { filter = it },
                        label = { Text("Filtru (ex: Sloan r', Johnson V, Clear)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = compStar,
                            onValueChange = { compStar = it },
                            label = { Text("Stea Comparație") },
                            modifier = Modifier.weight(1.5f)
                        )
                        OutlinedTextField(
                            value = compMag,
                            onValueChange = { compMag = it },
                            label = { Text("Mag Comp") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = checkStar,
                            onValueChange = { checkStar = it },
                            label = { Text("Stea Verificare") },
                            modifier = Modifier.weight(1.5f)
                        )
                        OutlinedTextField(
                            value = checkMag,
                            onValueChange = { checkMag = it },
                            label = { Text("Mag Check") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            onSave(
                                obsName,
                                aavsoCode,
                                location,
                                telescope,
                                camera,
                                filter,
                                compStar,
                                compMag.trim().toDoubleOrNull(),
                                checkStar,
                                checkMag.trim().toDoubleOrNull()
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentAmber, contentColor = Color.Black),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("SALVEAZĂ PENTRU RAPOARTE", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

private fun formatPhotometry(value: Double, digits: Int): String =
    String.format(java.util.Locale.US, "%.${digits}f", value)

@Composable
private fun PhotometryMeasuredPlot(session: LiveObservationSession) {
    val points = session.dataPoints
    // Same scientific domain and reference values as the original light-curve renderer.
    val minY = (points.minOfOrNull { it.relativeFlux } ?: 0.98).coerceAtMost(0.985) - 0.003
    val maxY = (points.maxOfOrNull { it.relativeFlux } ?: 1.005).coerceAtLeast(1.002) + 0.003
    val minX = points.minOfOrNull { it.minuteOffset } ?: 0.0
    val maxX = (points.maxOfOrNull { it.minuteOffset } ?: 180.0).coerceAtLeast(minX + 1.0)
    val depthGuide = 1.0 - session.measuredDepthPpm / 1_000_000.0
    val shortViewport = LocalConfiguration.current.screenHeightDp <= 420
    val plotHeight = if (shortViewport) 146.dp else 210.dp
    val pointColor = if (session.isRealImportedData) AccentGreen else AccentCyan
    val baselineColor = Color(0xFF8191A6)
    val guideColor = AccentGreen.copy(alpha = 0.7f)
    val uncertaintyColor = AccentCyan.copy(alpha = 0.65f)
    val depthVisible = session.measuredDepthPpm > 0.0 && depthGuide in minY..maxY
    val hasErrors = points.any { it.fluxError.isFinite() && it.fluxError > 0.0 }
    val dotRadius = if (points.size > 2000) 1.5f else 3.5f

    Text("Relative flux (unitless) × time offset (min)",
        style = MaterialTheme.typography.labelSmall, color = TextSecondary)
    Column(
        Modifier.fillMaxWidth().testTag("live_photometry_populated_plot")
            .background(Color(0xFF020408), RoundedCornerShape(8.dp)).padding(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            // Measure the y tick labels with the user's font scale and align their centres
            // against the same physical padding used by the Canvas.
            Layout(content = {
                Text(formatPhotometry(maxY, 4), modifier = Modifier.testTag("photometry_flux_axis_max"),
                    color = TextSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                Text(formatPhotometry(minY, 4), modifier = Modifier.testTag("photometry_flux_axis_min"),
                    color = TextSecondary, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }, modifier = Modifier.height(plotHeight)) { measurables, constraints ->
                val labels = measurables.map { it.measure(Constraints(maxWidth = constraints.maxWidth)) }
                val h = constraints.maxHeight
                val padding = 20.dp.roundToPx().coerceAtMost((h * 0.2f).toInt())
                val width = constraints.constrainWidth(labels.maxOf { it.width })
                layout(width, h) {
                    labels[0].placeRelative(width - labels[0].width, (padding - labels[0].height / 2).coerceAtLeast(0))
                    labels[1].placeRelative(width - labels[1].width,
                        (h - padding - labels[1].height / 2).coerceIn(0, (h - labels[1].height).coerceAtLeast(0)))
                }
            }
            Column(Modifier.weight(1f)) {
                Canvas(Modifier.fillMaxWidth().height(plotHeight)) {
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@Canvas
                    val padX = 4.dp.toPx().coerceAtMost(w * 0.2f)
                    val padY = 20.dp.toPx().coerceAtMost(h * 0.2f)
                    val chartW = w - padX * 2
                    val chartH = h - padY * 2
                    fun mapX(minute: Double) = padX + ((minute - minX) / (maxX - minX)).toFloat() * chartW
                    fun mapY(flux: Double) = padY + ((maxY - flux) / (maxY - minY)).toFloat() * chartH
                    drawLine(baselineColor, Offset(padX, mapY(1.0)), Offset(w - padX, mapY(1.0)), 1.5f)
                    if (depthVisible) {
                        drawLine(guideColor, Offset(padX, mapY(depthGuide)), Offset(w - padX, mapY(depthGuide)), 1f)
                    }
                    points.forEach { pt ->
                        val px = mapX(pt.minuteOffset)
                        val py = mapY(pt.relativeFlux)
                        if (pt.fluxError.isFinite() && pt.fluxError > 0.0) {
                            val err = (pt.fluxError / (maxY - minY)).toFloat() * chartH
                            if (err.isFinite()) {
                                drawLine(uncertaintyColor, Offset(px, py - err), Offset(px, py + err), 1.2f)
                            }
                        }
                        drawCircle(pointColor, radius = dotRadius, center = Offset(px, py))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatPhotometry(minX, 1), modifier = Modifier.testTag("photometry_time_axis_min"),
                        color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                    Text(formatPhotometry(maxX, 1), modifier = Modifier.testTag("photometry_time_axis_max"),
                        color = TextSecondary, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(top = 5.dp).testTag("photometry_plot_legend"),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            PhotometryPlotKey(if (session.isRealImportedData) "Measured points" else "Modelled points", pointColor, dot = true)
            PhotometryPlotKey("Reference flux: 1.0", baselineColor)
            if (depthVisible) PhotometryPlotKey("Depth guide", guideColor)
            if (hasErrors) PhotometryPlotKey("Flux uncertainty bars", uncertaintyColor)
        }
    }
}

@Composable
private fun PhotometryPlotKey(label: String, color: Color, dot: Boolean = false) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(12.dp, 12.dp)) {
            if (dot) drawCircle(color, radius = 3.dp.toPx())
            else drawLine(color, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), 1.dp.toPx())
        }
        Text(label, color = TextSecondary, style = MaterialTheme.typography.labelSmall)
    }
}

private data class PhotometryMetric(val label: String, val value: String, val color: Color = Color.White)

@Composable
private fun PhotometryMetricItem(
    label: String,
    value: String,
    highlightColor: Color = Color.White,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xFF030712),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, Color(0xFF1E293B)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontSize = 9.sp)
            Spacer(modifier = Modifier.height(2.dp))
            Text(value, style = MaterialTheme.typography.titleSmall, color = highlightColor, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
    }
}
