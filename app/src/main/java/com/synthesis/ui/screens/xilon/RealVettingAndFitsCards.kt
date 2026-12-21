package com.synthesis.ui.screens.xilon
import com.synthesis.engine.xilon.TessEbSnapshot

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synthesis.domain.model.xilon.MastPhotometryPoint
import com.synthesis.domain.model.xilon.XilonDetectionResult
import com.synthesis.engine.xilon.GaiaNeighborStar
import com.synthesis.engine.xilon.RealFitsBlsResult
import com.synthesis.engine.xilon.RealVettingAuditReport
import com.synthesis.engine.xilon.VettingCheckStatus
import com.synthesis.service.RealSkyCutout
import com.synthesis.service.SkySurveyLayer
import com.synthesis.ui.theme.*
import java.util.Locale
import kotlin.math.abs

@Composable
fun RealFitsBlsCard(
    ticId: String,
    fitsResult: RealFitsBlsResult?,
    isLoading: Boolean,
    errorMessage: String?,
    onPixels: (() -> Unit)? = null,
    onDownloadAndRunBls: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0C1524)),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            "CURBĂ BRUTĂ TESS FITS & CĂUTARE BLS",
                            color = AccentCyan,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp
                        )
                        Text(
                            "MAST FITS BINTABLE + căutare BLS",
                            color = TextSecondary,
                            fontSize = 10.sp
                        )
                    }
                }
                Button(
                    onClick = onDownloadAndRunBls,
                    enabled = !isLoading,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentCyan,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier.testTag("run_raw_fits_bls_button")
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = Color.Black
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("FITS...", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    } else {
                        Text(
                            if (fitsResult == null) "DESCARCĂ FITS & BLS" else "RE-RULEAZĂ BLS",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Surface(
                    color = Color(0xFF2D1216),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, Color(0xFFFF5252).copy(alpha = 0.45f))
                ) {
                    Text(
                        errorMessage,
                        color = Color(0xFFFF8A80),
                        fontSize = 11.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            if (fitsResult == null && !isLoading && errorMessage.isNullOrBlank()) {
                Text(
                    "Descarcă fișierul FITS binar public al stelei TIC $ticId din arhiva STScI MAST, elimină trendul stelar și rulează o căutare BLS independentă pe datele brute.",
                    color = TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 16.sp
                )
            }

            if (fitsResult != null) {
                Surface(
                    color = Color(0xFF101D30),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            "${fitsResult.provenance} • ${fitsResult.sectorLabel} • ${fitsResult.fluxColumnUsed} • ${fitsResult.qualityFlagStatus} (${fitsResult.fileSizeKb} KB)",
                            color = AccentGreen,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        if (fitsResult.rejectedProducts.isNotEmpty()) {
                            Text("Produse FITS omise înainte de analiză: " + fitsResult.rejectedProducts.joinToString(" • "),
                                color = AccentAmber, fontSize = 11.sp)
                        }
                        if (fitsResult.mastPrimaryRosterComplete == false) {
                            Text("MAST product list incomplete; only available observations were used.",
                                color = AccentAmber, fontSize = 11.sp)
                        }
                        val supported = fitsResult.hasUsableTransit
                        val status = when {
                            supported && TessEbSnapshot.contains(fitsResult.ticId) -> "Semnal periodic pe o țintă TESS EB. Verifică eclipsele"
                            supported && fitsResult.shape?.needsReview == true -> "Semnal periodic de verificat"
                            fitsResult.belowReferenceSde -> "SDE sub reperul exploratoriu. FAP necalibrată. Verifică independent."
                            supported -> "Semnal periodic candidat"
                            fitsResult.detectionStatus == "SINGLE_EVENT_ONLY" -> "Eveniment izolat, perioadă neverificată"
                            fitsResult.detectionStatus == "NO_SIGNIFICANT_TRANSIT" -> "Fără semnal periodic semnificativ"
                            else -> "Rezultat BLS indisponibil"
                        }
                        Text("$status • Orbite cu semnal: ${fitsResult.distinctTransitEpochsCount}",
                            color = if (supported) AccentCyan else AccentAmber, fontSize = 11.sp)
                        if (supported) {
                            fitsResult.shape?.let { shape ->
                                if (shape.waveAlert) Text("Variația sinusoidală explică mai bine lumina decât modelul de tranzit. Verifică variabilitatea stelară.", color = AccentAmber, fontSize = 11.sp)
                                if (!shape.hasControlCoverage) Text("Acoperire insuficientă la fazele de control", color = AccentAmber, fontSize = 11.sp)
                                if (shape.controlEvents > 0) Text("Scăderi și la una dintre fazele de control din sectorul inițial", color = AccentAmber, fontSize = 11.sp)
                            }
                            val pixel = fitsResult.pixelAudit
                            if (onPixels != null) {
                                OutlinedButton(onClick = onPixels, enabled = !isLoading) {
                                    Text("Analiză pixeli TESS • dimensiune variabilă, poate depăși 100 MB", fontSize = 11.sp)
                                }
                            }
                            if (pixel.status != "NOT_RUN") {
                                val message = when (pixel.status) {
                                    "CONTROL_ALERT" -> "Semnal și la faza de control. Localizare incertă."
                                    "OFFSET_ALERT" -> "Sursă posibil deplasată. Verifică stelele vecine."
                                    "NEAR_TARGET" -> "Scădere aproape de țintă. Binarele rămân posibile."
                                    "INSUFFICIENT" -> "Date insuficiente pentru localizare."
                                    else -> "Fișier de pixeli indisponibil sau incompatibil."
                                }
                                val dist = pixel.offset?.let { String.format(Locale.US, " • %.2f px", it) }.orEmpty()
                                Text("$message$dist", color = if (pixel.status == "NEAR_TARGET") AccentCyan else AccentAmber, fontSize = 13.sp)
                                pixel.diagnostic?.let { Text("${pixel.status} • $it", color = AccentAmber, fontSize = 13.sp) }
                                if (pixel.totalRows > 0) Text("Pixeli • ${pixel.usableRows}/${pixel.totalRows} cadențe • ${pixel.events} tranzite analizate • ${pixel.controlEvents} ferestre de control", color = Color.White, fontSize = 12.sp)
                            }
                            fitsResult.acceptedBeforeBinning?.let { Text("FITS • ${fitsResult.totalRawRows} brute → $it valide → ${fitsResult.validCadences} puncte BLS", color = Color.White, fontSize = 12.sp) }
                            val summary = fitsResult.sectorCheck
                            for (check in listOf(summary) + summary.details) {
                                val note = when (check.status) {
                                    "REPEATED" -> "Semnal repetat, natura lui rămâne de verificat"
                                    "ONE_EVENT" -> "Un singur eveniment la momentul prezis"
                                    "NOT_RECOVERED" -> "Semnal nerecuperat la faza prezisă"
                                    "PARTIAL" -> "Semnal recuperat parțial"
                                    "CONTROL_ALERT" -> "Scăderi și la faza de control. Necesită verificare"
                                    "CONTROL_UNCOVERED" -> "Fază de control fără observații suficiente"
                                    "INCOMPLETE" -> "Verificare incompletă între sectoare"
                                    "NO_COVERAGE" -> "Acoperire insuficientă"
                                    else -> "Verificare indisponibilă"
                                }
                                val label = if (check.details.isNotEmpty()) "Total" else check.sector?.let { "Sector $it" } ?: "Alt sector"
                                val counts = if (check.covered > 0) " • ${check.supported}/${check.covered}" else ""
                                Text("$label • $note$counts", color = if (check.status == "REPEATED") AccentCyan else AccentAmber, fontSize = 11.sp)
                            }
                        }
                        fun value(x: Double, pattern: String): String =
                            if (supported && x.isFinite()) String.format(Locale.US, pattern, x) else "N/A"
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FitsMetricTile("PERIOADĂ BLS", value(fitsResult.bestPeriodDays, "%.4f d"), AccentCyan, Modifier.weight(1f))
                            FitsMetricTile("ADÂNCIME", value(fitsResult.transitDepthPpm, "%.1f ppm"), AccentAmber, Modifier.weight(1f))
                            FitsMetricTile("BLS SDE", value(fitsResult.blsSde, "%.2f"), Color.White, Modifier.weight(1f))
                        }
                        if (supported) Text(androidx.compose.ui.res.stringResource(com.synthesis.R.string.sde_warning),
                            color = AccentAmber, fontSize = 11.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FitsMetricTile("DURATĂ", value(fitsResult.transitDurationHours, "%.2f h"), Color.White, Modifier.weight(1f))
                            FitsMetricTile("PUNCTE BLS", "${fitsResult.validCadences}", Color.White, Modifier.weight(1f))
                            FitsMetricTile("BAZĂ TIMP", "${String.format(Locale.US, "%.1f", fitsResult.baselineDays)} d", Color.White, Modifier.weight(1f))
                        }
                        Text(
                            "T0 = ${value(fitsResult.bestEpochBtjd, "%.5f BTJD")} | URI: ${fitsResult.dataUri.substringAfterLast('/')}",
                            color = TextSecondary,
                            fontSize = 9.5.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                fitsResult.secondaryErrorPpm?.let { err ->
                    Text(String.format(Locale.US, "Faza 0,5 • %.1f ± %.1f ppm (eroare estimată, adâncime limitată la ≥ 0)", fitsResult.secondaryDepthPpm, err), color = Color.White, fontSize = 12.sp)
                }
                if (fitsResult.hasUsableTransit && fitsResult.phaseFoldedPoints.size >= 5) {
                    Text(
                        "Curbă Phase-Folded din FITS Brut (detrendat + model BLS):",
                        color = TextSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    RawFitsPhaseCanvas(
                        points = fitsResult.phaseFoldedPoints,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(148.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FitsMetricTile(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = Color(0xFF0A1220),
        shape = RoundedCornerShape(6.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Text(label, color = TextSecondary, fontSize = 8.5.sp)
            Text(value, color = color, fontWeight = FontWeight.ExtraBold, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
private fun RawFitsPhaseCanvas(points: List<MastPhotometryPoint>, modifier: Modifier = Modifier) {
    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF060B14))
    ) {
        val sorted = points.sortedBy { it.phase }
        val minP = sorted.first().phase
        val maxP = sorted.last().phase.let { if (it <= minP) minP + 1.0 else it }
        val allY = sorted.map { it.detrendedFlux } + sorted.mapNotNull { it.modelFlux }
        val minY = allY.minOrNull() ?: -0.01
        val maxY = allY.maxOrNull()?.let { if (it <= minY) minY + 0.01 else it } ?: 0.01
        val pad = 16f
        val plotW = (size.width - 2f * pad).coerceAtLeast(1f)
        val plotH = (size.height - 2f * pad).coerceAtLeast(1f)

        fun xOf(p: Double) = pad + (((p - minP) / (maxP - minP)) * plotW).toFloat()
        fun yOf(f: Double) = size.height - pad - (((f - minY) / (maxY - minY)) * plotH).toFloat()

        // SYN-499: Only draw the zero reference line if 0.0 actually falls inside [minY, maxY]
        if (shouldDrawZeroBaseline(minY, maxY)) {
            val zeroY = yOf(0.0)
            drawLine(Color(0xFF334155), Offset(pad, zeroY), Offset(size.width - pad, zeroY), strokeWidth = 1f)
        }

        // Real detrended flux bins
        for (pt in sorted) {
            drawCircle(
                color = Color(0xFF38BDF8),
                radius = 3.2f,
                center = Offset(xOf(pt.phase), yOf(pt.detrendedFlux))
            )
        }

        // BLS Box Model overlay
        val path = Path()
        var started = false
        for (pt in sorted) {
            val mf = pt.modelFlux ?: continue
            val cx = xOf(pt.phase)
            val cy = yOf(mf)
            if (!started) {
                path.moveTo(cx, cy)
                started = true
            } else {
                path.lineTo(cx, cy)
            }
        }
        if (started) {
            drawPath(path, color = Color(0xFFFF5252), style = Stroke(width = 2.4f))
        }
    }
}

@Composable
fun RealVettingAndSkyCutoutCard(
    detection: XilonDetectionResult,
    vetting: RealVettingAuditReport?,
    isVettingLoading: Boolean,
    skyCutout: RealSkyCutout?,
    isSkyLoading: Boolean,
    activeSurvey: SkySurveyLayer,
    onSelectSurvey: (SkySurveyLayer) -> Unit,
    onRefreshVetting: () -> Unit,
    onExportPdf: () -> Unit,
    onExportCsv: () -> Unit
) {
    val uriHandler = LocalUriHandler.current
    // SYN-500: Strict TIC validation so malformed IDs are never mutated by stripping letters into another star's TIC
    val strictTic = parseStrictTicId(detection.star.ticId)
    val exoFopUrl = vetting?.exoFopUrl?.takeIf { it.isNotBlank() }
        ?: strictTic?.let { "https://exofop.ipac.caltech.edu/tess/target.php?id=$it" }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0E1726)),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, statusBorderColor(vetting?.overallStatus))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "VETTING REAL ANTI-FALSE POSITIVE & HARTĂ CER",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp
                    )
                    Text(
                        "Gaia DR4/DR3 RUWE • Diluție 42\" (2 px TESS) • Odd/Even • DSS2/2MASS",
                        color = TextSecondary,
                        fontSize = 10.sp
                    )
                }
                IconButton(
                    onClick = onRefreshVetting,
                    enabled = !isVettingLoading,
                    modifier = Modifier.testTag("refresh_real_vetting_button")
                ) {
                    if (isVettingLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AccentCyan)
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = tr("Reîmprospătează vetting"), tint = AccentCyan)
                    }
                }
            }

            if (vetting != null) {
                Surface(
                    color = statusBorderColor(vetting.overallStatus).copy(alpha = 0.14f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, statusBorderColor(vetting.overallStatus).copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            when (vetting.overallStatus) {
                                VettingCheckStatus.PASS -> Icons.Default.Verified
                                VettingCheckStatus.WARN -> Icons.Default.Warning
                                VettingCheckStatus.FAIL -> Icons.Default.Dangerous
                                VettingCheckStatus.UNAVAILABLE -> Icons.Default.Info
                            },
                            contentDescription = null,
                            tint = statusBorderColor(vetting.overallStatus),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            vetting.overallDisposition,
                            color = statusBorderColor(vetting.overallStatus),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 11.5.sp
                        )
                    }
                }

                VettingCheckRow("1. Gaia DR4/DR3 RUWE (Binaritate)", vetting.ruweStatus, vetting.ruweNote)
                VettingCheckRow("2. Contaminare 42\" (2 px TESS)", vetting.crowdingStatus, vetting.crowdingNote)
                VettingCheckRow("3. Test Odd vs. Even", vetting.oddEvenStatus, vetting.oddEvenNote)
                VettingCheckRow("4. Eclipsă Secundară (Faza 0.5)", vetting.secondaryStatus, vetting.secondaryNote)
                if (vetting.internationalCatalogs.isNotEmpty()) {
                    Text("ICRS • 60″ • positional screening only", style = MaterialTheme.typography.labelLarge)
                    vetting.internationalCatalogs.forEach { item ->
                        var details by remember(item) { mutableStateOf(false) }
                        TextButton(onClick = { details = !details }) {
                            Text(item.catalog + " (" + item.rows.size + ")\n" + item.status)
                        }
                        if (details) {
                            Text(listOf(item.endpoint, item.query, java.util.Date(item.checkedAtMillis).toString())
                                .plus(listOfNotNull(item.coverageNote)).plus(item.rows).joinToString("\n"), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            // Real Sky Cutout (DSS2 / 2MASS via CDS HiPS2FITS) with TESS 21"/px Grid & Gaia DR4/DR3 Stars
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "CDS HiPS2FITS · JPEG · WCS N/A",
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SkySurveyLayer.values().forEach { layer ->
                            val selected = activeSurvey == layer
                            Surface(
                                modifier = Modifier.clickable { onSelectSurvey(layer) },
                                color = if (selected) AccentCyan.copy(alpha = 0.22f) else Color(0xFF162033),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, if (selected) AccentCyan else Color(0xFF334155))
                            ) {
                                Text(
                                    layer.label,
                                    color = if (selected) AccentCyan else TextSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF04070D)),
                    contentAlignment = Alignment.Center
                ) {
                    if (skyCutout != null) {
                        val imageBitmap = remember(skyCutout.bitmap) { skyCutout.bitmap.asImageBitmap() }
                        Image(
                            bitmap = imageBitmap,
                            contentDescription = tr("Fotografie astronomică reală ${skyCutout.survey.label}"),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        // Visual overlay from nominal FOV only; JPEG does not contain FITS WCS.
                        TessApertureAndGaiaOverlay(
                            fovDeg = skyCutout.fovDeg,
                            neighbors = vetting?.neighborsWithin60Arcsec.orEmpty(),
                            modifier = Modifier.fillMaxSize()
                        )
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp),
                            color = Color.Black.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                "${skyCutout.survey.label} • FOV ${(skyCutout.fovDeg * 3600.0).toInt()}\" • N↑ E←",
                                color = Color.White,
                                fontSize = 9.5.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(8.dp),
                            color = Color.Black.copy(alpha = 0.68f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                "Verde: Țintă | Cyan: 21\" (1px) & 42\" (2px) | Roșu/Galben: Gaia DR4/DR3 vecini",
                                color = Color(0xFFE2E8F0),
                                fontSize = 9.sp,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                    } else if (isSkyLoading) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = AccentCyan, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Se descarcă imaginea reală CDS HiPS2FITS...", color = TextSecondary, fontSize = 11.sp)
                        }
                    } else {
                        Text(
                            "Imagine indisponibilă (lipsă coordonate RA/Dec sau conexiune CDS).",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }

            // SYN-501: Nearest Gaia DR4/DR3 neighbors list with explicit subset disclosure, expand toggle, and full sourceId
            val allNeighbors = vetting?.neighborsWithin60Arcsec?.filter { !it.isTargetStar }.orEmpty()
            var showAllNeighbors by remember { mutableStateOf(false) }
            val displayedNeighbors = if (showAllNeighbors) allNeighbors else allNeighbors.take(6)
            if (allNeighbors.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Vecini Gaia DR4/DR3 (< 60\") — afișați ${displayedNeighbors.size} din ${allNeighbors.size}:",
                            color = TextSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (allNeighbors.size > 6) {
                            TextButton(
                                onClick = { showAllNeighbors = !showAllNeighbors },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    if (showAllNeighbors) "Top 6" else "Toți (${allNeighbors.size})",
                                    color = AccentCyan,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                    displayedNeighbors.forEach { n ->
                        val riskColor = when {
                            n.separationArcsec <= 42.0 && n.fluxRatio >= 0.15 -> Color(0xFFFF5252)
                            n.separationArcsec <= 42.0 && n.fluxRatio >= 0.03 -> AccentAmber
                            else -> Color(0xFF94A3B8)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF0A111E), RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                formatGaiaNeighborLabel(n.sourceId, n.separationArcsec, n.gaiaRelease),
                                color = Color.White,
                                fontSize = 9.5.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                "G=${String.format(Locale.US, "%.2f", n.gMag)} (ΔG=${String.format(Locale.US, "%+.2f", n.deltaGMag)}) • ${String.format(Locale.US, "%.1f%%", n.fluxRatio * 100.0)}",
                                color = riskColor,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                }
            }

            // Action row: PDF Vetting Sheet, CSV, Direct ExoFOP-TESS Link
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onExportPdf,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("export_vetting_pdf_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("PDF VETTING", fontWeight = FontWeight.ExtraBold, fontSize = 10.5.sp)
                }
                OutlinedButton(
                    onClick = onExportCsv,
                    modifier = Modifier
                        .weight(0.8f)
                        .testTag("export_vetting_csv_button"),
                    border = BorderStroke(1.dp, AccentCyan),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Text("CSV", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 10.5.sp)
                }
                OutlinedButton(
                    onClick = { exoFopUrl?.let { url -> runCatching { uriHandler.openUri(url) } } },
                    enabled = exoFopUrl != null,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("open_exofop_web_button"),
                    border = BorderStroke(1.dp, if (exoFopUrl != null) AccentAmber else DarkBorder),
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Default.OpenInNew, contentDescription = null, tint = if (exoFopUrl != null) AccentAmber else TextSecondary, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        if (exoFopUrl != null) "ExoFOP" else "TIC invalid",
                        color = if (exoFopUrl != null) AccentAmber else TextSecondary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.5.sp
                    )
                }
            }
        }
    }
}

internal fun shouldDrawZeroBaseline(minY: Double, maxY: Double): Boolean =
    minY.isFinite() && maxY.isFinite() && minY <= 0.0 && maxY >= 0.0

internal fun parseStrictTicId(rawTic: String): String? {
    val stripped = rawTic.trim().removePrefix("TIC").removePrefix("tic").trim()
    return stripped.takeIf { Regex("^\\d+$").matches(it) }
}

internal fun formatGaiaNeighborLabel(fullSourceId: String, separationArcsec: Double, release: String = "DR3"): String =
    "Gaia $release ${fullSourceId.trim()} • ${String.format(Locale.US, "%.1f\"", separationArcsec)}"

@Composable
private fun VettingCheckRow(title: String, status: VettingCheckStatus, detail: String) {
    val col = statusBorderColor(status)
    Surface(
        color = Color(0xFF0A1220),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, col.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(9.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                Text(
                    when (status) {
                        VettingCheckStatus.PASS -> "PASS"
                        VettingCheckStatus.WARN -> "ATENȚIE"
                        VettingCheckStatus.FAIL -> "FAIL / FP"
                        VettingCheckStatus.UNAVAILABLE -> "N/A"
                    },
                    color = col,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 10.sp
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Text(detail, color = if (status.name == "WARN") AccentAmber else Color.White, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}

@Composable
private fun TessApertureAndGaiaOverlay(
    fovDeg: Double,
    neighbors: List<GaiaNeighborStar>,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val fovArcsec = (fovDeg * 3600.0).coerceAtLeast(10.0)
        val pxPerArcsec = (size.width / fovArcsec).toFloat()
        val cx = size.width / 2f
        val cy = size.height / 2f

        // 1. TESS 21"/pixel grid centered on target
        val tessPx = 21f * pxPerArcsec
        val gridColor = Color(0xFF38BDF8).copy(alpha = 0.25f)
        var x = cx - (tessPx * 0.5f)
        while (x > 0f) {
            drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
            x -= tessPx
        }
        x = cx + (tessPx * 0.5f)
        while (x < size.width) {
            drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
            x += tessPx
        }
        var y = cy - (tessPx * 0.5f)
        while (y > 0f) {
            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            y -= tessPx
        }
        y = cy + (tessPx * 0.5f)
        while (y < size.height) {
            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            y += tessPx
        }

        // 2. TESS 1-pixel (21") and 2-pixel (42") aperture rings
        drawCircle(
            color = Color(0xFF00E5FF).copy(alpha = 0.75f),
            radius = 21f * pxPerArcsec,
            center = Offset(cx, cy),
            style = Stroke(width = 1.6f)
        )
        drawCircle(
            color = Color(0xFF00E5FF).copy(alpha = 0.45f),
            radius = 42f * pxPerArcsec,
            center = Offset(cx, cy),
            style = Stroke(width = 1.3f)
        )

        // 3. Real Gaia DR4/DR3 stars (astronomical sky convention: North UP, East LEFT)
        for (star in neighbors) {
            val sx = cx - (star.deltaRaArcsec.toFloat() * pxPerArcsec)
            val sy = cy - (star.deltaDecArcsec.toFloat() * pxPerArcsec)
            if (sx < 0f || sx > size.width || sy < 0f || sy > size.height) continue

            if (star.isTargetStar) {
                drawCircle(
                    color = Color(0xFF00E676),
                    radius = 7f,
                    center = Offset(sx, sy),
                    style = Stroke(width = 2.4f)
                )
            } else {
                val c = when {
                    star.separationArcsec <= 42.0 && star.fluxRatio >= 0.15 -> Color(0xFFFF1744)
                    star.separationArcsec <= 42.0 && star.fluxRatio >= 0.03 -> Color(0xFFFFB300)
                    else -> Color(0xFFFDE047).copy(alpha = 0.8f)
                }
                val r = (5.5f - (star.deltaGMag.toFloat().coerceIn(-2f, 6f) * 0.4f)).coerceIn(3f, 7f)
                drawCircle(color = c, radius = r, center = Offset(sx, sy), style = Stroke(width = 2f))
            }
        }

        // Crosshair at exact target ICRS center
        drawLine(Color(0xFF00E676), Offset(cx - 10f, cy), Offset(cx - 4f, cy), strokeWidth = 1.8f)
        drawLine(Color(0xFF00E676), Offset(cx + 4f, cy), Offset(cx + 10f, cy), strokeWidth = 1.8f)
        drawLine(Color(0xFF00E676), Offset(cx, cy - 10f), Offset(cx, cy - 4f), strokeWidth = 1.8f)
        drawLine(Color(0xFF00E676), Offset(cx, cy + 4f), Offset(cx, cy + 10f), strokeWidth = 1.8f)
    }
}

private fun statusBorderColor(status: VettingCheckStatus?): Color = when (status) {
    VettingCheckStatus.PASS -> Color(0xFF00E676)
    VettingCheckStatus.WARN -> Color(0xFFFFB300)
    VettingCheckStatus.FAIL -> Color(0xFFFF1744)
    else -> Color(0xFF334155)
}
