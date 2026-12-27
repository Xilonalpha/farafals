package com.synthesis.engine.xilon

import com.google.gson.GsonBuilder
import com.synthesis.data.remote.api.MastPortalApi
import com.synthesis.service.worker.*
import okhttp3.OkHttpClient
import java.io.*
import java.lang.reflect.Proxy
import java.nio.file.*
import java.security.MessageDigest
import kotlin.math.*

private typealias Rows = List<RawFitsCadence>
private typealias Box = TessFitsLightCurveEngine.BlsDiagnosticBox
private typealias Fit = TessFitsLightCurveEngine.BlsOutput
private val json = GsonBuilder().serializeNulls().disableHtmlEscaping().create()
private val offline = Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
    arrayOf(MastPortalApi::class.java)) { _,_,_ -> error("no network") } as MastPortalApi
private val engine = TessFitsLightCurveEngine(offline,
    OkHttpClient.Builder().addInterceptor { throw IOException("offline") }.build())

private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
private fun sha(f:File) = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).hex()
private val inputs = listOf("sample.fits","sector3.fits").map { File("repair_audit/lot101",it) }
private val pins = listOf("4b2aa5d5584b4cc3f4e56eb6d39476ceb3d9176921d5074915f6dd70e189487e",
    "8fc37ca3d0e9f065f74505aaad536554b171627792f22bacb442e515603ed241")

// A finished record is immutable. A replay may only reproduce the exact bytes.
private fun seal(path:File, value:Any):String {
    val bytes = (json.toJson(value)+"\n").toByteArray()
    if (!path.exists()) {
        val temp = Files.createTempFile(path.parentFile.toPath(),".pending-", ".tmp")
        FileOutputStream(temp.toFile()).use { it.write(bytes); it.fd.sync() }
        Files.move(temp,path.toPath(),StandardCopyOption.ATOMIC_MOVE)
    }
    check(!Files.isSymbolicLink(path.toPath()) && bytes.contentEquals(path.readBytes()))
    return sha(path)
}

private data class Injection(val period:Double,val center:Double,val hours:Double,val ppm:Int) {
    fun contains(t:Double) = abs(Math.IEEEremainder(t-center,period)) <= hours/48
}
private val cases = listOf<Injection?>(null) + listOf(250,800,3000).flatMap {
    listOf(Injection(2.317,1326.25,2.4,it),Injection(4.731,1327.125,3.2,it))
}

private fun series(i:Int, signal:Injection?):Rows {
    val f=inputs[i]
    check(sha(f)==pins[i])
    val original=checkNotNull(engine.parseTessFitsLightCurve(f))
    val table=checkNotNull(original.measuredRows())
    val errors=checkNotNull(table.fluxErrors)
    check(table.headerTicId?.trim()?.toLongOrNull()==150428135L && table.sector==1+2*i &&
        table.times.size==listOf(18279,12370)[i] && original.times.size==table.times.size &&
        table.fluxColumnName=="PDCSAP_FLUX" && table.qualityFlagStatus=="FILTERED_QUALITY_ZERO" &&
        matchesTessCadence(table.nativeCadenceSeconds,120) && errors.all { it.isFinite() && it>0 })
    val values=table.fluxes.copyOf()
    if(signal!=null) for(j in values.indices) if(signal.contains(table.times[j]))
        values[j] *= (1.0 - signal.ppm/1e6)
    val rows=engine.detrendLightCurve(table.times,values,errors,true,true)
    check(rows.size>=200 && rows.zipWithNext().all { it.first.btjd<it.second.btjd } &&
        rows.all { it.fluxError?.let { e -> e>0 && e.isFinite() }==true } && sha(f)==pins[i])
    return rows
}

private fun span(a:Rows)=a.last().btjd-a.first().btjd
private data class Scan(val lane:String,val window:HunterResiduals.Window,val resolution:HunterBlsResolution,
    val key:String,val fit:Fit,val order:HunterFileSpectrum.CompletedOrderEvidence,
    val counts:HunterFileSpectrum.WindowCountEvidence)

private fun scan(root:File, lane:String, w:HunterResiduals.Window, pass:Int, a:Rows,
                 stop:Boolean, resume:Boolean):Scan {
    val res=if(lane=="dense") HunterBlsResolution.HALF_CELL_REVIEW else HunterBlsResolution.STANDARD
    val key=HunterBlsCheckpoint.identity("public-pair-v1/"+lane,pass,w.minimum,w.maximum,w.gridPoints,a,res)
    val file=File(root,lane)
    HunterFileSpectrum(file,key,w.gridPoints,resolution=res).use { s ->
        s.enableWindowCountJournal()
        if(resume) check(s.count==w.gridPoints/2)
        val out=engine.scanBoxLeastSquares(a,w.minimum,w.maximum,w.gridPoints,spectrum=s,
            stopExclusive=if(stop) w.gridPoints/2 else null,collectShadowRegions=lane=="standard",
            adaptiveRegions=lane!="dense",resolution=res)
        if(stop) {
            check(out==null && s.count==w.gridPoints/2)
            println("DURABLE_PREFIX "+s.count+" / "+w.gridPoints)
            Runtime.getRuntime().halt(75)
        }
        checkNotNull(out)
        val order=checkNotNull(s.completedOrderEvidence())
        val counts=checkNotNull(s.completedWindowCountEvidence())
        check(counts.allOrdinalsStatusKnownAndArithmeticValid && order.rawMaximumSignalResidue==out.maximumSignalResidue)
        val archive=s.archiveCompletedOrder(root,order)
        s.archiveCompletedWindowCounts(root,order,archive,counts)
        return Scan(lane,w,res,key.hex(),out,order,counts)
    }
}

private data class Native(val trial:Double,val words:List<String>,val status:AstropyBls.FixedRankStatus,val box:Box?)
private data class Fixed(val trial:Double,val fit:Fit)
private fun inspect(a:Rows,b:Rows,box:Box,pass:Int,full:Boolean):Map<String,Any?> {
    val (p,t,h,d)=box
    fun shape(r:Rows)=engine.computeOddEvenAndSecondary(r,p,t,h)
    fun veto(r:Rows)=shape(r).let { PlanetHunterPolicy.passesVeto(it.oddEvenSigmaDiff,it.secondarySnr) }
    val test=HunterMaskedHoldout.evaluate(b,t,p,h,d/1e6,pass==1,::veto)
    val ep=HunterEphemeris(150428135L,p,t,h)
    val held=test.baseline
    val repeat=HunterResiduals.passesRepeat(pass,held)
    val split=if(pass>1 && repeat) HunterResiduals.splitHoldout(b,ep,d/1e6) else emptyList()
    val result=linkedMapOf<String,Any?>("box" to box,"shapeA" to shape(a),"shapeB" to shape(b),
        "vetoPassA" to veto(a),"vetoPassB" to veto(b),"repeat" to repeat,"holdout" to test,
        "split" to split,"splitPass" to if(pass==1) null else HunterResiduals.passesSplit(split),
        "alias" to thirdAliasConflict(a,b,t,p,h,d/1e6,pass),
        "depthGate" to HunterResiduals.depthGate(d))
    if(full) {
        fun harmonic(r:Rows)=HunterFixedBoxHarmonicReview.fit(DoubleArray(r.size){r[it].btjd},
            DoubleArray(r.size){r[it].rawFlux},DoubleArray(r.size){checkNotNull(r[it].rawFluxError)},p,t,h/24)
        result["harmonicA"]=harmonic(a)
        result["harmonicB"]=harmonic(b)
        result["secondary"]=HunterSecondaryModelShift.evaluate(a,b,t,p,h)
        result["noiseA"]=HunterNoiseEstimator.estimate(a,p,t,h,120.0/86400)
    }
    return result
}

private fun replay(root:File, id:Int, pass:Int, a:Rows,b:Rows,mode:String):String {
    root.mkdirs()
    val sa=span(a); val sb=span(b)
    val standard=checkNotNull(HunterResiduals.periodWindow(sa,sb,pass))
    val windows=linkedMapOf("standard" to standard,
        "short" to checkNotNull(HunterResiduals.periodWindow(sa,sb,pass,true)),
        "ultra" to checkNotNull(HunterResiduals.ultraWindow(sa,sb,pass)),
        "dense" to checkNotNull(HunterResiduals.halfCellReviewWindow(standard,sa)))
    val scans=windows.map { (lane,w) ->
        val first=lane=="standard"
        scan(root,lane,w,pass,a,first && mode=="interrupt",first && mode=="resume")
    }
    val top=scans.first().fit
    val prepared=checkNotNull(AstropyBls.prepare(a))
    val native=top.periodogram.map { it.periodDays }.distinct().map { p ->
        val words=checkNotNull(prepared.legacyRawWordsForStatusParityV1(p))
        val status=prepared.measureFixedRankStatusV1(p)
        check(status.legacyRawWords==words && status.counts?.nonrepresentable==0L)
        val fit=prepared.fit(p)
        check(fit==status.legacyFit)
        Native(p,words.map { it.toString() },status,fit?.let{Box(p,it.epoch,it.durationDays*24,it.depth*1e6)})
    }
    val fixed=top.shadowRegionTrials.map { p ->
        Fixed(p,checkNotNull(engine.refitFixedBoxScoreForReview(a,p) {}))
    }
    val seed=top.diagnosticBox
    var surface:HunterCoherentGridEvidence?=null
    val shadow=if(pass==1 && seed!=null) HunterCoherentShadow.searchSingleDiscovery(a,seed.periodDays,
        standard.minimum,standard.maximum,seed.durationHours/24,{surface=it},{}) else null
    val timing=if(shadow?.best!=null && seed!=null) HunterCoherentShadow.timingStability(a,seed.periodDays,
        standard.minimum,standard.maximum,seed.durationHours/24,shadow) else null
    val nominees=linkedMapOf<String,Box?>()
    for (s in scans) nominees[s.lane]=s.fit.diagnosticBox
    nominees["jni"]=native.filter { it.status.rawScore!=null }.maxByOrNull { it.status.rawScore!! }?.box
    nominees["coherent"]=shadow?.best?.let { Box(it.periodDays,it.midTransitBtjd,it.durationDays*24,it.commonDepth*1e6) }
    val aHash=seal(File(root,"discovery.json"),linkedMapOf("case" to id,"pass" to pass,
        "nA" to a.size,"nB" to b.size,"spanA" to sa,"spanB" to sb,"scans" to scans,
        "native" to native,"preparedSha" to prepared.researchInputSha256V2 {},
        "fixed" to fixed,"shadow" to shadow,"surface" to surface,"timing" to timing,"nominees" to nominees))
    // B flux first enters a score here. Only the time range of B defines the A period window.
    val review=nominees.mapValues { (_,box) -> box?.let { inspect(a,b,it,pass,true) } }
    val otherA=native.map { r->r.box?.let { inspect(a,b,it,pass,false) } }
    val otherK=fixed.map { r->r.fit.diagnosticBox?.let { inspect(a,b,it,pass,false) } }
    val qualifies=top.isSignificant && top.weightingMode=="WEIGHTED_FLUX_ERR" &&
        HunterResiduals.coveragePass(pass,top.distinctTransitEpochsCount) && top.sde.isFinite() &&
        top.sde>=HunterResiduals.minimumSde(pass) && top.bestPeriodDays in standard.minimum..standard.maximum &&
        top.bestEpochBtjd.isFinite() && top.transitDurationHours>0 && top.transitDurationHours<6*top.bestPeriodDays
    val scores=linkedMapOf<String,Double?>()
    for(s in scans) scores[s.lane]=s.fit.maximumSignalResidue
    scores["jni"]=native.mapNotNull { it.status.rawScore }.maxOrNull()
    scores["fixed"]=fixed.mapNotNull { it.fit.maximumSignalResidue?.takeIf { _ ->
        (it.fit.fixedTrialEstimableWindows?:0)>0 && it.fit.fixedTrialNonrepresentableWindows==0 } }.maxOrNull()
    scores["coherent"]=shadow?.maximumConditionalWhiteGain
    val terminal=linkedMapOf("discoverySha" to aHash,"standardQualifiedA" to qualifies,
        "reviews" to review,"nativeB" to otherA,"fixedB" to otherK,"rawMaxima" to scores,
        "scope" to "PUBLIC_NUMERICAL_DIAGNOSTIC", "fullWorker" to false, "rank" to null, "fap" to null)
    return seal(File(root,"validation.json"),terminal)
}

fun main(args:Array<String>) {
    require(args.size==4 || args.size==5)
    val lib=File(args[0]).canonicalFile
    AstropyBls.bindResearchHostLibrary(lib,args[1])
    val root=File(args[2])
    val mode=args[3]
    require(mode in setOf("interrupt","resume","clean") && (if(mode=="resume") root.isDirectory else root.mkdir()))
    if(args.size==5) return follow(File(args[4]),root,mode)
    val outcomes=linkedMapOf<String,String>()
    for(i in cases.indices) {
        val signal=cases[i]
        val a=series(0,signal); val b=series(1,signal)
        check(a.last().btjd<b.first().btjd)
        val label="case-"+i
        outcomes[label]=replay(File(root,label),i,1,a,b,if(i==0) mode else "clean")
        if(signal!=null) {
            val masks=listOf(HunterEphemeris(150428135L,signal.period,signal.center,signal.hours))
            val ra=HunterResiduals.apply(a,masks); val rb=HunterResiduals.apply(b,masks)
            check(HunterResiduals.progresses(ra,a,a.size) && HunterResiduals.progresses(rb,b,b.size))
            outcomes[label+"-forced"]=replay(File(root,label+"-forced"),i,2,ra,rb,"clean")
        }
        println("COMPLETE "+label)
    }
    seal(File(root,"complete.json"),linkedMapOf("inputs" to pins,"abi" to args[1],"cases" to cases,
        "records" to outcomes, "calibrationEligible" to false))
}

// Separate post-design diagnostic. No injection ephemeris is passed to the mask selector.
// Catalog, source and campaign decisions are not inferred from a missing data source.
private fun follow(first:File,out:File,mode:String) {
    val index=org.json.JSONObject(File(first,"complete.json").readText())
    val records=index.getJSONObject("records")
    check(index.getString("abi")==AstropyBls.boundResearchHostAbiSha256())
    val logs=linkedMapOf<String,Any?>()
    for(i in cases.indices) {
        val label="case-"+i
        val folder=File(first,label)
        val receipt=File(folder,"validation.json")
        check(sha(receipt)==records.getString(label))
        val row=org.json.JSONObject(receipt.readText())
        val source=File(folder,"discovery.json")
        check(sha(source)==row.getString("discoverySha"))
        val discovery=org.json.JSONObject(source.readText())
        check(discovery.getInt("case")==i && discovery.getInt("pass")==1)
        val evidence=row.getJSONObject("reviews").getJSONObject("standard")
        val box=evidence.getJSONObject("box")
        val p=box.getDouble("periodDays"); val t=box.getDouble("epochBtjd")
        val h=box.getDouble("durationHours"); val d=box.getDouble("depthPpm")/1e6
        val a=series(0,cases[i]); val b=series(1,cases[i])
        val grid=discovery.getJSONArray("scans").getJSONObject(0)
        val w=grid.getJSONObject("window")
        check(HunterBlsCheckpoint.identity("public-pair-v1/standard",1,w.getDouble("minimum"),
            w.getDouble("maximum"),w.getInt("gridPoints"),a).hex()==grid.getString("key"))
        val reason=when {
            !row.getBoolean("standardQualifiedA")->"BELOW_A_GATE"
            evidence.getString("depthGate")!="WITHIN"->"DEPTH"
            !evidence.getBoolean("vetoPassA")->"A_MORPHOLOGY"
            !evidence.getBoolean("repeat")->"B_"+evidence.getJSONObject("holdout").getJSONObject("baseline").getString("status")
            !evidence.getBoolean("vetoPassB")->"B_MORPHOLOGY"
            evidence.getBoolean("alias")->"ALIAS"
            else->"NUMERIC_GATE_PASSED"
        }
        val trace=linkedMapOf<String,Any?>("input" to sha(receipt),"numeric" to reason,
            "catalogue" to "UNAVAILABLE","promotion" to false)
        logs[label]=trace
        fun alternative(rows:Rows,wotan:Boolean):Rows? {
            val x=Triple(DoubleArray(rows.size){rows[it].btjd},DoubleArray(rows.size){rows[it].rawFlux},
                DoubleArray(rows.size){requireNotNull(rows[it].rawFluxError)})
            return if(wotan) HunterWotanReviewInput(x).flatten {} else HunterReferenceTrend.flatten(x.first,x.second,x.third)
        }
        for(wotan in listOf(false,true)) {
            val x=alternative(a,wotan);val y=alternative(b,wotan)
            trace[if(wotan)"wotan" else "reference"]=if(x==null || y==null) null else
                HunterCrossTrendReview.evaluate(a,b,x,y,t,p,h,d) { rows ->
                    val v=engine.computeOddEvenAndSecondary(rows,p,t,h)
                    PlanetHunterPolicy.passesVeto(v.oddEvenSigmaDiff,v.secondarySnr)
                }
        }
        if(reason!="NUMERIC_GATE_PASSED") continue
        val mask=HunterEphemeris(150428135L,p,t,h)
        val ra=HunterResiduals.apply(a,listOf(mask)); val rb=HunterResiduals.apply(b,listOf(mask))
        val ga=HunterResiduals.residualGate(ra,a,a.size); val gb=HunterResiduals.residualGate(rb,b,b.size)
        trace["maskFromA"]=mask; trace["gateA"]=ga; trace["gateB"]=gb
        if(ga!=HunterResiduals.ResidualGate.WITHIN || gb!=HunterResiduals.ResidualGate.WITHIN) continue
        val next=File(out,label+"-autonomous-numerical")
        trace["residual"]=replay(next,i,2,ra,rb,mode)
        trace["secondQualifiedA"]=org.json.JSONObject(File(next,"validation.json").readText()).getBoolean("standardQualifiedA")
        check(trace["secondQualifiedA"]==false) { "Further pass would require a new verified branch" }
    }
    seal(File(out,"numerical.json"),logs)
}
