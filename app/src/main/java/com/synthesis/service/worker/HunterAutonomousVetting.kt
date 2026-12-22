package com.synthesis.service.worker

import android.util.AtomicFile
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import com.synthesis.data.remote.api.MastPortalApi
import com.synthesis.engine.xilon.HunterOccultationPhysics
import java.security.MessageDigest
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
        return cached(checkpoints, "$key-occultation", beforeStage) {
            occultationReview(fixed, primaryPpm, secondaryA, errorA, secondaryB, errorB)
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
        return try {
            withTimeoutOrNull(30_000L) {
                val query=JSONObject().put("service","Mast.Catalogs.Filtered.Tic").put("format","json")
                    .put("params",JSONObject().put("columns","ID,version,mass,e_mass,rad,e_rad,Teff,e_Teff,contratio")
                        .put("filters",JSONArray().put(JSONObject().put("paramName","ID")
                            .put("values",JSONArray().put(fixed.tic.toString())))))
                val result=mast.invokePortalQuery(query.toString())
                val data=result.getAsJsonArray("data")
                if(result.get("status")?.asString!="COMPLETE"||data==null||data.size()!=1)
                    return@withTimeoutOrNull scope.put("status","TIC_QUERY_INCOMPLETE")
                val r=data[0].asJsonObject
                if(r.get("ID")?.asString?.toLongOrNull()!=fixed.tic)
                    return@withTimeoutOrNull scope.put("status","TIC_IDENTITY_MISMATCH")
                fun number(k:String)=r.get(k)?.takeUnless{it.isJsonNull}?.asDouble?.takeIf{it.isFinite()}
                val m=number("mass");val rad=number("rad");val teff=number("Teff")
                val em=number("e_mass")?.takeIf{it>=0};val er=number("e_rad")?.takeIf{it>=0};val et=number("e_Teff")?.takeIf{it>=0}
                scope.put("ticSource","MAST Mast.Catalogs.Filtered.Tic")
                    .put("ticVersion",r.get("version")?.takeUnless{it.isJsonNull}?.asString ?: JSONObject.NULL)
                    .put("massSolar",finite(m)).put("massReportedErrorSolar",finite(em))
                    .put("radiusSolar",finite(rad)).put("radiusReportedErrorSolar",finite(er))
                    .put("temperatureK",finite(teff)).put("temperatureReportedErrorK",finite(et))
                    .put("ticContaminationRatio",finite(number("contratio")))
                if(m==null||rad==null||teff==null)
                    return@withTimeoutOrNull scope.put("status","TIC_PHYSICS_UNAVAILABLE")
                val star=HunterOccultationPhysics.Star(m,rad,teff)
                if(!HunterOccultationPhysics.validStar(star))
                    return@withTimeoutOrNull scope.put("status","TIC_PHYSICS_INVALID")
                val response=context.assets.open("science/tess-response-function-v2.0.csv").use{it.readBytes()}
                val digest=MessageDigest.getInstance("SHA-256").digest(response).joinToString(""){"%02x".format(it)}
                if(digest!="f6493065e055cc5ea8074a085d32eecc7c9b33372ca0ea6a1d0be019e713f050")
                    return@withTimeoutOrNull scope.put("status","PASSBAND_INTEGRITY_FAILED")
                val band=response.toString(Charsets.UTF_8).lineSequence().map{it.trim()}
                    .filter{it.isNotBlank()&&!it.startsWith("#")}.map{
                        val f=it.split(',');require(f.size==2)
                        HunterOccultationPhysics.PassbandPoint(f[0].toDouble(),f[1].toDouble())
                    }.toList()
                scope.put("responseSha256",digest).put("responseSource","NASA HEASARC TESS response v2.0")
                fun diagnostic(sec:Double?,error:Double?):Any {
                    if(sec==null)return JSONObject.NULL
                    val p=primaryPpm/1e6;val d=sec/1e6
                    val fit=HunterOccultationPhysics.evaluate(fixed.periodDays,p,d,star,band)?:return JSONObject.NULL
                    val range=HunterOccultationPhysics.albedoRange(fixed.periodDays,p,d,error?.div(1e6),star,em,er)
                    return JSONObject().put("aOverRConditional",fit.aOverR)
                        .put("boxRadiusEarthConditional",fit.radiusEarth)
                        .put("reflectionOnlyAlbedoProxy",fit.reflectionOnlyAlbedo)
                        .put("albedoConditionalReportedErrorBoxLower",finite(range?.lower))
                        .put("albedoConditionalReportedErrorBoxUpper",finite(range?.upper))
                        .put("bolometricTemperatureProxyNotTessBrightnessK",fit.bolometricTemperatureProxy)
                        .put("equilibriumKAssumingBondAlbedo03Redistributed",fit.equilibriumT03)
                        .put("tessBlackbodyBrightnessTemperatureK",finite(fit.tessBlackbodyBrightnessTemperature))
                        .put("illustrativeThermalPlusReflectionEnvelopePpm",finite(fit.illustrativeTessOccultationEnvelope?.times(1e6)))
                        .put("dr25ThreeScalarSubcriteriaOnly",fit.reflectionOnlyAlbedo>0&&fit.reflectionOnlyAlbedo<1&&fit.radiusEarth<30&&sec<.1*primaryPpm)
                        .put("dr25FullCriterion","NOT_EVALUABLE_IMPACT_PARAMETER_NOT_FITTED")
                }
                val a=diagnostic(secondaryA,errorA);val b=diagnostic(secondaryB,errorB)
                scope.put("status",if(a===JSONObject.NULL&&b===JSONObject.NULL) "NO_ESTIMABLE_CONDITIONAL_MODEL"
                    else "CONDITIONAL_MODEL_EVALUATED_NOT_CONFIRMATION")
                    .put("A",a).put("B",b)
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
    ): JSONObject {
        require(products.isNotEmpty() && products.all { it.product.tic == fixed.tic && digest.matches(it.sha) })
        require(products.map { it.product.sector }.distinct().size == products.size)
        val signal = hunterVettingIdentity(fixed, products)
        val pix = JSONArray()
        for (input in products) {
            currentCoroutineContext().ensureActive()
            ensureCurrent()
            val p = input.product
            val row = cached(checkpoints, "$signal-pixels-${p.sector}", beforeStage) {
                val status = photometry.auditPixelEvent(p.tic.toString(), p.sector,
                    "mast:TESS/product/${p.filename}", fixed.epochBtjd, fixed.periodDays,
                    fixed.durationHours, timeoutSeconds = 100L, checkActive = ensureCurrent)
                hunterPixelReceipt(p.sector, input.sha, input.group, status)
            }
            pix.put(row)
        }
        val field = cached(checkpoints, "$signal-field", beforeStage) {
            try {
                withTimeoutOrNull(120_000L) {
                    val star = xilon.fetchStarProperties(fixed.tic.toString()).getOrNull()
                    val ra = star?.ra?.takeIf { it.isFinite() && it >= 0.0 && it < 360.0 }
                    val dec = star?.dec?.takeIf { it.isFinite() && it in -90.0..90.0 }
                    if (star?.ticId?.toLongOrNull() != fixed.tic || ra == null || dec == null) {
                        JSONObject().put("status","TIC_COORDINATES_UNAVAILABLE")
                    } else fieldReceipt(ra, dec, fieldVetting.runHunterFieldAudit(fixed.tic.toString(), ra, dec))
                } ?: JSONObject().put("status","TIMEOUT_NOT_A_NEGATIVE_CATALOG_CHECK")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                JSONObject().put("status","UNAVAILABLE_NOT_A_NEGATIVE_CATALOG_CHECK")
            }
        }
        ensureCurrent()
        return JSONObject().put("schema","HUNTER_SPATIAL_AND_FIELD_REVIEW_V2")
            .put("status","REVIEW_DIAGNOSTICS_ONLY_NOT_CONFIRMED")
            .put("identitySha256",signal)
            .put("fixedEphemerisSource","DISCOVERY_GROUP_A_ONLY")
            .put("pixelCoverage","SELECTED_SPOC_PRODUCTS_ONLY")
            .put("overlapTreatment",if (residualSearch) "TPF_NOT_MASKED_FOR_EARLIER_SIGNALS_OVERLAP_POSSIBLE"
                else "ORIGINAL_TPF_NO_COMPONENT_DEBLENDING")
            .put("pixels",pix).put("field",field)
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

    private fun fieldReceipt(ra: Double, dec: Double, report: RealVettingAuditReport): JSONObject =
        JSONObject().put("status","POSITIONAL_SCREENING_ONLY")
            .put("tic", report.ticId)
            .put("raDeg",ra).put("decDeg",dec)
            .put("positionSource","MAST TIC ID EXACT")
            .put("gaiaTargetSourceId", report.targetGaiaSourceId ?: JSONObject.NULL)
            .put("gaiaReferenceFrame","ICRS_CATALOG_EPOCH_NOT_PROPAGATED")
            .put("gaiaMatch","POSITIONAL_ONLY")
            .put("gaiaNeighbours",report.neighborsWithin60Arcsec.size)
            .put("gaiaRosterSha256",report.gaiaRosterSha256 ?: JSONObject.NULL)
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
                    .put("retainedRows",entry.rows.size)
                    .put("providerScopeReachedEnd",entry.scopeReachedEnd ?: JSONObject.NULL)
                    .put("coverage",entry.coverageNote ?: JSONObject.NULL)
                    .put("checkedAtMillis",entry.checkedAtMillis)
            }))

    private companion object {
        val digest = Regex("[0-9a-f]{64}")
    }
}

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
