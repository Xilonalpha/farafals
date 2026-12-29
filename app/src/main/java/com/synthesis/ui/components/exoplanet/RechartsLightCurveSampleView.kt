package com.synthesis.ui.components.exoplanet

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synthesis.domain.model.exoplanet.FramePhotometrySample
import com.synthesis.ui.theme.AccentCyan
import com.synthesis.ui.theme.AccentGreen
import com.synthesis.ui.theme.DarkSurface
import com.synthesis.ui.theme.TextSecondary
import java.util.Locale
import kotlin.math.sqrt

@Composable
fun RechartsLightCurveSampleView(
    modifier: Modifier = Modifier,
    samplePoints: List<Any> = emptyList()
) {
    val samples = remember(samplePoints) {
        // SYN-381: Filter finite positive fluxes and sort chronologically before plotting
        samplePoints.filterIsInstance<FramePhotometrySample>()
            .filter { it.normalizedFlux.isFinite() && it.normalizedFlux > 0.0 && it.timeMinutes.isFinite() }
            .sortedBy { it.timeMinutes }
            .distinctBy { it.timeMinutes }
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(8.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Curbă de Lumină Fotometrică",
                style = MaterialTheme.typography.titleSmall,
                color = AccentCyan,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))

            if (samples.isEmpty()) {
                Text(
                    text = "Așteptare date fotometrice reale (0 cadre măsurate).",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            } else {
                val fluxes = samples.map { it.normalizedFlux }
                val times = samples.map { it.timeMinutes }
                val minT = times.minOrNull() ?: 0.0
                val maxT = times.maxOrNull() ?: 0.0
                val spanT = (maxT - minT).coerceAtLeast(1e-6)

                val minF = (fluxes.minOrNull() ?: 0.99).coerceAtMost(1.0)
                val maxF = (fluxes.maxOrNull() ?: 1.01).coerceAtLeast(1.0)
                val padF = ((maxF - minF) * 0.15).coerceAtLeast(0.002)
                val yMin = minF - padF
                val yMax = maxF + padF
                val ySpan = (yMax - yMin).coerceAtLeast(1e-6)

                val meanFlux = fluxes.average()
                // SYN-380: Do not report RMS=0 noise for N<2; report sample noise estimate only when N>=2
                val noiseText = if (fluxes.size >= 2) {
                    val sampleVar = fluxes.sumOf { (it - meanFlux) * (it - meanFlux) } / (fluxes.size - 1).toDouble()
                    if (sampleVar.isFinite() && sampleVar > 0.0) String.format(Locale.US, "σ_sample=%.4f", sqrt(sampleVar)) else "Dispersie nedeterminată"
                } else {
                    "Zgomot: insuficient (<2 cadre)"
                }

                Text(
                    text = String.format(
                        Locale.US,
                        "%d cadre · Δt=%.2f min · Flux mediu=%.5f · %s",
                        samples.size,
                        maxT - minT,
                        meanFlux,
                        noiseText
                    ),
                    fontSize = 11.sp,
                    color = TextSecondary
                )

                Spacer(modifier = Modifier.height(8.dp))

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                ) {
                    val w = size.width
                    val h = size.height

                    // Baseline flux = 1.0 reference line
                    val baselineY = (h - ((1.0 - yMin) / ySpan) * h).toFloat().coerceIn(0f, h)
                    drawLine(
                        color = Color(0x55FFFFFF),
                        start = Offset(0f, baselineY),
                        end = Offset(w, baselineY),
                        strokeWidth = 1.5f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f))
                    )

                    // SYN-381: Break connecting segments across large temporal gaps (> 3.5x median cadence)
                    val dts = (1 until samples.size)
                        .map { samples[it].timeMinutes - samples[it - 1].timeMinutes }
                        .filter { it > 0.0 }
                        .sorted()
                    val gapThreshold = if (dts.size >= 3) {
                        val median = dts[(dts.size - 1) / 2] / 2.0 + dts[dts.size / 2] / 2.0
                        median * 3.5
                    } else 0.0 // Insufficient cadence evidence: show points without connecting them.

                    val path = Path()
                    samples.forEachIndexed { idx, sample ->
                        val px = if (samples.size == 1) w / 2f else (((sample.timeMinutes - minT) / spanT) * w).toFloat().coerceIn(0f, w)
                        val py = (h - ((sample.normalizedFlux - yMin) / ySpan) * h).toFloat().coerceIn(0f, h)
                        val hasGap = idx > 0 && (sample.timeMinutes - samples[idx - 1].timeMinutes) > gapThreshold
                        if (idx == 0 || hasGap) path.moveTo(px, py) else path.lineTo(px, py)
                        drawCircle(
                            color = AccentGreen,
                            radius = 3.2f,
                            center = Offset(px, py)
                        )
                    }
                    if (samples.size > 1) {
                        drawPath(
                            path = path,
                            color = AccentCyan,
                            style = Stroke(width = 2.2f)
                        )
                    }
                }
            }
        }
    }
}
