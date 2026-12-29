package com.synthesis.engine.xilon

import com.synthesis.data.remote.dto.ConfirmedExoplanetDto
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.round

internal data class CatalogTimingErrors(val periodDays: Double, val epochDays: Double) {
    companion object {
        fun fromArchive(periodPlus: Double?, periodMinus: Double?, epochPlus: Double?, epochMinus: Double?): CatalogTimingErrors? {
            fun amplitude(plus: Double?, minus: Double?): Double? =
                if (plus != null && minus != null && plus.isFinite() && minus.isFinite() && plus >= 0.0 && minus <= 0.0)
                    max(plus, abs(minus)).takeIf { it > 0 } else null
            return CatalogTimingErrors(amplitude(periodPlus, periodMinus) ?: return null,
                amplitude(epochPlus, epochMinus) ?: return null)
        }
    }

    /** A conservative linear timing margin using reported error amplitudes, not a confidence guarantee. */
    fun timingMarginDays(ephemeris: HunterEphemeris, startBtjd: Double, endBtjd: Double): Double {
        val maxCycles = max(abs(round((startBtjd - ephemeris.epochBtjd) / ephemeris.periodDays)),
            abs(round((endBtjd - ephemeris.epochBtjd) / ephemeris.periodDays))) + 1
        return epochDays + maxCycles * periodDays
    }
}

internal const val NASA_CONFIRMED_TIMING_COLUMNS =
    "pl_orbper,pl_orbpererr1,pl_orbpererr2,pl_orbper_reflink," +
        "pl_tranmid,pl_tranmiderr1,pl_tranmiderr2,pl_tranmid_systemref,pl_tranmid_reflink,pl_trandur," +
        "pl_orbperlim,pl_tranmidlim"

internal data class ConfirmedCatalogTiming(val ephemeris: HunterEphemeris, val errors: CatalogTimingErrors?) {
    fun supportsDirectMatch(local: HunterEphemeris, startBtjd: Double, endBtjd: Double): Boolean {
        val first = ceil((startBtjd - local.epochBtjd) / local.periodDays)
        val last = floor((endBtjd - local.epochBtjd) / local.periodDays)
        if (last - first < 1) return false
        val match = HunterTceMatcher.compare(local, ephemeris, startBtjd, endBtjd) ?: return false
        val margin = errors?.timingMarginDays(ephemeris, startBtjd, endBtjd) ?: return false
        return match.multiplier == 1 && match.predictedLongEvents >= 2 && margin.isFinite() &&
            match.maximumPhaseErrorDays + margin <= match.allowedPhaseErrorDays
    }
}

internal fun ConfirmedExoplanetDto.catalogTiming(requireMeasuredFlags: Boolean = false): ConfirmedCatalogTiming? {
    val tic = ticId?.trim()?.uppercase()?.removePrefix("TIC")?.trim()?.toLongOrNull() ?: return null
    val epoch = transitMidpointBjd?.takeIf { it in 2450000.0..2600000.0 } ?: return null
    if (transitMidpointFrame != "BJD-TDB") return null
    val period = plOrbPer ?: return null
    val duration = plTranDur ?: return null
    val model = runCatching { HunterEphemeris(tic, period, epoch - 2457000.0, duration) }.getOrNull() ?: return null
    // A composite row can independently pick parameters from different publications.
    val allowedFlags = if (requireMeasuredFlags) periodLimit == 0 && epochLimit == 0
        else (periodLimit == null || periodLimit == 0) && (epochLimit == null || epochLimit == 0)
    val errors = if (allowedFlags && !periodReference.isNullOrBlank() && periodReference == transitMidpointReference)
        CatalogTimingErrors.fromArchive(periodErrorPlus, periodErrorMinus, epochErrorPlus, epochErrorMinus) else null
    return ConfirmedCatalogTiming(model, errors)
}
