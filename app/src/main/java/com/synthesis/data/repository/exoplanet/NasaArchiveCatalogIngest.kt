package com.synthesis.data.repository.exoplanet

import com.synthesis.data.remote.dto.ConfirmedExoplanetDto
import com.synthesis.data.remote.dto.KeplerKoiDto
import com.synthesis.data.remote.dto.TessObjectOfInterestDto
import com.synthesis.domain.model.ExoplanetCandidate
import com.synthesis.domain.model.ExoplanetCatalogSource
import com.synthesis.domain.model.TfopwgDisposition
import com.synthesis.engine.physics.AstrophysicsConstants
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import retrofit2.HttpException
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/** Retry one idempotent TAP request only; never retry an already visited page.
 * Server/schema/ordering errors that are not transient fail closed. No URL,
 * query body or server message is copied into the visible error.
 */
internal class NasaArchiveRequestFailure(message: String, cause: Throwable) : IOException(message,cause)
internal suspend fun <T> nasaArchiveRequest(table: String, phase: String,
    sleep: suspend (Long) -> Unit = { delay(it) },
    onRetry: (Int,String) -> Unit = { _, _ -> }, request: suspend () -> T): T {
    for (attempt in 1..3) {
        currentCoroutineContext().ensureActive()
        try { return request() }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            val code = (e as? HttpException)?.code()
            val retryable = if (code != null) code == 408 || code == 429 || code in 500..599
                else e is IOException
            val kind = code?.let { "HTTP $it" } ?: e.javaClass.simpleName
            if (!retryable || attempt == 3) throw NasaArchiveRequestFailure(
                "NASA $table $phase: $kind (attempt $attempt/3)",e)
            onRetry(attempt,kind)
            sleep(500L shl (attempt-1))
        }
    }
    error("Unreachable TAP retry state")
}

internal const val ARCHIVE_PAGE_SIZE = 500
internal const val PS_FIELDS = "pl_name,hostname,tic_id,pl_orbper,pl_trandur,pl_trandep,pl_rade,pl_bmasse,pl_bmassprov,pl_insol,pl_eqt,pl_eqterr1,pl_eqterr2,pl_eqtlim,sy_tmag,sy_dist,st_teff,st_rad,discoverymethod,disc_facility,disc_year,disc_refname,cb_flag,pl_orbper_reflink,pl_orbpererr1,pl_orbpererr2,pl_orbperlim,pl_tranmid,pl_tranmiderr1,pl_tranmiderr2,pl_tranmidlim,pl_tranmid_systemref,pl_tranmid_reflink,pl_trandur_reflink,pl_trandep_reflink,pl_rade_reflink,pl_bmasse_reflink,pl_insol_reflink,pl_eqt_reflink,sy_tmag_reflink,sy_dist_reflink,st_teff_reflink,st_rad_reflink"
internal const val TOI_FIELDS = "toi,toi as archive_toi_key,tid,tfopwg_disp,st_tmag,st_dist,st_rad,st_teff,pl_orbper,pl_trandep,pl_trandurh,pl_tranmid,pl_tranmiderr1,pl_tranmiderr2,pl_tranmidlim,pl_orbpererr1,pl_orbpererr2,pl_orbperlim,pl_rade,pl_eqt,pl_insol,toi_created,rowupdate"
internal const val KOI_FIELDS = "kepoi_name,kepler_name,kepid,koi_disposition,koi_pdisposition,koi_period,koi_duration,koi_depth,koi_prad,koi_insol,koi_teq,koi_steff,koi_srad,koi_kepmag"

internal fun toiNumber(value: Double?): String? = value?.takeIf { it.isFinite() && it >= 1 }?.let {
    val canonical = BigDecimal.valueOf(it).setScale(2, RoundingMode.HALF_UP)
    if (abs(canonical.toDouble() - it) > 1e-7) null else canonical.toPlainString()
}
// Production paged rows provide the textual TAP identity, never reconstructed from Double.
internal fun toiArchiveNumber(dto: TessObjectOfInterestDto): String? {
    val raw = dto.archiveToiKey ?: return toiNumber(dto.toi) // Unkeyed legacy/synthetic callers only.
    if (!raw.matches(Regex("[1-9][0-9]{0,15}([.][0-9]{1,14})?"))) return null
    return runCatching { raw.toBigDecimal().setScale(2, RoundingMode.UNNECESSARY).toPlainString() }.getOrNull()
}

private fun timingRecord(value: Double?, plus: Double?, minus: Double?, limit: Int?, unit: String): String? =
    value?.takeIf { it.isFinite() && it > 0 }?.let {
        "$it $unit; archive errors upper=${plus?.takeIf { v -> v.isFinite() && v >= 0 } ?: "N/A"}, " +
            "lower=${minus?.takeIf { v -> v.isFinite() && v <= 0 } ?: "N/A"}; limit flag=${limit ?: "N/A"}"
    }

internal fun archivePageQuery(table: String, key: String, fields: String, after: String?): String =
    "select $fields from $table where $key is not null" +
        (after?.let { " and $key > '${it.replace("'", "''")}'" } ?: "") + " order by $key asc"

internal suspend fun <T> visitVerifiedArchivePages(
    expectedCount: Int,
    pageSize: Int = ARCHIVE_PAGE_SIZE,
    key: (T) -> String?,
    visit: (T) -> Unit,
    fetchPage: suspend (after: String?) -> List<T>
) {
    require(expectedCount > 0 && pageSize > 0) { "Invalid archive count or page size: $expectedCount / $pageSize" }
    var visited = 0
    var after: String? = null
    while (true) {
        val page = fetchPage(after)
        require(page.size <= pageSize) { "Archive page exceeded requested size" }
        for (row in page) {
            val cursor = key(row)?.takeIf { it.isNotBlank() } ?: error("Archive row missing its pagination key")
            // Strict monotonicity already precludes duplicates; no per-table hash set is needed.
            check(after?.let { cursor > it } != false) { "Archive order did not advance" }
            check(visited < expectedCount) { "Archive count changed during synchronization" }
            after = cursor
            visit(row)
            visited++
        }
        if (page.size < pageSize || visited == expectedCount) break
    }
    check(visited == expectedCount) { "Archive returned $visited/$expectedCount rows; partial sync not approved" }
}

internal suspend fun <T> collectVerifiedArchivePages(
    expectedCount: Int,
    pageSize: Int = ARCHIVE_PAGE_SIZE,
    key: (T) -> String?,
    fetchPage: suspend (after: String?) -> List<T>
): List<T> = buildList {
    visitVerifiedArchivePages(expectedCount, pageSize, key, { add(it) }, fetchPage)
}

internal fun Double?.archivePositive(): Double? = this?.takeIf { it.isFinite() && it > 0.0 }
internal fun String?.archiveTicDigits(): String? = this?.trim()?.removePrefix("TIC ")?.takeIf { it.matches(Regex("[1-9][0-9]{0,15}")) }
internal fun String?.archivePlanetNameKey(): String? = this?.trim()?.lowercase(Locale.ROOT)
    ?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotBlank() }
internal fun archiveReference(raw: String?): String? {
    val v = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val href = Regex("""href\s*=\s*["']?([^\s>"']+)""", RegexOption.IGNORE_CASE)
        .find(v)?.groupValues?.get(1)?.takeIf { it.startsWith("https://") || it.startsWith("/docs/") }
        ?.let { if (it.startsWith("/")) "https://exoplanetarchive.ipac.caltech.edu$it" else it }
    val plain = v.replace(Regex("<[^>]*>"), "").replace("&amp;", "&").trim()
    return if (href != null && plain.isNotBlank()) "$plain ($href)" else plain.ifBlank { href }
}

internal fun mapNasaConfirmed(row: ConfirmedExoplanetDto, fetched: Long): ExoplanetCandidate? {
    val name = row.plName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val tic = row.ticId.archiveTicDigits()?.let { "TIC $it" }.orEmpty()
    val rate = row.plRadE.archivePositive()
    val archiveTemperature = row.plEqt.archivePositive()
    val isDirectImaging = row.discoveryMethod.equals("Imaging", ignoreCase = true)
    // Imaging models may place a self-luminous effective temperature in this composite column.
    val temperature = archiveTemperature.takeUnless { isDirectImaging }
    val rawRadiusRef = row.radiusReference.orEmpty()
    val radiusProvenance = if (rawRadiusRef.contains("CALCULATED_VALUE",true) ||
        rawRadiusRef.contains("Calculated Value",true)) "NASA_CALCULATED" else "NASA_PSCOMPPARS"
    val flux = row.plInsol.archivePositive()
    val stellarTemperature = row.stTeff.archivePositive()
    val cb = row.circumbinaryFlag == 1
    val hz = if (cb || isDirectImaging) "UNKNOWN" else AstrophysicsConstants.habitableZoneFluxStatus(flux, stellarTemperature)
    val mass = row.physicalMassEarth
    val refs = mapOf(
        "pl_orbper" to (row.plOrbPer.archivePositive() to row.periodReference),
        "pl_trandur" to (row.plTranDur.archivePositive() to row.durationReference),
        "pl_trandep" to (row.plTranDep.archivePositive() to row.depthReference),
        "pl_rade" to (rate to row.radiusReference),
        "pl_bmasse" to (row.plBmassE.archivePositive() to row.massReference),
        "pl_eqt" to (archiveTemperature to row.equilibriumTempReference),
        "pl_insol" to (flux to row.insolationReference),
        "sy_tmag" to (row.syTmag?.takeIf { it.isFinite() } to row.tessMagnitudeReference),
        "sy_dist" to (row.syDist.archivePositive() to row.distanceReference),
        "st_teff" to (stellarTemperature to row.stellarTeffReference),
        "st_rad" to (row.stRad.archivePositive() to row.stellarRadiusReference)
    ).filterValues { it.first != null }.mapValues { (field, pair) ->
        archiveReference(pair.second) ?: "NASA Exoplanet Archive PSCompPars.$field (publication reference not supplied)"
    }.toMutableMap()
    timingRecord(row.plOrbPer, row.periodErrorPlus, row.periodErrorMinus, row.periodLimit, "days")
        ?.let { refs["period_timing"] = "$it • ${refs["pl_orbper"]}" }
    timingRecord(row.transitMidpointBjd, row.epochErrorPlus, row.epochErrorMinus, row.epochLimit,
        row.transitMidpointFrame?.takeIf { it.isNotBlank() } ?: "BJD (standard unspecified)")
        ?.let { refs["epoch_timing"] = "$it • ${archiveReference(row.transitMidpointReference) ?: "NASA PSCompPars.pl_tranmid"}" }
    if (archiveTemperature != null && isDirectImaging) {
        val reference = refs.remove("pl_eqt")
        val upper = row.eqTemperatureErrorPlus?.takeIf { it.isFinite() && it >= 0 }
        val lower = row.eqTemperatureErrorMinus?.takeIf { it.isFinite() && it <= 0 }
        refs["planet_effective_temperature"] = "$archiveTemperature K (NASA PSCompPars.pl_eqt, imaging convention; " +
            "luminosity-equivalent model temperature, not irradiation equilibrium). " +
            "Archive errors upper=${upper ?: "N/A"}, lower=${lower ?: "N/A"}; limit flag=${row.eqTemperatureLimit ?: "N/A"}. $reference"
    }
    archiveReference(row.discoveryReference)?.let { refs["discovery"] = it }
    val src = when (row.discFacility?.trim()) {
        "Kepler" -> ExoplanetCatalogSource.KEPLER
        "K2" -> ExoplanetCatalogSource.K2
        "Transiting Exoplanet Survey Satellite (TESS)" -> ExoplanetCatalogSource.TESS
        else -> ExoplanetCatalogSource.CONFIRMED
    }
    return ExoplanetCandidate(
        toiId = name, ticId = tic, candidateName = name, starName = row.hostName.orEmpty(),
        disposition = TfopwgDisposition.CONFIRMED, catalogSource = src,
        orbitalPeriodDays = row.plOrbPer.archivePositive(), transitDurationHours = row.plTranDur.archivePositive(),
        transitDepthPpm = row.plTranDep?.takeIf { it.isFinite() && it > 0 && it <= 100 }?.times(10_000.0),
        planetRadiusEarth = rate, planetMassEarth = mass, insolationEarthFlux = flux,
        equilibriumTempK = temperature, stellarTessMagnitude = row.syTmag?.takeIf { it.isFinite() },
        stellarDistancePc = row.syDist.archivePositive(), stellarEffTempK = stellarTemperature,
        stellarRadiusSun = row.stRad.archivePositive(), createdDate = null, lastUpdated = null,
        worthInvestigatingScore = 0f, earthSimilarityIndex = if (radiusProvenance=="NASA_CALCULATED") null
            else AstrophysicsConstants.radiusEquilibriumSimilarity(rate, temperature),
        radiusProvenance=radiusProvenance,
        effectiveTempK=archiveTemperature.takeIf { isDirectImaging && row.eqTemperatureLimit in listOf(null, 0) },
        isInHabitableZone = hz == "IN_HZ", hzStatus = hz, anomalyType = null,
        discoveryMethod = row.discoveryMethod, discoveryYear = row.discYear,
        archiveTable = "PSCompPars", archiveRetrievedAtMillis = fetched, parameterReferences = refs,
        nasaMassProvenance = row.plBmassProv, isCircumbinary = cb, archiveObjectKey = "PS:${name.archivePlanetNameKey()}"
    )
}

internal fun mapNasaKoi(row: KeplerKoiDto, fetched: Long): ExoplanetCandidate? {
    val koi = row.kepoiName?.trim()?.takeIf { it.matches(Regex("K[0-9]+\\.[0-9]+")) } ?: return null
    val kic = row.kepId?.takeIf { it > 0 }?.let { "KIC $it" }
    val disp = when (row.koiDisposition?.trim()?.uppercase(Locale.ROOT)) {
        "FALSE POSITIVE", "FALSE ALARM" -> return null
        "CONFIRMED" -> TfopwgDisposition.CONFIRMED
        "CANDIDATE" -> TfopwgDisposition.KEPLER_KOI
        else -> TfopwgDisposition.UNKNOWN
    }
    val name = row.keplerName?.trim()?.takeIf { it.isNotEmpty() } ?: "KOI ${koi.drop(1).trimStart('0')}"
    val radius = row.koiPrad.archivePositive(); val teq = row.koiTeq.archivePositive()
    val flux = row.koiInsol.archivePositive(); val teff = row.koiSteff.archivePositive()
    val hz = AstrophysicsConstants.habitableZoneFluxStatus(flux, teff)
    val ref = "NASA Exoplanet Archive Kepler cumulative ($koi); archive disposition and model parameters " +
        "(https://exoplanetarchive.ipac.caltech.edu/docs/Kepler_KOI_docs.html)"
    val fields = mapOf("koi_period" to row.koiPeriod, "koi_duration" to row.koiDuration, "koi_depth" to row.koiDepth,
        "koi_prad" to radius, "koi_insol" to flux, "koi_teq" to teq, "koi_steff" to teff, "koi_srad" to row.koiSrad, "koi_kepmag" to row.koiKepmag)
    return ExoplanetCandidate(
        toiId=name, ticId="", candidateName=name, starName=kic.orEmpty(), kicId=kic,
        disposition=disp, catalogSource=ExoplanetCatalogSource.KEPLER_KOI,
        orbitalPeriodDays=row.koiPeriod.archivePositive(), transitDurationHours=row.koiDuration.archivePositive(),
        transitDepthPpm=row.koiDepth?.takeIf { it.isFinite() && it > 0 && it <= 1e6 },
        planetRadiusEarth=radius, planetMassEarth=null, insolationEarthFlux=flux, equilibriumTempK=teq,
        stellarTessMagnitude=null, stellarDistancePc=null, stellarEffTempK=teff, stellarRadiusSun=row.koiSrad.archivePositive(),
        createdDate=null, lastUpdated=null, worthInvestigatingScore=0f,
        earthSimilarityIndex=AstrophysicsConstants.radiusEquilibriumSimilarity(radius,teq), isInHabitableZone=hz=="IN_HZ",
        isUnvettedCandidate=disp==TfopwgDisposition.KEPLER_KOI, anomalyType=null, discoveryMethod="Kepler transit catalog",
        photometricBand="Kp", hzStatus=hz, officialKoiId=koi, archiveObjectKey="KOI:$koi", archiveTable="Kepler cumulative",
        archiveRetrievedAtMillis=fetched, parameterReferences=fields.filterValues { it != null }.mapValues { (k,_) -> "$ref • $k" }
    )
}

/** Keep components distinct. A TIC alone is a host key, not a planet key. */
internal fun mergeNasaArchive(
    confirmed: List<ExoplanetCandidate>,
    toi: List<ExoplanetCandidate>,
    koi: List<ExoplanetCandidate>
): List<ExoplanetCandidate> {
    val byKoiName = koi.filter { it.disposition == TfopwgDisposition.CONFIRMED && it.candidateName.archivePlanetNameKey()!=null }
        .groupBy { it.candidateName.archivePlanetNameKey()!! }
    val usedKoi = hashSetOf<String>()
    fun compatible(a: ExoplanetCandidate, b: ExoplanetCandidate): Boolean {
        val p = a.orbitalPeriodDays.archivePositive() ?: return false
        val q = b.orbitalPeriodDays.archivePositive() ?: return false
        return abs(p-q)/max(p,q) <= 0.01
    }
    // TOI reports BJD without a per-row standard; a nearby period does not identify a planet.
    val merged=confirmed.map { p ->
        val k=byKoiName[p.candidateName.archivePlanetNameKey()].orEmpty().filter{compatible(p,it)}.singleOrNull()
        k?.officialKoiId?.let(usedKoi::add)
        p.copy(officialKoiId=k?.officialKoiId, kicId=k?.kicId,
            parameterReferences=p.parameterReferences + listOfNotNull(
                k?.officialKoiId?.let { "kepid" to "$it • NASA Kepler cumulative confirmed name and consistent period" }
            ))
    }
    val circumbinaryHosts = confirmed.filter { it.isCircumbinary }.mapNotNull { it.ticId.archiveTicDigits() }.toSet()
    return merged + toi.map{
        if (it.ticId.archiveTicDigits() in circumbinaryHosts) it.copy(isCircumbinary=true,isInHabitableZone=false,hzStatus="UNKNOWN") else it
    } + koi.filterNot { it.officialKoiId in usedKoi }
}

internal fun parseNasaTfopwgDisposition(raw: String?): TfopwgDisposition = when (raw?.trim()?.uppercase(java.util.Locale.ROOT)) {
    "CP" -> TfopwgDisposition.CP
    "KP" -> TfopwgDisposition.KP
    "CONFIRMED" -> TfopwgDisposition.CONFIRMED
    "PC" -> TfopwgDisposition.PC
    "APC" -> TfopwgDisposition.APC
    "FP" -> TfopwgDisposition.FP
    "FA" -> TfopwgDisposition.FA
    else -> TfopwgDisposition.UNKNOWN
}

internal fun mapNasaToi(dto: TessObjectOfInterestDto, fetched: Long?): ExoplanetCandidate? {
    val tid=dto.tid?.takeIf { it>0 } ?: return null
    val n=toiArchiveNumber(dto) ?: return null
    val id="TOI-$n"
    val disp=parseNasaTfopwgDisposition(dto.tfopwgDisp)
    if (disp == TfopwgDisposition.FP || disp == TfopwgDisposition.FA) return null
    val insol=dto.plInsol.archivePositive()
    val teff=dto.stTeff.archivePositive()
    val hz=AstrophysicsConstants.habitableZoneFluxStatus(insol,teff)
    val rad=dto.plRadE.archivePositive()
    val teq=dto.plEqt.archivePositive()
    val period=dto.plOrbPer.archivePositive()
    val depth=dto.plTranDep?.takeIf { it.isFinite() && it>0 && it<=1e6 }
    val duration=dto.plTranDurH.archivePositive()
    val tmag=dto.stTmag?.takeIf { it.isFinite() }
    val dist=dto.stDist.archivePositive()
    val srad=dto.stRad.archivePositive()
    val fields=mapOf("pl_orbper" to period,"pl_trandep" to depth,"pl_trandurh" to duration,"pl_rade" to rad,
        "pl_eqt" to teq,"pl_insol" to insol,"st_teff" to teff,"st_tmag" to tmag,"st_dist" to dist,"st_rad" to srad)
    val refs=fields.filterValues { it!=null }.mapValues { (field,_) ->
        "NASA Exoplanet Archive TOI.$field ($id; TFOPWG/ExoFOP; https://exofop.ipac.caltech.edu/tess/target.php?id=$tid)"
    }
    val timing = buildMap {
        timingRecord(dto.plOrbPer, dto.periodErrorPlus, dto.periodErrorMinus, dto.periodLimit, "days")
            ?.let { put("period_timing", "$it • NASA TOI.pl_orbper") }
        timingRecord(dto.transitMidpointBjd, dto.epochErrorPlus, dto.epochErrorMinus, dto.epochLimit,
            "BJD (standard unspecified; not used for ephemeris association)")
            ?.let { put("epoch_timing", "$it • NASA TOI.pl_tranmid") }
    }
    return ExoplanetCandidate(
        toiId=id,ticId="TIC $tid",disposition=disp,catalogSource=ExoplanetCatalogSource.TESS,
        orbitalPeriodDays=period,transitDurationHours=duration,transitDepthPpm=depth,planetRadiusEarth=rad,planetMassEarth=null,
        insolationEarthFlux=insol,equilibriumTempK=teq,stellarTessMagnitude=tmag,stellarDistancePc=dist,stellarEffTempK=teff,
        stellarRadiusSun=srad,createdDate=dto.toiCreated,lastUpdated=dto.rowUpdate,worthInvestigatingScore=0f,
        earthSimilarityIndex=AstrophysicsConstants.radiusEquilibriumSimilarity(rad,teq),isInHabitableZone=hz=="IN_HZ",hzStatus=hz,
        isUnvettedCandidate=disp==TfopwgDisposition.PC || disp==TfopwgDisposition.APC,anomalyType=null,
        discoveryMethod="TESS Objects of Interest",officialToiId=id,archiveObjectKey="TOI:$id",archiveTable="TOI",
        archiveRetrievedAtMillis=fetched,parameterReferences=refs + timing
    )
}
