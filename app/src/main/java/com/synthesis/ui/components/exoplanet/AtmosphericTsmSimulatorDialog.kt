package com.synthesis.ui.components.exoplanet

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.synthesis.ui.theme.DarkSurface
import com.synthesis.ui.theme.AccentCyan
import com.synthesis.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AtmosphericTsmSimulatorDialog(
    onDismiss: () -> Unit,
    onCalculate: (String, String, Double, Double, Double, Double, Double, Double) -> Unit
) {
    var candidateName by remember { mutableStateOf("") }
    var ticId by remember { mutableStateOf("") }
    var planetRadiusEarth by remember { mutableStateOf("") }
    var planetMassEarth by remember { mutableStateOf("") }
    var equilibriumTempK by remember { mutableStateOf("") }
    var stellarRadiusSun by remember { mutableStateOf("") }
    var jMagnitude by remember { mutableStateOf("") }
    var kMagnitude by remember { mutableStateOf("") }

    val parsedRp = planetRadiusEarth.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val parsedMp = planetMassEarth.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val parsedTeq = equilibriumTempK.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val parsedRs = stellarRadiusSun.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val parsedJ = jMagnitude.toDoubleOrNull()?.takeIf { it.isFinite() }
    val parsedK = kMagnitude.toDoubleOrNull()?.takeIf { it.isFinite() }
    val canCalculate = parsedRp != null && parsedMp != null && parsedTeq != null && parsedRs != null && parsedJ != null && parsedK != null

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = DarkSurface,
            modifier = Modifier.fillMaxWidth().padding(16.dp).testTag("atmospheric_tsm_simulator_dialog")
        ) {
            Column(
                modifier = Modifier.imePadding().verticalScroll(rememberScrollState()).padding(16.dp)
                    .testTag("atmospheric_tsm_dialog_scroll"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Simulare TSM / ESM Atmosferă JWST",
                    style = MaterialTheme.typography.titleMedium,
                    color = AccentCyan,
                    fontWeight = FontWeight.Bold
                )

                OutlinedTextField(
                    value = candidateName,
                    onValueChange = { candidateName = it },
                    label = { Text("Nume Țintă", color = TextSecondary) },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = planetRadiusEarth,
                        onValueChange = { planetRadiusEarth = it },
                        label = { Text("R (R⊕)", color = TextSecondary) },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = planetMassEarth,
                        onValueChange = { planetMassEarth = it },
                        label = { Text("M (M⊕)", color = TextSecondary) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = equilibriumTempK,
                        onValueChange = { equilibriumTempK = it },
                        label = { Text("Teq (K)", color = TextSecondary) },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = stellarRadiusSun,
                        onValueChange = { stellarRadiusSun = it },
                        label = { Text("R* (R☉)", color = TextSecondary) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = jMagnitude,
                        onValueChange = { jMagnitude = it },
                        label = { Text("Mag J", color = TextSecondary) },
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = kMagnitude,
                        onValueChange = { kMagnitude = it },
                        label = { Text("Mag K", color = TextSecondary) },
                        modifier = Modifier.weight(1f)
                    )
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Anulează", color = TextSecondary)
                    }
                    Button(
                        enabled = canCalculate,
                        onClick = {
                            onCalculate(
                                candidateName.trim().ifBlank { "Custom Target" },
                                ticId.trim(),
                                parsedRp ?: return@Button,
                                parsedMp ?: return@Button,
                                parsedTeq ?: return@Button,
                                parsedRs ?: return@Button,
                                parsedJ ?: return@Button,
                                parsedK ?: return@Button
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCyan)
                    ) {
                        Text("Calculează TSM", color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
