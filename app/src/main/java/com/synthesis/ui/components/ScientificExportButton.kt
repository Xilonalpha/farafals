package com.synthesis.ui.components

import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.synthesis.R
import com.synthesis.ui.i18n.LocalAppLanguage
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.localizedAppContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream

private enum class ExportStatus(@StringRes val resource: Int) {
    SAVED(R.string.scientific_export_saved),
    WRITE_FAILED(R.string.scientific_export_write_failed),
    PREPARE_FAILED(R.string.scientific_export_prepare_failed),
}

private fun interface ScientificDocumentWriter {
    suspend fun write(output: OutputStream)
}

@Composable
internal fun ScientificExportButton(
    label: String,
    suggestedName: String,
    mimeType: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    create: suspend () -> ByteArray,
) = PreparedScientificDocumentButton(label, suggestedName, mimeType, enabled, modifier) {
    val bytes = create().also { require(it.isNotEmpty()) }
    ScientificDocumentWriter { it.write(bytes) }
}

/** For full time series: captures the selected immutable observation, and writes incrementally. */
@Composable
internal fun ScientificStreamExportButton(
    label: String,
    suggestedName: String,
    mimeType: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    write: suspend (OutputStream) -> Unit,
) = PreparedScientificDocumentButton(label, suggestedName, mimeType, enabled, modifier) {
    ScientificDocumentWriter { write(it) }
}

/** An explicit Android document picker chooses the destination. */
@Composable
private fun PreparedScientificDocumentButton(
    label: String,
    suggestedName: String,
    mimeType: String,
    enabled: Boolean,
    modifier: Modifier,
    prepare: suspend () -> ScientificDocumentWriter,
) {
    val context = LocalContext.current
    val language = LocalAppLanguage.current
    val localized = remember(context, language) { localizedAppContext(context) }
    val scope = rememberCoroutineScope()
    var prepared by remember { mutableStateOf<ScientificDocumentWriter?>(null) }
    var writing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<ExportStatus?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mimeType)) { uri: Uri? ->
        val snapshot = prepared
        prepared = null
        if (uri != null && snapshot == null) {
            // Recreation can discard a prepared closure while the system picker is open.
            // Never leave an untouched placeholder looking like a successful export.
            status = ExportStatus.PREPARE_FAILED
            scope.launch(Dispatchers.IO) {
                try {
                    DocumentsContract.deleteDocument(context.contentResolver, uri)
                } catch (_: Exception) {
                    // Cleanup is optional for document providers; the UI still reports failure.
                }
            }
        } else if (uri != null && snapshot != null) {
            scope.launch {
                writing = true
                try {
                    withContext(Dispatchers.IO) {
                        val resolver = context.contentResolver
                        writeScientificDocument(
                            cacheDirectory = context.cacheDir,
                            openDestination = {
                                resolver.openOutputStream(uri, "wt") ?: error("No export destination")
                            },
                            removeIncompleteDestination = {
                                // CreateDocument never overwrites an existing user file.
                                DocumentsContract.deleteDocument(resolver, uri)
                            },
                            write = snapshot::write,
                        )
                    }
                    status = ExportStatus.SAVED
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    status = ExportStatus.WRITE_FAILED
                } finally {
                    writing = false
                }
            }
        }
    }
    OutlinedButton(modifier = modifier, enabled = enabled && !writing && prepared == null, onClick = {
        status = null
        scope.launch {
            writing = true
            try {
                prepared = withContext(Dispatchers.Default) { prepare() }
                picker.launch(suggestedName)
            } catch (e: CancellationException) {
                prepared = null
                throw e
            } catch (_: Exception) {
                prepared = null
                status = ExportStatus.PREPARE_FAILED
            } finally {
                writing = false
            }
        }
    }) { Text(label) }
    status?.let { MaterialText(localized.getString(it.resource)) }
}
