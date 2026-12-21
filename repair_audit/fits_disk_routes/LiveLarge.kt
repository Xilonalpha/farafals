package com.synthesis.engine.xilon
import com.synthesis.data.remote.api.MastPortalApi
import java.io.File
import java.lang.reflect.Proxy
import java.security.MessageDigest
import okhttp3.OkHttpClient
fun main(args:Array<String>) {
    val f=File(args.single())
    check(f.length()>18L*1024*1024)
    val digest=MessageDigest.getInstance("SHA-256")
    f.inputStream().use { input ->
        val bytes=ByteArray(65536)
        while(true) { val n=input.read(bytes); if(n<0)break; digest.update(bytes,0,n) }
    }
    val api=Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,arrayOf(MastPortalApi::class.java)) {_,_,_-> error("No substituted photometry: parse original MAST file") } as MastPortalApi
    val engine=TessFitsLightCurveEngine(api,OkHttpClient())
    val t=checkNotNull(engine.parseTessFitsLightCurve(f))
    // The compatibility path is used only as a verification oracle, never as the app transport.
    val array=checkNotNull(engine.parseTessFitsLightCurve(f.readBytes()))
    check(t.times.contentEquals(array.times) && t.fluxes.contentEquals(array.fluxes))
    check(checkNotNull(t.fluxErrors).contentEquals(checkNotNull(array.fluxErrors)))
    check(checkNotNull(t.cadenceNumbers).contentEquals(checkNotNull(array.cadenceNumbers)))
    check(t.headerTicId?.trimStart('0')=="30110465" && t.sector==97)
    check(matchesTessCadence(t.nativeCadenceSeconds,20))
    check(t.qualityFlagStatus=="FILTERED_QUALITY_ZERO")
    println("bytes=${f.length()} sha=${digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }} TIC=${t.headerTicId} sector=${t.sector} raw=${t.totalRows} accepted=${t.times.size} cadence=${t.nativeCadenceSeconds} column=${t.fluxColumnName} flux_unit=${t.fluxUnit} timing=${t.timeScaleHeader}")
}
