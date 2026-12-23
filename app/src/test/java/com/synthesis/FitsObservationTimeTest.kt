package com.synthesis

import com.synthesis.service.FitsImageParser
import com.synthesis.viewmodel.exoplanet.AdvancedDiscoveryViewModel
import org.junit.Assert.*
import org.junit.Test

class FitsObservationTimeTest {
    @Test fun explicitLocalOffsetEqualsUtcAcrossDateBoundary() {
        val utc = AdvancedDiscoveryViewModel.parseIsoDateObsToJdTt("2024-01-02T03:04:05.125Z",60.0)
        assertNotNull(utc)
        assertEquals(utc!!,AdvancedDiscoveryViewModel.parseIsoDateObsToJdTt("2024-01-02T03:04:05.125 UTC",60.0)!!,0.0)
        assertEquals(utc!!,AdvancedDiscoveryViewModel.parseIsoDateObsToJdTt("2024-01-01T20:04:05.125-0700",60.0)!!,0.0)
        assertEquals(utc,AdvancedDiscoveryViewModel.parseIsoDateObsToJdTt("2024-01-01T20:04:05.125-07:00",60.0)!!,0.0)
        assertEquals(utc,AdvancedDiscoveryViewModel.parseIsoDateObsToJdTt("2024-01-02T08:34:05.125+0530",60.0)!!,0.0)
        assertEquals(utc,AdvancedDiscoveryViewModel.parseIsoDateObsToJdTt("2024-01-02T10:04:05.125+0700",60.0)!!,0.0)
        val newYear = AdvancedDiscoveryViewModel.parseIsoDateObsToJdTt("2024-01-01T04:30:00Z",60.0)!!
        assertEquals(newYear,AdvancedDiscoveryViewModel.parseIsoDateObsToJdTt("2023-12-31T21:30:00-0700",60.0)!!,0.0)
        val nextMonth = AdvancedDiscoveryViewModel.parseIsoDateObsToJdTt("2024-03-01T03:00:00Z",60.0)!!
        assertEquals(nextMonth,AdvancedDiscoveryViewModel.parseIsoDateObsToJdTt("2024-02-29T20:00:00-0700",60.0)!!,0.0)
    }

    @Test fun historicalOffsetAndLeapSecondUseContinuousTt() {
        fun jd(date:String,exp:Double=0.0) = AdvancedDiscoveryViewModel.parseIsoDateObsToJdTt(date,exp)!!
        assertEquals(2460310.5+(60+69.184)/86400, jd("2024-01-01T00:00:00Z",120.0),1e-9)
        assertEquals(2454832.5+66.184/86400,jd("2009-01-01T00:00:00Z"),1e-9)
        assertEquals(2456109.5+67.184/86400,jd("2012-07-01T00:00:00Z"),1e-9)
        val before=jd("2016-12-31T23:59:59Z")
        val leap=jd("2016-12-31T23:59:60Z")
        val after=jd("2017-01-01T00:00:00Z")
        assertEquals(1.0,(leap-before)*86400,0.0001)
        assertEquals(1.0,(after-leap)*86400,0.0001)
        assertEquals(after,jd("2016-12-31T23:59:59Z",4.0),1e-9)
    }

    @Test fun invalidCalendarAndUnsupportedTimeRemainUnknown() {
        val parse=AdvancedDiscoveryViewModel.Companion
        for (invalid in listOf("2024-02-30T00:00:00Z","2024-01-01", "2024-01-01T00:00:60Z",
            "2024-01-01T00:00:00-0000","2024-01-01T00:00:00+2960","2027-07-01T00:00:00Z"))
            assertNull(invalid,parse.parseIsoDateObsToJdTt(invalid,60.0))
        assertNull(parse.parseIsoDateObsToJdTt("2024-01-01T00:00:00Z",Double.NaN))
        assertNull(parse.parseIsoDateObsToJdTt("2024-01-01T00:00:00",60.0,"TDB"))
        assertNull(parse.parseIsoDateObsToJdTt("2024-01-01T00:00:00Z",60.0,"TT"))
    }

    @Test fun imageHeaderPropagatesDeclaredTimeSystem() {
        val cards=listOf("SIMPLE  =                    T","BITPIX  =                   16","NAXIS   =                    2",
            "NAXIS1  =                    1","NAXIS2  =                    1","DATE-OBS= '2024-01-01T00:00:00'",
            "TIMESYS = 'TT'","EXPTIME =                   60","END")
        val header=cards.joinToString(""){it.padEnd(80)}.padEnd(2880).toByteArray(Charsets.US_ASCII)
        val meta=FitsImageParser().parseFitsHeader(header+ByteArray(2880))
        assertEquals("TT",meta.timeSystem)
        assertEquals(2460310.5+30.0/86400,
            AdvancedDiscoveryViewModel.parseIsoDateObsToJdTt(meta.dateObs,meta.expTimeSeconds,meta.timeSystem)!!,1e-9)
    }

    @Test fun numericMjdAndJdObserveStartExactlyOnceAndConflictsStayUnknown() {
        val parse=AdvancedDiscoveryViewModel.Companion
        val base=com.synthesis.service.FitsMetadata(expTimeSeconds=60.0,timeSystem="UTC")
        val expected=2460310.5+(30+69.184)/86400
        assertEquals(expected,parse.parseFitsMidExposureJdTt(base.copy(mjdObsText="60310.000000"))!!,1e-9)
        assertEquals(expected,parse.parseFitsMidExposureJdTt(base.copy(jdObsText="2460310.500000"))!!,1e-9)
        assertEquals(expected,parse.parseFitsMidExposureJdTt(base.copy(dateObs="2023-12-31T17:00:00-0700",mjdObsText="60310.000"))!!,1e-9)
        assertNull(parse.parseFitsMidExposureJdTt(base.copy(dateObs="2024-01-01T00:00:00Z",mjdObsText="60310.500")))
        assertNull(parse.parseFitsMidExposureJdTt(base.copy(jdText="2460310.500000")))
        assertNull(parse.parseFitsMidExposureJdTt(base.copy(bjdTdbText="2460310.500000",timeSystem="TDB")))
        assertNull(parse.parseFitsMidExposureJdTt(base.copy(mjdObsText="60310.000000",timeReferencePosition="BARYCENTER")))
        assertNull(parse.parseFitsMidExposureJdTt(base.copy(mjdObsText="57753.5"))) // UTC leap day, no numeric convention
        assertEquals(2460310.5+30.0/86400,parse.parseFitsMidExposureJdTt(base.copy(mjdObsText="60310.0",timeSystem="TT"))!!,1e-9)
    }
    @Test fun conflictingClockCardsDoNotInvalidatePixelDataOrProduceEpoch() {
        val cards=listOf("SIMPLE  =                    T","BITPIX  =                   16","NAXIS   =                    2",
            "NAXIS1  =                    1","NAXIS2  =                    1","DATE-OBS= '2024-01-01T00:00:00'",
            "TIMESYS = 'TT'","TIMESYS = 'UTC'","EXPTIME =                   60","END")
        val bytes=cards.joinToString(""){it.padEnd(80)}.padEnd(2880).toByteArray(Charsets.US_ASCII)+ByteArray(2880)
        val image=FitsImageParser().parseFitsImage(bytes)
        assertEquals(1,image.pixels.size)
        assertTrue(image.metadata.timeMetadataConflict)
        assertNull(AdvancedDiscoveryViewModel.parseFitsMidExposureJdTt(image.metadata))
    }
}
