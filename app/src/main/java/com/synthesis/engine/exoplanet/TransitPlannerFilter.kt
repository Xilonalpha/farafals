package com.synthesis.engine.exoplanet

/** Standard solar-center altitude limits for ground-observing preferences (USNO RST definitions). */
enum class TransitTwilight(val solarAltitudeLimitDeg: Double) {
    CIVIL(-6.0), NAUTICAL(-12.0), ASTRONOMICAL(-18.0);

    internal fun accepts(solarAltitudeDeg: Double): Boolean =
        solarAltitudeDeg.isFinite() && solarAltitudeDeg <= solarAltitudeLimitDeg
}

/** Observation preferences, not planetary validity requirements. Null means unrestricted. */
data class TransitPlannerFilter(
    val maxVisualMagnitude: Double? = null,
    val minPeriodDays: Double? = null,
    val maxPeriodDays: Double? = null,
    val minDepthPercent: Double? = null,
    val minDurationMinutes: Double? = null,
    val twilight: TransitTwilight = TransitTwilight.NAUTICAL,
) {
    init {
        require(maxVisualMagnitude?.isFinite() != false)
        require(minPeriodDays == null || minPeriodDays.isFinite() && minPeriodDays > 0)
        require(maxPeriodDays == null || maxPeriodDays.isFinite() && maxPeriodDays > 0)
        require(minPeriodDays == null || maxPeriodDays == null || minPeriodDays <= maxPeriodDays)
        require(minDepthPercent == null || minDepthPercent.isFinite() && minDepthPercent in 0.0..<100.0)
        require(minDurationMinutes == null || minDurationMinutes.isFinite() && minDurationMinutes >= 0)
    }

    internal fun accepts(period: Double, durationHours: Double, depthPpm: Double, magnitude: Double?): Boolean =
        period.isFinite() && period > 0 && durationHours.isFinite() && durationHours > 0 &&
            durationHours / 24 < period && depthPpm.isFinite() && depthPpm > 0 && depthPpm < 1_000_000 &&
            (minPeriodDays == null || period >= minPeriodDays) &&
            (maxPeriodDays == null || period <= maxPeriodDays) &&
            (minDepthPercent == null || depthPpm >= minDepthPercent * 10_000) &&
            (minDurationMinutes == null || durationHours >= minDurationMinutes / 60) &&
            (maxVisualMagnitude == null || magnitude != null && magnitude.isFinite() && magnitude <= maxVisualMagnitude)
}

/** PSCompPars has one row per planet; traverse by that unique archive name, not unstable offsets. */
internal fun transitPlannerArchiveQuery(afterName: String?): String =
    "select top 250 pl_name,hostname,ra,dec,pl_orbper,pl_orbpererr1,pl_orbpererr2,pl_tranmid,pl_tranmiderr1,pl_tranmiderr2,pl_tranmid_systemref,pl_tranmid_reflink,pl_orbper_reflink,pl_trandur,pl_trandep,sy_vmag " +
        "from pscomppars where tran_flag=1 and pl_name is not null and ra >= 0 and ra < 360 and dec >= -90 and dec <= 90 " +
        "and pl_orbper > 0 and pl_tranmid > 0 and pl_tranmid_systemref = 'BJD-TDB' " +
        "and pl_tranmid_reflink = pl_orbper_reflink and pl_trandur > 0 and pl_trandep > 0 and pl_trandep < 100 " +
        (afterName?.let { "and pl_name > '${it.replace("'", "''")}' " } ?: "") +
        "order by pl_name asc"
