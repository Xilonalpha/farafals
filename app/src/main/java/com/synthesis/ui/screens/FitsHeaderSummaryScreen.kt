package com.synthesis.ui.screens

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.trNow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.synthesis.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import com.synthesis.service.stageLocalFits

/**
 * SYN-506, SYN-507: Bounded streaming FITS reader (default 32 MB safety cap) with FITS 4.0
 * primary header magic check ("SIMPLE  =") so plain text or oversized files are rejected cleanly
 * off the UI thread before claiming a valid FITS load.
 */
internal const val MAX_FITS_IMPORT_BYTES: Int = 32 * 1024 * 1024

internal sealed class BoundedFitsReadResult {
    data class ValidFits(val bytes: ByteArray) : BoundedFitsReadResult()
    data class TooLarge(val limitBytes: Int) : BoundedFitsReadResult()
    data class InvalidFormat(val reason: String) : BoundedFitsReadResult()
    data object Empty : BoundedFitsReadResult()
}

internal fun readBoundedFitsStream(
    inputStream: InputStream,
    maxBytes: Int = MAX_FITS_IMPORT_BYTES
): BoundedFitsReadResult {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    var total = 0
    while (true) {
        val read = inputStream.read(buf)
        if (read <= 0) break
        total += read
        if (total > maxBytes) {
            return BoundedFitsReadResult.TooLarge(maxBytes)
        }
        out.write(buf, 0, read)
    }
    if (total == 0) return BoundedFitsReadResult.Empty
    val bytes = out.toByteArray()
    if (!hasValidFitsPrimaryHeader(bytes)) {
        return BoundedFitsReadResult.InvalidFormat("Fișierul nu are antet FITS valid (lipsește cardul standard 'SIMPLE  =' și blocul de 2880 B).")
    }
    return BoundedFitsReadResult.ValidFits(bytes)
}

internal fun hasValidFitsPrimaryHeader(bytes: ByteArray): Boolean {
    if (bytes.size < 2880) return false
    val firstCard = String(bytes, 0, 80, Charsets.US_ASCII)
    return firstCard.startsWith("SIMPLE  =") && firstCard.contains("T")
}

/**
 * SYN-508: Export actions must be enabled ONLY for a validated parsed FITS summary, never for an
 * arbitrary non-empty error banner string.
 */
internal fun isValidParsedFitsSummary(summary: String): Boolean {
    if (summary.isBlank()) return false
    val trimmed = summary.trim()
    val looksLikeError = trimmed.startsWith("Eroare", ignoreCase = true) ||
        trimmed.startsWith("Error", ignoreCase = true) ||
        trimmed.contains("invalid FITS", ignoreCase = true) ||
        trimmed.contains("nu este un fișier FITS", ignoreCase = true)
    if (looksLikeError) return false
    return trimmed.contains("BITPIX", ignoreCase = true) ||
        trimmed.contains("NAXIS", ignoreCase = true) ||
        trimmed.contains("OBJECT", ignoreCase = true) ||
        trimmed.contains("DATE-OBS", ignoreCase = true)
}

// Keep meaningful text labels and full touch bounds when the available width shrinks.
@Composable
private fun FitsActions(stacked: Boolean, tag: String, actions: @Composable (Modifier) -> Unit) {
    val layout = Modifier.fillMaxWidth().testTag(tag)
    if (stacked) {
        Column(layout, verticalArrangement = Arrangement.spacedBy(4.dp)) { actions(Modifier.fillMaxWidth()) }
    } else {
        Row(layout, horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions(Modifier.weight(1f)) }
    }
}

@Composable
fun FitsHeaderSummaryScreen(
    modifier: Modifier = Modifier,
    headerSummary: String = "",
    onExportPdf: () -> Unit = {},
    onSharePdf: () -> Unit = {},
    onOpenPdf: () -> Unit = {},
    onLoadFitsFile: (suspend (java.io.File) -> Unit)? = null,
    onOpenTelescopeVision: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loadErrorMessage by remember { mutableStateOf<String?>(null) }
    var isReadingFits by remember { mutableStateOf(false) }
    // SYN-508: Gate PDF export/share/open strictly on a validated parsed FITS header summary
    val hasValidHeader = isValidParsedFitsSummary(headerSummary)
    val narrowFits = LocalConfiguration.current.screenWidthDp <= 400
    val stackFitsActions = narrowFits && LocalDensity.current.fontScale > 1.15f
    val actionPadding = PaddingValues(horizontal = if (narrowFits) 8.dp else 16.dp, vertical = 6.dp)

    val fitsPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && onLoadFitsFile != null) {
            scope.launch {
                isReadingFits = true
                loadErrorMessage = null
                val readOutcome = withContext(Dispatchers.IO) {
                    try {
                        val staged = java.io.File.createTempFile("local-fits-", ".part", context.cacheDir)
                        try {
                            val job = kotlinx.coroutines.currentCoroutineContext()
                            val result = context.contentResolver.openInputStream(uri)?.use { stream ->
                                stageLocalFits(stream, staged, MAX_FITS_IMPORT_BYTES) { job.ensureActive() }
                            } ?: 0L
                            if (result > 0) onLoadFitsFile(staged)
                            Result.success(result)
                        } finally {
                            staged.delete()
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: Exception) { Result.failure(e) }
                }
                isReadingFits = false
                readOutcome.onSuccess { result ->
                    when {
                        result > 0 -> Toast.makeText(context,
                            trNow("Fișier FITS citit (${result / 1024} KB) — trimis pentru validare."),Toast.LENGTH_SHORT).show()
                        else -> {
                            val msg = when (result) {
                                -1L -> "Fișierul depășește limita de securitate (${MAX_FITS_IMPORT_BYTES / (1024 * 1024)} MB)."
                                -2L -> "Fișierul nu are antet FITS valid."
                                else -> "Fișierul selectat este gol."
                            }
                            loadErrorMessage = msg
                            Toast.makeText(context,trNow(msg),Toast.LENGTH_LONG).show()
                        }
                    }
                }.onFailure { err ->
                    val msg = "Eroare la citirea FITS: ${err.localizedMessage ?: "eroare I/O"}"
                    loadErrorMessage = msg
                    Toast.makeText(context, trNow(msg), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Primary FITS Header Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.55f))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Description, contentDescription = null, tint = AccentCyan)
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            "SUMAR ANTET FITS ASTRONOMIE (NASA/ESA 4.0)",
                            style = MaterialTheme.typography.titleSmall,
                            color = AccentCyan,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            when {
                                isReadingFits -> "Se citește și se validează fișierul FITS..."
                                hasValidHeader -> "Antet FITS validat și gata pentru export PDF"
                                else -> "Încarcă un cadru astronomic .fits / .fit din telefon sau din Telescope Vision"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }

                if (loadErrorMessage != null) {
                    Surface(
                        color = AccentRed.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, AccentRed.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = loadErrorMessage.orEmpty(),
                            color = AccentRed,
                            fontSize = 11.5.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (hasValidHeader) {
                    Surface(
                        color = Color(0xFF0A111F),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color(0xFF1E293B)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            headerSummary.lines().filter { it.isNotBlank() }.forEach { line ->
                                Text(
                                    text = line,
                                    color = Color(0xFFE2E8F0),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp
                                )
                            }
                        }
                    }
                } else {
                    Surface(
                        color = Color(0xFF0A111F),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                "Niciun fișier FITS valid încărcat în sesiunea curentă",
                                color = AccentAmber,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )

                        }
                    }
                }

                // Direct FITS Import & Telescope Vision Actions
                if (onLoadFitsFile != null || onOpenTelescopeVision != null) {
                    FitsActions(stackFitsActions, "fits_import_actions") { actionWidth ->
                        if (onLoadFitsFile != null) {
                            Button(
                                onClick = { fitsPickerLauncher.launch(arrayOf("*/*")) },
                                enabled = !isReadingFits,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = AccentCyan,
                                    contentColor = Color.Black
                                ),
                                contentPadding = actionPadding,
                                modifier = actionWidth.heightIn(min = 48.dp).testTag("fits_load_action")
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Încarcă .FITS", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                        if (onOpenTelescopeVision != null) {
                            OutlinedButton(
                                onClick = onOpenTelescopeVision,
                                border = BorderStroke(1.dp, AccentPurple),
                                contentPadding = actionPadding,
                                modifier = actionWidth.heightIn(min = 48.dp).testTag("fits_vision_action")
                            ) {
                                Icon(Icons.Default.CameraAlt, contentDescription = null, tint = AccentPurple, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Telescope Vision", color = AccentPurple, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }
                }

                if (!hasValidHeader) {
                    Text(
                        "Selectează un fișier .fits / .fit provenit de la TESS, Kepler, Seestar, ZWO ASIAIR sau N.I.N.A. pentru a extrage automat metadata (OBJECT, DATE-OBS, NAXIS, BITPIX, EXPTIME, GAIN, RDNOISE) și a genera raportul PDF.",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("fits_supported_formats")
                    )
                }

                HorizontalDivider(color = DarkBorder)

                // PDF Export / Share / Open Row (enabled ONLY when FITS header is validated)
                FitsActions(stackFitsActions, "fits_pdf_actions") { actionWidth ->
                    OutlinedButton(
                        onClick = onExportPdf,
                        enabled = hasValidHeader,
                        contentPadding = actionPadding,
                        modifier = actionWidth.heightIn(min = 48.dp).testTag("fits_export_action")
                    ) {
                        if (!narrowFits || stackFitsActions) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text("Exportă", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onSharePdf,
                        enabled = hasValidHeader,
                        contentPadding = actionPadding,
                        modifier = actionWidth.heightIn(min = 48.dp).testTag("fits_share_action")
                    ) {
                        if (!narrowFits || stackFitsActions) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text("Distribuie", fontSize = 12.sp)
                    }
                    Button(
                        onClick = onOpenPdf,
                        enabled = hasValidHeader,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AccentGreen,
                            contentColor = Color.Black
                        ),
                        contentPadding = actionPadding,
                        modifier = actionWidth.heightIn(min = 48.dp).testTag("fits_open_action")
                    ) {
                        Text("Deschide", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        // 2. Standard NASA/ESA FITS 4.0 Header Keywords Reference
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = DarkSurface),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, DarkBorder)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "CÂMPURI STANDARD PARSATE (FITS 4.0 • NASA/ESA)",
                    color = AccentAmber,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                // SYN-509: Respect TIMESYS (do not assume DATE-OBS is UTC) and describe BZERO/BSCALE as linear numeric scaling (not full physical calibration)
                val specs = listOf(
                    "OBJECT & TELESCOP" to "Identificatorul țintei astronomice și instrumentul optic folosit la achiziție.",
                    "DATE-OBS, TIMESYS & EXPTIME" to "Epoca observației interpretată conform scalei de timp declarate în TIMESYS (ex. UTC, TT, TDB — nu se presupune implicit UTC) și timpul de expunere (s).",
                    "NAXIS / BITPIX" to "Rezoluția senzorului CCD/CMOS și precizia biților (16-bit integer / 32-bit float).",
                    "BZERO & BSCALE" to "Scalare numerică liniară a pixelilor stocați (val = BZERO + BSCALE × raw); nu constituie calibrare fotometrică/fizică completă.",
                    "GAIN & RDNOISE" to "Parametrii de zgomot fotonic (e-/ADU, e-) necesari pentru calculul SNR calibrat."
                )
                specs.forEach { (key, desc) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF0F172A), RoundedCornerShape(8.dp))
                            .padding(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Column {
                            Text(key, color = AccentCyan, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(desc, color = TextSecondary, fontSize = 11.sp, lineHeight = 16.sp)
                        }
                    }
                }
            }
        }
    }
}
