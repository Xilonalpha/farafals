package com.synthesis.engine.xilon

private val supportedSpocLightCurve =
    Regex("""mast:TESS/product/tess\d{13}-s(\d{4})-(\d{16})-\d{4}-s_lc\.fits""")

/** Pairing is by the full public SPOC product identifier, not by TIC alone. */
internal fun tessPairedTargetPixelUri(tic: String, sector: Int, lightCurveUri: String): String? {
    val parsed = supportedSpocLightCurve.matchEntire(lightCurveUri) ?: return null
    if (tic.toLongOrNull()?.let { it > 0 && it == parsed.groupValues[2].toLongOrNull() } != true ||
        sector <= 0 || parsed.groupValues[1].toIntOrNull() != sector) return null
    return lightCurveUri.removeSuffix("_lc.fits") + "_tp.fits"
}
