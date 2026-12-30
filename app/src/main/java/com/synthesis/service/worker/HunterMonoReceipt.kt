package com.synthesis.service.worker

import com.synthesis.engine.xilon.IsolatedDipMeasurement
import org.json.JSONObject
import org.json.JSONArray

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

    /** All previously completed MONO_PRODUCT details are retained once, in
     * original order, at the end of the research-only mono lane. A partial
     * product traversal is never represented as a complete screen. */
    fun researchScreenDetail(requested: Int, products: JSONArray, events: JSONArray, complete: Boolean): JSONObject {
        fun count(o: JSONObject, field: String): Int {
            val n=o.get(field) as? Number ?: error("Invalid mono count: $field")
            val i=n.toInt();require(i>=0 && n.toDouble()==i.toDouble());return i
        }
        fun hash(value: String): String { require(value.matches(Regex("[0-9a-f]{64}")));return value }
        require(requested>0 && products.length()<=requested && if(complete) products.length()==requested else products.length()<requested)
        val seen=linkedMapOf<String,JSONObject>();val selected=linkedSetOf<String>()
        for(i in 0 until products.length()){
            val p=products.getJSONObject(i);val sha=hash(p.getString("sha256"));require(seen.put(sha,p)==null)
            val x=p.getJSONObject("researchMonoOperands");require(x.getString("schema")=="HUNTER_MONO_OPERANDS_V1")
            val outcome=x.getString("outcome");require(outcome==p.getString("dipScreenOutcome"))
            require(count(x,"inputRows")==count(p,"retainedCadences"));hash(x.getString("preparedSeriesSha256"))
            val usable=count(x,"usableRows");val tested=count(x,"testedCadences");val below=count(x,"belowThresholdCadences")
            require(usable<=count(x,"inputRows")&&tested<=usable&&below<=tested&&count(x,"nonfiniteStandardizedDeficits")<=tested)
            if(outcome in setOf("TOO_FEW_DISTINCT_CADENCES","INVALID_SCATTER","INVALID_CADENCE")){
                require(tested==0&&x.isNull("allGroups")&&x.isNull("qualifyingGroups")&&p.isNull("qualifyingThresholdGroups"))
            }else{
                require(tested==usable);hash(x.getString("groupRosterSha256"))
                val g=count(x,"allGroups");val q=count(x,"qualifyingGroups");val longest=count(x,"longestGroup")
                require(q<=g&&g<=below&&longest<=below&&count(p,"qualifyingThresholdGroups")==q)
                when(outcome){
                    "ZERO_QUALIFYING_GROUPS"->require(q==0)
                    "MULTIPLE_QUALIFYING_GROUPS"->require(q>=2)
                    "GROUP_UNBRACKETED_OR_OVERLONG"->require(q==1)
                    "SCREEN_DIP"->{require(q==1);selected.add(sha)}
                    else->error("Unknown mono outcome")
                }
            }
        }
        val eventShas=JSONArray();val eventSet=linkedSetOf<String>()
        for(i in 0 until events.length()){
            val e=events.getJSONObject(i);val sha=hash(e.getString("sha256"));val p=checkNotNull(seen[sha])
            require(eventSet.add(sha)&&e.getString("filename")==p.getString("filename")&&count(e,"sector")==count(p,"sector"));eventShas.put(sha)
        }
        require(eventSet==selected)
        return JSONObject().put("returnedProducts",products.length()).put("candidateDips",events.length())
            .put("researchMonoScope","OBSERVED_PRODUCT_PREFIX_NOT_CALIBRATED")
            .put("requestedProducts",requested).put("allRequestedProductsScreened",complete)
            .put("productReceipts",JSONArray(products.toString())).put("candidateDipProductShas",eventShas)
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
