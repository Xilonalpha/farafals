package com.synthesis.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synthesis.domain.model.exoplanet.*
import com.synthesis.ui.components.exoplanet.PeriodicTransitAnalysisCard
import com.synthesis.ui.components.exoplanet.RechartsLightCurveSampleView
import com.synthesis.ui.theme.*
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun TelescopeCameraVisionView(
    visionState: TelescopeVisionState,
    viewfinderBitmap: Bitmap?,
    onStartPipeline: (TelescopeCameraSource) -> Unit,
    onStopPipeline: () -> Unit,
    onResetPhotometry: () -> Unit,
    onSelectStarAt: (Float, Float, Boolean) -> Unit,
    onIngestFitsBytes: (ByteArray) -> Unit,
    onUpdateApertureRadii: (Float, Float, Float) -> Unit,
    onTransferToOfficialSession: () -> Unit,
    onRunPeriodicBlsScan: (Double?, Double?, Double?, Double?) -> Unit = { _, _, _, _ -> },
    onOpenFitsSummary: () -> Unit = {}
) {
    val context = LocalContext.current
    var isSelectTargetMode by remember { mutableStateOf(true) }
    var showApertureSettings by remember { mutableStateOf(false) }
    var chartMode by remember { mutableIntStateOf(0) } // 0: Canvas Nativ, 1: Recharts Interactiv

    var apertureSlider by remember { mutableFloatStateOf(visionState.apertureRadiusPix) }
    var skyInSlider by remember { mutableFloatStateOf(visionState.skyInnerRadiusPix) }
    var skyOutSlider by remember { mutableFloatStateOf(visionState.skyOuterRadiusPix) }

    // Wait for explicit user action (Camera2 stream or real FITS import) rather than auto-starting a test feed.

    // FITS file picker launcher
    val fitsPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val bytes = stream.readBytes()
                    onIngestFitsBytes(bytes)
                }
            } catch (_: Exception) {}
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. HEADER CARD: STATUS & SOURCE SELECTION
        item {
            val isCapturingLive = visionState.isRunning && visionState.hasActiveFrameSource
            val isArmed = visionState.isArmedAwaitingFrames && !visionState.hasActiveFrameSource
            val statusColor = when {
                isCapturingLive -> AccentGreen
                isArmed -> AccentAmber
                else -> TextSecondary
            }
            val borderColor = when {
                isCapturingLive -> AccentGreen
                isArmed -> AccentAmber
                else -> DarkBorder
            }
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, borderColor)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = CircleShape,
                                color = statusColor,
                                modifier = Modifier.size(10.dp)
                            ) {}
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "TELESCOPE CAMERA VISION & FITS PHOTOMETRY",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = when {
                                isCapturingLive -> AccentGreen.copy(alpha = 0.2f)
                                isArmed -> AccentAmber.copy(alpha = 0.2f)
                                else -> DarkBorder
                            }
                        ) {
                            Text(
                                when {
                                    isCapturingLive -> "${String.format(Locale.US, "%.1f", visionState.fps)} FPS"
                                    isArmed -> "PREGĂTIT (AȘTEAPTĂ CADRE)"
                                    else -> "OPRIT"
                                },
                                color = statusColor,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        "Procesează fluxul video live direct de la senzorul optic al telescopului (ocular, CMOS, stream IP Seestar/DWARF) sau cadre brute FITS pentru extragerea fotometriei de tranzit în timp real.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Source chips with horizontal scrolling
                    Text("Sursă Intrare Video / Cadre:", style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontSize = 11.sp)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TelescopeCameraSource.values().forEach { src ->
                            val isSelected = visionState.source == src
                            FilterChip(
                                selected = isSelected,
                                onClick = { onStartPipeline(src) },
                                label = {
                                    Text(
                                        when (src) {
                                            TelescopeCameraSource.PHONE_EYEPIECE_CAMERA -> "📷 Ocular / Camera2"
                                            TelescopeCameraSource.SMART_SCOPE_STREAM -> "📡 Stream IP Scope"
                                            TelescopeCameraSource.FITS_RAW_FRAMES -> "💾 Fișiere FITS"
                                        },
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = AccentCyan.copy(alpha = 0.25f),
                                    selectedLabelColor = AccentCyan
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = if (isSelected) AccentCyan else DarkBorder
                                )
                            )
                        }
                    }
                }
            }
        }

        // 2. LIVE TELESCOPE VIEWFINDER & RETICLE HUD
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.Black),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DarkBorder)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "CANVAS OPTIC LIVE (${visionState.frameWidth}x${visionState.frameHeight})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = AccentCyan
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            // Mode selector: Target vs Comparison
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (isSelectTargetMode) AccentGreen.copy(alpha = 0.25f) else Color.Transparent,
                                border = BorderStroke(1.dp, if (isSelectTargetMode) AccentGreen else DarkBorder),
                                modifier = Modifier.clickable { isSelectTargetMode = true }
                            ) {
                                Text(
                                    "Țintă (T)",
                                    color = if (isSelectTargetMode) AccentGreen else TextSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (!isSelectTargetMode) AccentCyan.copy(alpha = 0.25f) else Color.Transparent,
                                border = BorderStroke(1.dp, if (!isSelectTargetMode) AccentCyan else DarkBorder),
                                modifier = Modifier.clickable { isSelectTargetMode = false }
                            ) {
                                Text(
                                    "Comparație (C)",
                                    color = if (!isSelectTargetMode) AccentCyan else TextSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Viewfinder Box
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xFF030712))
                            .pointerInput(visionState.frameWidth, visionState.frameHeight, isSelectTargetMode) {
                                detectTapGestures { offset ->
                                    val canvasW = size.width.toFloat()
                                    val canvasH = size.height.toFloat()
                                    if (canvasW > 0 && canvasH > 0) {
                                        val frameX = (offset.x / canvasW) * visionState.frameWidth
                                        val frameY = (offset.y / canvasH) * visionState.frameHeight
                                        onSelectStarAt(frameX, frameY, isSelectTargetMode)
                                    }
                                }
                            }
                    ) {
                        // Render camera bitmap or star field
                        if (viewfinderBitmap != null && !viewfinderBitmap.isRecycled) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawImage(
                                    image = viewfinderBitmap.asImageBitmap(),
                                    dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())
                                )
                            }
                        }

                        // Astronomical HUD Overlays (Centroid apertures, annular rings, labels)
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val scaleX = size.width / visionState.frameWidth.coerceAtLeast(1)
                            val scaleY = size.height / visionState.frameHeight.coerceAtLeast(1)

                            // 1. Draw all candidate stars (small dashed circles)
                            visionState.detectedStars.forEach { star ->
                                if (!star.isTarget && !star.isComparison) {
                                    val sx = star.x * scaleX
                                    val sy = star.y * scaleY
                                    drawCircle(
                                        color = Color.Yellow.copy(alpha = 0.4f),
                                        radius = 8f,
                                        center = Offset(sx, sy),
                                        style = Stroke(width = 1f)
                                    )
                                }
                            }

                            // 2. Draw Comparison stars (blue aperture circles)
                            visionState.comparisonStars.forEachIndexed { idx, comp ->
                                val sx = comp.x * scaleX
                                val sy = comp.y * scaleY
                                val apR = visionState.apertureRadiusPix * scaleX

                                drawCircle(
                                    color = AccentCyan,
                                    radius = apR,
                                    center = Offset(sx, sy),
                                    style = Stroke(width = 1.8f)
                                )
                                // Crosshair
                                drawLine(
                                    color = AccentCyan.copy(alpha = 0.6f),
                                    start = Offset(sx - apR - 4f, sy),
                                    end = Offset(sx + apR + 4f, sy),
                                    strokeWidth = 1f
                                )
                                drawLine(
                                    color = AccentCyan.copy(alpha = 0.6f),
                                    start = Offset(sx, sy - apR - 4f),
                                    end = Offset(sx, sy + apR + 4f),
                                    strokeWidth = 1f
                                )
                            }

                            // 3. Draw Target Star (green aperture circle + sky background annular ring)
                            val target = visionState.targetStar
                            if (target != null) {
                                val tx = target.x * scaleX
                                val ty = target.y * scaleY
                                val apR = visionState.apertureRadiusPix * scaleX
                                val skyInR = visionState.skyInnerRadiusPix * scaleX
                                val skyOutR = visionState.skyOuterRadiusPix * scaleX

                                // Target aperture
                                drawCircle(
                                    color = AccentGreen,
                                    radius = apR,
                                    center = Offset(tx, ty),
                                    style = Stroke(width = 2.2f)
                                )
                                // Sky Inner ring
                                drawCircle(
                                    color = Color.Yellow.copy(alpha = 0.5f),
                                    radius = skyInR,
                                    center = Offset(tx, ty),
                                    style = Stroke(width = 1f)
                                )
                                // Sky Outer ring
                                drawCircle(
                                    color = Color.Yellow.copy(alpha = 0.5f),
                                    radius = skyOutR,
                                    center = Offset(tx, ty),
                                    style = Stroke(width = 1f)
                                )
                                // Precision target reticle
                                drawLine(
                                    color = AccentGreen,
                                    start = Offset(tx - skyOutR - 6f, ty),
                                    end = Offset(tx + skyOutR + 6f, ty),
                                    strokeWidth = 1.2f
                                )
                                drawLine(
                                    color = AccentGreen,
                                    start = Offset(tx, ty - skyOutR - 6f),
                                    end = Offset(tx, ty + skyOutR + 6f),
                                    strokeWidth = 1.2f
                                )
                            }
                        }

                        // HUD Text overlay (bottom-left)
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(8.dp)
                                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                                .padding(6.dp)
                        ) {
                            val target = visionState.targetStar
                            if (target != null) {
                                Text(
                                    "ȚINTĂ: X=${String.format(Locale.US, "%.1f", target.x)} Y=${String.format(Locale.US, "%.1f", target.y)} | FWHM=${String.format(Locale.US, "%.1f", target.fwhmPix)}px",
                                    color = AccentGreen,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "Flux Net: ${target.netFlux.toInt()} ADU | SNR: ${String.format(Locale.US, "%.1f", target.snr)}σ",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace
                                )
                            } else {
                                Text("Select a star for exploratory photometry; catalog identity is unverified.", color = AccentAmber, fontSize = 10.sp)
                            }
                            Text(
                                "Derivă Montură: ΔX=${String.format(Locale.US, "%+.2f", visionState.mountDriftTotalX)}px, ΔY=${String.format(Locale.US, "%+.2f", visionState.mountDriftTotalY)}px",
                                color = TextSecondary,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text("Vision source identity unverified; raw photometry is exploratory and cannot be attributed to the intended target.",
                        color = AccentAmber, style = MaterialTheme.typography.bodySmall)
                    Text(
                        visionState.statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }

        // 3. REAL-TIME LIVE PHOTOMETRIC LIGHT CURVE
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DarkBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                "CURBĂ DE LUMINĂ ÎN TIMP REAL (MĂSURĂTORI SENZOR)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = AccentCyan
                            )
                            Text(
                                "Flux Relativ Normalizat = F_țintă / Σ F_comparație",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                                fontSize = 10.sp
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = if (chartMode == 1) AccentCyan.copy(alpha = 0.25f) else DarkBackground,
                                border = BorderStroke(1.dp, if (chartMode == 1) AccentCyan else DarkBorder),
                                modifier = Modifier.clickable { chartMode = 1 }
                            ) {
                                Text(
                                    "🌐 Recharts",
                                    color = if (chartMode == 1) AccentCyan else TextSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = if (chartMode == 0) AccentCyan.copy(alpha = 0.25f) else DarkBackground,
                                border = BorderStroke(1.dp, if (chartMode == 0) AccentCyan else DarkBorder),
                                modifier = Modifier.clickable { chartMode = 0 }
                            ) {
                                Text(
                                    "📈 Canvas",
                                    color = if (chartMode == 0) AccentCyan else TextSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }

                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = if (visionState.isTransitDetected) AccentGreen.copy(alpha = 0.2f) else DarkBorder
                            ) {
                                Text(
                                    if (visionState.isTransitDetected) "TRANZIT DETECTAT (${String.format(Locale.US, "%.0f", visionState.measuredTransitDepthPpm)} ppm)" else "MONITORIZARE",
                                    color = if (visionState.isTransitDetected) AccentGreen else TextSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    if (chartMode == 1) {
                        RechartsLightCurveSampleView(
                            modifier = Modifier.height(300.dp),
                            samplePoints = visionState.photometrySamples
                        )
                    } else {
                        // Light Curve Chart Canvas
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp)
                                .background(Color(0xFF070B14), RoundedCornerShape(8.dp))
                                .border(1.dp, DarkBorder, RoundedCornerShape(8.dp))
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                                val samples = visionState.photometrySamples
                                val w = size.width
                                val h = size.height

                                val validSamples = samples
                                    .filter { it.normalizedFlux.isFinite() && it.normalizedFlux > 0.0 && it.timeMinutes.isFinite() }
                                    .sortedBy { it.timeMinutes }

                                // SYN-464: Dynamic autoscale so deep transits (>3% dips, e.g. 0.90) are never clipped to the same Y as 0.97
                                val (minFlux, maxFlux) = computeLightCurveYBounds(validSamples.map { it.normalizedFlux })
                                val fluxSpan = (maxFlux - minFlux).coerceAtLeast(1e-6)

                                // Draw baseline y = 1.000 line aligned to plotted [minFlux..maxFlux] scale
                                val yCenter = (((maxFlux - 1.0) / fluxSpan) * h).toFloat().coerceIn(0f, h)
                                drawLine(
                                    color = TextSecondary.copy(alpha = 0.3f),
                                    start = Offset(0f, yCenter),
                                    end = Offset(w, yCenter),
                                    strokeWidth = 1.5f
                                )

                                // Y-axis labels / ticks
                                val yBottom = h * 0.85f
                                drawLine(
                                    color = DarkBorder,
                                    start = Offset(0f, yBottom),
                                    end = Offset(w, yBottom),
                                    strokeWidth = 1f
                                )

                                if (validSamples.size >= 2) {
                                    val minTime = validSamples.first().timeMinutes
                                    val maxTime = validSamples.last().timeMinutes.coerceAtLeast(minTime + 1e-4)
                                    val dts = (1 until validSamples.size)
                                        .map { validSamples[it].timeMinutes - validSamples[it - 1].timeMinutes }
                                        .filter { it > 0.0 }
                                        .sorted()
                                    val gapThreshold = if (dts.isNotEmpty()) dts[dts.size / 2] * 3.5 else Double.POSITIVE_INFINITY

                                    // Draw transit dip line if measured
                                    if (visionState.measuredTransitDepthPpm > 0.0) {
                                        val dipFraction = visionState.measuredTransitDepthPpm / 1_000_000.0
                                        val dipY = (yCenter + ((dipFraction / fluxSpan) * h).toFloat()).coerceIn(0f, h)
                                        drawLine(
                                            color = AccentGreen.copy(alpha = 0.5f),
                                            start = Offset(0f, dipY),
                                            end = Offset(w, dipY),
                                            strokeWidth = 1f
                                        )
                                    }

                                    // Plot data points with error bars, breaking path across cadence gaps
                                    val pointPath = Path()
                                    validSamples.forEachIndexed { i, pt ->
                                        val xNorm = ((pt.timeMinutes - minTime) / (maxTime - minTime)).toFloat().coerceIn(0f, 1f)
                                        val px = xNorm * w
                                        val yNorm = computeNormalizedFluxYFraction(pt.normalizedFlux, minFlux, maxFlux)
                                        val py = yNorm * h

                                        // Error bar only when a valid finite positive uncertainty is available
                                        val errVal = pt.fluxErrorNullable ?: pt.fluxError.takeIf { it.isFinite() && it > 0.0 }
                                        if (errVal != null) {
                                            val errNorm = (errVal / fluxSpan).toFloat() * h
                                            drawLine(
                                                color = AccentCyan.copy(alpha = 0.4f),
                                                start = Offset(px, (py - errNorm).coerceIn(0f, h)),
                                                end = Offset(px, (py + errNorm).coerceIn(0f, h)),
                                                strokeWidth = 1f
                                            )
                                        }

                                        // Point circle
                                        drawCircle(
                                            color = if (pt.normalizedFlux < 0.990) AccentGreen else AccentCyan,
                                            radius = 3.5f,
                                            center = Offset(px, py)
                                        )

                                        val hasGap = i > 0 && (pt.timeMinutes - validSamples[i - 1].timeMinutes) > gapThreshold
                                        if (i == 0 || hasGap) pointPath.moveTo(px, py) else pointPath.lineTo(px, py)
                                    }

                                    drawPath(
                                        path = pointPath,
                                        color = AccentCyan.copy(alpha = 0.25f),
                                        style = Stroke(width = 1.5f)
                                    )
                                }
                            }

                            if (visionState.photometrySamples.isEmpty()) {
                                Text(
                                    "Așteptare cadre senzor...",
                                    color = TextSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Transit Inversion Metrics Grid
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        MetricBadge(
                            label = "ADÂNCIME (ppm)",
                            value = if (visionState.totalFramesProcessed > 0) "${String.format(Locale.US, "%.0f", visionState.measuredTransitDepthPpm)} ppm" else "N/A",
                            color = AccentGreen
                        )
                        MetricBadge(
                            label = "RAZĂ PLANETĂ",
                            value = visionState.measuredPlanetRadiusEarth?.takeIf { it > 0.0 }?.let { "${String.format(Locale.US, "%.2f", it)} R⊕" } ?: "N/A",
                            color = AccentCyan
                        )
                        MetricBadge(
                            label = "SNR DETECȚIE",
                            value = if (visionState.totalFramesProcessed > 0) "${String.format(Locale.US, "%.1f", visionState.transitSnr)} σ" else "N/A",
                            color = if (visionState.transitSnr >= 4.0) AccentGreen else AccentAmber
                        )
                        MetricBadge(
                            label = "CADRE",
                            value = "${visionState.totalFramesProcessed}",
                            color = Color.White
                        )
                    }
                }
            }
        }

        item {
            PeriodicTransitAnalysisCard(
                result = visionState.periodicDetectionResult,
                onRunPeriodicBlsScan = { onRunPeriodicBlsScan(0.5, 30.0, null, null) }
            )
        }

        // 5. PHOTOMETRIC CONTROLS & FITS BATCH LOADER
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, DarkBorder)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "COMENZI ACHIZIȚIE & IMPORT FITS",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val isActiveOrArmed = visionState.isRunning || visionState.isArmedAwaitingFrames
                        Button(
                            onClick = {
                                if (isActiveOrArmed) onStopPipeline() else onStartPipeline(visionState.source)
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isActiveOrArmed) AccentRed else AccentGreen
                            ),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                if (isActiveOrArmed) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isActiveOrArmed) "Oprește" else "Armează Achiziția", fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = { fitsPickerLauncher.launch("*/*") },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentCyan),
                            border = BorderStroke(1.dp, AccentCyan),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Încarcă FITS", fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onResetPhotometry,
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextSecondary),
                            border = BorderStroke(1.dp, DarkBorder),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Reset Curba")
                        }

                        Button(
                            onClick = onTransferToOfficialSession,
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentPurple),
                            modifier = Modifier.weight(1.3f)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Transfer to photometry analysis", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedButton(
                        onClick = onOpenFitsSummary,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentCyan),
                        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ListAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("📋 Deschide Sumar Metadate Header FITS & Recharts", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Aperture Geometry Expansion
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showApertureSettings = !showApertureSettings },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Parametri Apertură Sintetică (R_ap, Inel Fond Cer)",
                            style = MaterialTheme.typography.labelSmall,
                            color = AccentCyan
                        )
                        Icon(
                            if (showApertureSettings) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = AccentCyan
                        )
                    }

                    if (showApertureSettings) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            "Rază Apertură: ${apertureSlider.toInt()} px",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Slider(
                            value = apertureSlider,
                            onValueChange = {
                                apertureSlider = it
                                onUpdateApertureRadii(apertureSlider, skyInSlider, skyOutSlider)
                            },
                            valueRange = 3f..20f,
                            colors = SliderDefaults.colors(thumbColor = AccentGreen, activeTrackColor = AccentGreen)
                        )

                        Text(
                            "Inel Interior Cer: ${skyInSlider.toInt()} px | Inel Exterior: ${skyOutSlider.toInt()} px",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Slider(
                            value = skyOutSlider,
                            onValueChange = {
                                skyOutSlider = it
                                skyInSlider = (it - 6f).coerceAtLeast(apertureSlider + 2f)
                                onUpdateApertureRadii(apertureSlider, skyInSlider, skyOutSlider)
                            },
                            valueRange = 10f..40f,
                            colors = SliderDefaults.colors(thumbColor = Color.Yellow, activeTrackColor = Color.Yellow)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricBadge(label: String, value: String, color: Color) {
    Surface(
        color = DarkBackground,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, DarkBorder),
        modifier = Modifier.padding(horizontal = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = TextSecondary, fontSize = 9.sp)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = color,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp
            )
        }
    }
}

/**
 * SYN-464: Dynamic Y-axis bounds for photometric light curve plotting so deep transits
 * (e.g. 0.90 normalized flux) are never clipped identically to 0.97.
 */
internal fun computeLightCurveYBounds(fluxValues: List<Double>): Pair<Double, Double> {
    val valid = fluxValues.filter { it.isFinite() && it > 0.0 }
    if (valid.isEmpty()) return 0.970 to 1.015
    val rawMin = minOf(valid.min(), 1.0)
    val rawMax = maxOf(valid.max(), 1.0)
    val span = (rawMax - rawMin).coerceAtLeast(0.015)
    val pad = span * 0.15
    return (rawMin - pad) to (rawMax + pad)
}

internal fun computeNormalizedFluxYFraction(flux: Double, minFlux: Double, maxFlux: Double): Float {
    val span = (maxFlux - minFlux).coerceAtLeast(1e-6)
    return ((maxFlux - flux) / span).toFloat().coerceIn(0f, 1f)
}

