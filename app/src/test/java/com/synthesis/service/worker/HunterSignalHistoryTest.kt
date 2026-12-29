package com.synthesis.service.worker

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HunterSignalHistoryTest {
    private val tic = 231717326L
    private fun row(period: Double, epoch: Double, category: HunterStatus.Kind, id: Long = tic) =
        JSONObject().put("tic", id).put("period", period).put("epoch", epoch).put("duration", 1.75)
            .put("startBtjd", 3041.1).put("endBtjd", 3150.1).put("catalogDisposition", category.name)

    @Test fun previousRedetectionDoesNotVetoDifferentSignalOnSameTic() {
        val known = row(2.3329365107184397, 3041.4553602443275, HunterStatus.Kind.TCE_REDETECTED)
        // Synthetic distinct-signal control, not an observed second transit candidate.
        val other = row(4.09, 3041.9, HunterStatus.Kind.CATALOGUED_HOST)
        val history = HunterSignalHistory.read(null, known.toString())
        assertFalse(HunterSignalHistory.alreadyReviewed(other, history))
        assertTrue(HunterExoMast.needsManualReview(HunterStatus.Kind.CATALOGUED_HOST))
        assertFalse(HunterExoMast.needsManualReview(HunterStatus.Kind.TCE_REDETECTED))
        val saved = HunterSignalHistory.read(HunterSignalHistory.prepend(other, history), null)
        assertEquals(2, saved.size)
        assertTrue(HunterSignalHistory.alreadyReviewed(known, saved))
        assertTrue(HunterSignalHistory.alreadyReviewed(other, saved))
    }

    @Test fun matchesSameSignalButNotAnotherPhaseOrAnotherTic() {
        val kind = HunterStatus.Kind.KNOWN_UNCONFIRMED
        val prev = row(2.3329, 3041.455, kind)
        val history = listOf(prev)
        assertTrue(HunterSignalHistory.alreadyReviewed(row(2.3329, 3041.455 + 2.3329, kind), history))
        assertFalse(HunterSignalHistory.alreadyReviewed(row(2.3329, 3042.02, kind), history))
        assertFalse(HunterSignalHistory.alreadyReviewed(row(2.3329, 3041.455, kind, tic + 1), history))
        assertFalse(HunterSignalHistory.alreadyReviewed(row(2.3329, 3041.455, HunterStatus.Kind.TCE_REDETECTED), history))
        assertFalse(HunterSignalHistory.alreadyReviewed(row(4.6658, 3041.455, kind), history))
        assertTrue(HunterExoMast.needsManualReview(kind))
        assertTrue(HunterExoMast.needsManualReview(HunterStatus.Kind.NO_CATALOG_MATCH))
    }

    @Test fun newAlgorithmReviewIsSavedButSameOrbitalSignalDoesNotNotifyAgain() {
        // Structural receipt simulation, not observed photometry.
        val old = row(2.3329, 3041.455, HunterStatus.Kind.NO_CATALOG_MATCH)
        val fresh = JSONObject(old.toString()).put("analysisRevision",HunterDiscoveryCampaign.PERIODIC_REVIEW_REVISION)
        assertFalse(HunterSignalHistory.alreadyReviewed(fresh,listOf(old)))
        assertTrue(HunterSignalHistory.previouslyAlertable(fresh,listOf(old)))
        assertTrue(HunterSignalHistory.alreadyReviewed(fresh,listOf(fresh)))
        assertEquals(2,HunterSignalHistory.read(HunterSignalHistory.prepend(fresh,listOf(old)),null).size)
    }

    @Test fun retainsDistinctUnpromotedReceiptsAndDoesNotConvertThemToReviewedSignals() {
        val root = java.nio.file.Files.createTempDirectory("hunter-review-test").toFile()
        try {
            fun data(period: Double) = JSONObject().put("schema","SINTESYS_HUNTER_UNPROMOTED_V1")
                .put("tic", tic).put("diagnostic",JSONObject().put("trialPeriodDays",period))
                .toString().toByteArray(Charsets.UTF_8)
            val a = data(1.3)
            val b = data(2.6)
            val first = HunterSignalHistory.persistUnpromoted(root, a)
            assertEquals(HunterResumableTransport.sha(a),first)
            assertEquals(first,HunterSignalHistory.persistUnpromoted(root,a))
            val second = HunterSignalHistory.persistUnpromoted(root,b)
            assertNotEquals(first,second)
            val files = root.walkTopDown().filter { it.isFile }.toList()
            assertEquals(2,files.size)
            val prior = files.single { it.name == "$first.json" }
            assertArrayEquals(a,prior.readBytes())
            assertNull(HunterSignalHistory.latestReview(prior.readText()))
            prior.writeText("damaged receipt")
            assertTrue(runCatching { HunterSignalHistory.persistUnpromoted(root,a) }.exceptionOrNull() is java.io.IOException)
            assertEquals("damaged receipt", prior.readText())
            assertArrayEquals(b,files.single { it.name == "$second.json" }.readBytes())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun savesBoundedHistoryAndAcceptsMalformedLegacySafely() {
        val kind = HunterStatus.Kind.NO_CATALOG_MATCH
        assertTrue(HunterSignalHistory.read("broken", "broken").isEmpty())
        var history = emptyList<JSONObject>()
        repeat(15) { i ->
            history = HunterSignalHistory.read(HunterSignalHistory.prepend(row(2.5+i*0.1, 3041.6, kind), history), null)
        }
        assertEquals(12, history.size)
        assertEquals(3.9, history.first().getDouble("period"), 1e-12)
    }

    @Test fun monoReevaluationDoesNotOverwritePriorEvidence() {
        val raw = "{\"tic\":231717326,\"candidateDips\":[{\"duration\":1.2}]}"
        val same = "{\"candidateDips\":[{\"duration\":1.200}],\"tic\":231717326}"
        val revised = raw.replace("1.2","1.3")
        val key = HunterSignalHistory.monoReceiptKey("campaign","digest",tic,raw)
        assertTrue(key.matches(Regex("mono_screen_[0-9a-f]{64}")))
        assertEquals(key,HunterSignalHistory.monoReceiptKey("campaign","digest",tic,same))
        assertNotEquals(key,HunterSignalHistory.monoReceiptKey("campaign","digest",tic,revised))
        assertNotEquals(key,HunterSignalHistory.monoReceiptKey("campaign","new-digest",tic,raw))
        val legacyKey = "mono_screen_" + HunterResumableTransport.sha("campaign:digest:$tic".toByteArray())
        assertNotEquals(key,legacyKey)
    }

    @Test fun replacementConservesEveryLegacyTimingRowAndQuarantinesRawWithoutPromotion() {
        val category = HunterStatus.Kind.KNOWN_UNCONFIRMED
        val rows = (0..14).map { row(2.5+it*.1,3041.6,category) }
        val invalid = JSONObject(rows[0].toString()).put("tic", tic+1)
        val hot = org.json.JSONArray(rows).put(invalid).put("ambiguous").toString()
        val malformed = "{ broken legacy receipt"
        val global = row(9.0,3041.6,category,tic+2).toString()
        val old = HunterSignalHistory.preserveBeforeReplacement(hot,malformed,global,tic,emptyMap<String,String>())
        assertEquals(16,old.keys.count { it.startsWith("signal_timing_archive_") })
        assertTrue(old.values.contains(hot))
        assertTrue(old.values.contains(malformed))
        assertEquals(2,old.keys.count { it.startsWith("signal_legacy_quarantine_") })
        assertEquals(15,HunterSignalHistory.read(null,null,old,tic).size)
        assertEquals(1,HunterSignalHistory.read(null,null,old,tic+2).size)
        assertTrue(HunterSignalHistory.read(null,null,old,tic+1).isEmpty())
        assertTrue(HunterSignalHistory.read(null,null,old,tic).all { HunterSignalHistory.latestReview(it.toString()) == null })
        assertTrue(HunterSignalHistory.previouslyAlertable(rows[0],HunterSignalHistory.read(null,null,old,tic)))
        // Simulate a second migration/update or a restored preference map.
        assertTrue(HunterSignalHistory.preserveBeforeReplacement(hot,malformed,global,tic,old).isEmpty())
        for ((key,value) in old) {
            assertTrue(key.endsWith(HunterResumableTransport.sha(value.toByteArray(Charsets.UTF_8))))
        }
    }

    @Test fun verifiedLegacyReviewIsAvailableAfterReplacingHotAndLatest() {
        val category = HunterStatus.Kind.NO_CATALOG_MATCH
        fun product(sector: Int, digest: String): JSONObject {
            val file = "tess2021336043614-s%04d-%016d-0217-s_lc.fits".format(sector,tic)
            return JSONObject().put("sector",sector).put("filename",file).put("sha256",digest)
                .put("url",com.synthesis.engine.xilon.HunterProduct(tic,sector,file).url)
                .put("fluxColumn","PDCSAP_FLUX").put("timeReference","BTJD_TDB").put("cadenceSeconds",120)
                .put("samplingPolicy","NATIVE_TIMESTAMPS").put("qualityPolicy","QUALITY_ZERO")
                .put("rawCadences",6000).put("retainedCadences",5999)
        }
        val a = product(46,"a".repeat(64))
        val b = product(47,"b".repeat(64))
        val raw = row(2.5,3041.6,category).put("review", HunterEvidenceIdentity.REVIEW)
            .put("sectorA",46).put("shaA",a.getString("sha256")).put("fileA",a.getString("filename"))
            .put("sectorB",47).put("shaB",b.getString("sha256")).put("fileB",b.getString("filename"))
            .put("discoveryProducts",org.json.JSONArray().put(a)).put("validationProducts",org.json.JSONArray().put(b)).toString()
        assertNotNull(HunterSignalHistory.latestReview(raw))
        val saved = HunterSignalHistory.preserveBeforeReplacement("[$raw]",raw,raw,tic,emptyMap<String,String>())
        assertEquals(1,saved.size)
        val entry = saved.entries.single()
        assertTrue(entry.key.startsWith("signal_archive_"))
        assertNotNull(HunterEvidenceIdentity.archiveRow(entry.key,entry.value))
        assertEquals(1,HunterSignalHistory.read(null,null,saved,tic).size)
        assertTrue(HunterSignalHistory.preserveBeforeReplacement("[$raw]",raw,raw,tic,saved).isEmpty())
    }
}
