package com.synthesis.engine.exoplanet

import kotlin.math.sqrt

internal data class PublishedTransitTiming(
    val epoch: Int, val catalogExpectedDays: Double, val catalogOcMinutes: Double,
    val timingErrorMinutes: Double, val fallbackError: Boolean,
    val outlierCode: Int, val overlapping: Boolean
) {
    val observedDays get() = catalogExpectedDays + catalogOcMinutes / 1440.0
    val usable get() = !fallbackError && outlierCode == 0 && !overlapping && timingErrorMinutes > 0
}

internal data class PublishedTimingResidual(
    val timing: PublishedTransitTiming, val calculatedDays: Double, val ocMinutes: Double
)

internal data class PublishedTimingFit(
    val rows: List<PublishedTimingResidual>, val sourceRowCount: Int,
    val periodDays: Double, val centerEpoch: Double, val centralDays: Double,
    val sourceDigest: String? = null, val sourceRetrievedUtc: String? = null
) {
    val rmsMinutes get() = sqrt(rows.sumOf { it.ocMinutes * it.ocMinutes } / rows.size)

    fun csv(): String = buildString {
        appendLine("target,source_doi,timescale,offset_days,epoch,observed_offset_days,calculated_offset_days,observed_minus_calculated_minutes,published_observed_timing_error_minutes,fit_period_days,time_model,source_url,source_body_sha256,retrieved_utc")
        for (r in rows) appendLine(listOf("Kepler-9 b","10.26093/cds/vizier.22250009","BJD_TDB","2454900",
            r.timing.epoch,r.timing.observedDays,r.calculatedDays,r.ocMinutes,r.timing.timingErrorMinutes,
            periodDays,"weighted_linear_ephemeris_clean_subset",PublishedKepler9Timing.endpoint,sourceDigest.orEmpty(),sourceRetrievedUtc.orEmpty()).joinToString(","))
    }
}

internal object PublishedKepler9Timing {
    const val endpoint = "https://vizier.cfa.harvard.edu/viz-bin/asu-tsv?-source=J%2FApJS%2F225%2F9%2Ftable3&KOI=377.01&-out.max=unlimited&-out.all"
    private const val expectedHeader = "recno\tKOI\tN\ttn\tO-C\te_O-C\tf_O-C\tTDV\te_TDV\tf_TDV\tTPV\te_TPV\tf_TPV\tOut\tOver"

    fun parse(text: String): List<PublishedTransitTiming> {
        require(text.length in 1..131072)
        val lines = text.lineSequence().toList()
        require(lines.any { it.startsWith("#Name: J/ApJS/225/9/table3") })
        val header = lines.indexOf(expectedHeader)
        require(header >= 0)
        val units = lines[header + 1].split('\t').map(String::trim)
        require(units.slice(3..5) == listOf("d", "min", "min"))
        val all = lines.drop(header + 3).filter { it.isNotBlank() && !it.startsWith('#') }.map { line ->
            val t=line.split('\t').map(String::trim)
            require(t.size == 15 && t[1] == "377.01" && t[6] in listOf("", "*") && t[14] in listOf("0","1"))
            val n=t[2].toInt()
            val expected=t[3].toDouble()
            val oc=t[4].toDouble()
            val error=t[5].toDouble()
            val out=t[13].toInt()
            require(n >= 0 && expected.isFinite() && oc.isFinite() && error.isFinite() && error >= 0 && out in 0..63)
            PublishedTransitTiming(n,expected,oc,error,t[6]=="*",out,t[14]=="1")
        }.sortedBy { it.epoch }
        require(all.size == 71 && all.map { it.epoch }.distinct().size == all.size)
        return all
    }

    fun fit(timings: List<PublishedTransitTiming>): PublishedTimingFit {
        val x=timings.filter { it.usable }
        require(x.size >= 3 && x.map { it.epoch }.distinct().size == x.size)
        fun weight(i: PublishedTransitTiming)=1.0/(i.timingErrorMinutes*i.timingErrorMinutes)
        val sumWeight=x.sumOf(::weight)
        val n0=x.sumOf { weight(it)*it.epoch }/sumWeight
        val t0=x.sumOf { weight(it)*it.observedDays }/sumWeight
        val denom=x.sumOf { val dn=it.epoch-n0; weight(it)*dn*dn }
        val period=x.sumOf { weight(it)*(it.epoch-n0)*(it.observedDays-t0) }/denom
        require(period.isFinite() && period > 0)
        return PublishedTimingFit(x.map {
            val calc=t0+period*(it.epoch-n0)
            PublishedTimingResidual(it,calc,(it.observedDays-calc)*1440.0)
        },timings.size,period,n0,t0)
    }
}
