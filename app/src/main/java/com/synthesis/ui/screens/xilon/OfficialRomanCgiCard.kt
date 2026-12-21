package com.synthesis.ui.screens.xilon

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import com.synthesis.R
import com.synthesis.engine.roman.RomanCgiDownload
import com.synthesis.engine.roman.RomanCgiImagePreview
import com.synthesis.service.RomanArchiveReceipt
import com.synthesis.service.RomanEvidenceExport
import com.synthesis.service.writePdf
import com.synthesis.ui.components.ScientificStreamExportButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal data class RomanCgiDisplay(val bitmap: Bitmap, val lo: Double, val hi: Double)

private fun stretch(image: RomanCgiImagePreview): RomanCgiDisplay {
    val step = (maxOf(image.width, image.height) + 255) / 256
    val width = (image.width + step - 1) / step
    val height = (image.height + step - 1) / step
    val samples = DoubleArray(width * height) { idx ->
        val x0 = (idx % width) * step
        val y0 = (idx / width) * step
        var sum = 0.0
        var count = 0
        for (y in y0 until minOf(y0 + step, image.height))
            for (x in x0 until minOf(x0 + step, image.width)) {
                val value = image.pixels[y * image.width + x]
                if (value.isFinite()) { sum += value; count++ }
            }
        if (count > 0) sum / count else Double.NaN
    }
    val ordered = samples.filter { it.isFinite() }.sorted()
    require(ordered.isNotEmpty())
    val lo = ordered[((ordered.size - 1) * 0.01).toInt()]
    val hi = ordered[((ordered.size - 1) * 0.99).toInt()]
    val colors = IntArray(samples.size) { i ->
        val v = if (!samples[i].isFinite()) 0 else if (hi <= lo) 127
            else (((samples[i] - lo) / (hi - lo)).coerceIn(0.0, 1.0) * 255).roundToInt()
        android.graphics.Color.rgb(v, v, v)
    }
    return RomanCgiDisplay(Bitmap.createBitmap(colors, width, height, Bitmap.Config.ARGB_8888), lo, hi)
}

@Composable
internal fun OfficialRomanCgiCard() {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current.applicationContext
    var loading by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf(false) }
    var display by remember { mutableStateOf<RomanCgiDisplay?>(null) }
    var receipt by remember { mutableStateOf<RomanArchiveReceipt?>(null) }
    var dimensions by remember { mutableStateOf(0 to 0) }
    var unit by remember { mutableStateOf<String?>(null) }
    Column {
        TextButton(modifier = Modifier.testTag("xilon_roman_view_cgi"), enabled = !loading, onClick = {
            loading = true; failure = false; display = null; receipt = null
            scope.launch {
                try {
                    val product = withContext(Dispatchers.IO) { RomanCgiDownload.load(context.filesDir) }
                    val decoded = product.image
                    display = withContext(Dispatchers.Default) { stretch(decoded) }
                    dimensions = decoded.width to decoded.height
                    unit = decoded.unit
                    receipt = RomanArchiveReceipt(
                        observationId = RomanCgiDownload.product.removeSuffix("_l2b.fits"), productId = RomanCgiDownload.product,
                        sourceUrl = RomanCgiDownload.publicUrl, productLocator = RomanCgiDownload.publicUrl,
                        retrievedUtc = product.retrievedUtc, responseSha256 = null, instrument = "CGI",
                        productType = "PSF_REFERENCE_FITS", calibrationLevel = "2b",
                        observationTime = RomanCgiDownload.readoutUtc, observationTimeScale = "UTC_DETECTOR_READOUT",
                        locality = product.locality, program = 1163, access = "PUBLIC", productSha256 = decoded.sha256,
                        productBytes = RomanCgiDownload.productBytes.toLong(), productPurpose = "CGI_COMMISSIONING_PSF_REFERENCE_PREVIEW_ONLY",
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    display = null
                    failure = true
                } finally { loading = false }
            }
        }) { Text(romanString(if (loading) R.string.xilon_roman_cgi_wait else R.string.xilon_roman_cgi_view)) }
        if (failure) Text(romanString(R.string.xilon_roman_cgi_failed))
        display?.let { preview ->
            val w = dimensions.first
            val h = dimensions.second
            Text(romanString(R.string.xilon_roman_cgi_axes, w, h))
            Text(romanString(R.string.xilon_roman_cgi_scale, preview.lo, preview.hi, unit ?: "N/A"))
            Image(preview.bitmap.asImageBitmap(), romanString(R.string.xilon_roman_cgi_axes, w, h),
                modifier = Modifier.fillMaxWidth().aspectRatio(preview.bitmap.width.toFloat() / preview.bitmap.height)
                    .testTag("xilon_roman_cgi_preview"))
        }
        receipt?.let { snapshot ->
            Text(romanString(
                if (snapshot.locality == "CACHE") R.string.xilon_roman_cgi_cache else R.string.xilon_roman_cgi_live,
                snapshot.retrievedUtc.toString()
            ))
            Text(romanString(R.string.xilon_roman_product_hash, snapshot.productSha256.orEmpty()))
            val stem = "Roman-CGI-reference-${snapshot.productSha256?.take(12)}"
            ScientificStreamExportButton(romanString(R.string.xilon_roman_csv), "$stem.csv", "text/csv") {
                RomanEvidenceExport.writeCsv(snapshot, it)
            }
            ScientificStreamExportButton(romanString(R.string.xilon_roman_json), "$stem.json", "application/json") {
                RomanEvidenceExport.writeJson(snapshot, it)
            }
            ScientificStreamExportButton(romanString(R.string.xilon_roman_pdf), "$stem.pdf", "application/pdf") {
                RomanEvidenceExport.writePdf(snapshot, it)
            }
        }
    }
}
