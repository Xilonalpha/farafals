package com.synthesis

import androidx.test.ext.junit.runners.AndroidJUnit4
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
    }
}
