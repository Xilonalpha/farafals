package com.synthesis.engine.xilon

import java.io.File
import java.security.MessageDigest
import kotlin.math.*

/** Research adapter only: actual pinned production numeric functions, no new detector. */
private data class Input(val tic:Long,val sector:Int,val expectedRows:Int,val file:File,val sha:String)
private data class Native(val rows:List<RawFitsCadence>,val excluded:Int)
private data class SealedA(val window:HunterResiduals.Window,val fit:Engine.BlsOutput,val qualified:Boolean,
    val depthGate:HunterResiduals.DepthGate,val morphology:Boolean)
private data class FixedB(val baseline:SectorCheck,val masked:HunterMaskedHoldout.Review,
    val repeat:Boolean,val split:Boolean,val veto:Boolean,val alias:Boolean,
    val shadow:HunterShadowSignedDepth?,val strictNumeric:Boolean)
private fun sha(f:File)=MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){ "%02x".format(it) }
private fun span(x:List<RawFitsCadence>)=x.last().btjd-x.first().btjd
private fun digest(s:SealedA)=MessageDigest.getInstance("SHA-256").digest(
    listOf(s.window.minimum,s.window.maximum,s.window.gridPoints,s.fit.bestPeriodDays,
    s.fit.bestEpochBtjd,s.fit.transitDurationHours,s.fit.transitDepthPpm,s.fit.sde,
    s.qualified,s.depthGate,s.morphology).joinToString("\t").toByteArray(Charsets.UTF_8)).toList()
private fun qualifies(z:Engine.BlsOutput,w:HunterResiduals.Window)=
    z.isSignificant&&z.weightingMode=="WEIGHTED_FLUX_ERR"&&
    HunterResiduals.coveragePass(1,z.distinctTransitEpochsCount)&&z.sde.isFinite()&&
    z.sde>=HunterResiduals.minimumSde(1)&&z.bestPeriodDays.isFinite()&&z.bestPeriodDays in w.minimum..w.maximum&&
    z.bestEpochBtjd.isFinite()&&z.transitDurationHours.isFinite()&&z.transitDurationHours>0&&z.transitDurationHours<6*z.bestPeriodDays
private fun geometry(z:Engine.BlsOutput)=z.bestPeriodDays>0 && z.bestPeriodDays.isFinite() &&
    z.bestEpochBtjd.isFinite() && z.transitDurationHours>0 && z.transitDurationHours<6*z.bestPeriodDays &&
    z.transitDepthPpm>0 && z.transitDepthPpm<1e6
private fun morphology(engine:Engine,r:List<RawFitsCadence>,p:Double,t:Double,h:Double):Boolean {
    val m=engine.computeOddEvenAndSecondary(r,p,t,h)
    return PlanetHunterPolicy.passesVeto(m.oddEvenSigmaDiff,m.secondarySnr)
}
private fun load(engine:Engine,input:Input):Native {
    check(input.file.isFile && sha(input.file)==input.sha)
    val raw=requireNotNull(engine.parseTessFitsLightCurve(input.file))
    val measured=requireNotNull(raw.measuredRows())
    check(measured.sector==input.sector && measured.headerTicId?.trim()?.toLongOrNull()==input.tic)
    check(measured.fluxColumnName=="PDCSAP_FLUX"&&measured.qualityFlagStatus=="FILTERED_QUALITY_ZERO"&&
      matchesTessCadence(measured.nativeCadenceSeconds,120)&&measured.times.size in 1200..50000)
    check(measured.times.size==input.expectedRows && measured.fluxErrors?.all{it.isFinite()&&it>0}==true)
    val r=engine.detrendLightCurve(measured.times,measured.fluxes,measured.fluxErrors,true,true)
    check(r.size>=200&&r.first().btjd<r.last().btjd)
    return Native(r,raw.times.size-measured.times.size)
}
private fun search(engine:Engine,a:Native,bSpan:Double):SealedA {
    val w=requireNotNull(HunterResiduals.periodWindow(span(a.rows),bSpan,1))
    check(w.gridPoints>=2&&w.requiredGridPoints<=Int.MAX_VALUE)
    val z=requireNotNull(engine.scanBoxLeastSquares(a.rows,w.minimum,w.maximum,w.gridPoints,
        collectShadowRegions=true,adaptiveRegions=true,resolution=HunterBlsResolution.STANDARD))
    val d=HunterResiduals.depthGate(z.transitDepthPpm)
    val m=geometry(z)&&morphology(engine,a.rows,z.bestPeriodDays,z.bestEpochBtjd,z.transitDurationHours)
    return SealedA(w,z,qualifies(z,w),d,m)
}
private fun fixedB(engine:Engine,tic:Long,a:Native,b:Native,s:SealedA):FixedB? {
    val z=s.fit;if(!geometry(z))return null
    val p=z.bestPeriodDays;val t=z.bestEpochBtjd;val h=z.transitDurationHours;val d=z.transitDepthPpm/1e6
    val m=morphology(engine,b.rows,p,t,h)
    val r=HunterMaskedHoldout.evaluate(b.rows,t,p,h,d,b.excluded==0,
        { rows -> morphology(engine,rows,p,t,h) })
    val base=r.baseline
    val repeat=HunterResiduals.passesRepeat(1,base)
    val split=HunterResiduals.passesSplit(HunterResiduals.splitHoldout(b.rows,HunterEphemeris(tic,p,t,h),d))
    val alias=thirdAliasConflict(a.rows,b.rows,t,p,h,d,1)
    val shadow=HunterCoherentShadow.signedDepth(b.rows,HunterShadowBox(p,t,h/24,d,0.0),0.0)
    val gate=s.qualified&&s.depthGate==HunterResiduals.DepthGate.WITHIN&&a.excluded==0&&b.excluded==0&&
        s.morphology&&repeat&&m&&!alias
    return FixedB(base,r,repeat,split,m,alias,shadow,gate)
}
private fun coherent(aSector:Int,bSector:Int,a:Native,b:Native,s:SealedA):HunterHeldoutStack.CoherentReview? {
    if(!s.qualified||!geometry(s.fit))return null
    val z=s.fit
    val n=HunterNoiseEstimator.estimate(a.rows,z.bestPeriodDays,z.bestEpochBtjd,z.transitDurationHours/24,120.0/86400)?:return null
    return HunterHeldoutStack.coherentReview(listOf(HunterHeldoutStack.SectorInterval(aSector,a.rows.first().btjd,a.rows.last().btjd)),
        listOf(HunterHeldoutStack.SectorInput(bSector,b.rows)),z.bestPeriodDays,z.bestEpochBtjd,z.transitDurationHours/24,
        120.0/86400,n.noise)
}
/** Direct public calls independent of wrapper: parity checks, not independent observations. */
private fun directA(e:Engine,a:Native,bSpan:Double,s:SealedA) {
    val w=requireNotNull(HunterResiduals.periodWindow(a.rows.last().btjd-a.rows.first().btjd,bSpan,1,false))
    check(w==s.window)
    val z=requireNotNull(e.scanBoxLeastSquares(a.rows,w.minimum,w.maximum,w.gridPoints,
        prefix=null,stopExclusive=null,savePrefix={},spectrum=null,onCommit={},fixedTrialOnly=false,
        collectShadowRegions=true,adaptiveRegions=true,resolution=HunterBlsResolution.STANDARD,checkActive={}))
    check(z==s.fit) // Includes complete spectrum, fit, diagnostic box, SDE and status.
    val q=z.isSignificant&&z.weightingMode=="WEIGHTED_FLUX_ERR"&&HunterResiduals.coveragePass(1,z.distinctTransitEpochsCount)&&
        z.sde.isFinite()&&z.sde>=HunterResiduals.minimumSde(1)&&z.bestPeriodDays.isFinite()&&
        z.bestPeriodDays in w.minimum..w.maximum&&z.bestEpochBtjd.isFinite()&&z.transitDurationHours.isFinite()&&
        z.transitDurationHours>0&&z.transitDurationHours<6*z.bestPeriodDays
    check(s.qualified==q&&s.depthGate==HunterResiduals.depthGate(z.transitDepthPpm))
}
private fun directB(e:Engine,tic:Long,a:Native,b:Native,s:SealedA,f:FixedB?) {
    val z=s.fit;if(!geometry(z)){check(f==null);return};checkNotNull(f)
    val p=z.bestPeriodDays;val t=z.bestEpochBtjd;val h=z.transitDurationHours;val d=z.transitDepthPpm/1e6
    val baseline=predictSector(b.rows,t,p,h,d)
    check(baseline==f.baseline && f.repeat==HunterResiduals.passesRepeat(1,baseline))
    val am=e.computeOddEvenAndSecondary(a.rows,p,t,h)
    val bm=e.computeOddEvenAndSecondary(b.rows,p,t,h)
    check(s.morphology==PlanetHunterPolicy.passesVeto(am.oddEvenSigmaDiff,am.secondarySnr))
    check(f.veto==PlanetHunterPolicy.passesVeto(bm.oddEvenSigmaDiff,bm.secondarySnr))
    val masked=HunterMaskedHoldout.evaluate(b.rows,t,p,h,d,b.excluded==0,{rr->
        val v=e.computeOddEvenAndSecondary(rr,p,t,h);PlanetHunterPolicy.passesVeto(v.oddEvenSigmaDiff,v.secondarySnr)
    },{})
    check(f.masked==masked)
    check(f.split==HunterResiduals.passesSplit(HunterResiduals.splitHoldout(b.rows,HunterEphemeris(tic,p,t,h),d)))
    check(f.alias==thirdAliasConflict(a.rows,b.rows,t,p,h,d,1) && f.shadow==
        HunterCoherentShadow.signedDepth(b.rows,HunterShadowBox(p,t,h/24,d,0.0),0.0))
    check(f.strictNumeric==(s.qualified&&s.depthGate==HunterResiduals.DepthGate.WITHIN&&a.excluded==0&&b.excluded==0&&
        s.morphology&&f.repeat&&f.veto&&!f.alias))
}
private fun directCoherent(aSector:Int,bSector:Int,a:Native,b:Native,s:SealedA,c:HunterHeldoutStack.CoherentReview?) {
    if(!s.qualified||!geometry(s.fit)){check(c==null);return}
    val z=s.fit;val p=z.bestPeriodDays;val t=z.bestEpochBtjd;val h=z.transitDurationHours/24
    val n=HunterNoiseEstimator.estimate(a.rows,p,t,h,120.0/86400,{})
    val direct=n?.let{HunterHeldoutStack.coherentReview(listOf(HunterHeldoutStack.SectorInterval(aSector,a.rows.first().btjd,a.rows.last().btjd)),
        listOf(HunterHeldoutStack.SectorInput(bSector,b.rows)),p,t,h,120.0/86400,it.noise,{})}
    check(c==direct)
}
private data class Summary(val a:SealedA,val b:FixedB?,val c:HunterHeldoutStack.CoherentReview?)
private fun evaluate(tic:Long,aSec:Int,bSec:Int,a:Native,b:Native):Summary {
    check(a.rows.last().btjd<b.rows.first().btjd)
    val adapter=Engine();val direct=Engine()
    val sa=search(adapter,a,span(b.rows));val seal=digest(sa)
    directA(direct,a,span(b.rows),sa)
    val fb=fixedB(adapter,tic,a,b,sa);directB(direct,tic,a,b,sa,fb)
    val c=coherent(aSec,bSec,a,b,sa);directCoherent(aSec,bSec,a,b,sa,c)
    check(digest(sa)==seal)
    return Summary(sa,fb,c)
}
private fun synthetic(){
    val build:(Double)->Native={ start ->
        val r=(0 until 3600).map{i->
            val t=start+i*120.0/86400
            val v=.0002*sin(i*.27)-if(abs(Math.IEEEremainder(t-.11,.8))<.035).006 else 0.0
            RawFitsCadence(t,1+v,v,.0003,.0003)
        };Native(r,0)
    }
    // One deterministic synthetic source check before any real FITS analysis.
    val s=evaluate(1,1,2,build(100.0),build(106.0))
    check(s.a.qualified&&geometry(s.a.fit)&&s.b!=null)
    val c=requireNotNull(s.c)
    check(c.allSelectedSectorsFit&&c.phases.map{it.phase}==listOf(0.0,.125,.25,.5,.75))
    check(c.phases.all{ph->ph.signedDepth?.let{it.depth.isFinite()&&
        it.covarianceAgnosticConditionalErrorUpperBound.isFinite()&&it.covarianceAgnosticConditionalErrorUpperBound>0}==true})
    check(c.phases.drop(1).all{ph->ph.primaryMinusControl?.let{it.depth.isFinite()&&
        it.covarianceAgnosticConditionalErrorUpperBound.isFinite()&&it.covarianceAgnosticConditionalErrorUpperBound>0}==true})
    checkNotNull(c.pooledCycles)
}
private fun identity(truthP:Double,truthH:Double,truthT:Double,a:Native,b:Native,z:Engine.BlsOutput):Boolean {
    if(!geometry(z)||abs(z.bestPeriodDays/truthP-1)>.01)return false
    // Frozen historical nominal endpoint containment check, not observed contact coverage.
    fun phase(r:Native):Boolean {
        val half=truthH/48
        val lo=ceil((r.rows.first().btjd+half-truthT)/truthP).toLong()
        val hi=floor((r.rows.last().btjd-half-truthT)/truthP).toLong()
        if(hi-lo+1<2)return false
        return (lo..hi).all{k->abs(Math.IEEEremainder(truthT+k*truthP-z.bestEpochBtjd,z.bestPeriodDays))*24<=truthH/2}
    }
    return phase(a)&&phase(b)
}
fun main(args:Array<String>){
    if(args.contentEquals(arrayOf("synthetic"))){synthetic();println("PILOT_SYNTHETIC_ACTUAL_ADAPTER_PARITY_PASS");return}
    check(args.size==1)
    val rows=File(args[0]).readLines().map{it.split('\t')}
    check(rows.size==12&&rows.map{it[0] to it[1]}.distinct().size==12)
    var complete=0;var parity=0;var aQualified=0;var positives=0;var originals=0
    var matched=0;var strict=0;var coherentComplete=0;var hypothesis=0;var controlAlert=0
    // Public aggregate counters only. No target/depth row, source, paths or metrics printed.
    for(r in rows){
        check(r.size==13)
        val tic=r[0].toLong();val depth=r[1].toInt();check(depth in setOf(0,50,80,120,300,800))
        val aSec=r[5].toInt();val bSec=r[6].toInt()
        val ai=Input(tic,aSec,r[7].toInt(),File(r[9]),r[10])
        val bi=Input(tic,bSec,r[8].toInt(),File(r[11]),r[12])
        val a=load(Engine(),ai);val b=load(Engine(),bi)
        val aDirect=load(Engine(),ai);val bDirect=load(Engine(),bi)
        check(a==aDirect&&b==bDirect)
        val s=evaluate(tic,aSec,bSec,a,b)
        parity++;complete++
        if(depth==0){originals++;continue};positives++
        val q=s.a.qualified&&s.a.depthGate==HunterResiduals.DepthGate.WITHIN&&s.a.morphology
        if(q)aQualified++
        val f=s.b
        if(f?.baseline?.control?.let{it>0}==true)controlAlert++
        if(f?.strictNumeric==true)strict++
        val id=identity(r[2].toDouble(),r[3].toDouble(),r[4].toDouble(),a,b,s.a.fit)
        if(id&&f?.strictNumeric==true)matched++
        val c=s.c
        if(c?.allSelectedSectorsFit==true){
            coherentComplete++
            val primary=c.phases.single{it.phase==0.0}.signedDepth
            val positivesOnly=primary?.depth?.let{it>0}==true &&
                c.phases.filter{it.phase!=0.0}.let{v->v.size==4&&v.all{it.primaryMinusControl?.depth?.let{k->k>0}==true}}
            if(id&&q&&f!=null&&!f.repeat&&f.veto&&!f.alias&&f.baseline.control==0&&f.baseline.hasControlCoverage&&
                a.excluded==0&&b.excluded==0&&positivesOnly)hypothesis++
        }
    }
    check(complete==12&&parity==12&&positives==10&&originals==2)
    println("AGGREGATE_EXPERIMENTAL_ONLY; INTENDED=12; COMPLETE=$complete; DIRECT_SOURCE_PARITY=$parity; ARTIFICIAL_POSITIVE=$positives; UNMODIFIED_NOT_NULL=$originals; A_QUALIFIED_PLUS_MORPH=$aQualified; STRICT_NUMERIC_POSITIVES=$strict; MATCHED_NUMERIC_POSITIVES=$matched; CONTROL_ALERT_POSITIVES=$controlAlert; COHERENT_COMPLETE_POSITIVES=$coherentComplete; COHERENT_HYPOTHESIS_REVIEW_ONLY=$hypothesis; PROMOTIONS=0")
    println("NOT_HISTORIC_BINARY_PARITY_NOT_FULL_WORKER_NOT_SCIENTIFIC_ACCEPTANCE_NOT_FAP")
}
