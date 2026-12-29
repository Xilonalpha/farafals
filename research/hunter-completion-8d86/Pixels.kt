package com.synthesis.engine.xilon

import com.synthesis.data.remote.api.MastPortalApi
import com.synthesis.service.worker.HunterResumableTransport
import com.google.gson.GsonBuilder
import org.json.JSONObject
import java.io.*
import java.lang.reflect.Proxy
import okhttp3.OkHttpClient

fun main(args:Array<String>){
    val lc=File(args[0])
    val tp=File(args[1])
    val root=File(args[2])
    val result=File(root,"PIXELS.json")
    check(!result.exists())
    val old=File("repair_audit/lot107/25155310.json")
    fun hash(f:File)=HunterResumableTransport.sha(f.readBytes())
    val a=hash(lc)
    val b=hash(tp)
    check(a=="5d1c954ee885a9dd2366fd88aeb1ded8d51a50b3a5dc56e7f000def3572fcd79")
    check(b=="f19c373a45aad53729cc309aa9c7cce1133e10debe7bc73984abde590ee45d95")
    check(hash(old)=="e0268380c21cd5bc1e84d75be958a3ff361ad8a065a031b29de6167054c71c66")
    val engine=TessFitsLightCurveEngine(
        Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,arrayOf(MastPortalApi::class.java)) { _,_,_ -> error("offline") } as MastPortalApi,
        OkHttpClient.Builder().addInterceptor { error("offline") }.build())
    val obs=checkNotNull(engine.parseTessFitsLightCurve(lc.readBytes())?.measuredRows())
    check(obs.headerTicId?.trim()?.toLongOrNull()==25155310L && obs.sector==98 &&
          obs.qualityFlagStatus=="FILTERED_QUALITY_ZERO" && obs.fluxColumnName=="PDCSAP_FLUX")
    val data=engine.detrendLightCurve(obs.times,obs.fluxes,checkNotNull(obs.fluxErrors),true,true)
    val span=data.last().btjd-data.first().btjd
    val w=checkNotNull(HunterResiduals.periodWindow(span,span,1))
    val fit=checkNotNull(engine.scanBoxLeastSquares(data,w.minimum,w.maximum,w.gridPoints,
        adaptiveRegions=true,collectShadowRegions=true))
    val local=checkNotNull(fit.diagnosticBox)
    val scan=JSONObject(File(root,"pairs/25155310-0-0.0.json").readText()).getJSONObject("diagnostics")
    val eph=JSONObject(old.readText()).getJSONArray("ephemeris")
    val rows=mutableListOf<Map<String,Any?>>()
    fun inspect(label:String,p:Double,t:Double,h:Double){
        val audit=DataInputStream(tp.inputStream().buffered()).use{
            TessPixelAudit.read(it,"25155310",98,t,p,h){}
        }
        check(audit.sourceSha256==null || audit.sourceSha256==b)
        rows+=mapOf("origin" to label,"p" to p,"epoch" to t,"h" to h,"audit" to audit)
        println("$label "+audit)
    }
    for(name in listOf("K","JNI","circular")){
        val r=scan.getJSONObject(name)
        inspect("S2_"+name,r.getDouble("p"),r.getDouble("t"),r.getDouble("h"))
    }
    inspect("S3_lot107",eph.getDouble(0),eph.getDouble(1),48*eph.getDouble(0)*eph.getDouble(2))
    inspect("S98_same_sector",local.periodDays,local.epochBtjd,local.durationHours)
    val eb=File("research/hunter-completion-8d86/pairs.txt").readLines().map{it.substringBefore(" ")}
        .distinct().associateWith{TessEbSnapshot.contains(it)}
    val report=linkedMapOf("scope" to "ARCHIVED_DEVELOPMENT_PIXEL_DIAGNOSTIC_ONLY","tic" to 25155310,
        "sector" to 98,"lc" to a,"tp" to b,"n" to data.size,"grid" to w,"sde" to fit.uncensoredSde,
        "villanovaTicScreen" to eb,"rows" to rows,"nfpp" to null,"promotion" to false)
    result.writeText(GsonBuilder().setPrettyPrinting().serializeNulls().create().toJson(report)+"\n")
}
