package com.synthesis.ui.screens.xilon

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.synthesis.engine.validation.TessSpocDvBootstrapImporter
import com.synthesis.engine.validation.TessSpocDvrTransport
import com.synthesis.engine.validation.TessSpocEvidenceExport
import com.synthesis.engine.validation.TessSpocDvBootstrapImporter.ArchiveKey
import com.synthesis.engine.validation.TessSpocDvBootstrapImporter.Evidence
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalContext
import com.synthesis.R
import com.synthesis.ui.i18n.LocalAppLanguage
import com.synthesis.ui.i18n.localizedAppContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.io.IOException

/** Independent archive import: nothing here receives or changes an app BLS result. */
@Composable
internal fun OfficialSpocDvCard() {
    val text = currentDvrResources()
    var open by rememberSaveable { mutableStateOf(false) }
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
    val app = LocalContext.current.applicationContext
    val cacheDir = app.cacheDir
    var pending by remember { mutableStateOf<TessSpocEvidenceExport?>(null) }
    var writing by remember { mutableStateOf(false) }
    val locked = busy || writing || pending != null
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val snapshot = pending
        pending = null
        if (uri != null) {
            if (snapshot == null) {
                message = DvrMessage(R.string.spoc_dv_save_lost)
            } else {
                writing = true
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            snapshot.writeAndVerify(
                                openOutput = { app.contentResolver.openOutputStream(uri, "wt") },
                                openInput = { app.contentResolver.openInputStream(uri) },
                                ensureActive = { ensureActive() },
                            )
                        }
                        message = DvrMessage(R.string.spoc_dv_saved)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: IOException) {
                        message = DvrMessage(R.string.spoc_dv_save_failed)
                    } catch (_: SecurityException) {
                        message = DvrMessage(R.string.spoc_dv_save_failed)
                    } catch (_: IllegalArgumentException) {
                        message = DvrMessage(R.string.spoc_dv_save_failed)
                    } finally {
                        writing = false
                    }
                }
            }
        }
    }
    AlertDialog(
        modifier = Modifier.testTag("spoc_dv_dialog"),
        onDismissRequest = { if (!writing && pending == null) close() },
        title = { Text(text.getString(R.string.spoc_dv_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(text.getString(R.string.spoc_dv_howto))
                OutlinedTextField(file, { file = it.take(128); message = null; numeric = null },
                    Modifier.testTag("spoc_dv_filename"), enabled = !locked, singleLine = true,
                    label = { Text(text.getString(R.string.spoc_dv_filename)) })
                OutlinedTextField(tce, { tce = it.take(8); message = null; numeric = null },
                    Modifier.testTag("spoc_dv_tce"), enabled = !locked, singleLine = true,
                    label = { Text(text.getString(R.string.spoc_dv_tce)) })
                OutlinedTextField(period, { period = it.take(64); message = null; numeric = null },
                    Modifier.testTag("spoc_dv_period"), enabled = !locked, singleLine = true,
                    label = { Text(text.getString(R.string.spoc_dv_period)) })
                OutlinedTextField(epoch, { epoch = it.take(64); message = null; numeric = null },
                    Modifier.testTag("spoc_dv_epoch"), enabled = !locked, singleLine = true,
                    label = { Text(text.getString(R.string.spoc_dv_epoch)) })
                message?.let { Text(it.render(text), modifier = Modifier.testTag("spoc_dv_status")) }
                numeric?.let { result ->
                    val event = result.key
                    Text(text.getString(R.string.spoc_dv_probability, result.probabilityText),
                        modifier = Modifier.testTag("spoc_dv_probability"))
                    Text(text.getString(R.string.spoc_dv_identity, event.ticId.toString(), event.firstSector.toString(),
                        event.lastSector.toString(), event.tce.toString()))
                    Text(text.getString(R.string.spoc_dv_timing, result.officialPeriodDaysText, result.officialEpochBtjdText))
                    Text(text.getString(R.string.spoc_dv_process, result.pipelineTaskId.toString()))
                    Text(text.getString(R.string.spoc_dv_product, event.productFilename, result.sourceUrl, result.xmlSha256))
                    Text(text.getString(R.string.spoc_dv_scope))
                    TextButton(
                        enabled = !locked,
                        modifier = Modifier.testTag("spoc_dv_save"),
                        onClick = {
                            message = null
                            val receipt = TessSpocEvidenceExport.fromVerified(result)
                            pending = receipt
                            try {
                                save.launch(receipt.suggestedFilename)
                            } catch (_: ActivityNotFoundException) {
                                pending = null
                                message = DvrMessage(R.string.spoc_dv_save_failed)
                            }
                        },
                    ) { Text(text.getString(R.string.spoc_dv_save)) }
                }
            }
        },
        confirmButton = {
            TextButton(
                modifier = Modifier.testTag("spoc_dv_fetch"),
                enabled = !locked,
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
                                when (val result = TessSpocDvrTransport.fetchVerified(key, cacheDir)) {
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
        dismissButton = { TextButton(onClick = close, enabled = !writing && pending == null, modifier = Modifier.testTag("spoc_dv_close")) { Text(text.getString(R.string.spoc_dv_close)) } }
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
