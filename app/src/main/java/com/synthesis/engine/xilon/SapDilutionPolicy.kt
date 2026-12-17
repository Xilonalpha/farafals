package com.synthesis.engine.xilon

/** Approximate Gaia-G aperture model, not a measured TESS dilution correction. */
internal fun estimateSapDilutionDepth(depthPpm: Double, ratio: Double, fluxColumn: String?, verifiedTic: Boolean): Double? {
    if (!verifiedTic || fluxColumn != "SAP_FLUX") return null
    if (!depthPpm.isFinite() || depthPpm <= 0.0 || depthPpm >= 1e6 || !ratio.isFinite() || ratio < 0.0) return null
    return (depthPpm * (1.0 + ratio)).takeIf { it.isFinite() }
}
