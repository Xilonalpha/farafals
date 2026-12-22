package com.synthesis.ui.screens.cosmology

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoGraph
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.components.ScientificMetricGrid
import com.synthesis.ui.components.ScientificMetricContent
import com.synthesis.ui.i18n.tr
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synthesis.engine.cosmology.BigBangCosmologyEngine
import com.synthesis.ui.theme.*
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.exp
import kotlin.math.ln

@Composable
fun BigBangUniverseScreen(
    modifier: Modifier = Modifier,
    engine: BigBangCosmologyEngine? = null
) {
    val solver = remember(engine) { engine ?: BigBangCosmologyEngine() }
    val uriHandler = LocalUriHandler.current

    // Logarithmic slider u = ln(1 + z) spanning z in [0, 5000.0] so out-of-domain (z > 1100) warning is inspectable
    val maxU = remember { ln(1.0 + 5000.0).toFloat() }
    var logRedshiftU by remember { mutableFloatStateOf(0f) }
    val currentZ = remember(logRedshiftU) {
        (exp(logRedshiftU.toDouble()) - 1.0).coerceIn(0.0, 5000.0)
    }

    val pendingSnapshot by produceState<com.synthesis.engine.cosmology.FlrwCosmologySnapshot?>(null,solver,currentZ) {
        value = withContext(Dispatchers.Default) { solver.evaluateAtRedshift(currentZ) { ensureActive() } }
    }
    val expansionCurve by produceState(emptyList<Pair<Double,Double>>(),solver) {
        value = withContext(Dispatchers.Default) { solver.computeExpansionCurve(samples = 48) { ensureActive() }.toList() }
    }
    val snapshot = pendingSnapshot
    if (snapshot == null) {
        CircularProgressIndicator(modifier=modifier)
        return
    }

    // produceState retains its last value across key changes. Never show
    // old physical values or a validity badge as if they match a new z.
    val snapshotMatchesSelection = snapshot.redshiftZ == currentZ
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Planck PR4 Header & Parameters
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.55f))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Public, contentDescription = null, tint = AccentCyan)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "MODELUL COSMOLOGIC BIG BANG (FLRW ΛCDM)",
                            style = MaterialTheme.typography.titleSmall,
                            color = AccentCyan,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Integrare numerică Friedmann • Planck 2018 (ΛCDM)",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }

                ScientificMetricGrid("cosmology_planck_metrics", count = 3) { index, cell, compact ->
                    when (index) {
                        0 -> CosmoParamChip("H₀", "${BigBangCosmologyEngine.H0_KM_S_MPC} km/s/Mpc", AccentCyan, cell, compact)
                        1 -> CosmoParamChip("Ωₘ / Ω_Λ", "0.315 / 0.685", AccentPurple, cell, compact)
                        else -> CosmoParamChip("VÂRSTĂ t₀", String.format(Locale.US, "%.2f Gyr", solver.currentUniverseAgeGyr), AccentGreen, cell, compact)
                    }
                }

                Surface(
                    color = Color(0xFF0F172A),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "H(z) = H₀ · √(Ωᵣ(1+z)⁴ + Ωₘ(1+z)³ + Ω_Λ)   •   T_CMB(z) = 2.7255·(1+z) K",
                        color = AccentCyan,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }

        // 2. Interactive Redshift Explorer & Benchmark Epochs
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, AccentPurple.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "EXPLORATOR REDSHIFT COSMIC (z)",
                        color = AccentPurple,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelLarge
                    )
                    Surface(
                        color = AccentPurple.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = if (currentZ < 10.0) {
                                String.format(Locale.US, "z = %.2f", currentZ)
                            } else {
                                String.format(Locale.US, "z = %.1f", currentZ)
                            },
                            color = Color.White,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Slider(
                    value = logRedshiftU,
                    onValueChange = { logRedshiftU = it },
                    valueRange = 0f..maxU,
                    colors = SliderDefaults.colors(
                        thumbColor = AccentCyan,
                        activeTrackColor = AccentCyan,
                        inactiveTrackColor = Color(0xFF1E293B)
                    )
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    solver.epochs.forEach { epoch ->
                        val isNear = kotlin.math.abs(currentZ - epoch.redshiftZ) < (0.08 * (1.0 + epoch.redshiftZ))
                        FilterChip(
                            selected = isNear,
                            onClick = {
                                logRedshiftU = ln(1.0 + epoch.redshiftZ).toFloat().coerceIn(0f, maxU)
                            },
                            label = { Text(epoch.name, fontSize = 11.sp) }
                        )
                    }
                }
                // The out-of-domain example must remain reachable without
                // scrolling a nested horizontal list, especially in landscape
                // with enlarged fonts. Keep the epoch list above unchanged.
                FilterChip(
                    selected = currentZ > 1100.0,
                    modifier = Modifier.fillMaxWidth().testTag("cosmology_pre_recombination"),
                    onClick = {
                        logRedshiftU = ln(1.0 + 2000.0).toFloat().coerceIn(0f, maxU)
                    },
                    label = { Text("Pre-Recombinare (z = 2000)", fontSize = 11.sp) }
                )

                if (!snapshotMatchesSelection) {
                    Column(modifier = Modifier.fillMaxWidth().testTag("cosmology_pending_result").padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text("Calcul pentru redshift-ul selectat în curs; rezultatele anterioare nu sunt afișate.",
                            color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    if (!snapshot.isWithinValidatedDomain && snapshot.domainWarning != null) {
                        Surface(
                            color = AccentAmber.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.65f)),
                            modifier = Modifier.fillMaxWidth().testTag("cosmology_extrapolation_warning")
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "EXTRAPOLARE ÎN AFARA DOMENIULUI VALIDAT (z > 1100)",
                                    color = AccentAmber,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Text(
                                    snapshot.domainWarning ?: "",
                                    color = Color.White,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    } else {
                        Text(
                            "Domeniu FLRW validat (z ≤ 1100, eră post-recombinare CMB)",
                            modifier = Modifier.testTag("cosmology_validated_domain"),
                            color = AccentGreen,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    // Active dominant era badge
                    Surface(
                        color = Color(0xFF0F172A),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("REGIM DOMINANT", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                Text(snapshot.dominantEraLabel, color = AccentAmber, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                            }
                            CosmoDensityBar("Materie Ωₘ(z)", snapshot.matterDensityFractionAtZ, AccentCyan)
                            CosmoDensityBar("Energie Întunecată Ω_Λ(z)", snapshot.darkEnergyFractionAtZ, AccentPurple)
                            CosmoDensityBar("Radiație Ωᵣ(z)", snapshot.radiationFractionAtZ, AccentAmber)
                        }
                    }

                    // Live Computed Metrics Grid
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CosmoMetricCard(
                            label = "VÂRSTA UNIVERSULUI t(z)",
                            value = formatCosmicAge(snapshot.ageAtZBillionYears),
                            sub = String.format(Locale.US, "Lookback: %.2f Gyr", snapshot.lookbackTimeBillionYears),
                            color = AccentGreen,
                            modifier = Modifier.weight(1f)
                        )
                        CosmoMetricCard(
                            label = "TEMPERATURĂ CMB",
                            value = String.format(Locale.US, "%.2f K", snapshot.cmbTempKelvin),
                            sub = String.format(Locale.US, "Factor scară a = %.4f", snapshot.scaleFactorA),
                            color = AccentAmber,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CosmoMetricCard(
                            label = "PARAMETRU HUBBLE H(z)",
                            value = if (snapshot.hubbleParameterKmSMpc < 10_000.0) {
                                String.format(Locale.US, "%.1f", snapshot.hubbleParameterKmSMpc)
                            } else {
                                String.format(Locale.US, "%.2e", snapshot.hubbleParameterKmSMpc)
                            },
                            sub = "km / s / Mpc",
                            color = AccentCyan,
                            modifier = Modifier.weight(1f)
                        )
                        CosmoMetricCard(
                            label = "DISTANȚĂ COMOVING D_C",
                            value = String.format(Locale.US, "%.0f Mpc", snapshot.comovingDistanceMpc),
                            sub = String.format(Locale.US, "%.2f Gpc (%.2f Gly)", snapshot.comovingDistanceMpc / 1000.0, snapshot.comovingDistanceMpc * 3.26156 / 1000.0),
                            color = Color.White,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CosmoMetricCard(
                            label = "DISTANȚĂ LUMINOZITATE D_L",
                            value = if (snapshot.luminosityDistanceMpc < 100_000.0) {
                                String.format(Locale.US, "%.0f Mpc", snapshot.luminosityDistanceMpc)
                            } else {
                                String.format(Locale.US, "%.2e Mpc", snapshot.luminosityDistanceMpc)
                            },
                            sub = "D_L = (1+z) · D_C",
                            color = AccentPurple,
                            modifier = Modifier.weight(1f)
                        )
                        CosmoMetricCard(
                            label = "DISTANȚĂ UNGHIULARĂ D_A",
                            value = String.format(Locale.US, "%.1f Mpc", snapshot.angularDiameterDistanceMpc),
                            sub = "D_A = D_C / (1+z)",
                            color = AccentCyan,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 3. Friedmann Scale Factor Expansion Curve a(t) Canvas
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, DarkBorder)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoGraph, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "CURBA DE EXPANSIUNE FRIEDMANN a(t) (z ≤ 1100)",
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
                Text(
                    "Punctul evidențiat indică poziția redshift-ului selectat pe traiectoria factorului de scară a(t) = 1/(1+z).",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF070C16))
                        .padding(12.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val maxT = solver.currentUniverseAgeGyr.coerceAtLeast(13.8)
                        val padLeft = 12f
                        val padRight = 12f
                        val padTop = 10f
                        val padBottom = 14f
                        val plotW = size.width - padLeft - padRight
                        val plotH = size.height - padTop - padBottom

                        // Gridlines
                        for (g in 0..4) {
                            val y = padTop + plotH * (g / 4f)
                            drawLine(
                                color = Color(0xFF1E293B),
                                start = Offset(padLeft, y),
                                end = Offset(size.width - padRight, y),
                                strokeWidth = 1f
                            )
                        }

                        // Expansion curve path
                        val path = Path()
                        expansionCurve.forEachIndexed { idx, (tGyr, aVal) ->
                            val x = padLeft + (tGyr / maxT).toFloat().coerceIn(0f, 1f) * plotW
                            val y = padTop + (1f - aVal.toFloat().coerceIn(0f, 1f)) * plotH
                            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(
                            path = path,
                            color = AccentCyan,
                            style = Stroke(width = 4f)
                        )

                        if (snapshotMatchesSelection && snapshot.isWithinValidatedDomain && expansionCurve.isNotEmpty()) {
                            // Highlight selected epoch point
                            val selX = padLeft + (snapshot.ageAtZBillionYears / maxT).toFloat().coerceIn(0f, 1f) * plotW
                            val selY = padTop + (1f - snapshot.scaleFactorA.toFloat().coerceIn(0f, 1f)) * plotH
                            drawLine(
                                color = AccentAmber.copy(alpha = 0.45f),
                                start = Offset(selX, padTop),
                                end = Offset(selX, padTop + plotH),
                                strokeWidth = 2f
                            )
                            drawCircle(color = AccentAmber, radius = 9f, center = Offset(selX, selY))
                            drawCircle(color = Color.White, radius = 4f, center = Offset(selX, selY))
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Originea axei (t = 0)", color = TextSecondary, fontSize = 10.sp)
                    if (snapshotMatchesSelection)
                        Text("t(z) = ${formatCosmicAge(snapshot.ageAtZBillionYears)}", color = AccentAmber, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text("Prezent (a=1)", color = TextSecondary, fontSize = 10.sp)
                }
            }
        }

        // 4. Cosmic Epochs Reference Catalog & Official Portals
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, DarkBorder)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "EPOCI COSMICE DE REFERINȚĂ (PLANCK & JWST)",
                    color = AccentAmber,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                solver.epochs.forEach { ep ->
                    Surface(
                        onClick = { logRedshiftU = ln(1.0 + ep.redshiftZ).toFloat().coerceIn(0f, maxU) },
                        color = Color(0xFF0F172A),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(ep.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text(ep.referenceSource, color = AccentCyan, fontSize = 10.sp)
                            }
                            Text(ep.summary, color = TextSecondary, fontSize = 11.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "ESA Planck Legacy" to "https://pla.esac.esa.int/",
                        "NASA LAMBDA CMB" to "https://lambda.gsfc.nasa.gov/",
                        "JWST Deep Field" to "https://webbtelescope.org/"
                    ).forEach { (label, url) ->
                        AssistChip(
                            onClick = { runCatching { uriHandler.openUri(url) } },
                            label = { Text(label, color = AccentCyan, fontSize = 11.sp) },
                            leadingIcon = {
                                Icon(Icons.Default.OpenInNew, contentDescription = tr(label), tint = AccentCyan, modifier = Modifier.size(14.dp))
                            },
                            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.45f))
                        )
                    }
                }
            }
        }
    }
}

private fun formatCosmicAge(ageGyr: Double): String {
    return when {
        ageGyr >= 1.0 -> String.format(Locale.US, "%.2f Gyr", ageGyr)
        ageGyr >= 0.001 -> String.format(Locale.US, "%.1f Myr", ageGyr * 1000.0)
        else -> String.format(Locale.US, "%.0f kyr", ageGyr * 1_000_000.0)
    }
}

@Composable
private fun CosmoParamChip(label: String, value: String, color: Color, modifier: Modifier, compact: Boolean) {
    Surface(
        color = Color(0xFF0F172A),
        shape = RoundedCornerShape(8.dp),
        modifier = modifier
    ) {
        ScientificMetricContent(compact, Modifier.padding(8.dp)) {
            Text(label, color = TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Text(value, color = color, fontWeight = FontWeight.Bold, fontSize = 11.sp)
        }
    }
}

@Composable
private fun CosmoMetricCard(
    label: String,
    value: String,
    sub: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xFF0A111F),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Color(0xFF1E293B)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, color = TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Text(value, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            Text(sub, color = TextSecondary, fontSize = 10.sp)
        }
    }
}

@Composable
private fun CosmoDensityBar(label: String, fraction: Double, color: Color) {
    val pct = (fraction * 100.0).coerceIn(0.0, 100.0)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = TextSecondary, fontSize = 10.sp)
            Text(String.format(Locale.US, "%.1f%%", pct), color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        LinearProgressIndicator(
            progress = { (fraction.toFloat()).coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = color,
            trackColor = Color(0xFF1E293B)
        )
    }
}
