package com.synthesis.service.worker

import org.junit.Assert.*
import org.junit.Test

class HunterCandidateHostCampaignPolicyTest {
    @Test fun experimentalCandidateHostIsSeparateAndRequiresAdjudicatedMembership() {
        val c = HunterDiscoveryCampaign.UNCONFIRMED_HOST_RESIDUALS_RESEARCH
        assertTrue(c.researchOnly)
        assertFalse(c in HunterDiscoveryCampaign.operationalEntries)
        assertEquals(4, HunterDiscoveryCampaign.operationalEntries.size)
        assertEquals(5, HunterDiscoveryCampaign.entries.map { it.checkpoint("legacy_") }.distinct().size)
        assertEquals(c, HunterDiscoveryCampaign.fromStored(c.name))
        val empty = HunterCatalogueMembership(0,0,0,0,candidateToi=0,candidateCtoi=0)
        val toi = empty.copy(toi=1,candidateToi=1)
        val ctoi = empty.copy(ctoi=1,candidateCtoi=1)
        assertEquals(CampaignEligibility.ELIGIBLE,c.eligibility(toi))
        assertEquals(CampaignEligibility.ELIGIBLE,c.eligibility(ctoi))
        assertEquals(CampaignEligibility.OUT_OF_SCOPE,c.eligibility(empty))
        assertEquals(CampaignEligibility.CATALOG_INCOMPLETE,c.eligibility(toi.copy(candidateToi=null)))
        assertEquals(CampaignEligibility.CATALOG_INCOMPLETE,c.eligibility(ctoi.copy(candidateCtoi=null)))
        assertEquals(CampaignEligibility.CATALOG_INCOMPLETE,c.eligibility(toi.copy(ctoi=null,candidateCtoi=null)))
        assertEquals(CampaignEligibility.OUT_OF_SCOPE,c.eligibility(toi.copy(confirmed=1)))
        assertEquals(CampaignEligibility.OUT_OF_SCOPE,c.eligibility(toi.copy(knownCandidateHostLabels=1)))
        assertEquals(CampaignEligibility.OUT_OF_SCOPE,HunterDiscoveryCampaign.NO_RECORDED_EVENTS.eligibility(ctoi))
        assertEquals(CampaignEligibility.OUT_OF_SCOPE,HunterDiscoveryCampaign.KNOWN_HOST_RESIDUALS.eligibility(toi))
        assertEquals(CampaignEligibility.ELIGIBLE,HunterDiscoveryCampaign.KNOWN_HOST_RESIDUALS.eligibility(toi.copy(confirmed=1)))
    }
}
