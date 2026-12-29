package com.synthesis.viewmodel.exoplanet

import com.synthesis.data.remote.api.ExoplanetArchiveApi
import com.synthesis.data.remote.api.MastExoApi
import com.synthesis.domain.model.exoplanet.MastBatchSignalReview
import com.synthesis.domain.model.exoplanet.MastBatchSignalStatus
import com.synthesis.engine.xilon.ConfirmedCatalogTiming
import com.synthesis.engine.xilon.NASA_CONFIRMED_TIMING_COLUMNS
import com.synthesis.engine.xilon.catalogTiming
import com.synthesis.engine.xilon.HunterEphemeris
import com.synthesis.engine.xilon.HunterTceMatcher
import com.synthesis.engine.xilon.RealFitsBlsResult
import com.synthesis.service.worker.HunterExoMast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

internal data class BatchCatalogEvent(val ephemeris: HunterEphemeris, val reference: String, val confirmed: Boolean,
    val timing: ConfirmedCatalogTiming? = null)
internal data class BatchSignal(val pass: Int, val ephemeris: HunterEphemeris)

internal object MastBatchReviewPolicy {
    fun review(signals: List<BatchSignal>, events: List<BatchCatalogEvent>, problems: List<String>,
               start: Double, end: Double): List<MastBatchSignalReview> = signals.map { signal ->
        val matches = events.mapNotNull { event ->
            HunterTceMatcher.compare(signal.ephemeris, event.ephemeris, start, end)?.let {
                event to it.multiplier
            }
        }
        val exact = matches.filter { it.second == 1 }
        val confirmed = exact.filter { (event, _) ->
            event.confirmed && event.timing?.supportsDirectMatch(signal.ephemeris, start, end) == true
        }.map { it.first.reference }.distinct()
        val knownTce = exact.any { !it.first.confirmed }
        val uncertainConfirmed = exact.any { it.first.confirmed } && confirmed.size != 1
        val limitations = if (uncertainConfirmed) problems +
            "NASA PSCompPars • concordanță de epocă sau incertitudine neconcludentă" else problems
        val alias = signals.filter { it.pass < signal.pass }.filter {
            HunterTceMatcher.compare(signal.ephemeris, it.ephemeris, start, end) != null
        }
        val references = (matches.map { it.first.reference } + alias.map { "BLS #${it.pass}" }).distinct()
        val status = when {
            alias.isNotEmpty() -> MastBatchSignalStatus.POSSIBLE_ALIAS
            confirmed.size == 1 -> MastBatchSignalStatus.KNOWN_CONFIRMED
            knownTce -> MastBatchSignalStatus.KNOWN_TCE
            matches.any { it.second != 1 } -> MastBatchSignalStatus.POSSIBLE_ALIAS
            limitations.isNotEmpty() -> MastBatchSignalStatus.CATALOG_INCOMPLETE
            else -> MastBatchSignalStatus.NO_MATCH_REVIEW
        }
        signal.ephemeris.run {
            MastBatchSignalReview(signal.pass, periodDays, epochBtjd, durationHours, status, references, limitations)
        }
    }
}

/** Batch outputs are triage, not independent validation; no catalog result feeds the BLS search. */
class MastBatchSignalReviewer @Inject constructor(
    private val archive: ExoplanetArchiveApi,
    private val exoMast: MastExoApi
) {
    suspend fun review(fits: RealFitsBlsResult): List<MastBatchSignalReview> {
        val tic = fits.ticId.toLongOrNull()?.takeIf { it > 0 } ?: return emptyList()
        if (!fits.headerTicIdVerified) return emptyList()
        val start = fits.cadences.firstOrNull()?.btjd ?: return emptyList()
        val end = fits.cadences.lastOrNull()?.btjd ?: return emptyList()
        if (!start.isFinite() || !end.isFinite() || start >= end) return emptyList()
        val signals = buildList {
            if (fits.hasUsableTransit) {
                val ephemeris = ephemeris(tic, fits.bestPeriodDays, fits.bestEpochBtjd, fits.transitDurationHours)
                if (ephemeris != null) add(BatchSignal(1, ephemeris))
            }
            fits.residualPeaks.forEach { peak ->
                val ephemeris = ephemeris(tic, peak.periodDays, peak.epochBtjd, peak.durationHours)
                if (ephemeris != null) add(BatchSignal(peak.pass, ephemeris))
            }
        }
        if (signals.isEmpty()) return emptyList()

        val events = mutableListOf<BatchCatalogEvent>()
        val problems = mutableListOf<String>()
        val tces = catalogCall {
            HunterExoMast.list(exoMast.getTces(tic.toString()).toString())
        }
        if (tces == null) problems += "Exo.MAST TCE"
        for (tce in tces.orEmpty()) {
            val ephemeris = catalogCall {
                val data = exoMast.getDvInfo(tic.toString(), tce.number.toString(), tce.span)
                require(data.getAsJsonObject("DV Data Header")?.get("SIMDATA")?.asString == "0")
                HunterExoMast.ephemeris(data.toString(), tic, tce)
            }
            if (ephemeris == null) problems += "Exo.MAST ${tce.label}"
            else events += BatchCatalogEvent(ephemeris, HunterExoMast.infoUrl(tic, tce), false)
        }
        val hosts = catalogCall {
            archive.queryConfirmedTable(
                "SELECT pl_name,hostname,tic_id,$NASA_CONFIRMED_TIMING_COLUMNS " +
                    "FROM pscomppars WHERE tic_id='TIC $tic' OR tic_id='$tic'"
            )
        }
        if (hosts == null) problems += "NASA PSCompPars"
        for (host in hosts.orEmpty()) {
            val name = host.plName
            val timing = host.catalogTiming()?.takeIf { it.ephemeris.tic == tic }
            if (timing == null || name.isNullOrBlank()) problems += "NASA PSCompPars • ${name.orEmpty()}"
            else events += BatchCatalogEvent(timing.ephemeris, "NASA PSCompPars • $name", true, timing)
        }
        // The archive TOI table does not supply an explicit epoch time scale.
        // Entries are host annotations and must not be used to identify a specific signal.
        val toi = catalogCall {
            archive.queryToiTable("SELECT tid,toi,tfopwg_disp FROM toi WHERE tid=$tic").also { rows ->
                require(rows.all { it.tid == tic })
            }
        }
        if (toi == null) problems += "NASA TOI"
        else if (toi.isNotEmpty()) problems += toi.map { "NASA TOI ${it.toi} • TIC" }
        return MastBatchReviewPolicy.review(signals, events, problems.distinct(), start, end)
    }

    private fun ephemeris(tic: Long, period: Double?, epoch: Double?, duration: Double?): HunterEphemeris? =
        if (period == null || epoch == null || duration == null) null
        else runCatching { HunterEphemeris(tic, period, epoch, duration) }.getOrNull()

    private suspend fun <T> catalogCall(block: suspend () -> T): T? =
        try {
            withTimeoutOrNull(35_000) { block() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
}
