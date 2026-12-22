package com.synthesis.service.worker

import android.util.AtomicFile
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
    private val fieldVetting: RealVettingEngine
) {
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
        append("hunter-vetting-v3|${fixed.tic}|${fixed.periodDays}|${fixed.epochBtjd}|${fixed.durationHours}")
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
