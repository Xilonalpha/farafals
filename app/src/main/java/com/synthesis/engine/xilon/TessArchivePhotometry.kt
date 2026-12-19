package com.synthesis.engine.xilon

import com.synthesis.domain.model.exoplanet.PhotometricDataPoint

internal const val WASP12_TIC = "86396382"
internal const val WASP12_SECTOR = 20

internal data class TessArchivePhotometry(
    val tic: String,
    val sector: Int,
    val dataUri: String,
    val fluxColumn: String,
    val cadenceSeconds: Double,
    val points: List<PhotometricDataPoint>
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
