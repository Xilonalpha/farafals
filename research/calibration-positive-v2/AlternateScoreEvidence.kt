package com.synthesis.engine.xilon

import java.nio.ByteBuffer
import java.security.MessageDigest

/** Research-only adapter for the exact inherited search. Never used by app or production rank. */
internal object AlternateScoreEvidence {
    const val BASE = "311c67846cc7959fdb3869a2c059cbdd2db94c6e"
    const val DOMAIN = "SYNTHETIC_FIXED_TRIAL_RESEARCH_ONLY"
    enum class Status { FINITE_BOX, FINITE_NO_BOX, UNAVAILABLE }
    data class Evidence(
        val domain: String, val baseSha: String, val inputSha: String, val selectedRank: Int,
        val periodDays: Double, val phaseBins: Int, val maxWidthBins: Int, val weightingMode: String?,
        val status: Status, val reason: String, val maximumSignalResidue: Double?,
        val conditionalIndependentWhiteDeltaLogL: Double?,
        val box: Engine.BlsDiagnosticBox?
    )
    fun inputDigest(rows: List<RawFitsCadence>): String {
        val d = MessageDigest.getInstance("SHA-256")
        fun addLong(v: Long) { d.update(ByteBuffer.allocate(Long.SIZE_BYTES).putLong(v).array()) }
        fun add(v: Double?) { d.update(if (v == null) 0.toByte() else 1.toByte()); if (v != null) addLong(v.toBits()) }
        addLong(rows.size.toLong())
        for (r in rows) { add(r.btjd); add(r.rawFlux); add(r.detrendedFlux); add(r.fluxError); add(r.rawFluxError) }
        return d.digest().joinToString("") { "%02x".format(it) }
    }
    fun evaluate(rows: List<RawFitsCadence>, period: Double, selectedRank: Int, expectedInputSha: String,
                 domain: String = DOMAIN, checkActive: () -> Unit = {}): Evidence {
        val digest=inputDigest(rows)
        val resolution=HunterBlsResolution.STANDARD
        fun result(reason:String, mode:String?=null, status:Status=Status.UNAVAILABLE,
                   sr:Double?=null, gain:Double?=null, box:Engine.BlsDiagnosticBox?=null) =
            Evidence(domain,BASE,digest,selectedRank,period,resolution.phaseBins,resolution.maxWidthBins,mode,status,reason,sr,gain,box)
        if(domain!=DOMAIN || expectedInputSha!=digest || selectedRank<1 || !period.isFinite() || period<=0)
            return result("UNVERIFIED_INPUT_OR_GEOMETRY")
        val out=Engine().scanBoxLeastSquares(rows,period,period,fixedTrialOnly=true,resolution=resolution,checkActive=checkActive)
            ?: return result("INCOMPLETE_TRIAL")
        val sr=out.maximumSignalResidue
        val mode=out.weightingMode
        if(sr==null || !sr.isFinite() || sr<0 || mode !in setOf("WEIGHTED_FLUX_ERR","UNWEIGHTED_NO_FLUX_ERR"))
            return result(out.detectionStatus,mode)
        val box=out.diagnosticBox
        if ((sr>0)!=(box!=null) || (box!=null && (box.periodDays!=period || !box.epochBtjd.isFinite() ||
            !box.durationHours.isFinite() || box.durationHours<=0 || !box.depthPpm.isFinite() || box.depthPpm<=0)))
            return result("INCONSISTENT_RAW_SCORE_BOX",mode)
        // Weighted SR^2 = improvement in weighted SSE divided by sum_i w_i.
        // Gaussian independent-known-variance conditional gain only; NOT calibrated likelihood under correlated noise.
        val gain = if(mode=="WEIGHTED_FLUX_ERR"){
            if(rows.any { it.fluxError == null || !it.fluxError.isFinite() || it.fluxError<=0 }) return result("WEIGHT_MODE_MISMATCH",mode)
            val totalWeight=rows.sumOf { 1.0/(it.fluxError!!*it.fluxError!!) }
            (0.5*totalWeight*sr*sr).takeIf { it.isFinite() && it>=0 }
                ?: return result("NONFINITE_CONDITIONAL_WHITE_GAIN",mode)
        } else null
        return result("COMPLETE_FIXED_TRIAL",mode,if(box==null)Status.FINITE_NO_BOX else Status.FINITE_BOX,sr,gain,box)
    }
}
