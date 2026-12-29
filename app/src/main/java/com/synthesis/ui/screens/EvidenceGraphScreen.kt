package com.synthesis.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.synthesis.domain.model.*
import com.synthesis.ui.theme.*
import com.synthesis.viewmodel.InvestigationViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EvidenceGraphScreen(
    investigationId: String,
    onNavigateBack: () -> Unit,
    viewModel: InvestigationViewModel = hiltViewModel()
) {
    val nodes by viewModel.evidenceNodes.collectAsState()
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("EVIDENCE GRAPH", color = AccentCyan) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = tr("Back"), tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground)
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBackground)
                .padding(padding)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale *= zoom
                        scale = scale.coerceIn(0.5f, 3f)
                        offset += pan
                    }
                }
        ) {
            val textMeasurer = rememberTextMeasurer()
            Canvas(modifier = Modifier.fillMaxSize().clipToBounds()) {
                val centerX = size.width / 2
                val centerY = size.height / 2
                drawCircle(color = AccentCyan, radius = 40f * scale, center = Offset(centerX, centerY))
                val phenomenonStyle = androidx.compose.ui.text.TextStyle(
                    color = Color.Black,
                    fontSize = (10 * scale).coerceIn(8f, 14f).sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                )
                val pMeasured = textMeasurer.measure("PHENOMENON", phenomenonStyle)
                drawText(
                    textLayoutResult = pMeasured,
                    topLeft = Offset(centerX - pMeasured.size.width / 2f, centerY - pMeasured.size.height / 2f)
                )

                nodes.forEach { node ->
                    val nodeX = centerX + (node.x - 400) * scale + offset.x
                    val nodeY = centerY + (node.y - 300) * scale + offset.y
                    val relationshipColor = resolveEvidenceEdgeColor(node.relationship)
                    drawLine(color = relationshipColor, start = Offset(centerX, centerY), end = Offset(nodeX, nodeY), strokeWidth = 2f * scale)
                    val nodeColor = when (node.type) {
                        NodeType.OBSERVATION -> Color(0xFF3B82F6)
                        NodeType.HYPOTHESIS -> Color(0xFF8B5CF6)
                        NodeType.SATELLITE -> Color(0xFFF97316)
                        NodeType.DATABASE -> Color(0xFFEC4899)
                        else -> TextSecondary
                    }
                    drawCircle(color = nodeColor, radius = 25f * scale, center = Offset(nodeX, nodeY))
                    val nodeTextStyle = androidx.compose.ui.text.TextStyle(
                        color = Color.White,
                        fontSize = (11 * scale).coerceIn(9f, 15f).sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                    )
                    // Reuse the measured layout. Measuring at draw time would derive a negative
                    // constraint when pan/font size puts a label below the viewport.
                    val nodeMeasured = textMeasurer.measure(node.label, nodeTextStyle)
                    drawText(
                        textLayoutResult = nodeMeasured,
                        topLeft = Offset(nodeX - nodeMeasured.size.width / 2f, nodeY + 28f * scale)
                    )
                }
            }
            Column(
                modifier = Modifier.padding(16.dp).background(DarkSurface, MaterialTheme.shapes.small).padding(12.dp)
            ) {
                Text("LEGENDĂ RELAȚII", color = AccentCyan, style = MaterialTheme.typography.labelLarge)
                LegendItem(resolveEvidenceEdgeLabel(RelationshipType.CONFIRMED), resolveEvidenceEdgeColor(RelationshipType.CONFIRMED))
                LegendItem(resolveEvidenceEdgeLabel(RelationshipType.CORRELATED_WITH), resolveEvidenceEdgeColor(RelationshipType.CORRELATED_WITH))
                LegendItem(resolveEvidenceEdgeLabel(RelationshipType.DERIVED_FROM), resolveEvidenceEdgeColor(RelationshipType.DERIVED_FROM))
                LegendItem(resolveEvidenceEdgeLabel(RelationshipType.WEAK), resolveEvidenceEdgeColor(RelationshipType.WEAK))
                LegendItem(resolveEvidenceEdgeLabel(RelationshipType.CONTRADICTION), resolveEvidenceEdgeColor(RelationshipType.CONTRADICTION))
                LegendItem(resolveEvidenceEdgeLabel(RelationshipType.UNVERIFIED), resolveEvidenceEdgeColor(RelationshipType.UNVERIFIED))
            }
            if (nodes.isEmpty()) {
                Card(
                    modifier = Modifier
                        .align(androidx.compose.ui.Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(16.dp),
                    colors = CardDefaults.cardColors(containerColor = DarkSurface),
                    border = androidx.compose.foundation.BorderStroke(1.dp, AccentCyan.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            "Niciun nod de evidență conectat încă",
                            color = AccentCyan,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                        )
                        Text(
                            "Rulează o investigație științifică cu date reale (observații, ipoteze, sateliți) pentru a popula graful interactiv al dovezilor.",
                            color = TextSecondary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LegendItem(text: String, color: Color) {
    Row(modifier = Modifier.padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(modifier = Modifier.size(12.dp).background(color))
        Text(text, color = TextSecondary, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * SYN-518: Visual edge color mapping ensuring statistical correlations and heuristic hypotheses
 * are never rendered as green independent confirmations.
 */
fun resolveEvidenceEdgeColor(relationship: RelationshipType): Color = when (relationship) {
    RelationshipType.CONFIRMED -> AccentGreen
    RelationshipType.CORRELATED_WITH -> AccentCyan
    RelationshipType.DERIVED_FROM -> Color(0xFF8B5CF6)
    RelationshipType.WEAK -> AccentAmber
    RelationshipType.CONTRADICTION, RelationshipType.CONTRADICTS -> AccentRed
    else -> TextSecondary
}

fun resolveEvidenceEdgeLabel(relationship: RelationshipType): String = when (relationship) {
    RelationshipType.CONFIRMED -> "Confirmat (verificat independent)"
    RelationshipType.CORRELATED_WITH -> "Corelat (necausal / neconfirmat)"
    RelationshipType.DERIVED_FROM -> "Derivat (ipoteză euristică)"
    RelationshipType.WEAK -> "Corelație slabă"
    RelationshipType.CONTRADICTION, RelationshipType.CONTRADICTS -> "Contradicție"
    else -> "Neverificat"
}
