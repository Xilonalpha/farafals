import org.json.JSONObject
import org.json.JSONArray
import java.security.MessageDigest
import java.io.File
object ExactObservation {
    private const val GRID_SCORE_SCOPE = "EVALUATED_GLOBAL_BLS_GRID_ONLY_NOT_COMPLETE_SEARCH_FAMILY"
    private const val IDENTITY_SCOPE = "HUNTER_BLS_CHECKPOINT_INPUT_IDENTITY_NOT_SPECTRUM_CONTENT_SHA256"
    private val identityPattern = Regex("[0-9a-f]{64}")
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
    private fun validGridGeometry(grid: JSONObject): Boolean {
        val phase = gridCount(grid,"phaseBins")
        val width = gridCount(grid,"maxWidthBins")
        if (grid.has("phaseBins") || grid.has("maxWidthBins")) {
            return phase != null && width != null && phase >= 2 && width in 1 until phase
        }
        return true
    }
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
    private fun hashText(value:String)=MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it)}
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
    private fun scientificInputUnavailable(decision:String):Boolean =
        decision in setOf("hunter1|RESIDUAL_INSUFFICIENT","hunter1|RESIDUAL_SPLIT_FAILED",
                "hunter1|OVERLAPPING","hunter1|B_NO_COVERAGE","hunter1|B_INVALID_PREDICTION",
                "hunter1|B_CONTROL_UNCOVERED","hunter1|FITS_INVALID","hunter1|FITS_UNVERIFIED","hunter1|FITS_TOO_FEW",
                "hunter1|CAMPAIGN_UNVERIFIED")||decision.startsWith("hunter1|FITS_GONE|")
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
    fun boundary(record:JSONObject,e:JSONObject):Boolean {
        val (productHash,_)=productBinding(record)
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
}
fun main(args:Array<String>){
 var originals=0;var badAlerts=0;var badLabels=0;var erased=0;var badUnknown=0;var validUnknown=0
 for(arg in args){
   val r=JSONObject(File(arg).readText());val e=r.getJSONObject("terminalFamilyEndpoint")
   check(ExactObservation.boundary(r,e)){ "original rejected: "+r.optInt("tic") };originals++
   val status=JSONObject(e.toString()).put("operationalObservationStatus","WORKER_REVIEW_ALERT_ELIGIBLE_BEFORE_HISTORY")
   check(!ExactObservation.boundary(r,status));badLabels++
   val unknown=JSONObject(e.toString()).put("operationalAlertEligibleBeforeHistoryCount",JSONObject.NULL).put("operationalAlertEligibleBeforeHistory",JSONObject.NULL)
   check(!ExactObservation.boundary(r,unknown));erased++
   if(r.getInt("workerCandidateCountBeforeHistory")>0){
      val alert=JSONObject(e.toString()).put("operationalAlertEligibleBeforeHistoryCount",1).put("operationalAlertEligibleBeforeHistory",true)
      check(!ExactObservation.boundary(r,alert));badAlerts++
   }
   val rawUnknown=JSONObject(r.toString()).put("preHistoryOperationalAlertEligibleCount",JSONObject.NULL)
   check(!ExactObservation.boundary(rawUnknown,e));badUnknown++
   unknown.put("operationalObservationStatus","UNAVAILABLE_OR_OUT_OF_SCOPE")
   check(ExactObservation.boundary(rawUnknown,unknown));validUnknown++
 }
 println("EXACT_NEW_OBSERVATION_SUFFIX originals="+originals+" rejected_alert="+badAlerts+" rejected_label="+badLabels+" rejected_erased="+erased+" rejected_unknown_as_zero="+badUnknown+" honest_unknown="+validUnknown)
}
