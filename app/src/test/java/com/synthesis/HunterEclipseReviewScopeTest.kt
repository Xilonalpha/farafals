package com.synthesis

import com.synthesis.service.worker.HunterStatus
import com.synthesis.service.worker.HunterEclipseReviewScope
import org.junit.Assert.*
import org.junit.Test

class HunterEclipseReviewScopeTest {
    @Test fun morphologyWarningWithExistingRepeatUsesBothSourcesWithoutChangingDecision() {
        for (warning in listOf(HunterStatus.Kind.A_ECLIPSE_WARNING,HunterStatus.Kind.B_ECLIPSE_WARNING)) {
            assertEquals(HunterEclipseReviewScope.PHYSICS_AND_SPATIAL_REVIEW_ONLY,
                HunterEclipseReviewScope.select(true,1,warning,true))
            assertEquals(HunterEclipseReviewScope.PHYSICS_ONLY_FIXED_HOLDOUT_NOT_REPEATED,
                HunterEclipseReviewScope.select(true,1,warning,false))
        }
    }

    @Test fun otherRejectionsAndUnsupportedModelScopesDoNotInvokeExtraVetting() {
        for (kind in HunterStatus.Kind.entries.filterNot {
            it == HunterStatus.Kind.A_ECLIPSE_WARNING || it == HunterStatus.Kind.B_ECLIPSE_WARNING
        }) for (repeat in listOf(true,false))
            assertEquals(HunterEclipseReviewScope.NOT_APPLICABLE,
                HunterEclipseReviewScope.select(true,1,kind,repeat))
        assertEquals(HunterEclipseReviewScope.NOT_APPLICABLE,
            HunterEclipseReviewScope.select(false,1,HunterStatus.Kind.B_ECLIPSE_WARNING,true))
        assertEquals(HunterEclipseReviewScope.NOT_APPLICABLE,
            HunterEclipseReviewScope.select(true,2,HunterStatus.Kind.B_ECLIPSE_WARNING,true))
    }
}
