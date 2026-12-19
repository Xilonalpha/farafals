package com.synthesis.ui.screens.xilon

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.synthesis.engine.validation.TessSpocDvBootstrapImporter
import com.synthesis.engine.validation.TessSpocDvBootstrapImporter.ArchiveKey
import com.synthesis.engine.validation.TessSpocDvBootstrapImporter.Evidence
import com.synthesis.ui.i18n.Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Independent archive import: nothing here receives or changes an app BLS result. */
@Composable
internal fun OfficialSpocDvCard() {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(
        modifier = Modifier.fillMaxWidth().testTag("spoc_dv_open"),
        onClick = { open = true }
    ) { Text("NASA TESS SPOC · MAST Data Validation") }
    if (open) OfficialSpocDvDialog { open = false }
}

@Composable
private fun OfficialSpocDvDialog(close: () -> Unit) {
    var file by remember { mutableStateOf("") }
    var tce by remember { mutableStateOf("") }
    var period by remember { mutableStateOf("") }
    var epoch by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var numeric by remember { mutableStateOf<Evidence.Numeric?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        modifier = Modifier.testTag("spoc_dv_dialog"),
        onDismissRequest = close,
        title = { Text("NASA TESS SPOC · MAST Data Validation") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Copiează identificatorii și valorile exacte din raportul oficial. Nu folosi perioada sau epoca unui semnal Xilon.")
                OutlinedTextField(file, { file = it.take(128); message = null; numeric = null },
                    Modifier.testTag("spoc_dv_filename"), enabled = !busy, singleLine = true,
                    label = { Text("Nume fișier _dvr.xml") })
                OutlinedTextField(tce, { tce = it.take(8); message = null; numeric = null },
                    Modifier.testTag("spoc_dv_tce"), enabled = !busy, singleLine = true,
                    label = { Text("Număr TCE") })
                OutlinedTextField(period, { period = it.take(64); message = null; numeric = null },
                    Modifier.testTag("spoc_dv_period"), enabled = !busy, singleLine = true,
                    label = { Text("Perioadă oficială (zile)") })
                OutlinedTextField(epoch, { epoch = it.take(64); message = null; numeric = null },
                    Modifier.testTag("spoc_dv_epoch"), enabled = !busy, singleLine = true,
                    label = { Text("Epocă oficială (BTJD)") })
                message?.let { Text(it, modifier = Modifier.testTag("spoc_dv_status")) }
                numeric?.let { result ->
                    val event = result.key
                    Text("Probabilitate bootstrap NASA SPOC: ${result.probabilityText}",
                        modifier = Modifier.testTag("spoc_dv_probability"))
                    Text("TIC ${event.ticId} · sectoare ${event.firstSector}–${event.lastSector} · TCE ${event.tce}")
                    Text("Perioadă ${event.periodDays} zile · epocă ${event.epochBtjd} BTJD")
                    Text("Procesare SPOC: ${result.pipelineTaskId}")
                    Text("Produs: ${event.productFilename}\n${result.sourceUrl}\nSHA-256: ${result.xmlSha256}")
                    Text("Doar pentru acest TCE din arhivă: nu este probabilitatea unui semnal local și nu confirmă o planetă.")
                }
            }
        },
        confirmButton = {
            TextButton(
                modifier = Modifier.testTag("spoc_dv_fetch"),
                enabled = !busy,
                onClick = {
                    message = null
                    numeric = null
                    val key = explicitArchiveKey(file.trim(), tce.trim(), period.trim(), epoch.trim())
                    val verifiedUrl = key?.let(TessSpocDvBootstrapImporter::verifiedSourceUrl)
                    if (key == null || verifiedUrl == null) {
                        message = "Identitate oficială incompletă sau format invalid."
                    } else {
                        busy = true
                        scope.launch {
                            try {
                                when (val result = withContext(Dispatchers.IO) {
                                    TessSpocDvBootstrapImporter.readVerifiedDvr(fetchDvr(verifiedUrl, key.productFilename), key)
                                }) {
                                    is Evidence.Numeric -> numeric = result
                                    is Evidence.Unavailable -> message = if (result.reason == TessSpocDvBootstrapImporter.Reason.ARCHIVE_REPORTED_ZERO) {
                                        "Arhiva a raportat 0. Această valoare nu dovedește o probabilitate exact zero."
                                    } else {
                                        "Probabilitate indisponibilă pentru identitatea oficială introdusă (${result.reason.name})."
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: IOException) {
                                message = "Produsul oficial MAST nu a putut fi descărcat."
                            } finally {
                                busy = false
                            }
                        }
                    }
                }
            ) { Text(if (busy) "Verificare MAST…" else "Verifică la MAST") }
        },
        dismissButton = { TextButton(onClick = close, modifier = Modifier.testTag("spoc_dv_close")) { Text("Închide") } }
    )
}

private val dvrName = Regex("^tess[0-9]{13}-s([0-9]{4})-s([0-9]{4})-([0-9]{16})-[0-9]{5}_dvr[.]xml$")

private fun explicitArchiveKey(file: String, tce: String, period: String, epoch: String): ArchiveKey? {
    val match = dvrName.matchEntire(file) ?: return null
    return ArchiveKey(file, match.groupValues[3].toLong(), match.groupValues[1].toInt(),
        match.groupValues[2].toInt(), tce.toIntOrNull() ?: return null, period, epoch)
}

private fun fetchDvr(verifiedUrl: String, filename: String, allowMastRedirect: Boolean = true): ByteArray {
    val connection = URL(verifiedUrl).openConnection() as HttpsURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 12_000
        connection.readTimeout = 12_000
        connection.setRequestProperty("Accept", "application/xml, text/xml")
        val status = connection.responseCode
        if (status == 307 && allowMastRedirect) {
            val location = connection.getHeaderField("Location")
                ?: throw IOException("MAST redirect without location")
            val target = try { URI(location) } catch (_: java.net.URISyntaxException) {
                throw IOException("Invalid MAST redirect")
            }
            // Official MAST uses one temporary redirect to the STScI public data bucket.
            // Never follow a different host, basename, credential, port, or second hop.
            val safePath = target.rawPath.orEmpty()
            if (target.scheme != "https" || target.host != "stpubdata.s3.us-east-1.amazonaws.com" ||
                target.port != -1 || target.rawUserInfo != null || target.rawQuery != null ||
                target.rawFragment != null || !safePath.startsWith("/tess/public/tid/") ||
                safePath.substringAfterLast('/') != filename ||
                !safePath.split('/').drop(1).all { it.matches(Regex("[A-Za-z0-9._-]+")) && it != "." && it != ".." }) {
                throw IOException("Unverified MAST redirect")
            }
            return fetchDvr(target.toASCIIString(), filename, allowMastRedirect = false)
        }
        if (status != 200) throw IOException("MAST HTTP $status")
        val limit = TessSpocDvBootstrapImporter.MAX_XML_BYTES
        if (connection.contentLength > limit) throw IOException("MAST DVR is too large")
        connection.inputStream.use { input ->
            val output = ByteArrayOutputStream()
            val block = ByteArray(8192)
            while (true) {
                val count = input.read(block)
                if (count < 0) break
                if (output.size() > limit - count) throw IOException("MAST DVR is too large")
                output.write(block, 0, count)
            }
            return output.toByteArray()
        }
    } finally {
        connection.disconnect()
    }
}
