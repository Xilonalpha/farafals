package com.synthesis.engine.exoplanet

import kotlin.math.sqrt

internal data class PublishedTransitTiming(
    val epoch: Int, val catalogExpectedDays: Double, val catalogOcMinutes: Double,
    val timingErrorMinutes: Double?, val fallbackError: Boolean,
    val outlierCode: Int, val overlapping: Boolean
) {
    val observedDays get() = catalogExpectedDays + catalogOcMinutes / 1440.0
    val usable get() = !fallbackError && outlierCode == 0 && !overlapping &&
        timingErrorMinutes?.let { it.isFinite() && it > 0.0 } == true && observedDays.isFinite()
}

internal data class PublishedTimingResidual(
    val timing: PublishedTransitTiming, val calculatedDays: Double, val ocMinutes: Double
)

/**
 * Formal covariance of fitted (T at centerEpoch, P), conditional on treating
 * the supplied timing-error magnitudes as independent known standard deviations.
 * No residual-noise scaling or TTV/forecast uncertainty is included.
 */
internal data class DiagonalTimingCovariance(
    val centralTimeVarianceDaysSquared: Double,
    val periodVarianceDaysSquared: Double,
    val centerEpoch: Double
) {
    val centralTimePeriodCovarianceDaysSquared get() = 0.0 // weighted centering
    val centralTimeStandardErrorDays get() = sqrt(centralTimeVarianceDaysSquared)
    val periodStandardErrorDays get() = sqrt(periodVarianceDaysSquared)

    fun timeVarianceAtEpochDaysSquared(epoch: Double): Double =
        centralTimeVarianceDaysSquared + (epoch - centerEpoch) * (epoch - centerEpoch) * periodVarianceDaysSquared

    fun timePeriodCovarianceAtEpochDaysSquared(epoch: Double): Double =
        (epoch - centerEpoch) * periodVarianceDaysSquared
}

internal data class PublishedTimingFit(
    val rows: List<PublishedTimingResidual>, val sourceRowCount: Int,
    val periodDays: Double, val centerEpoch: Double, val centralDays: Double,
    val formalCovariance: DiagonalTimingCovariance, val weightedResidualSquareSum: Double,
    val sourceDigest: String? = null, val sourceRetrievedUtc: String? = null
) {
    val rmsMinutes get() = sqrt(rows.sumOf { it.ocMinutes * it.ocMinutes } / rows.size)
    val residualDegreesOfFreedom get() = rows.size - 2
    val weightedResidualSquarePerDof get() = weightedResidualSquareSum / residualDegreesOfFreedom

    fun csv(): String = buildString {
        appendLine("target,source_doi,timescale,offset_days,epoch,observed_offset_days,calculated_offset_days,observed_minus_calculated_minutes,published_observed_timing_error_minutes,fit_period_days,time_model,source_url,source_body_sha256,retrieved_utc," +
            "formal_covariance_model,fit_center_epoch,fit_time_at_center_offset_days," +
            "formal_period_se_days,formal_time_at_center_se_days,formal_center_time_period_cov_days_squared," +
            "formal_time_at_epoch0_se_days,formal_epoch0_time_period_cov_days_squared," +
            "formal_model_mean_timing_se_minutes,weighted_residual_sq_sum,residual_dof")
        for (r in rows) appendLine(listOf("Kepler-9 b","10.26093/cds/vizier.22250009","BJD_TDB","2454900",
            r.timing.epoch,r.timing.observedDays,r.calculatedDays,r.ocMinutes,r.timing.timingErrorMinutes,
            periodDays,"weighted_linear_ephemeris_clean_subset",PublishedKepler9Timing.endpoint,sourceDigest.orEmpty(),sourceRetrievedUtc.orEmpty(),
            "published_diagonal_errors_fixed_linear_model_no_ttv_uncertainty",
            centerEpoch,centralDays,formalCovariance.periodStandardErrorDays,formalCovariance.centralTimeStandardErrorDays,
            formalCovariance.centralTimePeriodCovarianceDaysSquared,sqrt(formalCovariance.timeVarianceAtEpochDaysSquared(0.0)),
            formalCovariance.timePeriodCovarianceAtEpochDaysSquared(0.0),
            1440.0*sqrt(formalCovariance.timeVarianceAtEpochDaysSquared(r.timing.epoch.toDouble())),
            weightedResidualSquareSum,residualDegreesOfFreedom).joinToString(","))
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
        require(header >= 0 && header + 2 < lines.size)
        val units = lines[header + 1].split('\t').map(String::trim)
        require(units.slice(3..5) == listOf("d", "min", "min"))
        val all = lines.drop(header + 3).filter { it.isNotBlank() && !it.startsWith('#') }.map { line ->
            val t=line.split('\t').map(String::trim)
            require(t.size == 15 && t[1] == "377.01" && t[6] in listOf("", "*") && t[14] in listOf("0","1"))
            val n=t[2].toInt()
            val expected=t[3].toDouble()
            val oc=t[4].toDouble()
            val error=t[5].takeIf(String::isNotEmpty)?.toDouble()
            val out=t[13].toInt()
            require(n >= 0 && expected.isFinite() && oc.isFinite() && (error == null || error.isFinite() && error >= 0.0) && out in 0..63)
            PublishedTransitTiming(n,expected,oc,error,t[6]=="*",out,t[14]=="1")
        }.sortedBy { it.epoch }
        require(all.size == 71 && all.map { it.epoch }.distinct().size == all.size)
        return all
    }

    fun fit(timings: List<PublishedTransitTiming>): PublishedTimingFit {
        val x=timings.filter { it.usable }
        require(x.size >= 3 && x.map { it.epoch }.distinct().size == x.size)
        val errorScale = x.minOf { requireNotNull(it.timingErrorMinutes) }
        fun weight(i: PublishedTransitTiming): Double {
            val relativeError = errorScale / requireNotNull(i.timingErrorMinutes)
            return (relativeError * relativeError).also { require(it.isFinite() && it > 0.0) }
        }
        val sumWeight=x.sumOf(::weight)
        val n0=x.sumOf { weight(it)*it.epoch }/sumWeight
        val anchor = x.first().observedDays
        val centerOffset = x.sumOf { weight(it)*(it.observedDays-anchor) }/sumWeight
        val t0 = anchor+centerOffset
        val denom=x.sumOf { val dn=it.epoch-n0; weight(it)*dn*dn }
        val period=x.sumOf { weight(it)*(it.epoch-n0)*((it.observedDays-anchor)-centerOffset) }/denom
        require(period.isFinite() && period > 0 && t0.isFinite() && denom.isFinite() && denom > 0.0)
        val varianceScaleDays = (errorScale/1440.0).let { it*it }
        val covariance = DiagonalTimingCovariance(varianceScaleDays/sumWeight,varianceScaleDays/denom,n0)
        require(covariance.centralTimeVarianceDaysSquared.isFinite() && covariance.centralTimeVarianceDaysSquared > 0.0 &&
            covariance.periodVarianceDaysSquared.isFinite() && covariance.periodVarianceDaysSquared > 0.0)
        val residuals = x.map {
            val calcOffset = centerOffset+period*(it.epoch-n0)
            PublishedTimingResidual(it,anchor+calcOffset,((it.observedDays-anchor)-calcOffset)*1440.0)
        }
        val statistic = residuals.sumOf {
            val z = it.ocMinutes/requireNotNull(it.timing.timingErrorMinutes)
            z*z
        }
        require(statistic.isFinite())
        return PublishedTimingFit(residuals,timings.size,period,n0,t0,covariance,statistic)
    }
}
