package com.synthesis.engine.xilon

/** Keep only measured uncertainties. Never impute a weight from another cadence.
 * Partial curves may be searched for review but cannot authorize promotion. */
internal fun TessFitsLightCurveEngine.ParsedFitsTable.measuredRows():
    TessFitsLightCurveEngine.ParsedFitsTable? {
    val errors = fluxErrors ?: return null
    if (times.size != errors.size || fluxes.size != errors.size ||
        (cadenceNumbers != null && cadenceNumbers.size != errors.size)) return null
    fun valid(x: Double) = x.isFinite() && x > 0 && (x*x).let { it.isFinite() && it > 0 && (1/it).isFinite() }
    val count = errors.count(::valid)
    if (count == 0) return null
    if (count == errors.size) return this
    val t = DoubleArray(count)
    val f = DoubleArray(count)
    val e = DoubleArray(count)
    val c = cadenceNumbers?.let { LongArray(count) }
    var j = 0
    for (i in errors.indices) if (valid(errors[i])) {
        t[j] = times[i]
        f[j] = fluxes[i]
        e[j] = errors[i]
        if (c != null) c[j] = requireNotNull(cadenceNumbers)[i]
        j++
    }
    return copy(times=t, fluxes=f, fluxErrors=e, cadenceNumbers=c,
        fluxUncertaintyStatus="PARTIAL_MEASURED_ROWS_REVIEW_ONLY")
}
