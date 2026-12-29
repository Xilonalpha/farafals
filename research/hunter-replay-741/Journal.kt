package com.synthesis.service.worker

import com.synthesis.engine.xilon.*
import com.synthesis.data.remote.api.MastPortalApi
import java.io.File
import java.io.IOException
import java.lang.reflect.Proxy
import java.nio.file.Files
import okhttp3.OkHttpClient
import org.json.JSONObject

/** Reproduce expiry immediately after the original nomination on public development FITS. */
fun main(args:Array<String>) {
    val lib=File(args[0]).canonicalFile
    val abi=args[1]
    AstropyBls.bindResearchHostLibrary(lib,abi)
    val api=Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
        arrayOf(MastPortalApi::class.java)) { _,_,_ -> error("offline") } as MastPortalApi
    val engine=TessFitsLightCurveEngine(api,OkHttpClient.Builder().addInterceptor { throw IOException() }.build())
    fun series(name:String,expected:String):List<RawFitsCadence> {
        val bytes=File("repair_audit/lot101",name).readBytes()
        check(HunterResumableTransport.sha(bytes)==expected)
        val table=checkNotNull(engine.parseTessFitsLightCurve(bytes)?.measuredRows())
        return engine.detrendLightCurve(table.times,table.fluxes,checkNotNull(table.fluxErrors),true,true)
    }
    val a=series("sample.fits","4b2aa5d5584b4cc3f4e56eb6d39476ceb3d9176921d5074915f6dd70e189487e")
    val b=series("sector3.fits","8fc37ca3d0e9f065f74505aaad536554b171627792f22bacb442e515603ed241")
    val prepared=checkNotNull(AstropyBls.prepare(a))
    val input=prepared.researchInputSha256V2 {}
    val p=8.599541755470538 // first archived A winner, unchanged, review only
    val bKey=HunterResumableTransport.sha(HunterBlsCheckpoint.identity("public-B",1,.6,9.0,3154,b))
    val root=File(args[2])
    val mode=args[3]
    val lane="ASTROPY_FIXED_LOGLIKELIHOOD_V1"
    fun worker()=HunterAlternativeCheckpoint(root,input,1,"ASTROPY_NATIVE_REVIEW",listOf(p))
    var expires=false
    var aCalls=0
    var bCalls=0
    fun run()=worker().resumeSealedWithResearch(bKey,lane,{},{expires},
        { error("unexpected fallback") }, { geom ->
            bCalls++
            evaluateSealedNativeTrial(geom,a,b,{}) { r,period,epoch,hours ->
                val m=engine.computeOddEvenAndSecondary(r,period,epoch,hours)
                PlanetHunterPolicy.passesVeto(m.oddEvenSigmaDiff,m.secondarySnr)
            }
        }) { trial ->
            check(mode!="resume" && mode!="damaged") { "illegal refit" }
            var raw:List<Long>?=null
            val fit=checkNotNull(prepared.fitObserved(trial,{}) { aCalls++; raw=it })
            expires=mode=="pause"
            nativeRankNomination(fit) to {
                if(mode=="crash")Runtime.getRuntime().halt(76)
                nativeAInvocationEvidenceV2(trial,abi,input,raw,prepared.measureFixedRankStatusV1(trial))
            }
        }
    if(mode=="damaged"){
        check(runCatching { run() }.exceptionOrNull() is IOException)
        check(aCalls==0 && bCalls==0)
        println("DAMAGED_REJECTED_BEFORE_REFIT")
        return
    }
    val result=run()
    if(mode=="pause") {
        check(aCalls==1 && bCalls==0 && !result.complete)
        println("SLICED_AFTER_ORIGINAL_A")
        return
    }
    check(result.complete && bCalls==1 && aCalls==(if(mode=="resume")0 else 1))
    val evidence=nativeSidecarFromOriginalSealV2(result,0,abi,input)
    check(evidence.getBoolean("legacyParity"))
    println("RECEIPT_OK legacyCalls=$aCalls bCalls=$bCalls rawBits="+evidence.getString("rawScoreBits"))
}
