package com.synthesis

import com.synthesis.engine.exoplanet.TransitPlannerFilter
import com.synthesis.engine.exoplanet.transitPlannerArchiveQuery
import org.junit.Assert.*
import org.junit.Test

class TransitPlannerFilterTest {
    @Test fun twilightOptionsRespectSolarAltitudeAndDoNotInferObservations() {
        assertTrue(com.synthesis.engine.exoplanet.TransitTwilight.NAUTICAL.accepts(-12.0))
        assertFalse(com.synthesis.engine.exoplanet.TransitTwilight.NAUTICAL.accepts(-11.999))
        assertTrue(com.synthesis.engine.exoplanet.TransitTwilight.CIVIL.accepts(-8.0))
        assertFalse(com.synthesis.engine.exoplanet.TransitTwilight.ASTRONOMICAL.accepts(-14.0))
        assertFalse(com.synthesis.engine.exoplanet.TransitTwilight.CIVIL.accepts(Double.NaN))
        assertEquals(com.synthesis.engine.exoplanet.TransitTwilight.NAUTICAL, TransitPlannerFilter().twilight)
    }

    @Test fun noInstrumentPreferencesAllowsShortLongAndUnknownMagnitude() {
        val filter = TransitPlannerFilter()
        assertTrue(filter.accepts(.285, .2, 1900.0, null))
        assertTrue(filter.accepts(700.0, 3.0, 900.0, 16.0))
        assertFalse(filter.accepts(.285, 8.0, 1900.0, null))
        assertFalse(filter.accepts(2.0, 1.0, Double.NaN, 10.0))
    }

    @Test fun explicitPreferencesOnlyExcludeTheirOwnRanges() {
        val filter = TransitPlannerFilter(12.8, .3, 15.0, .3, 24.0)
        assertTrue(filter.accepts(1.0, .4, 3000.0, 12.8))
        assertFalse(filter.accepts(.285, .4, 3000.0, 12.8))
        assertFalse(filter.accepts(16.0, .4, 3000.0, 12.8))
        assertFalse(filter.accepts(1.0, .39, 3000.0, 12.8))
        assertFalse(filter.accepts(1.0, .4, 2999.0, 12.8))
        assertFalse(filter.accepts(1.0, .4, 3000.0, null))
        assertThrows(IllegalArgumentException::class.java) {
            TransitPlannerFilter(minPeriodDays = 30.0, maxPeriodDays = 10.0)
        }
    }

    @Test fun keysetQueryDoesNotRestoreCatalogueOrInstrumentCaps() {
        val first = transitPlannerArchiveQuery(null)
        val next = transitPlannerArchiveQuery("Barnard's star b")
        assertTrue(next.contains("and pl_name > 'Barnard''s star b'"))
        assertTrue(first.endsWith("order by pl_name asc"))
        assertFalse(first.contains("top 80"))
        assertFalse(first.contains("sy_vmag <"))
        assertFalse(first.contains("pl_orbper <"))
        assertTrue(first.contains("pl_tranmid_systemref = 'BJD-TDB'"))
        assertTrue(first.contains("pl_tranmid_reflink = pl_orbper_reflink"))
    }
}
