package com.synthesis.ui.components.exoplanet

import android.annotation.SuppressLint
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.synthesis.domain.model.xilon.*
import com.synthesis.ui.i18n.AppLanguageManager
import com.synthesis.ui.i18n.LocalAppLanguage
import com.synthesis.ui.theme.*
import java.util.Locale

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun Tic167418703RechartsView(
    modifier: Modifier = Modifier,
    reportData: Tic167418703ReportData = Tic167418703ReportData.DEFAULT,
    onOpenInXilonScan: ((String) -> Unit)? = null
) {
    var selectedEngine by remember { mutableStateOf(TicRenderEngine.RECHARTS) }
    var selectedTab by remember { mutableStateOf(Tic1419AnalysisTab.TRANSIT_DEPTH) }
    var hasRendererCrashed by remember { mutableStateOf(false) }

    val transitPoints = remember(reportData) {
        Tic167418703PhotometryGenerator.generateTransitPoints(reportData)
    }
    val symmetryPoints = remember(reportData) {
        Tic167418703PhotometryGenerator.generateSymmetryPoints(reportData)
    }
    val effectiveLang = AppLanguageManager.resolveEffective(LocalAppLanguage.current)
    val htmlContent = remember(reportData, effectiveLang) {
        Tic167418703RechartsHtmlBuilder.buildHtml(reportData, language = effectiveLang)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("tic_167418703_recharts_view"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.5f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = Color(0xFF00E5FF).copy(alpha = 0.18f),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, Color(0xFF00E5FF))
                        ) {
                            Text(
                                "TESS TIC v8.2 • CVZ SUD",
                                color = Color(0xFF00E5FF),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            "Sectoare 1–13 / 27–33",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        "TIC 167418703 (Recharts Transit & Simetrie Δσ)",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(
                    modifier = Modifier
                        .background(DarkBackground, RoundedCornerShape(8.dp))
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    TicRenderEngine.values().forEach { engine ->
                        val isSelected = selectedEngine == engine
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isSelected) AccentCyan else Color.Transparent,
                            modifier = Modifier
                                .clickable { selectedEngine = engine }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Text(
                                engine.label,
                                fontSize = 10.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) Color.Black else TextSecondary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val obs = reportData.transitObservationalParameters
            val planet = reportData.derivedPlanetaryCharacteristics
            val hasTransit = obs.depthPpm.isFinite() && obs.depthPpm > 0.0 && obs.depthPpm < 1_000_000.0
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MetricChip1674(
                    title = "ADÂNCIME (δ)",
                    value = if (hasTransit) "${obs.depthPpm.toInt()} ppm" else "N/A",
                    subValue = if (hasTransit) String.format(Locale.US, "%.2f ppt", obs.depthPpt) else "Adâncime indisponibilă",
                    accentColor = Color(0xFF00E5FF),
                    modifier = Modifier.weight(1f)
                )
                MetricChip1674(
                    title = "SIMETRIE Δσ",
                    value = if (obs.profileSymmetryDeltaSigma != null && obs.profileSymmetryDeltaSigma.isFinite() && obs.profileSymmetryDeltaSigma >= 0.0) String.format(Locale.US, "%.2fσ", obs.profileSymmetryDeltaSigma) else "N/A",
                    subValue = "Ingress/Egress",
                    accentColor = Color(0xFFFFD600),
                    modifier = Modifier.weight(1f)
                )
                MetricChip1674(
                    title = "SNR TRANZIT",
                    value = if (obs.transitSnrSigma.isFinite() && obs.transitSnrSigma > 0.0) String.format(Locale.US, "%.1fσ", obs.transitSnrSigma) else "N/A",
                    subValue = "Prag > 7.1σ",
                    accentColor = Color(0xFF00E676),
                    modifier = Modifier.weight(1f)
                )
                MetricChip1674(
                    title = "RAZĂ R⊕",
                    value = if (planet.planetRadiusEarth.isFinite() && planet.planetRadiusEarth > 0.0) String.format(Locale.US, "%.2f R⊕", planet.planetRadiusEarth) else "N/A",
                    subValue = if (obs.periodDays.isFinite() && obs.periodDays > 0.0) String.format(Locale.US, "P = %.2fd", obs.periodDays) else "Perioadă indisponibilă",
                    accentColor = AccentPurple,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Tic1419AnalysisTab.values().forEach { tab ->
                    val isSelected = selectedTab == tab
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { selectedTab = tab },
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSelected) AccentCyan.copy(alpha = 0.2f) else DarkBackground,
                        border = BorderStroke(1.dp, if (isSelected) AccentCyan else Color(0xFF1E293B))
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                tab.label,
                                fontSize = 10.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) AccentCyan else TextSecondary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (selectedEngine == TicRenderEngine.RECHARTS && !hasRendererCrashed) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(275.dp)
                        .background(Color(0xFF070B14), RoundedCornerShape(8.dp))
                        .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(8.dp))
                ) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    loadWithOverviewMode = true
                                    useWideViewPort = true
                                    cacheMode = WebSettings.LOAD_NO_CACHE
                                }
                                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                                webViewClient = object : WebViewClient() {
                                    override fun onRenderProcessGone(
                                        view: WebView?,
                                        detail: RenderProcessGoneDetail?
                                    ): Boolean {
                                        hasRendererCrashed = true
                                        selectedEngine = TicRenderEngine.COMPOSE_CANVAS
                                        return true
                                    }
                                }
                                loadDataWithBaseURL(null, htmlContent, "text/html", "UTF-8", null)
                            }
                        },
                        update = { webView ->
                            webView.loadDataWithBaseURL(null, htmlContent, "text/html", "UTF-8", null)
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else {
                NativeTic1674Canvas(
                    ticId = reportData.ticId,
                    selectedTab = selectedTab,
                    transitPoints = transitPoints,
                    symmetryPoints = symmetryPoints,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                )
            }

            if (onOpenInXilonScan != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = { onOpenInXilonScan(reportData.ticId) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentCyan,
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        "SCANEAZĂ COMPLET TIC 167418703 ÎN MOTORUL XILON",
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun MetricChip1674(
    title: String,
    value: String,
    subValue: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = DarkBackground,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Text(title, color = TextSecondary, fontSize = 8.sp, fontWeight = FontWeight.Bold)
            Text(value, color = accentColor, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
            Text(subValue, color = TextSecondary, fontSize = 8.sp)
        }
    }
}

@Composable
private fun NativeTic1674Canvas(
    ticId: String,
    selectedTab: Tic1419AnalysisTab,
    transitPoints: List<Tic167418703PhotometryPoint>,
    symmetryPoints: List<Tic167418703SymmetryPoint>,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(Color(0xFF070B14), RoundedCornerShape(8.dp))
            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(8.dp))
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        val noDataForTab = (selectedTab == Tic1419AnalysisTab.TRANSIT_DEPTH && transitPoints.isEmpty()) ||
            (selectedTab != Tic1419AnalysisTab.TRANSIT_DEPTH && symmetryPoints.isEmpty())
        if (noDataForTab) {
            Text(
                "Nu există curbă de lumină încărcată local pentru TIC $ticId (starea arhivei MAST este necunoscută offline).\nScanează ținta live prin Xilon pentru interogare MAST.",
                color = TextSecondary,
                fontSize = 11.sp
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                if (selectedTab == Tic1419AnalysisTab.TRANSIT_DEPTH && transitPoints.isNotEmpty()) {
                    val sortedTransit = transitPoints.sortedBy { it.phaseHours }
                    val minPhase = sortedTransit.first().phaseHours
                    val maxPhase = sortedTransit.last().phaseHours
                    val minF = sortedTransit.minOf {
                        if (it.modelFlux.isFinite()) minOf(it.normalizedFlux, it.modelFlux) else it.normalizedFlux
                    } - 0.0005
                    val maxF = sortedTransit.maxOf {
                        if (it.modelFlux.isFinite()) maxOf(it.normalizedFlux, it.modelFlux) else it.normalizedFlux
                    } + 0.0005
                    val span = (maxF - minF).coerceAtLeast(1e-5)
                    val path = Path()
                    var startedModel = false
                    sortedTransit.forEachIndexed { idx, pt ->
                        val fracX = computePhaseXFraction(pt.phaseHours, minPhase, maxPhase, idx, sortedTransit.size)
                        val x = fracX * w
                        val yObs = h - (((pt.normalizedFlux - minF) / span).toFloat() * h).coerceIn(0f, h)
                        drawCircle(Color(0xFF00E5FF), radius = 3.5f, center = Offset(x, yObs))
                        if (pt.modelFlux.isFinite()) {
                            val y = h - (((pt.modelFlux - minF) / span).toFloat() * h).coerceIn(0f, h)
                            if (!startedModel) {
                                path.moveTo(x, y)
                                startedModel = true
                            } else {
                                path.lineTo(x, y)
                            }
                        }
                    }
                    if (startedModel) {
                        drawPath(path, color = Color(0xFF00E676), style = Stroke(width = 3f))
                    }
                } else if (symmetryPoints.isNotEmpty()) {
                    val sortedSym = symmetryPoints.sortedBy { it.timeFromMidTransitHours }
                    val minT = sortedSym.first().timeFromMidTransitHours
                    val maxT = sortedSym.last().timeFromMidTransitHours
                    val minF = sortedSym.minOf { minOf(it.ingressFlux, it.egressMirroredFlux) } - 0.0005
                    val maxF = sortedSym.maxOf { maxOf(it.ingressFlux, it.egressMirroredFlux) } + 0.0005
                    val span = (maxF - minF).coerceAtLeast(1e-5)
                    val ingPath = Path()
                    val egPath = Path()
                    sortedSym.forEachIndexed { idx, pt ->
                        val fracX = computePhaseXFraction(pt.timeFromMidTransitHours, minT, maxT, idx, sortedSym.size)
                        val x = fracX * w
                        val yIng = h - (((pt.ingressFlux - minF) / span).toFloat() * h).coerceIn(0f, h)
                        val yEg = h - (((pt.egressMirroredFlux - minF) / span).toFloat() * h).coerceIn(0f, h)
                        if (idx == 0) {
                            ingPath.moveTo(x, yIng)
                            egPath.moveTo(x, yEg)
                        } else {
                            ingPath.lineTo(x, yIng)
                            egPath.lineTo(x, yEg)
                        }
                    }
                    drawPath(ingPath, color = Color(0xFF00E5FF), style = Stroke(width = 3f))
                    drawPath(egPath, color = Color(0xFFFFD600), style = Stroke(width = 3f))
                }
            }
        }
    }
}

internal fun computePhaseXFraction(
    value: Double,
    minValue: Double,
    maxValue: Double,
    fallbackIndex: Int,
    totalCount: Int
): Float {
    val range = maxValue - minValue
    return if (value.isFinite() && range.isFinite() && range > 1e-9) {
        ((value - minValue) / range).toFloat().coerceIn(0f, 1f)
    } else {
        (fallbackIndex.toFloat() / (totalCount - 1).coerceAtLeast(1)).coerceIn(0f, 1f)
    }
}
