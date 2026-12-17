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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.synthesis.domain.model.Discovery
import com.synthesis.domain.model.DiscoveryType
import com.synthesis.ui.theme.*
import com.synthesis.viewmodel.InvestigationViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoveriesScreen(
    investigationId: String,
    onNavigateBack: () -> Unit,
    viewModel: InvestigationViewModel = hiltViewModel()
) {
    val discoveries by viewModel.discoveries.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("DISCOVERIES", color = AccentGreen) },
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
            if (discoveries.isNotEmpty()) {
                item {
                    // SYN-496: Label heuristic candidate ranking honestly (not statistical validation)
                    Text(
                        "${discoveries.size} descoperiri candidate ordonate după scor euristic (nevalidate)",
                        color = TextSecondary,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
            items(discoveries) { discovery -> DiscoveryCard(discovery = discovery) }
            if (discoveries.isEmpty()) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                        Text("No discoveries yet — run analysis first.", color = TextSecondary)
                    }
                }
            }
        }
    }
}

@Composable
fun DiscoveryCard(discovery: Discovery) {
    var expanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkSurface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(discovery.title, color = TextPrimary, style = MaterialTheme.typography.titleMedium)
                    Text(discovery.discoveryType.name.replace('_', ' '), color = AccentCyan, style = MaterialTheme.typography.labelLarge)
                }
                DiscoveryScoreBadge(discovery.confidenceScore)
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricColumn("NOUTATE (EUR.)", formatDiscoveryScore(discovery.noveltyScore), AccentCyan, Modifier.weight(1f))
                MetricColumn("SCOR EURISTIC", formatDiscoveryScore(discovery.confidenceScore), AccentAmber, Modifier.weight(1f))
                MetricColumn("IMPACT (EUR.)", formatDiscoveryScore(discovery.impactScore), AccentGreen, Modifier.weight(1f))
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                discovery.description,
                color = TextSecondary,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (expanded) Int.MAX_VALUE else 3
            )

            TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Show less" else "Show more", color = AccentCyan)
            }

            if (expanded) {
                Text("DOMAINS: ${discovery.domains.distinct().joinToString(", ")}", color = TextSecondary, style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(8.dp))
                Text("RECOMMENDED ACTIONS", color = AccentAmber, style = MaterialTheme.typography.labelLarge)
                discovery.recommendedActions.forEach { action ->
                    Text("• $action", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text("RISKS", color = AccentRed, style = MaterialTheme.typography.labelLarge)
                discovery.risks.forEach { risk ->
                    Text("• $risk", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
fun DiscoveryScoreBadge(confidenceScore: Float) {
    val safeScore = confidenceScore
    val valid = safeScore.isFinite() && safeScore in 0f..1f
    val (color, label) = when {
        !valid -> TextSecondary to "NEEVALUAT"
        safeScore >= 0.7f -> AccentGreen to "EUR. RIDICAT"
        safeScore >= 0.4f -> AccentAmber to "EUR. MEDIU"
        else -> TextSecondary to "EUR. SCĂZUT"
    }
    Surface(color = color.copy(alpha = 0.2f), shape = MaterialTheme.shapes.small) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(formatDiscoveryScore(safeScore), color = color, style = MaterialTheme.typography.titleMedium)
            Text(label, color = color, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
fun MetricColumn(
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
                fontWeight = FontWeight.Bold,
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

internal fun formatDiscoveryScore(score: Float): String =
    if (score.isFinite() && score in 0f..1f) "${(score * 100).toInt()}/100" else "N/A"
