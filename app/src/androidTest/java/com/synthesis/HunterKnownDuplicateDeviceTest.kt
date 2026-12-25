package com.synthesis

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import androidx.test.platform.app.InstrumentationRegistry
import com.synthesis.data.remote.api.MastPortalApi
import com.synthesis.engine.xilon.*
import com.synthesis.service.worker.*
import java.io.DataInputStream
import java.io.File
import java.security.MessageDigest
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith
import retrofit2.Retrofit

/** A known-event replay in Android, NOT an autonomous target-selection receipt.
 * S42/S43 are not a configured routine HunterSectorPair. No production settings,
 * history or alert state are modified. A fixed real-data fixture is verified by SHA. */
@RunWith(AndroidJUnit4::class)
class HunterKnownDuplicateDeviceTest {
    private val tic = 376981340L // TOI-4528.01
    private val counterpart = 610976842L // TOI-4545.01 / K2-295 b, literature identity
    private fun sha(f: File): String {
        val d = MessageDigest.getInstance("SHA-256")
        f.inputStream().buffered().use { stream ->
            val b = ByteArray(65536)
            while (true) { val n = stream.read(b); if (n < 0) break; d.update(b, 0, n) }
        }
        return d.digest().joinToString("") { "%02x".format(it) }
    }

    @Test fun replayKnownDuplicateOnAndroid() {
        assumeTrue("Dedicated real-FITS Android replay; fixture staged by verify-known-duplicate-android.sh", InstrumentationRegistry.getArguments().getString("hunterKnownDuplicate") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.noBackupFilesDir, "hunter-known-duplicate-test")
        val shaMap = File(root, "SHA256SUMS").readLines().associate { line ->
            val pair = line.trim().split(Regex("\\s+"), limit=2)
            pair[1] to pair[0]
        }
        fun verified(name: String): File = File(root, name).also { check(sha(it) == shaMap.getValue(name)) }
        val baseA = "tess2021232031932-s0042-0000000376981340-0213-s"
        val baseB = "tess2021258175143-s0043-0000000376981340-0214-s"
        val api = Retrofit.Builder().baseUrl("https://mast.stsci.edu/").build().create(MastPortalApi::class.java)
        val engine = TessFitsLightCurveEngine(api, OkHttpClient())
        fun rows(base: String, sector: Int): List<RawFitsCadence> {
            val f = verified("${base}_lc.fits")
            val t = checkNotNull(checkNotNull(engine.parseTessFitsLightCurve(f)).measuredRows())
            check(t.headerTicId?.trim()?.toLongOrNull() == tic && t.sector == sector)
            check(matchesTessCadence(t.nativeCadenceSeconds,120) && t.fluxColumnName == "PDCSAP_FLUX" &&
                t.qualityFlagStatus == "FILTERED_QUALITY_ZERO" && t.fluxErrors != null)
            return engine.detrendLightCurve(t.times,t.fluxes,t.fluxErrors,true,true)
        }
        val a = rows(baseA,42)
        val b = rows(baseB,43)
        check(a.last().btjd < b.first().btjd)
        val w = checkNotNull(HunterResiduals.periodWindow(a.last().btjd-a.first().btjd,b.last().btjd-b.first().btjd,1))
        // Catalog ephemerides not yet read; sector B supplies only its span for grid construction.
        val r = checkNotNull(engine.scanBoxLeastSquares(a,w.minimum,w.maximum,w.gridPoints,
            collectShadowRegions=true,adaptiveRegions=true))
        val f = checkNotNull(r.diagnosticBox)
        check(r.isSignificant && r.weightingMode == "WEIGHTED_FLUX_ERR" && r.sde >= HunterResiduals.minimumSde(1))
        check(HunterResiduals.coveragePass(1,r.distinctTransitEpochsCount))
        check(f.periodDays in w.minimum..w.maximum && f.durationHours < 6*f.periodDays &&
            HunterResiduals.depthGate(f.depthPpm) == HunterResiduals.DepthGate.WITHIN)
        val local = HunterEphemeris(tic,f.periodDays,f.epochBtjd,f.durationHours)
        val depth = f.depthPpm/1e6
        val held = predictSector(b,local.epochBtjd,local.periodDays,local.durationHours,depth)
        check(held.covered == 5 && held.supported == 5 && HunterResiduals.passesRepeat(1,held))
        for (curve in listOf(a,b)) {
            val shape = engine.computeOddEvenAndSecondary(curve,local.periodDays,local.epochBtjd,local.durationHours)
            check(PlanetHunterPolicy.passesVeto(shape.oddEvenSigmaDiff,shape.secondarySnr))
        }
        check(!thirdAliasConflict(a,b,local.epochBtjd,local.periodDays,local.durationHours,depth,1))
        val refs = HunterExoMast.list(verified("376981340-tces.json").readText())
        check(HunterDiscoveryCampaign.NO_RECORDED_EVENTS.eligibility(HunterCatalogueMembership(0,0,refs.size,null)) == CampaignEligibility.OUT_OF_SCOPE)
        val matches = refs.filter { it.span in setOf("s0042-s0042","s0042-s0043","s0043-s0043") }.map { ref ->
            val name = "376981340-${ref.span}-TCE_${ref.number}.json"
            val remote = HunterExoMast.ephemeris(verified(name).readText(),tic,ref)
            val match = checkNotNull(HunterTceMatcher.compare(local,remote,a.first().btjd,b.last().btjd))
            check(match.multiplier == 1 && HunterTceMatcher.hasPairedCoverage(match,local,remote,
                (a.asSequence()+b.asSequence()).map { it.btjd }))
            // Cross-TIC equality MUST NOT be inferred from identical orbital numbers.
            check(HunterTceMatcher.compare(local,remote.copy(tic=counterpart),a.first().btjd,b.last().btjd)==null)
            JSONObject().put("ref",ref.label).put("url",HunterExoMast.infoUrl(tic,ref)).put("sha256",shaMap.getValue(name))
                .put("periodDays",remote.periodDays).put("epochBtjd",remote.epochBtjd).put("durationHours",remote.durationHours)
        }
        check(matches.size == 3)
        // The literature counterpart is independently present in official NASA rows.
        // BJD in those generic catalogue fields is not silently treated as BTJD/TDB.
        val tois = JSONArray(verified("toi.json").readText())
        val byTic = (0 until tois.length()).map { tois.getJSONObject(it) }.associateBy { it.getLong("tid") }
        check(byTic.getValue(tic).getString("toi") == "4528.01" && byTic.getValue(tic).getString("tfopwg_disp") == "FA")
        check(byTic.getValue(counterpart).getString("toi") == "4545.01" && byTic.getValue(counterpart).getString("tfopwg_disp") == "KP")
        val planet = JSONArray(verified("planet.json").readText()).getJSONObject(0)
        check(planet.getString("pl_name") == "K2-295 b" && planet.getString("tic_id") == "TIC $counterpart")
        check(HunterExoMast.list(verified("tce.json").readText()).isEmpty())
        val counterpartMast = JSONObject(verified("610976842-mast.json").readText())
        // A completed target-name lookup returning zero indexed rows is not a claim
        // that no TESS pixel anywhere includes the counterpart star.
        check(counterpartMast.getString("status") == "COMPLETE" && counterpartMast.getJSONArray("data").length() == 0)
        check(counterpartMast.getJSONObject("paging").getInt("rowsTotal") == 0)
        check(HunterDiscoveryCampaign.NO_RECORDED_EVENTS.eligibility(HunterCatalogueMembership(1,0,refs.size,null)) == CampaignEligibility.OUT_OF_SCOPE)
        check(HunterDiscoveryCampaign.NO_RECORDED_EVENTS.eligibility(HunterCatalogueMembership(1,1,0,null)) == CampaignEligibility.OUT_OF_SCOPE)
        check(HunterDiscoveryCampaign.KNOWN_HOST_RESIDUALS.eligibility(HunterCatalogueMembership(1,1,0,null)) == CampaignEligibility.ELIGIBLE)
        val assessment = assessHunterSignal(false,true,false,false,true,false)
        check(assessment == HunterSignalAssessment.EXACT_UNCONFIRMED_TCE_RECOVERY)
        val kind = HunterExoMast.disposition(matches.size,0,0)
        check(kind == HunterStatus.Kind.TCE_REDETECTED && !HunterExoMast.needsManualReview(kind))
        val pixel = listOf(baseA to 42,baseB to 43).map { (base,sector) ->
            val name = "${base}_tp.fits"
            val audit = DataInputStream(verified(name).inputStream().buffered()).use { input ->
                TessPixelAudit.read(input,tic.toString(),sector,local.epochBtjd,local.periodDays,local.durationHours) {}
            }
            check(audit.status == "CONTROL_ALERT" && audit.events > 0 && audit.controlEvents > 0)
            JSONObject().put("sector",sector).put("product",name).put("sha256",shaMap.getValue(name))
                .put("status",audit.status).put("signalEvents",audit.events).put("controlEvents",audit.controlEvents)
                .put("offsetPixels",audit.offset).put("controlOffsetPixels",audit.controlOffset)
        }
        // A test-scoped content-addressed evidence record, not a forged worker receipt.
        val receipt = JSONObject().put("scope","ANDROID_KNOWN_EVENT_REPLAY_NOT_WORKER_CAMPAIGN")
            .put("tic",tic).put("literatureCounterpartTic",counterpart)
            .put("literatureSource","https://doi.org/10.1093/rasti/rzag080")
            .put("counterpartPhotometry","NO_TESS_TARGET_NAME_PRODUCTS_IN_COMPLETED_LOOKUP")
            .put("counterpartPlanet",planet).put("toiRows",tois).put("counterpartExoMastTceCount",0)
            .put("counterpartPreflightNoRecordedEvents","OUT_OF_SCOPE")
            .put("periodDays",local.periodDays).put("epochBtjd",local.epochBtjd).put("durationHours",local.durationHours)
            .put("depthPpm",f.depthPpm).put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
            .put("aCadences",a.size).put("bCadences",b.size).put("bSupported",held.supported).put("bCovered",held.covered)
            .put("assessment",assessment.name).put("catalogDisposition",kind.name).put("manualAlertEligible",false)
            .put("preflightNoRecordedEvents","OUT_OF_SCOPE").put("tceMatches",JSONArray(matches)).put("pixelAudits",JSONArray(pixel))
            .put("fixtureSha256",JSONObject(shaMap))
        val archive = File(root,"replay-evidence")
        val payload = receipt.toString().toByteArray(Charsets.UTF_8)
        val hash = HunterSignalHistory.persistUnpromoted(archive,payload)
        check(HunterSignalHistory.persistUnpromoted(archive,payload)==hash)
        val stored = File(archive,"${hash.take(2)}/$hash.json")
        check(sha(stored) == hash && stored.readBytes().contentEquals(payload))
        File(root,"receipt.json").writeBytes(payload)
        android.util.Log.i("HunterKnownDuplicate", "ANDROID_KNOWN_DUPLICATE_REPLAY sha256=$hash status=${kind.name}")
        verifyNativeEclipseVetting(context, root, engine, shaMap)
    }

    /** HAT-P-7, existing secondary-physics-20261222 regression control. The
     * period/epoch/duration are selected from A alone, then frozen for B.
     * This is a focused production service replay, NOT a discovery result,
     * whole worker endpoint certificate, statistical null or improvement claim.
     */
    private fun verifyNativeEclipseVetting(context: android.content.Context, root: File,
        engine: TessFitsLightCurveEngine, shaMap: Map<String, String>) = runBlocking {
        withTimeout(480_000L) {
            val target = 424865156L
            val names = listOf("tess2019198215352-s0014-0000000424865156-0150-s_lc.fits",
                "tess2019226182529-s0015-0000000424865156-0151-s_lc.fits")
            val expectedTpfSha = listOf(
                "883379c7a5d34f2a1ae749b684c9e2c5e95d263f3227eaf6f2fc57ff5b4e0512",
                "920764f04e1dca6d20b44d7847b8491e1a25ba3b1aaa90d8df390335092768f9")
            val products = names.mapIndexed { i, name ->
                val f = File(root, name)
                check(sha(f) == shaMap.getValue(name))
                HunterVettingProduct(HunterProduct(target, 14+i, name), shaMap.getValue(name), if(i==0) "A" else "B")
            }
            val curves = products.map { product ->
                val t = checkNotNull(checkNotNull(engine.parseTessFitsLightCurve(File(root,product.product.filename))).measuredRows())
                check(t.headerTicId?.trim()?.toLongOrNull() == target && t.sector == product.product.sector)
                check(matchesTessCadence(t.nativeCadenceSeconds,120) && t.fluxColumnName == "PDCSAP_FLUX" &&
                    t.qualityFlagStatus == "FILTERED_QUALITY_ZERO" && t.fluxErrors != null)
                engine.detrendLightCurve(t.times,t.fluxes,t.fluxErrors,true,true)
            }
            val (a,b) = curves
            check(a.last().btjd < b.first().btjd)
            val w = checkNotNull(HunterResiduals.periodWindow(a.last().btjd-a.first().btjd,b.last().btjd-b.first().btjd,1))
            val result = engine.runBoxLeastSquares(a,w.minimum,w.maximum,w.gridPoints)
            val box = checkNotNull(result.diagnosticBox)
            check(result.isSignificant && result.weightingMode == "WEIGHTED_FLUX_ERR" && result.sde >= HunterResiduals.minimumSde(1))
            check(HunterResiduals.coveragePass(1,result.distinctTransitEpochsCount) &&
                HunterResiduals.depthGate(box.depthPpm)==HunterResiduals.DepthGate.WITHIN)
            val fixed = HunterEphemeris(target, box.periodDays, box.epochBtjd, box.durationHours)
            val held = predictSector(b,fixed.epochBtjd,fixed.periodDays,fixed.durationHours,box.depthPpm/1e6)
            val av = engine.computeOddEvenAndSecondary(a,fixed.periodDays,fixed.epochBtjd,fixed.durationHours)
            val bv = engine.computeOddEvenAndSecondary(b,fixed.periodDays,fixed.epochBtjd,fixed.durationHours)
            val repeated = HunterResiduals.passesRepeat(1,held)
            check(repeated && held.covered==8 && held.supported==8)
            check(PlanetHunterPolicy.passesVeto(av.oddEvenSigmaDiff,av.secondarySnr))
            check(!PlanetHunterPolicy.passesVeto(bv.oddEvenSigmaDiff,bv.secondarySnr))
            check(HunterEclipseReviewScope.select(true,1,HunterStatus.Kind.B_ECLIPSE_WARNING,repeated)==
                HunterEclipseReviewScope.PHYSICS_AND_SPATIAL_REVIEW_ONLY)
            val da=checkNotNull(av.secondaryDepthPpm); val ea=checkNotNull(av.secondaryErrorPpm)
            val db=checkNotNull(bv.secondaryDepthPpm); val eb=checkNotNull(bv.secondaryErrorPpm)
            check(da>0 && db>0 && ea>0 && eb>0)

            val vetting=EntryPointAccessors.fromApplication(context.applicationContext,
                HunterVettingAcceptanceEntryPoint::class.java).hunterAutonomousVetting()
            val dir=File(root,"native-vetting-checkpoints").apply{deleteRecursively();check(mkdirs())}
            fun checkBinding(receipt:JSONObject){
                val timing=receipt.getJSONObject("fixedEphemeris")
                check(timing.getLong("tic")==target && timing.getDouble("periodDays")==fixed.periodDays &&
                    timing.getDouble("epochBtjd")==fixed.epochBtjd && timing.getDouble("durationHours")==fixed.durationHours)
                val selected=receipt.getJSONArray("selectedProducts")
                check(selected.length()==products.size)
                for(i in products.indices){
                    val entry=selected.getJSONObject(i); val item=products[i]
                    check(entry.getLong("tic")==target && entry.getInt("sector")==item.product.sector &&
                        entry.getString("filename")==item.product.filename && entry.getString("sha256")==item.sha &&
                        entry.getString("group")==item.group)
                }
            }
            val physics=vetting.cachedOccultationReview(fixed,products,dir,box.depthPpm,da,ea,db,eb,{}, {})
            checkBinding(physics)
            check(physics.getString("identitySha256")==hunterOccultationReviewIdentity(fixed,products,box.depthPpm,da,ea,db,eb))
            check(physics.getString("receiptSchema")=="HUNTER_OCCULTATION_SOURCE_PROOF_V2")
            check(physics.getString("fap")=="UNAVAILABLE_NOT_ESTIMATED")
            check(physics.getDouble("A_secondaryDepthPpm")==da && physics.getDouble("B_secondaryDepthPpm")==db)
            check(physics.getString("status")=="CONDITIONAL_MODEL_EVALUATED_NOT_CONFIRMATION") { "Actual occultation provider/model unavailable: ${physics.optString("status")}" }
            check(physics.getString("providerScope")=="DECODED_MAST_TIC_JSON_NOT_HTTP_BODY")
            val provider=physics.getString("ticProviderResponseJson")
            check(HunterResumableTransport.sha(provider.toByteArray(Charsets.UTF_8))==physics.getString("ticProviderResponseSha256"))
            val providerResult=JSONObject(provider)
            check(providerResult.optString("status")=="COMPLETE" && providerResult.getJSONArray("data").length()==1)
            val star=providerResult.getJSONArray("data").getJSONObject(0)
            check(star.optString("ID").toLongOrNull()==target && !star.isNull("version") &&
                star.optString("version").isNotBlank() && physics.optString("ticVersion")==star.optString("version"))
            val query=JSONObject(physics.getString("ticQueryJson")); val params=query.getJSONObject("params")
            val filters=params.getJSONArray("filters"); check(filters.length()==1)
            val filter=filters.getJSONObject(0); val values=filter.getJSONArray("values")
            check(query.getString("service")=="Mast.Catalogs.Filtered.Tic" && query.getString("format")=="json" &&
                params.getString("columns")=="ID,version,mass,e_mass,rad,e_rad,Teff,e_Teff,contratio" &&
                filter.getString("paramName")=="ID" && values.length()==1 && values.getString(0)==target.toString())
            val csv=physics.getString("responseCsvUtf8")
            check(HunterResumableTransport.sha(csv.toByteArray(Charsets.UTF_8))==physics.getString("responseSha256"))
            check(physics.getString("responseSha256")=="f6493065e055cc5ea8074a085d32eecc7c9b33372ca0ea6a1d0be019e713f050")
            val band=csv.lineSequence().map(String::trim).filter{it.isNotBlank()&&!it.startsWith("#")}.map{
                val v=it.split(',');HunterOccultationPhysics.PassbandPoint(v[0].toDouble(),v[1].toDouble())
            }.toList()
            val expected=checkNotNull(HunterOccultationPhysics.evaluate(fixed.periodDays,box.depthPpm/1e6,db/1e6,
                HunterOccultationPhysics.Star(star.getDouble("mass"),star.getDouble("rad"),star.getDouble("Teff")),band))
            check(kotlin.math.abs(physics.getJSONObject("B").getDouble("reflectionOnlyAlbedoProxy")-expected.reflectionOnlyAlbedo)
                <=1e-10*maxOf(kotlin.math.abs(expected.reflectionOnlyAlbedo),1e-12))
            val reopened=vetting.cachedOccultationReview(fixed,products,dir,box.depthPpm,da,ea,db,eb,
                {error("Matching cached actual physics proof unexpectedly recomputed")},{})
            check(HunterTargetOutcomeReceipt.canonicalEvidenceSha256(reopened)==HunterTargetOutcomeReceipt.canonicalEvidenceSha256(physics))
            // Deliberate omission of all secondary measurements is an input-
            // insufficiency test, not a second fake astronomical observation.
            val missing=vetting.cachedOccultationReview(fixed,products,dir,box.depthPpm,null,null,null,null,{}, {})
            checkBinding(missing)
            check(missing.getString("status")=="NO_POSITIVE_SECONDARY_MEASURED" &&
                missing.getString("providerScope")=="NOT_REQUESTED_NO_POSITIVE_SECONDARY" &&
                missing.isNull("A_secondaryDepthPpm") && missing.isNull("B_secondaryDepthPpm") &&
                !missing.has("ticProviderResponseJson") && !missing.has("responseCsvUtf8"))
            check(missing.getString("identitySha256")!=physics.getString("identitySha256"))

            val spatial=vetting.review(fixed,products,dir,false,{}, {})
            checkBinding(spatial)
            check(spatial.getString("identitySha256")==hunterVettingIdentity(fixed,products))
            check(spatial.getString("status")=="REVIEW_DIAGNOSTICS_ONLY_NOT_CONFIRMED" &&
                spatial.getString("fap")=="UNAVAILABLE_NOT_ESTIMATED")
            val px=spatial.getJSONArray("pixels")
            check(px.length()==2)
            for(i in 0 until px.length()) {
                val row=px.getJSONObject(i)
                check(row.getInt("sector")==products[i].product.sector && row.getString("group")==products[i].group &&
                    row.getString("pairedLightCurveSha256")==products[i].sha)
                check(row.optString("targetPixelSha256")==expectedTpfSha[i]) { "Exact public TPF unavailable or changed: ${row.optString("status")} ${row.optString("diagnostic")}" }
                check(row.getString("status")=="NEAR_TARGET" && row.getInt("transitWindows")>0 && row.getInt("controlWindows")>0)
                check(row.getString("scope")=="DIFFERENCE_IMAGE_SCREENING_NOT_A_PRF_CONFIRMATION")
            }
            // Live field providers may be incomplete; keep the actual status/rows
            // and never reclassify a failed query or missing uncertainty as zero.
            val field=spatial.getJSONObject("field")
            val catalog=field.optJSONArray("catalogs")
            if(catalog!=null)for(i in 0 until catalog.length()){
                val row=catalog.getJSONObject(i); val rows=row.getJSONArray("retainedRowJson")
                check(row.getInt("retainedRows")==rows.length())
                check(row.getString("retainedRowsSha256")==HunterTargetOutcomeReceipt.canonicalEvidenceSha256(rows))
                check(row.getString("meaning")=="POSITIONAL_ONLY_NOT_A_SIGNAL_ABSENCE_TEST")
            }
            val contradiction=runCatching{vetting.review(fixed.copy(tic=target+1),products,dir,false,{}, {})}
            check(contradiction.exceptionOrNull() is IllegalArgumentException)
            val proof=JSONObject().put("scope","ANDROID_REAL_A_ONLY_NATIVE_ECLIPSE_VETTING_REGRESSION_NOT_WORKER_ENDPOINT")
                .put("tic",target).put("periodDays",fixed.periodDays).put("epochBtjd",fixed.epochBtjd)
                .put("durationHours",fixed.durationHours).put("aCadences",a.size).put("bCadences",b.size)
                .put("primaryDepthPpm",box.depthPpm).put("bCovered",held.covered).put("bSupported",held.supported)
                .put("bMorphologyStatus","B_ECLIPSE_WARNING_NOT_OVERRIDDEN")
                .put("physics",physics).put("omittedSecondaryInput",missing).put("spatial",spatial)
                .put("fieldScope","POSITIONAL_DIAGNOSTIC_ONLY_INCOMPLETE_PROVIDER_NOT_EXCLUSION")
                .put("crossTicMismatchedProductsRejected",true).put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
            File(root,"native-vetting-receipt.json").writeText(proof.toString(),Charsets.UTF_8)
            android.util.Log.i("HunterKnownDuplicate","ANDROID_REAL_NATIVE_ECLIPSE_VETTING_REPLAY tic=$target physics=${physics.getString("status")} field=${field.optString("status")}")
        }
    }
}
