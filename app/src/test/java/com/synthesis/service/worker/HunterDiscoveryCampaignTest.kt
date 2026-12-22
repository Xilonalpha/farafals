package com.synthesis.service.worker

import org.junit.Assert.*
import org.junit.Test

class HunterDiscoveryCampaignTest {
    private fun archive(tic: Long) =
        requireNotNull(javaClass.getResource("/hunter/ctoi/$tic.pipe")).readText()

    @Test fun noRecordedHostsRequireSuccessfulLookups() {
        val noEvents = HunterCatalogueMembership(0,0,0,0)
        val unrecorded = HunterDiscoveryCampaign.NO_RECORDED_EVENTS
        assertEquals(CampaignEligibility.ELIGIBLE,unrecorded.eligibility(noEvents))
        assertEquals(CampaignEligibility.CATALOG_INCOMPLETE,unrecorded.eligibility(noEvents.copy(ctoi=null)))
        assertEquals(CampaignEligibility.OUT_OF_SCOPE,unrecorded.eligibility(noEvents.copy(ctoi=1)))
        assertEquals(CampaignEligibility.OUT_OF_SCOPE,unrecorded.eligibility(noEvents.copy(tce=1,ctoi=null)))
        assertEquals(CampaignEligibility.ELIGIBLE,
            HunterDiscoveryCampaign.KNOWN_HOST_RESIDUALS.eligibility(noEvents.copy(confirmed=1,ctoi=null)))
        assertEquals(CampaignEligibility.OUT_OF_SCOPE,HunterDiscoveryCampaign.KNOWN_HOST_RESIDUALS.eligibility(noEvents))
        assertEquals("legacy_physical_depth_v1_", HunterDiscoveryCampaign.INDEX_ROSTER.checkpoint("legacy_"))
        assertEquals(4,HunterDiscoveryCampaign.entries.map { it.checkpoint("legacy_") }.distinct().size)
        assertEquals("legacy_campaign_SINGLE_DIP_REVIEW_", HunterDiscoveryCampaign.SINGLE_DIP_REVIEW.checkpoint("legacy_"))
        for (c in listOf(HunterDiscoveryCampaign.NO_RECORDED_EVENTS,HunterDiscoveryCampaign.KNOWN_HOST_RESIDUALS)) {
            assertNotEquals("legacy_campaign_${c.name}_",c.checkpoint("legacy_"))
            assertNotEquals("legacy_campaign_${c.name}_native_review_v2_",c.checkpoint("legacy_"))
            assertNotEquals("legacy_campaign_${c.name}_native_review_v3_",c.checkpoint("legacy_"))
            assertTrue(c.checkpoint("legacy_").endsWith("_native_review_v4_"))
        }
    }

    @Test fun archivedCommunitySingleEventDoesNotBecomeAZeroPeriod() {
        val tic=110996418L
        val row = HunterCtoi.parse(archive(tic),tic).single()
        assertEquals("110996418.01",row.id)
        assertNull(row.periodDays)
        assertEquals(2458580.65,row.epochBjd!!,1e-8)
        assertEquals(3.6,row.durationHours!!,1e-8)
        assertTrue(HunterCtoi.parse(archive(25760513),25760513).isEmpty())
        assertThrows(IllegalArgumentException::class.java) { HunterCtoi.parse(archive(tic),25760513) }
        assertThrows(IllegalArgumentException::class.java) { HunterCtoi.parse("<html>Unavailable</html>",tic) }
    }

    @Test fun knownHostCannotSubstituteForSignalIdentity() {
        fun result(p: Boolean = false,t: Boolean = false,h: Boolean = false,host: Boolean = false,
                   unresolved: Boolean = false, checked: Boolean = true) =
            assessHunterSignal(p,t,h,host,unresolved,checked)
        assertEquals(HunterSignalAssessment.EXACT_CONFIRMED_RECOVERY,result(p=true,checked=false))
        assertEquals(HunterSignalAssessment.EXACT_UNCONFIRMED_TCE_RECOVERY,result(t=true))
        assertEquals(HunterSignalAssessment.HARMONIC_REVIEW,result(h=true,host=true))
        assertEquals(HunterSignalAssessment.HOST_EVENT_NOT_COMPARABLE,result(host=true,unresolved=true))
        assertEquals(HunterSignalAssessment.ADDITIONAL_SIGNAL_REVIEW,result(host=true))
        assertEquals(HunterSignalAssessment.INCOMPLETE_CHECKS,result(checked=false))
        assertEquals(HunterSignalAssessment.UNMATCHED_IN_CHECKED_SOURCES,result())
    }
}
