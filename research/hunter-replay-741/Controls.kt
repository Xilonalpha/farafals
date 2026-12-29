package com.synthesis.engine.xilon

import com.google.gson.GsonBuilder
import com.synthesis.data.remote.api.MastPortalApi
import com.synthesis.service.worker.HunterResumableTransport
import java.io.File
import java.lang.reflect.Proxy
import okhttp3.OkHttpClient
import org.json.JSONObject

/** Post-hoc attribution. Never changes the blind results and never chooses another ephemeris. */
fun main(args:Array<String>) {
    val root=File(args.single())
    val index=JSONObject(File(root,"complete.json").readText())
    val bytes=File("repair_audit/lot101/sector3.fits").readBytes()
    val hash="8fc37ca3d0e9f065f74505aaad536554b171627792f22bacb442e515603ed241"
    check(HunterResumableTransport.sha(bytes)==hash && index.getJSONArray("inputs").getString(1)==hash)
    val api=Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
        arrayOf(MastPortalApi::class.java)) { _,_,_ -> error("offline") } as MastPortalApi
    val engine=TessFitsLightCurveEngine(api,OkHttpClient.Builder().addInterceptor { error("offline") }.build())
    val data=checkNotNull(engine.parseTessFitsLightCurve(bytes)?.measuredRows())
    check(data.times.size==12370)
    fun trend(f:DoubleArray)=engine.detrendLightCurve(data.times,f,checkNotNull(data.fluxErrors),true,true)
    val baseline=trend(data.fluxes)
    val results=(1..6).map { id ->
        val label="case-"+id
        val receipt=File(File(root,label),"validation.json").readBytes()
        check(HunterResumableTransport.sha(receipt)==index.getJSONObject("records").getString(label))
        val r=JSONObject(receipt.toString(Charsets.UTF_8)).getJSONObject("reviews").getJSONObject("standard")
        val box=r.getJSONObject("box")
        val inject=index.getJSONArray("cases").getJSONObject(id)
        val p=inject.getDouble("period");val t=inject.getDouble("center");val h=inject.getDouble("hours")
        val d=inject.getDouble("ppm")/1e6
        val f=data.fluxes.copyOf()
        for(i in f.indices) if(kotlin.math.abs(Math.IEEEremainder(data.times[i]-t,p))<=h/48)f[i]*=1-d
        val injected=trend(f)
        fun fixed(rows:List<RawFitsCadence>)=predictSector(rows,box.getDouble("epochBtjd"),
            box.getDouble("periodDays"),box.getDouble("durationHours"),box.getDouble("depthPpm")/1e6)
        val replay=fixed(injected)
        val prior=r.getJSONObject("holdout").getJSONObject("baseline")
        check(prior.getString("status")==replay.status && prior.getInt("covered")==replay.covered &&
            prior.getInt("supported")==replay.supported && prior.getInt("control")==replay.control)
        linkedMapOf("case" to id,"unchangedB_atA" to fixed(baseline),"injectedB_atA" to replay,
            "injectedB_atTruth" to predictSector(injected,t,p,h,d),
            "unchangedB_atTruth" to predictSector(baseline,t,p,h,d))
    }
    println(GsonBuilder().setPrettyPrinting().create().toJson(results))
}
