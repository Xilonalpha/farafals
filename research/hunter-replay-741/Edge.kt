package com.synthesis.engine.xilon

import com.google.gson.GsonBuilder
import com.synthesis.data.remote.api.MastPortalApi
import com.synthesis.service.worker.HunterResumableTransport
import java.io.File
import java.lang.reflect.Proxy
import kotlin.math.abs
import okhttp3.OkHttpClient

// Separate research ABI. Does not replace or call the app's original JNI symbol.
internal object Circular {
    external fun match(input:DoubleArray,p:Double):DoubleArray?
    fun data(a:List<RawFitsCadence>):DoubleArray {
        val n=a.size
        val sorted=a.map { it.detrendedFlux }.sorted()
        val mid=(sorted[(n-1)/2]+sorted[n/2])/2
        val packed=DoubleArray(3*n)
        for(i in a.indices) {
            val sigma=checkNotNull(a[i].fluxError)
            packed[i]=a[i].btjd-a.first().btjd
            packed[i+n]=a[i].detrendedFlux-mid
            packed[i+2*n]=1.0/(sigma*sigma)
        }
        return packed
    }
}

fun main(args:Array<String>){
    val vendor=File(args[0]).canonicalFile
    AstropyBls.bindResearchHostLibrary(vendor,args[1])
    val lib=File(args[2]).canonicalFile
    fun digest()=HunterResumableTransport.sha(lib.readBytes())
    check(digest()==args[3])
    System.load(lib.absolutePath)
    check(digest()==args[3])
    check(Circular.match(doubleArrayOf(0.0,1.0,.1,.2,1.0,0.0),1.0)==null)
    val stub=Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
        arrayOf(MastPortalApi::class.java)) { _,_,_ -> error("offline") } as MastPortalApi
    val engine=TessFitsLightCurveEngine(stub,OkHttpClient.Builder().addInterceptor { error("offline") }.build())
    fun pair(path:String,hash:String):Triple<DoubleArray,DoubleArray,DoubleArray>{
        val bytes=File("repair_audit/lot101",path).readBytes()
        check(HunterResumableTransport.sha(bytes)==hash)
        val rows=checkNotNull(engine.parseTessFitsLightCurve(bytes)?.measuredRows())
        return Triple(rows.times,rows.fluxes,checkNotNull(rows.fluxErrors))
    }
    val rawA=pair("sample.fits","4b2aa5d5584b4cc3f4e56eb6d39476ceb3d9176921d5074915f6dd70e189487e")
    val rawB=pair("sector3.fits","8fc37ca3d0e9f065f74505aaad536554b171627792f22bacb442e515603ed241")
    val rows=mutableListOf<Any>()
    for ((p,h) in listOf(2.317 to 2.4,4.731 to 3.2)) for (ppm in listOf(800,3000))
    for (offset in listOf(0.0,-.25,.25,-.75,.75,-1.25,1.25,null)){
        val start=rawA.first.first()
        val center=start+if(offset==null)p/4 else offset*h/48
        fun series(raw:Triple<DoubleArray,DoubleArray,DoubleArray>):List<RawFitsCadence>{
            val values=raw.second.copyOf()
            for(j in values.indices) if(abs(Math.IEEEremainder(raw.first[j]-center,p))<=h/48)
                values[j]*=1-ppm/1e6
            return engine.detrendLightCurve(raw.first,values,raw.third,true,true)
        }
        val a=series(rawA)
        val v=checkNotNull(AstropyBls.prepare(a))
        val legacy=checkNotNull(v.legacyRawWordsForStatusParityV1(p)).map{Double.fromBits(it)}.toDoubleArray()
        val full=checkNotNull(Circular.match(Circular.data(a),p))
        val b=series(rawB)
        fun checkB(values:DoubleArray):Map<String,Any> {
            check(values.size==7 && values.all { it.isFinite() } && values[0]==values[6])
            val epoch=start+values[4]
            val dt=abs(Math.IEEEremainder(epoch-center,p))
            val check=predictSector(b,epoch,p,values[3]*24,values[1])
            return linkedMapOf("fit" to values,"timingMinutes" to dt*1440,"hit" to (dt<=h/48),"B" to check)
        }
        rows.add(linkedMapOf("period" to p,"hours" to h,"ppm" to ppm,"offset" to offset,"center" to center,
            "input" to v.researchInputSha256V2 {},"legacy" to checkB(legacy),"cyclic" to checkB(full)))
    }
    check(rows.size==32)
    println(GsonBuilder().serializeNulls().create().toJson(linkedMapOf(
        "legacyAbi" to args[1],"cyclicAbi" to args[3],"trials" to rows)))
}
