package com.synthesis.service.worker

import com.synthesis.engine.xilon.IsolatedDipMeasurement
import org.json.JSONObject

/** Provenance and descriptive measurements for a single threshold-screen dip. */
internal object HunterMonoReceipt {
    /** Preserve unresolved multi-sector dip measurements (including zero
     * reported events) without inferring an orbit or a false alarm label.
     * Single-dip receipts already have their own durable archive. */
    fun unresolvedArchive(trace: JSONObject, tic: Long, campaign: String, pair: String,
                          digest: String, build: JSONObject): JSONObject? {
        val events=trace.optJSONArray("candidateDips") ?: return null
        if(events.length()==1) return null
        require(tic>0 && trace.optLong("tic")==tic && trace.optString("timeReference")=="BTJD_TDB")
        require(trace.optString("scope")=="SINGLE_DIP_SCREEN_ONLY_NOT_A_CONFIRMED_EVENT")
        require(trace.has("periodDays") && trace.isNull("periodDays") && trace.optJSONArray("products")?.length()?.let{it>0}==true)
        return JSONObject().put("schema","SINTESYS_HUNTER_UNPROMOTED_V1")
            .put("tic",tic).put("campaign",campaign).put("seedPair",pair)
            .put("inputIdentity",digest).put("inputIdentitySha256",HunterResumableTransport.sha(digest.toByteArray(Charsets.UTF_8)))
            .put("receiptWriterBuild",build).put("reviewLane","MONO_SCREEN_UNRESOLVED")
            .put("searchTermination","MONO_SCREEN_UNRESOLVED")
            .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED").put("fppStatus","UNAVAILABLE_NOT_ESTIMATED")
            .put("nfppStatus","UNAVAILABLE_NOT_ESTIMATED")
            .put("diagnostic",JSONObject(trace.toString()).put("classification",
                if(events.length()==0) "NO_ISOLATED_SCREEN_EVENT_NOT_ADJUDICATED_NULL"
                else "MULTIPLE_ISOLATED_SCREENS_ORBIT_NOT_IDENTIFIED"))
    }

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
