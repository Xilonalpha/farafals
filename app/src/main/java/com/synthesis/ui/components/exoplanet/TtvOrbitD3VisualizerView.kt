package com.synthesis.ui.components.exoplanet

import android.annotation.SuppressLint
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ElectricBolt
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.synthesis.domain.model.exoplanet.TtvCompanionAnalysis
import com.synthesis.ui.i18n.AppLanguageManager
import com.synthesis.ui.i18n.LocalAppLanguage
import com.synthesis.ui.theme.*
import java.util.Locale
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

enum class TtvOrbitRenderMode(val label: String, val icon: String) {
    D3_WEB("D3.js Orbit Engine", "🪐"),
    NATIVE_CANVAS("Canvas Nativ", "⚡")
}

/**
 * Jetpack Compose visualizer displaying the Keplerian orbital architecture
 * of exoplanet systems with non-transiting companions inferred via TTV inversion.
 *
 * Provides a dual-mode engine:
 * 1. D3.js (v7) Vector SVG simulation inside a secured WebView
 * 2. High-performance native Compose Canvas with real Keplerian orbital speeds
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TtvOrbitD3VisualizerView(
    system: TtvCompanionAnalysis,
    modifier: Modifier = Modifier
) {
    var renderMode by remember { mutableStateOf(TtvOrbitRenderMode.D3_WEB) }
    var hasRendererCrashed by remember { mutableStateOf(false) }

    val primaryPeriod = system.primaryPeriodDays
    val companionPeriod = system.estimatedCompanionPeriodDays
    val companionA = system.companionSemiMajorAxisAu
    val primaryA = companionA * (primaryPeriod / companionPeriod).pow(2.0 / 3.0)

    val effectiveLang = AppLanguageManager.resolveEffective(LocalAppLanguage.current)
    val htmlContent = remember(system, effectiveLang) {
        TtvOrbitD3HtmlBuilder.buildHtml(system, effectiveLang)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("ttv_orbit_d3_visualizer"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Header Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Public,
                            contentDescription = tr("Orbit Visualizer"),
                            tint = AccentCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            "ORBITE REZONANTE KEPLERIENE (SCHEMATIC)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = AccentCyan
                        )
                    }
                    Text(
                        "Animație schematică circulară (viteză comprimată 1–60s; raze minime vizuale — nu la scară fizică strictă)",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 9.sp,
                        color = TextSecondary
                    )
                }

                Surface(
                    color = AccentCyan.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(4.dp)
                ) {
                    Text(
                        system.resonanceRatio,
                        color = AccentCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Mode Selector Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .background(DarkBackground, RoundedCornerShape(8.dp))
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TtvOrbitRenderMode.values().forEach { mode ->
                    val isSelected = renderMode == mode
                    Surface(
                        onClick = {
                            renderMode = mode
                            if (mode == TtvOrbitRenderMode.D3_WEB) hasRendererCrashed = false
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        shape = RoundedCornerShape(6.dp),
                        color = if (isSelected) AccentCyan.copy(alpha = 0.2f) else Color.Transparent,
                        border = if (isSelected) BorderStroke(1.dp, AccentCyan) else null
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(mode.icon, fontSize = 12.sp)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                mode.label,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) AccentCyan else TextSecondary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Main Visualizer Box
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(300.dp)
                    .background(Color(0xFF070B14), RoundedCornerShape(8.dp))
                    .border(1.dp, DarkBorder, RoundedCornerShape(8.dp))
            ) {
                if (renderMode == TtvOrbitRenderMode.D3_WEB && !hasRendererCrashed) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { context ->
                            WebView(context).apply {
                                setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null)
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.loadWithOverviewMode = true
                                settings.useWideViewPort = true
                                settings.cacheMode = WebSettings.LOAD_DEFAULT
                                setBackgroundColor(0xFF070B14.toInt())
                                webViewClient = object : WebViewClient() {
                                    override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                                        hasRendererCrashed = true
                                        try {
                                            view?.destroy()
                                        } catch (_: Exception) {}
                                        return true
                                    }
                                }
                                loadDataWithBaseURL(
                                    "https://d3.orbits.astro/",
                                    htmlContent,
                                    "text/html",
                                    "UTF-8",
                                    null
                                )
                            }
                        },
                        update = { webView ->
                            webView.loadDataWithBaseURL(
                                "https://d3.orbits.astro/",
                                htmlContent,
                                "text/html",
                                "UTF-8",
                                null
                            )
                        }
                    )
                } else {
                    // Native Jetpack Compose Canvas Orbital Engine
                    NativeComposeOrbitCanvas(
                        primaryA = primaryA,
                        primaryPeriod = primaryPeriod,
                        companionA = companionA,
                        companionPeriod = companionPeriod,
                        companionTeqK = system.companionEquilibriumTempK,
                        isHz = system.companionHabitableZone,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Keplerian Metric Footer
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OrbitMetricChip(
                    title = "Semi-Axa Primară",
                    value = "${String.format(Locale.US, "%.3f", primaryA)} AU",
                    color = AccentCyan,
                    modifier = Modifier.weight(1f)
                )
                OrbitMetricChip(
                    title = "Semi-Axa Companion",
                    value = "${String.format(Locale.US, "%.3f", companionA)} AU",
                    color = AccentMagenta,
                    modifier = Modifier.weight(1f)
                )
                OrbitMetricChip(
                    title = "Masă Inversată",
                    value = "~${String.format(Locale.US, "%.1f", system.estimatedCompanionMassEarth)} M⊕",
                    color = AccentAmber,
                    modifier = Modifier.weight(1f)
                )
                OrbitMetricChip(
                    title = "Zona Locuibilă",
                    value = if (system.companionHabitableZone) "DA (HZ)" else "EXTERIOR",
                    color = if (system.companionHabitableZone) AccentGreen else TextSecondary,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun OrbitMetricChip(
    title: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = DarkBackground,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, DarkBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(title, fontSize = 8.5.sp, color = TextSecondary, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Spacer(modifier = Modifier.height(2.dp))
            Text(value, fontSize = 10.5.sp, color = color, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

/**
 * High-performance hardware-accelerated Compose Canvas for Keplerian orbits.
 */
@Composable
private fun NativeComposeOrbitCanvas(
    primaryA: Double,
    primaryPeriod: Double,
    companionA: Double,
    companionPeriod: Double,
    companionTeqK: Double,
    isHz: Boolean,
    modifier: Modifier = Modifier
) {
    if (listOf(primaryA, primaryPeriod, companionA, companionPeriod).any { !it.isFinite() || it <= 0.0 }) {
        Text("Parametri orbitali indisponibili", color = TextSecondary, modifier = modifier)
        return
    }
    val infiniteTransition = rememberInfiniteTransition(label = "KeplerOrbits")

    // Primary planet cycle: 6 seconds for 1 revolution
    val primaryAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6000, easing = LinearEasing)
        ),
        label = "PrimaryAngle"
    )

    // Companion planet cycle: scaled by exact period ratio
    val companionDurationMs = (6000 * (companionPeriod / primaryPeriod)).toInt().coerceIn(1000, 60000)
    val companionAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = companionDurationMs, easing = LinearEasing)
        ),
        label = "CompanionAngle"
    )

    Canvas(modifier = modifier.padding(16.dp)) {
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        val center = Offset(centerX, centerY)

        val maxRadiusPx = (minOf(centerX, centerY) - 15f).coerceAtLeast(24f)
        val layout = computeSchematicOrbitLayout(
            primaryA = primaryA,
            companionA = companionA,
            companionTeqK = companionTeqK,
            maxRadiusPx = maxRadiusPx
        )

        val rPrimaryPx = layout.rPrimaryPx
        val rCompanionPx = layout.rCompanionPx

        // 1. Physical Habitable Zone Ring (drawn only if non-degenerate within plotted radius)
        if (layout.drawHzRing) {
            drawCircle(
                color = Color(0x1A00E676),
                radius = layout.hzOuterPx,
                center = center
            )
            drawCircle(
                color = Color(0xFF070B14),
                radius = layout.hzInnerPx,
                center = center
            )
            drawCircle(
                color = Color(0x4000E676),
                radius = layout.hzOuterPx,
                center = center,
                style = Stroke(width = 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)))
            )
        }

        // 2. Primary Planet Orbit
        drawCircle(
            color = Color(0x5506B6D4),
            radius = rPrimaryPx,
            center = center,
            style = Stroke(width = 1.2f)
        )

        // 3. Companion Planet Resonant Orbit
        drawCircle(
            color = Color(0x77D946EF),
            radius = rCompanionPx,
            center = center,
            style = Stroke(width = 1.2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
        )

        // 4. Central Host Star with Corona
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFF9C4), Color(0xFFFFD600), Color(0x00FFD600)),
                center = center,
                radius = 20f
            ),
            radius = 20f,
            center = center
        )
        drawCircle(
            color = Color(0xFFFFF9C4),
            radius = 6f,
            center = center
        )

        // 5. Primary Planet Marker
        val x1 = centerX + rPrimaryPx * cos(primaryAngle)
        val y1 = centerY + rPrimaryPx * sin(primaryAngle)
        drawCircle(
            color = Color(0xFF06B6D4),
            radius = 5f,
            center = Offset(x1, y1)
        )
        drawCircle(
            color = Color.White,
            radius = 5f,
            center = Offset(x1, y1),
            style = Stroke(width = 1f)
        )

        // 6. Companion Planet Marker
        val x2 = centerX + rCompanionPx * cos(companionAngle)
        val y2 = centerY + rCompanionPx * sin(companionAngle)
        drawCircle(
            color = Color(0xFFD946EF),
            radius = 6f,
            center = Offset(x2, y2)
        )
        drawCircle(
            color = Color.White,
            radius = 6f,
            center = Offset(x2, y2),
            style = Stroke(width = 1f)
        )
    }
}

internal data class SchematicOrbitLayout(
    val rPrimaryPx: Float,
    val rCompanionPx: Float,
    val hzInnerPx: Float,
    val hzOuterPx: Float,
    val drawHzRing: Boolean
)

internal fun computeSchematicOrbitLayout(
    primaryA: Double,
    companionA: Double,
    companionTeqK: Double,
    maxRadiusPx: Float
): SchematicOrbitLayout {
    require(maxRadiusPx.isFinite() && maxRadiusPx > 0f)
    val safeMaxR = maxRadiusPx
    require(primaryA.isFinite() && primaryA > 0.0 && companionA.isFinite() && companionA > 0.0)
    val safePrimaryA = primaryA
    val safeCompanionA = companionA
    val safeTeq = companionTeqK.takeIf { it.isFinite() && it > 10.0 } ?: 0.0
    val hzInnerAu = safeCompanionA * (safeTeq / 310.0) * (safeTeq / 310.0)
    val hzOuterAu = safeCompanionA * (safeTeq / 195.0) * (safeTeq / 195.0)
    val refMaxA = maxOf(safePrimaryA, safeCompanionA)
    val showHzRing = safeTeq > 0.0 && hzInnerAu.isFinite() && hzOuterAu.isFinite() && hzInnerAu <= refMaxA * 3.5

    val maxAu = maxOf(refMaxA, if (showHzRing) hzOuterAu else 0.0)
    val scale = safeMaxR / 1.2

    val rPrimaryPx = (safePrimaryA / maxAu * scale).toFloat()
    val rCompanionPx = (safeCompanionA / maxAu * scale).toFloat()

    val rawInnerPx = if (showHzRing) (hzInnerAu / maxAu * scale).toFloat() else 0f
    val rawOuterPx = if (showHzRing) (hzOuterAu / maxAu * scale).toFloat() else 0f
    val canDrawHz = showHzRing && hzOuterAu > hzInnerAu && rawInnerPx < safeMaxR - 2f && rawOuterPx > rawInnerPx + 2f

    return SchematicOrbitLayout(
        rPrimaryPx = rPrimaryPx,
        rCompanionPx = rCompanionPx,
        hzInnerPx = rawInnerPx.coerceAtMost(safeMaxR),
        hzOuterPx = rawOuterPx.coerceAtMost(safeMaxR),
        drawHzRing = canDrawHz
    )
}
