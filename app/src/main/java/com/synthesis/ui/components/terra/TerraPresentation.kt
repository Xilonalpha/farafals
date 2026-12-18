package com.synthesis.ui.components.terra

import java.util.Locale

/** Missing/non-finite physical values are never rounded or rendered as a real zero. */
internal fun terraMeasurement(value: Double?, digits: Int = 0, unit: String = ""): String {
    val finite = value?.takeIf { it.isFinite() } ?: return "N/A"
    return String.format(Locale.US, "%.${digits}f", finite) + if (unit.isEmpty()) "" else " $unit"
}

internal fun terraProgress(value: Float): Float? = value.takeIf { it.isFinite() && it in 0f..1f }

/** Snapshot/source labels are data provenance, not network connectivity indicators. */
internal fun terraOriginLabel(origin: String?): String = when (origin?.uppercase(Locale.ROOT)) {
    "LIVE" -> "LIVE"
    "CACHE", "CACHED" -> "CACHE"
    "LITERATURE" -> "LITERATURĂ"
    "MODEL" -> "MODEL"
    "ESTIMATE", "ESTIMATED" -> "ESTIMARE"
    else -> "N/A"
}
