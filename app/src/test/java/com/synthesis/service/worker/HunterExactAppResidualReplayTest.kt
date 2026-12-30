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

/** Same original S97/S98 known TCE regression, one target only. Actual runner;
 * historical catalogue bytes do not represent a contemporaneous live census.
 * Unknown sources are explicitly unavailable. No protected roster or null claim. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest=Config.NONE,application=Application::class,sdk=[36])
class HunterExactAppResidualReplayTest {
    private fun hash(x:ByteArray)=HunterResumableTransport.sha(x)
    @Suppress("UNCHECKED_CAST")
    private fun <T> offline(api:Class<T>)=Proxy.newProxyInstance(api.classLoader,arrayOf(api)){_,method,_->
        throw IOException("UNAVAILABLE_NOT_ARCHIVED_SERVICE: "+method.name)
    } as T

    @Test fun knownTceResidualFixture() = runExactFixture(231717326L, HunterDiscoveryCampaign.INDEX_ROSTER, 8)
    @Test fun confirmedHostResidualFixture() = runExactFixture(259377017L, HunterDiscoveryCampaign.KNOWN_HOST_RESIDUALS, 23)
    private fun runExactFixture(tic:Long,campaign:HunterDiscoveryCampaign,tceCount:Int) {
        val expectedHead=checkNotNull(System.getProperty("pair.expectedHead"))
        check(expectedHead.matches(Regex("[0-9a-f]{40}")))
        val build=com.synthesis.AppBuildIdentity.current
        check(build.exactCommit==expectedHead && build.sourceState=="CLEAN" &&
            build.applicationId=="com.syntesys.debug" && com.synthesis.BuildConfig.DEBUG &&
            com.synthesis.BuildConfig.BUILD_TYPE=="debug")
        println("ACTUAL_APP_IDENTITY_VERIFIED ${build.applicationId} ${build.sourceState} ${build.exactCommit}")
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
        check(manifest.getLong("tic")==tic && manifest.getString("campaign")==campaign.name && !manifest.getBoolean("protected_access") && manifest.getInt("independent_null_units")==0)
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
        check(tces.size==tceCount)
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
        AutonomousPlanetHunterSettings.selectCampaign(app,campaign)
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
        fun capture(reopen:Boolean)=HunterResearchCustodyCapture.openResumable(base,"hunter-replay-exact-residual-$tic",tic,128L*1024*1024,abi,plan,reopen)
        val first=capture(false)
        val result=runBlocking{runner().runResearchCapture(null,HunterRunSource.MANUAL_WORK,null,first)}
        val dir=File(base,"hunter-replay-exact-residual-$tic")
        val terminalFile=File(dir,"terminal-receipt.json");val manifestFile=File(dir,"manifest.json")
        val status=JSONObject().put("scope","PUBLIC_RESTRICTED_RESIDUAL_FIXTURE_EXACT_GRADLE_APP_NOT_LIVE_SURVEY")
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
        val writer=record.getJSONObject("receiptWriterBuild")
        check(writer.getString("source_exact_git_commit")==expectedHead && writer.getString("app_application_id")=="com.syntesys.debug" && writer.getString("source_git_state")=="CLEAN")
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
            .put("resumedWithoutAdditionalSourceCalls",true).put("fullWorkerRunnerExecuted",true).put("actualWorkManagerDeviceExecuted",false).put("actualGradleAppBytecode",true).put("exactWriterCommit",expectedHead).put("actualNativeAndroidBinary",false)
        File(output,"result.json").writeText(status.toString())
        for(f in dir.walkTopDown().filter{it.isFile&&it.extension!="fits"}){val to=File(output,"custody/"+f.relativeTo(dir).path);checkNotNull(to.parentFile).mkdirs();f.copyTo(to)}
        // Preserve the actual runtime outputs above even if any new assertion fails.
        val audit=verifyCumulativeCustody(tic,record,dir)
        status.put("cumulativeCustody",audit)
        File(output,"result.json").writeText(status.toString())
        db.close()
        println("EXACT_APP_CUMULATIVE_CUSTODY "+audit.toString()+" NO_FAP")
        println("EXACT_APP_RESIDUAL_TERMINAL_COMPLETE "+hash(terminal)+" GRIDS="+grids.length()+" PASSES="+passes.joinToString(",")+" DECISION="+record.getString("workerScientificDecision")+" NO_FAP")
    }
    private fun verifyCumulativeCustody(tic:Long,record:JSONObject,dir:File):JSONObject {
        val known=tic==231717326L
        check(record.getString("workerScientificDecision")==if(known)"hunter1|A_BELOW_THRESHOLD" else "hunter1|B_CONTROL_ALERT")
        check(record.getInt("workerCandidateCountBeforeHistory")==if(known)1 else 0)
        check(record.getInt("preHistoryOperationalAlertEligibleCount")==0)
        val grids=record.getJSONArray("completedGrids")
        val actual=(0 until grids.length()).map{g->
            val row=grids.getJSONObject(g);Triple(row.getInt("pass"),row.getString("band"),row.getInt("requestedGridPoints"))
        }
        check(actual==if(known)listOf(Triple(1,"STANDARD",4096),Triple(2,"STANDARD",4096)) else
            listOf(Triple(1,"SHORT_REVIEW_ONLY",2823),Triple(1,"ULTRA_REVIEW_ONLY",5860),
                   Triple(1,"STANDARD",4096),Triple(1,"DENSE_PHASE_REVIEW_ONLY",8191)))
        // Expected weight words and total bits were independently reconstructed
        // from the original public FITS A products, actual masks and exact Prepared digests.
        for(i in 0 until grids.length()){
            val g=grids.getJSONObject(i)
            val a=g.getJSONObject("researchDiagonalWeightContrast")
            val order=g.getJSONObject("orderedScoreReadback")
            val expectedWeight=if(!known)"4760266038210060150" else if(g.getInt("pass")==1)
                "4756525320854400986" else "4756222063174327253"
            val expectedDigest=if(!known)"2bb6b36a308f8dc9212d1f27721f2b44b738d7e1a496f2af9fbb70664e867ba9"
                else if(g.getInt("pass")==1)"06c39d39b3c63eea82ed8d6f34afdc9221ae00ded3f9b058cb5b904df62d48d1"
                else "b135ce900ffdec74558b287b08444227c492c9559e958d22e8a14659fcd9f48d"
            check(a.getString("status")=="COMPLETE_DIRECT_WEIGHTED_CONTRAST_NOT_CALIBRATION"&&
                a.getString("totalWeightBits")==expectedWeight&&a.getString("orderedTimeWeightBitsSha256")==expectedDigest)
            check(a.getInt("rows")==g.getInt("discoveryCadences")&&!a.getBoolean("usesHoldoutFlux")&&
                !a.getBoolean("calibrationEligible")&&a.isNull("wholeFamilyMaximum"))
            check(a.getString("gridExecutionScopeSha256")==g.getString("gridExecutionScopeSha256")&&
                a.getString("ordinalScoreSha256")==order.getString("ordinalScoreSha256")&&
                a.getString("rawGridArchiveIdentitySha256")==order.getJSONObject("rawArchive").getString("identitySha256"))
            val sr=order.getDouble("observedPositiveGridMaximum"); val weight=a.getDouble("totalWeight")
            val q=(weight*sr)*sr
            check(a.getString("maximumSignalResidueBits")==sr.toRawBits().toString()&&
                a.getString("maximumDiagonalContrastQBits")==q.toRawBits().toString()&&
                a.getDouble("maximumDiagonalContrastQ").toRawBits()==q.toRawBits())
            val noRows=HunterTargetOutcomeReceipt.withResearchDiagonalWeightContrast(JSONObject(g.toString()),emptyList())
                .getJSONObject("researchDiagonalWeightContrast")
            check(noRows.getString("status")=="UNAVAILABLE_DISCOVERY_CADENCE_IDENTITY"&&
                noRows.isNull("maximumDiagonalContrastQ")&&!noRows.getBoolean("calibrationEligible"))
            val unweighted=HunterTargetOutcomeReceipt.withResearchDiagonalWeightContrast(
                JSONObject(g.toString()).put("weightingMode","UNWEIGHTED_NO_FLUX_ERR"),emptyList())
                .getJSONObject("researchDiagonalWeightContrast")
            check(unweighted.getString("status")=="UNAVAILABLE_NOT_DIAGONAL_INVERSE_VARIANCE_WEIGHTED"&&
                unweighted.isNull("maximumDiagonalContrastQ"))
        }
        val lanes=record.getJSONObject("analysisLaneTrace").getJSONArray("lanes")
        val laneRows=(0 until lanes.length()).map{lanes.getJSONObject(it)}
        val mask=laneRows.filter{it.getString("lane")=="RESIDUAL_CONTINUATION"&&it.getString("status")=="MASK_DATA_POLICY_EVALUATED"}
        check(mask.size==if(known)1 else 0)
        check(verifyResidualTransitionBindings(record))
        if(known) {
            val m=mask.single().getJSONObject("detail").getJSONObject("maskResearchEvidence")
            val a=m.getJSONObject("A");val b=m.getJSONObject("B")
            check(a.getInt("originalRows")==3272&&a.getInt("remainingRows")==3084&&
                b.getInt("originalRows")==3227&&b.getInt("remainingRows")==3011)
            check(a.getString("membershipSha256")=="852883736ecbc257da409780fef21163350311fca011eb3a3a8144a84203c162"&&
                b.getString("membershipSha256")=="db7da2f7dabf4884243f6faec4801d0fb745e07c1fb57e03c94ad9c914ad7f0e")
            check(a.getString("remainingCadenceOrderSha256")=="5e0d5ec07ab26f266933f555677a2a8118a9db096a7041cb001781e6e1d064f8"&&
                b.getString("remainingCadenceOrderSha256")=="d5123c7bcc56ebc110c90b39e653d44c1fb4707f9a77a0a40d702735e6edb480")
        }
        val standard=laneRows.single{it.getString("lane")=="STANDARD_FIXED_B_AND_MORPHOLOGY"&&it.getString("status")=="NUMERICAL_GATE_RETURNED"}
            .getJSONObject("detail")
        check(standard.getString("B_status")==if(known)"REPEATED" else "CONTROL_ALERT")
        check(standard.getInt("B_covered")==if(known)17 else 7)
        check(standard.getInt("B_supported")==if(known)17 else 7)
        check(standard.getBoolean("A_morphologyPass")&&standard.getBoolean("B_morphologyPass"))
        val morphology=standard.getJSONArray("morphologyResearchEvidence")
        check(morphology.length()==2)
        for(i in 0..1) {
            val m=morphology.getJSONObject(i)
            check(m.getString("route")==if(i==0)"STANDARD_A" else "STANDARD_B")
            check(validMorphologyOperandsReceipt(m)&&m.getBoolean("vetoPass"))
        }
        check(standard.getBoolean("thirdAliasEvaluationReached")==known)
        if(known) {
            check(!standard.getBoolean("thirdAliasConflictResult"))
            val a=standard.getJSONObject("thirdAliasResearchGateEvidence").getJSONArray("routes")
            check(a.length()==4&&a.getJSONObject(0).getString("route")=="A_THIRD_ALIAS_1")
            check(a.getJSONObject(0).has("inputSeriesSha256"))
            check((0 until a.length()).any{a.getJSONObject(it).optString("status")=="NOT_VISITED_BY_EXISTING_GATE"})
        }else check(!standard.has("thirdAliasResearchGateEvidence"))
        check(standard.getJSONObject("B_researchGateWindowEvidence").getJSONArray("routes").length()==7)
        val counts=linkedMapOf<String,Int>()
        val routeSets=linkedMapOf<String,MutableSet<String>>()
        var unavailableGaia=0
        val uniqueRankContrasts=linkedMapOf<String,JSONObject>()
        val rankLanes=linkedMapOf<String,String>()
        fun count(k:String){counts[k]=(counts[k]?:0)+1}
        fun visit(v:Any?) {
            when(v) {
                is JSONArray->for(i in 0 until v.length())visit(v.opt(i))
                is JSONObject->{
                    val scope=v.optString("scope")
                    if(scope=="ACTUAL_MORPHOLOGY_OPERANDS_NOT_FAP"){
                        check(validMorphologyOperandsReceipt(v)&&v.optString("inputSeriesSha256").matches(Regex("[0-9a-f]{64}")))
                        count("observedMorphologyReceiptOccurrences")
                        routeSets.getOrPut("morphology"){linkedSetOf()}.add(v.getString("route"))
                    }
                    if(scope in setOf("ACTUAL_FIXED_A_GATE_OPERANDS_NOT_FAP","ACTUAL_FIXED_B_GATE_OPERANDS_NOT_FAP")){
                        check(v.opt("calibrationEligible")==false&&v.getJSONArray("phases").length()==4)
                        count("fixedGateReceiptOccurrences")
                        val contrast=v.getJSONObject("researchDiagonalContrast")
                        check(contrast.getString("scope")=="FIXED_CLOCK_DIAGONAL_CONTRAST_RESEARCH_V1"&&
                            !contrast.getBoolean("calibrationEligible")&&!contrast.getBoolean("geometryRefitted")&&
                            contrast.isNull("wholeFamilyMaximum"))
                        if(contrast.getString("status")=="FIXED_CLOCK_PHASE_CONTRASTS_RECORDED"){
                            val p=contrast.getJSONArray("phases")
                            check(p.length()==4)
                            for(j in 0..3){
                                val c=p.getJSONObject(j)
                                check(c.getInt("percent")==j*25&&
                                    c.getInt("insideRows")+c.getInt("outsideRows")==contrast.getInt("rows"))
                                if(c.getString("status")=="FINITE_CONDITIONAL_CONTRAST"){
                                    val wi=c.getDouble("insideWeight");val wo=c.getDouble("outsideWeight")
                                    val dep=c.getDouble("signedDepth");val v2=1.0/wi+1.0/wo
                                    check(wi>0&&wo>0&&c.getDouble("conditionalVariance")==v2&&
                                        c.getDouble("diagonalContrastQ")==dep*dep/v2)
                                }else check(c.getString("status").startsWith("UNAVAILABLE_"))
                            }
                            count("fixedDiagonalContrastOccurrences")
                        }else check(contrast.getString("status").startsWith("UNAVAILABLE_")&&contrast.isNull("phases"))
                    }
                    if(scope=="ACTUAL_REVIEW_GATE_VISITS_NOT_FAP")count("splitOrThirdAliasReviewOccurrences")
                    if(scope=="GAIA_G_POSITIONAL_PROXY_NOT_CALIBRATION"){
                        check(v.opt("calibrationEligible")==false)
                        if(v.has("rows"))check(validHunterGaiaFieldOperands(v)) else {
                            check(v.getString("status").startsWith("UNAVAILABLE_"));unavailableGaia++
                        }
                        count("gaiaFieldReceiptOccurrences")
                    }
                    val seal=v.optString("aSealSha256")
                    val box=v.optJSONObject("box")
                    val fixed=box?.optJSONObject("B_gateWindowEvidence")?.optJSONObject("researchDiagonalContrast")
                    if(seal.matches(Regex("[0-9a-f]{64}"))&&fixed!=null){
                        val payload=v.getString("aSealPayload")
                        check(hash(payload.toByteArray(Charsets.UTF_8))==seal)
                        val sealed=JSONObject(payload).getJSONObject("row")
                        val clock=sealed.getJSONObject("geometry")
                        val lane=sealed.getString("lane")
                        val priorLane=rankLanes.putIfAbsent(seal,lane)
                        check(priorLane==null||priorLane==lane)
                        check(fixed.getString("periodBits")==clock.getDouble("periodDays").toRawBits().toString()&&
                            fixed.getString("epochBits")==clock.getDouble("epochBtjd").toRawBits().toString()&&
                            fixed.getString("durationHoursBits")==clock.getDouble("durationHours").toRawBits().toString())
                        val prior=uniqueRankContrasts.putIfAbsent(seal,fixed)
                        check(prior==null||prior.toString()==fixed.toString())
                    }
                    for(k in v.keys()) {
                        val item=v.opt(k)
                        if(k=="candidateRawJson"&&item is String) {
                            check(hash(item.toByteArray(Charsets.UTF_8))==v.getString("candidateBytesSha256"))
                            visit(JSONObject(item))
                        }else visit(item)
                    }
                }
            }
        }
        visit(record)
        for(file in File(dir,"reviews").walkTopDown().filter{it.isFile&&it.extension=="json"})visit(JSONObject(file.readText()))
        check((counts["observedMorphologyReceiptOccurrences"]?:0)>2)
        check((counts["fixedGateReceiptOccurrences"]?:0)>0)
        check((counts["splitOrThirdAliasReviewOccurrences"]?:0)>0)
        if(known)check(unavailableGaia>0)
        // Counts independently obtained from the exact original B FITS (no new search).
        check(uniqueRankContrasts.size==if(known)27 else 65)
        var positive=0;var estimableControls=0;var strongerControl=0
        val maxima=linkedMapOf<String,Double>()
        for((seal,c) in uniqueRankContrasts){
            check(c.getString("status")=="FIXED_CLOCK_PHASE_CONTRASTS_RECORDED")
            val p=c.getJSONArray("phases")
            val primary=p.getJSONObject(0)
            check(primary.getString("status")=="FINITE_CONDITIONAL_CONTRAST")
            val primaryPositive=primary.getDouble("signedDepth")>0
            if(primaryPositive)positive++
            val controls=(1..3).map{p.getJSONObject(it)}
            if(controls.all{it.getString("status")=="FINITE_CONDITIONAL_CONTRAST"})estimableControls++
            val pc=if(primaryPositive)primary.getDouble("diagonalContrastQ") else 0.0
            val key=c.getInt("rows").toString()+":"+rankLanes.getValue(seal)
            maxima[key]=maxOf(maxima[key]?:0.0,pc)
            if(controls.any{it.getString("status")=="FINITE_CONDITIONAL_CONTRAST"&&
                    it.getDouble("signedDepth")>0&&it.getDouble("diagonalContrastQ")>pc})strongerControl++
        }
        val expectedMaxima=if(known)mapOf(
            "3227:ASTROPY_FIXED_LOGLIKELIHOOD_V1" to 29453.405211614474,
            "3011:ASTROPY_FIXED_LOGLIKELIHOOD_V1" to 0.12995457186431644,
            "3011:KOTLIN_FIXED_SIGNAL_RESIDUE_V1" to 4.684205328973397) else mapOf(
            "28918:ASTROPY_FIXED_LOGLIKELIHOOD_V1" to 1054.1072571591685,
            "28918:KOTLIN_FIXED_SIGNAL_RESIDUE_V1" to 625.8674137523751)
        check(maxima.keys==expectedMaxima.keys)
        for((key,value) in maxima)check(kotlin.math.abs(value-expectedMaxima.getValue(key))<=1e-8*maxOf(1.0,expectedMaxima.getValue(key)))
        check(positive==if(known)14 else 52)
        check(estimableControls==if(known)23 else 65)
        check(strongerControl==if(known)12 else 27)
        check((counts["fixedDiagonalContrastOccurrences"]?:0)>0)
        return JSONObject().put("scope","ACTUAL_PUBLIC_FIXTURE_CUMULATIVE_CUSTODY_NOT_CALIBRATION")
            .put("calibrationEligible",false).put("maskTransitions",mask.size).put("unavailableGaiaOccurrences",unavailableGaia)
            .put("receiptOccurrences",JSONObject(counts))
            .put("morphologyRoutes",JSONArray(routeSets["morphology"]?.sorted().orEmpty()))
    }

}
