package com.synthesis.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.synthesis.ui.i18n.Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream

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
    val bytes = create().also { require(it.size in 1..(8 * 1024 * 1024)) }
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
    val scope = rememberCoroutineScope()
    var prepared by remember { mutableStateOf<ScientificDocumentWriter?>(null) }
    var writing by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mimeType)) { uri: Uri? ->
        val snapshot = prepared
        prepared = null
        if (uri != null && snapshot != null) {
            scope.launch {
                writing = true
                try {
                    withContext(Dispatchers.IO) {
                        val stream = context.contentResolver.openOutputStream(uri)
                            ?: error("No export destination")
                        stream.use { snapshot.write(it) }
                    }
                    status = "Export salvat."
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    status = "Exportul nu a putut fi salvat."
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
                status = "Datele nu au putut fi exportate."
            } finally {
                writing = false
            }
        }
    }) { Text(label) }
    status?.let { Text(it) }
}
