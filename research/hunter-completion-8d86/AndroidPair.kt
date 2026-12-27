package com.synthesis.service.worker

import com.synthesis.engine.xilon.*
import com.synthesis.data.remote.api.*
import com.synthesis.data.repository.xilon.XilonRepository
import java.io.File
import java.lang.reflect.Proxy
import java.io.IOException
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowStatFs
import android.app.Application

@RunWith(RobolectricTestRunner::class)
@Config(manifest=Config.NONE,application=Application::class,sdk=[36])
class AndroidPair {
    private fun hash(x:ByteArray)=HunterResumableTransport.sha(x)
    @Suppress("UNCHECKED_CAST")
    private fun <T> offline(api:Class<T>)=Proxy.newProxyInstance(api.classLoader,arrayOf(api)){_,method,_->
        throw IOException("Service unavailable in offline replay: "+method.name)
    } as T

    @Test fun replay() {
        val app=RuntimeEnvironment.getApplication()
        val base=app.noBackupFilesDir
        ShadowStatFs.registerStats(app.filesDir.absolutePath,1000000,750000,700000)
        ShadowStatFs.registerStats(base.absolutePath,1000000,750000,700000)
        val out=File(checkNotNull(System.getProperty("pair.out"))).canonicalFile
        check(out.mkdir())
        val lib=File(checkNotNull(System.getProperty("pair.lib"))).canonicalFile
        val abi=hash(lib.readBytes())
        AstropyBls.bindResearchHostLibrary(lib,abi)
        val roster=File("research/hunter-completion-8d86/pairs.txt").readLines().map{it.split(" ")}
        val selected=roster.filter{it[0]==System.getProperty("pair.tic")}
        val sources=linkedMapOf<String,ByteArray>()
        val (aa,bb)=selected.map{ row ->
            val file=File(row[3])
            val product=HunterProduct(row[0].toLong(),row[1].toInt(),file.name)
            val bytes=file.readBytes()
            check(hash(bytes)==row[2])
            sources[product.url]=bytes
            product
        }
        check(selected.size==2)
        val pair=HunterPair(aa,bb)
        val plan=hash((selected.joinToString("\n"){it.joinToString(" ")}+"\n"+abi).toByteArray())
        val calls=java.util.Collections.synchronizedList(mutableListOf<String>())
        val client=OkHttpClient.Builder().addInterceptor { chain ->
            val request=chain.request()
            val bytes=sources[request.url.toString()] ?: error("No archived service for "+request.url.host)
            calls.add(hash(bytes))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("archived public development")
                .header("Content-Length",bytes.size.toString()).body(bytes.toResponseBody()).build()
        }.build()
        val mast=offline(MastPortalApi::class.java)
        val fits=TessFitsLightCurveEngine(mast,client)
        val vet=HunterAutonomousVetting(fits,XilonRepository(),RealVettingEngine(offline(GaiaApi::class.java),app),mast,app)
        fun runner()=HunterSurveyRunner(app,fits,offline(ExoplanetArchiveApi::class.java),vet,client)
        val cap=64L*1024*1024
        fun open(reopen:Boolean,p:String=plan)=HunterResearchCustodyCapture.openResumable(base,
            "hunter-replay-pair",pair.tic,cap,abi,p,reopen)
        val capture=open(false)
        val progress=File(base,"hunter-replay-pair/research-progress-v1")
        val initial=progress.readBytes()
        val trials=File(base,"public-trials-"+plan)
        val dir=File(base,"hunter-replay-pair")
        val uninterrupted=System.getProperty("pair.reference")=="1"
        require(!uninterrupted || pair.tic!=388104525L)
        val first=try { runBlocking {
            runner().replayPublicDevelopment(pair,capture,plan){ folder ->
                !uninterrupted && folder.listFiles()?.any { it.name.startsWith("alternatives-") &&
                    File(it,"0-native-pair-v1/0-research-a.json").isFile }==true
            }
        }
        } catch(e:java.lang.reflect.UndeclaredThrowableException) {
            val cause=e.cause
            if(pair.tic!=388104525L || cause !is IOException ||
                cause.message!="Service unavailable in offline replay: queryToiTable")throw e
            JSONObject().put("tic",pair.tic).put("plan",plan).put("status","UNRESOLVED_NASA_TOI")
                .put("promotion",false).put("fullWorker",false).put("fap",JSONObject.NULL)
                .put("testException",cause.message)
        }
        File(out,"yield.json").writeText(first.toString())
        println("FIRST="+first.getString("status"))
        val second=if(uninterrupted){
            check(first.getString("status")=="A_BELOW_THRESHOLD" && calls==selected.map{it[2]})
            first
        }else if(pair.tic==388104525L){
            check(first.getString("status")=="UNRESOLVED_NASA_TOI" && calls==selected.map{it[2]})
            first
        }else{
            check(first.getString("status")=="YIELDED")
            val old=trials.walkTopDown().filter { it.isFile && it.parentFile?.name=="0-native-pair-v1" }
                .associateWith { hash(it.readBytes()) to it.lastModified() }
            check(old.size==2)
            check(runCatching {open(true,"a".repeat(64))}.isFailure)
            // Simulate a crash after a content-addressed move, before its index rename.
            // Test in a separate directory so no receipt of the actual run is rolled back.
            val testName="hunter-replay-check"
            fun testOpen(reopen:Boolean)=HunterResearchCustodyCapture.openResumable(base,
                testName,pair.tic,cap,abi,plan,reopen)
            testOpen(false)
            val testDir=File(base,testName)
            check(File(testDir,"research-progress-v1").readBytes().contentEquals(initial))
            val digest=selected[0][2]
            val src=File(selected[0][3])
            val dest=File(testDir,"fits/$digest.fits")
            checkNotNull(dest.parentFile).mkdirs()
            src.copyTo(dest)
            testOpen(true).captureFits(pair.tic,src.name,digest,src.length(),src)
            check(testOpen(true).failure==null)
            val second=runBlocking {runner().replayPublicDevelopment(pair,open(true),plan){false}}
            check(old.all{(file,value)->value==(hash(file.readBytes()) to file.lastModified())})
            check(second.getString("status")!="YIELDED" && !second.getBoolean("promotion"))
            check(calls==selected.map{it[2]}+selected.map{it[2]})
            println("SEALED_FILES_UNCHANGED="+old.size+" RECONCILED_IDENTICAL_COPY REJECTED_DIFFERENT_PLAN")
            second
        }
        File(out,"decision.json").writeText(second.toString())
        open(true).requireOpenCapture()
        for(name in listOf("hunter-replay-pair","hunter-target-outcomes-v1","hunter-unpromoted-v1",trials.name)){
            val from=File(base,name)
            if(!from.exists())continue
            for(f in from.walkTopDown().filter{it.isFile && it.extension!="fits"}){
                val to=File(out,f.relativeTo(base).path)
                checkNotNull(to.parentFile).mkdirs()
                f.copyTo(to)
            }
        }
        val ledger=File(dir,"research-progress-v1")
        val bytes=ledger.readBytes()
        ledger.writeBytes(bytes.copyOf(bytes.size-1))
        check(runCatching{open(true)}.isFailure)
        ledger.writeBytes(bytes)
        open(true)
        val evidence=File(dir,"fits").listFiles()!!.first()
        java.io.RandomAccessFile(evidence,"rw").use { it.setLength(it.length()-1) }
        check(runCatching{open(true)}.isFailure)
        println("ANDROID_HOST API="+android.os.Build.VERSION.SDK_INT+" TIC="+pair.tic+
            " FINAL="+second.getString("status")+
            " REJECTED_TRUNCATED_LEDGER_AND_DAMAGED_INPUT")
    }
}
