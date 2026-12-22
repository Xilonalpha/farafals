package com.synthesis.engine.xilon

import com.synthesis.domain.model.exoplanet.PhotometricDataPoint

internal const val WASP12_TIC = "86396382"
internal const val WASP12_SECTOR = 20

// Two official transport addresses for the same pinned SPOC product.
internal const val WASP12_FITS_NAME = "tess2019357164649-s0020-0000000086396382-0165-s_lc.fits"
internal const val WASP12_DATA_URI = "mast:TESS/product/$WASP12_FITS_NAME"
internal fun wasp12OfficialArchiveUrls() = listOf(
    "https://archive.stsci.edu/missions/tess/tid/s0020/0000/0000/8639/6382/$WASP12_FITS_NAME",
    "https://mast.stsci.edu/api/v0.1/Download/file?uri=" + java.net.URLEncoder.encode(WASP12_DATA_URI, "UTF-8")
)

// Only network interruptions and temporary service errors permit another
// official origin. HTTP rate limits, trust failures and invalid data fail closed.
internal fun wasp12MayRetryTransport(error: java.io.IOException, status: Int? = null): Boolean {
    val chain = generateSequence<Throwable>(error) { it.cause }.take(16).toList()
    if (chain.any { it is javax.net.ssl.SSLException || it is java.security.cert.CertificateException ||
        it is java.security.cert.CertPathValidatorException }) return false
    return if (status != null) status in setOf(500, 502, 503, 504)
        else chain.any { it is java.io.EOFException || it is java.io.InterruptedIOException ||
            it is java.net.SocketException || it is java.net.UnknownHostException }
}

internal data class TessArchivePhotometry(
    val tic: String,
    val sector: Int,
    val dataUri: String,
    val fluxColumn: String,
    val cadenceSeconds: Double,
    val points: List<PhotometricDataPoint>,
    val sourceUrl: String,
    val fitsSha256: String
)

// Incoming times are already validated and converted to BTJD by the FITS parser.
// This is relative flux normalized by the median of this product, not differential ground photometry.
internal fun normalizeTessArchivePhotometry(
    btjd: DoubleArray, flux: DoubleArray, errors: DoubleArray?
): List<PhotometricDataPoint> {
    require(btjd.size == flux.size && (errors == null || errors.size == flux.size))
    val indices = btjd.indices.filter { btjd[it].isFinite() && flux[it].isFinite() && flux[it] > 0.0 }
        .groupBy { btjd[it] }.values.filter { it.size == 1 }.map { it.single() }.sortedBy { btjd[it] }
    if (indices.isEmpty()) return emptyList()
    val sorted = indices.map { flux[it] }.sorted()
    val median = sorted[sorted.lastIndex / 2] / 2 + sorted[sorted.size / 2] / 2
    if (!median.isFinite() || median <= 0.0) return emptyList()
    val first = btjd[indices.first()]
    return indices.mapNotNull { i ->
        val relative = flux[i] / median
        val bjd = btjd[i] + 2457000.0
        if (!relative.isFinite() || relative <= 0.0 || !bjd.isFinite() || bjd <= 2400000.0) return@mapNotNull null
        PhotometricDataPoint(
            minuteOffset = (btjd[i] - first) * 1440.0,
            bjdTime = bjd,
            relativeFlux = relative,
            fluxError = errors?.get(i)?.takeIf { it.isFinite() && it > 0 }?.div(median)
                ?.takeIf { it.isFinite() && it > 0 } ?: Double.NaN
        )
    }
}
