package com.synthesis.ui.screens.xilon

import androidx.core.net.toUri

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.synthesis.R
import com.synthesis.ui.i18n.LocalAppLanguage
import com.synthesis.ui.i18n.localizedAppContext
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import com.synthesis.ui.i18n.trNow
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.synthesis.data.service.ai.AiAnalysisResult
import com.synthesis.data.service.ai.AiModelSpec
import com.synthesis.data.service.ai.AiProvider
import com.synthesis.domain.model.exoplanet.DetectedDipSignal
import com.synthesis.domain.model.exoplanet.TransitDipScanReport
import com.synthesis.domain.model.flight.FlightReadinessDossier
import com.synthesis.domain.model.spark.SparkExecutionReport
import com.synthesis.domain.model.xilon.*
import com.synthesis.ui.components.exoplanet.XilonDetectionRechartsView
import com.synthesis.ui.theme.*
import com.synthesis.viewmodel.xilon.XilonAiChatMessage
import java.util.Locale
import kotlin.math.abs

@Composable
private fun photometryResources(): Context {
    val context = androidx.compose.ui.platform.LocalContext.current
    val language = LocalAppLanguage.current
    return remember(context, language) { localizedAppContext(context) }
}

@Composable
fun LightCurveVisualizerCard(
    res: XilonDetectionResult,
    dipScanReport: TransitDipScanReport?,
    selectedDip: DetectedDipSignal?,
    dipSensitivitySigma: Double,
    isDipHighlightActive: Boolean,
    onSelectDip: (DetectedDipSignal?) -> Unit,
    onToggleHighlight: () -> Unit,
    onSensitivityChange: (Double) -> Unit
) {
    val strings = photometryResources()
    var selectedEngine by remember { mutableStateOf(ChartEngine.NATIVE_CANVAS) }
    var binningMode by remember { mutableStateOf(BinningMode.RAW) }

    val displayPoints = remember(res.lightCurveSample, binningMode) {
        if (binningMode == BinningMode.RAW) {
            res.lightCurveSample.sortedBy { it.phase }
        } else {
            binPhotometry(res.lightCurveSample, binningMode.binCount)
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "PHASE-FOLDED PHOTOMETRIC LIGHT CURVE",
                        color = AccentCyan,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp
                    )
                    Text(
                        "TIC ${res.star.ticId} • ${res.photometricCadencesAnalyzed} cadences • P = ${String.format(Locale.US, "%.4f", res.orbitalPeriodDays)} d",
                        color = TextSecondary,
                        fontSize = 10.sp
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ChartEngine.entries.forEach { engine ->
                        val isSel = selectedEngine == engine
                        Surface(
                            modifier = Modifier.clickable { selectedEngine = engine },
                            color = if (isSel) AccentCyan else DarkBackground,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, if (isSel) AccentCyan else DarkBorder)
                        ) {
                            Text(
                                engine.label,
                                color = if (isSel) Color.Black else TextSecondary,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 9.sp,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BinningMode.entries.forEach { mode ->
                        val isSel = binningMode == mode
                        Surface(
                            modifier = Modifier.clickable { binningMode = mode },
                            color = if (isSel) AccentPurple.copy(alpha = 0.22f) else DarkBackground,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, if (isSel) AccentPurple else DarkBorder)
                        ) {
                            Text(
                                if (mode == BinningMode.RAW) strings.getString(R.string.xilon_plot_sample)
                                else strings.getString(R.string.xilon_plot_bins, mode.binCount),
                                color = if (isSel) AccentPurple else TextSecondary,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 10.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Surface(
                    modifier = Modifier.clickable { onToggleHighlight() },
                    color = if (isDipHighlightActive) Color(0xFFFFD600).copy(alpha = 0.2f) else DarkBackground,
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, if (isDipHighlightActive) Color(0xFFFFD600) else DarkBorder)
                ) {
                    Text(
                        if (isDipHighlightActive) "🎯 Dip Highlight ON" else "Dip Highlight OFF",
                        color = if (isDipHighlightActive) Color(0xFFFFD600) else TextSecondary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (selectedEngine == ChartEngine.RECHARTS) {
                XilonDetectionRechartsView(
                    res = res,
                    dipScanReport = dipScanReport
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(230.dp)
                        .background(Color(0xFF070B14), RoundedCornerShape(10.dp))
                        .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        if (displayPoints.isNotEmpty()) {
                            val minF = displayPoints.minOf { minOf(it.detrendedFlux, it.modelFlux ?: it.detrendedFlux) }
                            val maxF = displayPoints.maxOf { maxOf(it.detrendedFlux, it.modelFlux ?: it.detrendedFlux) }
                            val pad = ((maxF - minF) * 0.18).coerceAtLeast(0.0005)
                            val low = minF - pad
                            val high = maxF + pad
                            val span = (high - low).coerceAtLeast(1e-6)

                            val minPhase = displayPoints.minOf { it.phase }.coerceAtMost(-0.5)
                            val maxPhase = displayPoints.maxOf { it.phase }.coerceAtLeast(0.5)
                            val phaseSpan = (maxPhase - minPhase).coerceAtLeast(1e-6)
                            fun phaseToX(ph: Double): Float =
                                (((ph - minPhase) / phaseSpan).toFloat() * w).coerceIn(0f, w)

                            // Horizontal grid lines
                            for (g in 1..3) {
                                val gy = (h / 4f) * g
                                drawLine(
                                    color = Color(0xFF1E293B),
                                    start = Offset(0f, gy),
                                    end = Offset(w, gy),
                                    strokeWidth = 1f
                                )
                            }

                            // Highlight dip region only when a real dip was detected and selected
                            if (isDipHighlightActive && selectedDip != null) {
                                val x1 = phaseToX(selectedDip.phaseRangeStart)
                                val x2 = phaseToX(selectedDip.phaseRangeEnd)
                                if (x2 > x1) {
                                    drawRect(
                                        color = Color(0xFFFFD600).copy(alpha = 0.12f),
                                        topLeft = Offset(x1, 0f),
                                        size = Size(x2 - x1, h)
                                    )
                                }
                            }

                            val modelPath = Path()
                            var hasModel = false

                            displayPoints.forEach { pt ->
                                val x = phaseToX(pt.phase)
                                val y = h - (((pt.detrendedFlux - low) / span).toFloat() * h).coerceIn(0f, h)
                                val inTransit = when {
                                    selectedDip != null -> pt.phase in selectedDip.phaseRangeStart..selectedDip.phaseRangeEnd
                                    pt.modelFlux != null -> pt.modelFlux < -1e-6
                                    else -> false
                                }
                                drawCircle(
                                    color = if (inTransit && isDipHighlightActive) Color(0xFFFFD600) else AccentCyan,
                                    radius = if (inTransit) 4.2f else 3.0f,
                                    center = Offset(x, y)
                                )

                                val mf = pt.modelFlux
                                if (mf != null) {
                                    val ym = h - (((mf - low) / span).toFloat() * h).coerceIn(0f, h)
                                    if (!hasModel) {
                                        modelPath.moveTo(x, ym)
                                        hasModel = true
                                    } else {
                                        modelPath.lineTo(x, ym)
                                    }
                                }
                            }

                            if (hasModel) {
                                drawPath(
                                    path = modelPath,
                                    color = Color(0xFFFF1744),
                                    style = Stroke(width = 3.2f)
                                )
                            }
                        }
                    }
                }
            }

            res.foldedPhotometry?.phaseUnit?.let { unit ->
                Text(strings.getString(if (unit == PhaseUnit.HOURS_FROM_MID_TRANSIT)
                    R.string.xilon_fold_hours else R.string.xilon_fold_cycles),
                    color = TextSecondary, fontSize = 11.sp)
            }
            if (dipScanReport != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = DarkBackground,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, DarkBorder)
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "SCANER AUTOMAT DIP-URI: ${dipScanReport.recurrenceVerdict.title}",
                                color = Color(dipScanReport.recurrenceVerdict.badgeColorHex),
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "Prag: ${String.format(Locale.US, "%.1f", dipSensitivitySigma)}",
                                color = AccentCyan,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                        }
                        Slider(
                            value = dipSensitivitySigma.toFloat(),
                            onValueChange = { onSensitivityChange(it.toDouble()) },
                            valueRange = 2.0f..7.5f,
                            colors = SliderDefaults.colors(
                                thumbColor = AccentCyan,
                                activeTrackColor = AccentCyan
                            )
                        )
                        Text(strings.getString(R.string.xilon_dip_scope, dipScanReport.analyzedCadences),
                            color = TextSecondary, fontSize = 11.sp)
                        Text(
                            dipScanReport.scientificDiagnosis,
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                        if (dipScanReport.allDips.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(dipScanReport.allDips, key = { it.dipIndex }) { dip ->
                                    val isSel = selectedDip?.dipIndex == dip.dipIndex
                                    Surface(
                                        modifier = Modifier.clickable { onSelectDip(dip) },
                                        color = if (isSel) AccentCyan.copy(alpha = 0.2f) else Color(0xFF131C2E),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, if (isSel) AccentCyan else DarkBorder)
                                    ) {
                                        Column(modifier = Modifier.padding(8.dp)) {
                                            Text(
                                                "${dip.label} (${dip.shapeClassification.label})",
                                                color = Color(dip.shapeClassification.colorHex),
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.sp
                                            )
                                            Text(
                                                "Adâncime: ${dip.depthPpm.toInt()} ppm • SNR: ${String.format(Locale.US, "%.1f", dip.snrSigma)}",
                                                color = TextPrimary,
                                                fontSize = 10.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AstrophysicalMetricsCard(res: XilonDetectionResult) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "PARAMETRI ASTROFIZICI & ORBITALI DERIVAȚI",
                color = AccentCyan,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricItem(
                    label = "PERIOADĂ ORBITALĂ",
                    value = "${String.format(Locale.US, "%.4f", res.orbitalPeriodDays)} d",
                    subValue = "Durată: ${String.format(Locale.US, "%.2f", res.transitDurationHours)} h",
                    valueColor = AccentCyan,
                    modifier = Modifier.weight(1f)
                )
                MetricItem(
                    label = "ADÂNCIME TRANZIT",
                    value = "${res.transitDepthPpm.toInt()} ppm",
                    subValue = String.format(Locale.US, "%.3f%% flux", res.transitDepthPpm / 10000.0),
                    valueColor = Color(0xFFFF5252),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricItem(
                    label = "RAZĂ PLANETARĂ (Rp)",
                    value = res.derivedPlanetRadiusEarth?.let { "${String.format(Locale.US, "%.2f", it)} R⊕" } ?: "N/A",
                    subValue = res.star.radiusSun?.let { "R* = ${String.format(Locale.US, "%.2f", it)} R☉" } ?: "R* = N/A",
                    valueColor = Color(0xFF00E676),
                    modifier = Modifier.weight(1f)
                )
                MetricItem(
                    label = "TEMP. ECHILIBRU (Teq)",
                    value = res.derivedEquilibriumTempK?.let { "${it.toInt()} K" } ?: "N/A",
                    subValue = if (!res.habitableZoneEvaluated) "HZ: N/A" else if (res.isHabitableZone) "🌱 Zonă Locuibilă" else "În afara HZ",
                    valueColor = if (res.isHabitableZone) Color(0xFF00E5FF) else Color(0xFFFFD600),
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricItem(
                    label = "SEMIAXA MARE (a)",
                    value = res.derivedSemiMajorAxisAu?.let { "${String.format(Locale.US, "%.4f", it)} AU" } ?: "N/A",
                    subValue = res.star.massSun?.let { "M* = ${String.format(Locale.US, "%.2f", it)} M☉" } ?: "M* = N/A",
                    valueColor = TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                MetricItem(
                    label = "SIMETRIE PROFIL",
                    value = if (res.oddEvenTransitDeltaSigma.isFinite()) "Δσ = ${String.format(Locale.US, "%.2f", res.oddEvenTransitDeltaSigma)}σ" else "N/A",
                    subValue = if (res.secondaryEclipseTested && res.secondaryEclipseDepthPpm.isFinite()) "Sec. Eclipse: ${res.secondaryEclipseDepthPpm.toInt()} ppm" else "Sec. Eclipse: N/A",
                    valueColor = if (!res.oddEvenTransitDeltaSigma.isFinite()) TextPrimary else if (res.oddEvenTransitDeltaSigma < 3.0) Color(0xFF00E676) else Color(0xFFFF1744),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun PlanetaryInteriorPhysicsCard(res: XilonDetectionResult) {
    val comp = res.compositionClass
    val compColor = comp?.let { Color(it.colorHex) } ?: AccentPurple

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, compColor.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "FIZICA INTERIORULUI PLANETAR (CHEN & KIPPING 2017)",
                color = compColor,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp
            )
            if (comp != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "${comp.label} • ${comp.description}",
                    color = TextPrimary,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricItem(
                    label = "MASĂ ESTIMATĂ (Mp)",
                    value = res.derivedPlanetMassEarth?.let { "${String.format(Locale.US, "%.2f", it)} M⊕" } ?: "--",
                    subValue = "Relație M-R probabilistică",
                    valueColor = compColor,
                    modifier = Modifier.weight(1f)
                )
                MetricItem(
                    label = "DENSITATE MEDIE (ρ)",
                    value = res.planetDensityGcm3?.let { "${String.format(Locale.US, "%.2f", it)} g/cm³" } ?: "--",
                    subValue = "Pământ = 5.51 g/cm³",
                    valueColor = AccentCyan,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricItem(
                    label = "GRAVITAȚIE LA SUPRAFAȚĂ",
                    value = res.surfaceGravityEarthG?.let { "${String.format(Locale.US, "%.2f", it)} g⊕" } ?: "--",
                    subValue = res.surfaceGravityEarthG?.let { "${String.format(Locale.US, "%.1f", it * 9.80665)} m/s²" } ?: "",
                    valueColor = Color(0xFF00E676),
                    modifier = Modifier.weight(1f)
                )
                MetricItem(
                    label = "VITEZĂ DE EVADARE",
                    value = res.escapeVelocityKms?.let { "${String.format(Locale.US, "%.1f", it)} km/s" } ?: "--",
                    subValue = "Pământ = 11.19 km/s",
                    valueColor = Color(0xFFFFD600),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
fun AstrometryAndLiteratureCard(res: XilonDetectionResult) {
    val context = LocalContext.current
    val ast = res.astrometry
    val ra = ast?.raDeg ?: res.star.ra
    val dec = ast?.decDeg ?: res.star.dec
    val hasValidCoords = (ast?.hasValidCoordinates == true) ||
        (ra != null && dec != null && ra.isFinite() && dec.isFinite() && ra in 0.0..360.0 && dec in -90.0..90.0)
    val cleanTic = res.star.ticId

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "ASTROMETRIE ICRS J2000 & VERIFICARE LITERATURĂ",
                color = AccentCyan,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            if (hasValidCoords && ra != null && dec != null) {
                Text(
                    "RA: ${String.format(Locale.US, "%.5f°", ra)} (${ast?.formattedRaSexagesimal ?: "--"}) • Dec: ${String.format(Locale.US, "%.5f°", dec)} (${ast?.formattedDecSexagesimal ?: "--"})",
                    color = TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
                if (ast != null) {
                    Text(
                        "Constelație: ${ast.constellation} • Galactic (l=${ast.galactic.lFormatted}, b=${ast.galactic.bFormatted}) • ${ast.timeScale}: ${String.format(Locale.US, "%.4f", ast.bjdTdbCurrent)}",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }
            } else {
                Text(
                    "Coordonate ICRS (RA/Dec): N/A (indisponibile în cataloagele interogate pentru TIC $cleanTic)",
                    color = TextSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val links = listOf(
                    "ExoFOP" to (ast?.exofopUrl ?: "https://exofop.ipac.caltech.edu/tess/target.php?id=$cleanTic"),
                    "SIMBAD" to (ast?.simbadUrl ?: "https://simbad.cds.unistra.fr/simbad/sim-id?Ident=TIC+$cleanTic"),
                    "NASA ADS" to (ast?.nasaAdsUrl ?: "https://ui.adsabs.harvard.edu/search/q=TIC%20$cleanTic"),
                    "arXiv" to (ast?.arxivUrl ?: "https://arxiv.org/search/?query=TIC+$cleanTic&searchtype=all")
                )
                links.forEach { (label, url) ->
                    OutlinedButton(
                        onClick = {
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
                            } catch (_: Exception) {
                            }
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.6f)),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(label, color = AccentCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val extraLinks = listOf(
                    "MAST" to (ast?.mastPortalUrl ?: "https://mast.stsci.edu/portal/Mashup/Clients/Mast/Portal.html?searchQuery=TIC+$cleanTic"),
                    "VizieR" to (ast?.vizierUrl ?: "https://vizier.cds.unistra.fr/viz-bin/VizieR?-c=TIC+$cleanTic"),
                    "Aladin" to (ast?.aladinUrl ?: "https://aladin.cds.unistra.fr/AladinLite/?target=TIC+$cleanTic"),
                    "Archive" to (ast?.nasaArchiveUrl ?: "https://exoplanetarchive.ipac.caltech.edu/overview/TIC%20$cleanTic")
                )
                extraLinks.forEach { (label, url) ->
                    OutlinedButton(
                        onClick = {
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
                            } catch (_: Exception) {
                            }
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                        border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(label, color = AccentGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun PipelineAuditCard(res: XilonDetectionResult) {
    var expanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "TELEMETRIE PIPELINE & JURNAL DE AUDIT (${res.analysisLog.size} PAȘI)",
                    color = TextSecondary,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 11.sp
                )
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = TextSecondary
                )
            }

            val logsToShow = if (expanded) res.analysisLog else res.analysisLog.take(4)
            Spacer(modifier = Modifier.height(8.dp))
            logsToShow.forEach { line ->
                Text(
                    "• $line",
                    color = TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
fun MetricItem(
    label: String,
    value: String,
    subValue: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = DarkBackground,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(label, color = TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                value,
                color = valueColor,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp
            )
            if (subValue.isNotBlank()) {
                Text(subValue, color = TextSecondary, fontSize = 10.sp)
            }
        }
    }
}

private fun formatAiMarkdown(
    raw: String,
    headingColor: Color = AccentCyan,
    boldColor: Color = Color.White
): AnnotatedString = buildAnnotatedString {
    val lines = raw.replace("\r\n", "\n").lines()
    lines.forEachIndexed { idx, originalLine ->
        val trimmed = originalLine.trimStart()
        val isHeading = trimmed.startsWith("#") ||
            Regex("^\\d+\\.\\s+[A-ZĂÂÎȘȚ]{3,}.*").matches(trimmed)

        val cleanedLine = when {
            trimmed.startsWith("### ") -> trimmed.removePrefix("### ")
            trimmed.startsWith("## ") -> trimmed.removePrefix("## ")
            trimmed.startsWith("# ") -> trimmed.removePrefix("# ")
            trimmed.startsWith("- ") -> "• " + trimmed.removePrefix("- ")
            trimmed.startsWith("* ") && !trimmed.startsWith("**") -> "• " + trimmed.removePrefix("* ")
            else -> originalLine
        }

        if (isHeading) {
            withStyle(
                SpanStyle(
                    color = headingColor,
                    fontWeight = FontWeight.ExtraBold
                )
            ) {
                append(cleanedLine.replace("**", ""))
            }
        } else {
            // Render inline **bold** segments cleanly
            val parts = cleanedLine.split("**")
            parts.forEachIndexed { partIdx, part ->
                if (partIdx % 2 == 1) {
                    withStyle(SpanStyle(color = boldColor, fontWeight = FontWeight.Bold)) {
                        append(part)
                    }
                } else {
                    append(part)
                }
            }
        }

        if (idx < lines.lastIndex) {
            append("\n")
        }
    }
}

private fun copyTextToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, trNow("Text copiat în Clipboard!"), Toast.LENGTH_SHORT).show()
}

@Composable
fun AiEvaluationCard(
    res: XilonDetectionResult,
    analysis: AiAnalysisResult?,
    isLoading: Boolean,
    onReAnalyze: () -> Unit,
    onConfigureModel: () -> Unit,
    onExpandFullscreen: () -> Unit = {}
) {
    val context = LocalContext.current

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0E1B2E)),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, AccentPurple)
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
                    Icon(
                        Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = AccentPurple,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            "EVALUARE ASTROFIZICĂ GROQ / MISTRAL",
                            color = AccentPurple,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp
                        )
                        Text(
                            analysis?.modelName ?: "Groq / Mistral Neural Astrophysicist",
                            color = TextSecondary,
                            fontSize = 10.sp
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                    if (analysis != null) {
                        IconButton(
                            onClick = {
                                copyTextToClipboard(
                                    context,
                                    "Evaluare TIC ${res.star.ticId}",
                                    analysis.analysisDossier
                                )
                            }
                        ) {
                            Icon(
                                Icons.Default.ContentCopy,
                                contentDescription = tr("Copiază evaluarea"),
                                tint = TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(
                            onClick = onExpandFullscreen
                        ) {
                            Icon(
                                Icons.Default.OpenInFull,
                                contentDescription = tr("Citește pe ecran complet"),
                                tint = AccentCyan,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    IconButton(onClick = onConfigureModel) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = tr("Model AI"),
                            tint = AccentCyan,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(onClick = onReAnalyze) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = tr("Reanalizează"),
                            tint = AccentPurple,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (isLoading) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(vertical = 8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = AccentPurple,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        "Groq / Mistral AI sintetizează dosarul fotometric pentru TIC ${res.star.ticId}...",
                        color = TextPrimary,
                        fontSize = 12.sp
                    )
                }
            } else if (analysis != null) {
                val formattedDossier = remember(analysis.analysisDossier) {
                    formatAiMarkdown(
                        raw = analysis.analysisDossier,
                        headingColor = AccentCyan,
                        boldColor = Color.White
                    )
                }
                Surface(
                    color = Color(0xFF09111E),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFF1E293B)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SelectionContainer {
                        Text(
                            text = formattedDossier,
                            color = TextPrimary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onExpandFullscreen,
                        border = BorderStroke(1.dp, AccentPurple.copy(alpha = 0.7f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Default.OpenInFull,
                            contentDescription = null,
                            tint = AccentPurple,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            "Citește Ecran Complet",
                            color = AccentPurple,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            copyTextToClipboard(
                                context,
                                "Evaluare TIC ${res.star.ticId}",
                                analysis.analysisDossier
                            )
                        },
                        border = BorderStroke(1.dp, DarkBorder),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            Icons.Default.ContentCopy,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copiază", color = TextPrimary, fontSize = 11.sp)
                    }
                }
            } else {
                Text(
                    "Apasă butonul de reîmprospătare pentru a genera interpretarea astrofizică completă.",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
fun AiAstrophysicistChatCard(
    res: XilonDetectionResult,
    messages: List<XilonAiChatMessage>,
    isResponding: Boolean,
    onSendMessage: (String) -> Unit,
    onExpandFullscreen: () -> Unit
) {
    val context = LocalContext.current
    var input by remember { mutableStateOf("") }
    val scrollState = rememberScrollState()

    LaunchedEffect(messages.size, isResponding) {
        if (messages.isNotEmpty()) {
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            "DIALOG ASTROFIZIC (TIC ${res.star.ticId})",
                            color = AccentCyan,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp
                        )
                        Surface(
                            color = AccentCyan.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                "${messages.size} mesaje",
                                color = AccentCyan,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        "Derulează mai jos sau deschide pe ecran complet pentru întreaga conversație",
                        color = TextSecondary,
                        fontSize = 10.sp
                    )
                }
                FilledTonalButton(
                    onClick = onExpandFullscreen,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = AccentCyan.copy(alpha = 0.18f),
                        contentColor = AccentCyan
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(
                        Icons.Default.OpenInFull,
                        contentDescription = tr("Deschide conversația completă"),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Complet", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (messages.isEmpty()) {
                Surface(
                    color = Color(0xFF0A111F),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, DarkBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "Pune o întrebare despre parametrii fizici ai TIC ${res.star.ticId} sau alege un subiect rapid:",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                        val quickPrompts = listOf(
                            "Ce fel de atmosferă poate susține acest candidat?",
                            "Care este prioritatea de follow-up JWST / RV?",
                            "Există semne de binar eclipsant sau fals pozitiv?"
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            quickPrompts.forEach { q ->
                                AssistChip(
                                    onClick = { onSendMessage(q) },
                                    label = { Text(q, color = AccentCyan, fontSize = 11.sp) },
                                    border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.45f))
                                )
                            }
                        }
                    }
                }
            } else {
                // Show ALL messages inside an auto-scrolling viewport (no .takeLast(4) truncation!)
                Surface(
                    color = Color(0xFF070C16),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFF1E293B)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 380.dp)
                            .verticalScroll(scrollState)
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        messages.forEach { msg ->
                            AiChatMessageBubble(
                                msg = msg,
                                onCopy = {
                                    copyTextToClipboard(context, msg.sender, msg.text)
                                }
                            )
                        }
                    }
                }
            }

            if (isResponding) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        color = AccentPurple,
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "Groq / Mistral formulează răspunsul astrofizic...",
                        color = AccentPurple,
                        fontSize = 11.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text(
                            "Întreabă despre atmosferă, habitabilitate, JWST...",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    },
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AccentCyan,
                        unfocusedBorderColor = DarkBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedContainerColor = DarkBackground,
                        unfocusedContainerColor = DarkBackground,
                        cursorColor = AccentCyan
                    ),
                    shape = RoundedCornerShape(10.dp)
                )
                FilledIconButton(
                    onClick = {
                        if (input.isNotBlank() && !isResponding) {
                            onSendMessage(input.trim())
                            input = ""
                        }
                    },
                    enabled = input.isNotBlank() && !isResponding,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = AccentCyan,
                        contentColor = Color.Black,
                        disabledContainerColor = Color(0xFF1E293B),
                        disabledContentColor = TextSecondary
                    ),
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = tr("Trimite"))
                }
            }
        }
    }
}

@Composable
private fun AiChatMessageBubble(
    msg: XilonAiChatMessage,
    onCopy: () -> Unit
) {
    val formatted = remember(msg.text) {
        formatAiMarkdown(
            raw = msg.text,
            headingColor = if (msg.isUser) AccentCyan else AccentPurple,
            boldColor = Color.White
        )
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = if (msg.isUser) AccentCyan.copy(alpha = 0.14f) else Color(0xFF111A2B),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            1.dp,
            if (msg.isUser) AccentCyan.copy(alpha = 0.65f) else Color(0xFF23324A)
        )
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    msg.sender,
                    color = if (msg.isUser) AccentCyan else AccentPurple,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
                IconButton(
                    onClick = onCopy
                ) {
                    Icon(
                        Icons.Default.ContentCopy,
                        contentDescription = tr("Copiază mesajul"),
                        tint = TextSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            SelectionContainer {
                Text(
                    text = formatted,
                    color = TextPrimary,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            }
        }
    }
}

@Composable
fun AiFullscreenChatDialog(
    res: XilonDetectionResult,
    messages: List<XilonAiChatMessage>,
    isResponding: Boolean,
    onSendMessage: (String) -> Unit,
    onDismiss: () -> Unit,
    analysis: AiAnalysisResult? = null,
    isAnalyzing: Boolean = false,
    initialTab: Int = 0,
    onReAnalyze: () -> Unit = {}
) {
    val context = LocalContext.current
    var input by remember { mutableStateOf("") }
    var activeTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, isResponding, activeTab) {
        if (activeTab == 0 && messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBackground)
                .systemBarsPadding()
                .imePadding(),
            color = DarkBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "XILON AI • TIC ${res.star.ticId}",
                            color = AccentCyan,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                        Text(
                            analysis?.modelName ?: "Groq / Mistral Astrofizician AI",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = tr("Închide"),
                            tint = TextPrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Segmented tabs: Conversation vs Full Astrophysical Evaluation Dossier
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val chatSelected = activeTab == 0
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { activeTab = 0 },
                        color = if (chatSelected) AccentCyan.copy(alpha = 0.2f) else DarkSurface,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (chatSelected) AccentCyan else DarkBorder)
                    ) {
                        Text(
                            "Conversație (${messages.size})",
                            color = if (chatSelected) AccentCyan else TextSecondary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 10.dp)
                        )
                    }

                    val evalSelected = activeTab == 1
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { activeTab = 1 },
                        color = if (evalSelected) AccentPurple.copy(alpha = 0.2f) else DarkSurface,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (evalSelected) AccentPurple else DarkBorder)
                    ) {
                        Text(
                            "Evaluare Astrofizică",
                            color = if (evalSelected) AccentPurple else TextSecondary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 10.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (activeTab == 1) {
                    // Fullscreen Evaluation Dossier Reader
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        if (isAnalyzing) {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(color = AccentPurple)
                                Text(
                                    "Groq / Mistral generează evaluarea completă...",
                                    color = TextPrimary,
                                    fontSize = 13.sp
                                )
                            }
                        } else if (analysis != null) {
                            val formattedDossier = remember(analysis.analysisDossier) {
                                formatAiMarkdown(
                                    raw = analysis.analysisDossier,
                                    headingColor = AccentCyan,
                                    boldColor = Color.White
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    color = Color(0xFF0E1B2E),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, AccentPurple.copy(alpha = 0.6f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    SelectionContainer {
                                        Text(
                                            text = formattedDossier,
                                            color = TextPrimary,
                                            fontSize = 14.sp,
                                            lineHeight = 21.sp,
                                            modifier = Modifier.padding(14.dp)
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            copyTextToClipboard(
                                                context,
                                                "Evaluare TIC ${res.star.ticId}",
                                                analysis.analysisDossier
                                            )
                                        },
                                        modifier = Modifier.weight(1f),
                                        border = BorderStroke(1.dp, AccentCyan)
                                    ) {
                                        Icon(
                                            Icons.Default.ContentCopy,
                                            contentDescription = null,
                                            tint = AccentCyan,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Copiază Dosarul", color = AccentCyan, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = onReAnalyze,
                                        border = BorderStroke(1.dp, AccentPurple)
                                    ) {
                                        Icon(
                                            Icons.Default.Refresh,
                                            contentDescription = null,
                                            tint = AccentPurple,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Reanalizează", color = AccentPurple, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                            }
                        } else {
                            Column(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    "Nu există încă o evaluare generată pentru TIC ${res.star.ticId}.",
                                    color = TextSecondary,
                                    fontSize = 13.sp
                                )
                                Button(
                                    onClick = onReAnalyze,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = AccentPurple,
                                        contentColor = Color.White
                                    )
                                ) {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Generează Evaluare Groq/Mistral")
                                }
                            }
                        }
                    }
                } else {
                    // Fullscreen Conversation List
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 4.dp)
                    ) {
                        if (messages.isEmpty()) {
                            item {
                                Surface(
                                    color = DarkSurface,
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, DarkBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            "Începe dialogul cu astrofizicianul Groq / Mistral pentru TIC ${res.star.ticId}.",
                                            color = TextPrimary,
                                            fontSize = 13.sp
                                        )
                                        listOf(
                                            "Analizează riscul ca semnalul să fie o binară eclipsantă.",
                                            "Ce observații de follow-up (RV / JWST) recomanzi?",
                                            "Care este temperatura de echilibru și potențialul de habitabilitate?"
                                        ).forEach { prompt ->
                                            OutlinedButton(
                                                onClick = { onSendMessage(prompt) },
                                                border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.5f)),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(prompt, color = AccentCyan, fontSize = 12.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            items(messages) { msg ->
                                AiChatMessageBubble(
                                    msg = msg,
                                    onCopy = {
                                        copyTextToClipboard(context, msg.sender, msg.text)
                                    }
                                )
                            }
                        }
                    }

                    if (isResponding) {
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = AccentPurple,
                            trackColor = DarkSurface
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            modifier = Modifier.weight(1f),
                            placeholder = {
                                Text(
                                    "Scrie o întrebare astrofizică...",
                                    color = TextSecondary,
                                    fontSize = 13.sp
                                )
                            },
                            maxLines = 4,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AccentCyan,
                                unfocusedBorderColor = DarkBorder,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                                focusedContainerColor = DarkSurface,
                                unfocusedContainerColor = DarkSurface,
                                cursorColor = AccentCyan
                            ),
                            shape = RoundedCornerShape(10.dp)
                        )
                        FilledIconButton(
                            onClick = {
                                if (input.isNotBlank() && !isResponding) {
                                    onSendMessage(input.trim())
                                    input = ""
                                }
                            },
                            enabled = input.isNotBlank() && !isResponding,
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = AccentCyan,
                                contentColor = Color.Black,
                                disabledContainerColor = Color(0xFF1E293B),
                                disabledContentColor = TextSecondary
                            ),
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = tr("Trimite"))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AiModelConfigDialog(
    isGroqConfigured: Boolean,
    isMistralConfigured: Boolean,
    isNasaConfigured: Boolean = false,
    activeModelId: String,
    availableModels: List<AiModelSpec>,
    onSelectModel: (String) -> Unit,
    onOpenApiKeysSettings: () -> Unit = {},
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = {
            Text(
                "MODELE AI & CHEI API (GROQ / MISTRAL / NASA)",
                color = AccentCyan,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = Color(0xFF0A1F18),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "✅ Free AI (Pollinations): Activ fără cheie\n" +
                            (if (isGroqConfigured) "✅ Groq: Cheie personală" else "⚠️ Groq: Fără cheie") +
                            " • " +
                            (if (isMistralConfigured) "✅ Mistral: Cheie personală" else "⚠️ Mistral: Fără cheie") +
                            "\n" +
                            (if (isNasaConfigured) "✅ NASA Open API: Cheie personală activă" else "⚠️ NASA Open API: Neconfigurată (adaugă cheia ta în Setări)"),
                        color = TextPrimary,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                Button(
                    onClick = onOpenApiKeysSettings,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentAmber,
                        contentColor = Color.Black
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("xilon_open_api_keys_settings_button")
                ) {
                    Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("CONFIGUREAZĂ CHEILE MELE API (GROQ / MISTRAL / NASA)", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }

                Text(
                    "Selectează modelul preferat (cu failover automat și descoperire live /v1/models):",
                    color = AccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp
                )
                availableModels.forEach { spec ->
                    val isSel = spec.id == activeModelId
                    val statusLabel = when (spec.provider) {
                        AiProvider.POLLINATIONS -> "Gratuit • Fără API key"
                        AiProvider.GROQ -> if (isGroqConfigured) "Groq • Cheie personală activă" else "Adaugă cheia ta Groq în Setări"
                        AiProvider.MISTRAL -> if (isMistralConfigured) "Mistral • Cheie personală activă" else "Adaugă cheia ta Mistral în Setări"
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectModel(spec.id) },
                        color = if (isSel) AccentGreen.copy(alpha = 0.2f) else DarkBackground,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(
                            1.dp,
                            when {
                                isSel -> AccentGreen
                                spec.provider == AiProvider.POLLINATIONS -> AccentCyan.copy(alpha = 0.45f)
                                else -> DarkBorder
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    spec.displayLabel,
                                    color = if (isSel) AccentGreen else TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                                Text(
                                    "${spec.apiModelName} • $statusLabel",
                                    color = if (spec.provider == AiProvider.POLLINATIONS) AccentCyan else TextSecondary,
                                    fontSize = 10.sp
                                )
                            }
                            if (isSel) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = AccentGreen, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black)
            ) {
                Text("GATA", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
fun SynthesisSparkEngineCard(
    report: SparkExecutionReport?,
    isRunning: Boolean,
    failed: Boolean,
    hasFullSeries: Boolean,
    onRunSpark: () -> Unit
) {
    val strings = photometryResources()
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Color(0xFFFF9100).copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "⚡ SYNTHESIS SPARK • LOCAL",
                        color = Color(0xFFFF9100),
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp
                    )
                    Text(
                        strings.getString(R.string.spark_scope),
                        color = TextSecondary,
                        fontSize = 10.sp
                    )
                }

                Button(
                    onClick = onRunSpark,
                    enabled = !isRunning && hasFullSeries,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFFF9100),
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        strings.getString(if (isRunning) R.string.spark_running else R.string.spark_start),
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 11.sp
                    )
                }
            }

            val note = when {
                failed -> R.string.spark_error
                !hasFullSeries -> R.string.spark_no_input
                report != null && report.box == null ->
                    R.string.spark_no_measurement
                else -> null
            }
            if (note != null) Text(strings.getString(note), color = TextSecondary, fontSize = 11.sp)
            val box = report?.box
            if (report != null && box != null) {
                if (report.provenance == null) {
                    Text(strings.getString(R.string.spark_source_unavailable), color = TextSecondary, fontSize = 11.sp)
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricItem(
                        label = strings.getString(R.string.spark_cadences),
                        value = report.totalCadences.toString(),
                        subValue = "${report.throughputCadencesPerSec.toInt()} cad/s • ${report.executionDurationMs} ms",
                        valueColor = Color(0xFFFF9100), modifier = Modifier.weight(1f)
                    )
                    MetricItem(
                        label = strings.getString(R.string.spark_duration_bands),
                        value = report.durationBandsEvaluated.toString(),
                        subValue = strings.getString(R.string.spark_empirical_snr, box.empiricalSignalToNoise),
                        valueColor = AccentCyan, modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
fun DossierExportActionRow(
    res: XilonDetectionResult,
    isSaved: Boolean,
    onSaveRoom: () -> Unit,
    onExportDossier: () -> Unit,
    onExportCtoi: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = onSaveRoom,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = AccentGreen,
                contentColor = Color.Black
            ),
            shape = RoundedCornerShape(8.dp)
        ) {
            Icon(Icons.Default.Save, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                if (isSaved) "ACTUALIZEAZĂ ÎN ARHIVA ROOM DB" else "SALVEAZĂ ÎN ARHIVA ROOM DB",
                fontWeight = FontWeight.ExtraBold
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onExportDossier,
                modifier = Modifier.weight(1f),
                border = BorderStroke(1.dp, AccentCyan),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("EXPORT DOSSIER", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
            OutlinedButton(
                onClick = onExportCtoi,
                modifier = Modifier.weight(1f),
                border = BorderStroke(1.dp, AccentPurple),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("FORMAT NASA ExoFOP", color = AccentPurple, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            }
        }
    }
}

@Composable
fun ExoFopExportPreviewDialog(
    title: String,
    content: String,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = {
            Text(title, color = AccentCyan, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
        },
        text = {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                color = DarkBackground,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, DarkBorder)
            ) {
                Column(
                    modifier = Modifier
                        .padding(10.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        content,
                        color = TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onCopy) {
                    Text("COPIAZĂ", color = AccentCyan)
                }
                Button(
                    onClick = onShare,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentCyan, contentColor = Color.Black)
                ) {
                    Text("SHARE", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("ÎNCHIDE", color = TextSecondary)
            }
        }
    )
}

@Composable
fun Trl9FlightReadinessDialog(
    dossier: FlightReadinessDossier?,
    isRunning: Boolean,
    onRunSuite: () -> Unit,
    onExportMarkdown: () -> Unit,
    onExportJson: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = {
            Text(
                "🛰️ SUITĂ VERIFICARE & VALIDARE ASTROFIZICĂ (V&V)",
                color = Color(0xFF00E676),
                fontWeight = FontWeight.ExtraBold,
                fontSize = 14.sp
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isRunning) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color(0xFF00E676))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Se rulează verificările locale pe exoplanete de referință din arhiva NASA...", color = TextPrimary, fontSize = 12.sp)
                    }
                } else if (dossier != null) {
                    Text(
                        "Benchmark-uri trecute: ${dossier.passedBenchmarksCount}/${dossier.totalBenchmarksCount} • Rată Promovare: ${String.format(Locale.US, "%.1f%%", dossier.qualificationRatePercent)}",
                        color = Color(0xFF00E676),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    Text(
                        "Eroare medie: ${String.format(Locale.US, "%.3f%%", dossier.averageErrorPercent)}",
                        color = TextSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )
                    Text("Rezultate locale, fără certificare de misiune.", color = TextSecondary, fontSize = 11.sp)
                    dossier.benchmarkResults.forEach { bm ->
                        Surface(
                            color = DarkBackground,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, if (bm.isFlightQualified) Color(0xFF00E676) else Color(0xFFFFB300))
                        ) {
                            Column(modifier = Modifier.padding(8.dp)) {
                                Text(
                                    "${bm.planet.name} (${bm.planet.targetId})",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                                Text(
                                    bm.formatSummary(),
                                    color = TextSecondary,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                } else {
                    Text("Apasă RUN SUITE pentru a valida motorul fizic Xilon.", color = TextSecondary, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = onRunSuite) {
                    Text("RE-RUN", color = AccentCyan, fontSize = 11.sp)
                }
                OutlinedButton(onClick = onExportMarkdown) {
                    Text("MD", color = AccentGreen, fontSize = 11.sp)
                }
                Button(
                    onClick = onExportJson,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E676), contentColor = Color.Black)
                ) {
                    Text("JSON", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("ÎNCHIDE", color = TextSecondary)
            }
        }
    )
}

fun binPhotometry(points: List<MastPhotometryPoint>, numBins: Int): List<MastPhotometryPoint> {
    val valid = points.filter { it.phase.isFinite() && it.detrendedFlux.isFinite() }
    if (valid.isEmpty() || numBins <= 0) return valid
    val sorted = valid.sortedBy { it.phase }
    val minPhase = sorted.first().phase
    val maxPhase = sorted.last().phase
    val span = maxPhase - minPhase
    if (span <= 0.0) {
        val avgFlux = sorted.map { it.detrendedFlux }.average()
        val avgModel = sorted.mapNotNull { it.modelFlux?.takeIf { m -> m.isFinite() } }.takeIf { it.isNotEmpty() }?.average()
        return listOf(
            MastPhotometryPoint(
                phase = minPhase,
                detrendedFlux = avgFlux,
                modelFlux = avgModel,
                binCount = sorted.size,
                isBinnedVisualAggregate = true
            )
        )
    }
    val step = span / numBins

    // SYN-375 & SYN-376: Half-open intervals [low, high) with final bin inclusive [low, maxPhase]
    // so boundary points are assigned to exactly one bin, while retaining binCount and visual aggregate provenance.
    val result = mutableListOf<MastPhotometryPoint>()
    for (b in 0 until numBins) {
        val low = minPhase + b * step
        val high = if (b == numBins - 1) maxPhase else minPhase + (b + 1) * step
        val slice = if (b == numBins - 1) {
            sorted.filter { it.phase >= low && it.phase <= high }
        } else {
            sorted.filter { it.phase >= low && it.phase < high }
        }
        if (slice.isNotEmpty()) {
            val avgPhase = slice.map { it.phase }.average()
            val avgFlux = slice.map { it.detrendedFlux }.average()
            val avgModel = slice.mapNotNull { it.modelFlux?.takeIf { m -> m.isFinite() } }.takeIf { it.isNotEmpty() }?.average()
            result.add(
                MastPhotometryPoint(
                    phase = avgPhase,
                    detrendedFlux = avgFlux,
                    modelFlux = avgModel,
                    binCount = slice.size,
                    isBinnedVisualAggregate = true
                )
            )
        }
    }
    return result
}

fun buildDiscoveryDossierText(
    res: XilonDetectionResult,
    aiAnalysis: AiAnalysisResult?
): String = buildString {
    appendLine("====================================================")
    appendLine("SYNTHESIS XILON AUTONOMOUS EXOPLANET DISCOVERY DOSSIER")
    appendLine("====================================================")
    appendLine("Target Star       : TIC ${res.star.ticId}")
    appendLine("Canonical Name    : ${res.archivalCrossMatch.canonicalName}")
    appendLine("Observation Sector: ${res.sector}")
    appendLine("Verdict           : ${res.verdict.label} (${res.verdictTitle})")
    appendLine("----------------------------------------------------")
    appendLine("ORBITAL & TRANSIT PARAMETERS:")
    appendLine("• Orbital Period  : ${String.format(Locale.US, "%.5f", res.orbitalPeriodDays)} days")
    appendLine("• Transit Depth   : ${String.format(Locale.US, "%.1f", res.transitDepthPpm)} ppm")
    appendLine("• Transit Duration: ${String.format(Locale.US, "%.3f", res.transitDurationHours)} hours")
    appendLine("• Transit SNR     : ${String.format(Locale.US, "%.2f", res.signalToNoiseRatio)} sigma")
    appendLine("• Profile Asymm.  : ${res.oddEvenTransitDeltaSigma.takeIf { it.isFinite() }?.let { String.format(Locale.US, "%.2f sigma", it) } ?: "N/A"} (ingress/egress)")
    appendLine("----------------------------------------------------")
    appendLine("DERIVED PLANETARY & STELLAR PROPERTIES:")
    appendLine("• Planet Radius   : ${res.derivedPlanetRadiusEarth?.let { String.format(Locale.US, "%.2f R_Earth", it) } ?: "N/A"}")
    appendLine("• Planet Mass     : ${res.derivedPlanetMassEarth?.let { String.format(Locale.US, "%.2f M_Earth", it) } ?: "N/A"}")
    appendLine("• Equilibrium Temp: ${res.derivedEquilibriumTempK?.let { String.format(Locale.US, "%.0f K", it) } ?: "N/A"}")
    appendLine("• Habitable Zone  : ${if (!res.habitableZoneEvaluated) "N/A" else if (res.isHabitableZone) "YES" else "NO"}")
    appendLine("• Stellar Teff    : ${res.star.teff?.let { "${it.toInt()} K" } ?: "N/A"}")
    appendLine("• Stellar Radius  : ${res.star.radiusSun?.let { String.format(Locale.US, "%.3f R_Sun", it) } ?: "N/A"}")
    if (aiAnalysis != null) {
        appendLine("----------------------------------------------------")
        appendLine("AI ASTROPHYSICAL EVALUATION (${aiAnalysis.modelName}):")
        appendLine(aiAnalysis.analysisDossier)
    }
}

fun buildNasaExoFopCtoiText(
    res: XilonDetectionResult,
    aiAnalysis: AiAnalysisResult?
): String = buildString {
    val validAstrometry = res.astrometry?.takeIf { it.hasValidCoordinates }
    val raStr = (validAstrometry?.raDeg ?: res.star.ra?.takeIf { it.isFinite() && it >= 0.0 && it < 360.0 && (it != 0.0 || (res.star.dec ?: 0.0) != 0.0) })
        ?.let { String.format(Locale.US, "%.6f", it) } ?: "N/A"
    val decStr = (validAstrometry?.decDeg ?: res.star.dec?.takeIf { it.isFinite() && it in -90.0..90.0 && (it != 0.0 || (res.star.ra ?: 0.0) != 0.0) })
        ?.let { String.format(Locale.US, "%.6f", it) } ?: "N/A"
    // Phase-folded MAST DV curves do not provide an absolute mid-transit epoch T0; never substitute current clock time
    val epochStr = "N/A"
    val radStr = res.derivedPlanetRadiusEarth?.takeIf { it > 0.0 }
        ?.let { String.format(Locale.US, "%.2f", it) } ?: "N/A"
    val periodStr = if (res.orbitalPeriodDays.isFinite() && res.orbitalPeriodDays > 0.0) String.format(Locale.US, "%.5f", res.orbitalPeriodDays) else "N/A"
    val durStr = if (res.transitDurationHours.isFinite() && res.transitDurationHours > 0.0) String.format(Locale.US, "%.3f", res.transitDurationHours) else "N/A"
    appendLine("# INTERNAL RESEARCH TABLE — NOT FOR CTOI SUBMISSION")
    appendLine("# SYNTHESIS internal format; ExoFOP schema and submission eligibility not certified")
    appendLine("TIC_ID|RA_DEG|DEC_DEG|SECTOR|EPOCH_BJD|PERIOD_D|DURATION_H|DEPTH_PPM|PLANET_RAD_RE|SNR_SIGMA|INTERNAL_VERDICT|SUBMISSION_READY|NOTES")
    appendLine(
        listOf(
            res.star.ticId,
            raStr,
            decStr,
            res.sector.ifBlank { "N/A" },
            epochStr,
            periodStr,
            durStr,
            String.format(Locale.US, "%.1f", res.transitDepthPpm),
            radStr,
            String.format(Locale.US, "%.2f", res.signalToNoiseRatio),
            res.verdict.name,
            "FALSE",
            res.verdictSummary.replace(Regex("[\\r\\n|]"), " ").take(180)
        ).joinToString("|")
    )
}
