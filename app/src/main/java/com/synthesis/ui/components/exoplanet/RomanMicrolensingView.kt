package com.synthesis.ui.components.exoplanet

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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.JsonParser
import com.synthesis.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.log10
import kotlin.math.sqrt

internal data class LiveNasaMicrolensPlanet(
    val name: String,
    val facility: String,
    val discYear: Int?,
    val massEarth: Double?,
    val distPc: Double?,
    val semiMajorAu: Double?
)

internal sealed class MicrolensingArchiveState {
    data object Loading : MicrolensingArchiveState()
    data class Success(val planets: List<LiveNasaMicrolensPlanet>) : MicrolensingArchiveState()
    data object Empty : MicrolensingArchiveState()
    data class Error(val message: String) : MicrolensingArchiveState()
}

internal fun parseLiveMicrolensingJson(json: String): List<LiveNasaMicrolensPlanet> {
    val arr = JsonParser.parseString(json).asJsonArray
    return arr.mapNotNull { el ->
        val o = el.asJsonObject
        val n = o.get("pl_name")?.takeIf { !it.isJsonNull }?.asString ?: return@mapNotNull null
        // SYN-411: Never substitute discovery method "Microlensing" when disc_facility is absent
        val rawFacility = o.get("disc_facility")?.takeIf { !it.isJsonNull }?.asString?.trim()
        LiveNasaMicrolensPlanet(
            name = n,
            facility = rawFacility?.takeIf { it.isNotEmpty() } ?: "Observator necunoscut",
            discYear = o.get("disc_year")?.takeIf { !it.isJsonNull }?.asInt,
            massEarth = o.get("pl_bmasse")?.takeIf { !it.isJsonNull }?.asDouble,
            distPc = o.get("sy_dist")?.takeIf { !it.isJsonNull }?.asDouble,
            semiMajorAu = o.get("pl_orbsmax")?.takeIf { !it.isJsonNull }?.asDouble
        )
    }
}

private data class MicrolensingBenchmark(
    val name: String,
    val lensMassSolar: Float,
    val lensDistanceKpc: Float,
    val sourceDistanceKpc: Float,
    val impactU0: Float,
    val planetSummary: String,
    val reference: String
)

private val PUBLISHED_MICROLENSING_BENCHMARKS = listOf(
    MicrolensingBenchmark(
        name = "OGLE-2005-BLG-390Lb",
        lensMassSolar = 0.22f,
        lensDistanceKpc = 6.6f,
        sourceDistanceKpc = 8.0f,
        impactU0 = 0.36f,
        planetSummary = "Estimare istorică prin modelul de microlentilă: ~5.5 M⊕, separare proiectată ~2.6 AU.",
        reference = "Beaulieu et al. (2006), Nature"
    ),
    MicrolensingBenchmark(
        name = "OGLE-2016-BLG-1195Lb",
        lensMassSolar = 0.62f,
        lensDistanceKpc = 7.45f,
        sourceDistanceKpc = 8.0f,
        impactU0 = 0.53f,
        planetSummary = "Urmărire Keck: estimare 10.08 ± 1.18 M⊕, lentilă 0.62 ± 0.05 M☉, separare proiectată 2.24 ± 0.21 AU, D_L = 7.45 ± 0.55 kpc. Soluția Spitzer 2017 (1.43 M⊕) este istorică, nu o valoare unică validată.",
        reference = "Vandorou et al. (2025), doi:10.3847/1538-3881/adcec2"
    ),
    MicrolensingBenchmark(
        name = "MOA-2007-BLG-192Lb",
        lensMassSolar = 0.084f,
        lensDistanceKpc = 1.0f,
        sourceDistanceKpc = 8.0f,
        impactU0 = 0.14f,
        planetSummary = "Super-Pământ de ~3.3 M⊕ la ~0.62 AU de o stea de masă foarte mică.",
        reference = "Bennett et al. (2008), ApJ"
    )
)

object PaczynskiMicrolensingPhysics {
    const val KAPPA_MAS_PER_SOLAR_MASS = 8.144
    const val AU_PER_KMS_IN_DAYS = 1731.4568

    fun magnification(u: Double): Double {
        require(u.isFinite() && u > 0.0) { "Impact parameter u must be finite and > 0 (got $u)" }
        val result = if (u >= 1.0) {
            val inv = 1.0 / u
            (1.0 + 2.0 * inv * inv) / sqrt(1.0 + 4.0 * inv * inv)
        } else {
            (u * u + 2.0) / (u * sqrt(u * u + 4.0))
        }
        require(result.isFinite()) { "Magnification outside representable range" }
        return result
    }

    fun relativeParallaxMas(lensDistanceKpc: Double, sourceDistanceKpc: Double): Double {
        require(lensDistanceKpc.isFinite() && sourceDistanceKpc.isFinite() && lensDistanceKpc > 0.0 && sourceDistanceKpc > lensDistanceKpc) {
            "Lens distance ($lensDistanceKpc kpc) must be positive and strictly less than source distance ($sourceDistanceKpc kpc)"
        }
        return (1.0 / lensDistanceKpc) - (1.0 / sourceDistanceKpc)
    }

    fun einsteinAngleMas(lensMassSolar: Double, lensDistanceKpc: Double, sourceDistanceKpc: Double): Double {
        require(lensMassSolar.isFinite() && lensMassSolar > 0.0) { "Lens mass must be positive" }
        val piRel = relativeParallaxMas(lensDistanceKpc, sourceDistanceKpc)
        val result = sqrt(KAPPA_MAS_PER_SOLAR_MASS) * sqrt(lensMassSolar) * sqrt(piRel)
        require(result.isFinite() && result > 0.0) { "Einstein angle outside representable range" }
        return result
    }

    fun einsteinRadiusAu(thetaEMas: Double, lensDistanceKpc: Double): Double {
        require(thetaEMas.isFinite() && thetaEMas > 0.0 && lensDistanceKpc.isFinite() && lensDistanceKpc > 0.0)
        return (thetaEMas * lensDistanceKpc).also { require(it.isFinite() && it > 0.0) }
    }

    fun crossingTimeDays(radiusEAu: Double, relativeVelocityKmS: Double): Double {
        require(relativeVelocityKmS.isFinite() && relativeVelocityKmS > 0.0) { "Transverse velocity must be positive" }
        require(radiusEAu.isFinite() && radiusEAu > 0.0) { "Einstein radius must be positive" }
        return ((radiusEAu / relativeVelocityKmS) * AU_PER_KMS_IN_DAYS).also { require(it.isFinite() && it > 0.0) }
    }

    /** Positive brightening amplitude +2.5 * log10(A) (brighter = larger positive number). */
    fun brighteningAmplitudeMag(magnification: Double): Double {
        require(magnification.isFinite() && magnification > 0.0) { "Magnification must be positive" }
        return 2.5 * log10(magnification)
    }

    /** SYN-408: Standard astronomical magnitude change Δm = -2.5 * log10(A) (negative = brighter). */
    fun astronomicalDeltaMagnitude(magnification: Double): Double {
        require(magnification.isFinite() && magnification > 0.0) { "Magnification must be positive" }
        return -2.5 * log10(magnification)
    }

    /** Backwards-compatible alias for brightening amplitude (+2.5 log10 A). */
    fun deltaMagnitude(magnification: Double): Double = brighteningAmplitudeMag(magnification)

    fun sampleLightCurve(u0: Double, steps: Int = 80): List<Pair<Double, Double>> {
        require(u0.isFinite() && u0 > 0.0) { "u0 must be positive" }
        require(steps >= 2) { "steps must be >= 2" }
        return (0..steps).map { i ->
            val tau = -2.5 + 5.0 * (i.toDouble() / steps)
            val u = sqrt(u0 * u0 + tau * tau)
            tau to magnification(u)
        }
    }
}

@Composable
fun RomanMicrolensingView(
    modifier: Modifier = Modifier,
    engine: Any? = null
) {
    val uriHandler = LocalUriHandler.current

    var lensMassSolar by remember { mutableFloatStateOf(0.22f) }
    var lensDistanceKpc by remember { mutableFloatStateOf(6.6f) }
    var impactU0 by remember { mutableFloatStateOf(0.36f) }
    var relativeVelocityKmS by remember { mutableFloatStateOf(150f) } // SYN-407: User-adjustable transverse velocity assumption
    val sourceDistanceKpc = 8.0

    // Exact Paczynski (1986) relativistic Einstein ring calculations
    val piRelMas = remember(lensDistanceKpc) {
        PaczynskiMicrolensingPhysics.relativeParallaxMas(
            lensDistanceKpc.toDouble().coerceIn(0.1, sourceDistanceKpc - 0.1),
            sourceDistanceKpc
        )
    }
    val thetaEMas = remember(lensMassSolar, lensDistanceKpc) {
        PaczynskiMicrolensingPhysics.einsteinAngleMas(
            lensMassSolar.toDouble().coerceAtLeast(1e-4),
            lensDistanceKpc.toDouble().coerceIn(0.1, sourceDistanceKpc - 0.1),
            sourceDistanceKpc
        )
    }
    val radiusEAu = remember(thetaEMas, lensDistanceKpc) {
        PaczynskiMicrolensingPhysics.einsteinRadiusAu(thetaEMas, lensDistanceKpc.toDouble())
    }
    val crossingTimeDays = remember(radiusEAu, relativeVelocityKmS) {
        PaczynskiMicrolensingPhysics.crossingTimeDays(radiusEAu, relativeVelocityKmS.toDouble().coerceAtLeast(10.0))
    }
    val peakMagnification = remember(impactU0) {
        PaczynskiMicrolensingPhysics.magnification(impactU0.toDouble().coerceAtLeast(0.02))
    }
    val astronomicalDeltaMag = remember(peakMagnification) {
        PaczynskiMicrolensingPhysics.astronomicalDeltaMagnitude(peakMagnification)
    }

    // Paczynski light curve A(t) sampled from -2.5 t_E to +2.5 t_E
    val lightCurveSamples = remember(impactU0) {
        PaczynskiMicrolensingPhysics.sampleLightCurve(impactU0.toDouble().coerceAtLeast(0.02), steps = 80)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Mission Overview Card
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
                    Text(
                        "ARHIVĂ MICROLENTILE OGLE / MOA / KMTNet (NASA)",
                        style = MaterialTheme.typography.titleSmall,
                        color = AccentCyan,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    "Analiză exclusiv pe arhive reale active (OGLE, MOA, KMTNet din NASA Exoplanet Archive) și ecuațiile relativiste exacte ale inelului Einstein (Paczyński 1986).",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )

                Surface(
                    color = Color(0xFF0F172A),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "ECUAȚII RELATIVISTE PACZYŃSKI (1986)",
                            color = AccentAmber,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "θ_E = √(κ · M_L · π_rel),   A(u) = (u² + 2) / (u · √(u² + 4))",
                            color = AccentCyan,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        // 2. Interactive Relativistic Microlensing Calculator
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, AccentPurple.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "CALCULATOR INEL EINSTEIN & CURBĂ PACZYŃSKI",
                    color = AccentPurple,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )

                // Preset buttons from published discoveries
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PUBLISHED_MICROLENSING_BENCHMARKS.forEach { bm ->
                        FilterChip(
                            selected = kotlin.math.abs(lensMassSolar - bm.lensMassSolar) < 0.01f &&
                                kotlin.math.abs(impactU0 - bm.impactU0) < 0.02f &&
                                kotlin.math.abs(lensDistanceKpc - bm.lensDistanceKpc) < 0.01f,
                            onClick = {
                                lensMassSolar = bm.lensMassSolar
                                lensDistanceKpc = bm.lensDistanceKpc
                                impactU0 = bm.impactU0
                            },
                            label = { Text(bm.name, fontSize = 11.sp) }
                        )
                    }
                }

                // Sliders
                Column {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Masa Lentilei M_L", color = TextSecondary, fontSize = 11.sp)
                        Text(String.format(Locale.US, "%.2f M☉", lensMassSolar), color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                    Slider(
                        value = lensMassSolar,
                        onValueChange = { lensMassSolar = it },
                        valueRange = 0.05f..2.0f
                    )
                }

                Column {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Distanța Lentilei D_L (Sursă la 8.0 kpc)", color = TextSecondary, fontSize = 11.sp)
                        Text(String.format(Locale.US, "%.1f kpc", lensDistanceKpc), color = AccentGreen, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                    Slider(
                        value = lensDistanceKpc,
                        onValueChange = { lensDistanceKpc = it },
                        valueRange = 1.0f..7.5f
                    )
                }

                Column {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Parametru de Impact u₀", color = TextSecondary, fontSize = 11.sp)
                        Text(String.format(Locale.US, "%.2f θ_E", impactU0), color = AccentAmber, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                    Slider(
                        value = impactU0,
                        onValueChange = { impactU0 = it },
                        valueRange = 0.05f..1.20f
                    )
                }

                Column {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Viteză Transversală v⊥ (ipoteză model t_E)", color = TextSecondary, fontSize = 11.sp)
                        Text(String.format(Locale.US, "%.0f km/s", relativeVelocityKmS), color = AccentPurple, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    }
                    Slider(
                        value = relativeVelocityKmS,
                        onValueChange = { relativeVelocityKmS = it },
                        valueRange = 40f..300f
                    )
                }

                // Metrics Row 1
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MicrolensStatBox(
                        label = "RAZĂ UNGHIULARĂ θ_E",
                        value = String.format(Locale.US, "%.3f mas", thetaEMas),
                        color = AccentCyan,
                        modifier = Modifier.weight(1f)
                    )
                    MicrolensStatBox(
                        label = "RAZĂ FIZICĂ R_E",
                        value = String.format(Locale.US, "%.2f AU", radiusEAu),
                        color = AccentGreen,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Metrics Row 2
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MicrolensStatBox(
                        label = "AMPLIFICARE MAX A_max (Δm = -2.5 log10 A)",
                        value = String.format(Locale.US, "%.2fx (Δm=%.2f mag)", peakMagnification, astronomicalDeltaMag),
                        color = AccentAmber,
                        modifier = Modifier.weight(1f)
                    )
                    MicrolensStatBox(
                        label = "t_E MODELAT (v⊥=${relativeVelocityKmS.toInt()} km/s)",
                        value = String.format(Locale.US, "%.1f zile", crossingTimeDays),
                        color = AccentPurple,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // 3. Paczynski Light-Curve Plotter
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, DarkBorder)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoGraph, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "CURBĂ DE LUMINĂ PACZYŃSKI A(t)",
                        color = AccentAmber,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF070C16))
                        .padding(12.dp)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val maxAmp = (peakMagnification * 1.1).coerceAtLeast(2.0)
                        val minAmp = 1.0
                        val pad = 10f
                        val w = size.width - pad * 2
                        val h = size.height - pad * 2

                        // Baseline A = 1
                        drawLine(
                            color = Color(0xFF334155),
                            start = Offset(pad, pad + h),
                            end = Offset(pad + w, pad + h),
                            strokeWidth = 1.5f
                        )
                        // Center t = t0 line
                        drawLine(
                            color = AccentAmber.copy(alpha = 0.35f),
                            start = Offset(pad + w / 2f, pad),
                            end = Offset(pad + w / 2f, pad + h),
                            strokeWidth = 1.5f
                        )

                        val path = Path()
                        lightCurveSamples.forEachIndexed { idx, (tau, amp) ->
                            val x = pad + ((tau + 2.5) / 5.0).toFloat().coerceIn(0f, 1f) * w
                            val normY = ((amp - minAmp) / (maxAmp - minAmp)).toFloat().coerceIn(0f, 1f)
                            val y = pad + (1f - normY) * h
                            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path = path, color = AccentCyan, style = Stroke(width = 4f))

                        // Peak dot
                        val peakNormY = ((peakMagnification - minAmp) / (maxAmp - minAmp)).toFloat().coerceIn(0f, 1f)
                        drawCircle(
                            color = AccentAmber,
                            radius = 7f,
                            center = Offset(pad + w / 2f, pad + (1f - peakNormY) * h)
                        )
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("-2.5 t_E", color = TextSecondary, fontSize = 10.sp)
                    Text("Vârf t₀ (A = ${String.format(Locale.US, "%.2f", peakMagnification)}x)", color = AccentAmber, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text("+2.5 t_E", color = TextSecondary, fontSize = 10.sp)
                }
            }
        }

        // 4. Published OGLE/MOA Reference Catalog & Official Portals
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, DarkBorder)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "SCENARII IDEALIZATE (D_S = 8.0 kpc, v⊥ și u₀ de scenariu; curbele nu sunt observații)",
                    color = AccentGreen,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp
                )
                PUBLISHED_MICROLENSING_BENCHMARKS.forEach { bm ->
                    Surface(
                        onClick = {
                            lensMassSolar = bm.lensMassSolar
                            lensDistanceKpc = bm.lensDistanceKpc
                            impactU0 = bm.impactU0
                        },
                        color = Color(0xFF0F172A),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(bm.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text(bm.reference, color = AccentCyan, fontSize = 10.sp)
                            }
                            Text(bm.planetSummary, color = TextSecondary, fontSize = 11.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // SYN-410: Separate Loading / Success / Empty / Error states cleanly
                var archiveState by remember { mutableStateOf<MicrolensingArchiveState>(MicrolensingArchiveState.Loading) }
                LaunchedEffect(Unit) {
                    archiveState = withContext(Dispatchers.IO) {
                        try {
                            val adql = "SELECT TOP 8 pl_name,disc_facility,disc_year,pl_bmasse,sy_dist,pl_orbsmax " +
                                "FROM pscomppars WHERE discoverymethod='Microlensing' ORDER BY disc_year DESC"
                            val url = URL("https://exoplanetarchive.ipac.caltech.edu/TAP/sync?query=${URLEncoder.encode(adql, "UTF-8")}&format=json")
                            val conn = (url.openConnection() as HttpURLConnection).apply {
                                connectTimeout = 12_000
                                readTimeout = 12_000
                                setRequestProperty("User-Agent", "SynthesisScienceApp/7.0")
                            }
                            try {
                                val code = conn.responseCode
                                if (code !in 200..299) {
                                    MicrolensingArchiveState.Error("HTTP $code de la NASA Exoplanet Archive TAP")
                                } else {
                                    val text = conn.inputStream.bufferedReader().use { it.readText() }
                                    val parsed = parseLiveMicrolensingJson(text)
                                    if (parsed.isEmpty()) MicrolensingArchiveState.Empty
                                    else MicrolensingArchiveState.Success(parsed)
                                }
                            } finally {
                                conn.disconnect()
                            }
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            MicrolensingArchiveState.Error(e.message ?: "Eroare rețea/timeout NASA TAP")
                        }
                    }
                }

                Text(
                    "CATALOG LIVE NASA EXOPLANET ARCHIVE (MICROLENSING)",
                    color = AccentCyan,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp
                )
                when (val state = archiveState) {
                    is MicrolensingArchiveState.Loading -> {
                        Text("Se încarcă ultimele planete OGLE/MOA/KMTNet din NASA TAP...", color = TextSecondary, fontSize = 11.sp)
                    }
                    is MicrolensingArchiveState.Error -> {
                        Text("Eroare conexiune NASA TAP: ${state.message}", color = AccentAmber, fontSize = 11.sp)
                    }
                    is MicrolensingArchiveState.Empty -> {
                        Text("Interogarea NASA TAP a reușit (HTTP 200), dar nu a returnat înregistrări.", color = TextSecondary, fontSize = 11.sp)
                    }
                    is MicrolensingArchiveState.Success -> {
                        state.planets.forEach { p ->
                            Surface(
                                color = Color(0xFF0A111F),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(p.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.5.sp)
                                        Text("${p.facility} (${p.discYear ?: "N/A"})", color = AccentAmber, fontSize = 10.sp)
                                    }
                                    Text(
                                        "Masă: ${p.massEarth?.let { String.format(Locale.US, "%.1f M⊕", it) } ?: "N/A"} | " +
                                            "Separație: ${p.semiMajorAu?.let { String.format(Locale.US, "%.2f AU", it) } ?: "N/A"} | " +
                                            "Distanță: ${p.distPc?.let { String.format(Locale.US, "%.2f kpc", it / 1000.0) } ?: "N/A"}",
                                        color = TextSecondary,
                                        fontSize = 10.5.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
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
                    val links = listOf(
                        "NASA Microlensing Catalog" to "https://exoplanetarchive.ipac.caltech.edu/cgi-bin/TblView/nph-tblView?app=ExoTbls&config=ML",
                        "OGLE EWS Alerts" to "https://ogle.astrouw.edu.pl/ogle4/ews/ews.html",
                        "MOA Microlensing" to "https://www.massey.ac.nz/~iabond/moa/alerts/",
                        "KMTNet Survey" to "https://kmtnet.kasi.re.kr/kmtnet-eng/"
                    )
                    links.forEach { (label, url) ->
                        AssistChip(
                            onClick = { runCatching { uriHandler.openUri(url) } },
                            label = { Text(label, color = AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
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

@Composable
private fun MicrolensStatBox(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xFF0A111F),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, Color(0xFF1E293B)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, color = TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Text(value, color = color, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
        }
    }
}
