package com.synthesis.engine.xilon
import com.synthesis.data.remote.api.MastPortalApi
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.lang.reflect.Proxy
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okio.*
fun main(args:Array<String>) = runBlocking {
    val f=File(args.single())
    val uri="mast:TESS/product/tess2021336043614-s0046-0000000110996418-0217-s_lc.fits"
    val api=Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,arrayOf(MastPortalApi::class.java)) {_,_,_-> throw IOException() } as MastPortalApi
    val client=OkHttpClient.Builder().addInterceptor { c ->
        check(c.request().url.queryParameter("uri")==uri.removeSuffix("_lc.fits")+"_tp.fits")
        val b=object:ResponseBody(){
            val content=f.source().buffer()
            override fun contentType():MediaType?=null
            override fun contentLength()=f.length()
            override fun source():BufferedSource=content
        }
        Response.Builder().request(c.request()).protocol(Protocol.HTTP_1_1).code(200).message("exact MAST recorded bytes").body(b).build()
    }.build()
    val engine=TessFitsLightCurveEngine(api,client)
    val raw=DataInputStream(f.inputStream().buffered()).use { input -> TessPixelAudit.read(input,"110996418",46,2552.121595779,1.8555546999,2.4) {} }
    val audited=engine.auditPixelEvent("110996418",46,uri,2552.121595779,1.8555546999,2.4)
    check(raw.totalRows>0 && audited.copy(uri=null,sourceSha256=null)==raw) { "old=$raw, new=$audited" }
    val sha=f.inputStream().use { input ->
        val d=MessageDigest.getInstance("SHA-256")
        val buffer=ByteArray(65536)
        while(true){val n=input.read(buffer);if(n<0)break;d.update(buffer,0,n)}
        d.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }
    check(sha==audited.sourceSha256)
    println("bytes=${f.length()} sha=$sha status=${audited.status} total_rows=${audited.totalRows} usable_rows=${audited.usableRows} events=${audited.events}")
}
