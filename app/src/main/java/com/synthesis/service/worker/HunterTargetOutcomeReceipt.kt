package com.synthesis.service.worker

import org.json.JSONArray
import org.json.JSONObject
import com.synthesis.engine.xilon.HunterOccultationPhysics
import com.synthesis.engine.xilon.InternationalCatalogAudit
import com.synthesis.engine.xilon.tessPairedTargetPixelUri
import com.synthesis.engine.xilon.measuredRows
import com.synthesis.engine.xilon.matchesTessCadence
import java.security.MessageDigest
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption

/** Operational receipt only; no null label, complete-family assertion or FAP. */
internal object HunterTargetOutcomeReceipt {
    private const val GRID_SCORE_SCOPE = "EVALUATED_GLOBAL_BLS_GRID_ONLY_NOT_COMPLETE_SEARCH_FAMILY"
    private const val IDENTITY_SCOPE = "HUNTER_BLS_CHECKPOINT_INPUT_IDENTITY_NOT_SPECTRUM_CONTENT_SHA256"
    private const val MAXIMA_SCOPE = "OBSERVED_COMPLETED_BLS_GRIDS_ONLY_NO_FAMILY_MAXIMUM_OR_FAP"
    private val identityPattern = Regex("[0-9a-f]{64}")
    private val gridKeys = listOf("band","pass","minimumDays","maximumDays","requestedGridPoints",
        "completedGridPoints","remainingGridPoints","requiredGridPoints","executed","reason","phase",
        "scoreStore","requestedWork","spentWork","attemptWorkSpent","workChunkRenewals","workLimitScope",
        "limitWork","discoverySpanDays","validationSpanDays",
        "gridDriftDays","discoveryCadences","phaseBins","maxWidthBins","completedAlternatives","requiredAlternatives","blocked",
        "spectrumIdentitySha256","spectrumIdentityScope","scoreEvidenceScope","scoreEvidenceStatus",
        "statisticId","uncensoredSdeStatisticId","algorithmRevision","uncensoredBlsSde","maximumBlsSignalResidue",
        "weightingMode","detectionStatus","winnerPeriodDays","winnerEpochBtjd","winnerDurationHours","winnerDepthPpm",
        "gridExecutionScope","gridExecutionScopeSha256","orderedScoreReadbackStatus","orderedScoreReadback","selectedRankRoster",
        "windowCountCheckpointEvidence","researchDiagonalWeightContrast")
    fun compactGrid(value: JSONObject): JSONObject = JSONObject().apply {
        gridKeys.forEach { if (value.has(it)) put(it,value.opt(it) ?: JSONObject.NULL) }
    }

    private fun gridCount(grid: JSONObject, field: String): Int? {
        val n = (grid.opt(field) as? Number)?.toDouble() ?: return null
        return n.takeIf { it.isFinite() && it >= 0.0 && it <= Int.MAX_VALUE && it == it.toInt().toDouble() }?.toInt()
    }
    private fun completedGrid(grid: JSONObject): Boolean {
        val requested = gridCount(grid,"requestedGridPoints") ?: return false
        return requested >= 2 && grid.opt("executed") == true &&
            gridCount(grid,"completedGridPoints") == requested && gridCount(grid,"remainingGridPoints") == 0
    }

    private fun nonnegativeFinite(value: Double?): Double? =
        value?.takeIf { it.isFinite() && it >= 0.0 }
    private fun measured(grid: JSONObject, key: String): Double? =
        nonnegativeFinite((grid.opt(key) as? Number)?.toDouble())

    /** Keep the existing checkpoint's exact input SHA, not another hash of that SHA.
     * Partial/pending grid receipts can carry this identity without a score. */
    fun withBlsSpectrumIdentity(grid: JSONObject, checkpointIdentity: ByteArray): JSONObject {
        require(checkpointIdentity.size == 32)
        return grid.put("spectrumIdentitySha256", checkpointIdentity.joinToString("") { "%02x".format(it) })
            .put("spectrumIdentityScope", IDENTITY_SCOPE)
    }

    /** Preserve both *uncensored* BLS grid statistics prior to promotion/morphology
     * gates. A finite zero from the actual completed scan is measured; a missing,
     * nonfinite or incomplete result must not become zero. SDE is not FAP. */
    fun withCompletedBlsScore(
        grid: JSONObject, checkpointIdentity: ByteArray, uncensoredSde: Double?,
        maximumSignalResidue: Double?, weightingMode: String, detectionStatus: String,
        discoveryCadences: Int, winnerPeriodDays: Double? = null,
        winnerEpochBtjd: Double? = null, winnerDurationHours: Double? = null, winnerDepthPpm: Double? = null,
        algorithmRevision: String = "SINTESYS_BLS_256_PHASE_V1",
    ): JSONObject {
        require(algorithmRevision.isNotBlank())
        withBlsSpectrumIdentity(grid,checkpointIdentity)
        val complete = completedGrid(grid)
        val statisticId = when(weightingMode) {
            "WEIGHTED_FLUX_ERR" -> "KOTLIN_WEIGHTED_SIGNAL_RESIDUE_V1"
            "UNWEIGHTED_NO_FLUX_ERR" -> "KOTLIN_UNWEIGHTED_SIGNAL_RESIDUE_V1"
            else -> null
        }
        val sde = if (complete && statisticId != null) nonnegativeFinite(uncensoredSde) else null
        val sr = if (complete && statisticId != null) nonnegativeFinite(maximumSignalResidue) else null
        val winner = complete && winnerPeriodDays?.let { it.isFinite() && it > 0.0 } == true &&
            winnerEpochBtjd?.isFinite() == true && winnerDurationHours?.let { it.isFinite() && it > 0.0 } == true &&
            winnerDepthPpm?.let { it.isFinite() && it > 0.0 && it < 1e6 } == true
        return grid.put("scoreEvidenceScope",GRID_SCORE_SCOPE)
            .put("scoreEvidenceStatus", when {
                !complete -> "GRID_NOT_COMPLETE"
                sde == null || sr == null -> "GRID_STATISTIC_UNAVAILABLE"
                else -> "FINITE_UNCENSORED_GRID_STATISTICS"
            })
            .put("statisticId",statisticId ?: JSONObject.NULL)
            .put("algorithmRevision",algorithmRevision)
            .put("uncensoredSdeStatisticId",if(statisticId != null) "KOTLIN_BLS_GRID_SDE_V1" else JSONObject.NULL)
            .put("uncensoredBlsSde",sde ?: JSONObject.NULL)
            .put("maximumBlsSignalResidue",sr ?: JSONObject.NULL)
            .put("winnerPeriodDays",if(winner) winnerPeriodDays else JSONObject.NULL)
            .put("winnerEpochBtjd",if(winner) winnerEpochBtjd else JSONObject.NULL)
            .put("winnerDurationHours",if(winner) winnerDurationHours else JSONObject.NULL)
            .put("winnerDepthPpm",if(winner) winnerDepthPpm else JSONObject.NULL)
            .put("weightingMode",weightingMode)
            .put("detectionStatus",detectionStatus)
            .put("discoveryCadences",discoveryCadences.takeIf { it > 0 } ?: JSONObject.NULL)
    }

    /** Streaming compatibility with the actual sealed selected-rank journal's
     * ordered decimal raw-bit period roster (newline separated, no final LF). */
    fun orderedRankPeriodsSha256(periods: Iterable<Double>,checkActive:()->Unit={}): String {
        val md=MessageDigest.getInstance("SHA-256")
        var index=0
        for(period in periods) {
            if((index and 1023)==0)checkActive()
            require(period.isFinite() && period>0)
            if(index>0)md.update(10.toByte())
            index++
            md.update(period.toRawBits().toString().toByteArray(Charsets.UTF_8))
        }
        checkActive()
        return md.digest().joinToString(""){"%02x".format(it)}
    }

    /** Local producer identity of an ordered cadence roster. This is not
     * independent verification of raw FITS row selection or calibrated flux. */
    private fun cadenceDigest(count:Int,idsPresent:Boolean,timeAt:(Int)->Double,
        idAt:(Int)->Long,checkActive:()->Unit):String {
        val md=MessageDigest.getInstance("SHA-256")
        val sink=object:java.io.OutputStream(){override fun write(b:Int)=Unit}
        java.io.DataOutputStream(java.security.DigestOutputStream(sink,md)).use{out->
            out.writeUTF("HUNTER_CADENCE_IDENTITY_ORDER_V1")
            out.writeInt(count);out.writeBoolean(idsPresent)
            repeat(count){i->
                if((i and 2047)==0)checkActive()
                out.writeLong(timeAt(i).toRawBits())
                if(idsPresent)out.writeLong(idAt(i))
            }
            checkActive()
        }
        return md.digest().joinToString(""){"%02x".format(it)}
    }
    fun cadenceOrderSha256(times:DoubleArray,cadenceNumbers:LongArray?,
        checkActive:()->Unit={}):String {
        require(cadenceNumbers==null||cadenceNumbers.size==times.size)
        return cadenceDigest(times.size,cadenceNumbers!=null,{times[it]},
            {requireNotNull(cadenceNumbers)[it]},checkActive)
    }
    fun cadenceOrderSha256(rows:List<com.synthesis.engine.xilon.RawFitsCadence>,
        checkActive:()->Unit={}):String =
        cadenceDigest(rows.size,false,{rows[it].btjd},{0L},checkActive)

    private fun validOrderScope(grid:JSONObject,count:Int):Boolean {
        val scope=grid.optJSONObject("gridExecutionScope")?:return false
        return grid.optString("gridExecutionScopeSha256")==canonicalEvidenceSha256(scope) &&
            scope.optString("schema")=="HUNTER_EXECUTED_GRID_SCOPE_V1" &&
            scope.optString("bindingStatus")=="PRODUCER_BOUND_SELECTED_EXECUTION_SCOPE_NOT_INDEPENDENTLY_RECONSTRUCTED" &&
            scope.optString("discoveryGridInputSha256")==grid.optString("spectrumIdentitySha256") &&
            listOf("targetInputIdentitySha256","selectedProductPlanSha256","appliedMaskSequenceSha256",
                "discoveryGridInputSha256","validationSeriesIdentitySha256").all{scope.optString(it).matches(identityPattern)} &&
            gridCount(scope,"requestedGridPoints")==count &&
            scope.optString("band")==grid.optString("band") &&
            scope.optString("algorithmRevision")==grid.optString("algorithmRevision") &&
            gridCount(scope,"pass")?.let{it>0&&it==gridCount(grid,"pass")&&gridCount(scope,"appliedMaskCount")==it-1}==true &&
            validGridGeometry(grid) &&
            gridCount(scope,"phaseBins")?.let{it>=2&&it==gridCount(grid,"phaseBins")}==true &&
            gridCount(scope,"maxWidthBins")?.let{it>0&&it==gridCount(grid,"maxWidthBins")}==true &&
            measured(grid,"minimumDays")?.let{it>0&&scope.optString("minimumPeriodBits")==it.toRawBits().toString()}==true &&
            measured(grid,"maximumDays")?.let{it>(measured(grid,"minimumDays")?:Double.POSITIVE_INFINITY)&&
                scope.optString("maximumPeriodBits")==it.toRawBits().toString()}==true &&
            gridCount(scope,"residualDiscoveryCadences")?.let{it>0&&it==gridCount(grid,"discoveryCadences")}==true &&
            gridCount(scope,"residualValidationCadences")?.let{it>0}==true
    }

    /** Evidence from the actual persisted complete score sequence, before
     * cursor advancement or deletion of that input's checkpoint files.
     * All-zero engine maxima are preserved explicitly as a convention only:
     * legacy full-grid score words do not record per-trial estimability. */
    fun withOrderedGridReadback(grid:JSONObject,
        evidence:com.synthesis.engine.xilon.HunterFileSpectrum.CompletedOrderEvidence,
        archive:com.synthesis.engine.xilon.HunterFileSpectrum.CompletedOrderArchive?=null):JSONObject {
        require(completedGrid(grid) && evidence.evaluatedOrdinals==gridCount(grid,"requestedGridPoints"))
        require(listOf(evidence.spectrumBytesSha256,evidence.ordinalScoreSha256,evidence.commitManifestSha256)
            .all { it.matches(identityPattern) })
        require(evidence.rawMaximumSignalResidue.isFinite() && evidence.rawMaximumSignalResidue>=0.0 &&
            (if(evidence.rawMaximumSignalResidue>0.0) evidence.firstMaximumOrdinal in 0 until evidence.evaluatedOrdinals
                else evidence.firstMaximumOrdinal == -1))
        val declared = measured(grid,"maximumBlsSignalResidue")
        require(declared?.toRawBits()==evidence.rawMaximumSignalResidue.toRawBits())
        require(validOrderScope(grid,evidence.evaluatedOrdinals))
        require(archive==null || archive==com.synthesis.engine.xilon.HunterFileSpectrum.archiveDescriptor(evidence))
        val rankable=if(evidence.rawMaximumSignalResidue>0.0)evidence.rawMaximumSignalResidue else null
        grid.put("orderedScoreReadbackStatus","COMPLETE_COMMITTED_SCORE_WORDS_VERIFIED")
            .put("orderedScoreReadback",JSONObject()
                .put("scope","PERSISTED_DESCENDING_PERIOD_ORDINAL_WORDS_NOT_RECOMPUTED_SEARCH_OR_CALIBRATION")
                .put("evaluatedOrdinals",evidence.evaluatedOrdinals)
                .put("firstOrdinal",0).put("lastOrdinal",evidence.evaluatedOrdinals-1)
                .put("spectrumBytesSha256",evidence.spectrumBytesSha256)
                .put("ordinalScoreSha256",evidence.ordinalScoreSha256)
                .put("commitManifestSha256",evidence.commitManifestSha256)
                .put("sourceBytesRetention",if(archive==null)"CHECKPOINT_ONLY_NOT_ARCHIVED_BY_TERMINAL_RECEIPT"
                    else "INDEPENDENT_CONTENT_ADDRESSED_RAW_ARCHIVE_V1")
                .put("independentRawReadbackAfterCursorDeletionAvailable",archive!=null)
                .also { proof -> if(archive!=null) proof.put("rawArchive",JSONObject()
                    .put("schema","HUNTER_BLS_RETAINED_RAW_V1")
                    .put("identitySha256",archive.identitySha256).put("bytes",archive.bytes)
                    .put("layout","EXACT_108_BYTE_COMMIT_THEN_BIG_ENDIAN_SCORE_WORDS")
                    .put("scope","RAW_BYTE_CUSTODY_NOT_SEARCH_RECONSTRUCTION")) }
                .put("firstMaximumOrdinal",evidence.firstMaximumOrdinal.takeIf{it>=0}?:JSONObject.NULL)
                .put("engineRawMaximumConvention",evidence.rawMaximumSignalResidue)
                .put("observedPositiveGridMaximum",rankable?:JSONObject.NULL)
                .put("rawMaximumStatus",if(rankable!=null)"POSITIVE_EXECUTED_SCORE_WORD_MAXIMUM"
                    else "ALL_ZERO_ENGINE_CONVENTION_ESTIMABILITY_UNAVAILABLE")
                .put("completeSearchFamilyMaximum",JSONObject.NULL).put("calibrationEligible",false))
        if (rankable == null) {
            require(listOf("winnerPeriodDays","winnerEpochBtjd","winnerDurationHours","winnerDepthPpm")
                .all{grid.has(it)&&grid.isNull(it)})
            // Do not convert an unestimable spectrum into a calibrated zero.
            // Retain the immutable raw zero above and the uncalibrated SDE.
            grid.put("maximumBlsSignalResidue",JSONObject.NULL)
                .put("scoreEvidenceStatus","GRID_ZERO_CONVENTION_ESTIMABILITY_UNAVAILABLE")
        }
        return grid
    }

    /**
     * Research-only direct A weight custody for a completed weighted BLS grid.
     * Q = W * SR^2 is a diagonal two-level fit improvement, not a null
     * likelihood that includes noise, adaptive choices, B, or other lanes.
     * No rank, threshold, candidate, or terminal calibration status is changed.
     */
    fun withResearchDiagonalWeightContrast(grid:JSONObject,
        rows:List<com.synthesis.engine.xilon.RawFitsCadence>,checkActive:()->Unit={}):JSONObject {
        val evidence=JSONObject().put("schema","HUNTER_A_DIAGONAL_WEIGHT_CUSTODY_V1")
            .put("scope","ACTUAL_A_WEIGHTED_BLS_CONTRAST_RESEARCH_ONLY_NOT_FAMILY_OR_FAP")
            .put("status","UNAVAILABLE").put("rows",rows.size)
            .put("usesHoldoutFlux",false).put("calibrationEligible",false)
            .put("wholeFamilyMaximum",JSONObject.NULL).put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
            .put("orderedTimeWeightBitsSha256",JSONObject.NULL).put("totalWeightBits",JSONObject.NULL)
            .put("totalWeight",JSONObject.NULL).put("maximumDiagonalContrastQ",JSONObject.NULL)
            .put("maximumDiagonalContrastQBits",JSONObject.NULL)
        fun unavailable(reason:String)=grid.put("researchDiagonalWeightContrast",evidence.put("status",reason))
        if(!recordedOrderedGrid(grid))return unavailable("UNAVAILABLE_GRID_NOT_COMPLETE_VERIFIED")
        if(grid.optString("weightingMode")!="WEIGHTED_FLUX_ERR")
            return unavailable("UNAVAILABLE_NOT_DIAGONAL_INVERSE_VARIANCE_WEIGHTED")
        val scope=grid.getJSONObject("gridExecutionScope")
        val order=grid.getJSONObject("orderedScoreReadback")
        val archive=order.optJSONObject("rawArchive")
            ?:return unavailable("UNAVAILABLE_RAW_ORDERED_SCORE_ARCHIVE")
        val sr=measured(order,"observedPositiveGridMaximum")?.takeIf{it>0}
            ?:return unavailable("UNAVAILABLE_NO_POSITIVE_EXECUTED_SCORE")
        if(rows.isEmpty()||gridCount(grid,"discoveryCadences")!=rows.size||
            cadenceOrderSha256(rows,checkActive)!=scope.optString("residualDiscoveryCadenceOrderSha256"))
            return unavailable("UNAVAILABLE_DISCOVERY_CADENCE_IDENTITY")
        val md=MessageDigest.getInstance("SHA-256")
        val sink=object:java.io.OutputStream(){override fun write(b:Int)=Unit}
        var total=0.0
        java.io.DataOutputStream(java.security.DigestOutputStream(sink,md)).use{out->
            out.writeUTF("HUNTER_A_DIAGONAL_WEIGHT_CUSTODY_V1")
            out.writeInt(rows.size)
            for((i,row) in rows.withIndex()){
                if((i and 2047)==0)checkActive()
                val error=row.fluxError?:return unavailable("UNAVAILABLE_INVALID_WEIGHT")
                if(!row.btjd.isFinite()||!error.isFinite()||error<=0.0)
                    return unavailable("UNAVAILABLE_INVALID_WEIGHT")
                val weight=1.0/(error*error) // Same arithmetic and order as the actual BLS engine.
                if(!weight.isFinite()||weight<=0.0)return unavailable("UNAVAILABLE_INVALID_WEIGHT")
                total+=weight
                if(!total.isFinite())return unavailable("UNAVAILABLE_NONREPRESENTABLE_TOTAL_WEIGHT")
                out.writeLong(row.btjd.toRawBits());out.writeLong(weight.toRawBits())
            }
            checkActive()
        }
        val q=(total*sr)*sr
        if(!total.isFinite()||total<=0.0||!q.isFinite()||q<=0.0)
            return unavailable("UNAVAILABLE_NONREPRESENTABLE_CONTRAST")
        return grid.put("researchDiagonalWeightContrast",evidence
            .put("status","COMPLETE_DIRECT_WEIGHTED_CONTRAST_NOT_CALIBRATION")
            .put("gridExecutionScopeSha256",grid.getString("gridExecutionScopeSha256"))
            .put("discoveryGridInputSha256",scope.getString("discoveryGridInputSha256"))
            .put("ordinalScoreSha256",order.getString("ordinalScoreSha256"))
            .put("rawGridArchiveIdentitySha256",archive.getString("identitySha256"))
            .put("firstMaximumOrdinal",order.getInt("firstMaximumOrdinal"))
            .put("maximumSignalResidueBits",sr.toRawBits().toString())
            .put("orderedTimeWeightBitsSha256",md.digest().joinToString(""){"%02x".format(it)})
            .put("totalWeightBits",total.toRawBits().toString()).put("totalWeight",total)
            .put("maximumDiagonalContrastQBits",q.toRawBits().toString()).put("maximumDiagonalContrastQ",q))
    }

    private data class GridLane(val band: String, val statistic: String, val revision: String,
                                val phaseBins: Int?, val maxWidthBins: Int?)
    private fun lane(grid: JSONObject) = GridLane(grid.optString("band"),grid.optString("statisticId"),
        grid.optString("algorithmRevision"),gridCount(grid,"phaseBins"),gridCount(grid,"maxWidthBins"))

    /** Missing legacy geometry remains unknown; declared invalid geometry is
     * rejected from score summaries, not silently mapped to a legacy lane. */
    private fun validGridGeometry(grid: JSONObject): Boolean {
        val phase = gridCount(grid,"phaseBins")
        val width = gridCount(grid,"maxWidthBins")
        if (grid.has("phaseBins") || grid.has("maxWidthBins")) {
            return phase != null && width != null && phase >= 2 && width in 1 until phase
        }
        return true
    }

    /** Describe the maxima of only the BLS grids actually represented in this
     * receipt. Do not mix other algorithms' scores, certify search-family
     * completion, count nulls, or calculate a probability. A duplicate input
     * identity is reported explicitly rather than silently double-counted. */
    /** Recheck written readback semantics from receipt, not a reconstruction
     * of deleted score bytes. Legacy receipts do not acquire a seal. */
    private fun recordedOrderedGrid(grid:JSONObject):Boolean {
        val proof=grid.optJSONObject("orderedScoreReadback")?:return false
        val count=gridCount(grid,"requestedGridPoints")?:return false
        val raw=measured(proof,"engineRawMaximumConvention")?:return false
        if(!completedGrid(grid)||!validOrderScope(grid,count)||grid.optString("orderedScoreReadbackStatus")!="COMPLETE_COMMITTED_SCORE_WORDS_VERIFIED"||
            proof.optString("scope")!="PERSISTED_DESCENDING_PERIOD_ORDINAL_WORDS_NOT_RECOMPUTED_SEARCH_OR_CALIBRATION"||
            !validRawArchiveDeclaration(proof,count,raw)||
            gridCount(proof,"evaluatedOrdinals")!=count||gridCount(proof,"firstOrdinal")!=0||
            gridCount(proof,"lastOrdinal")!=count-1||
            listOf("spectrumBytesSha256","ordinalScoreSha256","commitManifestSha256").any{!proof.optString(it).matches(identityPattern)}||
            !proof.has("completeSearchFamilyMaximum")||!proof.isNull("completeSearchFamilyMaximum")||
            proof.opt("calibrationEligible")!=false)return false
        return if(raw>0.0) grid.optString("scoreEvidenceStatus")=="FINITE_UNCENSORED_GRID_STATISTICS" &&
            gridCount(proof,"firstMaximumOrdinal")?.let{it in 0 until count}==true &&
            proof.optString("rawMaximumStatus")=="POSITIVE_EXECUTED_SCORE_WORD_MAXIMUM" &&
            measured(proof,"observedPositiveGridMaximum")?.toRawBits()==raw.toRawBits() &&
            measured(grid,"maximumBlsSignalResidue")?.toRawBits()==raw.toRawBits()
        else grid.optString("scoreEvidenceStatus")=="GRID_ZERO_CONVENTION_ESTIMABILITY_UNAVAILABLE"&&
            proof.has("firstMaximumOrdinal")&&proof.isNull("firstMaximumOrdinal")&&
            proof.has("observedPositiveGridMaximum")&&proof.isNull("observedPositiveGridMaximum")&&
            proof.optString("rawMaximumStatus")=="ALL_ZERO_ENGINE_CONVENTION_ESTIMABILITY_UNAVAILABLE"&&
            grid.has("maximumBlsSignalResidue")&&grid.isNull("maximumBlsSignalResidue")&&
            listOf("winnerPeriodDays","winnerEpochBtjd","winnerDurationHours","winnerDepthPpm").all{grid.has(it)&&grid.isNull(it)}
    }

    private fun archiveOrderEvidence(proof:JSONObject,count:Int,raw:Double)=
        com.synthesis.engine.xilon.HunterFileSpectrum.CompletedOrderEvidence(count,
            proof.optString("spectrumBytesSha256"),proof.optString("ordinalScoreSha256"),
            proof.optString("commitManifestSha256"),if(raw>0.0)gridCount(proof,"firstMaximumOrdinal")?:-1 else -1,raw)

    /** Receipt semantics only; independently read bytes through the verifier
     * below. Legacy producer-only declarations remain exactly distinguishable. */
    private fun validRawArchiveDeclaration(proof:JSONObject,count:Int,raw:Double):Boolean {
        if(proof.optString("sourceBytesRetention")=="CHECKPOINT_ONLY_NOT_ARCHIVED_BY_TERMINAL_RECEIPT")
            return proof.opt("independentRawReadbackAfterCursorDeletionAvailable")==false&&!proof.has("rawArchive")
        if(proof.optString("sourceBytesRetention")!="INDEPENDENT_CONTENT_ADDRESSED_RAW_ARCHIVE_V1"||
            proof.opt("independentRawReadbackAfterCursorDeletionAvailable")!=true)return false
        val archive=proof.optJSONObject("rawArchive")?:return false
        val expected=try{com.synthesis.engine.xilon.HunterFileSpectrum.archiveDescriptor(
            archiveOrderEvidence(proof,count,raw))}catch(_:IllegalArgumentException){return false}
        return archive.optString("schema")=="HUNTER_BLS_RETAINED_RAW_V1"&&
            archive.optString("identitySha256")==expected.identitySha256&&
            (archive.opt("bytes") as? Number)?.toDouble()==expected.bytes.toDouble()&&
            archive.optString("layout")=="EXACT_108_BYTE_COMMIT_THEN_BIG_ENDIAN_SCORE_WORDS"&&
            archive.optString("scope")=="RAW_BYTE_CUSTODY_NOT_SEARCH_RECONSTRUCTION"
    }

    /** Separate status archive declaration. Unknown/invalid ordinals retain
     * their observed status, never a rank or a calibrated statistic. */
    fun withRetainedWindowStatus(grid:JSONObject,evidence:com.synthesis.engine.xilon.HunterFileSpectrum.WindowCountEvidence?,
        archive:com.synthesis.engine.xilon.HunterFileSpectrum.CompletedWindowStatusArchive?):JSONObject {
        require((evidence==null)==(archive==null)&&recordedOrderedGrid(grid))
        val proof=JSONObject().put("schema","HUNTER_WINDOW_COUNT_RETAINED_SUMMARY_V2")
            .put("scope","COUPLED_STATUS_AND_SCORE_RAW_CUSTODY_NOT_SEARCH_RECONSTRUCTION")
            .put("status",if(evidence==null)"UNAVAILABLE_LEGACY_OR_UNVERIFIED_PREFIX"
                else "INDEPENDENT_RAW_STATUS_ARCHIVE_VERIFIED")
            .put("rankableStatistic",JSONObject.NULL).put("calibrationEligible",false)
            .put("rawStatusArchive",JSONObject.NULL)
        if(evidence!=null&&archive!=null){
            val order=grid.getJSONObject("orderedScoreReadback")
            val count=checkNotNull(gridCount(grid,"requestedGridPoints"))
            val raw=checkNotNull(measured(order,"engineRawMaximumConvention"))
            require(archive==com.synthesis.engine.xilon.HunterFileSpectrum.windowStatusArchiveDescriptor(
                archiveOrderEvidence(order,count,raw),evidence))
            require(order.optJSONObject("rawArchive")?.optString("identitySha256")==archive.scoreArchiveIdentitySha256)
            proof.put("scoreManifestSha256",evidence.scoreManifestSha256)
                .put("statusOrderSha256",evidence.statusOrderSha256).put("evaluatedOrdinals",evidence.evaluatedOrdinals)
                .put("positiveFiniteOrdinals",evidence.positiveFiniteOrdinals)
                .put("estimableZeroOrdinals",evidence.estimableZeroOrdinals)
                .put("noEstimableWindowOrdinals",evidence.noEstimableWindowOrdinals)
                .put("untrustworthyOrdinals",evidence.untrustworthyOrdinals).put("unknownOrdinals",evidence.unknownOrdinals)
                .put("arithmeticInvalidOrdinals",evidence.arithmeticInvalidOrdinals)
                .put("nonrepresentableWindowOrdinals",evidence.nonrepresentableWindowOrdinals)
                .put("inconsistentPositiveOrdinals",evidence.inconsistentPositiveOrdinals)
                .put("reasonCountScope","UNTRUSTWORTHY_REASONS_MAY_OVERLAP_NOT_ADDITIVE")
                .put("finiteInformationWindows",evidence.finiteInformationWindows)
                .put("nonrepresentableWindows",evidence.nonrepresentableWindows)
                .put("allOrdinalsStatusKnownAndArithmeticValid",evidence.allOrdinalsStatusKnownAndArithmeticValid)
                .put("rawStatusArchive",JSONObject()
                    .put("schema","HUNTER_BLS_RETAINED_WINDOW_COUNTS_V1")
                    .put("identitySha256",archive.identitySha256).put("bytes",archive.bytes)
                    .put("scoreArchiveIdentitySha256",archive.scoreArchiveIdentitySha256)
                    .put("statusCommitSha256",archive.statusCommitSha256).put("statusBytesSha256",archive.statusBytesSha256)
                    .put("layout","EXACT_104_BYTE_STATUS_COMMIT_THEN_BIG_ENDIAN_INT_TRIPLES")
                    .put("scope","RAW_STATUS_CUSTODY_LINKED_TO_EXISTING_SCORE_ARCHIVE"))
        }
        return grid.put("windowCountCheckpointEvidence",proof)
    }

    /** New protocol only. Missing legacy status may remain explicitly
     * unavailable; a claimed retained archive must independently verify. */
    private fun verifyWindowStatusForGrid(root:File,grid:JSONObject,key:ByteArray,count:Int,
        resolution:com.synthesis.engine.xilon.HunterBlsResolution,
        ordered:com.synthesis.engine.xilon.HunterFileSpectrum.CompletedOrderEvidence,checkActive:()->Unit):Boolean {
        val w=grid.optJSONObject("windowCountCheckpointEvidence")?:throw IOException("Missing declared window status receipt")
        if(w.optString("schema")!="HUNTER_WINDOW_COUNT_RETAINED_SUMMARY_V2"||
            w.optString("scope")!="COUPLED_STATUS_AND_SCORE_RAW_CUSTODY_NOT_SEARCH_RECONSTRUCTION"||
            !w.has("rankableStatistic")||!w.isNull("rankableStatistic")||w.opt("calibrationEligible")!=false)
            throw IOException("Invalid retained-window status schema")
        if(w.optString("status")=="UNAVAILABLE_LEGACY_OR_UNVERIFIED_PREFIX"){
            if(!w.has("rawStatusArchive")||!w.isNull("rawStatusArchive")||
                w.keys().asSequence().toSet()!=setOf("schema","scope","status","rankableStatistic","calibrationEligible","rawStatusArchive"))
                throw IOException("Unavailable status must not claim raw evidence")
            return false
        }
        if(w.optString("status")!="INDEPENDENT_RAW_STATUS_ARCHIVE_VERIFIED"||
            w.optString("reasonCountScope")!="UNTRUSTWORTHY_REASONS_MAY_OVERLAP_NOT_ADDITIVE")
            throw IOException("Invalid retained-window status")
        val archive=w.optJSONObject("rawStatusArchive")?:throw IOException("Missing retained status archive")
        fun integer(name:String)=exactInt(w.opt(name))?:throw IOException("Invalid retained status ordinal count")
        fun total(name:String)=exactLong(w.opt(name))?:throw IOException("Invalid retained status window count")
        val evidence=com.synthesis.engine.xilon.HunterFileSpectrum.WindowCountEvidence(
            integer("evaluatedOrdinals"),w.optString("statusOrderSha256"),w.optString("scoreManifestSha256"),
            integer("positiveFiniteOrdinals"),integer("estimableZeroOrdinals"),integer("noEstimableWindowOrdinals"),
            integer("untrustworthyOrdinals"),integer("unknownOrdinals"),integer("arithmeticInvalidOrdinals"),
            integer("nonrepresentableWindowOrdinals"),integer("inconsistentPositiveOrdinals"),
            total("finiteInformationWindows"),total("nonrepresentableWindows"),
            archive.optString("statusBytesSha256"),archive.optString("statusCommitSha256"))
        val descriptor=try{com.synthesis.engine.xilon.HunterFileSpectrum.windowStatusArchiveDescriptor(ordered,evidence)}
            catch(e:IllegalArgumentException){throw IOException("Invalid retained status partition or binding",e)}
        if(archive.optString("schema")!="HUNTER_BLS_RETAINED_WINDOW_COUNTS_V1"||
            archive.optString("identitySha256")!=descriptor.identitySha256||
            exactLong(archive.opt("bytes"))!=descriptor.bytes||
            archive.optString("scoreArchiveIdentitySha256")!=descriptor.scoreArchiveIdentitySha256||
            grid.optJSONObject("orderedScoreReadback")?.optJSONObject("rawArchive")?.optString("identitySha256")!=descriptor.scoreArchiveIdentitySha256||
            archive.optString("layout")!="EXACT_104_BYTE_STATUS_COMMIT_THEN_BIG_ENDIAN_INT_TRIPLES"||
            archive.optString("scope")!="RAW_STATUS_CUSTODY_LINKED_TO_EXISTING_SCORE_ARCHIVE"||
            w.opt("allOrdinalsStatusKnownAndArithmeticValid")!=evidence.allOrdinalsStatusKnownAndArithmeticValid)
            throw IOException("Retained status archive declaration mismatch")
        com.synthesis.engine.xilon.HunterFileSpectrum.verifyCompletedWindowStatusArchive(
            root,key,count,resolution,ordered,evidence,checkActive)
        return true // standalone status verification also verifies the full linked score seal
    }

    /** A nested V2 claim cannot become historical by removing its outer
     * protocol marker. Even unavailable V2 requires the exact new protocol. */
    private fun retainedWindowV2(grid:JSONObject?):Boolean =
        grid?.optJSONObject("windowCountCheckpointEvidence")
            ?.optString("schema")=="HUNTER_WINDOW_COUNT_RETAINED_SUMMARY_V2"

    private fun hasRetainedWindowV2Claim(record:JSONObject):Boolean {
        val grids=record.optJSONArray("completedGrids")
        val lanes=record.optJSONObject("analysisLaneTrace")?.optJSONArray("lanes")
        return (0 until (grids?.length()?:0)).any{i->retainedWindowV2(grids?.optJSONObject(i))}||
            (0 until (lanes?.length()?:0)).any{i->retainedWindowV2(lanes?.optJSONObject(i)?.optJSONObject("detail"))}
    }

    /** The actual AnalysisTrace.grid() duplicates compact grid evidence in
     * the lane detail. A trace-only status claim is not byte custody, and
     * cannot bypass the authoritative completed-grid roster. */
    private fun verifyRetainedWindowTraceBinding(record:JSONObject,grids:JSONArray,checkActive:()->Unit) {
        val lanes=record.optJSONObject("analysisLaneTrace")?.optJSONArray("lanes")?:return
        val seen=mutableSetOf<Pair<Int,String>>()
        for(i in 0 until lanes.length()){
            checkActive()
            val lane=lanes.optJSONObject(i)?:continue
            val detail=lane.optJSONObject("detail")?:continue
            if(!retainedWindowV2(detail))continue
            val pass=exactInt(lane.opt("pass"))?:throw IOException("Invalid retained-window trace pass")
            val band=lane.optString("lane")
            if(pass<=0||band.isBlank()||lane.optString("status")!="GRID_RETURNED_COMPLETE"||
                exactInt(detail.opt("pass"))!=pass||detail.optString("band")!=band||
                !completedGrid(detail)||!seen.add(pass to band))
                throw IOException("Invalid retained-window trace grid binding")
            val matches=(0 until grids.length()).mapNotNull{grids.optJSONObject(it)}.filter{
                exactInt(it.opt("pass"))==pass&&it.optString("band")==band
            }
            if(matches.size!=1||!sameGridEvidenceFields(matches.single(),detail))
                throw IOException("Orphan or mismatched retained-window trace grid")
        }
    }

    /** Reopen and stream exact retained bytes, including after target
     * checkpoint cleanup. Does not confer independent FITS input binding,
     * estimability of zero scores, calibration, or promotion. */
    @Throws(IOException::class)
    fun verifyDurableGridCustody(root:File,record:JSONObject,checkActive:()->Unit={}):Int {
        if(record.optString("rawGridCustodyProtocol")!="HUNTER_BLS_RETAINED_RAW_V1")
            throw IOException("Record has no durable raw-grid custody protocol")
        val grids=record.optJSONArray("completedGrids")?:throw IOException("Missing completed grid roster")
        val verifyStatus=record.has("rawWindowStatusCustodyProtocol")||hasRetainedWindowV2Claim(record)
        if(verifyStatus&&record.optString("rawWindowStatusCustodyProtocol")!="HUNTER_BLS_RETAINED_WINDOW_COUNTS_V1")
            throw IOException("Missing or unknown retained-window status protocol")
        if(verifyStatus)verifyRetainedWindowTraceBinding(record,grids,checkActive)
        var verified=0
        for(i in 0 until grids.length()){
            checkActive()
            val grid=grids.optJSONObject(i)?:throw IOException("Invalid completed grid roster")
            if(!recordedOrderedGrid(grid))throw IOException("Invalid ordered-grid receipt")
            val proof=grid.getJSONObject("orderedScoreReadback")
            if(proof.optString("sourceBytesRetention")!="INDEPENDENT_CONTENT_ADDRESSED_RAW_ARCHIVE_V1")
                throw IOException("Raw-grid archive unavailable")
            val count=gridCount(grid,"requestedGridPoints")?:throw IOException("Missing archived grid count")
            val raw=measured(proof,"engineRawMaximumConvention")?:throw IOException("Missing archived raw score")
            val resolution=com.synthesis.engine.xilon.HunterBlsResolution.values().singleOrNull{
                it.phaseBins==gridCount(grid,"phaseBins")&&it.maxWidthBins==gridCount(grid,"maxWidthBins")
            }?:throw IOException("Unknown archived grid resolution")
            val keyHex=grid.optString("spectrumIdentitySha256")
            if(!keyHex.matches(identityPattern))throw IOException("Invalid archived grid input identity")
            val key=ByteArray(32){index->keyHex.substring(index*2,index*2+2).toInt(16).toByte()}
            val ordered=archiveOrderEvidence(proof,count,raw)
            val statusVerified=verifyStatus&&verifyWindowStatusForGrid(root,grid,key,count,resolution,ordered,checkActive)
            // A retained status verifier already reopens the full score
            // seal; historical/unavailable status still requires score-only custody.
            if(!statusVerified)com.synthesis.engine.xilon.HunterFileSpectrum.verifyCompletedOrderArchive(
                root,key,count,resolution,ordered,checkActive)
            verified++
        }
        checkActive()
        return verified
    }


    /**
     * Research-only projection of the independently retained score/status
     * archives of the grids actually present in this receipt. Reuses all
     * existing streaming byte-custody checks. Nothing here reconstructs the
     * input FITS, certifies a whole adaptive family, or calibrates a rank.
     * A proven estimable zero is distinct from a wholly no-window grid;
     * unknown or untrustworthy ordinals invalidate the local maximum.
     */
    @Throws(IOException::class)
    fun verifiedLocalGridScoreReadback(root:File,record:JSONObject,checkActive:()->Unit={}):JSONObject {
        // Use the same immutable snapshot for custody validation and projection.
        val frozen=JSONObject(record.toString())
        val grids=frozen.optJSONArray("completedGrids")?:throw IOException("Missing completed grid roster")
        val identities=mutableSetOf<String>()
        val laneKeys=mutableSetOf<Pair<Int,String>>()
        for(i in 0 until grids.length()){
            checkActive()
            val grid=grids.optJSONObject(i)?:throw IOException("Invalid completed grid roster")
            val pass=exactInt(grid.opt("pass"))?.takeIf{it>0}?:throw IOException("Missing local grid pass")
            val band=grid.optString("band")
            val identity=grid.optString("spectrumIdentitySha256")
            if(band.isBlank()||!identity.matches(identityPattern)||!identities.add(identity)||!laneKeys.add(pass to band))
                throw IOException("Duplicate or invalid local grid identity")
        }
        val count=verifyDurableGridCustody(root,frozen,checkActive)
        val rows=JSONArray()
        var measuredCount=0
        var bottom=0
        var unavailable=0
        for(i in 0 until grids.length()){
            checkActive()
            val grid=grids.getJSONObject(i)
            val proof=grid.getJSONObject("orderedScoreReadback")
            val w=grid.optJSONObject("windowCountCheckpointEvidence")
            val raw=measured(proof,"engineRawMaximumConvention")?:throw IOException("Missing verified raw maximum")
            val n=gridCount(grid,"requestedGridPoints")?:throw IOException("Missing verified ordinal count")
            val statistic=when(grid.optString("weightingMode")){
                "WEIGHTED_FLUX_ERR"->"KOTLIN_WEIGHTED_SIGNAL_RESIDUE_V1"
                "UNWEIGHTED_NO_FLUX_ERR"->"KOTLIN_UNWEIGHTED_SIGNAL_RESIDUE_V1"
                else->throw IOException("Unknown local grid score weighting")
            }
            if(grid.optString("statisticId")!=statistic)throw IOException("Contradictory local statistic metadata")
            var local:Double?=null
            val state=if(w==null||w.optString("status")!="INDEPENDENT_RAW_STATUS_ARCHIVE_VERIFIED")
                "UNAVAILABLE_WINDOW_STATUS"
            else {
                // All fields were checked against raw bytes by verifyDurableGridCustody.
                val pos=exactInt(w.opt("positiveFiniteOrdinals"))?:throw IOException("Missing verified positive count")
                val zero=exactInt(w.opt("estimableZeroOrdinals"))?:throw IOException("Missing verified zero count")
                val absent=exactInt(w.opt("noEstimableWindowOrdinals"))?:throw IOException("Missing verified no-window count")
                val bad=exactInt(w.opt("untrustworthyOrdinals"))?:throw IOException("Missing verified untrustworthy count")
                val unknown=exactInt(w.opt("unknownOrdinals"))?:throw IOException("Missing verified unknown count")
                if(bad!=0||unknown!=0||w.opt("allOrdinalsStatusKnownAndArithmeticValid")!=true)
                    "UNAVAILABLE_UNTRUSTWORTHY_OR_UNKNOWN_ORDINAL"
                else if(pos>0&&raw>0.0){local=raw;"MEASURED_POSITIVE_RAW_MAXIMUM"}
                else if(pos==0&&zero>0&&raw==0.0){local=0.0;"MEASURED_ESTIMABLE_ZERO_RAW_MAXIMUM"}
                else if(pos==0&&zero==0&&absent==n&&raw==0.0)
                    "NO_ESTIMABLE_WINDOW_STRUCTURAL_BOTTOM"
                else throw IOException("Contradictory verified local maximum and ordinal categories")
            }
            when(state){
                "MEASURED_POSITIVE_RAW_MAXIMUM","MEASURED_ESTIMABLE_ZERO_RAW_MAXIMUM"->measuredCount++
                "NO_ESTIMABLE_WINDOW_STRUCTURAL_BOTTOM"->bottom++
                else->unavailable++
            }
            rows.put(JSONObject().put("pass",grid.getInt("pass")).put("band",grid.getString("band"))
                .put("statisticId",statistic)
                .put("scoreMetadataScope","PRODUCER_GRID_SCOPE_NOT_INDEPENDENT_INPUT_REPLAY")
                .put("algorithmRevision",grid.getString("algorithmRevision"))
                .put("phaseBins",grid.getInt("phaseBins")).put("maxWidthBins",grid.getInt("maxWidthBins"))
                .put("spectrumIdentitySha256",grid.getString("spectrumIdentitySha256"))
                .put("scoreArchiveIdentitySha256",proof.getJSONObject("rawArchive").getString("identitySha256"))
                .put("statusArchiveIdentitySha256",w?.optJSONObject("rawStatusArchive")?.optString("identitySha256")
                    ?.takeIf{it.matches(identityPattern)}?:JSONObject.NULL)
                .put("verifiedOrdinalCount",n).put("localScoreStatus",state)
                .put("localRawMaximum",local?:JSONObject.NULL)
                .put("firstPositiveMaximumOrdinal",if(state=="MEASURED_POSITIVE_RAW_MAXIMUM")
                    proof.getInt("firstMaximumOrdinal") else JSONObject.NULL)
                .put("rankableStatistic",JSONObject.NULL).put("independentRawInputReplayVerified",false))
        }
        checkActive()
        return JSONObject().put("scope","INDEPENDENT_RETAINED_GRID_BYTES_ONLY_NOT_SEARCH_RECONSTRUCTION")
            .put("status",if(count>0&&unavailable==0) "LOCAL_GRID_READBACK_COMPLETE_NOT_FAMILY"
                else "LOCAL_GRID_READBACK_UNAVAILABLE_OR_PARTIAL")
            .put("verifiedGridCount",count).put("measuredLocalMaximumCount",measuredCount)
            .put("structuralNoWindowCount",bottom).put("unavailableLocalMaximumCount",unavailable)
            .put("grids",rows).put("rankableStatisticId",JSONObject.NULL)
            .put("completeFamilyMaximum",JSONObject.NULL).put("calibrationEligible",false)
            .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
    }

    /** A complete A grid can be tested by its unchanged operational gate
     * despite an all-zero word convention whose rank estimability is unknown. */
    private fun operationalZeroGrid(grid:JSONObject):Boolean =
        recordedOrderedGrid(grid)&&validGridGeometry(grid)&&
            grid.optString("scoreEvidenceStatus")=="GRID_ZERO_CONVENTION_ESTIMABILITY_UNAVAILABLE"&&
            grid.opt("scoreEvidenceScope")==GRID_SCORE_SCOPE&&grid.opt("spectrumIdentityScope")==IDENTITY_SCOPE&&
            grid.optString("spectrumIdentitySha256").matches(identityPattern)&&
            grid.opt("statisticId") in setOf("KOTLIN_WEIGHTED_SIGNAL_RESIDUE_V1","KOTLIN_UNWEIGHTED_SIGNAL_RESIDUE_V1")&&
            grid.opt("uncensoredSdeStatisticId")=="KOTLIN_BLS_GRID_SDE_V1"&&
            grid.opt("band") in setOf("STANDARD","SHORT_REVIEW_ONLY","ULTRA_REVIEW_ONLY","DENSE_PHASE_REVIEW_ONLY")&&
            (grid.opt("algorithmRevision") as? String)?.isNotBlank()==true&&
            measured(grid,"uncensoredBlsSde")!=null

    private fun observedBlsScores(grids: List<JSONObject>, pending: JSONObject?): JSONObject {
        val recordedOrderCount=grids.count(::recordedOrderedGrid)
        val eligible = grids.filter { grid ->
            (!grid.has("orderedScoreReadbackStatus")||recordedOrderedGrid(grid)) &&
                completedGrid(grid) && validGridGeometry(grid) &&
                grid.opt("scoreEvidenceScope") == GRID_SCORE_SCOPE &&
                grid.opt("scoreEvidenceStatus") == "FINITE_UNCENSORED_GRID_STATISTICS" &&
                grid.opt("spectrumIdentityScope") == IDENTITY_SCOPE &&
                (grid.opt("spectrumIdentitySha256") as? String)?.matches(identityPattern) == true &&
                grid.opt("statisticId") in setOf("KOTLIN_WEIGHTED_SIGNAL_RESIDUE_V1","KOTLIN_UNWEIGHTED_SIGNAL_RESIDUE_V1") &&
                grid.opt("uncensoredSdeStatisticId") == "KOTLIN_BLS_GRID_SDE_V1" &&
                grid.opt("band") in setOf("STANDARD","SHORT_REVIEW_ONLY","ULTRA_REVIEW_ONLY","DENSE_PHASE_REVIEW_ONLY") &&
                (grid.opt("algorithmRevision") as? String)?.isNotBlank() == true &&
                measured(grid,"uncensoredBlsSde") != null &&
                measured(grid,"maximumBlsSignalResidue") != null
        }
        val byIdentity = eligible.groupBy { it.optString("spectrumIdentitySha256") }
        val duplicates = eligible.size - byIdentity.size
        val conflicts = byIdentity.values.count { group ->
            group.map { listOf(lane(it),it.opt("pass"),it.opt("minimumDays"),it.opt("maximumDays"),
                it.opt("requestedGridPoints"),it.opt("discoveryCadences"),
                it.opt("discoverySpanDays"),it.opt("validationSpanDays"),it.opt("gridDriftDays"),
                measured(it,"uncensoredBlsSde"),measured(it,"maximumBlsSignalResidue")) }.distinct().size > 1 ||
                group.mapNotNull{it.optJSONObject("orderedScoreReadback")?.optString("ordinalScoreSha256")}.distinct().size>1 ||
                group.mapNotNull{(it.opt("gridExecutionScopeSha256") as? String)}.distinct().size>1
        }
        val usable = if(conflicts == 0) byIdentity.values.map { it.first() } else emptyList()
        val byLane = usable.groupBy(::lane)
            .toList().sortedWith(compareBy({ it.first.band },{ it.first.statistic },{ it.first.revision },
                { it.first.phaseBins },{ it.first.maxWidthBins })).map { (lane,rows) ->
                JSONObject().put("band",lane.band).put("statisticId",lane.statistic).put("algorithmRevision",lane.revision)
                    .put("phaseBins",lane.phaseBins ?: JSONObject.NULL)
                    .put("maxWidthBins",lane.maxWidthBins ?: JSONObject.NULL)
                    .put("uncensoredSdeStatisticId","KOTLIN_BLS_GRID_SDE_V1")
                    .put("observedGridCount",rows.size)
                    .put("observedMaxUncensoredBlsSde",rows.mapNotNull { measured(it,"uncensoredBlsSde") }.maxOrNull() ?: JSONObject.NULL)
                    .put("observedMaxBlsSignalResidue",rows.mapNotNull { measured(it,"maximumBlsSignalResidue") }.maxOrNull() ?: JSONObject.NULL)
                    .put("scope","OBSERVED_LANE_MAXIMA_NOT_CALIBRATION_STATISTICS")
            }
        return JSONObject().put("scope",MAXIMA_SCOPE)
            .put("gridReceiptCount",grids.size).put("finiteScoredGridReceiptCount",eligible.size)
            .put("recordedCompleteOrderGridCount",recordedOrderCount)
            .put("legacyOrUnavailableOrderGridCount",grids.size-recordedOrderCount)
            .put("operationalTestedUnrankableZeroGridCount",grids.count(::operationalZeroGrid))
            .put("missingOrInvalidGridScoreReceiptCount",grids.size-eligible.size)
            .put("uniqueFiniteScoredGridInputCount",byIdentity.size)
            .put("duplicateScoredGridInputCount",duplicates)
            .put("conflictingScoredGridInputCount",conflicts)
            .put("pendingGridOrReviewPresent",pending != null)
            .put("observedLaneMaxima",JSONArray(byLane))
            .put("completeSearchFamilyMaximum",JSONObject.NULL)
            .put("completeSearchFamilyMaximumStatus","UNAVAILABLE_FULL_FAMILY_NOT_CERTIFIED")
    }
    /** Exact ordered roster for THIS operational scope, including EB
     * exclusions. Stream the canonical binary manifest into existing outcome
     * custody and bind its SHA; no duplicated in-memory TIC array. */
    fun rosterIdentity(eligible: List<Long>, withheld: List<Long>, input: String,
                       campaign: String, seedPair: String, policy: String,
                       analysisRevision: String, writer: JSONObject,
                       outcomeRoot: File? = null, checkActive: () -> Unit = {}): JSONObject {
        val md=MessageDigest.getInstance("SHA-256")
        val dir=outcomeRoot?.toPath()?.resolve("rosters")
        dir?.let{Files.createDirectories(it)}
        val tmp=dir?.let{Files.createTempFile(it,"roster-",".part")}
        val file=tmp?.let{java.io.FileOutputStream(it.toFile())}
        val sink=file ?: object: java.io.OutputStream(){ override fun write(b:Int)=Unit }
        try {
            java.io.DataOutputStream(java.security.DigestOutputStream(java.io.BufferedOutputStream(sink),md)).use { out ->
                out.writeUTF("SINTESYS_OPERATIONAL_ROSTER_V1")
                out.writeUTF(input);out.writeUTF(campaign);out.writeUTF(seedPair)
                out.writeUTF(policy);out.writeUTF(analysisRevision)
                val buildKeys=writer.keys().asSequence().toList().sorted()
                require(buildKeys.size<=64){"Roster writer metadata schema"}
                out.writeInt(buildKeys.size)
                for(k in buildKeys){out.writeUTF(k);out.writeUTF(writer.opt(k)?.let { if(it==JSONObject.NULL) "NULL" else it.javaClass.simpleName+":"+it.toString() } ?: "ABSENT")}
                out.writeInt(eligible.size);out.writeInt(withheld.size)
                var a=0;var b=0;var previous=0L
                while(a<eligible.size || b<withheld.size){
                    if((a+b)%4096==0)checkActive()
                    val admit=b==withheld.size || (a<eligible.size && eligible[a]<withheld[b])
                    val tic=if(admit) eligible[a++] else withheld[b++]
                    require(tic>previous){"Roster must be strictly sorted and disjoint"}
                    out.writeLong(tic);out.writeBoolean(admit);previous=tic
                }
                checkActive();out.flush();file?.fd?.sync()
            }
            val hash=md.digest().joinToString(""){"%02x".format(it)}
            if(tmp!=null){
                val dest=dir.resolve("$hash.roster")
                if(!Files.exists(dest,LinkOption.NOFOLLOW_LINKS))
                    Files.move(tmp,dest,java.nio.file.StandardCopyOption.ATOMIC_MOVE)
                if(!Files.isRegularFile(dest,LinkOption.NOFOLLOW_LINKS) || fileSha(dest,checkActive)!=hash)
                    throw IOException("Roster evidence integrity")
            }
            return JSONObject().put("scope","CURRENT_OPERATIONAL_ROSTER_DIGEST_NOT_FROZEN_VALIDATION_FRAME")
                .put("identitySha256",hash)
                .put("eligibleCount",eligible.size).put("withheldByEbPolicyCount",withheld.size)
                .put("totalRosterCount",eligible.size.toLong()+withheld.size)
                .put("policy",policy).put("analysisRevision",analysisRevision)
                .put("serialization","SINTESYS_OPERATIONAL_ROSTER_V1_BIG_ENDIAN_SORTED_TIC_WITH_POLICY_BIT")
                .put("exactIdListArchivedHere",tmp!=null)
        }finally{if(tmp!=null)Files.deleteIfExists(tmp)}
    }

    /** An immutable metadata-only coverage ranking of all currently eligible
     * TICs. The operational cursor remains strictly ascending TIC. No measured
     * precision, magnitude, validation data or FAP is imputed from an index.
     * Store the ranked IDs once, not repeated in each target receipt. */
    fun coveragePriorityPlan(eligible: List<Long>, discoverySeedIndexes: List<Set<Long>>,
        input: String, campaign: String, seedPair: String, rosterSha: String,
        outcomeRoot: File, checkActive: () -> Unit = {}): JSONObject {
        require(rosterSha.matches(identityPattern) && discoverySeedIndexes.isNotEmpty())
        val counts=IntArray(eligible.size)
        var previous=0L
        for(i in eligible.indices){
            if((i and 4095)==0)checkActive()
            val tic=eligible[i]
            require(tic>previous){"Priority input roster must be strictly sorted"}
            counts[i]=discoverySeedIndexes.count{tic in it};previous=tic
        }
        val dir=outcomeRoot.toPath().resolve("priority-plans")
        Files.createDirectories(dir)
        val tmp=Files.createTempFile(dir,"priority-",".part")
        val md=MessageDigest.getInstance("SHA-256")
        try{
            java.io.FileOutputStream(tmp.toFile()).use { file->
                java.io.DataOutputStream(java.security.DigestOutputStream(java.io.BufferedOutputStream(file),md)).use{out->
                    out.writeUTF("SINTESYS_A_SEED_COVERAGE_PRIORITY_V1")
                    out.writeUTF(input);out.writeUTF(campaign);out.writeUTF(seedPair);out.writeUTF(rosterSha)
                    out.writeInt(discoverySeedIndexes.size);out.writeInt(eligible.size)
                    // Ranking uses only known A seed coverage, descending
                    // product count, then the original ascending TIC tie-break.
                    // Exactly one group per eligible target including count 0.
                    var written=0
                    for(n in discoverySeedIndexes.size downTo 0){
                        for(i in eligible.indices){
                            if((i and 4095)==0)checkActive()
                            if(counts[i]==n){out.writeLong(eligible[i]);out.writeInt(n);written++}
                        }
                    }
                    check(written==eligible.size)
                    out.flush();file.fd.sync()
                }
            }
            val hash=md.digest().joinToString(""){"%02x".format(it)}
            val dest=dir.resolve("$hash.priority")
            if(!Files.exists(dest,LinkOption.NOFOLLOW_LINKS))Files.move(tmp,dest,java.nio.file.StandardCopyOption.ATOMIC_MOVE)
            if(!Files.isRegularFile(dest,LinkOption.NOFOLLOW_LINKS)||fileSha(dest,checkActive)!=hash)
                throw IOException("Priority plan evidence integrity")
            return JSONObject().put("scope","FROZEN_METADATA_COVERAGE_PRIORITY_PLAN_NOT_EXECUTION_ORDER")
                .put("identitySha256",hash).put("operationalRosterSha256",rosterSha)
                .put("policy","A_SEED_PRODUCT_COUNT_DESCENDING_THEN_ASCENDING_TIC")
                .put("serialization","SINTESYS_A_SEED_COVERAGE_PRIORITY_V1_BIG_ENDIAN_RANKED_TIC_WITH_A_COUNT")
                .put("eligibleCount",eligible.size).put("zeroASeedProductCount",counts.count{it==0})
                .put("maxConfiguredASeedProducts",discoverySeedIndexes.size)
                .put("photometricPrecisionStatus","UNKNOWN_UNTIL_DISCOVERY_A_FITS_IS_ADMITTED")
                .put("usesValidationPhotometry",false).put("reordersCurrentCursor",false)
                .put("targetExclusionsAdded",0).put("exactRankedIdListArchivedHere",true)
                .put("rankedIdListExportSupported",true)
                .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
        }finally{Files.deleteIfExists(tmp)}
    }

    /** Verify the exact eligible-set correspondence to the archived roster,
     * then emit the priority header and members in rank order. Only one head
     * per distinct A-product-count group is kept during the merge. */
    fun forEachPriorityPlan(root:File?,consume:(String,JSONObject)->Unit):RosterReadSummary{
        val stats=RosterReadSummary()
        val dir=root?.toPath()?.resolve("priority-plans")?:return stats
        if(!Files.exists(dir,LinkOption.NOFOLLOW_LINKS))return stats
        if(!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS)){stats.rejected++;return stats}
        data class Group(val start:Long,val end:Long)
        data class Head(val tic:Long,val next:Long,val end:Long)
        fun parse(path:java.nio.file.Path,hash:String,emit:Boolean):Long{
            if(fileSha(path)!=hash)throw IOException("Priority digest")
            java.io.RandomAccessFile(path.toFile(),"r").use{plan->
                if(plan.readUTF()!="SINTESYS_A_SEED_COVERAGE_PRIORITY_V1")throw IOException("Priority schema")
                val source=plan.readUTF();val campaign=plan.readUTF();val pair=plan.readUTF();val rosterSha=plan.readUTF()
                val max=plan.readInt();val count=plan.readInt()
                val start=plan.filePointer
                if(!rosterSha.matches(identityPattern)||max<1||count<0||
                    count.toLong()*12!=plan.length()-start)throw IOException("Priority header")
                val groups=mutableListOf<Group>()
                var lastCount=max+1L;var lastTic=0L;var groupStart=start
                repeat(count){
                    val offset=plan.filePointer;val tic=plan.readLong();val coverage=plan.readInt()
                    if(tic<=0||coverage !in 0..max||coverage.toLong()>lastCount||
                        coverage.toLong()==lastCount&&tic<=lastTic)throw IOException("Priority order")
                    if(coverage.toLong()!=lastCount){
                        if(offset>start)groups.add(Group(groupStart,offset))
                        groupStart=offset;lastCount=coverage.toLong()
                    }
                    lastTic=tic
                }
                if(count>0)groups.add(Group(groupStart,plan.filePointer))
                if(plan.filePointer!=plan.length())throw IOException("Priority record count")
                val roster=dir.parent.resolve("rosters").resolve("$rosterSha.roster")
                if(!Files.isRegularFile(roster,LinkOption.NOFOLLOW_LINKS)||fileSha(roster)!=rosterSha)
                    throw IOException("Priority roster integrity")
                val queue=java.util.PriorityQueue<Head>(compareBy{it.tic})
                fun head(offset:Long,end:Long):Head {
                    plan.seek(offset);val tic=plan.readLong()
                    return Head(tic,offset+12,end)
                }
                groups.forEach{queue.add(head(it.start,it.end))}
                java.io.DataInputStream(java.io.BufferedInputStream(Files.newInputStream(roster))).use{rr->
                    if(rr.readUTF()!="SINTESYS_OPERATIONAL_ROSTER_V1"||rr.readUTF()!=source||
                        rr.readUTF()!=campaign||rr.readUTF()!=pair)throw IOException("Priority roster source")
                    rr.readUTF();rr.readUTF()
                    val fields=rr.readInt()
                    if(fields !in 0..64)throw IOException("Priority roster writer fields")
                    repeat(fields){rr.readUTF();rr.readUTF()}
                    val eligible=rr.readInt();val withheld=rr.readInt()
                    if(eligible!=count||withheld<0||eligible.toLong()+withheld>Files.size(roster)/9)
                        throw IOException("Priority roster count")
                    var prior=0L;var seen=0L;var admitted=0L
                    while(seen<eligible.toLong()+withheld){
                        val tic=rr.readLong();val status=rr.readUnsignedByte()
                        if(tic<=prior||status !in 0..1)throw IOException("Priority roster order")
                        prior=tic;seen++
                        if(status==1){
                            val next=queue.poll()?:throw IOException("Priority omitted eligible TIC")
                            if(next.tic!=tic)throw IOException("Priority duplicate or changed eligible set")
                            admitted++
                            if(next.next<next.end)queue.add(head(next.next,next.end))
                        }
                    }
                    if(admitted!=count.toLong()||queue.isNotEmpty()||rr.read()!=-1)
                        throw IOException("Priority roster mismatch")
                }
                if(fileSha(roster)!=rosterSha||fileSha(path)!=hash)throw IOException("Priority input changed")
                if(emit){
                    consume(hash,JSONObject().put("recordType","HEADER").put("sourceIdentity",source)
                        .put("campaign",campaign).put("seedPair",pair).put("operationalRosterSha256",rosterSha)
                        .put("eligibleCount",count).put("maxConfiguredASeedProducts",max)
                        .put("scope","FROZEN_METADATA_COVERAGE_PRIORITY_PLAN_NOT_EXECUTION_ORDER")
                        .put("photometricPrecisionStatus","UNKNOWN_UNTIL_DISCOVERY_A_FITS_IS_ADMITTED")
                        .put("reordersCurrentCursor",false))
                    plan.seek(start)
                    repeat(count){rank->
                        consume(hash,JSONObject().put("recordType","MEMBER").put("rank",rank.toLong()+1)
                            .put("tic",plan.readLong()).put("indexedASeedProductCount",plan.readInt()))
                    }
                    if(fileSha(path)!=hash)throw IOException("Priority changed during export")
                }
                return count.toLong()
            }
        }
        Files.newDirectoryStream(dir,"*.priority").use{files->
            for(path in files){
                val hash=path.fileName.toString().removeSuffix(".priority")
                if(!hash.matches(identityPattern)||!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)){
                    stats.rejected++;continue
                }
                val n=try{parse(path,hash,false)}catch(_:IOException){stats.rejected++;continue}
                if(parse(path,hash,true)!=n)throw IOException("Priority changed during export")
                stats.verified++;stats.memberRows+=n
            }
        }
        return stats
    }

    private fun fileSha(path:java.nio.file.Path,check:()->Unit={}):String {
        val md=MessageDigest.getInstance("SHA-256")
        Files.newInputStream(path).use { stream ->
            val bytes=ByteArray(8192)
            while(true){check();val n=stream.read(bytes);if(n<0)break;md.update(bytes,0,n)}
        }
        return md.digest().joinToString(""){"%02x".format(it)}
    }
    data class RosterReadSummary(var verified:Long=0,var rejected:Long=0,var memberRows:Long=0)
    /** A SHA-authenticated manifest is parsed twice: validate entire structure
     * before emitting any row, then stream exact header and members. If a
     * concurrent mutation or writer failure occurs, abort rather than certify
     * a partial export. No size cap or whole-manifest RAM allocation. */
    fun forEachRoster(root:File?,consume:(String,JSONObject)->Unit):RosterReadSummary{
        val stats=RosterReadSummary()
        val dir=root?.toPath()?.resolve("rosters") ?: return stats
        if(!Files.exists(dir,LinkOption.NOFOLLOW_LINKS))return stats
        if(!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS)){stats.rejected++;return stats}
        fun parse(path:java.nio.file.Path,hash:String,emit:Boolean):Long {
            val md=MessageDigest.getInstance("SHA-256")
            java.io.DataInputStream(java.security.DigestInputStream(java.io.BufferedInputStream(Files.newInputStream(path)),md)).use { input ->
                if(input.readUTF()!="SINTESYS_OPERATIONAL_ROSTER_V1")throw IOException("Roster schema")
                val header=JSONObject().put("recordType","HEADER")
                    .put("sourceIdentity",input.readUTF()).put("campaign",input.readUTF()).put("seedPair",input.readUTF())
                    .put("policy",input.readUTF()).put("analysisRevision",input.readUTF())
                val count=input.readInt()
                if(count !in 0..64 || count.toLong()>Files.size(path)/4)throw IOException("Roster build fields")
                val build=JSONArray();var prior=""
                repeat(count){
                    val k=input.readUTF();val v=input.readUTF()
                    if(k.isBlank() || k<=prior)throw IOException("Roster build order")
                    prior=k;build.put(JSONObject().put("key",k).put("serializedValue",v))
                }
                val a=input.readInt();val b=input.readInt()
                val total=a.toLong()+b
                if(a<0||b<0||total>Files.size(path)/9)throw IOException("Roster count")
                header.put("writerFields",build).put("eligibleCount",a).put("withheldCount",b)
                    .put("scope","OPERATIONAL_NOT_FROZEN_NULL_CONTROL")
                if(emit)consume(hash,header)
                var prev=0L;var admitted=0L;var i=0L
                while(i<total){
                    val tic=input.readLong();val status=input.readUnsignedByte()
                    if(tic<=prev||status !in 0..1)throw IOException("Roster member order or status")
                    val eligible=status==1
                    if(eligible)admitted++
                    if(emit)consume(hash,JSONObject().put("recordType","MEMBER").put("tic",tic).put("eligible",eligible))
                    prev=tic;i++
                }
                if(admitted!=a.toLong() || input.read()!=-1)throw IOException("Roster member count")
                if(md.digest().joinToString(""){"%02x".format(it)}!=hash)throw IOException("Roster digest")
                return total
            }
        }
        Files.newDirectoryStream(dir,"*.roster").use { files ->
            for(path in files){
                val hash=path.fileName.toString().removeSuffix(".roster")
                if(!hash.matches(identityPattern)||!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)){
                    stats.rejected++;continue
                }
                val n=try{parse(path,hash,false)}catch(_:IOException){stats.rejected++;continue}
                // Output exceptions and unexpected file changes are not suppressed.
                if(parse(path,hash,true)!=n)throw IOException("Roster changed during export")
                stats.verified++;stats.memberRows+=n
            }
        }
        return stats
    }

    /** Per-attempt operational coverage, NOT a global search-family maximum.
     * Unvisited conditional paths are never converted into negatives. State
     * records completed grids before a later exception can discard Search.
     * Historical outcomes remain compatible and earlier attempt receipts remain
     * independently content-addressed. */
    class AnalysisTrace {
        private data class Lane(val pass:Int,val name:String)
        private val states=linkedMapOf<Lane,JSONObject>()
        private val grids=mutableListOf<JSONObject>()
        // Immutable transition history within this attempt. A later note or
        // repeated adaptive lane cannot erase the earlier event/receipt.
        private val transitions=mutableListOf<JSONObject>()
        private var pass=0
        private val periodic=listOf("STANDARD","SHORT_REVIEW_ONLY","ULTRA_REVIEW_ONLY",
            "DENSE_PHASE_REVIEW_ONLY","DENSE_PHASE_A_ONLY_NOMINATION","DENSE_PHASE_FIXED_B_REVIEW",
            "SHORT_FIXED_B_REVIEW","ULTRA_FIXED_B_REVIEW","COHERENT_A_ONLY_NOMINATION","COHERENT_FIXED_B_REVIEW",
            "ASTROPY_REFIT","ALTERNATE_REFIT","STANDARD_FIXED_B_AND_MORPHOLOGY","CATALOG_ASSOCIATION",
            "SPATIAL_AND_EXTERNAL_VETTING","RESIDUAL_CONTINUATION")
        private fun record(p:Int,lane:String,status:String,detail:JSONObject?=null) {
            val row=JSONObject().put("pass",p).put("lane",lane).put("status",status)
            if(detail!=null)row.put("detail",JSONObject(detail.toString()))
            states[Lane(p,lane)]=row
            // Do not replicate cumulative receipt arrays or scientific
            // diagnostic payloads on every transition. Current lane detail
            // and raw content-addressed reviews remain in their normal stores.
            val transition=JSONObject().put("pass",p).put("lane",lane).put("status",status)
                .put("ordinal",transitions.size.toLong()+1)
            if(detail!=null){
                transition.put("detailSha256",hashText(detail.toString()))
                transition.put("detailCanonicalSha256V1",canonicalEvidenceSha256(detail))
                val compact=compactTransitionDetail(detail)
                if(compact.length()>0)transition.put("compactDetail",compact)
            }
            transitions.add(transition)
        }
        private fun declare(p:Int,lane:String,status:String) {
            if(Lane(p,lane) !in states)record(p,lane,status)
        }
        /** A branch ended before a declared lane was visited. This is explicit
         * path evidence, not proof the skipped opportunity was searched. */
        fun closePass(reason:String, continues:Boolean=false){
            require(reason.isNotBlank())
            states.entries.filter{it.key.pass==pass && it.value.optString("status")=="NOT_REACHED_OR_POLICY_UNRESOLVED"}
                .map{it.key}.forEach{k->record(k.pass,k.name,
                    if(reason=="A_BELOW_THRESHOLD"&&!continues&&k.name in setOf("STANDARD_FIXED_B_AND_MORPHOLOGY",
                        "CATALOG_ASSOCIATION","SPATIAL_AND_EXTERNAL_VETTING","RESIDUAL_CONTINUATION"))
                        "POLICY_SKIPPED_AFTER_DISCOVERY_GATE"
                    else if(reason=="DUPLICATE_REVIEW"&&!continues&&k.name in setOf("ASTROPY_REFIT","ALTERNATE_REFIT",
                        "STANDARD_FIXED_B_AND_MORPHOLOGY","CATALOG_ASSOCIATION","SPATIAL_AND_EXTERNAL_VETTING","RESIDUAL_CONTINUATION")&&
                        states[Lane(pass,"DUPLICATE_MASK_POLICY")]?.optString("status")=="MATCHED_PREVIOUS_MASK")
                        "POLICY_SKIPPED_AFTER_DUPLICATE_MASK" else "NOT_VISITED_BEFORE_PASS_BRANCH_END",
                    JSONObject().put("reason",reason).put("continuesResidual",continues))}
            record(pass,"PASS_BRANCH_END",if(continues)"RESIDUAL_CONTINUES" else "WORKER_BRANCH_RETURNED",
                JSONObject().put("reason",reason))
        }
        init {
            for(lane in listOf("CAMPAIGN_PREFLIGHT","PHOTOMETRY_A","PHOTOMETRY_B","MONO_SCREEN"))
                declare(0,lane,"NOT_REACHED_OR_POLICY_UNRESOLVED")
        }
        fun beginPass(p:Int,native:Boolean){
            require(p>0);pass=p
            for(lane in periodic){
                val nativeOnly=lane in listOf("SHORT_REVIEW_ONLY","ULTRA_REVIEW_ONLY","SHORT_FIXED_B_REVIEW","ULTRA_FIXED_B_REVIEW",
                    "DENSE_PHASE_REVIEW_ONLY","DENSE_PHASE_A_ONLY_NOMINATION","DENSE_PHASE_FIXED_B_REVIEW",
                    "COHERENT_A_ONLY_NOMINATION","COHERENT_FIXED_B_REVIEW")
                val firstOnly=lane in listOf("DENSE_PHASE_REVIEW_ONLY","DENSE_PHASE_A_ONLY_NOMINATION","DENSE_PHASE_FIXED_B_REVIEW",
                    "COHERENT_A_ONLY_NOMINATION","COHERENT_FIXED_B_REVIEW")
                declare(p,lane,if(nativeOnly && !native || firstOnly && p!=1)
                    "NOT_APPLICABLE_TO_DECLARED_POLICY" else "NOT_REACHED_OR_POLICY_UNRESOLVED")
            }
        }
        fun note(lane:String,status:String,detail:JSONObject?=null,atPass:Int=pass) {
            require(lane.isNotBlank() && status.isNotBlank() && atPass>=0)
            record(atPass,lane,status,detail)
        }
        fun reviewReceipt(lane:String,hash:String,status:Any?) {
            require(hash.matches(identityPattern))
            val key=Lane(pass,lane)
            val prior=states[key]?.optJSONObject("detail")?.optJSONArray("receipts") ?: JSONArray()
            prior.put(JSONObject().put("sha256",hash).put("reviewStatus",status ?: JSONObject.NULL))
            note(lane,"REVIEW_RECEIPTS_RETAINED",JSONObject().put("receipts",prior))
        }
        fun grid(grid:JSONObject){
            val p=gridCount(grid,"pass") ?: pass
            val lane=grid.optString("band")
            val small=compactGrid(grid)
            val complete=completedGrid(grid)
            note(lane,if(complete) "GRID_RETURNED_COMPLETE" else "GRID_RETURNED_INCOMPLETE",small,p)
            if(complete)grids.add(small)
        }
        fun activePass():Int=pass
        fun completedGrids():List<JSONObject> = grids.map{JSONObject(it.toString())}
        fun snapshot():JSONObject=JSONObject()
            .put("scope","OBSERVED_CURRENT_ATTEMPT_LANES_NOT_FULL_FAMILY")
            .put("declaredPasses",pass)
            .put("lanes",JSONArray(states.values.map{JSONObject(it.toString())}))
            .put("transitions",JSONArray(transitions.map{JSONObject(it.toString())}))
            .put("transitionScope","CURRENT_ATTEMPT_ONLY_NOT_MERGED_WITH_RESTARTS")
            .put("transitionDetailBindingPolicy","CANONICAL_ALL_RETAINED_DETAILS_V1")
            .put("completeFamilyStatus","UNRESOLVED_NOT_FULL_WORKER")
            .put("completeFamilyMaximum",JSONObject.NULL)
    }

    /**
     * Executable maximum for an explicitly predeclared *homogeneous* score
     * contract, not the current heterogeneous worker. Every required terminal
     * event is fixed in advance, including non-scored policy actions, and
     * binds exact input/algorithm/provenance. No null or censored trial is
     * converted to zero. This helper never certifies a calibration family or FAP.
     */
    enum class RequiredTerminalKind { UNCENSORED_SCORE, POLICY_ACTION }
    data class RequiredTerminalEvent(val id:String,val inputEventIdentitySha256:String,val kind:RequiredTerminalKind)
    data class FrozenHomogeneousContract(val familyId:String,val protocolSha256:String,
        val targetInputSha256:String,val productBindingSha256:String,val algorithmRevision:String,
        val statisticId:String,val events:List<RequiredTerminalEvent>)
    data class TerminalEventEvidence(val id:String,val inputEventIdentitySha256:String,
        val targetInputSha256:String,val productBindingSha256:String,val algorithmRevision:String,
        val status:String,val statisticId:String?,val uncensoredScore:Double?,val resultEvidenceSha256:String)
    fun frozenHomogeneousMaximum(contract:FrozenHomogeneousContract,evidence:List<TerminalEventEvidence>):JSONObject {
        val reasons=linkedSetOf<String>()
        val expected=contract.events.associateBy{it.id}
        if(contract.familyId.isBlank()||contract.algorithmRevision.isBlank()||contract.statisticId.isBlank()||
            listOf(contract.protocolSha256,contract.targetInputSha256,contract.productBindingSha256).any{!it.matches(identityPattern)}||
            contract.events.any{it.id.isBlank()||!it.inputEventIdentitySha256.matches(identityPattern)}||
            expected.size!=contract.events.size||contract.events.none{it.kind==RequiredTerminalKind.UNCENSORED_SCORE})
            reasons.add("INVALID_FROZEN_CONTRACT")
        val grouped=evidence.groupBy{it.id}
        if(grouped.keys!=expected.keys)reasons.add("MISSING_OR_UNEXPECTED_REQUIRED_EVENT")
        if(grouped.values.any{it.distinct().size!=1})reasons.add("CONFLICTING_DUPLICATE_EVENT")
        // Exact retry copies are retained but cannot increase the maximum.
        val result=grouped.values.map{it.first()}
        val scores=ArrayList<Double>()
        for(e in result){
            val want=expected[e.id]?:continue
            if(e.inputEventIdentitySha256!=want.inputEventIdentitySha256||e.targetInputSha256!=contract.targetInputSha256||
                e.productBindingSha256!=contract.productBindingSha256||e.algorithmRevision!=contract.algorithmRevision||
                !e.resultEvidenceSha256.matches(identityPattern))reasons.add("EVENT_PROVENANCE_MISMATCH")
            when(want.kind){
                RequiredTerminalKind.UNCENSORED_SCORE -> {
                    if(e.status!="FINITE_UNCENSORED_SCORE"||e.statisticId!=contract.statisticId||
                        e.uncensoredScore?.isFinite()!=true)reasons.add("MISSING_CENSORED_OR_INCOMPARABLE_SCORE")
                    else scores.add(e.uncensoredScore)
                }
                RequiredTerminalKind.POLICY_ACTION -> if(e.status!="TERMINAL_PREDECLARED_POLICY_ACTION"||
                    e.statisticId!=null||e.uncensoredScore!=null)reasons.add("POLICY_ACTION_NOT_TERMINAL")
            }
        }
        val value=if(reasons.isEmpty())scores.maxOrNull() else null
        return JSONObject().put("scope","EXACT_DECLARED_HOMOGENEOUS_CONTRACT_ONLY_NOT_FULL_WORKER_CERTIFICATION")
            .put("status",if(value==null)"UNAVAILABLE_INCOMPLETE_OR_INVALID_CONTRACT" else "COMPUTED_CONTRACT_MAXIMUM_ONLY")
            .put("familyId",contract.familyId).put("protocolSha256",contract.protocolSha256)
            .put("statisticId",contract.statisticId).put("maximum",value?:JSONObject.NULL)
            .put("requiredEvents",contract.events.size).put("uniqueEvidenceEvents",result.size)
            .put("duplicateEvidenceEvents",evidence.size-result.size).put("reasons",JSONArray(reasons.toList()))
            .put("sourceBytesVerificationRequired",true).put("calibrationEligible",false)
    }

    private fun exactLong(value:Any?):Long? =
        (value as? Number)?.toString()?.toBigDecimalOrNull()?.let{
            try{it.longValueExact()}catch(_:ArithmeticException){null}
        }
    private fun exactInt(value:Any?):Int? =
        (value as? Number)?.toString()?.toBigDecimalOrNull()?.let{
            try{it.intValueExact()}catch(_:ArithmeticException){null}
        }
    private fun arrayObjects(a:JSONArray?):List<JSONObject>? {
        if(a==null)return null
        return (0 until a.length()).map{i->a.optJSONObject(i)?:return null}
    }
    private fun strings(a:JSONArray?):List<String>? {
        if(a==null)return null
        return (0 until a.length()).map{i->a.opt(i) as? String?:return null}
    }
    private fun orbitalSignature(row:JSONObject?,periodKey:String="periodDays"):String? {
        if(row==null)return null
        val values=listOf(periodKey,"epochBtjd","durationHours").map{key->
            (row.opt(key) as? Number)?.toString()?.toBigDecimalOrNull()
                ?.takeIf{it.toDouble().isFinite()}?:return null
        }
        if(values[0].signum()<=0||values[2].signum()<=0||
            values[2].toDouble()>=24.0*values[0].toDouble())return null
        return hashText(values.joinToString(":"){it.stripTrailingZeros().toPlainString()})
    }
    private fun duplicateMaskSignatures(rows:JSONArray?):List<String>? =
        arrayObjects(rows)?.map{r->
            if(exactInt(r.opt("multiplier"))?.let{it>=1}!=true||
                listOf("relativePeriodError","phaseErrorDays").any{(r.opt(it) as? Number)?.toDouble()?.let{v->v.isFinite()&&v>=0}!=true})
                return null
            orbitalSignature(r)?:return null
        }?.takeIf{it.isNotEmpty()&&it.distinct().size==it.size}

    private fun trustedHarmonicSignatures(rows:JSONArray?):List<String>? =
        arrayObjects(rows)?.map{r->
            val source=r.optString("source");val event=r.optString("event");val sha=r.optString("sha256")
            val ratio=exactInt(r.opt("multiple"))
            val orbit=orbitalSignature(r)
            if(source!="EXOMAST_TCE"||event.isBlank()||!sha.matches(identityPattern)||ratio==null||ratio<=1||
                orbit==null||r.opt("atLeastTwoLongCyclesWithPairedTimingCoverage")!=true||
                exactInt(r.opt("predictedLongEvents"))?.let{it>=2}!=true||
                r.opt("localPeriodIsLonger") !is Boolean||
                listOf("relativePeriodError","phaseErrorDays","phaseToleranceDays").any{
                    (r.opt(it) as? Number)?.toDouble()?.let{v->v.isFinite()&&v>=0}!=true
                })return null
            hashText(JSONArray(listOf(source,event,sha,ratio,orbit,r.opt("localPeriodIsLonger"))).toString())
        }?.takeIf{it.isNotEmpty()&&it.distinct().size==it.size}

    /** A diagnostic rank must actually have fixed-B observations and
     * covered controls to count as complete receipt evidence. This does
     * not make its score significant or promote its candidate. */
    fun rankHasObservationalCoverage(row:JSONObject,astropy:Boolean):Boolean {
        val box=row.optJSONObject("box")?:return false
        if(row.optString("outcome")!="BOX_TESTED")return false
        val status=box.optString(if(astropy)"fixedBStatus" else "holdoutStatus")
        val covered=exactInt(box.opt(if(astropy)"coveredB" else "holdoutCovered"))?:return false
        val supported=exactInt(box.opt(if(astropy)"supportedB" else "holdoutSupported"))?:return false
        return status in setOf("REPEATED","PARTIAL","ONE_EVENT","NOT_RECOVERED","CONTROL_ALERT")&&
            covered>0&&supported in 0..covered&&
            box.opt(if(astropy)"B_controlCoverage" else "hasControlCoverage")==true&&
            box.opt("A_morphologyPass") is Boolean&&box.opt("B_morphologyPass") is Boolean
    }

    private fun priorMaskMatches(rows:JSONArray?,firstHoldout:Int):List<JSONObject>? =
        arrayObjects(rows)?.map{r->
            val source=r.optString("source");val sha=r.optString("sha256");val event=r.optString("event")
            val ratio=exactInt(r.opt("multiple"));val last=exactInt(r.opt("fitLastSector"))
            val orbit=orbitalSignature(r)
            if(source!="EXOMAST_TCE"||!sha.matches(identityPattern)||event.isBlank()||orbit==null||
                ratio==null||ratio<1||last==null||last<=0||last>=firstHoldout||
                exactInt(r.opt("firstHoldoutSector"))!=firstHoldout||r.opt("catalogFitPredatesHoldout")!=true||
                r.opt("atLeastTwoLongCyclesWithPairedTimingCoverage")!=true||
                exactInt(r.opt("predictedLongEvents"))?.let{it>=2}!=true||
                listOf("relativePeriodError","phaseErrorDays","phaseToleranceDays").any{
                    (r.opt(it) as? Number)?.toDouble()?.let{v->v.isFinite()&&v>=0}!=true
                })return null
            JSONObject().put("identity",hashText(JSONArray(listOf(source,event,sha,ratio,last,firstHoldout,orbit)).toString()))
                .put("orbitSignature",orbit).put("ratio",ratio)
        }?.takeIf{it.isNotEmpty()&&it.map{x->x.optString("identity")}.distinct().size==it.size}

    private fun observedRejectedGate(gate:JSONObject?,decision:String,allowAWarningNonrepeat:Boolean=false):Boolean {
        if(gate==null)return false
        val kind=decision.removePrefix("hunter1|")
        if(kind !in setOf("B_NOT_RECOVERED","B_PARTIAL","B_CONTROL_ALERT","A_ECLIPSE_WARNING","B_ECLIPSE_WARNING","HARMONIC_REVIEW"))return false
        val covered=exactInt(gate.opt("B_covered"))?:return false
        val supported=exactInt(gate.opt("B_supported"))?:return false
        val required=exactInt(gate.opt("requiredEvents"))?:return false
        val controls=exactInt(gate.opt("B_controlHits"))?:return false
        if(gate.optString("gateFailure")!=decision||gate.opt("B_controlCoverage")!=true||
            required<=0||covered<required||supported !in 0..covered||controls<0)return false
        if(kind in setOf("A_ECLIPSE_WARNING","B_ECLIPSE_WARNING","HARMONIC_REVIEW")){
            // Unknown morphology is never a measured warning. These Booleans
            // are the actual existing numerical gates from the worker.
            if(listOf("A_oddEvenMeasured","A_secondaryMeasured","B_oddEvenMeasured","B_secondaryMeasured")
                .any{(gate.opt(it) as? Number)?.toDouble()?.isFinite()!=true})return false
            if(allowAWarningNonrepeat&&kind=="A_ECLIPSE_WARNING"){
                val validStop=when(gate.optString("B_status")){
                    "NOT_RECOVERED"->supported==0&&controls==0
                    "PARTIAL"->supported in 1 until covered&&controls==0
                    "CONTROL_ALERT"->controls>0
                    else->false
                }
                return validStop&&gate.opt("A_morphologyPass")==false
            }
            if(gate.optString("B_status")!="REPEATED"||supported!=covered||controls!=0)return false
            return when(kind){
                "A_ECLIPSE_WARNING"->gate.opt("A_morphologyPass")==false
                "B_ECLIPSE_WARNING"->gate.opt("A_morphologyPass")==true&&gate.opt("B_morphologyPass")==false
                else->gate.opt("A_morphologyPass")==true&&gate.opt("B_morphologyPass")==true&&gate.opt("thirdAliasConflictReached")==true
            }
        }
        return gate.optString("B_status")==kind.removePrefix("B_")&&
            (kind!="B_NOT_RECOVERED"||supported==0)&&(kind!="B_PARTIAL"||supported in 1 until covered)&&
            (kind!="B_CONTROL_ALERT"||controls>0)
    }

    private fun sameJsonScalar(a:Any?,b:Any?):Boolean {
        if(a is Number&&b is Number)
            return a.toString().toBigDecimalOrNull()?.compareTo(b.toString().toBigDecimalOrNull()?:return false)==0
        return a==b
    }

    /** Exact typed comparison of nested grid evidence after independent JSON
     * parsing. Objects ignore property order, arrays preserve ordinal order,
     * numeric scalars follow the existing exact decimal comparison; absent
     * members and explicit null are distinct, never silently equivalent. */
    private fun sameGridValue(a:Any?,b:Any?):Boolean {
        if(a===JSONObject.NULL||b===JSONObject.NULL)return a===JSONObject.NULL&&b===JSONObject.NULL
        if(a==null||b==null)return a==null&&b==null
        if(a is JSONObject||b is JSONObject) {
            if(a !is JSONObject||b !is JSONObject||a.length()!=b.length())return false
            return a.keys().asSequence().all{key->b.has(key)&&sameGridValue(a.opt(key),b.opt(key))}
        }
        if(a is JSONArray||b is JSONArray) {
            if(a !is JSONArray||b !is JSONArray||a.length()!=b.length())return false
            return (0 until a.length()).all{i->sameGridValue(a.opt(i),b.opt(i))}
        }
        return sameJsonScalar(a,b)
    }
    fun sameGridEvidenceFields(a:JSONObject,b:JSONObject):Boolean =
        gridKeys.all { key->a.has(key)==b.has(key)&&(!a.has(key)||sameGridValue(a.opt(key),b.opt(key))) }

    /** Streaming, typed canonical evidence hash. Stable across JSONObject
     * insertion order and numerically identical JSON round trips. The raw
     * containing receipt retains its separate byte SHA-256. */
    fun canonicalEvidenceSha256(value:Any?):String {
        val md=MessageDigest.getInstance("SHA-256")
        val sink=object:java.io.OutputStream(){override fun write(b:Int)=Unit}
        java.io.DataOutputStream(java.security.DigestOutputStream(sink,md)).use{out->
            fun text(v:String){val b=v.toByteArray(Charsets.UTF_8);out.writeInt(b.size);out.write(b)}
            fun visit(v:Any?){
                when(v){
                    null,JSONObject.NULL->out.writeByte(0)
                    is JSONObject->{out.writeByte(1);val keys=v.keys().asSequence().toList().sorted()
                        out.writeInt(keys.size);for(k in keys){text(k);visit(v.opt(k))}}
                    is JSONArray->{out.writeByte(2);out.writeInt(v.length());for(i in 0 until v.length())visit(v.opt(i))}
                    is Number->{out.writeByte(3);text(v.toString().toBigDecimal().stripTrailingZeros().toString())}
                    is Boolean->{out.writeByte(4);out.writeBoolean(v)}
                    is String->{out.writeByte(5);text(v)}
                    else->throw IllegalArgumentException("Unrecognized evidence scalar")
                }
            }
            visit(value)
        }
        return md.digest().joinToString(""){"%02x".format(it)}
    }

    private data class VettingBinding(val identity:String,val period:Double,val primary:Double,
        val products:List<JSONObject>)
    private fun vettingBinding(record:JSONObject,proof:JSONObject,pass:Int):VettingBinding? {
        val plan=record.optJSONObject("selectedPlan")?:return null
        val admitted=arrayObjects(record.optJSONArray("verifiedProducts"))?:return null
        val byFile=admitted.associateBy{it.optString("filename")}
        if(byFile.size!=admitted.size)return null
        val a=strings(plan.optJSONArray("discoveryFiles"))?:return null
        val b=strings(plan.optJSONArray("validationFiles"))?:return null
        val expected=a.map{"A" to it}+b.map{"B" to it}
        if(a.isEmpty()||b.isEmpty()||expected.size!=admitted.size)return null
        val products=arrayObjects(proof.optJSONArray("selectedProducts"))?:return null
        if(products.size!=expected.size)return null
        val tic=record.optLong("tic")
        val fixed=proof.optJSONObject("fixedEphemeris")?:return null
        val grid=arrayObjects(record.optJSONArray("completedGrids"))?.singleOrNull{
            it.optString("band")=="STANDARD"&&exactInt(it.opt("pass"))==pass
        }?:return null
        fun num(o:JSONObject,k:String)=(o.opt(k) as? Number)?.toDouble()?.takeIf{it.isFinite()}
        val period=num(fixed,"periodDays")?:return null
        val epoch=num(fixed,"epochBtjd")?:return null
        val hours=num(fixed,"durationHours")?:return null
        val primary=num(grid,"winnerDepthPpm")?:return null
        if(tic<=0||fixed.optLong("tic")!=tic||period<=0||hours<=0||hours>=24*period||primary<=0||primary>=1e6||
            !sameJsonScalar(fixed.opt("periodDays"),grid.opt("winnerPeriodDays"))||
            !sameJsonScalar(fixed.opt("epochBtjd"),grid.opt("winnerEpochBtjd"))||
            !sameJsonScalar(fixed.opt("durationHours"),grid.opt("winnerDurationHours")))return null
        for(i in products.indices){
            val p=products[i];val (group,name)=expected[i];val row=byFile[name]?:return null
            if(p.optLong("tic")!=tic||p.optString("group")!=group||p.optString("filename")!=name||
                row.optString("lane")!="FITS_$group"||exactInt(p.opt("sector"))!=exactInt(row.opt("sector"))||
                !p.optString("sha256").matches(identityPattern)||p.optString("sha256")!=row.optString("sha256"))return null
        }
        val id=hashText(buildString{
            append("hunter-vetting-v4-rectangular|$tic|$period|$epoch|$hours")
            for(p in products)append("|${p.optString("group")}:${exactInt(p.opt("sector"))}:${p.optString("filename")}:${p.optString("sha256")}")
        })
        return VettingBinding(id,period,primary,products)
    }

    private fun providerNumber(row:JSONObject,key:String):Double? =
        when(val v=row.opt(key)){
            is Number->v.toDouble()
            is String->v.toDoubleOrNull()
            else->null
        }?.takeIf{it.isFinite()}

    /** Actual producer of the conditional physics/provider receipt. Kept in
     * the pure Kotlin evidence path so its real Android caller and JVM
     * regressions exercise the same serialization and physical model. */
    fun occultationModelEvidence(scope:JSONObject,tic:Long,period:Double,primaryPpm:Double,
        secondaryA:Double?,errorA:Double?,secondaryB:Double?,errorB:Double?,
        queryJson:String,providerJson:String,passbandBytes:()->ByteArray):JSONObject {
        scope.put("providerScope","DECODED_MAST_TIC_JSON_NOT_HTTP_BODY")
            .put("ticQueryJson",queryJson).put("ticProviderResponseJson",providerJson)
            .put("ticProviderResponseSha256",hashText(providerJson))
        val response=JSONObject(providerJson)
        val rows=arrayObjects(response.optJSONArray("data"))
        if(response.optString("status")!="COMPLETE"||rows?.size!=1)
            return scope.put("status","TIC_QUERY_INCOMPLETE")
        val row=rows.single()
        if(row.optString("ID").toLongOrNull()!=tic)return scope.put("status","TIC_IDENTITY_MISMATCH")
        fun n(k:String)=providerNumber(row,k)
        fun finite(v:Double?):Any=v?.takeIf{it.isFinite()}?:JSONObject.NULL
        val m=n("mass");val rad=n("rad");val teff=n("Teff")
        val em=n("e_mass")?.takeIf{it>=0};val er=n("e_rad")?.takeIf{it>=0};val et=n("e_Teff")?.takeIf{it>=0}
        scope.put("ticSource","MAST Mast.Catalogs.Filtered.Tic")
            .put("ticVersion",row.opt("version")?.takeUnless{it==JSONObject.NULL}?.toString()?:JSONObject.NULL)
            .put("massSolar",finite(m)).put("massReportedErrorSolar",finite(em))
            .put("radiusSolar",finite(rad)).put("radiusReportedErrorSolar",finite(er))
            .put("temperatureK",finite(teff)).put("temperatureReportedErrorK",finite(et))
            .put("ticContaminationRatio",finite(n("contratio")))
        if(m==null||rad==null||teff==null)return scope.put("status","TIC_PHYSICS_UNAVAILABLE")
        val star=HunterOccultationPhysics.Star(m,rad,teff)
        if(!HunterOccultationPhysics.validStar(star))return scope.put("status","TIC_PHYSICS_INVALID")
        val responseBytes=passbandBytes()
        val digest=MessageDigest.getInstance("SHA-256").digest(responseBytes).joinToString(""){"%02x".format(it)}
        if(digest!="f6493065e055cc5ea8074a085d32eecc7c9b33372ca0ea6a1d0be019e713f050")
            return scope.put("status","PASSBAND_INTEGRITY_FAILED")
        val csv=responseBytes.toString(Charsets.UTF_8)
        val band=csv.lineSequence().map{it.trim()}.filter{it.isNotBlank()&&!it.startsWith("#")}.map{
            val f=it.split(',');require(f.size==2);HunterOccultationPhysics.PassbandPoint(f[0].toDouble(),f[1].toDouble())
        }.toList()
        scope.put("responseSha256",digest).put("responseSource","NASA HEASARC TESS response v2.0")
            .put("passbandScope","EXACT_BUNDLED_RESPONSE_BYTES").put("responseCsvUtf8",csv)
        fun diagnostic(sec:Double?,error:Double?):Any {
            if(sec==null)return JSONObject.NULL
            val p=primaryPpm/1e6;val d=sec/1e6
            val fit=HunterOccultationPhysics.evaluate(period,p,d,star,band)?:return JSONObject.NULL
            val range=HunterOccultationPhysics.albedoRange(period,p,d,error?.div(1e6),star,em,er)
            return JSONObject().put("aOverRConditional",fit.aOverR)
                .put("boxRadiusEarthConditional",fit.radiusEarth)
                .put("reflectionOnlyAlbedoProxy",fit.reflectionOnlyAlbedo)
                .put("albedoConditionalReportedErrorBoxLower",finite(range?.lower))
                .put("albedoConditionalReportedErrorBoxUpper",finite(range?.upper))
                .put("bolometricTemperatureProxyNotTessBrightnessK",fit.bolometricTemperatureProxy)
                .put("equilibriumKAssumingBondAlbedo03Redistributed",fit.equilibriumT03)
                .put("tessBlackbodyBrightnessTemperatureK",finite(fit.tessBlackbodyBrightnessTemperature))
                .put("illustrativeThermalPlusReflectionEnvelopePpm",finite(fit.illustrativeTessOccultationEnvelope?.times(1e6)))
                .put("dr25ThreeScalarSubcriteriaOnly",fit.reflectionOnlyAlbedo>0&&fit.reflectionOnlyAlbedo<1&&fit.radiusEarth<30&&sec<.1*primaryPpm)
                .put("dr25FullCriterion","NOT_EVALUABLE_IMPACT_PARAMETER_NOT_FITTED")
        }
        val a=diagnostic(secondaryA,errorA);val b=diagnostic(secondaryB,errorB)
        return scope.put("status",if(a===JSONObject.NULL&&b===JSONObject.NULL)"NO_ESTIMABLE_CONDITIONAL_MODEL"
            else "CONDITIONAL_MODEL_EVALUATED_NOT_CONFIRMATION").put("A",a).put("B",b)
    }

    /** Recompute the conditional model from the exact declared passband and
     * decoded provider snapshot using the production physical implementation.
     * A 1e-10 relative numerical comparison tolerates platform math rounding;
     * it is not a detection criterion or a probability. */
    private fun verifyOccultationProof(record:JSONObject,physics:JSONObject?,gate:JSONObject?,pass:Int):JSONObject? {
        if(physics==null||gate==null||physics.optString("receiptSchema")!="HUNTER_OCCULTATION_SOURCE_PROOF_V2"||
            physics.optString("scope")!="CONDITIONAL_OCCULTATION_PHYSICS_NO_VETO_OVERRIDE"||
            physics.optString("fap")!="UNAVAILABLE_NOT_ESTIMATED"||physics.optString("impactParameterStatus")!="NOT_FITTED")return null
        val binding=vettingBinding(record,physics,pass)?:return null
        fun num(o:JSONObject,k:String)=(o.opt(k) as? Number)?.toDouble()?.takeIf{it.isFinite()}
        val keys=listOf("primaryBoxDepthPpm","A_secondaryDepthPpm","A_secondaryConditionalErrorPpm",
            "B_secondaryDepthPpm","B_secondaryConditionalErrorPpm")
        val values=keys.map{num(physics,it)?:return null}
        if(!sameJsonScalar(physics.opt(keys[0]),gate.opt("primaryDepthPpm"))||values[0]!=binding.primary||
            values[2]<=0||values[4]<=0||keys.drop(1).any{!sameJsonScalar(physics.opt(it),gate.opt(it))})return null
        val identity=hashText(buildString{
            append("hunter-occultation-v1|").append(binding.identity)
            for(v in values)append('|').append(v.toBits().toString(16))
        })
        if(physics.optString("identitySha256")!=identity||
            physics.optString("checkpointKey")!="$identity-occultation-proof-v2")return null
        val status=physics.optString("status")
        if(values[1]<=0&&values[3]<=0){
            if(status!="NO_POSITIVE_SECONDARY_MEASURED"||
                physics.optString("providerScope")!="NOT_REQUESTED_NO_POSITIVE_SECONDARY"||
                physics.optString("passbandScope")!="NOT_APPLICABLE_NO_POSITIVE_SECONDARY"||
                physics.has("ticProviderResponseJson")||physics.has("responseCsvUtf8"))return null
            return JSONObject().put("status","COMPLETE_CONDITIONAL_NO_POSITIVE_SECONDARY")
                .put("identitySha256",identity).put("canonicalReviewSha256",canonicalEvidenceSha256(physics))
        }
        if(status!="CONDITIONAL_MODEL_EVALUATED_NOT_CONFIRMATION"||
            physics.optString("providerScope")!="DECODED_MAST_TIC_JSON_NOT_HTTP_BODY"||
            physics.optString("passbandScope")!="EXACT_BUNDLED_RESPONSE_BYTES"||
            physics.optString("responseSource")!="NASA HEASARC TESS response v2.0")return null
        val rawProvider=physics.opt("ticProviderResponseJson") as? String?:return null
        val rawQuery=physics.opt("ticQueryJson") as? String?:return null
        if(hashText(rawProvider)!=physics.optString("ticProviderResponseSha256"))return null
        val response=try{JSONObject(rawProvider)}catch(_:org.json.JSONException){return null}
        val query=try{JSONObject(rawQuery)}catch(_:org.json.JSONException){return null}
        val params=query.optJSONObject("params")?:return null
        val filter=arrayObjects(params.optJSONArray("filters"))?.singleOrNull()?:return null
        val starRow=arrayObjects(response.optJSONArray("data"))?.singleOrNull()?:return null
        val tic=record.optLong("tic").toString()
        if(query.optString("service")!="Mast.Catalogs.Filtered.Tic"||query.optString("format")!="json"||
            params.optString("columns")!="ID,version,mass,e_mass,rad,e_rad,Teff,e_Teff,contratio"||
            filter.optString("paramName")!="ID"||strings(filter.optJSONArray("values"))!=listOf(tic)||
            response.optString("status")!="COMPLETE"||starRow.optString("ID")!=tic||
            starRow.isNull("version")||starRow.optString("version").isBlank()||
            starRow.optString("version")!=physics.optString("ticVersion")||
            physics.optString("ticSource")!="MAST Mast.Catalogs.Filtered.Tic")return null
        val m=providerNumber(starRow,"mass")?:return null
        val radius=providerNumber(starRow,"rad")?:return null
        val temp=providerNumber(starRow,"Teff")?:return null
        val em=providerNumber(starRow,"e_mass")?.takeIf{it>=0};val er=providerNumber(starRow,"e_rad")?.takeIf{it>=0}
        val et=providerNumber(starRow,"e_Teff")?.takeIf{it>=0}
        val expected=listOf("massSolar" to m,"radiusSolar" to radius,"temperatureK" to temp,
            "massReportedErrorSolar" to em,"radiusReportedErrorSolar" to er,"temperatureReportedErrorK" to et,
            "ticContaminationRatio" to providerNumber(starRow,"contratio"))
        if(expected.any{(k,v)->if(v==null)!physics.has(k)||!physics.isNull(k) else num(physics,k)!=v})return null
        val star=HunterOccultationPhysics.Star(m,radius,temp)
        if(!HunterOccultationPhysics.validStar(star))return null
        val csv=physics.opt("responseCsvUtf8") as? String?:return null
        val digest=hashText(csv)
        if(digest!="f6493065e055cc5ea8074a085d32eecc7c9b33372ca0ea6a1d0be019e713f050"||
            physics.optString("responseSha256")!=digest)return null
        val band=try{csv.lineSequence().map{it.trim()}.filter{it.isNotBlank()&&!it.startsWith("#")}.map{
            val f=it.split(',');require(f.size==2);HunterOccultationPhysics.PassbandPoint(f[0].toDouble(),f[1].toDouble())
        }.toList()}catch(_:IllegalArgumentException){return null}
        if(HunterOccultationPhysics.photonFlux(temp,band)?.let{it>0}!=true)return null
        fun close(a:Double,b:Double)=kotlin.math.abs(a-b)<=1e-10*maxOf(kotlin.math.abs(a),kotlin.math.abs(b),1e-12)
        for((side,j) in listOf("A" to 1,"B" to 3)){
            if(values[j]<=0){if(!physics.has(side)||!physics.isNull(side))return null;continue}
            val model=physics.optJSONObject(side)?:return null
            val p=values[0]/1e6;val d=values[j]/1e6
            val fit=HunterOccultationPhysics.evaluate(binding.period,p,d,star,band)?:return null
            val range=HunterOccultationPhysics.albedoRange(binding.period,p,d,values[j+1]/1e6,star,em,er)
            val want=listOf("aOverRConditional" to fit.aOverR,"boxRadiusEarthConditional" to fit.radiusEarth,
                "reflectionOnlyAlbedoProxy" to fit.reflectionOnlyAlbedo,
                "albedoConditionalReportedErrorBoxLower" to range?.lower,"albedoConditionalReportedErrorBoxUpper" to range?.upper,
                "bolometricTemperatureProxyNotTessBrightnessK" to fit.bolometricTemperatureProxy,
                "equilibriumKAssumingBondAlbedo03Redistributed" to fit.equilibriumT03,
                "tessBlackbodyBrightnessTemperatureK" to fit.tessBlackbodyBrightnessTemperature,
                "illustrativeThermalPlusReflectionEnvelopePpm" to fit.illustrativeTessOccultationEnvelope?.times(1e6))
            if(want.any{(k,v)->if(v==null)!model.has(k)||!model.isNull(k) else num(model,k)?.let{close(it,v)}!=true}||
                model.opt("dr25ThreeScalarSubcriteriaOnly")!=(fit.reflectionOnlyAlbedo>0&&fit.reflectionOnlyAlbedo<1&&fit.radiusEarth<30&&values[j]<.1*values[0])||
                model.optString("dr25FullCriterion")!="NOT_EVALUABLE_IMPACT_PARAMETER_NOT_FITTED")return null
        }
        return JSONObject().put("status","COMPLETE_CONDITIONAL_MODEL_RECOMPUTED_NOT_CONFIRMATION")
            .put("identitySha256",identity).put("canonicalReviewSha256",canonicalEvidenceSha256(physics))
            .put("responseSha256",digest).put("ticProviderResponseSha256",hashText(rawProvider))
    }

    /** Verify the actual measured positional diagnostics and archived parsed
     * provider receipts. An inconclusive spatial result never becomes an
     * exclusion: missing rows, source pairing, bounds or providers return null. */
    private fun verifyNativeSpatialProof(record:JSONObject,spatial:JSONObject?,pass:Int):JSONObject? {
        if(spatial==null||spatial.optString("schema")!="HUNTER_SPATIAL_AND_FIELD_REVIEW_V2"||
            spatial.optString("status")!="REVIEW_DIAGNOSTICS_ONLY_NOT_CONFIRMED"||
            spatial.optString("fixedEphemerisSource")!="DISCOVERY_GROUP_A_ONLY"||
            spatial.optString("fieldEvidenceScope")!="PARSED_POSITIONAL_PROVIDER_ROWS_NOT_ORBITAL_ASSOCIATION"||
            spatial.optString("fap")!="UNAVAILABLE_NOT_ESTIMATED")return null
        val binding=vettingBinding(record,spatial,pass)?:return null
        if(spatial.optString("identitySha256")!=binding.identity)return null
        val pix=arrayObjects(spatial.optJSONArray("pixels"))?:return null
        if(pix.size!=binding.products.size)return null
        fun num(o:JSONObject,k:String)=(o.opt(k) as? Number)?.toDouble()?.takeIf{it.isFinite()}
        for(i in pix.indices){
            val p=pix[i];val source=binding.products[i];val sector=exactInt(source.opt("sector"))?:return null
            val expected=tessPairedTargetPixelUri(record.optLong("tic").toString(),sector,
                "mast:TESS/product/${source.optString("filename")}")?:return null
            val total=exactInt(p.opt("rows"))?:return null;val usable=exactInt(p.opt("usableRows"))?:return null
            val collected=exactInt(p.opt("collectedPixels"))?:return null
            val aperture=exactInt(p.opt("optimalAperturePixels"))?:return null
            val offset=num(p,"centroidOffsetPixels")?:return null
            val control=num(p,"controlCentroidOffsetPixels")
            val state=p.optString("status")
            if(exactInt(p.opt("sector"))!=sector||p.optString("group")!=source.optString("group")||
                p.optString("pairedLightCurveSha256")!=source.optString("sha256")||
                p.optString("targetPixelUri")!=expected||!p.optString("targetPixelSha256").matches(identityPattern)||
                state !in setOf("NEAR_TARGET","OFFSET_ALERT","CONTROL_ALERT")||
                total<=0||usable !in 1..total||collected<3||aperture !in 1..collected||
                exactInt(p.opt("transitWindows"))?.let{it>=3}!=true||exactInt(p.opt("controlWindows"))?.let{it>=3}!=true||
                offset<0||(state=="CONTROL_ALERT"&&(control==null||control<0))||
                (state=="NEAR_TARGET"&&offset>=1.0)||(state=="OFFSET_ALERT"&&offset<1.0))return null
        }
        val field=spatial.optJSONObject("field")?:return null
        val ids=strings(field.optJSONArray("gaiaSourceIds"))?:return null
        if(field.optString("status")!="POSITIONAL_SCREENING_ONLY"||field.optString("tic")!=record.optLong("tic").toString()||
            field.optString("positionSource")!="MAST TIC ID EXACT"||
            num(field,"raDeg")?.let{it>=0.0&&it<360.0}!=true||num(field,"decDeg")?.let{it in -90.0..90.0}!=true||
            field.optString("gaiaRosterScope")!="EXACT_ORDERED_SOURCE_IDS_NOT_SOURCE_PHOTOMETRIC_VALUES"||
            field.optString("gaiaRelease") !in setOf("DR3","DR4")||ids.isEmpty()||
            exactInt(field.opt("gaiaNeighbours"))!=ids.size||field.optString("gaiaTargetSourceId") !in ids||
            field.optString("crowdingStatus") !in setOf("PASS","WARN","FAIL")||num(field,"crowdingRatio")?.let{it>=0}!=true||
            field.optString("ruweStatus") !in setOf("PASS","WARN","FAIL")||num(field,"ruwe")?.let{it>0}!=true)return null
        val md=MessageDigest.getInstance("SHA-256");val buf=java.nio.ByteBuffer.allocate(8);var previous=0L
        for(id in ids){
            val n=id.toLongOrNull()?:return null
            if(id!=n.toString()||n<=previous)return null
            md.update(buf.putLong(0,n).array());previous=n
        }
        if(md.digest().joinToString(""){"%02x".format(it)}!=field.optString("gaiaRosterSha256"))return null
        val catalogs=arrayObjects(field.optJSONArray("catalogs"))?:return null
        val expected=InternationalCatalogAudit.sources(num(field,"raDeg")?:return null,num(field,"decDeg")?:return null).associateBy{it.name}
        if(catalogs.size!=expected.size||catalogs.map{it.optString("catalog")}.toSet()!=expected.keys)return null
        for(cat in catalogs){
            val source=expected[cat.optString("catalog")]?:return null
            val endpoint=try{java.net.URI(cat.optString("endpoint"))}catch(_:java.net.URISyntaxException){return null}
            val endpointAllowed=source.urls.any{url->
                val u=java.net.URI(url)
                endpoint.scheme=="https"&&endpoint.host==u.host&&endpoint.port==u.port&&
                    endpoint.userInfo==null&&endpoint.fragment==null&&
                    (endpoint.path==u.path||source.name=="ESO ObsCore pointings"&&endpoint.path.startsWith("/tap_obs/"))
            }
            if(!endpointAllowed||cat.optString("query")!=source.query)return null
            val rows=strings(cat.optJSONArray("retainedRowJson"))?:return null
            val returned=exactInt(cat.opt("returnedRows"))?:return null
            if(cat.optString("status") !in setOf("NO_ROWS_RETURNED_NOT_EXCLUSION","POSITIONAL_RESULTS_UNVERIFIED")||
                cat.opt("providerScopeReachedEnd")!=true||cat.optString("providerRowsScope")!="PARSED_RETAINED_POSITIONAL_ROWS_NOT_RAW_HTTP_BODY"||
                !cat.optString("endpoint").startsWith("https://")||cat.optString("query").isBlank()||
                exactLong(cat.opt("checkedAtMillis"))?.let{it>0}!=true||returned<rows.size||
                exactInt(cat.opt("retainedRows"))!=rows.size||exactInt(cat.opt("unusableRows"))!=0||
                (cat.optString("status")=="NO_ROWS_RETURNED_NOT_EXCLUSION")!=rows.isEmpty()||
                canonicalEvidenceSha256(cat.optJSONArray("retainedRowJson"))!=cat.optString("retainedRowsSha256"))return null
            if(rows.any{try{JSONArray(it).length()==0}catch(_:org.json.JSONException){true}})return null
        }
        return JSONObject().put("status","COMPLETE_POSITIONAL_DIAGNOSTICS_NOT_EXCLUSION")
            .put("identitySha256",binding.identity).put("canonicalReviewSha256",canonicalEvidenceSha256(spatial))
            .put("gaiaRosterSha256",field.optString("gaiaRosterSha256")).put("providerCount",catalogs.size)
    }

    private fun hashText(value:String)=MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}

    /** Validate the exact admitted A/B identities against selected products.
     * Hashes are the previously verified input files, not a new verification
     * of the sky/source or an assertion of independence. */
    private fun productBinding(record:JSONObject):Pair<String?,String> {
        val plan=record.optJSONObject("selectedPlan")?:return null to "MISSING_SELECTED_PLAN"
        val a=strings(plan.optJSONArray("discoveryFiles"))?:return null to "MISSING_DISCOVERY_PLAN"
        val b=strings(plan.optJSONArray("validationFiles"))?:return null to "MISSING_VALIDATION_PLAN"
        val mono=record.optString("campaign")=="SINGLE_DIP_REVIEW"
        if(a.isEmpty()||(!mono&&b.isEmpty())||(mono&&b.isNotEmpty())||
            (a+b).any{it.isBlank()}||(a+b).distinct().size!=a.size+b.size)return null to "INVALID_OR_OVERLAPPING_PRODUCT_PLAN"
        val rows=arrayObjects(record.optJSONArray("verifiedProducts"))?:return null to "MISSING_ADMITTED_PRODUCTS"
        val expected=(a.map{"FITS_A" to it}+b.map{"FITS_B" to it})
        val actual=rows.map{it.optString("lane") to it.optString("filename")}
        if(actual.size!=expected.size||actual.toSet()!=expected.toSet()||actual.distinct().size!=actual.size)
            return null to "SELECTED_ADMITTED_PRODUCTS_MISSING_EXTRA_OR_DUPLICATED"
        val byKey=rows.associateBy{it.optString("lane") to it.optString("filename")}
        val digests=rows.map{it.optString("sha256")}
        if(digests.any{!it.matches(identityPattern)}||digests.distinct().size!=digests.size)
            return null to "INVALID_OR_REUSED_PRODUCT_DIGEST"
        if(rows.any{r->
            val provenance=r.optJSONObject("photometricProvenance")
            provenance==null||provenance.optString("requestedArchiveMission")!="TESS"||
                provenance.optString("missionCalibrationScope")!="TESS_ONLY_NOT_CROSS_MISSION_CALIBRATED"||
                provenance.optString("fitsMissionIdentityStatus") !in setOf(
                    "TESS_PRIMARY_AND_LIGHTCURVE_HEADERS","TESS_PRIMARY_HEADER_ONLY","TESS_LIGHTCURVE_HEADER_ONLY")||
                exactInt(r.opt("retainedCadences"))?.let{it>0}!=true||
                exactInt(r.opt("sector"))?.let{it>0}!=true
            })return null to "MISSING_OR_INCOMPATIBLE_PHOTOMETRIC_PROVENANCE"
        // Canonical list in the exact discovery/validation plan order. Include
        // provenance JSON as emitted by the worker, not a normalized catalog.
        val identity=JSONArray(expected.map{key->val r=requireNotNull(byKey[key])
            JSONObject().put("lane",key.first).put("filename",key.second).put("sha256",r.optString("sha256"))
                .put("sector",r.opt("sector")).put("retainedCadences",r.opt("retainedCadences"))
                .put("photometricProvenance",r.optJSONObject("photometricProvenance"))})
        return hashText(identity.toString()) to "MATCHED_SELECTED_AND_ADMITTED_PRODUCT_RECEIPTS"
    }

    /** Replay the exact metadata-only enumeration from a retained filename
     * inventory. This verifies selected ordinal and plan, not an observation,
     * a FITS byte hash, or all possible plan executions. */
    private fun adaptiveMetadataPreimage(record:JSONObject,adaptivePlan:JSONObject?,
        completedCount:Int):JSONObject {
        fun result(status:String)=JSONObject().put("scope","METADATA_ONLY_SELECTED_ORDINAL_RECONSTRUCTION")
            .put("status",status).put("observationsVerified",false).put("allMetadataPlansScored",false)
        val outer=record.optJSONObject("selectedPlan")?:return result("MISSING_SELECTED_PLAN")
        val adaptive=outer.opt("adaptiveSelectionEnabled")
        if(adaptive==false)return result(if(adaptivePlan==null)"NOT_APPLICABLE_FIXED_PLAN" else "UNEXPECTED_ADAPTIVE_PLAN")
        if(adaptive!=true||adaptivePlan==null)return result("ADAPTIVE_METADATA_PREIMAGE_UNAVAILABLE")
        val meta=adaptivePlan.optJSONObject("chronologicalMetadataSpace")?:return result("ADAPTIVE_METADATA_PREIMAGE_UNAVAILABLE")
        val inventory=meta.optJSONObject("metadataFilenamePreimage")?:return result("ADAPTIVE_FILENAME_PREIMAGE_NOT_RETAINED")
        val standard=strings(inventory.optJSONArray("standardFilenames"))?:return result("ADAPTIVE_FILENAME_PREIMAGE_INVALID")
        val fast=strings(inventory.optJSONArray("fastFilenames"))?:return result("ADAPTIVE_FILENAME_PREIMAGE_INVALID")
        if(inventory.optString("schema")!="HUNTER_CHRONOLOGICAL_FILENAME_PREIMAGE_V1"||
            inventory.optString("scope")!="EXACT_DISTINCT_SORTED_METADATA_INPUTS_NOT_OBSERVATIONS")
            return result("ADAPTIVE_FILENAME_PREIMAGE_INVALID")
        val space=try {
            com.synthesis.engine.xilon.HunterChronologicalSpace.fromFilenamePreimage(record.optLong("tic"),standard,fast)
        }catch(_:IllegalArgumentException){return result("ADAPTIVE_FILENAME_PREIMAGE_INVALID")}
        if(meta.optString("policy")!=com.synthesis.engine.xilon.HunterChronologicalSpace.POLICY||
            meta.optString("scope")!="METADATA_ONLY_NOT_OBSERVED_OR_SCORED"||
            meta.optString("identitySha256")!=space.identity||meta.optString("plansDecimal")!=space.count.toString()||
            exactInt(meta.opt("sectorCount"))!=space.sectorCount||exactInt(meta.opt("distinctCadenceProducts"))!=space.productCount||
            exactInt(meta.opt("ambiguousCadenceSlotsNotSelected"))!=space.ambiguousCadenceSlots||
            exactInt(meta.opt("clockOrCampaignProductsNotSelected"))!=space.excludedCampaignProducts)
            return result("ADAPTIVE_METADATA_SPACE_MISMATCH")
        val ordinalText=meta.opt("currentProductionPlanOrdinalDecimal") as? String
            ?:return result("ADAPTIVE_SELECTED_ORDINAL_UNAVAILABLE")
        if(ordinalText.length>space.count.toString().length||!ordinalText.matches(Regex("0|[1-9][0-9]*")))
            return result("ADAPTIVE_SELECTED_ORDINAL_INVALID")
        val ordinal=ordinalText.toBigInteger()
        if(ordinal>=space.count)return result("ADAPTIVE_SELECTED_ORDINAL_INVALID")
        val selected=space.planAt(ordinal)
        val a=selected.discovery.map{it.filename};val b=selected.validation.map{it.filename}
        fun sectors(name:String):List<Int>? {
            val value=adaptivePlan.optJSONArray(name)?:return null
            return (0 until value.length()).map{i->exactInt(value.opt(i))?:return null}
        }
        if(space.ordinalOf(selected)!=ordinal||strings(outer.optJSONArray("discoveryFiles"))!=a||
            strings(outer.optJSONArray("validationFiles"))!=b||
            strings(adaptivePlan.optJSONArray("discoveryFiles"))!=a||strings(adaptivePlan.optJSONArray("validationFiles"))!=b||
            sectors("discoverySectors")!=selected.discovery.map{it.sector}||sectors("validationSectors")!=selected.validation.map{it.sector}||
            exactInt(adaptivePlan.opt("selectedPlanCompletedGridCount"))!=completedCount)
            return result("ADAPTIVE_SELECTED_PLAN_SCOPE_MISMATCH")
        val coverage=com.synthesis.engine.xilon.HunterSurveyCoverage.planGridCoverage(space.count,ordinal,completedCount)
        if(exactInt(meta.opt("plansWithAtLeastOneCompletedGridInThisAttempt"))!=coverage.completedMetadataPlans||
            meta.optString("plansWithoutACompletedGridInThisAttemptDecimal")!=coverage.metadataPlansWithoutFullGrid.toString())
            return result("ADAPTIVE_METADATA_COVERAGE_SCOPE_MISMATCH")
        return result("ADAPTIVE_SELECTED_METADATA_ORDINAL_RECONSTRUCTED")
            .put("metadataSpaceSha256",space.identity).put("selectedOrdinalDecimal",ordinal.toString())
    }

    /** Independently reconstruct only metadata preimages from the enclosing
     * receipt: ordered selected products and observed product receipts,
     * continued-pass mask bits and counts from lane/transition evidence,
     * and chosen adaptive metadata ordinal when its inventory was retained.
     * Actual FITS parser/detrended-row preimages are deliberately unavailable:
     * archived score words cannot recreate them. This is not a gate. */
    fun gridInputMetadataPreimage(record:JSONObject,trace:JSONObject,adaptivePlan:JSONObject?):JSONObject {
        val grids=arrayObjects(record.optJSONArray("completedGrids"))
        val completedCount=grids?.size?:0
        val adaptive=adaptiveMetadataPreimage(record,adaptivePlan,completedCount)
        val result=JSONObject().put("scope","INDEPENDENT_RECEIPT_METADATA_RECONSTRUCTION_NOT_INDEPENDENT_PHOTOMETRY")
            .put("adaptiveMetadataPreimage",adaptive)
            .put("independentRawFitsPreimage",JSONObject.NULL).put("independentResidualCadenceAndFluxPreimage",JSONObject.NULL)
            .put("rawInputVerificationStatus","UNAVAILABLE_ORIGINAL_FITS_AND_RESIDUAL_ROWS_NOT_RETAINED_IN_GRID_CUSTODY")
            .put("completeSearchFamilyMaximum",JSONObject.NULL).put("calibrationEligible",false)
        if(grids==null||grids.isEmpty())return result.put("status","NO_COMPLETED_GRID_METADATA_TO_VERIFY").put("grids",JSONArray())
        val plan=record.optJSONObject("selectedPlan")
        val a=plan?.let{strings(it.optJSONArray("discoveryFiles"))}
        val b=plan?.let{strings(it.optJSONArray("validationFiles"))}
        val products=arrayObjects(record.optJSONArray("verifiedProducts"))
        val tic=exactLong(record.opt("tic"))
        val campaign=record.optString("campaign");val seedPair=record.optString("seedPair")
        val inputHash=record.optString("inputIdentitySha256")
        val (productHash,_)=productBinding(record)
        if(tic==null||tic<=0||campaign.isBlank()||seedPair.isBlank()||a==null||b==null||products==null||
            productHash==null||inputHash!=hashText(record.optString("inputIdentity"))||b.isEmpty())
            return result.put("status","OUTER_SELECTED_AND_ADMITTED_PRODUCT_PREIMAGE_UNAVAILABLE").put("grids",JSONArray())
        val byKey=products.associateBy{it.optString("lane") to it.optString("filename")}
        fun group(lane:String,names:List<String>)=names.map { requireNotNull(byKey[lane to it]) }
        val aa=group("FITS_A",a);val bb=group("FITS_B",b)
        fun identities(rows:List<JSONObject>)=JSONArray(rows.map{p->JSONObject()
            .put("sector",exactInt(p.opt("sector"))).put("filename",p.optString("filename")).put("sha256",p.optString("sha256"))})
        val productScope=JSONObject().put("scope","SELECTED_AB_PRODUCTS_IN_EXECUTION_ORDER_V1")
            .put("tic",tic).put("campaign",campaign).put("seedPair",seedPair)
            .put("discoveryProducts",identities(aa)).put("validationProducts",identities(bb))
        val productScopeHash=canonicalEvidenceSha256(productScope)
        val initialA=aa.sumOf{requireNotNull(exactInt(it.opt("retainedCadences"))).toLong()}
        val initialB=bb.sumOf{requireNotNull(exactInt(it.opt("retainedCadences"))).toLong()}
        val lanes=arrayObjects(trace.optJSONArray("lanes"))
        val transitions=arrayObjects(trace.optJSONArray("transitions"))
        val traceValid=lanes!=null&&transitions!=null&&
            transitions.indices.all{i->exactLong(transitions[i].opt("ordinal"))==i+1L}&&
            lanes.map{exactInt(it.opt("pass")) to it.optString("lane")}.distinct().size==lanes.size
        fun lane(pass:Int,name:String)=lanes?.singleOrNull{exactInt(it.opt("pass"))==pass&&it.optString("lane")==name}
        fun passEvent(pass:Int,name:String,status:String)=transitions?.singleOrNull{
            exactInt(it.opt("pass"))==pass&&it.optString("lane")==name&&it.optString("status")==status}
        fun countFor(name:String)=exactLong(lane(0,name)?.optJSONObject("detail")?.opt("cadences"))
        val initialCountsMatched=traceValid&&countFor("PHOTOMETRY_A")==initialA&&countFor("PHOTOMETRY_B")==initialB
        // Each earlier accepted mask must prove a continued pass and both
        // residual counts; no bytes of the actual retained rows are recreated.
        val masks=JSONArray();val maskHashes=mutableMapOf(1 to canonicalEvidenceSha256(masks))
        val counts=mutableMapOf(1 to (initialA to initialB))
        val maxPass=grids.mapNotNull{gridCount(it,"pass")}.maxOrNull()?:0
        if(traceValid&&initialCountsMatched&&maxPass<=requireNotNull(lanes).size) {
            for(p in 1 until maxPass){
                val row=lane(p,"RESIDUAL_CONTINUATION")?:break
                val detail=row.optJSONObject("detail")?:break
                val mask=detail.optJSONObject("mask")?:break
                val bits=detail.optJSONObject("maskBits")?:break
                val continued=lane(p,"PASS_BRANCH_END")
                val event=passEvent(p,"RESIDUAL_CONTINUATION","MASK_DATA_POLICY_EVALUATED")?:break
                val end=passEvent(p,"PASS_BRANCH_END","RESIDUAL_CONTINUES")?:break
                val endDetail=continued?.optJSONObject("detail")?:break
                val compact=event.optJSONObject("compactDetail")?:break
                val prev=counts[p]?:break
                val nextA=exactLong(detail.opt("remainingA"))?:break
                val nextB=exactLong(detail.opt("remainingB"))?:break
                if(event.optString("detailCanonicalSha256V1")!=canonicalEvidenceSha256(detail)||
                    end.optString("detailCanonicalSha256V1")!=canonicalEvidenceSha256(endDetail)||
                    endDetail.optString("reason")!="RESIDUAL_MASK_POLICY_WITHIN"||
                    row.optString("status")!="MASK_DATA_POLICY_EVALUATED"||
                    continued?.optString("status")!="RESIDUAL_CONTINUES"||
                    detail.optString("gateA")!="WITHIN"||detail.optString("gateB")!="WITHIN"||
                    nextA !in 1L..prev.first||nextB !in 1L..prev.second||
                    exactLong(event.opt("ordinal"))!!>=exactLong(end.opt("ordinal"))!!||
                    listOf("gateA","gateB","remainingA","remainingB").any{!sameGridValue(detail.opt(it),compact.opt(it))})break
                val period=measured(mask,"periodDays")?:break
                val epoch=(mask.opt("epochBtjd") as? Number)?.toDouble()?.takeIf{it.isFinite()}?:break
                val duration=measured(mask,"durationHours")?:break
                if(period<=0||duration<=0||duration>=24*period)break
                val exactBits=JSONObject().put("tic",tic).put("periodBits",period.toRawBits().toString())
                    .put("epochBits",epoch.toRawBits().toString()).put("durationHoursBits",duration.toRawBits().toString())
                if(!sameGridValue(exactBits,bits))break
                masks.put(exactBits)
                maskHashes[p+1]=canonicalEvidenceSha256(masks)
                counts[p+1]=nextA to nextB
            }
        }
        fun cadenceDigestAvailable(p:JSONObject):Boolean {
            val provenance=p.optJSONObject("photometricProvenance")?:return false
            val c=provenance.optJSONObject("cadenceIdentityEvidence")?:return false
            val parsed=exactInt(c.opt("parserSurvivorCount"))?:return false
            val admitted=exactInt(c.opt("measuredAdmittedCount"))?:return false
            return c.optString("schema")=="HUNTER_CADENCE_IDENTITY_PRODUCER_DIGESTS_V1"&&
                c.optString("scope")=="PARSER_SURVIVORS_MEASURED_ROWS_AND_RETAINED_TIME_ORDER_NOT_RAW_FITS_ROW_MASK"&&
                c.opt("parserCadenceNumbersPresent") is Boolean && c.opt("measuredCadenceNumbersPresent") is Boolean&&
                parsed>=admitted&&admitted>0&&parsed-admitted==exactInt(provenance.opt("excludedErrorRows"))&&
                listOf("parserSurvivorOrderSha256","measuredAdmittedOrderSha256","retainedDetrendedTimeOrderSha256")
                    .all{c.optString(it).matches(identityPattern)}&&
                exactInt(c.opt("measuredAdmittedCount"))==exactInt(provenance.opt("admittedRowsBeforeDetrend"))&&
                exactInt(c.opt("retainedDetrendedCount"))==exactInt(p.opt("retainedCadences"))&&
                c.has("originalFitsRowOrdinalPreimage")&&c.isNull("originalFitsRowOrdinalPreimage")
        }
        val productCadenceDigestsAvailable=products.all(::cadenceDigestAvailable)
        val rows=JSONArray()
        var matched=0
        for(grid in grids){
            val pass=gridCount(grid,"pass")
            val scope=grid.optJSONObject("gridExecutionScope")
            val count=gridCount(grid,"requestedGridPoints")
            val wanted=pass?.let{counts[it]}
            val reasons=linkedSetOf<String>()
            if(scope==null||count==null||!validOrderScope(grid,count))reasons.add("MISSING_OR_INVALID_EXECUTION_SCOPE")
            if(scope==null||exactLong(scope.opt("tic"))!=tic||scope.optString("campaign")!=campaign||
                scope.optString("seedPair")!=seedPair||scope.optString("targetInputIdentitySha256")!=inputHash||
                scope.optString("selectedProductPlanSha256")!=productScopeHash)reasons.add("OUTER_PRODUCT_OR_TARGET_SCOPE_MISMATCH")
            if(!initialCountsMatched||wanted==null||pass==null||scope==null||
                scope.optString("appliedMaskSequenceSha256")!=maskHashes[pass]||
                exactLong(scope.opt("residualDiscoveryCadences"))!=wanted.first||
                exactLong(scope.opt("residualValidationCadences"))!=wanted.second)
                reasons.add("MASK_TRANSITION_OR_RESIDUAL_COUNT_PREIMAGE_UNAVAILABLE_OR_MISMATCH")
            val cadenceDigests=scope!=null&&listOf("residualDiscoveryCadenceOrderSha256","residualValidationCadenceOrderSha256")
                .all{scope.optString(it).matches(identityPattern)}&&
                scope.optString("residualCadencePreimageStatus")=="PRODUCER_ORDER_DIGESTS_ONLY_ORIGINAL_ROW_BYTES_UNAVAILABLE"
            if(reasons.isEmpty())matched++
            rows.put(JSONObject().put("pass",pass?:JSONObject.NULL).put("band",grid.optString("band"))
                .put("gridExecutionScopeSha256",grid.opt("gridExecutionScopeSha256")?:JSONObject.NULL)
                .put("status",if(reasons.isEmpty())"OUTER_METADATA_PREIMAGES_RECONSTRUCTED" else "METADATA_PREIMAGE_INCOMPLETE_OR_MISMATCH")
                .put("producerCadenceDigestStatus",if(cadenceDigests&&productCadenceDigestsAvailable)
                    "PRODUCER_DIGESTS_PRESENT_NOT_RAW_ROWS_VERIFIED" else "PRODUCER_CADENCE_DIGESTS_UNAVAILABLE_OR_LEGACY")
                .put("reasons",JSONArray(reasons.toList())))
        }
        val adaptiveOk=adaptive.optString("status") in setOf("NOT_APPLICABLE_FIXED_PLAN","ADAPTIVE_SELECTED_METADATA_ORDINAL_RECONSTRUCTED")
        return result.put("selectedProductPlanPreimageSha256",productScopeHash)
            .put("status",if(matched==grids.size&&adaptiveOk)"OUTER_METADATA_PREIMAGES_MATCHED_NOT_PHOTOMETRIC_PREIMAGE"
                else "OUTER_METADATA_PREIMAGES_PARTIAL_OR_MISMATCH")
            .put("matchedGridMetadataCount",matched).put("completedGridCount",grids.size).put("grids",rows)
    }

    private class SuppliedFitsReplayRejected(val reason:String):Exception(reason)

    /** Separate research verifier of supplied immutable originals. Uses the
     * actual file parser, measured-row filter, detrending/grouper, residual
     * mask functions and grid identity implementation. The admission checks
     * mirror HunterSurveyRunner.photometry for periodic 120-s products.
     * This is independent access to provided source bytes, NOT an independent
     * mathematical algorithm, a rerun of BLS, or proof of campaign selection.
     * It never changes the receipt, retains FITS, downloads, or promotes. */
    fun verifySuppliedFitsGridInput(record:JSONObject,supplied:Map<String,File>,
        engine:com.synthesis.engine.xilon.TessFitsLightCurveEngine,adaptivePlan:JSONObject?=null,
        checkActive:()->Unit={}):JSONObject {
        var verifiedProducts=0
        var verifiedGrids=0
        var verifiedMasks=0
        val result=JSONObject().put("scope","SUPPLIED_ORIGINAL_FITS_SAME_KOTLIN_SOURCE_REPLAY_NOT_INDEPENDENT_ALGORITHM")
            .put("recordedInputIdentityScope","RECEIPT_INPUT_IDENTITY_STRING_NOT_INDEPENDENT_ROSTER_OR_CATALOGUE_RECONSTRUCTION")
            .put("boundGridInputFields","BTJD_DETRENDED_FLUX_OPTIONAL_FLUX_ERROR_IN_EXACT_ORDER")
            .put("originalFitsRowOrdinalPreimage",JSONObject.NULL)
            .put("historicalRawFluxPreimage",JSONObject.NULL)
            .put("rankableStatistic",JSONObject.NULL).put("completeSearchFamilyMaximum",JSONObject.NULL)
            .put("calibrationEligible",false)
        fun finish(status:String,reason:String?=null)=result.put("status",status).put("reason",reason?:JSONObject.NULL)
            .put("verifiedOriginalProductCount",verifiedProducts).put("matchedGridInputCount",verifiedGrids)
            .put("replayedResidualMaskCount",verifiedMasks)
        fun reject(reason:String):Nothing=throw SuppliedFitsReplayRejected(reason)
        fun digest(channel:java.nio.channels.FileChannel):Pair<String,Long> {
            checkActive()
            val length=channel.size()
            val md=MessageDigest.getInstance("SHA-256")
            var offset=0L
            val block=java.nio.ByteBuffer.allocate(16_384)
            while(offset<length){
                checkActive()
                block.clear();block.limit(minOf(block.capacity().toLong(),length-offset).toInt())
                val n=channel.read(block,offset)
                if(n<=0)throw IOException("Supplied FITS read made no progress")
                md.update(block.array(),0,n);offset+=n
            }
            if(channel.size()!=length||channel.read(java.nio.ByteBuffer.allocate(1),length)!=-1)
                throw IOException("Supplied FITS changed during digest")
            return md.digest().joinToString(""){"%02x".format(it)} to offset
        }
        try {
            val tic=exactLong(record.opt("tic"))?.takeIf{it>0}?:reject("TARGET_IDENTITY_UNAVAILABLE")
            val campaign=HunterDiscoveryCampaign.entries.singleOrNull{it.name==record.optString("campaign")}
                ?:reject("CAMPAIGN_POLICY_UNAVAILABLE")
            if(campaign==HunterDiscoveryCampaign.SINGLE_DIP_REVIEW)reject("MONO_POLICY_NOT_COVERED")
            val native=campaign!=HunterDiscoveryCampaign.INDEX_ROSTER
            val trace=record.optJSONObject("analysisLaneTrace")?:reject("ANALYSIS_TRACE_UNAVAILABLE")
            val plan=record.optJSONObject("selectedPlan")?:reject("SELECTED_PLAN_UNAVAILABLE")
            val namesA=strings(plan.optJSONArray("discoveryFiles"))?:reject("SELECTED_PLAN_UNAVAILABLE")
            val namesB=strings(plan.optJSONArray("validationFiles"))?:reject("SELECTED_PLAN_UNAVAILABLE")
            val grids=arrayObjects(record.optJSONArray("completedGrids"))?.takeIf{it.isNotEmpty()}
                ?:reject("COMPLETED_GRID_SCOPE_UNAVAILABLE")
            val lanesAndPasses=grids.map{(gridCount(it,"pass")?:reject("GRID_PASS_UNAVAILABLE")) to it.optString("band")}
            val spectrumKeys=grids.map{it.optString("spectrumIdentitySha256")}
            if(lanesAndPasses.distinct().size!=grids.size||spectrumKeys.distinct().size!=grids.size||
                spectrumKeys.any{!it.matches(identityPattern)})reject("DUPLICATE_OR_INVALID_GRID_INPUT_IDENTITY")
            if(supplied.keys!=(namesA+namesB).toSet())reject("SUPPLIED_PRODUCT_SET_MISMATCH")
            val metadata=gridInputMetadataPreimage(record,trace,adaptivePlan)
            val adaptiveStatus=metadata.optJSONObject("adaptiveMetadataPreimage")?.optString("status").orEmpty()
            result.put("outerMetadataReplayStatus",metadata.optString("status"))
                .put("adaptiveMetadataReplayStatus",adaptiveStatus)
            // Missing outer metadata is explicitly partial; a supplied
            // contradictory/invalid plan must not acquire a matched status.
            if(adaptiveStatus !in setOf("NOT_APPLICABLE_FIXED_PLAN","ADAPTIVE_SELECTED_METADATA_ORDINAL_RECONSTRUCTED",
                "ADAPTIVE_METADATA_PREIMAGE_UNAVAILABLE","ADAPTIVE_FILENAME_PREIMAGE_NOT_RETAINED",
                "ADAPTIVE_SELECTED_ORDINAL_UNAVAILABLE"))reject("OUTER_ADAPTIVE_METADATA_CONTRADICTION")
            if(metadata.optInt("matchedGridMetadataCount",-1)!=grids.size||
                productBinding(record).first==null)reject("OUTER_PRODUCT_MASK_OR_GRID_METADATA_MISMATCH")
            if(grids.any{!recordedOrderedGrid(it)})reject("ORDERED_GRID_RECEIPT_UNAVAILABLE")
            val products=arrayObjects(record.optJSONArray("verifiedProducts"))?:reject("ADMITTED_PRODUCT_SCOPE_UNAVAILABLE")
            val rowsByKey=products.associateBy{it.optString("lane") to it.optString("filename")}
            fun checkProduct(name:String,lane:String):List<com.synthesis.engine.xilon.RawFitsCadence>{
                checkActive()
                val product=rowsByKey[lane to name]?:reject("SELECTED_ADMITTED_PRODUCT_MISMATCH")
                val provenance=product.optJSONObject("photometricProvenance")?:reject("PHOTOMETRIC_PROVENANCE_UNAVAILABLE")
                if(provenance.optString("requestedArchiveProductUrl").isBlank())
                    reject("PHOTOMETRIC_PROVENANCE_UNAVAILABLE")
                val sector=exactInt(product.opt("sector"))?:reject("PRODUCT_SECTOR_UNAVAILABLE")
                val file=supplied[name]?:reject("SUPPLIED_PRODUCT_SET_MISMATCH")
                if(!Files.isRegularFile(file.toPath(),LinkOption.NOFOLLOW_LINKS))reject("SUPPLIED_ORIGINAL_NOT_REGULAR_FILE")
                // Same NOFOLLOW descriptor for both exact digests and actual
                // parser; no path reopen or second potentially different source.
                val original=java.nio.channels.FileChannel.open(file.toPath(),java.nio.file.StandardOpenOption.READ,
                    LinkOption.NOFOLLOW_LINKS).use{channel->
                    val expectedBytes=exactLong(product.opt("downloadBytes"))?:reject("SUPPLIED_ORIGINAL_LENGTH_UNAVAILABLE")
                    if(expectedBytes !in 1L..Int.MAX_VALUE.toLong()||channel.size()!=expectedBytes)
                        reject("SUPPLIED_ORIGINAL_SHA_OR_LENGTH_MISMATCH")
                    val before=digest(channel)
                    if(before.first!=product.optString("sha256")||
                        before.second!=expectedBytes)reject("SUPPLIED_ORIGINAL_SHA_OR_LENGTH_MISMATCH")
                    val parsed=engine.parseTessFitsLightCurve(channel,checkActive)?:reject("SUPPLIED_FITS_PARSE_OR_INTEGRITY_REJECTED")
                    if(digest(channel)!=before)reject("SUPPLIED_ORIGINAL_CHANGED_DURING_REPLAY")
                    parsed
                }
                val table=original.measuredRows()?:reject("MEASURED_PHOTOMETRY_UNAVAILABLE")
                val excluded=original.times.size-table.times.size
                if(excluded<0||(excluded>0&&!native)||
                    table.sector!=sector||table.headerTicId?.trim()?.toLongOrNull()!=tic||
                    table.fluxColumnName!="PDCSAP_FLUX"||table.qualityFlagStatus!="FILTERED_QUALITY_ZERO"||
                    table.fluxUnit==null||!matchesTessCadence(table.nativeCadenceSeconds,120)||table.times.size !in 1200..50_000||
                    table.fluxErrors==null||!table.fluxErrors.all{it.isFinite()&&it>0.0})
                    reject("SUPPLIED_PHOTOMETRY_ADMISSION_REJECTED")
                val points=engine.detrendLightCurve(table.times,table.fluxes,table.fluxErrors,
                    preserveNativeSampling=native,hunterGroupedTrend=native,checkActive=checkActive)
                if(points.size<200||(!native&&points.size>3800)||points.first().btjd>=points.last().btjd||
                    points.any{!it.btjd.isFinite()||!it.rawFlux.isFinite()||!it.detrendedFlux.isFinite()})
                    reject("SUPPLIED_DETRENDED_ROWS_INVALID")
                if(exactInt(product.opt("fitsTableRows"))!=table.totalRows||
                    exactInt(product.opt("rawCadences"))!=table.times.size||
                    exactInt(product.opt("retainedCadences"))!=points.size)reject("SUPPLIED_PRODUCT_ROW_COUNTS_MISMATCH")
                val expected=JSONObject().put("requestedArchiveMission","TESS")
                    .put("fitsMissionIdentityStatus",original.missionIdentityStatus)
                    .put("missionCalibrationScope","TESS_ONLY_NOT_CROSS_MISSION_CALIBRATED")
                    .put("headerNominalCadenceSeconds",table.nativeCadenceSeconds?:JSONObject.NULL)
                    .put("fluxColumn",table.fluxColumnName).put("fluxUnit",table.fluxUnit?.name?:JSONObject.NULL)
                    .put("timeScaleHeader",table.timeScaleHeader).put("qualityPolicy",table.qualityFlagStatus)
                    .put("originalFluxUncertaintyStatus",original.fluxUncertaintyStatus)
                    .put("admittedFluxUncertaintyStatus",table.fluxUncertaintyStatus)
                    .put("excludedErrorRows",excluded).put("admittedRowsBeforeDetrend",table.times.size)
                    .put("retainedRowsAfterDetrend",points.size)
                    .put("samplingPolicy",if(native)"NATIVE_TIMESTAMPS" else "LEGACY_TIME_GROUPED")
                    .put("trendPolicy",if(native)"NATIVE_GROUPED_MEDIAN_TREND_WHEN_OVER_3600_V1" else "LEGACY_GROUPED_MEDIAN_V1")
                if(expected.keys().asSequence().any{k->!provenance.has(k)||!sameGridValue(expected.opt(k),provenance.opt(k))})
                    reject("SUPPLIED_PHOTOMETRIC_PROVENANCE_MISMATCH")
                val order=provenance.optJSONObject("cadenceIdentityEvidence")?:reject("ORIGINAL_CADENCE_IDENTITY_UNAVAILABLE")
                val actualOrder=JSONObject().put("schema","HUNTER_CADENCE_IDENTITY_PRODUCER_DIGESTS_V1")
                    .put("scope","PARSER_SURVIVORS_MEASURED_ROWS_AND_RETAINED_TIME_ORDER_NOT_RAW_FITS_ROW_MASK")
                    .put("parserSurvivorCount",original.times.size)
                    .put("parserCadenceNumbersPresent",original.cadenceNumbers!=null)
                    .put("parserSurvivorOrderSha256",cadenceOrderSha256(original.times,original.cadenceNumbers,checkActive))
                    .put("measuredAdmittedCount",table.times.size)
                    .put("measuredCadenceNumbersPresent",table.cadenceNumbers!=null)
                    .put("measuredAdmittedOrderSha256",cadenceOrderSha256(table.times,table.cadenceNumbers,checkActive))
                    .put("retainedDetrendedCount",points.size)
                    .put("retainedDetrendedTimeOrderSha256",cadenceOrderSha256(points,checkActive))
                    .put("originalFitsRowOrdinalPreimage",JSONObject.NULL)
                if(actualOrder.keys().asSequence().any{k->!order.has(k)||!sameGridValue(actualOrder.opt(k),order.opt(k))})
                    reject("SUPPLIED_CADENCE_ORDER_PREIMAGE_MISMATCH")
                verifiedProducts++
                return points
            }
            fun group(names:List<String>,lane:String):List<com.synthesis.engine.xilon.RawFitsCadence>{
                val combined=ArrayList<com.synthesis.engine.xilon.RawFitsCadence>()
                for(name in names){
                    val points=checkProduct(name,lane)
                    if(combined.isNotEmpty()&&combined.last().btjd>=points.first().btjd)
                        reject("SUPPLIED_GROUP_OBSERVATIONS_OVERLAP")
                    // Rows themselves already exist; reserve for old/new
                    // reference arrays when adding to the aggregate. Use
                    // the existing parser heap policy, not a row-count cap.
                    checkActive()
                    engine.requireSuppliedReplayHeap(16L*(combined.size.toLong()+points.size))
                    combined.addAll(points)
                    checkActive()
                }
                return combined
            }
            val originalA=group(namesA,"FITS_A");val originalB=group(namesB,"FITS_B")
            if(originalA.isEmpty()||originalB.isEmpty()||originalB.first().btjd<=originalA.last().btjd)
                reject("SUPPLIED_GROUP_OBSERVATIONS_OVERLAP")
            val aHashes=namesA.map{rowsByKey["FITS_A" to it]!!.optString("sha256")}
            val bHashes=namesB.map{rowsByKey["FITS_B" to it]!!.optString("sha256")}
            val input=record.optString("inputIdentity").takeIf{it.isNotBlank()}?:reject("RECORDED_INPUT_IDENTITY_UNAVAILABLE")
            val identityInput=listOf(input,tic,aHashes.joinToString(","),bHashes.joinToString(",")).joinToString(":")
            var a:List<com.synthesis.engine.xilon.RawFitsCadence> = originalA
            var b:List<com.synthesis.engine.xilon.RawFitsCadence> = originalB
            val masks=mutableListOf<com.synthesis.engine.xilon.HunterEphemeris>()
            val lanes=arrayObjects(trace.optJSONArray("lanes"))?:reject("MASK_TRACE_UNAVAILABLE")
            val maxPass=grids.map{gridCount(it,"pass")?:reject("GRID_PASS_UNAVAILABLE")}.maxOrNull()!!
            if(maxPass !in 1..lanes.size)reject("GRID_PASS_TRACE_MISMATCH")
            for(pass in 1..maxPass){
                checkActive()
                val spanA=a.last().btjd-a.first().btjd
                val spanB=b.last().btjd-b.first().btjd
                val standard=com.synthesis.engine.xilon.HunterResiduals.periodWindow(spanA,spanB,pass)
                    ?:reject("REPLAY_STANDARD_WINDOW_UNAVAILABLE")
                for(grid in grids.filter{gridCount(it,"pass")==pass}){
                    checkActive()
                    val band=grid.optString("band")
                    val resolution=if(band=="DENSE_PHASE_REVIEW_ONLY")com.synthesis.engine.xilon.HunterBlsResolution.HALF_CELL_REVIEW
                        else com.synthesis.engine.xilon.HunterBlsResolution.STANDARD
                    val window=when(band){
                        "STANDARD"->standard
                        "SHORT_REVIEW_ONLY"->if(native)com.synthesis.engine.xilon.HunterResiduals.periodWindow(spanA,spanB,pass,true) else null
                        "ULTRA_REVIEW_ONLY"->if(native)com.synthesis.engine.xilon.HunterResiduals.ultraWindow(spanA,spanB,pass) else null
                        "DENSE_PHASE_REVIEW_ONLY"->if(native&&pass==1)com.synthesis.engine.xilon.HunterResiduals.halfCellReviewWindow(standard,spanA) else null
                        else->null
                    }?:reject("REPLAY_GRID_WINDOW_POLICY_MISMATCH")
                    if(gridCount(grid,"requestedGridPoints")!=window.gridPoints||
                        measured(grid,"minimumDays")?.toRawBits()!=window.minimum.toRawBits()||
                        measured(grid,"maximumDays")?.toRawBits()!=window.maximum.toRawBits()||
                        gridCount(grid,"phaseBins")!=resolution.phaseBins||gridCount(grid,"maxWidthBins")!=resolution.maxWidthBins||
                        grid.optString("algorithmRevision")!=(if(resolution==com.synthesis.engine.xilon.HunterBlsResolution.STANDARD)
                            "SINTESYS_BLS_256_PHASE_V1" else "SINTESYS_BLS_512_PHASE_HALF_CELL_V1"))
                        reject("REPLAY_GRID_WINDOW_OR_RESOLUTION_MISMATCH")
                    // Historical omissions stay unknown; a present value must
                    // exactly match the actual replayed spans/window/work.
                    fun declaredDouble(name:String,value:Double)=!grid.has(name)||
                        (grid.opt(name) as? Number)?.toDouble()?.toRawBits()==value.toRawBits()
                    if(!declaredDouble("discoverySpanDays",spanA)||!declaredDouble("validationSpanDays",spanB)||
                        !declaredDouble("gridDriftDays",window.gridDriftDays)||
                        !declaredDouble("requiredGridPoints",window.requiredGridPoints)||
                        grid.has("requestedWork")&&exactLong(grid.opt("requestedWork"))!=window.gridWork(a.size,resolution))
                        reject("REPLAY_GRID_SPAN_REQUIRED_POINTS_OR_WORK_MISMATCH")
                    val scope=grid.optJSONObject("gridExecutionScope")?:reject("GRID_EXECUTION_SCOPE_UNAVAILABLE")
                    val key=com.synthesis.engine.xilon.HunterBlsCheckpoint.identity(identityInput,pass,
                        window.minimum,window.maximum,window.gridPoints,a,resolution,checkActive)
                    val keyHex=key.joinToString(""){"%02x".format(it)}
                    if(keyHex!=grid.optString("spectrumIdentitySha256")||
                        keyHex!=scope.optString("discoveryGridInputSha256"))
                        reject("REPLAY_DISCOVERY_GRID_INPUT_IDENTITY_MISMATCH")
                    // The worker deliberately uses STANDARD identity encoding
                    // for the fixed B residual series even with dense A review.
                    val bKey=com.synthesis.engine.xilon.HunterBlsCheckpoint.identity("HUNTER_FIXED_RANK_B_V1:"+keyHex,
                        pass,window.minimum,window.maximum,window.gridPoints,b,checkActive=checkActive)
                    val bHash=MessageDigest.getInstance("SHA-256").digest(bKey).joinToString(""){"%02x".format(it)}
                    if(bHash!=scope.optString("validationSeriesIdentitySha256")||
                        cadenceOrderSha256(a,checkActive)!=scope.optString("residualDiscoveryCadenceOrderSha256")||
                        cadenceOrderSha256(b,checkActive)!=scope.optString("residualValidationCadenceOrderSha256")||
                        exactInt(scope.opt("residualDiscoveryCadences"))!=a.size||
                        exactInt(scope.opt("residualValidationCadences"))!=b.size)
                        reject("REPLAY_VALIDATION_OR_RESIDUAL_CADENCE_IDENTITY_MISMATCH")
                    val hasWeights=a.all{it.fluxError!=null&&it.fluxError.isFinite()&&it.fluxError>0.0}
                    if(grid.optString("weightingMode")!=(if(hasWeights)"WEIGHTED_FLUX_ERR" else "UNWEIGHTED_NO_FLUX_ERR"))
                        reject("REPLAY_WEIGHTING_MODE_MISMATCH")
                    if(hasWeights){
                        var sum=0.0
                        for(row in a){val error=checkNotNull(row.fluxError);val weight=1.0/(error*error)
                            if(!weight.isFinite()||weight<=0.0)reject("REPLAY_WEIGHTING_NUMERIC_INVALID")
                            sum+=weight
                        }
                        if(!sum.isFinite()||sum<=0.0)reject("REPLAY_WEIGHTING_NUMERIC_INVALID")
                    }
                    verifiedGrids++
                }
                if(pass<maxPass){
                    val detail=lanes.singleOrNull{exactInt(it.opt("pass"))==pass&&it.optString("lane")=="RESIDUAL_CONTINUATION"}
                        ?.optJSONObject("detail")?:reject("REPLAY_RESIDUAL_MASK_UNAVAILABLE")
                    val mask=detail.optJSONObject("mask")?:reject("REPLAY_RESIDUAL_MASK_UNAVAILABLE")
                    val period=measured(mask,"periodDays")?:reject("REPLAY_RESIDUAL_MASK_INVALID")
                    val epoch=(mask.opt("epochBtjd") as? Number)?.toDouble()?.takeIf{it.isFinite()}
                        ?:reject("REPLAY_RESIDUAL_MASK_INVALID")
                    val duration=measured(mask,"durationHours")?:reject("REPLAY_RESIDUAL_MASK_INVALID")
                    if(period<=0||duration<=0||duration>=24*period)reject("REPLAY_RESIDUAL_MASK_INVALID")
                    masks.add(com.synthesis.engine.xilon.HunterEphemeris(tic,period,epoch,duration))
                    checkActive()
                    engine.requireSuppliedReplayHeap(16L*(originalA.size.toLong()+originalB.size))
                    val nextA=com.synthesis.engine.xilon.HunterResiduals.apply(originalA,masks,checkActive)
                    val nextB=com.synthesis.engine.xilon.HunterResiduals.apply(originalB,masks,checkActive)
                    checkActive()
                    val gateA=com.synthesis.engine.xilon.HunterResiduals.residualGate(nextA,a,originalA.size)
                    val gateB=com.synthesis.engine.xilon.HunterResiduals.residualGate(nextB,b,originalB.size)
                    if(gateA!=com.synthesis.engine.xilon.HunterResiduals.ResidualGate.WITHIN||
                        gateB!=com.synthesis.engine.xilon.HunterResiduals.ResidualGate.WITHIN||
                        gateA.name!=detail.optString("gateA")||gateB.name!=detail.optString("gateB")||
                        nextA.size!=exactInt(detail.opt("remainingA"))||nextB.size!=exactInt(detail.opt("remainingB")))
                        reject("REPLAY_RESIDUAL_MASK_DATA_POLICY_MISMATCH")
                    a=nextA;b=nextB;verifiedMasks++
                }
            }
            checkActive()
            if(verifiedGrids!=grids.size)reject("REPLAY_COMPLETED_GRID_ROSTER_MISMATCH")
            return finish("SUPPLIED_FITS_GRID_INPUTS_MATCHED_SCOPED_PARTIAL",
                "OUTER_ROSTER_ORIGINAL_ROW_ORDINALS_HISTORICAL_RAW_FLUX_AND_SCORE_SEARCH_NOT_INDEPENDENTLY_RECONSTRUCTED")
        }catch(e:SuppliedFitsReplayRejected){
            return finish("SUPPLIED_FITS_GRID_INPUT_REPLAY_UNRESOLVED",e.reason)
        }catch(_:IOException){
            return finish("SUPPLIED_FITS_GRID_INPUT_REPLAY_UNRESOLVED","SOURCE_READ_OR_RESOURCE_UNAVAILABLE")
        }catch(_:IllegalArgumentException){
            return finish("SUPPLIED_FITS_GRID_INPUT_REPLAY_UNRESOLVED","INVALID_RECEIPT_OR_NUMERIC_PREIMAGE")
        }
    }

    /** Re-verify the content-addressed review bytes, then compare their
     * target/source scope and exact product hashes with this attempt. The
     * retained review may itself be incomplete or unscored. Large records
     * remain preserved, but are explicitly unavailable to this parser.
     */
    private const val PREHISTORY_PROOF_SCHEMA="SINTESYS_HUNTER_PREHISTORY_CANDIDATE_V1"
    /** Archive the exact candidate bytes before history mutation/dedup. The
     * surrounding evidence record is separate from candidate history, not a
     * second candidate or an assertion of astrophysical confirmation. */
    fun prehistoryCandidateEvidence(tic:Long,campaign:String,seedPair:String,input:String,
        revision:String,writer:JSONObject,pass:Int,rawCandidate:String,alertEligible:Boolean,
        discovery:JSONArray,validation:JSONArray):JSONObject =
        JSONObject().put("schema",PREHISTORY_PROOF_SCHEMA).put("tic",tic).put("campaign",campaign)
            .put("seedPair",seedPair).put("inputIdentity",input).put("inputIdentitySha256",hashText(input))
            .put("analysisRevision",revision).put("receiptWriterBuild",writer)
            .put("reviewLane","PREHISTORY_CANDIDATE_RAW").put("reviewPass",pass)
            .put("discoveryProducts",discovery).put("validationProducts",validation)
            .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED").put("fppStatus","UNAVAILABLE_NOT_ESTIMATED")
            .put("nfppStatus","UNAVAILABLE_NOT_ESTIMATED")
            .put("diagnostic",JSONObject().put("scope","PREHISTORY_CANDIDATE_EVIDENCE_NOT_CALIBRATION")
                .put("status","CANDIDATE_RETURNED").put("candidateRawJson",rawCandidate)
                .put("candidateBytesSha256",hashText(rawCandidate)).put("alertEligible",alertEligible))

    /** Re-parse and hash the nested original bytes, compare target, signal,
     * product groups, actual classification and locally recorded raw review.
     * This checks immutable receipt identity; physical FITS and external
     * provider bytes still require separately authorized independent checks. */
    private fun prehistorySummary(review:JSONObject):JSONObject? {
        if(review.optString("schema")!=PREHISTORY_PROOF_SCHEMA||
            review.optString("reviewLane")!="PREHISTORY_CANDIDATE_RAW"||
            review.optLong("tic")<=0||review.optString("campaign").isBlank()||
            review.optString("seedPair").isBlank()||review.optString("analysisRevision").isBlank()||
            review.optString("inputIdentitySha256")!=hashText(review.optString("inputIdentity")))return null
        val d=review.optJSONObject("diagnostic")?:return null
        if(d.optString("scope")!="PREHISTORY_CANDIDATE_EVIDENCE_NOT_CALIBRATION"||
            d.optString("status")!="CANDIDATE_RETURNED")return null
        val raw=d.opt("candidateRawJson") as? String?:return null
        val digest=hashText(raw)
        if(d.optString("candidateBytesSha256")!=digest)return null
        val row=try{JSONObject(raw)}catch(_:org.json.JSONException){return null}
        fun probabilityScope(value:Any?):Boolean = when(value){
            is JSONObject -> value.keys().asSequence().all { key->
                val name=key.filterNot{it=='_'||it=='-'}.lowercase(java.util.Locale.ROOT)
                val v=value.opt(key)
                when(name){
                    "fapstatus","fppstatus","nfppstatus" -> v=="UNAVAILABLE_NOT_ESTIMATED"
                    "fap","fpp","nfpp","falsealarmprobability","falsepositiveprobability","nearbyfalsepositiveprobability" ->
                        v==JSONObject.NULL||v=="UNAVAILABLE_NOT_ESTIMATED"
                    else -> probabilityScope(v)
                }
            }
            is JSONArray -> (0 until value.length()).all{probabilityScope(value.opt(it))}
            else -> true
        }
        if(!probabilityScope(row))return null
        val pass=exactInt(review.opt("reviewPass"))?:return null
        if(pass<1||exactInt(row.opt("searchPass"))!=pass||row.optLong("tic")!=review.optLong("tic")||
            row.optString("campaign")!=review.optString("campaign")||
            row.optString("measurement")!="BLIND_BLS_A_HELDOUT_FIXED_EPHEMERIS_B"||
            listOf("fapStatus","fppStatus","nfppStatus").any{row.optString(it)!="UNAVAILABLE_NOT_ESTIMATED"||
                review.optString(it)!="UNAVAILABLE_NOT_ESTIMATED"})return null
        fun products(value:JSONArray?):List<Triple<String,String,Int>>? {
            val rows=arrayObjects(value)?:return null
            return rows.map{
                val name=it.optString("filename");val sha=it.optString("sha256")
                val sector=exactInt(it.opt("sector"))?:return null
                if(name.isBlank()||!sha.matches(identityPattern)||sector<=0)return null
                Triple(name,sha,sector)
            }.takeIf{it.isNotEmpty()&&it.distinct().size==it.size}
        }
        for(lane in listOf("discoveryProducts","validationProducts")){
            val expected=products(review.optJSONArray(lane))?:return null
            if(expected!=products(row.optJSONArray(lane)))return null
        }
        val disposition=row.optString("catalogDisposition")
        val eligible=disposition in setOf("KNOWN_UNCONFIRMED","CATALOGUED_HOST","NO_CATALOG_MATCH")
        if(disposition !in setOf("KNOWN_UNCONFIRMED","CATALOGUED_HOST","NO_CATALOG_MATCH","ARCHIVE_REDETECTED",
                "TCE_REDETECTED","HARMONIC_REVIEW","CATALOG_EVENT_UNRESOLVED")||d.opt("alertEligible")!=eligible)return null
        val orbit=orbitalSignature(JSONObject().put("periodDays",row.opt("period"))
            .put("epochBtjd",row.opt("epoch")).put("durationHours",row.opt("duration")))?:return null
        val spatial=row.optJSONObject("pixelAndExternalVetting")?:return null
        val catalog=row.optJSONObject("catalogCoverage")?:return null
        val field=spatial.optJSONObject("field")?:return null
        val geometry=JSONObject().put("orbitSignature",orbit).put("period",row.opt("period"))
            .put("epoch",row.opt("epoch")).put("duration",row.opt("duration"))
        val catalogSummary=JSONObject()
        for(key in listOf("toi","confirmed","exoMastTce","exofopCtoiCount","exofopCtoiStatus"))
            catalogSummary.put(key,catalog.opt(key)?:JSONObject.NULL)
        val pixels=arrayObjects(spatial.optJSONArray("pixels"))?:return null
        // The real field producer has three explicit unavailable outcomes.
        // Retaining that raw receipt is not a successful provider check.
        val fieldStatus=field.optString("status")
        val unavailableField=fieldStatus in setOf("TIC_COORDINATES_UNAVAILABLE",
            "TIMEOUT_NOT_A_NEGATIVE_CATALOG_CHECK","UNAVAILABLE_NOT_A_NEGATIVE_CATALOG_CHECK")
        val fields=when {
            unavailableField -> {
                if(field.has("catalogs")&&!field.isNull("catalogs"))return null
                null
            }
            fieldStatus=="POSITIONAL_SCREENING_ONLY" ->
                arrayObjects(field.optJSONArray("catalogs"))?:return null
            else -> return null
        }
        return JSONObject().put("candidateBytesSha256",digest).put("catalogDisposition",disposition)
            .put("alertEligible",eligible).put("geometry",geometry).put("B_supported",row.opt("B_supported"))
            .put("B_covered",row.opt("B_covered")).put("catalogCoverage",catalogSummary)
            .put("spatialIdentitySha256",spatial.opt("identitySha256")).put("spatialStatus",spatial.opt("status"))
            .put("fieldStatus",fieldStatus).put("fieldCrowdingStatus",field.opt("crowdingStatus")?:JSONObject.NULL)
            .put("fieldGaiaRosterSha256",field.opt("gaiaRosterSha256")?:JSONObject.NULL)
            .put("pixelStatusReceipts",JSONArray(pixels.map{p->JSONObject().put("sector",p.opt("sector"))
                .put("status",p.opt("status")).put("pairedLightCurveSha256",p.opt("pairedLightCurveSha256"))
                .put("targetPixelSha256",p.opt("targetPixelSha256"))}))
            .put("fieldCatalogs",fields?.let{JSONArray(it.map{f->JSONObject().put("catalog",f.opt("catalog"))
                .put("status",f.opt("status")).put("providerScopeReachedEnd",f.opt("providerScopeReachedEnd"))})}?:JSONObject.NULL)
    }
    fun validPrehistoryCandidateEvidenceForExport(review:JSONObject):Boolean = prehistorySummary(review)!=null

    /** Reconstruct the actually returned selected-rank roster from linked raw
     * review receipts and their sealed A payloads. This checks exact selected
     * period ordinals and custody links, not that the ranking algorithm is
     * scientifically optimal or that unvisited ranks were evaluated. */
    fun selectedRankPreimage(grid:JSONObject,rankRows:JSONArray?,evidence:JSONObject?,native:Boolean,
        reason:String?=null,checkActive:()->Unit={}):JSONObject {
        val lane=if(native)"ASTROPY_FIXED_LOGLIKELIHOOD_V1" else "KOTLIN_FIXED_SIGNAL_RESIDUE_V1"
        val prefix=if(native)"native" else "alternate"
        fun result(status:String)=JSONObject().put("scope","RETURNED_SELECTED_A_RANK_ROSTER_NOT_FULL_ALGORITHM_REPLAY")
            .put("lane",lane).put("status",status).put("rawPhotometryPreimageVerified",false)
        val roster=grid.optJSONObject("selectedRankRoster")?:return result("SELECTED_RANK_ROSTER_NOT_RETAINED")
        val expected=exactInt(roster.opt(prefix+"RequestedRanks"))
            ?:return result("SELECTED_RANK_ROSTER_INVALID")
        val expectedHash=roster.optString(prefix+"OrderedPeriodBitsSha256")
        if(roster.optString("scope")!="A_NOMINATIONS_ONLY_NOT_EXECUTION_OR_INDEPENDENT_SEARCH"||
            expected<0||!expectedHash.matches(identityPattern))
            return result("SELECTED_RANK_ROSTER_INVALID")
        val rows=rankRows?:return result("SELECTED_RANK_RECEIPTS_UNAVAILABLE_OR_NOT_RUN")
        val summary=evidence?:return result("SELECTED_RANK_SCORE_LINK_UNAVAILABLE")
        val scope=grid.optJSONObject("gridExecutionScope")?:return result("SELECTED_RANK_ORIGIN_SCOPE_UNAVAILABLE")
        val proof=grid.optJSONObject("orderedScoreReadback")?:return result("SELECTED_RANK_ORIGIN_ORDER_UNAVAILABLE")
        if(!recordedOrderedGrid(grid))return result("SELECTED_RANK_ORIGIN_ORDER_RECEIPT_INVALID")
        val journal=summary.optString("rankJournalIdentitySha256")
        if(rows.length()!=expected||summary.optString("lane")!=lane||
            summary.optString("scope")!="SELECTED_A_RANKS_ONLY_NOT_FULL_SEARCH_FAMILY"||
            summary.opt("calibrationEligible")!=false||!summary.has("completeSearchFamilyMaximum")||
            !summary.isNull("completeSearchFamilyMaximum")||
            exactInt(summary.opt("retainedASealsInReturnedRanks"))!=expected||
            exactInt(summary.opt("requestedRanks"))!=expected||exactInt(summary.opt("returnedRanks"))!=expected||
            summary.optString("orderedRequestedPeriodBitsSha256")!=expectedHash||
            summary.optString("originGridInputSha256")!=grid.optString("spectrumIdentitySha256")||
            summary.optString("originGridExecutionScopeSha256")!=grid.optString("gridExecutionScopeSha256")||
            summary.optString("originGridOrdinalScoreSha256")!=proof.optString("ordinalScoreSha256")||
            summary.optString("validationSeriesIdentitySha256")!=scope.optString("validationSeriesIdentitySha256")||
            !journal.matches(identityPattern))
            return result("SELECTED_RANK_RECEIPT_SCOPE_OR_COUNT_MISMATCH")
        // The raw review reader already has a bounded JSON record; no new
        // array of period or seal payloads is materialized here.
        val md=MessageDigest.getInstance("SHA-256")
        val ordinalMd=MessageDigest.getInstance("SHA-256")
        ordinalMd.update("HUNTER_SELECTED_RANK_GRID_ORDINALS_V1\n".toByteArray(Charsets.UTF_8))
        ordinalMd.update(grid.optString("spectrumIdentitySha256").toByteArray(Charsets.US_ASCII))
        val gridSize=gridCount(grid,"requestedGridPoints")?:return result("SELECTED_RANK_ORIGIN_GRID_UNAVAILABLE")
        val minimum=measured(grid,"minimumDays")?:return result("SELECTED_RANK_ORIGIN_GRID_UNAVAILABLE")
        val maximum=measured(grid,"maximumDays")?:return result("SELECTED_RANK_ORIGIN_GRID_UNAVAILABLE")
        if(gridSize<2||minimum<=0||maximum<=minimum)return result("SELECTED_RANK_ORIGIN_GRID_UNAVAILABLE")
        // Identical descending logarithmic ordinal map as scanBoxLeastSquares;
        // exact binary lookup, not a rescan or a phase/period adjustment.
        val step=(kotlin.math.ln(maximum)-kotlin.math.ln(minimum))/(gridSize-1)
        fun periodAt(index:Int)=when(index){
            0->maximum
            gridSize-1->minimum
            else->maximum*kotlin.math.exp(-index*step)
        }
        fun uniqueOrdinal(period:Double):Int? {
            var low=0;var high=gridSize-1
            while(low<=high){
                val mid=low+(high-low)/2
                val candidate=periodAt(mid)
                if(candidate.toRawBits()==period.toRawBits()){
                    if(mid>0&&periodAt(mid-1).toRawBits()==period.toRawBits()||
                        mid+1<gridSize&&periodAt(mid+1).toRawBits()==period.toRawBits())return null
                    return mid
                }
                if(candidate>period)low=mid+1 else high=mid-1
            }
            return null
        }
        val ordinalWord=java.nio.ByteBuffer.allocate(12)
        val seen=hashSetOf<Long>()
        for(i in 0 until rows.length()){
            if((i and 255)==0)checkActive()
            val row=rows.optJSONObject(i)?:return result("SELECTED_RANK_RECEIPT_INVALID")
            val period=(row.opt("trialPeriodDays") as? Number)?.toDouble()?.takeIf{it.isFinite()&&it>0}
                ?:return result("SELECTED_RANK_PERIOD_INVALID")
            val bits=period.toRawBits()
            if(exactInt(row.opt("rank"))!=i+1||!seen.add(bits)||
                row.optString("rankJournalIdentitySha256")!=journal)
                return result("SELECTED_RANK_ORDINAL_OR_IDENTITY_MISMATCH")
            if(i>0)md.update(10.toByte())
            md.update(bits.toString().toByteArray(Charsets.UTF_8))
            val ordinal=uniqueOrdinal(period)?:return result("SELECTED_RANK_PERIOD_NOT_UNIQUE_OR_NOT_ON_EXECUTED_GRID")
            ordinalWord.clear();ordinalWord.putInt(ordinal).putLong(bits)
            ordinalMd.update(ordinalWord.array())
            val payload=row.opt("aSealPayload") as? String?:return result("SELECTED_RANK_A_SEAL_UNAVAILABLE")
            if(row.optString("aSealSha256")!=hashText(payload))return result("SELECTED_RANK_A_SEAL_DIGEST_MISMATCH")
            val wrapper=try{JSONObject(payload)}catch(_:org.json.JSONException){return result("SELECTED_RANK_A_SEAL_INVALID")}
            val declared=wrapper.optJSONObject("row")?:return result("SELECTED_RANK_A_SEAL_INVALID")
            if(wrapper.optString("revision")!="HUNTER_A_SEALED_REVIEW_V3"||
                wrapper.optString("identity")!=journal||wrapper.optString("stage")!="A"||
                exactInt(wrapper.opt("rank"))!=i+1||wrapper.opt("periodBits")!=bits.toString()||
                !validSealedDiscoveryRank(declared,lane,period)||
                !sameGridValue(declared,row.optJSONObject("discoveryScore")))
                return result("SELECTED_RANK_A_SEAL_SCOPE_MISMATCH")
        }
        checkActive()
        val actual=md.digest().joinToString(""){"%02x".format(it)}
        if(actual!=expectedHash)return result("SELECTED_RANK_ORDERED_PREIMAGE_MISMATCH")
        val rankReason=if(native)"ASTROPY_NATIVE_REVIEW" else reason?.takeIf{it.matches(Regex("[A-Z_]+"))}
            ?:return result("SELECTED_RANK_REASON_UNAVAILABLE")
        val pass=gridCount(grid,"pass")?:return result("SELECTED_RANK_ORIGIN_PASS_UNAVAILABLE")
        val keyHex=grid.optString("spectrumIdentitySha256")
        if(!keyHex.matches(identityPattern))return result("SELECTED_RANK_ORIGIN_GRID_UNAVAILABLE")
        val key=ByteArray(32){keyHex.substring(it*2,it*2+2).toInt(16).toByte()}
        val planIdentity=discoveryRankPlanIdentity(HunterResumableTransport.sha(key),pass,rankReason,
            (0 until rows.length()).asSequence().map{
                if((it and 255)==0)checkActive()
                rows.getJSONObject(it).getDouble("trialPeriodDays").toRawBits()
            })
        val expectedJournal=sealedRankJournalIdentity(planIdentity,scope.getString("validationSeriesIdentitySha256"),lane)
        if(summary.optString("discoveryRankPlanIdentitySha256")!=planIdentity||journal!=expectedJournal)
            return result("SELECTED_RANK_JOURNAL_PREIMAGE_MISMATCH")
        return result("RETURNED_SELECTED_RANK_PREIMAGE_AND_A_SEALS_RECONSTRUCTED")
            .put("returnedRanks",expected).put("orderedPeriodBitsSha256",actual)
            .put("selectedGridOrdinalAndPeriodBitsSha256",ordinalMd.digest().joinToString(""){"%02x".format(it)})
            .put("rankJournalIdentitySha256",journal)
    }

    private fun linkedReviewChecks(record:JSONObject,root:File?,checkActive:()->Unit,timeAvailable:()->Boolean,
        resourcesAvailable:(Int)->Boolean):JSONArray {
        val refs=strings(record.optJSONArray("unpromotedEvidenceSha256"))?:return JSONArray().put(
            JSONObject().put("status","MISSING_REVIEW_REFERENCE_LIST"))
        val selected=arrayObjects(record.optJSONArray("verifiedProducts")).orEmpty()
        val byLane=selected.groupBy{it.optString("lane")}.mapValues{(_,rows)->
            rows.map{it.optString("filename") to it.optString("sha256")}.toSet()}
        val out=JSONArray()
        for(hash in refs){
            checkActive()
            fun result(status:String, review:JSONObject?=null)=JSONObject().put("sha256",hash)
                .put("status",status).put("reviewLane",review?.opt("reviewLane")?:JSONObject.NULL)
                .put("reviewOutcome",review?.optJSONObject("diagnostic")?.opt("status")?:JSONObject.NULL)
            if(!timeAvailable()){out.put(result("REVIEW_VERIFICATION_DEFERRED_TIME_SLICE"));continue}
            val limit=8*1024*1024 // existing outcome reader safety bound; no data deleted
            if(root==null||!hash.matches(identityPattern)){
                out.put(result("REVIEW_BYTES_OR_DIGEST_UNAVAILABLE"));continue
            }
            val path=root.toPath().resolve(hash.take(2)).resolve("$hash.json")
            try{
                if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)){
                    out.put(result("REVIEW_FILE_MISSING"));continue
                }
                val size=Files.size(path)
                if(size>limit){
                    out.put(result("REVIEW_FILE_PARSER_RESOURCE_LIMIT_RAW_RETAINED"));continue
                }
                if(!resourcesAvailable(size.toInt())){
                    out.put(result("REVIEW_VERIFICATION_DEFERRED_RESOURCE_PRESSURE"));continue
                }
                val bytes=Files.newInputStream(path).use{input->
                    val sink=ByteArrayOutputStream();val buffer=ByteArray(8192)
                    var n=input.read(buffer)
                    while(n>=0 && sink.size()+n<=limit&&timeAvailable()){
                        checkActive();sink.write(buffer,0,n);n=input.read(buffer)
                    }
                    if(n>=0)null else sink.toByteArray()
                }
                if(bytes==null){
                    out.put(result(if(timeAvailable())"REVIEW_FILE_PARSER_RESOURCE_LIMIT_RAW_RETAINED"
                        else "REVIEW_VERIFICATION_DEFERRED_TIME_SLICE"));continue
                }
                val actual=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
                if(actual!=hash){out.put(result("REVIEW_CONTENT_DIGEST_MISMATCH"));continue}
                val review=JSONObject(Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString())
                if(review.optLong("tic")!=record.optLong("tic")||review.optString("campaign")!=record.optString("campaign")||
                    review.optString("inputIdentity")!=record.optString("inputIdentity")||
                    review.optString("inputIdentitySha256")!=record.optString("inputIdentitySha256")){
                    out.put(result("REVIEW_TARGET_OR_INPUT_SCOPE_MISMATCH",review));continue
                }
                // JSONObject.NULL can become the literal string "null" through
                // optString in a host runtime. Matching absence is not source identity.
                val build=record.optJSONObject("receiptWriterBuild")?.opt("source_exact_git_commit") as? String
                val reviewBuild=review.optJSONObject("receiptWriterBuild")?.opt("source_exact_git_commit") as? String
                if(build==null||!build.matches(Regex("[0-9a-f]{40}"))||build!=reviewBuild){
                    out.put(result("REVIEW_SOURCE_BUILD_UNVERIFIED",review));continue
                }
                val diagnostic=review.optJSONObject("diagnostic")
                fun keys(value:JSONArray?):Set<Pair<String,String>>? {
                    val rows=arrayObjects(value)?:return null
                    val pairs=rows.map{it.optString("filename") to it.optString("sha256")}
                    return pairs.toSet().takeIf{it.size==pairs.size&&pairs.all{p->p.first.isNotBlank()&&p.second.matches(identityPattern)}}
                }
                val a=keys(review.optJSONArray("discoveryProducts")?:diagnostic?.optJSONArray("discoveryProducts"))
                val b=keys(review.optJSONArray("validationProducts")?:diagnostic?.optJSONArray("validationProducts"))
                if(a==null||b==null||a!=byLane["FITS_A"]||b!=byLane["FITS_B"]){
                    out.put(result("REVIEW_PRODUCT_SCOPE_UNVERIFIED",review));continue
                }
                val verified=result("CONTENT_AND_OPERATING_SCOPE_MATCHED_NOT_SCIENTIFIC_COMPLETENESS",review)
                if(review.optString("schema")==PREHISTORY_PROOF_SCHEMA){
                    val candidate=prehistorySummary(review)
                    if(candidate==null||review.optString("analysisRevision")!=record.optJSONObject("selectedPlan")
                            ?.optJSONObject("operationalRosterIdentity")?.optString("analysisRevision")||
                        review.optString("seedPair")!=record.optString("seedPair")){
                        out.put(result("PREHISTORY_CANDIDATE_RAW_SCOPE_UNVERIFIED",review));continue
                    }
                    verified.put("explicitReviewPass",review.opt("reviewPass"))
                        .put("candidateProofStatus","RAW_CANDIDATE_BYTES_AND_OPERATING_SCOPE_VERIFIED")
                        .put("candidateSummary",candidate)
                    out.put(verified);continue
                }
                if(review.optString("schema")=="SINTESYS_HUNTER_UNPROMOTED_V1"&&
                    review.optString("analysisRevision")==record.optJSONObject("selectedPlan")
                        ?.optJSONObject("operationalRosterIdentity")?.optString("analysisRevision")&&
                    review.optString("seedPair")==record.optString("seedPair")&&
                    exactInt(review.opt("reviewPass"))?.let{it>0}==true){
                    verified.put("explicitReviewPass",review.opt("reviewPass"))
                        .put("reviewScope",diagnostic?.opt("scope")?:JSONObject.NULL)
                        .put("nominationSha256",diagnostic?.opt("nominationSha256")?:JSONObject.NULL)
                        .put("nominationUsesHoldoutFlux",diagnostic?.opt("nominationUsesHoldoutFlux")?:JSONObject.NULL)
                        .put("trialPeriods",diagnostic?.opt("trialPeriods")?:JSONObject.NULL)
                        .put("spectrumIdentitySha256",diagnostic?.opt("spectrumIdentitySha256")?:JSONObject.NULL)
                        .put("requestedGridPoints",diagnostic?.opt("requestedGridPoints")?:JSONObject.NULL)
                        .put("completedGridPoints",diagnostic?.opt("completedGridPoints")?:JSONObject.NULL)
                        .put("holdoutStatus",diagnostic?.opt("holdoutStatus")?:diagnostic?.opt("B_status")
                            ?:diagnostic?.optJSONObject("heldout")?.optJSONObject("baseline")?.opt("status")?:JSONObject.NULL)
                }
                if(review.optString("schema")=="SINTESYS_HUNTER_UNPROMOTED_V1"&&
                    review.optString("reviewLane") in setOf("REJECTED_RESIDUAL_PASS","CATALOG_ALIAS_MASK_APPLIED")&&
                    verified.has("explicitReviewPass")&&diagnostic?.optString("scope")=="RESIDUAL_MASK_DECISION_NOT_A_NEW_PLANET"&&
                    exactInt(diagnostic.opt("pass"))==exactInt(review.opt("reviewPass"))){
                    val lane=review.optString("reviewLane")
                    val reason=if(lane=="REJECTED_RESIDUAL_PASS")"LOCAL_GATE_FAILED_PRIOR_EVENT_MASK_POLICY" else "PRIOR_CATALOG_ALIAS_MASK_POLICY"
                    val first=selected.filter{it.optString("lane")=="FITS_B"}.mapNotNull{exactInt(it.opt("sector"))}.minOrNull()
                    val matches=first?.let{priorMaskMatches(diagnostic.optJSONArray("maskEligibleMatches"),it)}
                    val trial=orbitalSignature(diagnostic.optJSONObject("dominantTrial"),"trialPeriodDays")
                    if(diagnostic.optString("reason")==reason&&diagnostic.has("localNumericalDecision")&&matches!=null&&trial!=null)
                        verified.put("priorMaskProofStatus","MATCHED_PRIOR_CATALOG_EVENT_RECEIPT")
                            .put("priorMaskMatches",JSONArray(matches)).put("dominantTrialSignature",trial)
                            .put("localNumericalDecision",diagnostic.opt("localNumericalDecision"))
                            .put("B_status",diagnostic.opt("B_status")).put("B_covered",diagnostic.opt("B_covered"))
                            .put("B_supported",diagnostic.opt("B_supported"))
                            .put("trustedCatalogHasDirect",arrayObjects(diagnostic.optJSONArray("trustedCatalogMatches"))
                                ?.any{exactInt(it.opt("multiple"))==1}?:JSONObject.NULL)
                }
                // Terminal search evidence has a different schema role from lane
                // receipts. Only certify the actual terminal A gate when its
                // archived raw payload contains all requested review ranks.
                val d=diagnostic
                val nativeRefit=d?.optJSONObject("astropyBls")
                val altRanks=arrayObjects(d?.optJSONArray("alternateRankOutcomes"))
                val astroRanks=arrayObjects(nativeRefit?.optJSONArray("trialOutcomes"))
                val reviewGrids=arrayObjects(review.optJSONArray("completedGrids"))
                val recordGrids=arrayObjects(record.optJSONArray("completedGrids"))
                // Even a scientifically rejected B review can retain the exact
                // selected A roster. Independently rehash only proven linked
                // review bytes; this metadata result does not change any gate.
                val rankPass=exactInt(d?.opt("pass"))
                val standardOrigin=recordGrids?.singleOrNull{
                    it.optString("band")=="STANDARD"&&exactInt(it.opt("pass"))==rankPass}
                if(review.optString("schema")=="SINTESYS_HUNTER_UNPROMOTED_V1"&&
                    review.optString("seedPair")==record.optString("seedPair")&&
                    review.optString("analysisRevision")==record.optJSONObject("selectedPlan")
                        ?.optJSONObject("operationalRosterIdentity")?.optString("analysisRevision")&&
                    rankPass!=null&&rankPass>0&&exactInt(review.opt("reviewPass"))==rankPass&&
                    d?.optString("scope")=="SHADOW_ALTERNATES_NO_PROMOTION"&&standardOrigin!=null&&
                    reviewGrids!=null&&recordGrids!=null&&reviewGrids.size==recordGrids.size&&
                    reviewGrids.indices.all{i->sameGridEvidenceFields(reviewGrids[i],recordGrids[i])}){
                    verified.put("selectedRankPreimageVerification",JSONArray(listOf(
                        selectedRankPreimage(standardOrigin,nativeRefit?.optJSONArray("trialOutcomes"),
                            nativeRefit?.optJSONObject("discoveryScoreEvidence"),true,checkActive=checkActive),
                        selectedRankPreimage(standardOrigin,d.optJSONArray("alternateRankOutcomes"),
                            d.optJSONObject("alternateDiscoveryScoreEvidence"),false,reason=d.optString("reason"),checkActive=checkActive))))
                }
                fun validRanks(ranks:List<JSONObject>?,astropy:Boolean):Boolean =
                    ranks!=null&&ranks.isNotEmpty()&&ranks.all{rankHasObservationalCoverage(it,astropy)}&&ranks.indices.all{i->exactInt(ranks[i].opt("rank"))==i+1}&&
                        ranks.all{(it.opt("trialPeriodDays") as? Number)?.toDouble()?.let{v->v.isFinite()&&v>0}==true}&&
                        ranks.map{(it.opt("trialPeriodDays") as Number).toDouble()}.distinct().size==ranks.size
                if(review.optString("schema")=="SINTESYS_HUNTER_UNPROMOTED_V1"&&
                    review.optString("seedPair")==record.optString("seedPair")&&
                    review.optString("analysisRevision")==record.optJSONObject("selectedPlan")
                        ?.optJSONObject("operationalRosterIdentity")?.optString("analysisRevision")&&
                    review.optString("searchTermination") in setOf("A_BELOW_THRESHOLD","B_NOT_RECOVERED","B_PARTIAL","B_CONTROL_ALERT",
                        "A_ECLIPSE_WARNING","B_ECLIPSE_WARNING","HARMONIC_REVIEW")&&
                    d?.optString("scope")=="SHADOW_ALTERNATES_NO_PROMOTION"&&
                    exactInt(d.opt("pass"))?.let{it>0&&it==exactInt(record.optJSONObject("analysisLaneTrace")?.opt("declaredPasses"))}==true&&
                    (if(review.optString("searchTermination")=="A_BELOW_THRESHOLD")
                        d.optString("reason")=="DISCOVERY_GATE"||d.optString("reason").startsWith("DEPTH_")
                    else if(review.optString("searchTermination")=="HARMONIC_REVIEW")d.optString("reason")=="BOTH_INTERVENING_THIRDS_REPEAT_A_B"
                    else d.optString("reason")==review.optString("searchTermination"))&&
                    nativeRefit?.optString("status")=="COMPLETE"&&validRanks(astroRanks,true)&&validRanks(altRanks,false)&&
                    exactInt(nativeRefit.opt("requested"))==astroRanks!!.size&&
                    exactInt(nativeRefit.opt("completedTrials"))==astroRanks.size&&
                    exactInt(nativeRefit.opt("evaluated"))==astroRanks.size&&
                    reviewGrids!=null&&recordGrids!=null&&reviewGrids.size==recordGrids.size&&reviewGrids.isNotEmpty()&&
                    reviewGrids.indices.all{i->sameGridEvidenceFields(reviewGrids[i],recordGrids[i])}&&
                    reviewGrids.count{it.optString("band")=="STANDARD"&&exactInt(it.opt("pass"))==exactInt(d.opt("pass"))}==1){
                    verified.put("terminalBranch",if(review.optString("searchTermination")=="A_BELOW_THRESHOLD")"A_BELOW_THRESHOLD" else "LOCAL_B_GATE")
                        .put("terminalGateStatus",review.optString("searchTermination"))
                        .put("terminalB",d.optJSONObject("maskedHoldoutEvidence")?.optJSONObject("baseline")?:JSONObject.NULL)
                        .put("terminalPass",exactInt(d.opt("pass"))).put("astropyEstimableRanks",astroRanks.size)
                        .put("alternateEstimableRanks",altRanks!!.size)
                        .put("standardGridIdentitySha256",reviewGrids.single{it.optString("band")=="STANDARD"&&
                            exactInt(it.opt("pass"))==exactInt(d.opt("pass"))}.optString("spectrumIdentitySha256"))
                    if(review.optString("searchTermination") in setOf("A_ECLIPSE_WARNING","B_ECLIPSE_WARNING")&&
                        d.opt("eclipseWarningRetained")==true){
                        val pass=exactInt(d.opt("pass"))?:0
                        val gate=arrayObjects(record.optJSONObject("analysisLaneTrace")?.optJSONArray("lanes"))
                            ?.singleOrNull{exactInt(it.opt("pass"))==pass&&it.optString("lane")=="STANDARD_FIXED_B_AND_MORPHOLOGY"}
                            ?.optJSONObject("detail")
                        val scope=d.optString("eclipseWarningReviewScope")
                        val physics=verifyOccultationProof(record,d.optJSONObject("occultationPhysicsReview"),gate,pass)
                        if(physics!=null){
                            verified.put("occultationProof",physics).put("eclipseRawScope",scope)
                            if(scope=="PHYSICS_AND_SPATIAL_REVIEW_ONLY")
                                verifyNativeSpatialProof(record,d.optJSONObject("pixelAndExternalVetting"),pass)?.let{
                                    verified.put("eclipseSpatialProof",it)}
                            else if(scope=="PHYSICS_ONLY_FIXED_HOLDOUT_NOT_REPEATED"&&
                                d.optJSONObject("pixelAndExternalVetting")?.optString("status")=="NOT_RUN_FIXED_A_HOLDOUT_NOT_REPEATED")
                                verified.put("eclipseSpatialPolicySkipVerified",true)
                        }
                    }
                }
                if(review.optString("schema")=="SINTESYS_HUNTER_UNPROMOTED_V1"&&
                    review.optString("seedPair")==record.optString("seedPair")&&
                    review.optString("analysisRevision")==record.optJSONObject("selectedPlan")
                        ?.optJSONObject("operationalRosterIdentity")?.optString("analysisRevision")&&
                    review.optString("searchTermination")=="DUPLICATE_REVIEW"&&
                    d?.optString("scope")=="DUPLICATE_RESIDUAL_ORBITAL_REVIEW_NOT_PROMOTED"&&
                    d.optString("reason")=="MATCHES_PREVIOUS_MASK"&&d.optString("alternativeStatus")=="NOT_EVALUATED_AFTER_DUPLICATE_MASK"&&
                    exactInt(d.opt("pass"))?.let{it>1&&it==exactInt(record.optJSONObject("analysisLaneTrace")?.opt("declaredPasses"))}==true&&
                    reviewGrids!=null&&recordGrids!=null&&reviewGrids.size==recordGrids.size&&reviewGrids.isNotEmpty()&&
                    reviewGrids.indices.all{i->sameGridEvidenceFields(reviewGrids[i],recordGrids[i])}){
                    val matches=duplicateMaskSignatures(d.optJSONArray("matchedMasks"))
                    val trial=orbitalSignature(d.optJSONObject("dominantTrial"),"trialPeriodDays")
                    if(matches!=null&&trial!=null)
                        verified.put("terminalBranch","DUPLICATE_REVIEW").put("terminalPass",exactInt(d.opt("pass")))
                            .put("duplicateMaskSignatures",JSONArray(matches)).put("dominantTrialSignature",trial)
                }
                if(review.optString("schema")=="SINTESYS_HUNTER_UNPROMOTED_V1"&&
                    review.optString("seedPair")==record.optString("seedPair")&&
                    review.optString("analysisRevision")==record.optJSONObject("selectedPlan")
                        ?.optJSONObject("operationalRosterIdentity")?.optString("analysisRevision")&&
                    review.optString("searchTermination")=="HARMONIC_REVIEW"&&
                    d?.optString("scope")=="RESIDUAL_MASK_DECISION_NOT_A_NEW_PLANET"&&
                    d.optString("reason")=="HARMONIC_ONLY_NO_RESIDUAL_MASK"&&d.has("localNumericalDecision")&&d.isNull("localNumericalDecision")&&
                    exactInt(d.opt("pass"))?.let{it>0&&it==exactInt(record.optJSONObject("analysisLaneTrace")?.opt("declaredPasses"))}==true&&
                    reviewGrids!=null&&recordGrids!=null&&reviewGrids.size==recordGrids.size&&reviewGrids.isNotEmpty()&&
                    reviewGrids.indices.all{i->sameGridEvidenceFields(reviewGrids[i],recordGrids[i])}){
                    val harmonics=trustedHarmonicSignatures(d.optJSONArray("trustedCatalogMatches"))
                    val trial=orbitalSignature(d.optJSONObject("dominantTrial"),"trialPeriodDays")
                    if(harmonics!=null&&trial!=null)
                        verified.put("terminalBranch","HARMONIC_MASK_ONLY").put("terminalPass",exactInt(d.opt("pass")))
                            .put("trustedHarmonicSignatures",JSONArray(harmonics)).put("dominantTrialSignature",trial)
                }
                out.put(verified)
            }catch(_:IOException){out.put(result("REVIEW_BYTES_UNREADABLE"))}
            catch(_:org.json.JSONException){out.put(result("REVIEW_RECORD_INVALID_JSON"))}
        }
        return out
    }

    private fun scientificInputUnavailable(decision:String):Boolean =
        decision in setOf("hunter1|RESIDUAL_INSUFFICIENT","hunter1|RESIDUAL_SPLIT_FAILED",
                "hunter1|OVERLAPPING","hunter1|B_NO_COVERAGE","hunter1|B_INVALID_PREDICTION",
                "hunter1|B_CONTROL_UNCOVERED","hunter1|FITS_INVALID","hunter1|FITS_UNVERIFIED","hunter1|FITS_TOO_FEW",
                "hunter1|CAMPAIGN_UNVERIFIED")||decision.startsWith("hunter1|FITS_GONE|")

    /** Shared derivation for the descriptive operational observation. Unknown
     * source/coverage is not a measured zero, and this is never a FAP. */
    private fun descriptiveObservation(record:JSONObject, alertCount:Int?, binding:String?):Pair<Int?,String> {
        val decision=record.optString("workerScientificDecision")
        val event=record.optString("event")
        val count=exactInt(record.opt("workerCandidateCountBeforeHistory"))
        val standardTested=arrayObjects(record.optJSONArray("completedGrids")).orEmpty().any{g->
            g.optString("band")=="STANDARD"&&completedGrid(g)&&
                (g.optString("scoreEvidenceStatus")=="FINITE_UNCENSORED_GRID_STATISTICS"&&
                    (!g.has("orderedScoreReadbackStatus")||recordedOrderedGrid(g))||operationalZeroGrid(g))}
        val descriptive=alertCount?.takeIf{event in setOf("WORKER_RETURNED_PRECOMMIT","CURSOR_COMMITTED")&&
            decision!="hunter1|CAMPAIGN_OUT_OF_SCOPE"&&record.optString("campaign")!="SINGLE_DIP_REVIEW"&&
            binding!=null&&standardTested&&count!=null&&it in 0..count&&decision.startsWith("hunter1|")&&
            !scientificInputUnavailable(decision)&&
            record.optJSONObject("observedBlsGridScoreEvidence")?.optInt("conflictingScoredGridInputCount",-1)==0}
        val status=when {
            descriptive==null -> "UNAVAILABLE_OR_OUT_OF_SCOPE"
            descriptive>0 -> "WORKER_REVIEW_ALERT_ELIGIBLE_BEFORE_HISTORY"
            decision=="hunter1|A_BELOW_THRESHOLD" && standardTested ->
                "OBSERVED_DISCOVERY_GATE_NONDETECTION_NOT_FULL_FAMILY_NEGATIVE"
            decision in setOf("hunter1|B_NOT_RECOVERED","hunter1|B_PARTIAL","hunter1|B_ONE_EVENT",
                "hunter1|B_ECLIPSE_WARNING","hunter1|B_CONTROL_ALERT") ->
                "OBSERVED_FIXED_B_NONPROMOTION_NOT_FULL_FAMILY_NEGATIVE"
            else -> "OBSERVED_OPERATIONAL_NON_ALERT_NOT_FULL_FAMILY_NEGATIVE"
        }
        return descriptive to status
    }

    /** The compact transition is the exact projection used by the trace writer;
     * full current lane details remain separately available for verification. */
    private fun compactTransitionDetail(detail:JSONObject):JSONObject {
        val compact=JSONObject()
        for(key in listOf("reason","reviewStatus","requested","returned","completedAlternatives",
            "requiredAlternatives","completedGridPoints","requiredGridPoints","requestedGridPoints",
            "spectrumIdentitySha256","reviewReceiptSha256","nominationSha256","identitySha256",
            "gateA","gateB","remainingA","remainingB","holdoutStatus")){
            if(detail.has(key))compact.put(key,detail.opt(key))
        }
        val refs=detail.optJSONArray("receipts")
        if(refs!=null&&refs.length()>0)compact.put("latestReceipt",refs.optJSONObject(refs.length()-1))
        return compact
    }

    /** Verify the actual final lane roster against exact, consecutive typed
     * transition ordinals and the last transition of each lane. Legacy raw
     * detail hashes retain their original byte semantics; the cross-runtime
     * canonical hash can be verified wherever retained. Earlier compact-only
     * transitions are not claimed to contain full scientific evidence. */
    private fun validAttemptTransitionHistory(trace:JSONObject,lanes:List<JSONObject>?,transitions:List<JSONObject>?):Boolean {
        if(lanes==null||transitions.isNullOrEmpty())return false
        val policy=trace.opt("transitionDetailBindingPolicy")
        val canonicalRequired=policy=="CANONICAL_ALL_RETAINED_DETAILS_V1"
        if(trace.has("transitionDetailBindingPolicy")&&!canonicalRequired)return false
        fun key(row:JSONObject):Pair<Int,String>? {
            val p=exactInt(row.opt("pass"))?.takeIf{it>=0}?:return null
            val lane=(row.opt("lane") as? String)?.takeIf{it.isNotBlank()}?:return null
            if((row.opt("status") as? String).isNullOrBlank())return null
            return p to lane
        }
        val current=linkedMapOf<Pair<Int,String>,JSONObject>()
        for(row in lanes){val k=key(row)?:return false;if(current.put(k,row)!=null)return false}
        val last=linkedMapOf<Pair<Int,String>,JSONObject>()
        for((i,row) in transitions.withIndex()){
            val k=key(row)?:return false
            if(exactLong(row.opt("ordinal"))!=i+1L)return false
            for(hash in listOf("detailSha256","detailCanonicalSha256V1"))
                if(row.has(hash)&&!(row.opt(hash) as? String).orEmpty().matches(identityPattern))return false
            if(row.has("compactDetail")&&row.optJSONObject("compactDetail")==null)return false
            if(canonicalRequired&&row.has("detailSha256")!=row.has("detailCanonicalSha256V1"))return false
            last[k]=row
        }
        if(last.keys!=current.keys)return false
        for((k,row) in current){
            val t=last.getValue(k)
            if(row.opt("status")!=t.opt("status"))return false
            val detail=row.optJSONObject("detail")
            if(row.has("detail")&&detail==null)return false
            if(detail==null){
                if(t.has("detailSha256")||t.has("detailCanonicalSha256V1")||t.has("compactDetail"))return false
            }else{
                if(!t.has("detailSha256"))return false
                val canonical=t.opt("detailCanonicalSha256V1")
                if(canonicalRequired||t.has("detailCanonicalSha256V1")){
                    if(canonical!=runCatching{canonicalEvidenceSha256(detail)}.getOrNull())return false
                }
                val compact=compactTransitionDetail(detail)
                if(compact.length()==0){if(t.has("compactDetail"))return false}
                else if(!sameGridValue(compact,t.opt("compactDetail")))return false
            }
        }
        return true
    }

    private data class TerminalClosure(val status:String,val reasons:List<String>,val unresolved:List<JSONObject>)

    /** The trace-derived status and reasons are deterministic, including explicit
     * incomplete or unvisited lanes. Linked review bytes are checked separately;
     * this derives only the closure represented by the supplied verification rows. */
    private fun terminalClosure(record:JSONObject,trace:JSONObject,adaptivePlan:JSONObject?,
        links:JSONArray,binding:String?,bindingStatus:String):TerminalClosure {
        val reasons=linkedSetOf<String>()
        val event=record.optString("event")
        val decision=record.optString("workerScientificDecision")
        val excluded=decision=="hunter1|CAMPAIGN_OUT_OF_SCOPE"
        val mono=record.optString("campaign")=="SINGLE_DIP_REVIEW"
        if(event!="WORKER_RETURNED_PRECOMMIT"&&event!="CURSOR_COMMITTED")reasons.add("WORKER_NOT_TERMINAL")
        if(!record.isNull("pendingGrid"))reasons.add("PENDING_GRID_OR_REVIEW")
        if(excluded)reasons.add("CAMPAIGN_POLICY_OUT_OF_SCOPE")
        if(mono)reasons.add("MONO_SCREEN_NOT_PERIODIC_SCORE_FAMILY")
        if(record.optString("inputIdentitySha256")!=hashText(record.optString("inputIdentity")))
            reasons.add("TARGET_INPUT_IDENTITY_DIGEST_MISMATCH")
        if(binding==null)reasons.add(bindingStatus)
        val gridEvidence=record.optJSONObject("observedBlsGridScoreEvidence")
        if(gridEvidence==null||(gridEvidence.optInt("missingOrInvalidGridScoreReceiptCount",-1)!=0))
            reasons.add("MISSING_OR_INVALID_GRID_STATISTIC")
        if(gridEvidence?.optInt("conflictingScoredGridInputCount",-1)!=0)reasons.add("UNRESOLVED_CONFLICTING_GRID_IDENTITIES")
        if(gridEvidence?.optInt("uniqueFiniteScoredGridInputCount",0)==0)reasons.add("NO_FINITE_COMPLETED_PERIODIC_GRID")
        val laneRows=arrayObjects(trace.optJSONArray("lanes"))
        val transitions=arrayObjects(trace.optJSONArray("transitions"))
        if(!validAttemptTransitionHistory(trace,laneRows,transitions))
            reasons.add("MISSING_OR_INVALID_ATTEMPT_TRANSITION_HISTORY")
        val unresolved=(laneRows?:emptyList()).filter{row->
            row.optString("status") in setOf("NOT_REACHED_OR_POLICY_UNRESOLVED","NOT_VISITED_BEFORE_PASS_BRANCH_END",
                "STARTED_OUTCOME_UNRESOLVED","PENDING_REVIEW","PENDING_GRID","BLOCKED_GRID",
                "GRID_RETURNED_INCOMPLETE","PREPARATION_UNAVAILABLE","NO_REQUESTED_RANKS",
                "GRID_NOT_COMPLETE","UNREPRESENTABLE_REVIEW_GRID","NO_ELIGIBLE_WINDOW",
                "NO_ESTIMABLE_NOMINATION","NO_VALID_FIXED_B_GEOMETRY")
        }.map{JSONObject(it.toString())}
        if(unresolved.isNotEmpty())reasons.add("REQUIRED_OR_CONDITIONAL_LANES_UNRESOLVED")
        if((arrayObjects(links)?:emptyList()).any{it.optString("status")!="CONTENT_AND_OPERATING_SCOPE_MATCHED_NOT_SCIENTIFIC_COMPLETENESS"})
            reasons.add("LINKED_REVIEW_CONTENT_OR_PROVENANCE_UNRESOLVED")
        if((laneRows?:emptyList()).any{it.optString("status")=="REVIEW_RECEIPTS_RETAINED"})
            reasons.add("LINKED_REVIEW_COMPLETENESS_AND_COMPARABLE_SCORE_NOT_CERTIFIED")
        if(adaptivePlan!=null)reasons.add("ADAPTIVE_METADATA_SCOPE_NOT_COMPLETE_SEARCH_FAMILY")
        if(scientificInputUnavailable(decision))
            reasons.add("SCIENTIFIC_INPUT_OR_COVERAGE_UNAVAILABLE")
        // A live roster digest is not a frozen independent validation frame,
        // and no actual full-family common raw statistic is defined.
        reasons.add("OPERATIONAL_ROSTER_NOT_FROZEN_CALIBRATION_FRAME")
        reasons.add("NO_APPROVED_HOMOGENEOUS_UNCENSORED_FULL_FAMILY_STATISTIC")
        val terminal=event=="WORKER_RETURNED_PRECOMMIT"||event=="CURSOR_COMMITTED"
        val incompleteLane=unresolved.any{it.optString("status") in setOf("STARTED_OUTCOME_UNRESOLVED","PENDING_REVIEW",
            "PENDING_GRID","BLOCKED_GRID","GRID_RETURNED_INCOMPLETE","PREPARATION_UNAVAILABLE","GRID_NOT_COMPLETE",
            "UNREPRESENTABLE_REVIEW_GRID","NO_ELIGIBLE_WINDOW")}
        val status=when{
            excluded->"OUT_OF_SCOPE"
            !terminal||binding==null||incompleteLane||"SCIENTIFIC_INPUT_OR_COVERAGE_UNAVAILABLE" in reasons||
                "PENDING_GRID_OR_REVIEW" in reasons||"MISSING_OR_INVALID_ATTEMPT_TRANSITION_HISTORY" in reasons->"INCOMPLETE"
            else->"UNRESOLVED"
        }
        return TerminalClosure(status,reasons.toList(),unresolved)
    }

    /** Operational precommit endpoint. Existing science output is never changed.
     * Current source has no frozen homogeneous statistic across BLS, native
     * alternative scores, diagnostic reviews, mono, and adaptive branches.
     * Retain observed uncensored GRID values elsewhere. Do NOT manufacture a
     * terminal family maximum, or a zero from no promotion / early exit. */
    fun terminalFamilyEndpoint(record:JSONObject, trace:JSONObject,
        alertEligibleBeforeHistory:Int?, adaptivePlan:JSONObject?, reviewRoot:File?=null,
        checkActive:()->Unit={},reviewTimeAvailable:()->Boolean={true},
        reviewResourcesAvailable:(Int)->Boolean={true}):JSONObject {
        val (binding,bindingStatus)=productBinding(record)
        val links=linkedReviewChecks(record,reviewRoot,checkActive,reviewTimeAvailable,reviewResourcesAvailable)
        val (status,reasons,unresolved)=terminalClosure(record,trace,adaptivePlan,links,binding,bindingStatus)
        val decision=record.optString("workerScientificDecision")
        val (descriptive,observationStatus)=descriptiveObservation(record,alertEligibleBeforeHistory,binding)
        return JSONObject().put("schema","SINTESYS_HUNTER_TERMINAL_FAMILY_ENDPOINT_V1")
            .put("scope","ACTUAL_OPERATIONAL_ATTEMPT_NOT_CERTIFIED_FROZEN_CALIBRATION_FAMILY")
            .put("status",status).put("workerScientificDecision",decision.takeIf{it.isNotBlank()}?:JSONObject.NULL)
            .put("inputIdentitySha256",record.opt("inputIdentitySha256")?:JSONObject.NULL)
            .put("selectedProductBindingSha256",binding?:JSONObject.NULL).put("productBindingStatus",bindingStatus)
            .put("adaptivePlan",adaptivePlan?:JSONObject.NULL)
            .also { endpoint->
                if(record.optJSONObject("analysisLaneTrace")!=null)
                    endpoint.put("gridInputMetadataPreimageBinding",gridInputMetadataPreimage(record,trace,adaptivePlan))
            }
            .put("linkedReviewVerification",links)
            .put("unresolvedLanes",JSONArray(unresolved)).put("reasons",JSONArray(reasons.toList()))
            .put("operationalAlertEligibleBeforeHistoryCount",descriptive?:JSONObject.NULL)
            .put("operationalAlertEligibleBeforeHistory",descriptive?.let{it>0}?:JSONObject.NULL)
            .put("operationalObservationStatus",observationStatus)
            .put("operationalDecisionScope","DESCRIPTIVE_NOT_NULL_LABEL_OR_UNCENSORED_STATISTIC")
            .put("rankableStatisticId",JSONObject.NULL).put("completeFamilyMaximum",JSONObject.NULL)
            .put("calibrationEligible",false).put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
    }

    /** A deliberately narrow operational decision certificate. This does not
     * replace the frozen maximum-based calibration contract. Only the exact
     * periodic A-gate branch with zero or more fully accepted continued passes
     * has a closure rule. Other branches fail closed.
     * The roster manifest was content verified at publication; an independent
     * evaluator must also verify the archived manifest and receipt bytes. */
    fun operationalBinaryEndpoint(record:JSONObject,opportunitySink:((JSONObject)->Unit)?=null):JSONObject {
        val why=linkedSetOf<String>()
        val trace=record.optJSONObject("analysisLaneTrace")
        val plan=record.optJSONObject("selectedPlan")
        val roster=plan?.optJSONObject("operationalRosterIdentity")
        val writer=record.optJSONObject("receiptWriterBuild")
        val build=writer?.optString("source_exact_git_commit").orEmpty()
        val tic=record.optLong("tic")
        val rosterHash=roster?.optString("identitySha256").orEmpty()
        val inputHash=record.optString("inputIdentitySha256")
        val (products,productStatus)=productBinding(record)
        val campaign=record.optString("campaign")
        val event=record.optString("event")
        val decision=record.optString("workerScientificDecision")
        val count=exactInt(record.opt("workerCandidateCountBeforeHistory"))
        val alertCount=exactInt(record.opt("preHistoryOperationalAlertEligibleCount"))
        val isNative=campaign in setOf("NO_RECORDED_EVENTS","KNOWN_HOST_RESIDUALS")
        if(campaign!="INDEX_ROSTER"&&!isNative)why.add("CAMPAIGN_CLOSURE_NOT_CERTIFIED")
        if(event !in setOf("WORKER_RETURNED_PRECOMMIT","CURSOR_COMMITTED")||!record.isNull("pendingGrid"))
            why.add("ATTEMPT_NOT_TERMINAL")
        if(writer?.optString("source_git_state")!="CLEAN"||!build.matches(Regex("[0-9a-f]{40}"))||
            writer.optString("source_git_head")!=build)why.add("EXACT_CLEAN_BUILD_REQUIRED")
        if(inputHash!=hashText(record.optString("inputIdentity")))why.add("INPUT_DIGEST_MISMATCH")
        if(products==null)why.add(productStatus)
        val ordinal=exactInt(plan?.opt("eligibleRosterOrdinal"))
        val members=exactInt(roster?.opt("eligibleCount"))
        val recordOrdinal=exactLong(plan?.opt("rosterRecordOrdinal"))
        val withheld=exactInt(roster?.opt("withheldByEbPolicyCount"))
        if(tic<=0||!rosterHash.matches(identityPattern)||roster?.opt("exactIdListArchivedHere")!=true||
            ordinal==null||members==null||ordinal !in 0 until members||withheld==null||withheld<0||
            recordOrdinal==null||recordOrdinal<ordinal.toLong()||recordOrdinal-ordinal>withheld.toLong()||
            recordOrdinal>=members.toLong()+withheld||
            plan.optLong("eligibleRosterMemberTic",-1)!=tic)
            why.add("ARCHIVED_ROSTER_MEMBER_UNVERIFIED")
        val adaptiveEnabled=plan?.opt("adaptiveSelectionEnabled")
        val adaptive=record.optJSONObject("terminalFamilyEndpoint")?.optJSONObject("adaptivePlan")
        var adaptiveBinding:String?=null
        if(adaptiveEnabled==true){
            // The production planner selects precisely one metadata plan before
            // any photometry; a complete operational attempt does not claim
            // that the other combinatorial windows or 20s metadata were scored.
            val metadata=adaptive?.optJSONObject("chronologicalMetadataSpace")
            val total=metadata?.optString("plansDecimal").orEmpty()
            val selected=metadata?.optString("currentProductionPlanOrdinalDecimal").orEmpty()
            fun decimal(value:String)=value.matches(Regex("0|[1-9][0-9]*"))
            fun less(a:String,b:String)=a.length<b.length||a.length==b.length&&a<b
            fun ints(rows:JSONArray?):List<Int>? {
                if(rows==null)return null
                return (0 until rows.length()).map{i->exactInt(rows.opt(i))?.takeIf{it>0}?:return null}
            }
            val a=strings(adaptive?.optJSONArray("discoveryFiles"))
            val b=strings(adaptive?.optJSONArray("validationFiles"))
            val sa=ints(adaptive?.optJSONArray("discoverySectors"))
            val sb=ints(adaptive?.optJSONArray("validationSectors"))
            val indexed=ints(adaptive?.optJSONArray("indexedSectors"))
            val unprocessed=ints(adaptive?.optJSONArray("unprocessedIndexed120sSectors"))
            val admitted=arrayObjects(record.optJSONArray("verifiedProducts"))
            val byFile=admitted.orEmpty().associateBy{it.optString("filename")}
            val max=exactInt(adaptive?.opt("maximumFits"))
            if(adaptive==null||metadata==null||adaptive.optString("policy")!="chronological-nearest-anchor-v1"||
                adaptive.optString("source").isBlank()||
                !adaptive.optString("manifestSha256").matches(identityPattern)||
                !adaptive.optString("cadenceSupplementSha256").matches(identityPattern)||
                adaptive.optString("alternateCutStatus")!="RESEARCH_NOT_EVALUATED"||
                metadata.optString("policy")!="chronological-native-cadence-subsets-v1"||
                metadata.optString("scope")!="METADATA_ONLY_NOT_OBSERVED_OR_SCORED"||
                !metadata.optString("identitySha256").matches(identityPattern)||
                !decimal(total)||!decimal(selected)||!less(selected,total)||
                exactInt(metadata.opt("plansWithAtLeastOneCompletedGridInThisAttempt"))!=1||
                a.isNullOrEmpty()||b.isNullOrEmpty()||sa==null||sb==null||
                a!=strings(plan?.optJSONArray("discoveryFiles"))||b!=strings(plan?.optJSONArray("validationFiles"))||
                a.map{exactInt(byFile[it]?.opt("sector"))}!=sa||b.map{exactInt(byFile[it]?.opt("sector"))}!=sb||
                (sa+sb).distinct().size!=sa.size+sb.size||sa.maxOrNull()!!>=sb.minOrNull()!!||
                indexed==null||unprocessed==null||indexed.distinct().size!=indexed.size||
                unprocessed!=(indexed.filter{it !in sa&&it !in sb})||
                max==null||a.size+b.size>max||
                exactInt(adaptive.opt("selectedPlanCompletedGridCount"))!=arrayObjects(record.optJSONArray("completedGrids"))?.size)
                why.add("ADAPTIVE_SELECTED_PLAN_PROVENANCE_UNVERIFIED")
            else adaptiveBinding=hashText(JSONArray(listOf(adaptive.optString("policy"),adaptive.optString("source"),
                adaptive.optString("manifestSha256"),adaptive.optString("cadenceSupplementSha256"),
                metadata.optString("identitySha256"),total,selected,products)).toString())
        }else if(adaptiveEnabled!=false||adaptive!=null)why.add("ADAPTIVE_PLAN_NOT_CERTIFIED")
        val passes=exactInt(trace?.opt("declaredPasses"))?:0
        val duplicateTerminal=decision=="hunter1|DUPLICATE_REVIEW"
        val terminalLaneRows=arrayObjects(trace?.optJSONArray("lanes")).orEmpty()
        val explicitLocalGate=terminalLaneRows.any{it.optString("lane")=="TERMINAL_LOCAL_GATE"&&
            exactInt(it.opt("pass"))==passes&&it.optString("status")=="LOCAL_B_GATE_STOP_NO_MASK"}
        val harmonicTerminal=decision=="hunter1|HARMONIC_REVIEW"&&!explicitLocalGate
        val eclipseTerminal=decision in setOf("hunter1|A_ECLIPSE_WARNING","hunter1|B_ECLIPSE_WARNING")
        val terminalEclipseScope=terminalLaneRows.singleOrNull{it.optString("lane")=="TERMINAL_LOCAL_GATE"&&
            exactInt(it.opt("pass"))==passes}?.optJSONObject("detail")?.optString("eclipseReviewScope").orEmpty()
        val nativeEclipsePhysics=eclipseTerminal&&terminalEclipseScope in setOf("PHYSICS_AND_SPATIAL_REVIEW_ONLY",
            "PHYSICS_ONLY_FIXED_HOLDOUT_NOT_REPEATED")
        val nativeEclipseSpatial=nativeEclipsePhysics&&terminalEclipseScope=="PHYSICS_AND_SPATIAL_REVIEW_ONLY"
        val gateTerminal=decision in setOf("hunter1|B_NOT_RECOVERED","hunter1|B_PARTIAL","hunter1|B_CONTROL_ALERT")||
            explicitLocalGate&&(eclipseTerminal||decision=="hunter1|HARMONIC_REVIEW")
        if(eclipseTerminal&&!explicitLocalGate)why.add("ECLIPSE_OCCULTATION_OR_SPATIAL_EVIDENCE_NOT_CERTIFIED")
        if(decision=="hunter1|RESIDUAL_INSUFFICIENT")why.add("RESIDUAL_COVERAGE_INCOMPLETE_NOT_A_BINARY_NEGATIVE")
        if(decision !in setOf("hunter1|A_BELOW_THRESHOLD","hunter1|DUPLICATE_REVIEW","hunter1|HARMONIC_REVIEW","hunter1|B_NOT_RECOVERED","hunter1|B_PARTIAL","hunter1|B_CONTROL_ALERT","hunter1|A_ECLIPSE_WARNING","hunter1|B_ECLIPSE_WARNING")||count==null||count<0||
            alertCount==null||alertCount !in 0..count||passes<1)
            why.add("BRANCH_CLOSURE_NOT_CERTIFIED")
        val grids=arrayObjects(record.optJSONArray("completedGrids"))
        val gridLanes=grids.orEmpty().associateBy{exactInt(it.opt("pass")) to it.optString("band")}
        val gridPasses=grids.orEmpty().filter{it.optString("band")=="STANDARD"}.associateBy{exactInt(it.opt("pass"))}
        if(grids==null||gridLanes.size!=grids.size||gridPasses.size!=passes||
            (!isNative&&grids.size!=passes)||
            observedBlsScores(grids,null).let{ summary ->
                summary.optInt("uniqueFiniteScoredGridInputCount")+summary.optInt("operationalTestedUnrankableZeroGridCount")
            }!=grids.size||
            grids.map{it.optString("spectrumIdentitySha256")}.distinct().size!=grids.size||
            gridPasses.keys.any{it==null||it !in 1..passes})
            why.add("REQUIRED_STANDARD_GRID_UNVERIFIED")
        val lanes=arrayObjects(trace?.optJSONArray("lanes"))
        val transitions=arrayObjects(trace?.optJSONArray("transitions"))
        val keyed=lanes.orEmpty().associateBy{exactInt(it.opt("pass")) to it.optString("lane")}
        val last=transitions.orEmpty().groupBy{exactInt(it.opt("pass")) to it.optString("lane")}
            .mapValues{it.value.last().optString("status")}
        if(lanes==null||transitions.isNullOrEmpty()||keyed.size!=lanes.size||
            transitions.indices.any{(transitions[it].opt("ordinal") as? Number)?.toString()!=(it+1).toString()}||
            last.keys!=keyed.keys||keyed.any{(k,v)->last[k]!=v.optString("status")})
            why.add("ATTEMPT_TRANSITION_HISTORY_UNVERIFIED")
        val expected0=mapOf("CAMPAIGN_PREFLIGHT" to if(isNative)"RETURNED_CATALOG_COVERAGE" else "NOT_APPLICABLE_TO_DECLARED_POLICY",
            "PHOTOMETRY_A" to "RETURNED_ADMITTED_SERIES","PHOTOMETRY_B" to "RETURNED_ADMITTED_SERIES",
            "MONO_SCREEN" to "NOT_APPLICABLE_TO_DECLARED_POLICY")
        val native=listOf("SHORT_REVIEW_ONLY","ULTRA_REVIEW_ONLY","DENSE_PHASE_REVIEW_ONLY",
            "DENSE_PHASE_A_ONLY_NOMINATION","DENSE_PHASE_FIXED_B_REVIEW","SHORT_FIXED_B_REVIEW",
            "ULTRA_FIXED_B_REVIEW","COHERENT_A_ONLY_NOMINATION","COHERENT_FIXED_B_REVIEW")
        val conditional=listOf("STANDARD_FIXED_B_AND_MORPHOLOGY","CATALOG_ASSOCIATION",
            "SPATIAL_AND_EXTERNAL_VETTING","RESIDUAL_CONTINUATION")
        val expected=expected0.mapKeys{0 to it.key}.toMutableMap()
        val linkedReviews=arrayObjects(record.optJSONObject("terminalFamilyEndpoint")?.optJSONArray("linkedReviewVerification"))
        val refsNeeded=linkedSetOf<String>()
        val gridsNeeded=linkedSetOf<Pair<Int?,String>>()
        fun safeBStatus(status:String)=status in setOf("REPEATED","PARTIAL","ONE_EVENT","NOT_RECOVERED","CONTROL_ALERT")
        fun namedLink(hash:String,lane:String,pass:Int):JSONObject? {
            val item=linkedReviews.orEmpty().singleOrNull{it.optString("sha256")==hash}?:return null
            return item.takeIf{hash.matches(identityPattern)&&it.optString("status")=="CONTENT_AND_OPERATING_SCOPE_MATCHED_NOT_SCIENTIFIC_COMPLETENESS"&&
                it.optString("reviewLane")==lane&&exactInt(it.opt("explicitReviewPass"))==pass}
        }
        if(isNative){
            val d=keyed[0 to "CAMPAIGN_PREFLIGHT"]?.optJSONObject("detail")
            val nums=listOf("toi","confirmed","exoMastTce","exofopCtoiCount").map{exactInt(d?.opt(it))}
            if(d?.optString("exofopCtoiStatus")!="CHECKED_HOST_ROWS"||
                nums.any{it==null||it<0}||
                (campaign=="NO_RECORDED_EVENTS"&&nums.any{it!=0})||
                (campaign=="KNOWN_HOST_RESIDUALS"&&(nums[1]?:0)<=0))
                why.add("NATIVE_PREFLIGHT_CLOSURE_UNVERIFIED")
        }
        val requiredCatalogs=setOf("SIMBAD","VizieR Gaia DR3","AAVSO VSX via VizieR","ASAS-SN via VizieR",
            "Exoplanet.eu","ESO ObsCore pointings")
        var accepted=0
        var alerts=0
        val previousMasks=linkedSetOf<String>()
        var duplicateSignatures:List<String>?=null
        var duplicateTrial:String?=null
        var harmonicSignatures:List<String>?=null
        var harmonicTrial:String?=null
        var terminalGateDetail:JSONObject?=null
        // Every continuing pass is certified only for a fully vetted, accepted
        // candidate and an actual WITHIN/WITHIN residual continuation. A prior
        // known mask applied despite failed local validation remains uncertified.
        if(passes>lanes.orEmpty().size)why.add("PASS_COUNT_EXCEEDS_RETAINED_LANES")
        else for(pass in 1..passes){
            val final=pass==passes
            val finalDuplicate=final&&duplicateTerminal
            val finalHarmonic=final&&harmonicTerminal
            val finalGate=final&&gateTerminal
            val knownMask=keyed[pass to "KNOWN_MASK_POLICY"]?.optJSONObject("detail")
            val failedKnownMask=!final&&!isNative&&knownMask!=null&&
                knownMask.has("localNumericalDecision")&&!knownMask.isNull("localNumericalDecision")
            val acceptedAliasMask=!final&&!isNative&&knownMask!=null&&!failedKnownMask
            val acceptedPass=(!final&&!failedKnownMask)||finalHarmonic
            val perPass=mapOf("STANDARD" to "GRID_RETURNED_COMPLETE",
                "ASTROPY_REFIT" to if(failedKnownMask)"POLICY_SKIPPED_AFTER_KNOWN_CATALOG_MASK" else if(finalDuplicate)"POLICY_SKIPPED_AFTER_DUPLICATE_MASK" else "RANKS_RETURNED",
                "ALTERNATE_REFIT" to if(failedKnownMask)"POLICY_SKIPPED_AFTER_KNOWN_CATALOG_MASK" else if(finalDuplicate)"POLICY_SKIPPED_AFTER_DUPLICATE_MASK" else if(final&&!finalHarmonic)"RANKS_RETURNED" else "NOT_APPLICABLE_TO_NOMINATION_POLICY",
                "PASS_BRANCH_END" to if(final)"WORKER_BRANCH_RETURNED" else "RESIDUAL_CONTINUES")+
                (if(isNative)emptyMap() else native.associateWith{"NOT_APPLICABLE_TO_DECLARED_POLICY"})+
                if(finalDuplicate)conditional.associateWith{"POLICY_SKIPPED_AFTER_DUPLICATE_MASK"}+
                    mapOf("DUPLICATE_MASK_POLICY" to "MATCHED_PREVIOUS_MASK")
                else if(failedKnownMask)mapOf("STANDARD_FIXED_B_AND_MORPHOLOGY" to "NUMERICAL_GATE_RETURNED",
                    "CATALOG_ASSOCIATION" to "RETURNED_CATALOG_COVERAGE",
                    "SPATIAL_AND_EXTERNAL_VETTING" to "POLICY_SKIPPED_AFTER_KNOWN_CATALOG_MASK",
                    "RESIDUAL_CONTINUATION" to "MASK_DATA_POLICY_EVALUATED",
                    "REJECTED_RESIDUAL_PASS" to "REVIEW_RECEIPTS_RETAINED",
                    "KNOWN_MASK_POLICY" to "VERIFIED_PRIOR_CATALOG_MASK_SELECTED")
                else if(finalGate)mapOf("STANDARD_FIXED_B_AND_MORPHOLOGY" to "NUMERICAL_GATE_RETURNED",
                    "CATALOG_ASSOCIATION" to "RETURNED_CATALOG_COVERAGE",
                    "SPATIAL_AND_EXTERNAL_VETTING" to "POLICY_SKIPPED_AFTER_LOCAL_B_GATE",
                    "RESIDUAL_CONTINUATION" to "POLICY_SKIPPED_AFTER_LOCAL_B_GATE",
                    "TERMINAL_LOCAL_GATE" to "LOCAL_B_GATE_STOP_NO_MASK")
                else if(final&&!finalHarmonic)conditional.associateWith{"POLICY_SKIPPED_AFTER_DISCOVERY_GATE"}
                else mapOf("STANDARD_FIXED_B_AND_MORPHOLOGY" to "NUMERICAL_GATE_RETURNED",
                    "CATALOG_ASSOCIATION" to "RETURNED_CATALOG_COVERAGE",
                    "SPATIAL_AND_EXTERNAL_VETTING" to "RETURNED_REVIEW",
                    "RESIDUAL_CONTINUATION" to if(finalHarmonic)"POLICY_STOPPED_HARMONIC_ONLY" else "MASK_DATA_POLICY_EVALUATED",
                    "PREHISTORY_CANDIDATE" to "CANDIDATE_RETURNED")
            expected.putAll(perPass.mapKeys{pass to it.key})
            if(finalGate&&eclipseTerminal){
                expected[pass to "ECLIPSE_PHYSICS_POLICY"]=if(nativeEclipsePhysics)"REVIEW_RETURNED" else "NOT_APPLICABLE_TO_DECLARED_POLICY"
                if(nativeEclipseSpatial)expected[pass to "SPATIAL_AND_EXTERNAL_VETTING"]="RETURNED_REVIEW"
            }
            if(acceptedAliasMask){
                expected[pass to "KNOWN_MASK_POLICY"]="VERIFIED_PRIOR_CATALOG_MASK_SELECTED"
                expected[pass to "CATALOG_ALIAS_MASK_APPLIED"]="REVIEW_RECEIPTS_RETAINED"
            }
            fun detail(lane:String)=keyed[pass to lane]?.optJSONObject("detail")
            gridsNeeded.add(pass to "STANDARD")
            if(isNative){
                fun status(lane:String)=keyed[pass to lane]?.optString("status").orEmpty()
                fun expect(lane:String,value:String){expected[pass to lane]=value}
                fun verifyGrid(lane:String){
                    gridsNeeded.add(pass to lane);expect(lane,"GRID_RETURNED_COMPLETE")
                    val raw=gridLanes[pass to lane];val observed=detail(lane)
                    if(raw==null||observed==null||!sameGridEvidenceFields(raw,observed))
                        why.add("NATIVE_GRID_TRACE_MISMATCH")
                }
                for((lane,fixed) in listOf("SHORT_REVIEW_ONLY" to "SHORT_FIXED_B_REVIEW",
                    "ULTRA_REVIEW_ONLY" to "ULTRA_FIXED_B_REVIEW")){
                    when(status(lane)){
                        "NO_ELIGIBLE_WINDOW"->{
                            expect(lane,"NO_ELIGIBLE_WINDOW");expect(fixed,"NOT_RUN_NO_ELIGIBLE_WINDOW")
                            if(detail(lane)?.optString("reason")!="DECLARED_PERIOD_WINDOW_UNAVAILABLE")
                                why.add("NATIVE_WINDOW_POLICY_UNVERIFIED")
                        }
                        "GRID_RETURNED_COMPLETE"->{
                            verifyGrid(lane)
                            val d=detail(fixed)
                            when(status(fixed)){
                                "NO_ESTIMABLE_NOMINATION"->{
                                    expect(fixed,"NO_ESTIMABLE_NOMINATION")
                                    if(exactInt(d?.opt("completedGridPoints"))!=exactInt(gridLanes[pass to lane]?.opt("requestedGridPoints"))||
                                        exactInt(d?.opt("requiredGridPoints"))!=exactInt(d?.opt("completedGridPoints"))||
                                        gridLanes[pass to lane]?.isNull("winnerPeriodDays")!=true)
                                        why.add("NATIVE_FIXED_B_SKIP_UNVERIFIED")
                                }
                                "FIXED_B_REVIEW_RETURNED"->{
                                    expect(fixed,"FIXED_B_REVIEW_RETURNED")
                                    val ref=d?.optString("reviewReceiptSha256").orEmpty()
                                    val linked=namedLink(ref,"SHORT_PERIOD",pass)
                                    if(linked==null||!safeBStatus(linked.optString("holdoutStatus"))||
                                        linked.optString("holdoutStatus")!=d?.optString("holdoutStatus")||
                                        linked.optString("spectrumIdentitySha256")!=gridLanes[pass to lane]?.optString("spectrumIdentitySha256")||
                                        exactInt(linked.opt("requestedGridPoints"))!=exactInt(gridLanes[pass to lane]?.opt("requestedGridPoints"))||
                                        exactInt(linked.opt("completedGridPoints"))!=exactInt(linked.opt("requestedGridPoints")))
                                        why.add("SHORT_FIXED_B_REVIEW_UNVERIFIED")
                                    else refsNeeded.add(ref)
                                }
                                else->why.add("NATIVE_FIXED_B_LANE_UNRESOLVED")
                            }
                        }
                        else->why.add("NATIVE_PERIOD_GRID_UNRESOLVED")
                    }
                }
                fun laneRefs(lane:String,expectedOutcomes:Set<String>):List<JSONObject>{
                    expect(lane,"REVIEW_RECEIPTS_RETAINED")
                    val links=arrayObjects(detail(lane)?.optJSONArray("receipts")).orEmpty()
                    if(links.isEmpty()||links.any{it.optString("reviewStatus") !in expectedOutcomes})
                        why.add("NATIVE_LINKED_LANE_UNRESOLVED")
                    val verified=links.mapNotNull{item->
                        val sha=item.optString("sha256")
                        val ref=namedLink(sha,lane,pass)
                        if(ref==null||ref.opt("reviewOutcome")!=item.opt("reviewStatus")){
                            why.add("NATIVE_LINKED_LANE_SCOPE_MISMATCH");null
                        }else {refsNeeded.add(sha);ref}
                    }
                    return verified
                }
                if(status("SHORT_PERIOD")=="REVIEW_RECEIPTS_RETAINED"){
                    val links=laneRefs("SHORT_PERIOD",setOf("SIGNIFICANT_TRANSIT","NO_SIGNIFICANT_TRANSIT"))
                    if(links.any{!safeBStatus(it.optString("holdoutStatus"))})
                        why.add("SHORT_LINKED_HOLDOUT_UNVERIFIED")
                }
                if(pass>1){
                    for(lane in listOf("DENSE_PHASE_REVIEW_ONLY","DENSE_PHASE_A_ONLY_NOMINATION","DENSE_PHASE_FIXED_B_REVIEW",
                        "COHERENT_A_ONLY_NOMINATION","COHERENT_FIXED_B_REVIEW"))
                        expect(lane,"NOT_APPLICABLE_TO_DECLARED_POLICY")
                }else {
                verifyGrid("DENSE_PHASE_REVIEW_ONLY")
                val dense=laneRefs("DENSE_PHASE_A_ONLY_NOMINATION",setOf("SIGNIFICANT_TRANSIT","NO_SIGNIFICANT_TRANSIT")).singleOrNull()
                if(dense==null||dense.opt("nominationUsesHoldoutFlux")!=false||dense.optString("spectrumIdentitySha256")!=gridLanes[pass to "DENSE_PHASE_REVIEW_ONLY"]?.optString("spectrumIdentitySha256")||
                    exactInt(dense.opt("requestedGridPoints"))!=exactInt(gridLanes[pass to "DENSE_PHASE_REVIEW_ONLY"]?.opt("requestedGridPoints"))||
                    exactInt(dense.opt("completedGridPoints"))!=exactInt(dense.opt("requestedGridPoints")))
                    why.add("DENSE_NOMINATION_UNVERIFIED")
                if(status("DENSE_PHASE_FIXED_B_REVIEW")=="NO_ESTIMABLE_NOMINATION"){
                    expect("DENSE_PHASE_FIXED_B_REVIEW","NO_ESTIMABLE_NOMINATION")
                    if(dense==null||detail("DENSE_PHASE_FIXED_B_REVIEW")?.optString("nominationSha256")!=dense.optString("sha256")||
                        gridLanes[pass to "DENSE_PHASE_REVIEW_ONLY"]?.isNull("winnerPeriodDays")!=true)
                        why.add("DENSE_FIXED_B_SKIP_UNVERIFIED")
                }else {
                    val fixed=laneRefs("DENSE_PHASE_FIXED_B_REVIEW",setOf("FIXED_A_REVIEW_RETURNED")).singleOrNull()
                    if(fixed==null||dense==null||fixed.optString("nominationSha256")!=dense.optString("sha256")||
                        !safeBStatus(fixed.optString("holdoutStatus")))why.add("DENSE_FIXED_B_REVIEW_UNVERIFIED")
                }
                if(status("COHERENT_A_ONLY_NOMINATION")=="NOT_APPLICABLE_TO_NOMINATION_POLICY"){
                    for(lane in listOf("COHERENT_A_ONLY_NOMINATION","COHERENT_FIXED_B_REVIEW"))
                        expect(lane,"NOT_APPLICABLE_TO_NOMINATION_POLICY")
                    val eligibility=detail("COHERENT_A_ONLY_NOMINATION")
                    if(eligibility==null||eligibility.opt("seedPresent") !is Boolean||
                        (eligibility.opt("seedPresent")==false&&gridPasses[pass]?.isNull("winnerPeriodDays")!=true)||
                        (eligibility.opt("seedPresent")==true&&exactInt(eligibility.opt("discoverySectors"))==1&&
                            exactInt(eligibility.opt("validationSectors"))==1&&
                            exactInt(eligibility.opt("discoveryExcludedErrorRows"))==0&&
                            exactInt(eligibility.opt("validationExcludedErrorRows"))==0))
                        why.add("COHERENT_POLICY_SKIP_UNVERIFIED")
                }else{
                    val nomination=laneRefs("COHERENT_A_ONLY_NOMINATION",setOf("SHADOW_LOCAL_ONLY","NO_POSITIVE_BOX")).singleOrNull()
                    if(nomination==null||nomination.opt("nominationUsesHoldoutFlux")!=false||
                        exactInt(nomination.opt("trialPeriods"))?.let{it>0}!=true)
                        why.add("COHERENT_NOMINATION_SCOPE_UNVERIFIED")
                    if(nomination?.optString("reviewOutcome")=="NO_POSITIVE_BOX"){
                        expect("COHERENT_FIXED_B_REVIEW","NO_ESTIMABLE_NOMINATION")
                    }else{
                        val fixed=laneRefs("COHERENT_FIXED_B_REVIEW",setOf("FIXED_A_REVIEW_COMPLETED")).singleOrNull()
                        if(nomination==null||fixed==null||fixed.optString("nominationSha256")!=nomination.optString("sha256")||
                            !safeBStatus(fixed.optString("holdoutStatus")))why.add("COHERENT_FIXED_B_REVIEW_UNVERIFIED")
                    }
                }
                }
            }
            val harmonic=detail("HARMONIC_MODEL_REVIEW")
            val harmonicAlternative=acceptedPass&&isNative&&pass==1&&harmonic?.optString("groupReview")=="ALL_FAVOR_HARMONIC"
            if(acceptedPass&&isNative){
                if(pass==1){
                    expected[pass to "HARMONIC_MODEL_REVIEW"]="FIXED_A_MODEL_REVIEW_RETURNED"
                    val rows=arrayObjects(harmonic?.optJSONArray("sectors"))
                    val admitted=arrayObjects(record.optJSONArray("verifiedProducts"))
                    val validRows=rows!=null&&admitted!=null&&rows.size==admitted.size&&
                        rows.map{it.optString("fitsSha256") to exactInt(it.opt("sector"))}.toSet()==
                            admitted.map{it.optString("sha256") to exactInt(it.opt("sector"))}.toSet()&&
                        rows.all{(it.opt("harmonicMinusBoxWhiteLogLikelihood") as? Number)?.toDouble()?.isFinite()==true}
                    val allFavor=validRows&&rows!!.all{it.getDouble("harmonicMinusBoxWhiteLogLikelihood")>0.0}
                    if(!validRows||harmonic?.optString("groupReview")!=
                        if(allFavor)"ALL_FAVOR_HARMONIC" else "NOT_ALL_FAVOR_HARMONIC")
                        why.add("HARMONIC_MODEL_SCOPE_UNVERIFIED")
                    if(harmonic?.opt("alternativeSearchTriggered")!=allFavor)
                        why.add("HARMONIC_ALTERNATE_POLICY_UNVERIFIED")
                    if(harmonicAlternative)expected[pass to "ALTERNATE_REFIT"]="RANKS_RETURNED"
                }else {
                    expected[pass to "HARMONIC_MODEL_REVIEW"]="NOT_APPLICABLE_TO_DECLARED_POLICY"
                    if(harmonic?.optString("reason")!="FIRST_PASS_ONLY_HARMONIC_REVIEW")
                        why.add("HARMONIC_PASS_POLICY_UNVERIFIED")
                }
            }
            for(lane in if(finalDuplicate||failedKnownMask)emptyList() else if((final&&!finalHarmonic)||harmonicAlternative)listOf("ASTROPY_REFIT","ALTERNATE_REFIT") else listOf("ASTROPY_REFIT")){
                val d=detail(lane);val requested=exactInt(d?.opt("requested"))
                if(requested==null||requested<1||exactInt(d?.opt("returned"))!=requested||
                    exactInt(d?.opt("estimable"))!=requested||exactInt(d?.opt("coveredRanks"))!=requested)
                    why.add("REFIT_RANKS_NOT_ALL_OBSERVATIONALLY_COMPLETE")
            }
            val standardReceipt=detail("STANDARD");val grid=gridPasses[pass]
            if(standardReceipt==null||grid==null||!sameGridEvidenceFields(standardReceipt,grid))
                why.add("GRID_TRACE_MISMATCH")
            fun verifyKnownMask(mask:JSONObject?,localTrial:String?):String? {
                val k=knownMask?:return null
                val lane=if(failedKnownMask)"REJECTED_RESIDUAL_PASS" else "CATALOG_ALIAS_MASK_APPLIED"
                val ref=k.optString("proofSha256")
                val linked=namedLink(ref,lane,pass)?:return null
                val laneReceipts=arrayObjects(detail(lane)?.optJSONArray("receipts"))
                if(laneReceipts?.size!=1||laneReceipts.single().optString("sha256")!=ref||
                    linked.optString("priorMaskProofStatus")!="MATCHED_PRIOR_CATALOG_EVENT_RECEIPT"||
                    !sameJsonScalar(linked.opt("localNumericalDecision"),k.opt("localNumericalDecision"))||
                    listOf("B_status","B_covered","B_supported").any{
                        !sameJsonScalar(linked.opt(it),detail("STANDARD_FIXED_B_AND_MORPHOLOGY")?.opt(it))
                    })return null
                val first=exactInt(k.opt("firstHoldoutSector"))?:return null
                val actualFirst=arrayObjects(record.optJSONArray("verifiedProducts")).orEmpty()
                    .filter{it.optString("lane")=="FITS_B"}.mapNotNull{exactInt(it.opt("sector"))}.minOrNull()
                if(first!=actualFirst)return null
                val matches=priorMaskMatches(k.optJSONArray("maskEligibleMatches"),first)?:return null
                val raw=arrayObjects(linked.optJSONArray("priorMaskMatches"))?:return null
                if(matches.map{it.optString("identity")}!=raw.map{it.optString("identity")}||
                    localTrial==null||linked.optString("dominantTrialSignature")!=localTrial||
                    orbitalSignature(k.optJSONObject("dominantTrial"),"trialPeriodDays")!=localTrial)return null
                val selected=orbitalSignature(mask?.optJSONObject("mask"))?:return null
                val basis=k.optString("maskBasis")
                if(mask?.optString("maskBasis")!=basis)return null
                if(basis=="LOCAL_A_EPHEMERIS"){
                    if(matches.none{exactInt(it.opt("ratio"))==1}||selected!=localTrial)return null
                }else if(basis=="PRIOR_CATALOG_ALIAS"){
                    val alias=matches.singleOrNull{(exactInt(it.opt("ratio"))?:0)>1}
                    if(linked.opt("trustedCatalogHasDirect")!=false||alias==null||
                        matches.any{exactInt(it.opt("ratio"))==1}||alias.optString("orbitSignature")!=selected)return null
                }else return null
                refsNeeded.add(ref)
                return selected
            }
            if(failedKnownMask){
                val gate=detail("STANDARD_FIXED_B_AND_MORPHOLOGY")
                val failure=knownMask?.optString("localNumericalDecision").orEmpty()
                if(!observedRejectedGate(gate,failure))why.add("KNOWN_MASK_LOCAL_GATE_UNAVAILABLE")
                val cat=detail("CATALOG_ASSOCIATION")
                if(cat?.optString("exofopCtoiStatus")!="CHECKED_HOST_ROWS"||
                    listOf("toi","confirmed","exoMastTce","exofopCtoiCount").any{exactInt(cat.opt(it))?.let{n->n>=0}!=true})
                    why.add("KNOWN_MASK_CATALOG_PROVIDER_UNVERIFIED")
                val mask=detail("RESIDUAL_CONTINUATION")
                val winner=grid?.let{JSONObject().put("periodDays",it.opt("winnerPeriodDays"))
                    .put("epochBtjd",it.opt("winnerEpochBtjd")).put("durationHours",it.opt("winnerDurationHours"))}
                val signature=verifyKnownMask(mask,orbitalSignature(winner))
                if(signature==null||mask?.optString("gateA")!="WITHIN"||mask.optString("gateB")!="WITHIN"||
                    exactInt(mask.opt("remainingA"))?.let{it>0}!=true||exactInt(mask.opt("remainingB"))?.let{it>0}!=true||
                    detail("PASS_BRANCH_END")?.optString("reason")!="RESIDUAL_MASK_POLICY_WITHIN"||
                    listOf("ASTROPY_REFIT","ALTERNATE_REFIT","SPATIAL_AND_EXTERNAL_VETTING").any{
                        detail(it)?.optString("reason")!="LOCAL_GATE_FAILED_PRIOR_EVENT_MASK_POLICY"})
                    why.add("KNOWN_CATALOG_MASK_CONTINUATION_UNVERIFIED")
                else previousMasks.add(signature)
            }else if(finalGate){
                val kind=decision.removePrefix("hunter1|")
                val gate=detail("STANDARD_FIXED_B_AND_MORPHOLOGY")
                if(!observedRejectedGate(gate,decision,nativeEclipsePhysics&&!nativeEclipseSpatial))
                    why.add("LOCAL_B_GATE_OBSERVATIONAL_SCOPE_UNVERIFIED")
                if(eclipseTerminal){
                    val physics=detail("ECLIPSE_PHYSICS_POLICY")
                    if(nativeEclipsePhysics){
                        if(!isNative||pass!=1||physics?.optString("scope")!=terminalEclipseScope||
                            physics.optString("status") !in setOf("NO_POSITIVE_SECONDARY_MEASURED","CONDITIONAL_MODEL_EVALUATED_NOT_CONFIRMATION")||
                            !physics.optString("canonicalReviewSha256").matches(identityPattern)||
                            (!nativeEclipseSpatial&&kind!="A_ECLIPSE_WARNING"))
                            why.add("ECLIPSE_OCCULTATION_POLICY_UNVERIFIED")
                    }else if(physics?.optString("scope")!="NOT_APPLICABLE"||!physics.isNull("status")||
                        isNative&&pass==1)why.add("ECLIPSE_OCCULTATION_POLICY_UNVERIFIED")
                }
                terminalGateDetail=gate
                val cat=detail("CATALOG_ASSOCIATION")
                if(cat?.optString("exofopCtoiStatus")!="CHECKED_HOST_ROWS"||
                    listOf("toi","confirmed","exoMastTce","exofopCtoiCount").any{exactInt(cat.opt(it))?.let{n->n>=0}!=true})
                    why.add("CATALOG_PROVIDER_SCOPE_UNVERIFIED")
                val stop=detail("TERMINAL_LOCAL_GATE")
                val requiredSkip=if(nativeEclipseSpatial)listOf("RESIDUAL_CONTINUATION") else
                    listOf("SPATIAL_AND_EXTERNAL_VETTING","RESIDUAL_CONTINUATION")
                if(stop?.optString("gateFailure")!=kind||stop.opt("canContinue")!=false||
                    stop.optString("eclipseReviewScope")!=(if(nativeEclipsePhysics)terminalEclipseScope else "NOT_APPLICABLE")||
                    detail("PASS_BRANCH_END")?.optString("reason")!=kind||
                    requiredSkip.any{detail(it)?.optString("reason")!=kind})
                    why.add("LOCAL_B_GATE_POLICY_STOP_UNVERIFIED")
            }else if(final&&!finalHarmonic){
                val branch=if(finalDuplicate)"DUPLICATE_REVIEW" else "A_BELOW_THRESHOLD"
                val skipped=if(finalDuplicate)conditional+listOf("ASTROPY_REFIT","ALTERNATE_REFIT") else conditional
                if(skipped.any{
                    val d=detail(it)
                    d?.optString("reason")!=branch||d.opt("continuesResidual")!=false
                })why.add("CONDITIONAL_SKIP_REASON_UNVERIFIED")
                if(detail("PASS_BRANCH_END")?.optString("reason")!=branch)
                    why.add("TERMINAL_REASON_MISMATCH")
                if(finalDuplicate){
                    val d=detail("DUPLICATE_MASK_POLICY")
                    duplicateSignatures=duplicateMaskSignatures(d?.optJSONArray("matchedMasks"))
                    duplicateTrial=orbitalSignature(d?.optJSONObject("dominantTrial"),"trialPeriodDays")
                    val winner=grid?.let{JSONObject().put("periodDays",it.opt("winnerPeriodDays"))
                        .put("epochBtjd",it.opt("winnerEpochBtjd")).put("durationHours",it.opt("winnerDurationHours"))}
                    if(pass<=1||duplicateSignatures==null||!previousMasks.containsAll(duplicateSignatures)||
                        duplicateTrial==null||duplicateTrial!=orbitalSignature(winner))
                        why.add("DUPLICATE_PREVIOUS_MASK_SCOPE_UNVERIFIED")
                }
            }else{
                val gate=detail("STANDARD_FIXED_B_AND_MORPHOLOGY")
                val covered=exactInt(gate?.opt("B_covered"))
                if(gate?.optString("B_status")!="REPEATED"||!gate.has("gateFailure")||!gate.isNull("gateFailure")||
                    covered==null||covered<1||exactInt(gate.opt("B_supported"))!=covered)
                    why.add("PRIOR_NUMERICAL_GATE_UNVERIFIED")
                val cat=detail("CATALOG_ASSOCIATION")
                if(cat?.optString("exofopCtoiStatus")!="CHECKED_HOST_ROWS"||
                    listOf("toi","confirmed","exoMastTce","exofopCtoiCount").any{exactInt(cat.opt(it))?.let{n->n>=0}!=true})
                    why.add("CATALOG_PROVIDER_SCOPE_UNVERIFIED")
                val spatial=detail("SPATIAL_AND_EXTERNAL_VETTING")
                val pix=arrayObjects(spatial?.optJSONArray("pixelStatusReceipts"))
                val catalogRows=arrayObjects(spatial?.optJSONArray("fieldCatalogs"))
                val productRows=arrayObjects(record.optJSONArray("verifiedProducts"))
                if(spatial?.optString("reviewStatus")!="REVIEW_DIAGNOSTICS_ONLY_NOT_CONFIRMED"||
                    !spatial.optString("identitySha256").matches(identityPattern)||
                    !spatial.optString("reviewBytesSha256").matches(identityPattern)||
                    spatial.optString("fieldStatus")!="POSITIONAL_SCREENING_ONLY"||
                    spatial.optString("fieldCrowdingStatus") !in setOf("PASS","WARN","FAIL")||
                    !spatial.optString("fieldGaiaRosterSha256").matches(identityPattern)||
                    pix==null||productRows==null||pix.size!=productRows.size||
                    pix.map{it.optString("pairedLightCurveSha256") to exactInt(it.opt("sector"))}.toSet()!=
                        productRows.map{it.optString("sha256") to exactInt(it.opt("sector"))}.toSet()||
                    pix.any{it.optString("status") !in setOf("NEAR_TARGET","OFFSET_ALERT","CONTROL_ALERT")||
                        !it.optString("targetPixelSha256").matches(identityPattern)}||
                    catalogRows==null||catalogRows.size!=requiredCatalogs.size||
                    catalogRows.map{it.optString("catalog")}.toSet()!=requiredCatalogs||
                    catalogRows.any{it.opt("providerScopeReachedEnd")!=true||
                        it.optString("status") !in setOf("NO_ROWS_RETURNED_NOT_EXCLUSION","POSITIONAL_RESULTS_UNVERIFIED")})
                    why.add("SPATIAL_OR_EXTERNAL_PROVIDER_SCOPE_UNVERIFIED")
                val candidate=detail("PREHISTORY_CANDIDATE")
                val disposition=candidate?.optString("catalogDisposition").orEmpty()
                val eligible=disposition in setOf("KNOWN_UNCONFIRMED","CATALOGUED_HOST","NO_CATALOG_MATCH")
                val proofRef=candidate?.optString("candidateProofSha256").orEmpty()
                val proof=namedLink(proofRef,"PREHISTORY_CANDIDATE_RAW",pass)
                val raw=proof?.optJSONObject("candidateSummary")
                fun sameObjects(a:JSONObject?,b:JSONObject?,keys:List<String>) =
                    a!=null&&b!=null&&keys.all{sameJsonScalar(a.opt(it),b.opt(it))}
                fun sameRows(a:JSONArray?,b:JSONArray?,keys:List<String>):Boolean {
                    val left=arrayObjects(a);val right=arrayObjects(b)
                    return left!=null&&right!=null&&left.size==right.size&&left.indices.all{
                        sameObjects(left[it],right[it],keys)}
                }
                // Explicit unknown rosters can match for raw custody only;
                // the independent provider-completeness gate above still fails.
                val fieldCatalogsMatch = (raw?.has("fieldCatalogs")==true&&raw.isNull("fieldCatalogs")&&
                    spatial?.has("fieldCatalogs")==true&&spatial.isNull("fieldCatalogs")) ||
                    sameRows(raw?.optJSONArray("fieldCatalogs"),spatial?.optJSONArray("fieldCatalogs"),
                        listOf("catalog","status","providerScopeReachedEnd"))
                if(proof?.optString("candidateProofStatus")!="RAW_CANDIDATE_BYTES_AND_OPERATING_SCOPE_VERIFIED"||
                    raw==null||raw.optString("candidateBytesSha256")!=candidate?.optString("candidateBytesSha256")||
                    raw.optString("catalogDisposition")!=disposition||raw.opt("alertEligible")!=eligible||
                    !sameObjects(raw.optJSONObject("geometry"),candidate,listOf("period","epoch","duration"))||
                    !sameObjects(raw,gate,listOf("B_supported","B_covered"))||
                    !sameObjects(raw.optJSONObject("catalogCoverage"),cat,listOf("toi","confirmed","exoMastTce","exofopCtoiCount","exofopCtoiStatus"))||
                    raw.optString("spatialIdentitySha256")!=spatial?.optString("identitySha256")||
                    raw.optString("spatialStatus")!=spatial?.optString("reviewStatus")||
                    !sameObjects(raw,spatial,listOf("fieldStatus","fieldCrowdingStatus","fieldGaiaRosterSha256"))||
                    !sameRows(raw.optJSONArray("pixelStatusReceipts"),spatial?.optJSONArray("pixelStatusReceipts"),
                        listOf("sector","status","pairedLightCurveSha256","targetPixelSha256"))||
                    !fieldCatalogsMatch)
                    why.add("PREHISTORY_RAW_CANDIDATE_VERIFICATION_UNAVAILABLE")
                else refsNeeded.add(proofRef)
                if(candidate==null||candidate.optLong("tic")!=tic||exactInt(candidate.opt("pass"))!=pass||
                    candidate.opt("alertEligible")!=eligible||
                    disposition !in setOf("KNOWN_UNCONFIRMED","CATALOGUED_HOST","NO_CATALOG_MATCH",
                        "ARCHIVE_REDETECTED","TCE_REDETECTED","HARMONIC_REVIEW","CATALOG_EVENT_UNRESOLVED")||
                    !candidate.optString("candidateBytesSha256").matches(identityPattern)||
                    !sameJsonScalar(candidate.opt("period"),grid?.opt("winnerPeriodDays"))||
                    !sameJsonScalar(candidate.opt("epoch"),grid?.opt("winnerEpochBtjd"))||
                    !sameJsonScalar(candidate.opt("duration"),grid?.opt("winnerDurationHours"))||
                    listOf("period","epoch","duration").any{(candidate.opt(it) as? Number)?.toDouble()?.isFinite()!=true})
                    why.add("PREHISTORY_CANDIDATE_UNVERIFIED")
                else {accepted++;if(eligible)alerts++}
                val mask=detail("RESIDUAL_CONTINUATION")
                val localMask=candidate?.let{JSONObject().put("periodDays",it.opt("period"))
                    .put("epochBtjd",it.opt("epoch")).put("durationHours",it.opt("duration"))}
                if(finalHarmonic){
                    harmonicSignatures=trustedHarmonicSignatures(mask?.optJSONArray("trustedCatalogMatches"))
                    harmonicTrial=orbitalSignature(mask?.optJSONObject("dominantTrial"),"trialPeriodDays")
                    if(mask?.optString("reason")!="HARMONIC_ONLY_NO_RESIDUAL_MASK"||harmonicSignatures==null||
                        harmonicTrial==null||harmonicTrial!=orbitalSignature(localMask)||
                        disposition!="HARMONIC_REVIEW"||eligible||
                        detail("PASS_BRANCH_END")?.optString("reason")!="HARMONIC_REVIEW")
                        why.add("HARMONIC_ONLY_MASK_STOP_UNVERIFIED")
                }else {
                    val maskSignature=if(acceptedAliasMask)verifyKnownMask(mask,orbitalSignature(localMask))
                        else orbitalSignature(mask?.optJSONObject("mask"))
                    if(maskSignature==null||mask==null||
                        (!acceptedAliasMask&&(mask.optString("maskBasis")!="LOCAL_A_EPHEMERIS"||
                            maskSignature!=orbitalSignature(localMask)))||
                        exactInt(mask.opt("remainingA"))?.let{it>0}!=true||exactInt(mask.opt("remainingB"))?.let{it>0}!=true)
                        why.add("RESIDUAL_MASK_PROVENANCE_UNVERIFIED")
                    else previousMasks.add(maskSignature)
                    if(mask?.optString("gateA")!="WITHIN"||mask.optString("gateB")!="WITHIN"||
                        detail("PASS_BRANCH_END")?.optString("reason")!="RESIDUAL_MASK_POLICY_WITHIN")
                        why.add("RESIDUAL_CONTINUATION_UNVERIFIED")
                }
                val alternatePolicy=when{
                    !isNative->"NON_NATIVE_HARMONIC_REVIEW_DISABLED"
                    pass>1->"FIRST_PASS_ONLY_HARMONIC_REVIEW"
                    else->"HARMONIC_NOT_ALL_FAVOR"
                }
                if(!harmonicAlternative&&detail("ALTERNATE_REFIT")?.optString("reason")!=alternatePolicy)
                    why.add("ALTERNATE_REFIT_POLICY_UNVERIFIED")
            }
        }
        if(gridLanes.keys!=gridsNeeded)why.add("DECLARED_GRID_LANE_CLOSURE_UNVERIFIED")
        if(keyed.keys!=expected.keys||expected.any{(k,v)->keyed[k]?.optString("status")!=v})
            why.add("DECLARED_LANE_CLOSURE_UNVERIFIED")
        if(count!=accepted||alertCount!=alerts)why.add("PREHISTORY_DECISION_COUNT_MISMATCH")
        val refs=strings(record.optJSONArray("unpromotedEvidenceSha256"))
        val terminalBranch=when{duplicateTerminal->"DUPLICATE_REVIEW";harmonicTerminal->"HARMONIC_MASK_ONLY";gateTerminal->"LOCAL_B_GATE";else->"A_BELOW_THRESHOLD"}
        val linked=linkedReviews.orEmpty().singleOrNull{it.optString("terminalBranch")==terminalBranch}
        if(linked!=null)refsNeeded.add(linked.optString("sha256"))
        if(refs==null||refs.size!=refsNeeded.size||refs.toSet()!=refsNeeded||
            linkedReviews?.size!=refs.size||linkedReviews.map{it.optString("sha256")}.toSet()!=refsNeeded||
            linked==null||
            linked.optString("status")!="CONTENT_AND_OPERATING_SCOPE_MATCHED_NOT_SCIENTIFIC_COMPLETENESS"||
            linked.optString("terminalBranch")!=terminalBranch||exactInt(linked.opt("terminalPass"))!=passes||
            if(duplicateTerminal)strings(linked.optJSONArray("duplicateMaskSignatures"))!=duplicateSignatures||
                linked.optString("dominantTrialSignature")!=duplicateTrial
            else if(harmonicTerminal)strings(linked.optJSONArray("trustedHarmonicSignatures"))!=harmonicSignatures||
                linked.optString("dominantTrialSignature")!=harmonicTrial
            else linked.optString("standardGridIdentitySha256")!=gridPasses[passes]?.optString("spectrumIdentitySha256")||
                exactInt(linked.opt("astropyEstimableRanks"))!=exactInt(keyed[passes to "ASTROPY_REFIT"]?.optJSONObject("detail")?.opt("requested"))||
                exactInt(linked.opt("alternateEstimableRanks"))!=exactInt(keyed[passes to "ALTERNATE_REFIT"]?.optJSONObject("detail")?.opt("requested")))
            why.add("LINKED_REVIEW_CLOSURE_NOT_CERTIFIED")
        if(gateTerminal){
            val rb=linked?.optJSONObject("terminalB")
            val g=terminalGateDetail
            if(linked?.optString("terminalGateStatus")!=decision.removePrefix("hunter1|")||
                rb==null||g==null||rb.optString("status")!=g.optString("B_status")||
                exactInt(rb.opt("covered"))!=exactInt(g.opt("B_covered"))||
                exactInt(rb.opt("supported"))!=exactInt(g.opt("B_supported"))||
                exactInt(rb.opt("control"))!=exactInt(g.opt("B_controlHits")))
                why.add("LOCAL_B_GATE_RAW_RECEIPT_MISMATCH")
        }
        if(nativeEclipsePhysics){
            val physics=keyed[passes to "ECLIPSE_PHYSICS_POLICY"]?.optJSONObject("detail")
            val proof=linked?.optJSONObject("occultationProof")
            val expectedStatus=when(physics?.optString("status")){
                "NO_POSITIVE_SECONDARY_MEASURED"->"COMPLETE_CONDITIONAL_NO_POSITIVE_SECONDARY"
                "CONDITIONAL_MODEL_EVALUATED_NOT_CONFIRMATION"->"COMPLETE_CONDITIONAL_MODEL_RECOMPUTED_NOT_CONFIRMATION"
                else->null
            }
            if(proof==null||expectedStatus==null||proof.optString("status")!=expectedStatus||
                linked.optString("eclipseRawScope")!=terminalEclipseScope||
                proof.optString("canonicalReviewSha256")!=physics?.optString("canonicalReviewSha256")||
                (expectedStatus=="COMPLETE_CONDITIONAL_MODEL_RECOMPUTED_NOT_CONFIRMATION"&&
                    proof.optString("responseSha256")!=physics?.optString("responseSha256")))
                why.add("ECLIPSE_OCCULTATION_RAW_MODEL_OR_PROVIDER_UNVERIFIED")
            if(nativeEclipseSpatial){
                val spatial=keyed[passes to "SPATIAL_AND_EXTERNAL_VETTING"]?.optJSONObject("detail")
                val source=linked?.optJSONObject("eclipseSpatialProof")
                if(source?.optString("status")!="COMPLETE_POSITIONAL_DIAGNOSTICS_NOT_EXCLUSION"||
                    source.optString("identitySha256")!=spatial?.optString("identitySha256")||
                    source.optString("canonicalReviewSha256")!=spatial.optString("canonicalReviewSha256")||
                    source.optString("gaiaRosterSha256")!=spatial.optString("fieldGaiaRosterSha256"))
                    why.add("ECLIPSE_SPATIAL_RAW_PROVIDER_OR_MEASUREMENT_UNVERIFIED")
            }else if(linked?.opt("eclipseSpatialPolicySkipVerified")!=true)
                why.add("ECLIPSE_SPATIAL_POLICY_SKIP_UNVERIFIED")
        }
        val unit=if(build.matches(Regex("[0-9a-f]{40}"))&&rosterHash.matches(identityPattern)&&
            inputHash.matches(identityPattern)&&tic>0)hashText(JSONArray(listOf(build,rosterHash,inputHash,
                campaign,record.optString("seedPair"),tic)).toString()) else null
        opportunitySink?.invoke(conditionalLaneOpportunity(record,expected,keyed,gridLanes,gridsNeeded,
            why,passes,isNative,campaign))
        return JSONObject().put("schema","SINTESYS_HUNTER_OPERATIONAL_BINARY_ENDPOINT_V1")
            .put("scope","FIXED_OPERATIONAL_POLICY_PRE_HISTORY_NOT_RANKABLE_NOT_CALIBRATION")
            .put("status",when{campaign=="SINGLE_DIP_REVIEW"||decision=="hunter1|CAMPAIGN_OUT_OF_SCOPE"->"OUT_OF_SCOPE"
                why.isEmpty()->"COMPLETE_FIXED_OPERATIONAL_POLICY"
                else->"INCOMPLETE"})
            .put("binaryDecision",if(why.isEmpty())if(alerts>0)1 else 0 else JSONObject.NULL)
            .put("preHistoryOperationalAlertEligibleCount",alertCount?:JSONObject.NULL)
            .put("unitIdentitySha256",unit?:JSONObject.NULL)
            .put("attemptPlanIdentitySha256",if(unit!=null&&products!=null&&
                (adaptiveEnabled==false||adaptiveBinding!=null))hashText("$unit:$products:${adaptiveBinding?:"FIXED_SEED"}") else JSONObject.NULL)
            .put("adaptiveSelectedPlanBindingSha256",adaptiveBinding?:JSONObject.NULL)
            .put("adaptiveScope",if(adaptiveEnabled==true)"SELECTED_PRODUCTION_PLAN_ONLY_OTHER_METADATA_NOT_SEARCHED" else "FIXED_SEED_PLAN_ONLY")
            .put("sourceManifestVerificationRequired",true)
            .put("linkedReviewBytesVerificationRequired",true)
            .put("reasons",JSONArray(why.toList())).put("rankableStatisticId",JSONObject.NULL)
            .put("completeFamilyMaximum",JSONObject.NULL).put("calibrationEligible",false)
            .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
    }

    /** Project the existing authoritative expected-route verifier, without
     * replacing its gates or replaying a search. A verified receipt route
     * is not a calibrated statistic or independently reconstructed input. */
    private fun conditionalLaneOpportunity(record:JSONObject,
        expected:Map<Pair<Int,String>,String>,actual:Map<Pair<Int?,String>,JSONObject>,
        grids:Map<Pair<Int?,String>,JSONObject>,neededGrids:Set<Pair<Int?,String>>,
        reasons:Set<String>,passes:Int,native:Boolean,campaign:String):JSONObject {
        val scope="CONDITIONAL_SELECTED_ATTEMPT_RECEIPT_OPPORTUNITIES_NOT_FULL_SEARCH_FAMILY"
        val routeClosed=reasons.isEmpty()&&passes>0&&campaign in setOf("INDEX_ROSTER","NO_RECORDED_EVENTS","KNOWN_HOST_RESIDUALS")
        val nativeOnly=setOf("SHORT_REVIEW_ONLY","ULTRA_REVIEW_ONLY","SHORT_FIXED_B_REVIEW","ULTRA_FIXED_B_REVIEW",
            "DENSE_PHASE_REVIEW_ONLY","DENSE_PHASE_A_ONLY_NOMINATION","DENSE_PHASE_FIXED_B_REVIEW",
            "COHERENT_A_ONLY_NOMINATION","COHERENT_FIXED_B_REVIEW")
        val firstOnly=setOf("DENSE_PHASE_REVIEW_ONLY","DENSE_PHASE_A_ONLY_NOMINATION","DENSE_PHASE_FIXED_B_REVIEW",
            "COHERENT_A_ONLY_NOMINATION","COHERENT_FIXED_B_REVIEW")
        val absentConditional=setOf("POLICY_SKIPPED_AFTER_DISCOVERY_GATE","POLICY_SKIPPED_AFTER_DUPLICATE_MASK",
            "POLICY_SKIPPED_AFTER_KNOWN_CATALOG_MASK","POLICY_SKIPPED_AFTER_LOCAL_B_GATE",
            "NOT_APPLICABLE_TO_NOMINATION_POLICY","NO_ESTIMABLE_NOMINATION")
        val executedActions=setOf("RETURNED_ADMITTED_SERIES","RETURNED_CATALOG_COVERAGE","FIXED_B_REVIEW_RETURNED",
            "RANKS_RETURNED","REVIEW_RECEIPTS_RETAINED","NUMERICAL_GATE_RETURNED","RETURNED_REVIEW",
            "MASK_DATA_POLICY_EVALUATED","RESIDUAL_CONTINUES","WORKER_BRANCH_RETURNED",
            "MATCHED_PREVIOUS_MASK","VERIFIED_PRIOR_CATALOG_MASK_SELECTED","LOCAL_B_GATE_STOP_NO_MASK",
            "POLICY_STOPPED_HARMONIC_ONLY","FIXED_A_MODEL_REVIEW_RETURNED","REVIEW_RETURNED","CANDIDATE_RETURNED")
        val gridNames=setOf("STANDARD","SHORT_REVIEW_ONLY","ULTRA_REVIEW_ONLY","DENSE_PHASE_REVIEW_ONLY")
        val windowAbsence=setOf("NO_ELIGIBLE_WINDOW","NOT_RUN_NO_ELIGIBLE_WINDOW")
        fun declaredOutside(pass:Int?,lane:String)=pass!=null&&(
            pass==0&&(lane=="MONO_SCREEN"&&campaign!="SINGLE_DIP_REVIEW"||
                lane=="CAMPAIGN_PREFLIGHT"&&campaign=="INDEX_ROSTER")||
            pass in 1..passes&&(lane in nativeOnly&&campaign=="INDEX_ROSTER"||
                lane in firstOnly&&native&&pass>1))
        fun standardGateSpans(pass:Int?):Pair<Double,Double>? {
            if(pass==null||pass!=passes||record.optString("workerScientificDecision")!="hunter1|RESIDUAL_INSUFFICIENT"||
                grids.containsKey(pass to "STANDARD"))return null
            val standard=actual[pass to "STANDARD"]?:return null
            val detail=standard.optJSONObject("detail")?:return null
            val end=actual[pass to "PASS_BRANCH_END"]?:return null
            if(standard.optString("status")!="NO_ELIGIBLE_WINDOW"||detail.optString("reason")!="STANDARD_PERIOD_WINDOW_UNAVAILABLE"||
                end.optString("status")!="WORKER_BRANCH_RETURNED"||end.optJSONObject("detail")?.optString("reason")!="RESIDUAL_INSUFFICIENT")return null
            val a=measured(detail,"discoverySpanDays")?.takeIf{it>0}?:return null
            val b=measured(detail,"validationSpanDays")?.takeIf{it>0}?:return null
            return (a to b).takeIf{com.synthesis.engine.xilon.HunterResiduals.periodWindow(a,b,pass)==null}
        }
        fun windowAvailable(pass:Int?,lane:String):Boolean? {
            if(pass==null||pass<=0||lane !in setOf("SHORT_REVIEW_ONLY","SHORT_FIXED_B_REVIEW","ULTRA_REVIEW_ONLY","ULTRA_FIXED_B_REVIEW"))return null
            val standard=grids[pass to "STANDARD"]
            val spans=if(standard==null)standardGateSpans(pass) else {
                if(!completedGrid(standard))return null
                val a=measured(standard,"discoverySpanDays")?.takeIf{it>0}?:return null
                val b=measured(standard,"validationSpanDays")?.takeIf{it>0}?:return null
                (a to b).takeIf{com.synthesis.engine.xilon.HunterResiduals.periodWindow(a,b,pass)!=null}
            }?:return null
            val (a,b)=spans
            return if(lane.startsWith("SHORT"))com.synthesis.engine.xilon.HunterResiduals.periodWindow(a,b,pass,shortBand=true)!=null
                else com.synthesis.engine.xilon.HunterResiduals.ultraWindow(a,b,pass)!=null
        }
        fun predecessor(lane:String,pass:Int?)=when(lane){
            "CAMPAIGN_PREFLIGHT","PHOTOMETRY_A","PHOTOMETRY_B","MONO_SCREEN"->"CAMPAIGN_PREFLIGHT_AND_SELECTED_OBSERVATION_POLICY"
            "STANDARD"->if(pass==1)"ADMITTED_A_AND_B_GEOMETRY" else "PRIOR_WITHIN_MASK_AND_CONTINUED_PASS"
            "SHORT_REVIEW_ONLY","ULTRA_REVIEW_ONLY"->"NATIVE_STANDARD_SPANS_AND_PASS_WINDOW_POLICY"
            "SHORT_FIXED_B_REVIEW","ULTRA_FIXED_B_REVIEW"->"CORRESPONDING_A_GRID_OR_PROVEN_WINDOW_ABSENCE"
            "DENSE_PHASE_REVIEW_ONLY","DENSE_PHASE_A_ONLY_NOMINATION","DENSE_PHASE_FIXED_B_REVIEW"->"NATIVE_FIRST_PASS_STANDARD_AND_DENSE_A_NOMINATION"
            "COHERENT_A_ONLY_NOMINATION","COHERENT_FIXED_B_REVIEW"->"NATIVE_FIRST_PASS_STANDARD_SEED_AND_DISCOVERY_ONLY_NOMINATION"
            "ASTROPY_REFIT","ALTERNATE_REFIT"->"SELECTED_STANDARD_A_RANKS_AND_BRANCH_OR_HARMONIC_POLICY"
            "DUPLICATE_MASK_POLICY","KNOWN_MASK_POLICY","CATALOG_ALIAS_MASK_APPLIED","REJECTED_RESIDUAL_PASS"->"EXACT_PRIOR_MASK_OR_TRUSTED_CATALOG_EVENT_RECEIPT"
            "STANDARD_FIXED_B_AND_MORPHOLOGY","TERMINAL_LOCAL_GATE"->"STANDARD_A_QUALIFICATION_AND_FIXED_B_OBSERVATIONS"
            "CATALOG_ASSOCIATION"->"STANDARD_A_QUALIFICATION_AND_CATALOG_PROVIDER_COVERAGE"
            "HARMONIC_MODEL_REVIEW","ECLIPSE_PHYSICS_POLICY","SPATIAL_AND_EXTERNAL_VETTING","PREHISTORY_CANDIDATE"->"FIXED_A_LOCAL_GATE_AND_CONDITIONAL_MODEL_PROVIDER_OR_CANDIDATE_PROOF"
            "RESIDUAL_CONTINUATION","PASS_BRANCH_END"->"LOCAL_GATE_CANDIDATE_OR_TRUSTED_MASK_AND_EXPLICIT_BRANCH_END"
            else->"LINKED_REVIEW_SCOPE_OR_UNRESOLVED_PREDECESSOR"
        }
        val union=linkedSetOf<Pair<Int?,String>>()
        expected.keys.forEach{union.add(it.first to it.second)}
        union.addAll(actual.keys);union.addAll(grids.keys);union.addAll(neededGrids)
        val rows=JSONArray()
        for((pass,lane) in union.sortedWith(compareBy<Pair<Int?,String>>{it.first ?: -1}.thenBy{it.second})){
            val row=actual[pass to lane]
            val observed=row?.optString("status")?.takeIf{it.isNotBlank()}
            val predicted=pass?.let{expected[it to lane]}
            val grid=grids[pass to lane]
            val same=observed!=null&&observed==predicted
            val linkedGrid=grid!=null&&row?.optJSONObject("detail")?.let{sameGridEvidenceFields(grid,it)}==true&&
                observed=="GRID_RETURNED_COMPLETE"&&completedGrid(grid)
            val outside=observed=="NOT_APPLICABLE_TO_DECLARED_POLICY"&&declaredOutside(pass,lane)
            val bandScope=lane in setOf("SHORT_REVIEW_ONLY","SHORT_FIXED_B_REVIEW","ULTRA_REVIEW_ONLY","ULTRA_FIXED_B_REVIEW")
            val blockedByStandard=native&&bandScope&&observed=="NOT_VISITED_BEFORE_PASS_BRANCH_END"&&standardGateSpans(pass)!=null
            val availability=if(observed in windowAbsence||blockedByStandard)windowAvailable(pass,lane) else null
            val category=when {
                outside->"NOT_PART_OF_DECLARED_POLICY"
                blockedByStandard&&availability==true->"STANDARD_WINDOW_GATE_SKIPPED_AVAILABLE_BAND_FROM_DECLARED_SPANS"
                blockedByStandard&&availability==false->"STANDARD_WINDOW_GATE_SKIPPED_UNAVAILABLE_BAND_FROM_DECLARED_SPANS"
                observed in windowAbsence && availability==true->"REQUIRED_WINDOW_ABSENCE_CONTRADICTS_DECLARED_SPANS"
                observed in windowAbsence && availability==false&&routeClosed&&same->"VERIFIED_CONDITIONAL_WINDOW_ABSENCE"
                observed in windowAbsence->"CONDITIONAL_WINDOW_ABSENCE_UNVERIFIED"
                observed in absentConditional && routeClosed&&same->"VERIFIED_STRUCTURAL_ABSENCE_ON_CLOSED_RECEIPT_ROUTE"
                observed=="NOT_APPLICABLE_TO_DECLARED_POLICY"&&routeClosed&&same->"VERIFIED_POLICY_ACTION_NOT_APPLICABLE"
                linkedGrid->"EXECUTED_GRID_RECEIPT_LINKED_NOT_SOURCE_REPLAY"
                observed in executedActions&&routeClosed&&same->"EXECUTED_POLICY_ACTION_ON_CLOSED_RECEIPT_ROUTE"
                observed in executedActions->"RETURNED_ACTION_BUT_REQUIRED_ROUTE_UNVERIFIED"
                else->"REQUIRED_OR_CONDITIONAL_LANE_UNAVAILABLE_UNVISITED_OR_UNVERIFIED"
            }
            val raw=if(lane in gridNames&&linkedGrid) {
                val status=grid!!.optJSONObject("windowCountCheckpointEvidence")
                val count=gridCount(grid,"requestedGridPoints")
                val measured=exactInt(status?.opt("positiveFiniteOrdinals"))
                val zero=exactInt(status?.opt("estimableZeroOrdinals"))
                val noWindow=exactInt(status?.opt("noEstimableWindowOrdinals"))
                val invalid=exactInt(status?.opt("untrustworthyOrdinals"))
                val unknown=exactInt(status?.opt("unknownOrdinals"))
                if(!recordedOrderedGrid(grid)||grid.optJSONObject("orderedScoreReadback")?.optString("sourceBytesRetention")!=
                    "INDEPENDENT_CONTENT_ADDRESSED_RAW_ARCHIVE_V1"||
                    status==null||status.optString("schema")!="HUNTER_WINDOW_COUNT_RETAINED_SUMMARY_V2"||
                    status.optString("status")!="INDEPENDENT_RAW_STATUS_ARCHIVE_VERIFIED"||
                    status.optJSONObject("rawStatusArchive")?.optString("scoreArchiveIdentitySha256")!=
                        grid.optJSONObject("orderedScoreReadback")?.optJSONObject("rawArchive")?.optString("identitySha256")||
                    count==null||exactInt(status.opt("evaluatedOrdinals"))!=count||
                    listOf(measured,zero,noWindow,invalid,unknown).any{it==null||it<0}||
                    listOf(measured,zero,noWindow,invalid,unknown).sumOf{it?.toLong()?:-1L}!=count.toLong())
                    "LOCAL_RAW_STATUS_UNAVAILABLE_OR_DECLARATION_INVALID"
                else if(invalid!=0||unknown!=0||status.opt("allOrdinalsStatusKnownAndArithmeticValid")!=true)
                    "LOCAL_RAW_STATUS_DECLARED_UNTRUSTWORTHY_OR_UNKNOWN_ORDINALS"
                else if(measured==0&&zero==0)"LOCAL_RAW_STATUS_DECLARED_NO_ESTIMABLE_ORDINAL"
                else "LOCAL_RAW_MEASURABLE_ORDINALS_DECLARED_REQUIRE_ARCHIVE_READBACK_NOT_FAMILY_RANK"
            }else if(lane in gridNames)"LOCAL_RAW_STATUS_UNAVAILABLE_OR_NOT_APPLICABLE" else "NOT_A_GLOBAL_GRID_STATISTIC"
            rows.put(JSONObject().put("pass",pass?:JSONObject.NULL).put("lane",lane)
                .put("expectedReceiptStatus",predicted?:JSONObject.NULL).put("observedReceiptStatus",observed?:JSONObject.NULL)
                .put("category",category).put("predecessorPolicy",predecessor(lane,pass))
                .put("predecessorReceiptRouteVerified",routeClosed&&same)
                .put("bandWindowAvailableFromDeclaredSpans",availability?:JSONObject.NULL)
                .put("localRawStatus",raw).put("requiresIndependentRawInputAndArchiveReadback",true)
                .put("rawInputReplayVerified",false).put("rankableStatistic",JSONObject.NULL))
        }
        return JSONObject().put("schema","HUNTER_CONDITIONAL_TERMINAL_OPPORTUNITIES_V1").put("scope",scope)
            .put("campaign",campaign).put("selectedPlanOnly",true).put("currentAttemptOnly",true)
            .put("operationalReceiptRouteClosed",routeClosed).put("routeReasons",JSONArray(reasons.toList()))
            .put("lanes",rows).put("independentRawFitsAndCadencePreimage",JSONObject.NULL)
            .put("independentSourceSearchReplay",JSONObject.NULL).put("frozenDevelopmentControlScoreMapping",JSONObject.NULL)
            .put("rankableStatisticId",JSONObject.NULL).put("completeFamilyMaximum",JSONObject.NULL)
            .put("calibrationEligible",false).put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
    }

    /** Export-time independent local byte re-verification. Manifests are
     * streamed once per digest; exact member lookup uses fixed-width records.
     * No FITS/astronomical truth, null adjudication, or independence claimed. */
    class OperationalExportVerifier(private val outcomeRoot:File?, private val reviewRoot:File?) {
        private data class Manifest(val path:java.nio.file.Path,val size:Long,val modified:Long,val start:Long,
            val input:String,val campaign:String,val pair:String,val policy:String,val revision:String,
            val writer:Map<String,String>,val eligible:Int,val withheld:Int)
        private val manifests=mutableMapOf<String,Manifest?>()
        private fun manifest(hash:String):Manifest? {
            if(outcomeRoot==null||!hash.matches(identityPattern))return null
            return manifests.getOrPut(hash){
                val path=outcomeRoot.toPath().resolve("rosters").resolve("$hash.roster")
                try {
                    if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||fileSha(path)!=hash)return@getOrPut null
                    val size=Files.size(path);val modified=Files.getLastModifiedTime(path).toMillis()
                    java.io.RandomAccessFile(path.toFile(),"r").use{r->
                        if(r.readUTF()!="SINTESYS_OPERATIONAL_ROSTER_V1")return@getOrPut null
                        val input=r.readUTF();val campaign=r.readUTF();val pair=r.readUTF()
                        val policy=r.readUTF();val revision=r.readUTF()
                        val buildCount=r.readInt()
                        if(buildCount !in 0..64)return@getOrPut null
                        val writer=linkedMapOf<String,String>();var previousKey=""
                        repeat(buildCount){
                            val k=r.readUTF();val v=r.readUTF()
                            if(k.isBlank()||k<=previousKey)return@getOrPut null
                            writer[k]=v;previousKey=k
                        }
                        val a=r.readInt();val b=r.readInt();val start=r.filePointer
                        val total=a.toLong()+b
                        if(a<0||b<0||total*9!=size-start)return@getOrPut null
                        var previous=0L;var admitted=0L;var n=0L
                        while(n<total){
                            val tic=r.readLong();val status=r.readUnsignedByte()
                            if(tic<=previous||status !in 0..1)return@getOrPut null
                            if(status==1)admitted++
                            previous=tic;n++
                        }
                        if(admitted!=a.toLong()||r.filePointer!=size||Files.size(path)!=size||
                            Files.getLastModifiedTime(path).toMillis()!=modified)return@getOrPut null
                        Manifest(path,size,modified,start,input,campaign,pair,policy,revision,writer.toMap(),a,b)
                    }
                }catch(_:IOException){null}
            }
        }
        fun verify(record:JSONObject):Boolean {
            val plan=record.optJSONObject("selectedPlan")?:return false
            val roster=plan.optJSONObject("operationalRosterIdentity")?:return false
            val m=manifest(roster.optString("identitySha256"))?:return false
            val writer=record.optJSONObject("receiptWriterBuild")?:return false
            val fields=writer.keys().asSequence().associateWith{k->writer.opt(k)?.let{
                if(it==JSONObject.NULL)"NULL" else it.javaClass.simpleName+":"+it.toString()
            }?:"ABSENT"}
            val position=exactLong(plan.opt("rosterRecordOrdinal"))?:return false
            if(m.input!=record.optString("inputIdentity")||m.campaign!=record.optString("campaign")||
                m.pair!=record.optString("seedPair")||m.policy!=roster.optString("policy")||
                m.revision!=roster.optString("analysisRevision")||m.writer!=fields||
                m.eligible!=exactInt(roster.opt("eligibleCount"))||m.withheld!=exactInt(roster.opt("withheldByEbPolicyCount"))||
                position<0||position>=m.eligible.toLong()+m.withheld)return false
            try {
                if(!Files.isRegularFile(m.path,LinkOption.NOFOLLOW_LINKS)||Files.size(m.path)!=m.size||
                    Files.getLastModifiedTime(m.path).toMillis()!=m.modified)return false
                java.io.RandomAccessFile(m.path.toFile(),"r").use{r->
                    r.seek(m.start+position*9)
                    if(r.readLong()!=record.optLong("tic")||r.readUnsignedByte()!=1)return false
                }
            }catch(_:IOException){return false}
            // Recompute closure from the actual current linked bytes, not a
            // stored summary. Under memory pressure defer trust; raw stays.
            val links=linkedReviewChecks(record,reviewRoot,{}, {true}) {size->
                val runtime=Runtime.getRuntime()
                val spare=runtime.maxMemory()-(runtime.totalMemory()-runtime.freeMemory())
                spare>=size.toLong()*8+4L*1024*1024
            }
            val copied=JSONObject(record.toString())
            copied.optJSONObject("terminalFamilyEndpoint")?.put("linkedReviewVerification",links)?:return false
            return validOperationalBinaryForExport(copied)
        }
    }

    /** Do not export caller-supplied operational scores as trusted. */
    fun validOperationalBinaryForExport(record:JSONObject,verifier:OperationalExportVerifier?=null):Boolean {
        if(!record.has("operationalBinaryEndpoint"))return !record.has("conditionalTerminalOpportunity")
        val saved=record.optJSONObject("operationalBinaryEndpoint")?:return false
        var opportunity:JSONObject?=null
        val sink:((JSONObject)->Unit)?=if(record.has("conditionalTerminalOpportunity")) { value->opportunity=value } else null
        val computed=operationalBinaryEndpoint(record,sink)
        if(record.has("conditionalTerminalOpportunity")&&
            !sameGridValue(record.optJSONObject("conditionalTerminalOpportunity"),opportunity))return false
        val same=saved.keys().asSequence().toSet()==computed.keys().asSequence().toSet() &&
            computed.keys().asSequence().all { key ->
                if(key=="reasons")strings(saved.optJSONArray(key))==strings(computed.optJSONArray(key))
                else saved.opt(key)==computed.opt(key)
            }
        return same&&(saved.optString("status")!="COMPLETE_FIXED_OPERATIONAL_POLICY"||verifier==null||verifier.verify(record))
    }

    /** Legacy target records lacking this field remain historical evidence.
     * Current endpoint records can never export a claimed rankable family
     * maximum, fabricated calibration status or mismatched scope as trusted. */
    fun validTerminalEndpointForExport(record:JSONObject):Boolean {
        if(!record.has("terminalFamilyEndpoint"))return true
        val e=record.optJSONObject("terminalFamilyEndpoint")?:return false
        if(e.optString("schema")!="SINTESYS_HUNTER_TERMINAL_FAMILY_ENDPOINT_V1"||
            e.optString("scope")!="ACTUAL_OPERATIONAL_ATTEMPT_NOT_CERTIFIED_FROZEN_CALIBRATION_FAMILY"||
            e.optString("status") !in setOf("OUT_OF_SCOPE","INCOMPLETE","UNRESOLVED")||
            !e.has("rankableStatisticId")||!e.isNull("rankableStatisticId")||
            !e.has("completeFamilyMaximum")||!e.isNull("completeFamilyMaximum")||
            e.opt("calibrationEligible")!=false||e.optString("fapStatus")!="UNAVAILABLE_NOT_ESTIMATED"||
            e.optString("operationalDecisionScope")!="DESCRIPTIVE_NOT_NULL_LABEL_OR_UNCENSORED_STATISTIC"||
            !e.has("inputIdentitySha256")||e.opt("inputIdentitySha256")!=record.opt("inputIdentitySha256")||
            record.optString("inputIdentitySha256")!=hashText(record.optString("inputIdentity"))||
            !e.has("workerScientificDecision")||e.opt("workerScientificDecision")!=record.opt("workerScientificDecision")||
            e.optString("operationalObservationStatus").isBlank())return false
        // Metadata-only preimage claims can be checked again without raw
        // photometry. Legacy envelopes lacking this new field stay historical.
        if(e.has("gridInputMetadataPreimageBinding")){
            val saved=e.optJSONObject("gridInputMetadataPreimageBinding")?:return false
            val trace=record.optJSONObject("analysisLaneTrace")?:return false
            val reconstructed=gridInputMetadataPreimage(record,trace,e.optJSONObject("adaptivePlan"))
            if(!sameGridValue(saved,reconstructed))return false
        }
        val (productHash,productStatus)=productBinding(record)
        if(!e.has("selectedProductBindingSha256")||e.opt("selectedProductBindingSha256")!=(productHash?:JSONObject.NULL)||
            e.optString("productBindingStatus")!=productStatus)return false
        val outOfScope=record.optString("workerScientificDecision")=="hunter1|CAMPAIGN_OUT_OF_SCOPE"
        if((e.optString("status")=="OUT_OF_SCOPE")!=outOfScope)return false
        if(!outOfScope&&(productHash==null||record.optString("event") !in setOf(
            "WORKER_RETURNED_PRECOMMIT","CURSOR_COMMITTED"))&&e.optString("status")!="INCOMPLETE")return false
        val why=strings(e.optJSONArray("reasons"))?:return false
        if("NO_APPROVED_HOMOGENEOUS_UNCENSORED_FULL_FAMILY_STATISTIC" !in why||
            "OPERATIONAL_ROSTER_NOT_FROZEN_CALIBRATION_FRAME" !in why)return false
        if(arrayObjects(e.optJSONArray("unresolvedLanes"))==null||arrayObjects(e.optJSONArray("linkedReviewVerification"))==null)
            return false
        // A modern endpoint's trace-derived closure must be reproducible. A
        // caller must not suppress missing lanes, change incomplete status or
        // erase a documented reason. The stored link statuses do not prove the
        // underlying review bytes; those still require independent custody.
        if(e.has("gridInputMetadataPreimageBinding")) {
            val trace=record.optJSONObject("analysisLaneTrace")?:return false
            val links=e.optJSONArray("linkedReviewVerification")?:return false
            val closure=terminalClosure(record,trace,e.optJSONObject("adaptivePlan"),links,productHash,productStatus)
            if(e.optString("status")!=closure.status||why!=closure.reasons||
                !sameGridValue(e.optJSONArray("unresolvedLanes"),JSONArray(closure.unresolved)))return false
        }
        if(!e.has("operationalAlertEligibleBeforeHistoryCount")||!e.has("operationalAlertEligibleBeforeHistory"))return false
        // A caller cannot turn a catalogued candidate into an eligible alert,
        // or an unavailable observation into zero, merely by modifying the
        // descriptive endpoint. Bind it to the worker's pre-history count.
        if(!record.has("preHistoryOperationalAlertEligibleCount"))return false
        val raw=record.opt("preHistoryOperationalAlertEligibleCount")
        val rawCount=exactInt(raw)
        val candidates=exactInt(record.opt("workerCandidateCountBeforeHistory"))
        if(raw!=JSONObject.NULL&&(rawCount==null||candidates==null||rawCount !in 0..candidates))return false
        val (expectedCount,expectedStatus)=descriptiveObservation(record,rawCount,productHash)
        return (if(expectedCount==null)e.isNull("operationalAlertEligibleBeforeHistoryCount")
                else exactInt(e.opt("operationalAlertEligibleBeforeHistoryCount"))==expectedCount)&&
            e.opt("operationalAlertEligibleBeforeHistory")== (expectedCount?.let{it>0}?:JSONObject.NULL)&&
            e.optString("operationalObservationStatus")==expectedStatus
    }

    data class ReadSummary(val directoryPresent: Boolean, var verified: Long = 0, var rejected: Long = 0,
                           var unreadableShards: Int = 0, var oversized: Long = 0)
    /** One immutable receipt at a time; oversized/corrupt records stay on
     * disk and are counted explicitly. This is a live scan, not a frozen roster. */
    fun forEachVerified(root: File?, consume: (String,String) -> Boolean): ReadSummary {
        val dir=root?.toPath()
        val stats=ReadSummary(dir != null && Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS))
        if (!stats.directoryPresent || dir == null) return stats
        val maxBytes=8*1024*1024
        for (i in 0..255) {
            val prefix="%02x".format(i)
            val shard=dir.resolve(prefix)
            if (!Files.exists(shard,LinkOption.NOFOLLOW_LINKS)) continue
            if (!Files.isDirectory(shard,LinkOption.NOFOLLOW_LINKS)) { stats.unreadableShards++; continue }
            val stream=try { Files.newDirectoryStream(shard,"*.json") }
                catch(_:IOException){stats.unreadableShards++;continue}
            try {
                stream.use { files ->
                    for(path in files) {
                        val name=path.fileName.toString()
                        val hash=name.removeSuffix(".json")
                        if (!hash.matches(Regex("[0-9a-f]{64}")) || !hash.startsWith(prefix) ||
                            !Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)) { stats.rejected++; continue }
                        // A single record over this defensive export memory limit is
                        // not silently truncated; the raw file remains conserved.
                        val size=try{Files.size(path)}catch(_:IOException){stats.rejected++;continue}
                        if(size>maxBytes){stats.oversized++;continue}
                        val bytes=try {
                            Files.newInputStream(path).use { stream ->
                                val out=ByteArrayOutputStream()
                                val buffer=ByteArray(8192)
                                var n=stream.read(buffer)
                                while(n>=0 && out.size()+n<=maxBytes) { out.write(buffer,0,n);n=stream.read(buffer) }
                                if(n>=0) null else out.toByteArray()
                            }
                        } catch(_:IOException){stats.rejected++;continue}
                        if(bytes==null){stats.oversized++;continue}
                        val actual=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){ "%02x".format(it) }
                        if(actual!=hash){stats.rejected++;continue}
                        // Do not catch output writer failures: a partial export is not a successful export.
                        val raw=try { Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString() }
                            catch(_:java.nio.charset.CharacterCodingException){stats.rejected++;continue}
                        if (consume(hash,raw)) stats.verified++ else stats.rejected++
                    }
                }
            } catch(_:java.nio.file.DirectoryIteratorException){ stats.unreadableShards++ }
            // Other IO errors, including output failures, propagate to the exporter.
        }
        return stats
    }
    /** Recover the terminal receipt from the exact durable precommit recorded
     * by the same transaction that advanced the scientific cursor.
     * A retry after a process death must not repeat the committed science.
     * The derived bytes are deterministic on the same JSON implementation. */
    fun committedFromPrecommit(
        root: File, precommitSha: String, tic: Long, campaign: String,
        seedPair: String, sourceDigest: String, checkActive:()->Unit={},
    ): ByteArray {
        require(precommitSha.matches(Regex("[0-9a-f]{64}")) && tic > 0)
        val path = root.toPath().resolve(precommitSha.take(2)).resolve("$precommitSha.json")
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > 8L * 1024 * 1024)
            throw IOException("Missing or oversized Hunter precommit")
        val bytes = Files.readAllBytes(path)
        val actual = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        if (actual != precommitSha) throw IOException("Hunter precommit integrity")
        val record = try {
            JSONObject(Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString())
        } catch (e: Exception) {
            throw IOException("Invalid Hunter precommit", e)
        }
        if (record.optString("schema") != "SINTESYS_HUNTER_TARGET_OUTCOME_V1" ||
            record.optString("event") != "WORKER_RETURNED_PRECOMMIT" ||
            !record.isNull("relatedPrecommitSha256") ||
            record.optLong("tic") != tic || record.optString("campaign") != campaign ||
            record.optString("seedPair") != seedPair || record.optString("inputIdentity") != sourceDigest)
            throw IOException("Hunter precommit scope mismatch")
        // Historical precommits remain unchanged; new research receipts must
        // still possess their retained bytes before releasing the cursor link.
        if(record.has("rawGridCustodyProtocol")||record.has("rawWindowStatusCustodyProtocol")||hasRetainedWindowV2Claim(record))
            verifyDurableGridCustody(root,record,checkActive)
        return record.put("event", "CURSOR_COMMITTED")
            .put("relatedPrecommitSha256", precommitSha).toString().toByteArray(Charsets.UTF_8)
    }

    fun build(
        tic: Long, campaign: String, seedPair: String, sourceDigest: String, writer: JSONObject,
        selectedPlan: JSONObject, products: JSONArray, gridReceipts: List<JSONObject>,
        pendingGrid: JSONObject?, event: String, scientificDecision: String?,
        cursorDisposition: String?, candidateCount: Int?, dedupCount: Int?,
        catalogAlertEligibleCount: Int?, preflight: JSONObject?,
        diagnosticType: String? = null, precommitSha: String? = null,
    ): JSONObject {
        require(tic>0 && campaign.isNotBlank() && seedPair.isNotBlank() && sourceDigest.isNotBlank())
        require(event in setOf("WORKER_RETURNED_PRECOMMIT","CURSOR_COMMITTED","UNRESOLVED_PENDING_GRID",
            "UNRESOLVED_CAMPAIGN_PREFLIGHT","UNRESOLVED_WORKER_EXCEPTION"))
        require(if (event=="CURSOR_COMMITTED") precommitSha?.matches(Regex("[0-9a-f]{64}"))==true else precommitSha==null)
        require(listOf(candidateCount,dedupCount,catalogAlertEligibleCount).all{it==null||it>=0})
        require(candidateCount==null||dedupCount==null||dedupCount<=candidateCount)
        require(dedupCount==null||catalogAlertEligibleCount==null||catalogAlertEligibleCount<=dedupCount)
        return JSONObject().put("schema","SINTESYS_HUNTER_TARGET_OUTCOME_V1")
            .put("tic",tic).put("campaign",campaign).put("seedPair",seedPair)
            .put("inputIdentity",sourceDigest)
            .put("inputIdentitySha256",MessageDigest.getInstance("SHA-256").digest(sourceDigest.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) })
            .put("receiptWriterBuild",writer).put("selectedPlan",selectedPlan)
            .put("verifiedProducts",products).put("completedGrids",JSONArray(gridReceipts.map(::compactGrid)))
            .put("pendingGrid",pendingGrid?.let(::compactGrid) ?: JSONObject.NULL)
            .put("observedBlsGridScoreEvidence",observedBlsScores(gridReceipts,pendingGrid))
            .put("event",event).put("relatedPrecommitSha256",precommitSha ?: JSONObject.NULL)
            .put("workerScientificDecision",scientificDecision ?: JSONObject.NULL)
            .put("cursorDisposition",cursorDisposition ?: JSONObject.NULL)
            .put("workerCandidateCountBeforeHistory",candidateCount ?: JSONObject.NULL)
            .put("savedAfterHistoryCount",dedupCount ?: JSONObject.NULL)
            .put("catalogAlertEligibleAfterHistoryCount",catalogAlertEligibleCount ?: JSONObject.NULL)
            .put("notificationDelivery","NOT_ASSERTED")
            .put("preflight",preflight ?: JSONObject.NULL).put("diagnosticType",diagnosticType ?: JSONObject.NULL)
            .put("coverageClaim","PARTIAL_WORKER_RECEIPT_NOT_COMPLETE_CALIBRATION_ENDPOINT")
            .put("calibrationEndpointStatus","UNRESOLVED_NOT_FULL_WORKER")
            .put("nullAdjudication","NOT_PERFORMED").put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
            .put("fppStatus","UNAVAILABLE_NOT_ESTIMATED").put("nfppStatus","UNAVAILABLE_NOT_ESTIMATED")
    }
}

