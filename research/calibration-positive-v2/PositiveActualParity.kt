package com.synthesis.engine.xilon

import java.io.File
import kotlin.math.abs

/** Synthetic engineering fixture; no full-worker, real-sky or FAP claim. */
fun main(args:Array<String>){
    val expected=File(args.single()).readLines().associate{it.substringBefore("=") to it.substringAfter("=").toDouble()}
    fun near(a:Double?,b:Double){ check(a!=null && abs(a-b)<=1e-12*maxOf(1.0,abs(b))) }
    val shape=listOf(0.0,0.25,0.25390625,0.5,0.75,0.875)
    fun curve(error:Double?,shift:Double=0.0)=List(4){it}.flatMap { cycle -> shape.map { ph ->
        val f=if(ph==0.25||ph==0.25390625) -0.02 else 0.0
        RawFitsCadence(shift+cycle+ph,1.0+f,f,error,error)
    }}
    val weighted=curve(0.01)
    val digest=AlternateScoreEvidence.inputDigest(weighted)
    fun score(rows:List<RawFitsCadence>,p:Double=1.0,rank:Int=1)=AlternateScoreEvidence.evaluate(rows,p,rank,AlternateScoreEvidence.inputDigest(rows))
    val pos=score(weighted)
    check(pos.status==AlternateScoreEvidence.Status.FINITE_BOX && pos.inputSha==digest && pos.selectedRank==1)
    check(pos.weightingMode=="WEIGHTED_FLUX_ERR"&&pos.phaseBins==256&&pos.maxWidthBins==25)
    near(pos.maximumSignalResidue,expected.getValue("SR"))
    near(pos.conditionalIndependentWhiteDeltaLogL,expected.getValue("GAIN"))
    val box=checkNotNull(pos.box)
    near(box.periodDays,1.0);near(box.epochBtjd,expected.getValue("EPOCH"));near(box.durationHours,expected.getValue("DURATION"));near(box.depthPpm,20000.0)
    val blind=Engine().runBoxLeastSquares(weighted,0.9,1.0,exactGridPoints=2)
    near(blind.maximumSignalResidue,pos.maximumSignalResidue!!)
    val blindBox=checkNotNull(blind.diagnosticBox);near(blindBox.periodDays,box.periodDays);near(blindBox.epochBtjd,box.epochBtjd);near(blindBox.durationHours,box.durationHours)
    // An estimable positive score need not pass the production significance gate.
    check(!blind.isSignificant)
    val holdout=predictSector(curve(0.01,10.0),box.epochBtjd,box.periodDays,box.durationHours,box.depthPpm/1e6)
    check(holdout.covered==4)
    val unweighted=score(curve(null))
    check(unweighted.status==AlternateScoreEvidence.Status.FINITE_BOX && unweighted.weightingMode=="UNWEIGHTED_NO_FLUX_ERR" && unweighted.conditionalIndependentWhiteDeltaLogL==null)
    near(unweighted.maximumSignalResidue,expected.getValue("SR"))
    val partial=score(weighted.mapIndexed { i,r -> if(i==0)r.copy(fluxError=null) else r })
    check(partial.weightingMode=="UNWEIGHTED_NO_FLUX_ERR"&&partial.conditionalIndependentWhiteDeltaLogL==null)
    near(partial.maximumSignalResidue,expected.getValue("SR"))
    // Nonflat valid samples, no window can contain four points: measured zero, not missing.
    val scattered=(0 until 10).map{ i -> RawFitsCadence(i/10.0,1.0+(if(i%2==0) 0.001 else 0.0),if(i%2==0) 0.001 else 0.0,0.01) }
    val zero=score(scattered);check(zero.status==AlternateScoreEvidence.Status.FINITE_NO_BOX && zero.maximumSignalResidue==0.0 && zero.box==null && zero.conditionalIndependentWhiteDeltaLogL==0.0)
    val flat=score(weighted.map{it.copy(detrendedFlux=0.0)})
    check(flat.status==AlternateScoreEvidence.Status.UNAVAILABLE && flat.maximumSignalResidue==null && flat.box==null)
    val duplicate=score(weighted.toMutableList().apply { set(2,get(1)) })
    check(duplicate.status==AlternateScoreEvidence.Status.UNAVAILABLE&&duplicate.maximumSignalResidue==null)
    check(score(weighted.take(7)).status==AlternateScoreEvidence.Status.UNAVAILABLE)
    check(score(weighted,rank=0).status==AlternateScoreEvidence.Status.UNAVAILABLE)
    check(AlternateScoreEvidence.evaluate(weighted,1.0,1,"wrong").status==AlternateScoreEvidence.Status.UNAVAILABLE)
    check(AlternateScoreEvidence.evaluate(weighted,1.0,1,digest,"FLIGHT").status==AlternateScoreEvidence.Status.UNAVAILABLE)
    check(runCatching { AlternateScoreEvidence.evaluate(weighted,1.0,1,digest) { error("cancelled") } }.isFailure)
    println("ACTUAL_POSITIVE_PARITY_AND_RAW_SCORE_EXPOSURE_PASS")
}
