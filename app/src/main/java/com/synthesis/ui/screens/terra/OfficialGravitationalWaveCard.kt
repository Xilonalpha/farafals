package com.synthesis.ui.screens.terra

import com.synthesis.ui.i18n.tr
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.synthesis.data.gwosc.GwoscExplorer
import com.synthesis.data.gwosc.GwoscExplorer.Catalog
import com.synthesis.data.gwosc.GwoscExplorer.Strain
import com.synthesis.ui.components.ScientificStreamExportButton
import androidx.compose.material3.Text as MaterialText
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.localizedModuleFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
internal fun OfficialGravitationalWaveCard() {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().testTag("gwosc_open")) {
        Text("Unde gravitaționale · GWOSC")
    }
    if (!open) return
    GwoscDialog { open = false }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GwoscDialog(close: () -> Unit) {
    var input by remember { mutableStateOf("GW150914-v3") }
    var catalog by remember { mutableStateOf<Catalog?>(null) }
    var strain by remember { mutableStateOf<Strain?>(null) }
    var detector by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    AlertDialog(
        modifier = Modifier.testTag("gwosc_dialog"),
        onDismissRequest = close,
        title = { Text("Unde gravitaționale · GWOSC") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Date publice LIGO, Virgo și KAGRA, în funcție de eveniment. Aplicația nu detectează evenimente noi.")
                OutlinedTextField(input, {
                    input = it.take(35); catalog = null; strain = null; detector = null; status = null
                }, modifier = Modifier.fillMaxWidth().testTag("gwosc_event_id"), enabled = !busy, singleLine = true,
                    label = { Text("Versiunea oficială (ex. GW150914-v3)") })
                status?.let { Text(it, modifier = Modifier.testTag("gwosc_status")) }
                catalog?.let { data ->
                    val event = data.event
                    Text("${event.id} · ${event.catalog} · GPS ${event.gps}",
                        modifier = Modifier.testTag("gwosc_event_confirmed"))
                    MaterialText(localizedModuleFormat("Published detectors: %1\$s", event.detectors.joinToString()))
                    if (data.estimatesUnavailable || data.estimates.isEmpty()) {
                        Text("Estimări preferate indisponibile.")
                    } else {
                        Text("Estimări preferate publicate; erori/limite păstrate așa cum sunt furnizate.")
                        data.estimates.take(16).forEach { p ->
                            val limit = when {
                                p.isUpperLimit -> "< "
                                p.isLowerLimit -> "> "
                                else -> ""
                            }
                            val errors = listOfNotNull(
                                p.low?.let { localizedModuleFormat("lower: %1\$s", it) },
                                p.high?.let { localizedModuleFormat("upper: %1\$s", it) }
                            ).joinToString(", ")
                            MaterialText("${p.name}: $limit${p.value} ${p.unit} ${if (errors.isBlank()) "" else "($errors)"} · ${p.pipeline}")
                        }
                    }
                    TextButton(onClick = { try { uri.openUri(event.doi ?: event.source) }
                        catch (_: IllegalArgumentException) { status = "Legătura oficială nu a putut fi deschisă." } }) {
                        Text("Proveniență oficială · extern")
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        event.detectors.take(6).forEach { code ->
                            FilterChip(selected = code == detector, enabled = !busy,
                                onClick = { detector = code; strain = null; status = null }, label = { Text(code) })
                        }
                    }
                    val selected = detector
                    OutlinedButton(enabled = selected != null && !busy, modifier = Modifier.testTag("gwosc_strain_load"),
                        onClick = {
                            if (selected != null) {
                                busy = true; strain = null; status = null
                                scope.launch {
                                    try {
                                        strain = withContext(Dispatchers.IO) { GwoscExplorer.downloadStrain(event, selected) }
                                    } catch (e: CancellationException) { throw e }
                                    catch (_: Exception) { status = "Seria oficială de 32 s/4 kHz nu este disponibilă sau nu a putut fi verificată." }
                                    finally { busy = false }
                                }
                            }
                        }) { Text("Preia seria de deformare h(t)") }
                }
                strain?.let { record ->
                    MaterialText(localizedModuleFormat("%1\$s · 4096 Hz · GPS start %2\$s · %3\$s samples",
                        record.product.detector, record.product.startGps, record.samples.size))
                    Text("Deformare calibrată publicată, fără filtru aplicat de SINTESYS. Mai jos: ±0,5 s față de GPS-ul evenimentului, scară verticală automată. Nu este dovada vizuală a unui semnal.")
                    StrainPreview(record)
                    Text("${record.product.source}\nSHA-256: ${record.sha256}")
                    ScientificStreamExportButton(label = tr("Salvează CSV"), suggestedName = "${record.event.id}-${record.product.detector}.csv",
                        mimeType = "text/csv") { output -> GwoscExplorer.writeCsv(record, output) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, modifier = Modifier.testTag("gwosc_fetch"), onClick = {
                val id = input.trim()
                if (!GwoscExplorer.validId(id)) {
                    status = "Introdu o versiune oficială, de exemplu GW150914-v3."
                } else {
                    busy = true; status = null; catalog = null; strain = null; detector = null
                    scope.launch {
                        try {
                            catalog = withContext(Dispatchers.IO) { GwoscExplorer.catalog(id) }
                            detector = catalog?.event?.detectors?.firstOrNull()
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { status = "Versiunea GWOSC nu a putut fi verificată." }
                        finally { busy = false }
                    }
                }
            }) { Text(if (busy) "Se încarcă…" else "Verifică la GWOSC") }
        },
        dismissButton = { TextButton(onClick = close, modifier = Modifier.testTag("gwosc_close")) { Text("Închide") } },
    )
}

@Composable
private fun StrainPreview(strain: Strain) {
    val ink = MaterialTheme.colorScheme.primary
    val axis = MaterialTheme.colorScheme.outline
    Column {
    Text("h(t)")
    Canvas(Modifier.fillMaxWidth().height(128.dp).testTag("gwosc_strain_plot").semantics {
        contentDescription = "h(t) · ${strain.product.detector} · GPS ${strain.event.gps}"
    }) {
        val n = GwoscExplorer.SAMPLE_HZ
        val center = ((strain.event.gps - strain.product.startGps) * n).roundToInt()
        val limit = (center + n / 2).coerceAtMost(strain.samples.size)
        val start = (center - n / 2).coerceAtLeast(0)
        var peak = 0.0
        for (i in start until limit) if (strain.samples[i].isFinite()) peak = max(peak, abs(strain.samples[i]))
        drawLine(axis, Offset(0f, size.height / 2), Offset(size.width, size.height / 2))
        if (peak == 0.0) return@Canvas
        val bins = min(size.width.toInt().coerceIn(1, 320), limit - start)
        fun y(s: Double) = ((1.0 - s / peak) * size.height / 2).toFloat()
        for (i in 0 until bins) {
            val a = start + i * (limit - start) / bins
            val b = start + (i + 1) * (limit - start) / bins
            var lo = Double.POSITIVE_INFINITY
            var hi = Double.NEGATIVE_INFINITY
            for (j in a until b) {
                val v = strain.samples[j]
                if (v.isFinite()) { lo = min(lo, v); hi = max(hi, v) }
            }
            if (lo.isFinite()) {
                val x = size.width * (i + 0.5f) / bins
                drawLine(ink, Offset(x, y(lo)), Offset(x, y(hi)), strokeWidth = 1.5f)
            }
        }
    }
    Text("Δt (s) · GPS ${strain.event.gps}")
    }
}
