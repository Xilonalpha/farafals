package com.synthesis.service.worker

import com.synthesis.data.remote.dto.TessObjectOfInterestDto
import com.google.gson.Gson
import org.junit.Assert.*
import org.junit.Test

class HunterCandidateCatalogueMetadataTest {
    private val tic = 42L
    private val header = listOf("TIC ID", "CTOI", "Promoted to TOI", "Discovery Data Source",
        "User Disposition", "TFOPWG Disposition", "Transit Epoch (BJD)", "Transit Epoch (BJD) err",
        "Period (days)", "Period (days) Error", "Duration (hrs)", "Duration (hrs) Error", "Depth ppm", "Depth ppm Error")

    private fun row(id: String = "42.01", promotion: String = "", discovery: String = "TESS",
                    user: String = "PC", wg: String = "", epoch: String = "2459000.5",
                    period: String = "5.5", duration: String = "2.5", pError: String = "0.001") =
        listOf("42", id, promotion, discovery, user, wg, epoch, "0.02", period, pError, duration, "0.3", "100", "9").joinToString("|")

    private fun table(vararg rows: String) = header.joinToString("|") + "\n" + rows.joinToString("\n")
    private fun parse(r: String) = HunterCtoi.parseExperimental(table(r), tic).single()

    @Test fun explicitCommunityCandidateIsImportedButCanNeverMaskOrMatchFromBjdLabel() {
        val x = parse(row())
        assertEquals(true, x.isUnconfirmedCandidate)
        assertFalse(x.isKnownOrConfirmed)
        assertNull(x.promotedToi)
        val a = x.candidateCatalogueAnnotation(tic)
        assertEquals(HunterCandidateCatalogueSource.EXOFOP_CTOI, a.source)
        assertEquals(HunterCatalogueAliasStatus.NOT_REPORTED, a.aliasStatus)
        assertEquals("BJD_UNSPECIFIED_TIME_SCALE", a.timing.epochBasis)
        assertEquals(2459000.5, a.timing.epochBjd.value!!, 0.0)
        assertEquals(0.02, a.timing.epochBjd.reportedSingleError!!, 0.0)
        assertEquals(0.001, a.timing.periodDays.reportedSingleError!!, 0.0)
        assertEquals(0.3, a.timing.durationHours.reportedSingleError!!, 0.0)
        assertEquals(9.0, a.timing.depthPpm.reportedSingleError!!, 0.0)
        assertFalse(a.timing.canMask)
        assertFalse(a.timing.canSupportExactOrbitalAssociation)
        assertEquals("IMPORTED_CATALOGUE_ANNOTATION_NOT_A_HUNTER_DETECTION", a.toJson().getString("classification"))
        assertFalse(a.toJson().getJSONObject("timing").getBoolean("canMask"))
    }

    @Test fun unpromotedCommunityPcMayLackWorkingGroupReviewButMissingLabelsAreNotPc() {
        assertEquals(true, parse(row()).isUnconfirmedCandidate)
        assertNull(parse(row(user = "")).isUnconfirmedCandidate)
        assertNull(parse(row(discovery = "")).isUnconfirmedCandidate)
        assertEquals(false, parse(row(discovery = "HARPS")).isUnconfirmedCandidate)
        assertEquals(false, parse(row(user = "FP")).isUnconfirmedCandidate)
        assertEquals(false, parse(row(wg = "FP")).isUnconfirmedCandidate)
        assertNull(parse(row(wg = "PC", user = "FP")).isUnconfirmedCandidate)
        assertEquals(false, parse(row(wg = "CP")).isUnconfirmedCandidate)
        assertTrue(parse(row(wg = "CP")).isKnownOrConfirmed)
        assertTrue(parse(row(wg = "KP")).isKnownOrConfirmed)
        assertNull(parse(row(wg = "UNRECOGNIZED")).isUnconfirmedCandidate)
    }

    @Test fun promotedAliasRetainsExactDecimalIdentifierAndRequiresCatalogueReconciliation() {
        val missingReview = parse(row(promotion = "TOI 1234.10"))
        assertEquals("1234.10", missingReview.promotedToi)
        assertNull(missingReview.isUnconfirmedCandidate)
        assertEquals(HunterCatalogueAliasStatus.REPORTED_LABEL_ONLY, missingReview.candidateCatalogueAnnotation(tic).aliasStatus)
        assertEquals(true, parse(row(promotion = "1234.10", wg = "APC")).isUnconfirmedCandidate)
        assertFalse(parse(row(promotion = "1234.10", wg = "APC")).timingAnnotation!!.canSupportExactOrbitalAssociation)
        assertThrows(IllegalArgumentException::class.java) { parse(row(promotion = "1234.1")) }
    }

    @Test fun missingOrNonfiniteNumericsRemainUnknownNotZeroAndDoNotPreventBlindTargetSelection() {
        val x = parse(row(epoch = "", period = "0", duration = "NaN", pError = "-1"))
        assertEquals(true, x.isUnconfirmedCandidate)
        assertNull(x.epochBjd)
        assertNull(x.periodDays)
        assertNull(x.durationHours)
        assertNull(x.timingAnnotation!!.periodDays.reportedSingleError)
        assertTrue(x.timingAnnotation!!.toJson().getJSONObject("periodDays").isNull("value"))
        assertFalse(x.timingAnnotation!!.canMask)
    }

    @Test fun failClosedOnDuplicateMisboundOrAmbiguousRowsAndKeepLegacyMetadataUnchanged() {
        assertThrows(IllegalArgumentException::class.java) {
            HunterCtoi.parseExperimental(table(row(),row(wg = "PC")),tic)
        }
        assertThrows(IllegalArgumentException::class.java) { HunterCtoi.parseExperimental(table(row()),987L) }
        assertThrows(IllegalArgumentException::class.java) { HunterCtoi.parseExperimental(table(row()+"|extra"),tic) }
        assertThrows(IllegalArgumentException::class.java) {
            HunterCtoi.parseExperimental(table(row()).replace("Transit Epoch (BJD) err","Period (days) Error"),tic)
        }
        val legacy = HunterCtoi.parse(table(row()),tic).single()
        assertEquals(5.5,legacy.periodDays!!,0.0)
        assertNull(legacy.isUnconfirmedCandidate)
        assertNull(legacy.timingAnnotation)
        assertTrue(HunterCtoi.parseExperimental(header.joinToString("|"),tic).isEmpty())
    }

    @Test fun nasaToiAliasIsOnlyAnInstitutionalLabelAndSignedUncertaintiesArePreserved() {
        val dto = Gson().fromJson("""{"tid":42,"toi":1234.10,"ctoi_alias":42.01,"tfopwg_disp":"PC",
            "pl_orbper":5.5,"pl_orbpererr1":0.001,"pl_orbpererr2":-0.002,"pl_orbperlim":0,
            "pl_tranmid":2459000.5,"pl_tranmiderr1":0.02,"pl_tranmiderr2":-0.03,"pl_tranmidlim":1,
            "pl_trandurh":2.5,"pl_trandurherr1":0.3,"pl_trandurherr2":-0.4,"pl_trandurhlim":0,
            "pl_trandep":100,"pl_trandeperr1":9,"pl_trandeperr2":-10,"pl_trandeplim":0}""",
            TessObjectOfInterestDto::class.java)
        val a = dto.candidateCatalogueAnnotation(tic)!!
        assertEquals("1234.10", a.eventId)
        assertEquals("42.01", a.relatedEventId)
        assertEquals(HunterCatalogueAliasStatus.REPORTED_LABEL_ONLY, a.aliasStatus)
        assertEquals(true, a.isUnconfirmedCandidate)
        assertEquals(1, a.timing.epochBjd.limitFlag)
        assertEquals(-0.002, a.timing.periodDays.reportedMinusError!!, 0.0)
        assertEquals(-0.4, a.timing.durationHours.reportedMinusError!!, 0.0)
        assertEquals(-10.0, a.timing.depthPpm.reportedMinusError!!, 0.0)
        assertFalse(a.timing.canMask)
        assertFalse(a.timing.canSupportExactOrbitalAssociation)
        assertNull(dto.candidateCatalogueAnnotation(987))
        val badAlias = dto.copy(ctoiAlias = "987.01").candidateCatalogueAnnotation(tic)!!
        assertNull(badAlias.relatedEventId)
        assertEquals(HunterCatalogueAliasStatus.UNRESOLVED, badAlias.aliasStatus)
        assertEquals(false, dto.copy(tfopwgDisp="KP").candidateCatalogueAnnotation(tic)!!.isUnconfirmedCandidate)
        assertTrue(dto.copy(tfopwgDisp="KP").candidateCatalogueAnnotation(tic)!!.isKnownOrConfirmed)
        assertNull(dto.copy(tfopwgDisp=null).candidateCatalogueAnnotation(tic)!!.isUnconfirmedCandidate)
        assertNull(dto.copy(toi=1234.123).candidateCatalogueAnnotation(tic))
    }
    @Test fun periodOnlyRelationsNeverResolveBjdOrPromoteAnAlias() {
        val a = HunterReportedCatalogueQuantity(5.5,reportedSingleError=0.01)
        val b = HunterReportedCatalogueQuantity(2.75,reportedPlusError=0.001,reportedMinusError=-0.001,limitFlag=0)
        val result = candidateCataloguePeriodRelations(a,b)
        assertFalse(result.getBoolean("canMask"))
        assertFalse(result.getBoolean("canSupportExactOrbitalAssociation"))
        val rows = result.getJSONArray("relations")
        assertEquals(5,rows.length())
        assertFalse(rows.getJSONObject(0).getBoolean("reportedIntervalsOverlap"))
        assertTrue(rows.getJSONObject(1).getBoolean("reportedIntervalsOverlap"))
        assertEquals(0.0,rows.getJSONObject(1).getDouble("nominalRelativePeriodDifference"),0.0)
        val local = candidateCataloguePeriodRelations(HunterReportedCatalogueQuantity(5.5),b)
        assertFalse(local.getBoolean("periodUncertaintyFirstAvailable"))
        assertTrue(local.getJSONArray("relations").getJSONObject(1).isNull("reportedIntervalsOverlap"))
        val limit = candidateCataloguePeriodRelations(a,b.copy(limitFlag=1))
        assertFalse(limit.getBoolean("periodUncertaintySecondAvailable"))
        val zero = candidateCataloguePeriodRelations(a,b.copy(reportedMinusError=0.0))
        assertFalse(zero.getBoolean("periodUncertaintySecondAvailable"))
        val invalid = candidateCataloguePeriodRelations(a.copy(value=Double.NaN),b)
        assertTrue(invalid.getJSONArray("relations").getJSONObject(0).isNull("nominalRelativePeriodDifference"))
    }

}
