package com.synthesis

import com.synthesis.engine.exoplanet.PublishedKepler9Timing
import org.junit.Assert.*
import org.junit.Test

class PublishedKepler9TimingTest {
    private fun official() = checkNotNull(
        javaClass.getResourceAsStream("/kepler9-cds-vizier-table3.tsv")
    ).bufferedReader(Charsets.UTF_8).use { it.readText() }

    @Test fun liveCatalogReplayMatchesIndependentWeightedSolution() {
        val rows=PublishedKepler9Timing.parse(official())
        val result=PublishedKepler9Timing.fit(rows)
        assertEquals(71, rows.size)
        assertEquals(64, result.rows.size)
        assertEquals(19.246092388900173, result.periodDays, 1e-10)
        assertEquals(372.6572037245996, result.rmsMinutes, 1e-8)
        assertEquals(-615.9372272924884, result.rows.minOf { it.ocMinutes }, 1e-8)
        assertEquals(567.5212533088614, result.rows.maxOf { it.ocMinutes }, 1e-8)
        assertTrue(result.rows.all { it.timing.usable })
        assertEquals(65,result.csv().trimEnd().lines().size)
        assertTrue(result.csv().contains("BJD_TDB,2454900"))
        assertTrue(result.csv().contains("published_observed_timing_error_minutes"))
    }

    @Test fun emptyOrUnexpectedUnitCannotBeTreatedAsPublishedTiming() {
        assertThrows(IllegalArgumentException::class.java) { PublishedKepler9Timing.parse("<html>not a data file</html>") }
        val invalid=official().replaceFirst("\td\tmin\tmin", "\ts\tmin\tmin")
        assertThrows(IllegalArgumentException::class.java) { PublishedKepler9Timing.parse(invalid) }
    }
    @Test fun formalCovarianceMatchesIndependentUncenteredWhitenedLeastSquares() {
        val result = PublishedKepler9Timing.fit(PublishedKepler9Timing.parse(official()))
        val covariance = result.formalCovariance
        assertEquals(37.1014799154334,result.centerEpoch,1e-12)
        assertEquals(791.5623540132401,result.centralDays,1e-10)
        assertEquals(7.50768787238132e-9,covariance.centralTimeVarianceDaysSquared,1e-20)
        assertEquals(1.6005151682838407e-11,covariance.periodVarianceDaysSquared,1e-23)
        assertEquals(0.0,covariance.centralTimePeriodCovarianceDaysSquared,0.0)
        assertEquals(2.9539096256518027e-8,covariance.timeVarianceAtEpochDaysSquared(0.0),1e-20)
        assertEquals(-5.938148137042943e-10,covariance.timePeriodCovarianceAtEpochDaysSquared(0.0),1e-21)
        assertEquals(8897796.605841158,result.weightedResidualSquareSum,1e-5)
        assertEquals(62,result.residualDegreesOfFreedom)
        assertTrue(result.weightedResidualSquarePerDof > 100_000)

        val csv = result.copy(sourceDigest="f".repeat(64),sourceRetrievedUtc="2026-12-21T18:00:00Z").csv().trim().lines()
        val columns = csv.first().split(',')
        for (row in csv.drop(1)) {
            val values = row.split(',')
            assertEquals(columns.size,values.size)
            val named = columns.zip(values).toMap()
            assertEquals("published_diagonal_errors_fixed_linear_model_no_ttv_uncertainty",named["formal_covariance_model"])
            assertEquals("f".repeat(64),named["source_body_sha256"])
            assertEquals("2026-12-21T18:00:00Z",named["retrieved_utc"])
            assertNotNull(named["published_observed_timing_error_minutes"]?.toDoubleOrNull())
            assertNotNull(named["formal_model_mean_timing_se_minutes"]?.toDoubleOrNull())
            assertFalse(columns.any { it.contains("residual_timing_error") })
        }
    }

    @Test fun publishedErrorRescalingChangesFormalCovarianceButNotTheResiduals() {
        val rows=PublishedKepler9Timing.parse(official())
        val original=PublishedKepler9Timing.fit(rows)
        val rescaled=PublishedKepler9Timing.fit(rows.map { row ->
            row.copy(timingErrorMinutes=row.timingErrorMinutes?.times(5.0))
        })
        assertEquals(original.periodDays,rescaled.periodDays,1e-12)
        assertEquals(original.rmsMinutes,rescaled.rmsMinutes,1e-9)
        assertEquals(original.formalCovariance.periodStandardErrorDays*5,rescaled.formalCovariance.periodStandardErrorDays,1e-15)
        assertEquals(original.formalCovariance.centralTimeStandardErrorDays*5,rescaled.formalCovariance.centralTimeStandardErrorDays,1e-15)
        assertEquals(original.weightedResidualSquareSum/25,rescaled.weightedResidualSquareSum,1e-5)
    }

    @Test fun missingOrZeroPublishedErrorsAreNotImputed() {
        val lines=official().lines()
        val line=lines.first { it.split('\t').let { f -> f.size==15 && f[1].trim()=="377.01" && f[6].isBlank() &&
            f[13].trim()=="0" && f[14].trim()=="0" && f[5].trim().toDouble()>0.0 } }
        val fields=line.split('\t').toMutableList()
        val epoch=fields[2].trim().toInt()
        for (value in listOf(" ", "0")) {
            fields[5]=value
            val rows=PublishedKepler9Timing.parse(official().replaceFirst(line,fields.joinToString("\t")))
            val row=rows.single { it.epoch==epoch }
            assertFalse(row.usable)
            assertEquals(if (value.isBlank()) null else 0.0,row.timingErrorMinutes)
            assertEquals(63,PublishedKepler9Timing.fit(rows).rows.size)
        }
    }

}