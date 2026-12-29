package com.synthesis.ui.components.exoplanet

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.synthesis.domain.model.exoplanet.PeriodicTransitDetectionResult
import com.synthesis.domain.model.exoplanet.TransitContactCoverage
import com.synthesis.ui.theme.DarkSurface
import com.synthesis.ui.theme.AccentCyan
import com.synthesis.ui.theme.TextSecondary

@Composable
fun PeriodicTransitAnalysisCard(
    modifier: Modifier = Modifier,
    result: PeriodicTransitDetectionResult? = null,
    onRunPeriodicBlsScan: () -> Unit = {},
) {
    Card(
        modifier = modifier.fillMaxWidth().padding(8.dp),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Analiză Tranzit Periodic (BLS)", style = MaterialTheme.typography.titleSmall, color = AccentCyan, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(4.dp))
            val summary = result?.let { formatPeriodicTransitSummary(it) } ?: "Nicio detecție rulată în sesiune."
            Text(
                summary,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            val coverage = when (result?.singleEventCoverage) {
                "BRACKETED_SEARCH" -> "Brighter flanks sampled; physical transit contacts are not established."
                "NO_BRACKETED_WINDOW" -> "No eligible bracketed transit window; coverage or evidence may be insufficient."
                "INDEX_ONLY" -> "Index-only dip diagnostic; orbital timing unavailable."
                "UNAVAILABLE" -> "Single-event coverage unavailable."
                else -> null
            }
            coverage?.let {
                Spacer(modifier = Modifier.height(4.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            val contacts = when (result?.contactCoverage) {
                TransitContactCoverage.OUTSIDE_EXPECTED_WINDOW -> "No observations during the independently expected transit window."
                TransitContactCoverage.PARTIAL_EXPECTED_WINDOW -> "Independent expected transit window is only partly sampled."
                TransitContactCoverage.EXPECTED_WINDOW_SAMPLED -> "Independent expected transit window sampled at the declared cadence; physical contacts remain model-dependent."
                TransitContactCoverage.UNVERIFIED -> "Physical transit duration (T14) and complete contact coverage are unverified."
                null -> null
            }
            contacts?.let {
                Spacer(modifier = Modifier.height(4.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(onClick = onRunPeriodicBlsScan) {
                Text("Rulează Scanare BLS", color = AccentCyan)
            }
        }
    }
}

/**
 * SYN-504: Display an orbital period ONLY when detectionClass == PERIODIC_CANDIDATE;
 * suppress legacy positive detectedPeriodDays on NONE or SINGLE_EVENT_DIP results.
 */
internal fun formatPeriodicTransitSummary(result: PeriodicTransitDetectionResult): String {
    val isPeriodic = result.detectionClass == com.synthesis.domain.model.exoplanet.TransitDetectionClass.PERIODIC_CANDIDATE
    val classText = when (result.detectionClass) {
        com.synthesis.domain.model.exoplanet.TransitDetectionClass.PERIODIC_CANDIDATE ->
            "Candidat periodic (${result.distinctTransitEpochsCount} epoci)"
        com.synthesis.domain.model.exoplanet.TransitDetectionClass.SINGLE_EVENT_DIP ->
            "Eveniment izolat (fără periodicitate confirmată)"
        com.synthesis.domain.model.exoplanet.TransitDetectionClass.NONE ->
            "Nicio detecție semnificativă"
    }
    val pVal = if (isPeriodic) {
        result.detectedPeriodDaysNullable?.takeIf { it.isFinite() && it > 0.0 }
            ?: result.detectedPeriodDays.takeIf { it.isFinite() && it > 0.0 }
    } else {
        null
    }
    val pText = pVal?.let { p -> "${String.format(java.util.Locale.US, "%.4f", p)} d" } ?: "N/A"
    val dText = if (result.transitDepthPpm.isFinite() && result.transitDepthPpm > 0.0 &&
        result.detectionClass != com.synthesis.domain.model.exoplanet.TransitDetectionClass.NONE
    ) {
        "${result.transitDepthPpm.toInt()} ppm"
    } else {
        "N/A"
    }
    val eText = if (result.detectionClass != com.synthesis.domain.model.exoplanet.TransitDetectionClass.NONE) {
        result.bestFitEpochBjdNullable?.takeIf { it.isFinite() && it > 0.0 }?.let { e -> String.format(java.util.Locale.US, "%.4f", e) } ?: "N/A"
    } else {
        "N/A"
    }
    return "$classText • Perioadă: $pText • Adâncime: $dText • Epocă: $eText"
}
