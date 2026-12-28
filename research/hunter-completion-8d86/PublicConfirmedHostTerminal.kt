package com.synthesis.service.worker

import com.synthesis.engine.xilon.*
import com.synthesis.data.remote.api.*
import com.synthesis.data.repository.xilon.XilonRepository
import com.synthesis.data.remote.dto.*
import com.google.gson.Gson
import java.io.File
import java.io.IOException
import java.lang.reflect.Proxy
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.json.JSONArray
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowStatFs
import android.app.Application

/** Same original S97/S98 confirmed host regression, one target only. Actual runner;
 * historical catalogue bytes do not represent a contemporaneous live census.
 * Unknown sources are explicitly unavailable. No protected roster or null claim. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest=Config.NONE,application=Application::class,sdk=[36])
class PublicConfirmedHostTerminal {
    private fun hash(x:ByteArray)=HunterResumableTransport.sha(x)
    @Suppress("UNCHECKED_CAST")
    private fun <T> offline(api:Class<T>)=Proxy.newProxyInstance(api.classLoader,arrayOf(api)){_,method,_->
        throw IOException("UNAVAILABLE_NOT_ARCHIVED_SERVICE: "+method.name)
    } as T

    @Test fun confirmedHostNativeFixture() {
        val tic=259377017L
        val app=RuntimeEnvironment.getApplication()
        val base=app.noBackupFilesDir
        ShadowStatFs.registerStats(app.filesDir.absolutePath,1000000,750000,700000)
        ShadowStatFs.registerStats(base.absolutePath,1000000,750000,700000)
        val inputs=File(checkNotNull(System.getProperty("pair.fixture"))).canonicalFile
        val output=File(checkNotNull(System.getProperty("pair.out"))).canonicalFile
        check(output.mkdir())
        val bytes=File(inputs,"input-manifest.json").readBytes()
        check(hash(bytes)==checkNotNull(System.getProperty("pair.manifest")))
        val manifest=JSONObject(bytes.toString(Charsets.UTF_8))
        check(manifest.getLong("tic")==tic && manifest.getString("campaign")=="KNOWN_HOST_RESIDUALS" && !manifest.getBoolean("protected_access") && manifest.getInt("independent_null_units")==0)
        val src=manifest.getJSONArray("source_rows")
        val rows=(0 until src.length()).map{src.getJSONObject(it)}.associateBy{it.getString("name")}
        check(rows.size==src.length())
        fun body(name:String):ByteArray {
            check(Regex("[A-Za-z0-9._-]+").matches(name) && name !in setOf(".",".."))
            val row=rows.getValue(name)
            return File(inputs,name).readBytes().also{check(it.size.toLong()==row.getLong("bytes")&&hash(it)==row.getString("sha256"))}
        }
        val lib=File(checkNotNull(System.getProperty("pair.lib"))).canonicalFile
        val abi=hash(lib.readBytes())
        AstropyBls.bindResearchHostLibrary(lib,abi)
        val plan=hash((hash(bytes)+"\n"+abi).toByteArray())
        val pair=HunterSectorPair.SOUTH_97_98
        val parsed=linkedMapOf<Int,Map<Long,HunterProduct>>()
        val indexes=HunterMastIndexCache(File(base,"hunter-index-v1"))
        for(sector in pair.discovery+pair.validation){
            val data=body("fixture-sector-$sector.txt")
            parsed[sector]=PlanetHunterPolicy.index(data.toString(Charsets.UTF_8),sector)
            indexes.writeValidated(sector,data,hash(data))
        }
        check(HunterSurveyCoverage.pairedRoster(pair.discovery.map{parsed.getValue(it).keys},pair.validation.map{parsed.getValue(it).keys})==setOf(tic))
        val products=(pair.discovery+pair.validation).map{parsed.getValue(it).getValue(tic)}
        val sources=linkedMapOf(HunterSurveyRunner.EB_CSV to "eb.csv",HunterExoMast.listUrl(tic) to "list.json")
        for(p in products) sources[p.url]=p.filename
        val tces=HunterExoMast.list(body("list.json").toString(Charsets.UTF_8))
        check(tces.size==23)
        for(ref in tces){
            val name="${ref.span}-tce${ref.number}.json"
            HunterExoMast.ephemeris(body(name).toString(Charsets.UTF_8),tic,ref)
            sources[HunterExoMast.infoUrl(tic,ref)]=name
        }
        if("ctoi.pipe" in rows)sources[HunterCtoi.url(tic)]="ctoi.pipe"
        check(tic !in PlanetHunterPolicy.ebCatalog(body("eb.csv").toString(Charsets.UTF_8)))
        val calls=java.util.Collections.synchronizedList(mutableListOf<String>())
        val unavailable=java.util.Collections.synchronizedList(mutableListOf<String>())
        val client=OkHttpClient.Builder().addInterceptor { chain ->
            val request=chain.request()
            val name=sources[request.url.toString()] ?: run{unavailable.add(request.url.host);throw IOException("UNAVAILABLE_NOT_ARCHIVED_SERVICE")}
            val data=body(name);calls.add(name)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("exact archived public body")
                .header("Content-Length",data.size.toString()).body(data.toResponseBody()).build()
        }.build()
        val gson=Gson()
        val toiWhere="WHERE tid=$tic"
        val confirmedWhere="WHERE tic_id='TIC $tic' OR tic_id='$tic'"
        val queries=mapOf(
            "SELECT tid,toi,tfopwg_disp FROM toi $toiWhere" to ("toi.json" to TessObjectOfInterestDto::class.java),
            "SELECT pl_name,hostname,tic_id,$NASA_CONFIRMED_TIMING_COLUMNS FROM pscomppars $confirmedWhere" to ("confirmed.json" to ConfirmedExoplanetDto::class.java),
            "SELECT COUNT(*) AS rows_count FROM toi $toiWhere" to ("toi-count.json" to ToiSurveyCountDto::class.java),
            "SELECT COUNT(*) AS rows_count FROM pscomppars $confirmedWhere" to ("confirmed-count.json" to ToiSurveyCountDto::class.java))
        val archive=Proxy.newProxyInstance(ExoplanetArchiveApi::class.java.classLoader,arrayOf(ExoplanetArchiveApi::class.java)){_,method,args->
            check(method.name in setOf("queryToiTable","queryConfirmedTable","queryToiSurveyCount"))
            val query=args[0] as String;check(args[1]=="json")
            val (name,type)=queries[query]?:error("UNAVAILABLE_NOT_ARCHIVED_TAP_QUERY")
            calls.add(name);gson.fromJson<Any>(body(name).toString(Charsets.UTF_8),com.google.gson.reflect.TypeToken.getParameterized(List::class.java,type).type)
        } as ExoplanetArchiveApi
        val prefs=AutonomousPlanetHunterSettings.prefs(app)
        check(AutonomousPlanetHunterSettings.select(app,pair))
        AutonomousPlanetHunterSettings.selectCampaign(app,HunterDiscoveryCampaign.KNOWN_HOST_RESIDUALS)
        check(prefs.edit().putBoolean(AutonomousPlanetHunterSettings.ENABLED,true)
            .putBoolean(AutonomousPlanetHunterSettings.ALERTS,false).commit())
        val mast=offline(MastPortalApi::class.java)
        fun runner():HunterSurveyRunner {
            val fits=TessFitsLightCurveEngine(mast,client)
            val vet=HunterAutonomousVetting(fits,XilonRepository(),RealVettingEngine(offline(GaiaApi::class.java),app),mast,app)
            return HunterSurveyRunner(app,fits,archive,vet,client)
        }
        fun capture(reopen:Boolean)=HunterResearchCustodyCapture.openResumable(base,"hunter-replay-confirmed-public",tic,128L*1024*1024,abi,plan,reopen)
        val first=capture(false)
        val result=runBlocking{runner().runResearchCapture(null,HunterRunSource.MANUAL_WORK,null,first)}
        val dir=File(base,"hunter-replay-confirmed-public")
        val terminalFile=File(dir,"terminal-receipt.json");val manifestFile=File(dir,"manifest.json")
        val status=JSONObject().put("scope","PUBLIC_CONFIRMED_HOST_RESTRICTED_ARCHIVE_FIXTURE_ACTUAL_RUNSURVEY_NOT_LIVE_SURVEY")
            .put("result",result.name).put("calibrationEligible",false).put("fap",JSONObject.NULL)
            .put("scienceStatus",prefs.getString(AutonomousPlanetHunterSettings.STATUS,null))
            .put("sourceCalls",JSONArray(calls.toList())).put("unavailableHosts",JSONArray(unavailable.toList()))
        if(result!=HunterSurveyRunner.Outcome.COMPLETE||!terminalFile.isFile||!manifestFile.isFile){
            status.put("failure",first.failure?:JSONObject.NULL)
            File(output,"result.json").writeText(status.toString())
            for(f in File(base,"hunter-target-outcomes-v1").walkTopDown().filter{it.isFile&&it.extension=="json"}){
                val to=File(output,"outcomes/"+f.relativeTo(File(base,"hunter-target-outcomes-v1")).path);checkNotNull(to.parentFile).mkdirs();f.copyTo(to)
            }
            error("ACTUAL_KNOWN_TCE_TERMINAL_FIXTURE_INCOMPLETE: "+result.name)
        }
        val terminal=terminalFile.readBytes();val receipt=manifestFile.readBytes()
        val record=JSONObject(terminal.toString(Charsets.UTF_8));val saved=JSONObject(receipt.toString(Charsets.UTF_8))
        check(record.getLong("tic")==tic && record.getString("event")=="CURSOR_COMMITTED")
        check(saved.getString("terminalReceiptSha256")==hash(terminal)&&!saved.getBoolean("calibrationEligible")&&saved.isNull("completeFamilyMaximum"))
        val before=calls.toList();val beforeUnavailable=unavailable.toList()
        val resumed=runBlocking{runner().runResearchCapture(null,HunterRunSource.MANUAL_WORK,null,capture(true))}
        check(resumed==HunterSurveyRunner.Outcome.COMPLETE&&before==calls.toList()&&beforeUnavailable==unavailable.toList())
        check(terminalFile.readBytes().contentEquals(terminal)&&manifestFile.readBytes().contentEquals(receipt))
        val admitted=record.getJSONArray("verifiedProducts");check(admitted.length()==2)
        for(i in 0 until admitted.length()){val q=admitted.getJSONObject(i);check(q.getString("sha256")==rows.getValue(q.getString("filename")).getString("sha256"))}
        val grids=record.getJSONArray("completedGrids");val passes=(0 until grids.length()).map{grids.getJSONObject(it).getInt("pass")}.distinct().sorted()
        status.put("terminalReceiptSha256",hash(terminal)).put("manifestSha256",hash(receipt))
            .put("gridCount",grids.length()).put("passes",JSONArray(passes)).put("residualExecuted",passes.any{it>1})
            .put("decision",record.getString("workerScientificDecision"))
            .put("candidateCountBeforeHistory",record.opt("workerCandidateCountBeforeHistory"))
            .put("preHistoryAlertEligibleCount",record.opt("preHistoryOperationalAlertEligibleCount"))
            .put("terminalEndpoint",record.getJSONObject("terminalFamilyEndpoint"))
            .put("operationalEndpoint",record.getJSONObject("operationalBinaryEndpoint"))
            .put("resumedWithoutAdditionalSourceCalls",true).put("fullWorkerRunnerExecuted",true).put("actualWorkManagerDeviceExecuted",false)
        File(output,"result.json").writeText(status.toString())
        for(f in dir.walkTopDown().filter{it.isFile}){val to=File(output,"custody/"+f.relativeTo(dir).path);checkNotNull(to.parentFile).mkdirs();f.copyTo(to)}
        println("PUBLIC_CONFIRMED_HOST_TERMINAL_COMPLETE "+hash(terminal)+" GRIDS="+grids.length()+" PASSES="+passes.joinToString(",")+" DECISION="+record.getString("workerScientificDecision")+" NO_FAP")
    }
}
