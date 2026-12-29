package com.synthesis.engine.xilon

import com.synthesis.data.remote.api.MastPortalApi
import com.synthesis.service.worker.HunterResumableTransport
import com.google.gson.GsonBuilder
import org.json.JSONObject
import java.io.*
import java.lang.reflect.Proxy
import okhttp3.OkHttpClient
import kotlin.math.*

/** Targeted external clock test on two known planets. Never injected into the worker. */
fun main(args:Array<String>){
    val root=File(args[0])
    val tp=File(args[1])
    val result=File(root,"KNOWN.json")
    check(!result.exists())
    val engine=TessFitsLightCurveEngine(
        Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,arrayOf(MastPortalApi::class.java)) { _,_,_ -> error("offline") } as MastPortalApi,
        OkHttpClient.Builder().addInterceptor { error("offline") }.build())
    val out=mutableListOf<Map<String,Any?>>()
    val roster=File("research/hunter-completion-8d86/pairs.txt").readLines().map{it.split(" ")}
    // Ivshina & Winn (BJD_TDB minus 2457000). Epoch and period marginal error stress only.
    for((tic,clock) in mapOf(25155310L to listOf(3.288787,1327.520637,4.4e-7,8.5e-5),
                             388104525L to listOf(2.49980394,1327.409615,3.8e-7,9.2e-5))){
        val (p,t,sp,st)=clock
        val times=roster.filter{it[0]==tic.toString()}.map{
            val bytes=File(it[3]).readBytes()
            check(HunterResumableTransport.sha(bytes)==it[2])
            val obs=checkNotNull(engine.parseTessFitsLightCurve(bytes)?.measuredRows())
            check(obs.headerTicId?.trim()?.toLongOrNull()==tic && obs.sector==it[1].toInt())
            engine.detrendLightCurve(obs.times,obs.fluxes,checkNotNull(obs.fluxErrors),true,true).map{it.btjd}
        }
        check(times.size==2 && times[0].last()<times[1].first())
        val z=JSONObject(File(root,"pairs/$tic-0-0.0.json").readText()).getJSONObject("diagnostics").getJSONObject("K")
        val local=HunterEphemeris(tic,z.getDouble("p"),z.getDouble("t"),z.getDouble("h"))
        val width=if(tic==25155310L) .142*24 else local.durationHours
        val trial=HunterEphemeris(tic,p,t,width)
        val match=HunterTceMatcher.compare(local,trial,times.first().first(),times.last().last())
        val covered=match?.let{HunterTceMatcher.hasPairedCoverage(it,local,trial,times.flatten().asSequence())}
        val pixels=mutableListOf<Map<String,Any>>()
        if(tic==25155310L){
            check(HunterResumableTransport.sha(tp.readBytes())=="f19c373a45aad53729cc309aa9c7cce1133e10debe7bc73984abde590ee45d95")
            for(i in listOf(0,-3,3))for(j in listOf(0,-3,3)){
                if((i==0)!=(j==0))continue
                val audit=DataInputStream(tp.inputStream().buffered()).use{
                    TessPixelAudit.read(it,tic.toString(),98,t+j*st,p+i*sp,width){}
                }
                pixels+=mapOf("period_step" to i,"epoch_step" to j,"audit" to audit)
            }
        }
        out+=mapOf("tic" to tic,"local" to local,"external" to trial,"sp" to sp,"st" to st,
            "duration_source" to if(tic==25155310L)"TEPCat" else "LOCAL_WIDTH_CONDITIONAL_ONLY",
            "comparison" to match,"covered" to covered,"pixels98" to pixels,
            "scope" to "PUBLIC_CLOCK_DIAGNOSTIC_INCOMPLETE_CATALOGUES","promoted" to false)
    }
    result.writeText(GsonBuilder().setPrettyPrinting().serializeNulls().create().toJson(out)+"\n")
}
