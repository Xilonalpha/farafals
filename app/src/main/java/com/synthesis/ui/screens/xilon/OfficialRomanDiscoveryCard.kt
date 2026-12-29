package com.synthesis.ui.screens.xilon

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.synthesis.R
import com.synthesis.data.remote.api.RomanWfiArchive
import com.synthesis.data.remote.api.RomanWfiProductDownload
import com.synthesis.service.RomanArchiveReceipt
import com.synthesis.service.RomanEvidenceExport
import com.synthesis.service.writePdf
import com.synthesis.ui.components.ScientificStreamExportButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.time.Instant
import java.util.concurrent.TimeUnit

/** Independent official archive entry point: never changes TIC, BLS, SPOC, or Hunter state. */
@Composable
internal fun OfficialRomanDiscoveryCard() {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("xilon_roman_open"),
        onClick = { open = true }
    ) { Text(romanString(R.string.xilon_roman_entry)) }
    if (open) RomanArchiveDialog { open = false }
}

@Composable
private fun RomanArchiveDialog(close: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val archive = remember(context) {
        RomanWfiArchive(OkHttpClient.Builder().callTimeout(18, TimeUnit.SECONDS).build(),
            java.io.File(context.filesDir, "roman/last-wfi-metadata-v2.bin"))
    }
    val downloader = remember(context) {
        RomanWfiProductDownload(java.io.File(context.filesDir, "roman-verified"))
    }
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    var programInput by remember { mutableStateOf("1008") }
    val requestedProgram = programInput.toIntOrNull()?.takeIf { it > 0 }
    var priorOffsets by remember { mutableStateOf(emptyList<Int>()) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf<RomanWfiArchive.Page?>(null) }
    var selected by remember { mutableStateOf<RomanArchiveReceipt?>(null) }
    var downloading by remember { mutableStateOf(false) }
    var downloadFailed by remember { mutableStateOf(false) }
    var download by remember { mutableStateOf<RomanWfiProductDownload.Receipt?>(null) }

    fun requestCommissioning() {
        if (downloading) return
        downloading = true
        downloadFailed = false
        download = null
        scope.launch {
            try {
                download = downloader.downloadCommissioningSegmentation()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                downloadFailed = true
            } finally { downloading = false }
        }
    }

    fun fetch(program: Int, offset: Int, backStack: List<Int>) {
        if (loading) return
        loading = true
        failed = false
        selected = null
        scope.launch {
            try {
                page = archive.search(program = program, offset = offset, limit = 10)
                priorOffsets = backStack
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
            } finally {
                loading = false
            }
        }
    }
    AlertDialog(
        modifier = Modifier.testTag("xilon_roman_dialog"),
        onDismissRequest = close,
        title = { Text(romanString(R.string.xilon_roman_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(romanString(R.string.xilon_roman_mission))
                Text(romanString(R.string.xilon_roman_unavailable),
                    modifier = Modifier.testTag("xilon_roman_analysis_unavailable"),
                    style = MaterialTheme.typography.titleSmall)
                Text(romanString(R.string.xilon_roman_method))
                Text(romanString(R.string.xilon_roman_timeseries))
                TextButton(onClick = {
                    runCatching { uriHandler.openUri("https://roman-docs.stsci.edu/roman-news-hub/roman-commissioning-datasets/high-cadence-time-series-datasets") }
                }) { Text(romanString(R.string.xilon_roman_timeseries_link)) }
                OutlinedTextField(
                    value = programInput,
                    onValueChange = { programInput = it.filter { c -> c in '0'..'9' }.take(10) },
                    label = { Text(romanString(R.string.xilon_roman_program)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("xilon_roman_program"),
                )
                Text(romanString(R.string.xilon_roman_separation))
                TextButton(onClick = {
                    runCatching { uriHandler.openUri("https://archive.stsci.edu/missions-and-data/roman/") }
                }) { Text(romanString(R.string.xilon_roman_archive_docs)) }
                TextButton(onClick = ::requestCommissioning, enabled = !downloading,
                    modifier = Modifier.testTag("xilon_roman_download_asdf")) {
                    Text(romanString(if (downloading) R.string.xilon_roman_asdf_wait else R.string.xilon_roman_asdf))
                }
                if (downloadFailed) Text(romanString(R.string.xilon_roman_asdf_failed))
                download?.let { product ->
                    Text(romanString(R.string.xilon_roman_asdf_ready, product.filename, product.size),
                        modifier = Modifier.testTag("xilon_roman_asdf_ready"))
                    if (product.locality == "CACHE") Text(romanString(R.string.xilon_roman_asdf_cache))
                    else if (product.resumedBytes > 0) Text(romanString(R.string.xilon_roman_asdf_resumed, product.resumedBytes))
                    Text(romanString(R.string.xilon_roman_product_hash, product.sha256))
                    ScientificStreamExportButton(romanString(R.string.xilon_roman_asdf_save), product.filename,
                        "application/octet-stream") { output ->
                        // Cached artifact is private and content-addressed; verify before external export.
                        check(product.file.isFile && product.file.length() == product.size)
                        val bytes = product.file.readBytes()
                        check(bytes.size.toLong() == product.size && java.security.MessageDigest.getInstance("SHA-256")
                            .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) } == product.sha256)
                        output.write(bytes)
                    }
                    val receipt = RomanArchiveReceipt(
                        observationId = RomanWfiProductDownload.DATASET, productId = product.filename,
                        sourceUrl = product.sourceUrl, productLocator = product.sourceUrl,
                        retrievedUtc = Instant.parse(product.downloadedAtUtc), responseSha256 = null,
                        instrument = product.instrument, productType = "SEGMENTATION_MAP_ASDF",
                        calibrationLevel = product.productLevel.toString(), observationTime = null,
                        observationTimeScale = null, locality = product.locality, program = 1008, access = "PUBLIC",
                        productSha256 = product.sha256, productBytes = product.size, productPurpose = product.purpose,
                    )
                    val prefix = "Roman-commissioning-${product.sha256.take(12)}"
                    ScientificStreamExportButton(romanString(R.string.xilon_roman_csv), "$prefix.csv", "text/csv") {
                        RomanEvidenceExport.writeCsv(receipt, it)
                    }
                    ScientificStreamExportButton(romanString(R.string.xilon_roman_json), "$prefix.json", "application/json") {
                        RomanEvidenceExport.writeJson(receipt, it)
                    }
                    ScientificStreamExportButton(romanString(R.string.xilon_roman_pdf), "$prefix.pdf", "application/pdf") {
                        RomanEvidenceExport.writePdf(receipt, it)
                    }
                }
                OfficialRomanCgiCard()
                if (loading) Text(romanString(R.string.xilon_roman_loading))
                if (failed) Text(romanString(R.string.xilon_roman_failed), modifier = Modifier.testTag("xilon_roman_fetch_failed"))
                page?.let { received ->
                    val unavailable = romanString(R.string.xilon_roman_na)
                    Text(romanString(R.string.xilon_roman_page, received.program, received.offset, received.rows.size),
                        modifier = Modifier.testTag("xilon_roman_catalog_page"))
                    Text(romanString(R.string.xilon_roman_received, received.retrievedAtUtc))
                    Text(romanString(R.string.xilon_roman_hash, received.responseSha256))
                    Text(received.sourceUrl)
                    if (received.locality == "CACHE") Text(romanString(R.string.xilon_roman_cached))
                    if (received.rows.isEmpty()) Text(romanString(R.string.xilon_roman_empty))
                    if (received.rows.isNotEmpty()) Text(romanString(R.string.xilon_roman_select_for_export))
                    val utc = runCatching { Instant.parse(received.retrievedAtUtc) }.getOrNull()
                    received.rows.forEach { row ->
                        OutlinedButton(
                            enabled = utc != null,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            onClick = {
                                if (utc != null) selected = RomanArchiveReceipt(
                                    observationId = row.fileSetName,
                                    productId = row.archiveFileId,
                                    sourceUrl = received.sourceUrl,
                                    productLocator = null,
                                    retrievedUtc = utc,
                                    responseSha256 = received.responseSha256,
                                    instrument = row.instrument,
                                    productType = row.productType,
                                    calibrationLevel = row.productLevel,
                                    observationTime = null,
                                    observationTimeScale = null,
                                    locality = received.locality,
                                    program = received.program,
                                    requestOffset = received.offset,
                                    requestLimit = received.limit,
                                    opticalElement = row.opticalElement,
                                    exposureSeconds = row.exposureSeconds,
                                    datasetCategory = row.datasetCategory,
                                    access = row.access
                                )
                            }
                        ) {
                            Column {
                                Text(romanString(R.string.xilon_roman_row, row.fileSetName, row.archiveFileId))
                                Text(romanString(R.string.xilon_roman_row_type,
                                    row.instrument, row.productLevel, row.productType ?: unavailable))
                            }
                        }
                    }
                    selected?.let { receipt ->
                        Text(romanString(R.string.xilon_roman_row, receipt.observationId, receipt.productId))
                        val fileId = receipt.productId.filter { it.isLetterOrDigit() || it in "_-" }.take(100)
                        val filename = "Roman-WFI-$fileId"
                        ScientificStreamExportButton(romanString(R.string.xilon_roman_csv), "$filename.csv",
                            "text/csv", modifier = Modifier.testTag("xilon_roman_export_csv")) {
                            RomanEvidenceExport.writeCsv(receipt, it)
                        }
                        ScientificStreamExportButton(romanString(R.string.xilon_roman_json), "$filename.json",
                            "application/json") { RomanEvidenceExport.writeJson(receipt, it) }
                        ScientificStreamExportButton(romanString(R.string.xilon_roman_pdf), "$filename.pdf",
                            "application/pdf") { RomanEvidenceExport.writePdf(receipt, it) }
                    }
                    priorOffsets.lastOrNull()?.let { previous ->
                        TextButton(onClick = { fetch(received.program, previous, priorOffsets.dropLast(1)) },
                            enabled = !loading) { Text(romanString(R.string.xilon_roman_previous)) }
                    }
                    received.nextOffset()?.let { next ->
                        TextButton(onClick = { fetch(received.program, next, priorOffsets + received.offset) },
                            enabled = !loading) { Text(romanString(R.string.xilon_roman_next)) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !loading && requestedProgram != null,
                modifier = Modifier.testTag("xilon_roman_fetch"),
                onClick = { requestedProgram?.let { fetch(it, 0, emptyList()) } }
            ) { Text(romanString(R.string.xilon_roman_fetch)) }
        },
        dismissButton = { TextButton(onClick = close, modifier = Modifier.testTag("xilon_roman_close")) {
            Text(romanString(R.string.xilon_roman_close))
        } }
    )
}

@Composable
internal fun romanString(id: Int, vararg args: Any): String {
    val context = LocalContext.current
    val language = com.synthesis.ui.i18n.LocalAppLanguage.current
    val localized = remember(context, language) { com.synthesis.ui.i18n.localizedAppContext(context) }
    return if (args.isEmpty()) localized.getString(id) else localized.getString(id, *args)
}
