package com.synthesis.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import com.synthesis.domain.model.Hypothesis
import com.synthesis.domain.model.HypothesisStatus
import com.synthesis.ui.theme.*
import com.synthesis.viewmodel.InvestigationViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HypothesesScreen(
    investigationId: String,
    onNavigateBack: () -> Unit,
    viewModel: InvestigationViewModel = hiltViewModel()
) {
    val hypotheses by viewModel.hypotheses.collectAsState()
    val investigation by viewModel.investigation.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("IPOTEZE ȘTIINȚIFICE", color = AccentCyan, style = MaterialTheme.typography.titleMedium)
                        Text(
                            investigation?.title ?: investigationId,
                            color = TextSecondary,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Back"), tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBackground)
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (hypotheses.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = DarkSurface),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.4f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "Nicio ipoteză generată încă",
                                style = MaterialTheme.typography.titleMedium,
                                color = AccentCyan,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Întoarce-te la ecranul investigației și pornește analiza cu Groq / Mistral AI pentru a genera ipoteze științifice testabile.",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
            } else {
                item {
                    Text(
                        "${hypotheses.size} ipoteze evaluate prin scor euristic pe baza observațiilor",
                        style = MaterialTheme.typography.labelLarge,
                        color = TextSecondary
                    )
                }
                items(hypotheses, key = { it.id }) { hypothesis ->
                    InvestigationHypothesisCard(hypothesis = hypothesis)
                }
            }
        }
    }
}

internal fun formatHypothesisHeuristicScore(confidenceZeroToHundred: Float, status: HypothesisStatus? = null): String {
    if (status == HypothesisStatus.PENDING && confidenceZeroToHundred == 0f) return "N/A"
    if (!confidenceZeroToHundred.isFinite() || confidenceZeroToHundred !in 0f..100f) return "N/A"
    return "${String.format(java.util.Locale.US, "%.1f", confidenceZeroToHundred)}/100"
}

@Composable
private fun InvestigationHypothesisCard(hypothesis: Hypothesis) {
    var expanded by remember { mutableStateOf(false) }
    val statusColor = when (hypothesis.status) {
        HypothesisStatus.CONFIRMED -> AccentGreen
        HypothesisStatus.REFUTED -> AccentRed
        HypothesisStatus.TESTING, HypothesisStatus.ACTIVE -> AccentCyan
        HypothesisStatus.PENDING -> AccentAmber
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = DarkSurface),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, DarkBorder)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    hypothesis.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = statusColor.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        hypothesis.status.name,
                        color = statusColor,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // SYN-493: Single 0-100 contract (no ambiguous <=1 multiplication)
                Text(
                    "Scor euristic: ${formatHypothesisHeuristicScore(hypothesis.confidence, hypothesis.status)}",
                    color = AccentCyan,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Dovezi: ${hypothesis.evidenceCount}",
                    color = AccentGreen,
                    style = MaterialTheme.typography.labelMedium
                )
                Text(
                    "Contradicții: ${hypothesis.contradictionCount}",
                    color = if (hypothesis.contradictionCount > 0) AccentRed else TextSecondary,
                    style = MaterialTheme.typography.labelMedium
                )
            }

            Text(
                hypothesis.description,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                maxLines = if (expanded) Int.MAX_VALUE else 3
            )

            if (hypothesis.discriminatingTests.isNotEmpty()) {
                TextButton(
                    onClick = { expanded = !expanded },
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Text(
                        if (expanded) "Ascunde teste (${hypothesis.discriminatingTests.size})"
                        else "Teste discriminante (${hypothesis.discriminatingTests.size})",
                        color = AccentCyan,
                        fontSize = 12.sp
                    )
                }
                if (expanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        hypothesis.discriminatingTests.forEach { test ->
                            Surface(
                                color = Color(0xFF0F172A),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(test.name, color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                    Text(test.description, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
                                    if (test.expectedOutcome.isNotBlank()) {
                                        Text("Rezultat așteptat: ${test.expectedOutcome}", color = AccentCyan, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
