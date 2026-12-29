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
class HunterExactAppTerminalReplayTest {
    private fun hash(x:ByteArray)=HunterResumableTransport.sha(x)
    @Suppress("UNCHECKED_CAST")
    private fun <T> offline(api:Class<T>)=Proxy.newProxyInstance(api.classLoader,arrayOf(api)){_,method,_->
        throw IOException("Service unavailable in offline replay: "+method.name)
    } as T

    /** One previously published permanent regression, exact original FITS and
     * current institutional responses. The four index bodies are explicitly
     * restricted public metadata fixtures, NOT full survey indexes. Only the
     * actual runner's normal A/B intersection/eligibility logic selects one
     * remaining target. No extra light curves are opened. No FAP or null claim. */
    @Test fun exactAppPublicTerminalFixture() {
        val expectedHead=checkNotNull(System.getProperty("pair.expectedHead"))
        check(expectedHead.matches(Regex("[0-9a-f]{40}")))
        val build=com.synthesis.AppBuildIdentity.current
        check(build.exactCommit==expectedHead && build.sourceState=="CLEAN" &&
            build.applicationId=="com.syntesys.debug" && com.synthesis.BuildConfig.DEBUG &&
            com.synthesis.BuildConfig.BUILD_TYPE=="debug") {
            "ACTUAL_APP_IDENTITY_UNVERIFIED head=${build.head} state=${build.sourceState} applicationId=${build.applicationId} expected=${expectedHead}"
        }
        println("ACTUAL_APP_IDENTITY_VERIFIED ${build.applicationId} ${build.sourceState} ${build.exactCommit}")
        val tic=15363900L
        val app=RuntimeEnvironment.getApplication()
        val base=app.noBackupFilesDir
        ShadowStatFs.registerStats(app.filesDir.absolutePath,1000000,750000,700000)
        ShadowStatFs.registerStats(base.absolutePath,1000000,750000,700000)
        val folder=File(checkNotNull(System.getProperty("pair.fixture"))).canonicalFile
        val output=File(checkNotNull(System.getProperty("pair.out"))).canonicalFile
        check(output.mkdir())
        val allowed=linkedMapOf(
            "tess2019085135100-s0010-0000000015363900-0140-s_lc.fits" to "9eb1387ea84ed9f0f1685a7ca2b09aac3a0fd2b9e9a12b5cccbe7c2fc1649449",
            "tess2019112060037-s0011-0000000015363900-0143-s_lc.fits" to "ab7a076a8b54e87df0713fd03d01e735bfec9a0725669e8a67d2aa16b9b2f2c8",
            "toi.json" to "3fbbd4c6d76130399b0c79cdf41758669224a91e05b7b216953f0c9728750865",
            "confirmed.json" to "3fbbd4c6d76130399b0c79cdf41758669224a91e05b7b216953f0c9728750865",
            "toi-count.json" to "1c9b6083f7e96c9f7aa411b7c9b9f20f339cf18c0c0ccc23f27165e341012ddc",
            "confirmed-count.json" to "1c9b6083f7e96c9f7aa411b7c9b9f20f339cf18c0c0ccc23f27165e341012ddc",
            "exo-tce.json" to "7a25e31c170fc23257f1c8fbd25001573814c95e32f864ffc365856b6f9d15a4",
            "ctoi.pipe" to "27560dfe85cc3ed65173029ac0ab3564012ae4eb19752cfff8359b7b363d971d",
            "eb.csv" to "97e81f6c01716a431379ab6bd37d1182b611a485107110e0eba830f817ba7a8f",
            "fixture-sector-9.txt" to "fd60eb34d8a5b0cc9b3fc638fa1810e38eccaf7dee84cc691e1628227f0cb3ce",
            "fixture-sector-10.txt" to "153c5887fc73b02c596b558135b254084e16ece0380dd38913951abcb5f1f7d5",
            "fixture-sector-11.txt" to "413cf8aa7d9e598ab36ce0d3bde788fec4288ce9337ef6b3fcf27447c7f580b9",
            "fixture-sector-12.txt" to "bd35b63f32647731e3f7ae8c6803a6df711308921152a3c1c34e27913f57c84e")
        fun body(name:String)=File(folder,name).readBytes().also{check(hash(it)==allowed.getValue(name))}
        val lib=File(checkNotNull(System.getProperty("pair.lib"))).canonicalFile
        val abi=hash(lib.readBytes())
        AstropyBls.bindResearchHostLibrary(lib,abi)
        val plan=hash(("PUBLIC_TIC15363900_RESTRICTED_ACTUAL_ARCHIVE_FIXTURE_V1\n"+
            allowed.entries.joinToString("\n"){it.key+" "+it.value}+"\n"+abi).toByteArray())
        val pair=HunterSectorPair.SOUTH_9_12
        val parsed=linkedMapOf<Int,Map<Long,HunterProduct>>()
        val indexes=HunterMastIndexCache(File(base,"hunter-index-v1"))
        for(sector in pair.discovery+pair.validation){
            val bytes=body("fixture-sector-$sector.txt")
            parsed[sector]=PlanetHunterPolicy.index(bytes.toString(Charsets.UTF_8),sector)
            // Legacy cache envelope is intentional: it does not pretend the
            // restricted fixture bytes are the complete live source URL.
            indexes.writeValidated(sector,bytes,hash(bytes))
        }
        check(HunterSurveyCoverage.pairedRoster(pair.discovery.map{parsed.getValue(it).keys},
            pair.validation.map{parsed.getValue(it).keys})==setOf(tic))
        val productA=parsed.getValue(10).getValue(tic)
        val productB=parsed.getValue(11).getValue(tic)
        val sources=linkedMapOf(productA.url to productA.filename,productB.url to productB.filename,
            HunterSurveyRunner.EB_CSV to "eb.csv",HunterExoMast.listUrl(tic) to "exo-tce.json",
            HunterCtoi.url(tic) to "ctoi.pipe")
        check(tic !in PlanetHunterPolicy.ebCatalog(body("eb.csv").toString(Charsets.UTF_8)))
        val calls=java.util.Collections.synchronizedList(mutableListOf<String>())
        val client=OkHttpClient.Builder().addInterceptor { chain ->
            val request=chain.request()
            val name=sources[request.url.toString()] ?: throw IOException("UNAVAILABLE_NOT_ARCHIVED_SERVICE")
            val bytes=body(name); calls.add(name)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("exact public archived body")
                .header("Content-Length",bytes.size.toString()).body(bytes.toResponseBody()).build()
        }.build()
        val gson=com.google.gson.Gson()
        val toiWhere="WHERE tid=$tic"
        val confirmedWhere="WHERE tic_id='TIC $tic' OR tic_id='$tic'"
        val queries=mapOf(
            "SELECT tid,toi,tfopwg_disp FROM toi $toiWhere" to ("toi.json" to com.synthesis.data.remote.dto.TessObjectOfInterestDto::class.java),
            "SELECT pl_name,hostname,tic_id,$NASA_CONFIRMED_TIMING_COLUMNS FROM pscomppars $confirmedWhere" to ("confirmed.json" to com.synthesis.data.remote.dto.ConfirmedExoplanetDto::class.java),
            "SELECT COUNT(*) AS rows_count FROM toi $toiWhere" to ("toi-count.json" to com.synthesis.data.remote.dto.ToiSurveyCountDto::class.java),
            "SELECT COUNT(*) AS rows_count FROM pscomppars $confirmedWhere" to ("confirmed-count.json" to com.synthesis.data.remote.dto.ToiSurveyCountDto::class.java))
        val archive=Proxy.newProxyInstance(ExoplanetArchiveApi::class.java.classLoader,
            arrayOf(ExoplanetArchiveApi::class.java)){_,method,args->
            check(method.name in setOf("queryToiTable","queryConfirmedTable","queryToiSurveyCount"))
            val query=args[0] as String
            check(args[1]=="json")
            val (name,type)=queries[query] ?: error("UNAVAILABLE_NOT_ARCHIVED_TAP_QUERY")
            calls.add(name)
            gson.fromJson<Any>(body(name).toString(Charsets.UTF_8),
                com.google.gson.reflect.TypeToken.getParameterized(List::class.java,type).type)
        } as ExoplanetArchiveApi
        val prefs=AutonomousPlanetHunterSettings.prefs(app)
        check(AutonomousPlanetHunterSettings.select(app,pair))
        AutonomousPlanetHunterSettings.selectCampaign(app,HunterDiscoveryCampaign.NO_RECORDED_EVENTS)
        check(prefs.edit().putBoolean(AutonomousPlanetHunterSettings.ENABLED,true)
            .putBoolean(AutonomousPlanetHunterSettings.ALERTS,false).commit())
        val mast=offline(MastPortalApi::class.java)
        // The real Gradle-compiled repository and Room implementation, not the
        // standalone host's XilonRepository/BuildConfig or UI stubs.
        val db=androidx.room.Room.inMemoryDatabaseBuilder(app,com.synthesis.data.local.SynthesisDatabase::class.java).build()
        val astrometry=com.synthesis.engine.astrometry.AstrometryEngine()
        val validation=com.synthesis.engine.validation.TessHeasarcValidationEngine(astrometry)
        val simbad=offline(SimbadTapApi::class.java)
        val vizier=offline(VizieRTapApi::class.java)
        val gaia=offline(GaiaApi::class.java)
        val pure=com.synthesis.data.repository.xilon.PureTicCatalogRepository(db.pureTicDao(),db.cachedExoplanetDao(),astrometry,validation,archive,simbad,vizier,client)
        val repo=XilonRepository(db,app,offline(MastExoApi::class.java),mast,archive,gaia,simbad,vizier,
            XilonTransitDetector(astrometry),db.xilonDiscoveryDao(),pure,astrometry,validation)
        fun runner():HunterSurveyRunner {
            val fits=TessFitsLightCurveEngine(mast,client)
            val vet=HunterAutonomousVetting(fits,repo,RealVettingEngine(gaia,app),mast,app)
            return HunterSurveyRunner(app,fits,archive,vet,client)
        }
        fun capture(reopen:Boolean)=HunterResearchCustodyCapture.openResumable(base,
            "hunter-replay-permanent-public",tic,64L*1024*1024,abi,plan,reopen)
        val first=capture(false)
        val result=runBlocking{runner().runResearchCapture(null,HunterRunSource.MANUAL_WORK,null,first)}
        val targetRoot=File(base,"hunter-target-outcomes-v1")
        val dir=File(base,"hunter-replay-permanent-public")
        val terminalFile=File(dir,"terminal-receipt.json")
        val manifestFile=File(dir,"manifest.json")
        val status=JSONObject().put("scope","PUBLIC_RESTRICTED_METADATA_FIXTURE_ACTUAL_RUNSURVEY_NOT_LIVE_SURVEY")
            .put("result",result.name).put("calibrationEligible",false).put("fap",JSONObject.NULL)
            .put("scienceStatus",prefs.getString(AutonomousPlanetHunterSettings.STATUS,null))
            .put("sourceCalls",org.json.JSONArray(calls.toList()))
        if(result!=HunterSurveyRunner.Outcome.COMPLETE || !terminalFile.isFile || !manifestFile.isFile){
            status.put("failure",first.failure?:JSONObject.NULL)
            File(output,"result.json").writeText(status.toString())
            // Persist incomplete evidence; do not turn an unavailable route into success.
            for(f in targetRoot.walkTopDown().filter{it.isFile&&it.extension=="json"}){
                val to=File(output,"outcomes/"+f.relativeTo(targetRoot).path);to.parentFile.mkdirs();f.copyTo(to)
            }
            error("ACTUAL_WORKER_TERMINAL_FIXTURE_INCOMPLETE: "+result.name)
        }
        val manifest=manifestFile.readBytes()
        val terminal=terminalFile.readBytes()
        val record=JSONObject(terminal.toString(Charsets.UTF_8))
        check(record.getLong("tic")==tic && record.getString("event")=="CURSOR_COMMITTED")
        val writer=record.getJSONObject("receiptWriterBuild")
        check(writer.getString("source_exact_git_commit")==expectedHead &&
            writer.getString("app_application_id")=="com.syntesys.debug" &&
            writer.getString("source_git_state")=="CLEAN") { "TERMINAL_RECEIPT_SOURCE_NOT_EXACT" }
        val manifestJson=JSONObject(manifest.toString(Charsets.UTF_8))
        check(manifestJson.getString("terminalReceiptSha256")==hash(terminal))
        check(!manifestJson.getBoolean("calibrationEligible")&&manifestJson.isNull("completeFamilyMaximum"))
        val before=calls.toList()
        val resumed=runBlocking{runner().runResearchCapture(null,HunterRunSource.MANUAL_WORK,null,capture(true))}
        check(resumed==HunterSurveyRunner.Outcome.COMPLETE && before==calls.toList())
        check(manifestFile.readBytes().contentEquals(manifest)&&terminalFile.readBytes().contentEquals(terminal))
        val products=record.getJSONArray("verifiedProducts")
        check(products.length()==2)
        for(i in 0 until products.length()){
            val row=products.getJSONObject(i)
            check(row.getString("sha256")==allowed[row.getString("filename")])
        }
        status.put("terminalReceiptSha256",hash(terminal)).put("manifestSha256",hash(manifest))
            .put("gridCount",manifestJson.getInt("verifiedGridCount")).put("decision",record.getString("workerScientificDecision"))
            .put("terminalEndpoint",record.getJSONObject("terminalFamilyEndpoint"))
            .put("operationalEndpoint",record.getJSONObject("operationalBinaryEndpoint"))
            .put("resumedWithoutAdditionalSourceCalls",true)
            .put("fullWorkerRunnerExecuted",true).put("actualWorkManagerDeviceExecuted",false)
            .put("actualGradleAppBytecode",true).put("exactWriterCommit",expectedHead)
            .put("actualNativeAndroidBinary",false)
        File(output,"result.json").writeText(status.toString())
        // Exact immutable custody package. Public target only; no protected roster.
        for(f in dir.walkTopDown().filter{it.isFile && it.extension!="fits"}){
            val to=File(output,"custody/"+f.relativeTo(dir).path);to.parentFile.mkdirs();f.copyTo(to)
        }
        db.close()
        println("EXACT_APP_PUBLIC_TERMINAL_FIXTURE_COMPLETE "+status.getString("terminalReceiptSha256")+
            " GRIDS="+status.getInt("gridCount")+" DECISION="+status.getString("decision")+" NO_FAP")
    }
}
