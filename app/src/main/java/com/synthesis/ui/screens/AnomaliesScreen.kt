package com.synthesis.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.synthesis.domain.model.Anomaly
import com.synthesis.domain.model.AnomalySeverity
import com.synthesis.ui.theme.*
import com.synthesis.viewmodel.InvestigationViewModel
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnomaliesScreen(
    investigationId: String,
    onNavigateBack: () -> Unit,
    viewModel: InvestigationViewModel = hiltViewModel()
) {
    val anomalies by viewModel.anomalies.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("ANOMALY DETECTION", color = AccentRed) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = tr("Back"), tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().background(DarkBackground).padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(anomalies) { anomaly -> AnomalyDetailCard(anomaly = anomaly) }
            if (anomalies.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = DarkSurface),
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, DarkBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "Nicio anomalie detectată încă",
                                color = AccentAmber,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                            )
                            Text(
                                "Adaugă observații reale în investigație și rulează analiza pentru a identifica deviații statistice semnificative.",
                                color = TextSecondary,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AnomalyDetailCard(anomaly: Anomaly) {
    Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = DarkSurface)) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("ANOMALY #${anomaly.id.takeLast(6)}", color = AccentRed, style = MaterialTheme.typography.titleLarge)
                SeverityBadge(anomaly.severity)
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ValueColumn("EXPECTED", String.format(Locale.US, "%.2f", anomaly.expectedValue), TextSecondary, Modifier.weight(1f))
                ValueColumn("OBSERVED", String.format(Locale.US, "%.2f", anomaly.observedValue), AccentCyan, Modifier.weight(1f))
                ValueColumn("DEVIATION", if (anomaly.deviationPercentDefined && anomaly.deviationPercent.isFinite()) "${String.format(Locale.US, "%.1f", anomaly.deviationPercent)}%" else "N/A", AccentRed, Modifier.weight(1f))
            }
            Spacer(modifier = Modifier.height(12.dp))
            // SYN-494: Unambiguous 0-100 score contract (no <=1 fraction heuristic, not a probability)
            Text("SCOR ANOMALIE (0-100): ${formatAnomalyScoreValue(anomaly.anomalyScore)}", color = TextPrimary)
            Spacer(modifier = Modifier.height(12.dp))
            Text("CAUZE POSIBILE (PONDERI EURISTICE):", color = AccentAmber, style = MaterialTheme.typography.labelLarge)
            anomaly.possibleCauses.forEach { cause ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(cause.description, color = TextSecondary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(cause.probability.takeIf { it.isFinite() && it in 0f..1f }?.let { "${(it * 100).toInt()}%" } ?: "N/A", color = AccentCyan, style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun SeverityBadge(severity: AnomalySeverity) {
    val (color, text) = when (severity) {
        AnomalySeverity.CRITICAL -> AccentRed to "CRITICAL"
        AnomalySeverity.HIGH -> AccentAmber to "HIGH"
        AnomalySeverity.MEDIUM -> Color(0xFFFCD34D) to "MEDIUM"
        AnomalySeverity.LOW -> AccentGreen to "LOW"
    }
    Surface(color = color.copy(alpha = 0.2f), shape = MaterialTheme.shapes.small) {
        Text(text, color = color, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun ValueColumn(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xFF030712),
        shape = RoundedCornerShape(8.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF1E293B)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                value,
                color = color,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                label,
                color = TextSecondary,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 9.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}
