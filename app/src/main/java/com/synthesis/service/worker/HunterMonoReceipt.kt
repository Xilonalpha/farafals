package com.synthesis.service.worker

import com.synthesis.engine.xilon.IsolatedDipMeasurement
import org.json.JSONObject

/** Provenance and descriptive measurements for a single threshold-screen dip. */
internal object HunterMonoReceipt {
    fun event(sector: Int, filename: String, url: String, sha256: String, dip: IsolatedDipMeasurement): JSONObject =
        JSONObject().put("sector", sector)
            .put("epochBtjd", dip.epochBtjd).put("sha256", sha256)
            .put("filename", filename).put("url", url)
            .put("measurement", JSONObject()
                .put("method", "SECTOR_MEDIAN_MAD_NATIVE_THRESHOLD_V1")
                .put("epochDefinition", "MIDPOINT_FIRST_LAST_BELOW_SCREEN_THRESHOLD")
                .put("dipDepthPpm", dip.relativeDepthPpm ?: JSONObject.NULL)
                .put("baselineDetrendedResidual", dip.baseline)
                .put("eventMedianDetrendedResidual", dip.eventMedianFlux)
                .put("baselineRobustScatterResidual", dip.robustScatter)
                .put("firstHalfMedianRelativeDepthPpm", dip.firstHalfMedianRelativeDepthPpm ?: JSONObject.NULL)
                .put("secondHalfMedianRelativeDepthPpm", dip.secondHalfMedianRelativeDepthPpm ?: JSONObject.NULL)
                .put("shapeStatus", "HALF_SCREEN_MEDIANS_DESCRIPTIVE_NO_TRANSIT_FIT")
                .put("screenThreshold", "FLUX_DEFICIT_GE_3_MAX_SECTOR_MAD_AND_CADENCE_ERROR")
                .put("beforeBtjd", dip.beforeBtjd).put("firstBelowBtjd", dip.firstBelowBtjd)
                .put("lastBelowBtjd", dip.lastBelowBtjd).put("afterBtjd", dip.afterBtjd)
                .put("thresholdWidthLowerHours", dip.lowerThresholdWidthHours)
                .put("thresholdWidthUpperHours", dip.upperThresholdWidthHours)
                .put("durationStatus", "SCREEN_THRESHOLD_CADENCE_BRACKETS_NOT_T14_OR_CONFIDENCE_INTERVAL")
                .put("medianObservedCadenceSeconds", dip.cadenceSeconds)
                .put("belowThresholdCadences", dip.belowThresholdCadences)
                .put("distinctUsableCadences", dip.distinctUsableCadences)
                .put("physicalTransitDurationHours", JSONObject.NULL)
                .put("epochUncertaintyBtjdDays", JSONObject.NULL)
                .put("depthUncertaintyPpm", JSONObject.NULL)
                .put("uncertaintyStatus", "NOT_ESTIMATED_CORRELATED_NOISE_AND_SELECTION_UNCALIBRATED"))
}
