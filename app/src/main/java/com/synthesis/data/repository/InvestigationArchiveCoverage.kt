package com.synthesis.data.repository

/** Exact eligibility counts under existing observation semantics, not an inferential statistic. */
internal class InvestigationArchiveCoverage {
    var rows = 0L
        private set
    var finiteMeasurements = 0L
        private set
    var verifiedEventTimes = 0L
        private set

    fun row(value: Double, hasVerifiedEventTime: Boolean) {
        rows++
        if (value.isFinite()) finiteMeasurements++
        if (hasVerifiedEventTime) verifiedEventTimes++
    }
}
