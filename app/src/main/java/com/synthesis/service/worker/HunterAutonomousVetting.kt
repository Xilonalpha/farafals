package com.synthesis.service.worker

import android.util.AtomicFile
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import com.synthesis.data.remote.api.MastPortalApi
import com.synthesis.data.repository.xilon.XilonRepository
import com.synthesis.engine.xilon.HunterEphemeris
import com.synthesis.engine.xilon.HunterProduct
import com.synthesis.engine.xilon.PixelAudit
import com.synthesis.engine.xilon.RealVettingAuditReport
import com.synthesis.engine.xilon.RealVettingEngine
import com.synthesis.engine.xilon.TessFitsLightCurveEngine
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

internal data class HunterVettingProduct(val product: HunterProduct, val sha: String, val group: String)

/** Review evidence only; never used to generate a period, FAP, or confirmed disposition. */
@Singleton
internal class HunterAutonomousVetting @Inject constructor(
    private val photometry: TessFitsLightCurveEngine,
    private val xilon: XilonRepository,
    private val fieldVetting: RealVettingEngine,
    private val mast: MastPortalApi,
    @ApplicationContext private val context: Context
) {
    /** Optional physical review of measured secondary contrasts; no change
     * to the timing, repeat, morphology, catalogue or FAP decision. The TIC
     * input is read by exact identity, separately from planet catalogue fits. */
    suspend fun cachedOccultationReview(
        fixed: HunterEphemeris, products: List<HunterVettingProduct>, checkpoints: File,
        primaryPpm: Double, secondaryA: Double?, errorA: Double?, secondaryB: Double?, errorB: Double?,
        beforeStage: () -> Unit, ensureCurrent: () -> Unit
    ): JSONObject {
        val key = hunterOccultationReviewIdentity(fixed, products,
            primaryPpm, secondaryA, errorA, secondaryB, errorB)
        currentCoroutineContext().ensureActive()
        ensureCurrent()
        return cached(checkpoints, "$key-occultation-proof-v2", beforeStage) {
            occultationReview(fixed, primaryPpm, secondaryA, errorA, secondaryB, errorB)
                .put("receiptSchema","HUNTER_OCCULTATION_SOURCE_PROOF_V2")
                .put("identitySha256",key)
                .put("fixedEphemeris",fixedReceipt(fixed))
                .put("selectedProducts",vettingProductReceipts(products))
        }.also { ensureCurrent() }
    }

    suspend fun occultationReview(fixed: HunterEphemeris, primaryPpm: Double,
        secondaryA: Double?, errorA: Double?, secondaryB: Double?, errorB: Double?): JSONObject {
        val scope = JSONObject().put("scope","CONDITIONAL_OCCULTATION_PHYSICS_NO_VETO_OVERRIDE")
            .put("primaryBoxDepthPpm",primaryPpm).put("impactParameterStatus","NOT_FITTED")
            .put("secondaryPhase",0.5)
            .put("secondaryMeasurement","LEGACY_FIXED_HALF_PHASE_EVENT_MEANS_UNCALIBRATED_ERROR")
            .put("primaryDepthAndPeriodUncertainty","NOT_ESTIMATED")
            .put("fap","UNAVAILABLE_NOT_ESTIMATED")
        fun finite(v: Double?): Any = v?.takeIf{it.isFinite()} ?: JSONObject.NULL
        scope.put("A_secondaryDepthPpm",finite(secondaryA)).put("A_secondaryConditionalErrorPpm",finite(errorA))
            .put("B_secondaryDepthPpm",finite(secondaryB)).put("B_secondaryConditionalErrorPpm",finite(errorB))
        if (listOfNotNull(secondaryA,secondaryB).none{it.isFinite()&&it>0})
            return scope.put("status","NO_POSITIVE_SECONDARY_MEASURED")
                .put("providerScope","NOT_REQUESTED_NO_POSITIVE_SECONDARY")
                .put("passbandScope","NOT_APPLICABLE_NO_POSITIVE_SECONDARY")
        return try {
            withTimeoutOrNull(30_000L) {
                val query=JSONObject().put("service","Mast.Catalogs.Filtered.Tic").put("format","json")
                    .put("params",JSONObject().put("columns","ID,version,mass,e_mass,rad,e_rad,Teff,e_Teff,contratio")
                        .put("filters",JSONArray().put(JSONObject().put("paramName","ID")
                            .put("values",JSONArray().put(fixed.tic.toString())))))
                val result=mast.invokePortalQuery(query.toString())
                HunterTargetOutcomeReceipt.occultationModelEvidence(scope,fixed.tic,fixed.periodDays,primaryPpm,
                    secondaryA,errorA,secondaryB,errorB,query.toString(),result.toString()){
                    context.assets.open("science/tess-response-function-v2.0.csv").use{it.readBytes()}
                }
            } ?: scope.put("status","TIC_QUERY_TIMEOUT")
        } catch(e: CancellationException){throw e}
        catch(_:Exception){scope.put("status","OCCULTATION_PHYSICS_UNAVAILABLE")}
    }

    suspend fun review(
        fixed: HunterEphemeris,
        products: List<HunterVettingProduct>,
        checkpoints: File,
        residualSearch: Boolean,
        beforeStage: () -> Unit,
        ensureCurrent: () -> Unit
    ): JSONObject = review(fixed,products,checkpoints,residualSearch,beforeStage,ensureCurrent,false)

    suspend fun review(
        fixed: HunterEphemeris,
        products: List<HunterVettingProduct>,
        checkpoints: File,
        residualSearch: Boolean,
        beforeStage: () -> Unit,
        ensureCurrent: () -> Unit,
        retainResearchFieldOperands:Boolean
    ): JSONObject {
        require(products.isNotEmpty() && products.all { it.product.tic == fixed.tic && digest.matches(it.sha) })
        require(products.map { it.product.sector }.distinct().size == products.size)
        val signal = hunterVettingIdentity(fixed, products)
        val pix = JSONArray()
        for (input in products) {
            currentCoroutineContext().ensureActive()
            ensureCurrent()
            val p = input.product
            val row = cached(checkpoints, "$signal-pixels-proof-v2-${p.sector}", beforeStage) {
                val status = photometry.auditPixelEvent(p.tic.toString(), p.sector,
                    "mast:TESS/product/${p.filename}", fixed.epochBtjd, fixed.periodDays,
                    fixed.durationHours, timeoutSeconds = 100L, checkActive = ensureCurrent)
                hunterPixelReceipt(p.sector, input.sha, input.group, status)
            }
            pix.put(row)
        }
        val field = cached(checkpoints, "$signal-field-proof-v2", beforeStage) {
            try {
                withTimeoutOrNull(120_000L) {
                    val star = xilon.fetchStarProperties(fixed.tic.toString()).getOrNull()
                    val ra = star?.ra?.takeIf { it.isFinite() && it >= 0.0 && it < 360.0 }
                    val dec = star?.dec?.takeIf { it.isFinite() && it in -90.0..90.0 }
                    if (star?.ticId?.toLongOrNull() != fixed.tic || ra == null || dec == null) {
                        JSONObject().put("status","TIC_COORDINATES_UNAVAILABLE")
                    } else fieldReceipt(ra, dec, fieldVetting.runHunterFieldAudit(fixed.tic.toString(), ra, dec),
                        retainResearchFieldOperands)
                } ?: JSONObject().put("status","TIMEOUT_NOT_A_NEGATIVE_CATALOG_CHECK")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                JSONObject().put("status","UNAVAILABLE_NOT_A_NEGATIVE_CATALOG_CHECK")
            }
        }
        ensureCurrent()
        // The existing checkpoint remains authoritative. Never requery a provider
        // solely to manufacture raw operands absent in a legacy cached receipt.
        val returnedField=if(retainResearchFieldOperands)JSONObject(field.toString()).also { f ->
            val evidence=f.optJSONObject("gaiaResearchOperands")
            if(evidence!=null) require(validHunterGaiaFieldOperands(evidence)&&
                f.optString("gaiaResearchOperandsSha256")==HunterTargetOutcomeReceipt.canonicalEvidenceSha256(evidence)&&
                evidence.opt("rosterSha256")==f.opt("gaiaRosterSha256")&&
                evidence.opt("targetSourceId")==f.opt("gaiaTargetSourceId")&&
                evidence.opt("crowdingStatus")==f.opt("crowdingStatus")&&
                evidence.getJSONArray("rows").length()==f.optInt("gaiaNeighbours")&&
                gaiaOperandMatchesField(evidence,f)) { "GAIA_RESEARCH_RECEIPT_MISMATCH" }
            else f.put("gaiaResearchOperands",JSONObject().put("scope","GAIA_G_POSITIONAL_PROXY_NOT_CALIBRATION")
                .put("status",if(f.optString("status")=="POSITIONAL_SCREENING_ONLY")
                    "UNAVAILABLE_LEGACY_CHECKPOINT_NO_ROW_OPERANDS" else "UNAVAILABLE_FIELD_NOT_RETURNED")
                .put("calibrationEligible",false))
        } else field
        return JSONObject().put("schema","HUNTER_SPATIAL_AND_FIELD_REVIEW_V2")
            .put("status","REVIEW_DIAGNOSTICS_ONLY_NOT_CONFIRMED")
            .put("identitySha256",signal)
            .put("fixedEphemeris",fixedReceipt(fixed)).put("selectedProducts",vettingProductReceipts(products))
            .put("fieldEvidenceScope","PARSED_POSITIONAL_PROVIDER_ROWS_NOT_ORBITAL_ASSOCIATION")
            .put("fixedEphemerisSource","DISCOVERY_GROUP_A_ONLY")
            .put("pixelCoverage","SELECTED_SPOC_PRODUCTS_ONLY")
            .put("overlapTreatment",if (residualSearch) "TPF_NOT_MASKED_FOR_EARLIER_SIGNALS_OVERLAP_POSSIBLE"
                else "ORIGINAL_TPF_NO_COMPONENT_DEBLENDING")
            .put("pixels",pix).put("field",returnedField)
            .put("astrometricEpochPropagation","NOT_ESTIMATED")
            .put("fap","UNAVAILABLE_NOT_ESTIMATED")
    }

    private suspend fun cached(dir: File, id: String, beforeStage: () -> Unit,
                               run: suspend () -> JSONObject): JSONObject {
        val file = AtomicFile(File(dir, "vetting-$id.json"))
        val cached = try {
            JSONObject(String(file.readFully(), Charsets.UTF_8)).takeIf { it.optString("checkpointKey") == id }
        } catch (_: Exception) { null }
        if (cached != null) return cached
        beforeStage()
        val out = run().put("checkpointKey",id).put("checkedAtMillis",System.currentTimeMillis())
        currentCoroutineContext().ensureActive()
        try {
            val stream = file.startWrite()
            try {
                stream.write(out.toString().toByteArray(Charsets.UTF_8))
                file.finishWrite(stream)
            } catch (failure: Exception) {
                file.failWrite(stream)
                throw failure
            }
        } catch (failure: java.io.IOException) {
            throw HunterResumableTransport.LocalStorage(failure)
        }
        return out
    }

    private fun fieldReceipt(ra: Double, dec: Double, report: RealVettingAuditReport,
        retainResearchFieldOperands:Boolean=false): JSONObject =
        JSONObject().put("status","POSITIONAL_SCREENING_ONLY")
            .put("tic", report.ticId)
            .put("raDeg",ra).put("decDeg",dec)
            .put("positionSource","MAST TIC ID EXACT")
            .put("gaiaTargetSourceId", report.targetGaiaSourceId ?: JSONObject.NULL)
            .put("gaiaReferenceFrame","ICRS_CATALOG_EPOCH_NOT_PROPAGATED")
            .put("gaiaMatch","POSITIONAL_ONLY")
            .put("gaiaNeighbours",report.neighborsWithin60Arcsec.size)
            .put("gaiaRosterSha256",report.gaiaRosterSha256 ?: JSONObject.NULL)
            .put("gaiaRosterScope","EXACT_ORDERED_SOURCE_IDS_NOT_SOURCE_PHOTOMETRIC_VALUES")
            .put("gaiaSourceIds",JSONArray(report.neighborsWithin60Arcsec.map{it.sourceId}.sortedBy{it.toLong()}))
            .put("gaiaRelease",report.neighborsWithin60Arcsec.map{it.gaiaRelease}.distinct().singleOrNull()?:JSONObject.NULL)
            .put("crowdingStatus",report.crowdingStatus.name)
            .put("crowdingRatio", report.aperture42ContaminationRatio.takeIf { it.isFinite() } ?: JSONObject.NULL)
            .put("crowdingScope","GAIA_G_42_ARCSEC_GEOMETRIC_PROXY_NOT_TESS_PRF")
            .put("ruwe",report.targetRuwe?.takeIf { it.isFinite() } ?: JSONObject.NULL)
            .put("ruweStatus",report.ruweStatus.name)
            .put("catalogs",JSONArray(report.internationalCatalogs.map { entry ->
                JSONObject().put("catalog",entry.catalog).put("status",entry.status)
                    .put("meaning","POSITIONAL_ONLY_NOT_A_SIGNAL_ABSENCE_TEST")
                    .put("endpoint",entry.endpoint).put("query",entry.query)
                    .put("returnedRows",entry.responseRows ?: JSONObject.NULL)
                    .put("retainedRows",entry.rows.size).put("unusableRows",entry.unusableRows?:JSONObject.NULL)
                    .put("providerRowsScope","PARSED_RETAINED_POSITIONAL_ROWS_NOT_RAW_HTTP_BODY")
                    .put("retainedRowJson",JSONArray(entry.rows))
                    .put("retainedRowsSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(JSONArray(entry.rows)))
                    .put("providerScopeReachedEnd",entry.scopeReachedEnd ?: JSONObject.NULL)
                    .put("coverage",entry.coverageNote ?: JSONObject.NULL)
                    .put("checkedAtMillis",entry.checkedAtMillis)
            }))
            .also { row -> if(retainResearchFieldOperands) {
                val evidence=hunterGaiaFieldOperands(ra,dec,report.neighborsWithin60Arcsec,report.gaiaRosterSha256,
                    report.targetGaiaSourceId,report.targetGaiaGMag,report.aperture42ContaminationRatio,report.crowdingStatus.name)
                require(validHunterGaiaFieldOperands(evidence)&&gaiaOperandMatchesField(evidence,row))
                row.put("gaiaResearchOperands",evidence)
                    .put("gaiaResearchOperandsSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(evidence))
            } }

    private companion object {
        val digest = Regex("[0-9a-f]{64}")
    }
}

private fun fixedReceipt(fixed:HunterEphemeris):JSONObject = JSONObject()
    .put("tic",fixed.tic).put("periodDays",fixed.periodDays).put("epochBtjd",fixed.epochBtjd)
    .put("durationHours",fixed.durationHours)

private fun vettingProductReceipts(products:List<HunterVettingProduct>):JSONArray = JSONArray(products.map{p->
    JSONObject().put("tic",p.product.tic).put("sector",p.product.sector).put("filename",p.product.filename)
        .put("sha256",p.sha).put("group",p.group)
})

internal fun hunterVettingIdentity(fixed: HunterEphemeris, products: List<HunterVettingProduct>): String =
    HunterResumableTransport.sha(buildString {
        append("hunter-vetting-v4-rectangular|${fixed.tic}|${fixed.periodDays}|${fixed.epochBtjd}|${fixed.durationHours}")
        for (item in products)
            append("|${item.group}:${item.product.sector}:${item.product.filename}:${item.sha}")
    }.toByteArray(Charsets.UTF_8))

internal fun hunterPixelReceipt(sector: Int, lcSha: String, group: String, p: PixelAudit): JSONObject =
    JSONObject().put("sector",sector).put("group",group)
        .put("pairedLightCurveSha256",lcSha).put("targetPixelUri",p.uri ?: JSONObject.NULL)
        .put("targetPixelSha256",p.sourceSha256 ?: JSONObject.NULL)
        .put("status",p.status).put("diagnostic",p.diagnostic ?: JSONObject.NULL)
        .put("transitWindows",p.events).put("controlWindows",p.controlEvents)
        .put("rows",p.totalRows).put("usableRows",p.usableRows)
        .put("collectedPixels",p.collectedPixels ?: JSONObject.NULL)
        .put("optimalAperturePixels",p.photometricAperturePixels ?: JSONObject.NULL)
        .put("controlPhase",p.controlPhase?.takeIf { it.isFinite() } ?: JSONObject.NULL)
        .put("centroidOffsetPixels",p.offset?.takeIf { it.isFinite() } ?: JSONObject.NULL)
        .put("controlCentroidOffsetPixels",p.controlOffset?.takeIf{it.isFinite()}?:JSONObject.NULL)
        .put("centroidUncertaintyPixels",p.offsetUncertaintyPixels?.takeIf { it.isFinite() && it >= 0.0 } ?: JSONObject.NULL)
        .put("gaussianTargetCaptureFraction",p.gaussianTargetCaptureFraction?.takeIf { it.isFinite() } ?: JSONObject.NULL)
        .put("apertureCaptureModel","GAUSSIAN_SIGMA_0_75_PIXEL_NOMINAL_TARGET_NOT_DILUTION")
        .put("sourceSpecificDilutionStatus","UNAVAILABLE_NO_VERIFIED_TESS_BAND_ROSTER_AT_OBSERVATION_EPOCH")
        .put("scope","DIFFERENCE_IMAGE_SCREENING_NOT_A_PRF_CONFIRMATION")

/** Exact A/B source identity plus every measured contrast supplied to the conditional model.
 * Never re-use a cached physics receipt for a different source product or numerical fit.
 */
internal fun hunterOccultationReviewIdentity(fixed: HunterEphemeris, products: List<HunterVettingProduct>,
    primaryPpm: Double, secondaryA: Double?, errorA: Double?, secondaryB: Double?, errorB: Double?): String =
    HunterResumableTransport.sha(buildString {
        append("hunter-occultation-v1|").append(hunterVettingIdentity(fixed, products))
        for (value in listOf(primaryPpm, secondaryA, errorA, secondaryB, errorB)) {
            append('|').append(value?.toBits()?.toString(16) ?: "null")
        }
    }.toByteArray(Charsets.UTF_8))

/** Actual parsed Gaia rows and derived proxy operands only. This is not a PRF,
 * an astrometric association, a TESS-band contamination bound, or a probability. */
internal fun hunterGaiaFieldOperands(ra:Double,dec:Double,
    rows:List<com.synthesis.engine.xilon.GaiaNeighborStar>,rosterSha:String?,targetSourceId:String?,
    targetG:Double?,ratio:Double,crowdingStatus:String):JSONObject {
    fun raw(v:Double?):Any=v?.toRawBits()?.toString()?:JSONObject.NULL
    return JSONObject().put("scope","GAIA_G_POSITIONAL_PROXY_NOT_CALIBRATION")
        .put("status",if(rosterSha==null)"UNAVAILABLE_PROVIDER_NOT_VERIFIED" else "PARSED_ROSTER_OPERANDS_RETURNED")
        .put("calibrationEligible",false).put("astrometricEpochStatus","NOT_PROPAGATED")
        .put("raBits",raw(ra)).put("decBits",raw(dec))
        .put("rosterSha256",rosterSha?:JSONObject.NULL).put("targetSourceId",targetSourceId?:JSONObject.NULL)
        .put("targetGBits",raw(targetG)).put("crowdingRatioBits",raw(ratio)).put("crowdingStatus",crowdingStatus)
        .put("rows",JSONArray(rows.map { r ->
            JSONObject().put("sourceId",r.sourceId).put("release",r.gaiaRelease).put("isTarget",r.isTargetStar)
                .put("raBits",raw(r.raDeg)).put("decBits",raw(r.decDeg))
                .put("deltaRaBits",raw(r.deltaRaArcsec)).put("deltaDecBits",raw(r.deltaDecArcsec))
                .put("separationBits",raw(r.separationArcsec)).put("gMagBits",raw(r.gMag))
                .put("deltaGBits",raw(r.deltaGMag)).put("fluxRatioBits",raw(r.fluxRatio))
                .put("ruweBits",raw(r.ruwe)).put("parallaxBits",raw(r.parallaxMas)).put("teffBits",raw(r.teffK))
        }))
}

private fun gaiaRaw(o:JSONObject,k:String):Double? {
    require(o.has(k))
    if(o.isNull(k))return null
    val s=o.get(k) as String;val bits=s.toLong();require(bits.toString()==s)
    return Double.fromBits(bits)
}

private fun gaiaNullableString(o:JSONObject,k:String):String? {
    require(o.has(k));return if(o.isNull(k))null else o.get(k) as String
}

/** Rebuild the exact original descriptive calculation, including unavailable
 * target magnitude or ambiguous positional identity. No physical exclusions. */
internal fun validHunterGaiaFieldOperands(e:JSONObject):Boolean {
    fun eq(a:Double?,b:Double?)=a?.toBits()==b?.toBits()
    return try {
        require(e.getString("scope")=="GAIA_G_POSITIONAL_PROXY_NOT_CALIBRATION"&&
            e.get("calibrationEligible")==false&&e.getString("astrometricEpochStatus")=="NOT_PROPAGATED")
        val ra=checkNotNull(gaiaRaw(e,"raBits"));val dec=checkNotNull(gaiaRaw(e,"decBits"))
        require(ra.isFinite()&&ra>=0&&ra<360&&dec.isFinite()&&dec in -90.0..90.0)
        val roster=gaiaNullableString(e,"rosterSha256")
        val targetId=gaiaNullableString(e,"targetSourceId")
        val targetG=gaiaRaw(e,"targetGBits")
        val ratio=checkNotNull(gaiaRaw(e,"crowdingRatioBits"))
        val array=e.getJSONArray("rows");val rows=(0 until array.length()).map{array.getJSONObject(it)}
        if(roster==null)require(rows.isEmpty()&&e.getString("status")=="UNAVAILABLE_PROVIDER_NOT_VERIFIED")
        else {
            require(roster.matches(Regex("[0-9a-f]{64}"))&&e.getString("status")=="PARSED_ROSTER_OPERANDS_RETURNED")
            val digest=com.synthesis.engine.xilon.GaiaRosterDigest()
            for(r in rows.sortedBy{it.getString("sourceId").toLong()})digest.add(r.getString("sourceId"))
            require(digest.finish()==roster&&rows.map{it.getString("release")}.distinct().size<=1)
        }
        var previous=Double.NEGATIVE_INFINITY
        val close=mutableListOf<JSONObject>()
        for(r in rows) {
            require(r.getString("release") in setOf("DR3","DR4"))
            val nra=checkNotNull(gaiaRaw(r,"raBits"));val ndec=checkNotNull(gaiaRaw(r,"decBits"))
            require(nra.isFinite()&&nra>=0&&nra<360&&ndec.isFinite()&&ndec in -90.0..90.0)
            var dRa=nra-ra;if(dRa>180)dRa-=360.0;if(dRa< -180)dRa+=360.0
            val dX=dRa*kotlin.math.cos(Math.toRadians(dec))*3600.0;val dY=(ndec-dec)*3600.0
            val sep=com.synthesis.engine.xilon.gaiaAngularSeparationArcsec(ra,dec,nra,ndec)
            require(sep.isFinite()&&sep<=60.001&&sep>=previous&&
                eq(gaiaRaw(r,"deltaRaBits"),dX)&&eq(gaiaRaw(r,"deltaDecBits"),dY)&&eq(gaiaRaw(r,"separationBits"),sep))
            previous=sep;if(sep<=6)close.add(r)
            // Mere presence of nullable quantities does not certify their physical value.
            gaiaRaw(r,"ruweBits");gaiaRaw(r,"parallaxBits");gaiaRaw(r,"teffBits")
        }
        val target=close.singleOrNull()
        require(targetId==target?.getString("sourceId")&&
            eq(targetG,target?.let{gaiaRaw(it,"gMagBits")?.takeIf{g->g.isFinite()}}))
        val inside=mutableListOf<Double>()
        for(r in rows) {
            val isTarget=targetId!=null&&targetId==r.getString("sourceId")
            require(r.get("isTarget")==isTarget)
            val g=checkNotNull(gaiaRaw(r,"gMagBits"))
            val dG=if(targetG!=null)g-targetG else Double.NaN
            val flux=when {isTarget->1.0;targetG!=null&&dG.isFinite()->Math.pow(10.0,-0.4*dG);else->Double.NaN}
            require(eq(gaiaRaw(r,"deltaGBits"),dG)&&eq(gaiaRaw(r,"fluxRatioBits"),flux))
            if(!isTarget&&checkNotNull(gaiaRaw(r,"separationBits"))<=42)inside.add(flux)
        }
        val expected = if(rows.isNotEmpty()&&targetG!=null&&inside.all{it.isFinite()&&it>=0})inside.sum() else Double.NaN
        require(eq(ratio,expected)&&e.getString("crowdingStatus")==if(expected.isFinite())"WARN" else "UNAVAILABLE")
        true
    } catch(_:Exception){false}
}

internal fun gaiaOperandMatchesField(e:JSONObject,field:JSONObject):Boolean = try {
    val ra=gaiaRaw(e,"raBits");val dec=gaiaRaw(e,"decBits");val ratio=gaiaRaw(e,"crowdingRatioBits")
    val rows=e.getJSONArray("rows")
    require(rows.length()==field.getInt("gaiaNeighbours")&&
        e.opt("rosterSha256")==field.opt("gaiaRosterSha256")&&e.opt("targetSourceId")==field.opt("gaiaTargetSourceId")&&
        e.opt("crowdingStatus")==field.opt("crowdingStatus"))
    val target=(0 until rows.length()).map{rows.getJSONObject(it)}.singleOrNull{it.getBoolean("isTarget")}
    val ruwe=target?.let{gaiaRaw(it,"ruweBits")}?.takeIf{it.isFinite()&&it>0}
    require(if(ruwe==null)field.has("ruwe")&&field.isNull("ruwe") else ruwe.toBits()==field.getDouble("ruwe").toBits())
    require(field.getString("ruweStatus")==when {ruwe==null->"UNAVAILABLE";ruwe>1.4->"WARN";else->"PASS"})
    val release=(0 until rows.length()).map{rows.getJSONObject(it).getString("release")}.distinct().singleOrNull()
    require(if(release==null)field.has("gaiaRelease")&&field.isNull("gaiaRelease") else field.getString("gaiaRelease")==release)
    val stored=field.getJSONArray("gaiaSourceIds")
    val ids=(0 until rows.length()).map{rows.getJSONObject(it).getString("sourceId")}.sortedBy{it.toLong()}
    require((0 until stored.length()).map{stored.getString(it)}==ids)
    require(ra?.toBits()==field.getDouble("raDeg").toBits()&&dec?.toBits()==field.getDouble("decDeg").toBits())
    require(if(ratio?.isFinite()==true)ratio.toBits()==field.getDouble("crowdingRatio").toBits()
        else field.has("crowdingRatio")&&field.isNull("crowdingRatio"))
    true
} catch(_:Exception){false}
