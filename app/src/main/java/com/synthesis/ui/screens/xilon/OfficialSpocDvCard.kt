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
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalContext
import com.synthesis.R
import com.synthesis.ui.i18n.LocalAppLanguage
import com.synthesis.ui.i18n.localizedAppContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Independent archive import: nothing here receives or changes an app BLS result. */
@Composable
internal fun OfficialSpocDvCard() {
    val text = currentDvrResources()
    var open by remember { mutableStateOf(false) }
    OutlinedButton(
        modifier = Modifier.fillMaxWidth().testTag("spoc_dv_open"),
        onClick = { open = true }
    ) { Text(text.getString(R.string.spoc_dv_title)) }
    if (open) OfficialSpocDvDialog { open = false }
}

@Composable
private fun OfficialSpocDvDialog(close: () -> Unit) {
    val text = currentDvrResources()
    var file by remember { mutableStateOf("") }
    var tce by remember { mutableStateOf("") }
    var period by remember { mutableStateOf("") }
    var epoch by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<DvrMessage?>(null) }
    var numeric by remember { mutableStateOf<Evidence.Numeric?>(null) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        modifier = Modifier.testTag("spoc_dv_dialog"),
        onDismissRequest = close,
        title = { Text(text.getString(R.string.spoc_dv_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(text.getString(R.string.spoc_dv_howto))
                OutlinedTextField(file, { file = it.take(128); message = null; numeric = null },
                    Modifier.testTag("spoc_dv_filename"), enabled = !busy, singleLine = true,
                    label = { Text(text.getString(R.string.spoc_dv_filename)) })
                OutlinedTextField(tce, { tce = it.take(8); message = null; numeric = null },
                    Modifier.testTag("spoc_dv_tce"), enabled = !busy, singleLine = true,
                    label = { Text(text.getString(R.string.spoc_dv_tce)) })
                OutlinedTextField(period, { period = it.take(64); message = null; numeric = null },
                    Modifier.testTag("spoc_dv_period"), enabled = !busy, singleLine = true,
                    label = { Text(text.getString(R.string.spoc_dv_period)) })
                OutlinedTextField(epoch, { epoch = it.take(64); message = null; numeric = null },
                    Modifier.testTag("spoc_dv_epoch"), enabled = !busy, singleLine = true,
                    label = { Text(text.getString(R.string.spoc_dv_epoch)) })
                message?.let { Text(it.render(text), modifier = Modifier.testTag("spoc_dv_status")) }
                numeric?.let { result ->
                    val event = result.key
                    Text(text.getString(R.string.spoc_dv_probability, result.probabilityText),
                        modifier = Modifier.testTag("spoc_dv_probability"))
                    Text(text.getString(R.string.spoc_dv_identity, event.ticId.toString(), event.firstSector.toString(),
                        event.lastSector.toString(), event.tce.toString()))
                    Text(text.getString(R.string.spoc_dv_timing, event.periodDays, event.epochBtjd))
                    Text(text.getString(R.string.spoc_dv_process, result.pipelineTaskId.toString()))
                    Text(text.getString(R.string.spoc_dv_product, event.productFilename, result.sourceUrl, result.xmlSha256))
                    Text(text.getString(R.string.spoc_dv_scope))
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
                        message = DvrMessage(R.string.spoc_dv_invalid)
                    } else {
                        busy = true
                        scope.launch {
                            try {
                                when (val result = withContext(Dispatchers.IO) {
                                    TessSpocDvBootstrapImporter.readVerifiedDvr(fetchDvr(verifiedUrl, key.productFilename), key)
                                }) {
                                    is Evidence.Numeric -> numeric = result
                                    is Evidence.Unavailable -> message = if (result.reason == TessSpocDvBootstrapImporter.Reason.ARCHIVE_REPORTED_ZERO) {
                                        DvrMessage(R.string.spoc_dv_archive_zero)
                                    } else {
                                        DvrMessage(R.string.spoc_dv_unavailable, result.reason.name)
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: IOException) {
                                message = DvrMessage(R.string.spoc_dv_download_failed)
                            } finally {
                                busy = false
                            }
                        }
                    }
                }
            ) { Text(text.getString(if (busy) R.string.spoc_dv_checking else R.string.spoc_dv_check)) }
        },
        dismissButton = { TextButton(onClick = close, modifier = Modifier.testTag("spoc_dv_close")) { Text(text.getString(R.string.spoc_dv_close)) } }
    )
}

private data class DvrMessage(val resource: Int, val diagnostic: String? = null) {
    fun render(context: android.content.Context): String = if (diagnostic == null) {
        context.getString(resource)
    } else {
        context.getString(resource, diagnostic)
    }
}

@Composable
private fun currentDvrResources(): android.content.Context {
    val context = LocalContext.current
    val language = LocalAppLanguage.current
    return remember(context, language) { localizedAppContext(context) }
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
        if (allowMastRedirect) {
            val redirect = TessSpocDvBootstrapImporter.officialRedirect(status, connection.getHeaderField("Location"), filename)
            if (redirect != null) return fetchDvr(redirect, filename, allowMastRedirect = false)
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
