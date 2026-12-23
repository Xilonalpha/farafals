package com.synthesis.service.worker

import com.google.gson.JsonParser
import com.synthesis.engine.xilon.HunterProduct
import com.synthesis.engine.xilon.IsolatedDipMeasurement
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HunterEvidenceIdentityTest {
    private val tic = 231717326L
    private val sha = "a".repeat(64)
    private val shaB = "b".repeat(64)
    private val shaC = "c".repeat(64)
    private fun json(raw: String) = JsonParser.parseString(raw).asJsonObject
    private fun archiveKey(raw: String) = "signal_archive_" + MessageDigest.getInstance("SHA-256")
        .digest(raw.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    private fun prod(sector: Int, digest: String, host: Long = tic): JSONObject {
        val file = "tess2021336043614-s%04d-%016d-0217-s_lc.fits".format(sector,host)
        return JSONObject().put("sector",sector).put("filename",file).put("sha256",digest)
            .put("url", HunterProduct(host,sector,file).url).put("fluxColumn","PDCSAP_FLUX")
            .put("timeReference","BTJD_TDB").put("cadenceSeconds",120).put("samplingPolicy","NATIVE_TIMESTAMPS")
            .put("qualityPolicy","QUALITY_ZERO").put("rawCadences",6000).put("retainedCadences",5999)
    }

    private fun row(a: JSONObject = prod(46,sha), b: JSONObject = prod(47,shaB)): JSONObject =
        JSONObject().put("tic",tic).put("review",HunterEvidenceIdentity.REVIEW).put("period",2.5)
            .put("duration",2).put("depth",1234.5).put("epoch",2002.5).put("startBtjd",2000).put("endBtjd",2050)
            .put("catalogDisposition",HunterStatus.Kind.NO_CATALOG_MATCH.name)
            .put("sectorA",46).put("shaA",a.getString("sha256")).put("fileA",a.getString("filename"))
            .put("sectorB",47).put("shaB",b.getString("sha256")).put("fileB",b.getString("filename"))
            .put("discoveryProducts",JSONArray().put(a)).put("validationProducts",JSONArray().put(b))

    private fun snapshot(raw: String? = null, all: Map<String,*> = emptyMap<String,String>()) =
        PlanetHunterEvidenceExport.Snapshot(raw,null,"A_B","",0,0,1,raw?.let { "[$it]" },all)

    @Test fun exactArchiveDigestAndCanonicalNumberAndMemberOrderAreSeparateChecks() {
        val raw = row().toString()
        val reordered = JSONObject(raw).let { original ->
            original.keys().asSequence().sortedDescending().fold(JSONObject()) { out,k -> out.put(k, original.get(k)) }
        }.toString().replace("\"period\":2.5", "\"period\":2.5000e0")
        assertNotNull(HunterEvidenceIdentity.archiveRow(archiveKey(raw),raw))
        assertNull(HunterEvidenceIdentity.archiveRow(archiveKey(raw),reordered))
        assertEquals(HunterEvidenceIdentity.canonicalHash(json(raw)), HunterEvidenceIdentity.canonicalHash(json(reordered)))
        val out = json(PlanetHunterEvidenceExport.json(snapshot(reordered,mapOf(archiveKey(raw) to raw))))
        assertEquals(1,out.get("exported_signal_count").asInt)
    }

    @Test fun rejectsCorruptDuplicateJsonAmbiguousIdentityAndCrossProductLineage() {
        assertNull(HunterEvidenceIdentity.obj("{\"a\":1,\"a\":2}"))
        assertNull(HunterEvidenceIdentity.obj("{\"a\":1} []"))
        assertFalse(HunterEvidenceIdentity.review(json(row().put("tic",tic+0.5).toString())))
        assertFalse(HunterEvidenceIdentity.review(json(row().put("tic",JSONArray().put(tic)).toString())))
        assertFalse(HunterEvidenceIdentity.review(json(row().put("endBtjd",1990).toString())))
        assertFalse(HunterEvidenceIdentity.review(json(row(b=prod(47,sha)).toString())))
        assertFalse(HunterEvidenceIdentity.review(json(row(b=prod(47,shaB,tic+1)).toString())))
        assertFalse(HunterEvidenceIdentity.review(json(row(b=prod(47,shaB).put("url","https://example.invalid")).toString())))
        val raw = row().toString()
        val export = json(PlanetHunterEvidenceExport.json(snapshot(all=mapOf(
            "signal_archive_$sha" to raw, "review_48" to raw, "signal_reviews_48" to "[$raw]"))))
        assertEquals(0,export.get("exported_signal_count").asInt)
    }

    @Test fun historyRecoversValidLegacyAndArchiveWhileSavingNewProductsAndDispositions() {
        val old = row()
        val persisted = old.toString()
        assertTrue(HunterSignalHistory.read("[null,{ \"tic\":1 }]", persisted).isNotEmpty())
        val history = HunterSignalHistory.read("[]", null,
            mapOf(archiveKey(persisted) to persisted, "signal_archive_$sha" to persisted),tic)
        assertEquals(1,history.size)
        assertTrue(HunterSignalHistory.alreadyReviewed(row(), history))
        assertFalse(HunterSignalHistory.alreadyReviewed(row(b=prod(47,shaC)), history))
        assertFalse(HunterSignalHistory.alreadyReviewed(row().put("catalogDisposition",HunterStatus.Kind.KNOWN_UNCONFIRMED.name),history))
        assertTrue(HunterSignalHistory.previouslyAlertable(row(b=prod(47,shaC)),history))
    }

    @Test fun sameFitsNewReviewRevisionPersistsBothWithNoDuplicateAlert() {
        val old = row()
        val revised = row().put("analysisRevision",HunterDiscoveryCampaign.PERIODIC_REVIEW_REVISION)
        assertFalse(HunterSignalHistory.alreadyReviewed(revised,listOf(old)))
        assertTrue(HunterSignalHistory.previouslyAlertable(revised,listOf(old)))
        assertTrue(HunterSignalHistory.alreadyReviewed(revised,listOf(revised)))
        val a = old.toString()
        val b = revised.toString()
        val s = snapshot(b,mapOf(archiveKey(a) to a,archiveKey(b) to b))
        val out = json(PlanetHunterEvidenceExport.json(s))
        assertEquals(2,out.get("exported_signal_count").asInt)
        assertTrue(PlanetHunterEvidenceExport.csv(s).contains(HunterDiscoveryCampaign.PERIODIC_REVIEW_REVISION))
    }

    @Test fun signedDiagnosticIsNotPhysicalDepthAndMalformedValuesNeverExport() {
        for (invalid in listOf(-3.2, 0.0, 1_000_000.0, "NaN", "1e900", JSONObject.NULL, JSONArray().put(1))) {
            val raw = row().put("depth",invalid).toString()
            assertFalse(HunterEvidenceIdentity.review(json(raw)))
            assertEquals(0,json(PlanetHunterEvidenceExport.json(snapshot(raw))).get("exported_signal_count").asInt)
            assertFalse(PlanetHunterEvidenceExport.csv(snapshot(raw)).contains("LOCAL_REVIEW_NOT_CONFIRMED"))
        }
        assertTrue(HunterEvidenceIdentity.review(json(row().put("depth",999999.0).toString())))
        assertFalse(HunterEvidenceIdentity.review(json(row().put("catalogDisposition",JSONArray()).toString())))
    }

    @Test fun unboundLineageIsNotEqualityAndOldTimingOnlyDoesNotBlockReview() {
        val noProducts = row().apply {
            for (key in listOf("review","shaA","shaB","discoveryProducts","validationProducts")) remove(key)
        }
        assertFalse(HunterEvidenceIdentity.sameProductLineage(json(noProducts.toString()), json(noProducts.toString())))
        assertFalse(HunterSignalHistory.alreadyReviewed(row(),listOf(noProducts)))
        assertTrue(HunterSignalHistory.alreadyReviewed(noProducts,listOf(noProducts)))
    }

    @Test fun streamedCanonicalDigestPreservesReferenceFramingAndUtf8() {
        val candidate = JsonParser.parseString("""{"u":"π🚀","z":-0.00e3,"a":[2.0,{"key":"v"}]}""")
        val expected = """{"a":[2,{"key":"v"}],"u":"π🚀","z":0}"""
        assertEquals(archiveKey(expected).removePrefix("signal_archive_"), HunterEvidenceIdentity.canonicalHash(candidate))
    }

    @Test fun monoMeasurementChecksCadencesWidthsAndDepthBeforeBothExports() {
        val product = prod(46,sha)
        val event = HunterMonoReceipt.event(46,product.getString("filename"),product.getString("url"),sha,
            IsolatedDipMeasurement(2000.005,1999.999,2000.0,2000.01,2000.011,120.0,
                0.0,0.001,-0.01,10000.0,4,50,10000.0,10000.0))
        val mono = JSONObject().put("tic",tic).put("scope",HunterEvidenceIdentity.MONO)
            .put("periodDays",JSONObject.NULL).put("candidateDips",JSONArray().put(event))
            .put("products",JSONArray().put(product)).put("timeReference","BTJD_TDB")
        fun exportCount(receipt: String): Int = json(PlanetHunterEvidenceExport.json(snapshot(
            all=mapOf("mono_screen_$sha" to receipt)))).getAsJsonArray("single_dip_screens").size()
        val raw = mono.toString()
        assertTrue(HunterEvidenceIdentity.mono(json(raw)))
        assertEquals(1, exportCount(raw))
        assertTrue(PlanetHunterEvidenceExport.csv(snapshot(all=mapOf("mono_screen_$sha" to raw)))
            .contains("MONO_DECLARED_PRODUCTS_BYTES_NOT_RECHECKED"))
        for ((key,value) in listOf(
            "dipDepthPpm" to -1, "thresholdWidthLowerHours" to 0, "thresholdWidthUpperHours" to 42,
            "belowThresholdCadences" to 60, "distinctUsableCadences" to 6000, "medianObservedCadenceSeconds" to 0
        )) {
            val bad = JSONObject(raw)
            bad.getJSONArray("candidateDips").getJSONObject(0).getJSONObject("measurement").put(key,value)
            assertEquals(key,0,exportCount(bad.toString()))
            assertFalse(PlanetHunterEvidenceExport.csv(snapshot(all=mapOf("mono_screen_$sha" to bad.toString())))
                .contains("MONO_DECLARED_PRODUCTS_BYTES_NOT_RECHECKED"))
        }
    }

    @Test fun csvGuardsFormulaTextButLeavesNumericalMeasurementsAndMarksByteCheckFalse() {
        val raw = row().put("catalogs", "  =1+1").put("A_secondary", -3.2).toString()
        val csv = PlanetHunterEvidenceExport.csv(snapshot(raw))
        assertTrue(csv.contains("\"'  =1+1\""))
        assertTrue(csv.contains("\"-3.2\""))
        assertTrue(csv.contains("fits_bytes_rechecked_on_export"))
        val out = json(PlanetHunterEvidenceExport.json(snapshot(raw)))
        assertEquals("PRODUCT_RECEIPTS_STRUCTURALLY_LINKED_BYTES_NOT_RECHECKED", out.get("candidate_product_linkage").asString)
    }

    @Test fun legacyReviewRejectsExplicitContradictionsButPreservesIncompleteConsistentData() {
        fun legacy() = row().apply { remove("discoveryProducts"); remove("validationProducts") }
        val valid = legacy()
        assertTrue(HunterEvidenceIdentity.review(json(valid.toString())))
        val incomplete = legacy().apply { remove("fileA"); remove("sectorA"); remove("fileB"); remove("sectorB") }
        assertTrue(HunterEvidenceIdentity.review(json(incomplete.toString())))
        val nullable = legacy().put("fileA",JSONObject.NULL).put("sectorA",JSONObject.NULL)
        assertTrue(HunterEvidenceIdentity.review(json(nullable.toString())))
        val negatives = listOf(
            legacy().put("fileA",prod(46,sha,tic+1).getString("filename")),
            legacy().put("sectorB",48),
            legacy().put("sectorA",47).put("fileA",prod(47,sha).getString("filename"))
                .put("sectorB",46).put("fileB",prod(46,shaB).getString("filename")),
            legacy().put("fileA",prod(47,sha).getString("filename")).apply { remove("sectorA"); remove("sectorB") }
        )
        // Negative fixtures are synthetic storage contradictions, not observed photometry.
        for (negative in negatives) {
            val raw = negative.toString()
            assertFalse(HunterEvidenceIdentity.review(json(raw)))
            assertNull(HunterSignalHistory.latestReview(raw))
            assertTrue(HunterSignalHistory.read(null,raw,expectedTic=tic).isEmpty())
            assertFalse(HunterSignalHistory.previouslyAlertable(row(),listOf(negative)))
            assertFalse(HunterEvidenceIdentity.sameProductLineage(json(raw),json(raw)))
            val quarantine = HunterSignalHistory.preserveBeforeReplacement(null,raw,raw,tic,emptyMap<String,String>())
            assertEquals(1,quarantine.size)
            assertEquals(raw,quarantine.values.single())
            assertTrue(quarantine.keys.single().startsWith("signal_legacy_quarantine_"))
            val exported = json(PlanetHunterEvidenceExport.json(snapshot(raw,quarantine)))
            assertEquals(0,exported.get("exported_signal_count").asInt)
            assertEquals(1,exported.get("rejected_selected_review_count").asInt)
            assertEquals(1,exported.get("retained_legacy_quarantine_key_count").asInt)
            val csv = PlanetHunterEvidenceExport.csv(snapshot(raw,quarantine))
            assertTrue(csv.contains("RETAINED_STORAGE_KEYS_REJECTED_FROM_EXPORT"))
            assertTrue(csv.contains("retained_legacy_quarantine_key_count"))
            assertFalse(csv.contains("LOCAL_REVIEW_NOT_CONFIRMED"))
        }
        val out = json(PlanetHunterEvidenceExport.json(snapshot(valid.toString())))
        assertEquals(1,out.get("exported_signal_count").asInt)
        assertEquals("LEGACY_DECLARED_DIGESTS_ONLY_BYTES_NOT_RECHECKED",out.get("candidate_product_linkage").asString)
        assertEquals("ARCHIVE_TIC_TARGET_APERTURE_NOT_VERIFIED_ASTROPHYSICAL_ORIGIN",out.get("target_identity_scope").asString)
    }

    @Test fun timingOnlyContradictoryTicFilenameCannotSuppressLaterAlert() {
        val timing = row().apply {
            for (key in listOf("review","shaA","shaB","discoveryProducts","validationProducts")) remove(key)
            put("fileA",prod(46,sha,tic+1).getString("filename"))
        }
        assertTrue(HunterSignalHistory.read(null,timing.toString(),expectedTic=tic).isEmpty())
        assertFalse(HunterSignalHistory.previouslyAlertable(row(),listOf(timing)))
    }


    @Test fun csvColumnCountsMatchForAllIdentityAndStorageRowVariants() {
        fun widths(csv: String): List<Int> {
            var quoted=false; var count=1; var i=0
            val widths=mutableListOf<Int>()
            while (i<csv.length) {
                val c=csv[i++]
                when {
                    c=='"' && quoted && i<csv.length && csv[i]=='"' -> i++
                    c=='"' -> quoted=!quoted
                    c==',' && !quoted -> count++
                    c=='\n' && !quoted -> { widths.add(count); count=1 }
                }
            }
            assertFalse(quoted)
            return widths
        }
        val good = row().toString()
        val legacy = row().apply { remove("discoveryProducts");remove("validationProducts") }.toString()
        val invalid=JSONObject(legacy).put("fileA",prod(46,sha,tic+1).getString("filename")).toString()
        val quarantine=HunterSignalHistory.preserveBeforeReplacement(null,invalid,null,tic,emptyMap<String,String>())
        val mono="""{"tic":$tic,"scope":"${HunterEvidenceIdentity.MONO}","periodDays":null,"candidateDips":[{"sector":46}]}"""
        val tmp=java.nio.file.Files.createTempDirectory("identity-csv-test").toFile()
        try {
            val unpromoted=JSONObject().put("schema","SINTESYS_HUNTER_UNPROMOTED_V1").put("tic",tic)
                .put("diagnostic",JSONObject().put("description","quoted,\" multiline\n note"))
                .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED").toString().toByteArray()
            HunterSignalHistory.persistUnpromoted(tmp,unpromoted)
            val variants=listOf(snapshot(),snapshot(good),snapshot(legacy),snapshot(invalid,quarantine),
                snapshot(all=mapOf("mono_screen_$sha" to mono)),
                PlanetHunterEvidenceExport.Snapshot(null,null,"A_B","",0,0,1,unpromotedDirectory=tmp),
                PlanetHunterEvidenceExport.Snapshot(null,"{\"scopeNotEvaluated\":{}}","A_B","",0,0,1))
            for (s in variants) {
                val counts=widths(PlanetHunterEvidenceExport.csv(s))
                assertTrue(counts.size>=2)
                assertTrue(counts.all { it==counts.first() })
            }
        } finally { tmp.deleteRecursively() }
    }


    @Test fun legacyMonoRejectsContradictoryDeclaredProductButRetainsOriginalStorage() {
        fun receipt(dip: JSONObject) = JSONObject().put("tic",tic).put("scope",HunterEvidenceIdentity.MONO)
            .put("periodDays",JSONObject.NULL).put("candidateDips",JSONArray().put(dip))
        val missing = JSONObject().put("sector",46)
        val correctFile=prod(46,sha).getString("filename")
        val correctUrl=prod(46,sha).getString("url")
        val valid=listOf(receipt(missing),receipt(JSONObject(missing.toString()).put("filename",correctFile)),
            receipt(JSONObject(missing.toString()).put("url",correctUrl)),
            receipt(JSONObject(missing.toString()).put("filename",JSONObject.NULL).put("url",JSONObject.NULL)))
        for (r in valid) assertTrue(HunterEvidenceIdentity.mono(json(r.toString())))
        val invalid=listOf(
            receipt(JSONObject(missing.toString()).put("filename",prod(46,sha,tic+1).getString("filename"))),
            receipt(JSONObject(missing.toString()).put("filename",prod(47,sha).getString("filename"))),
            receipt(JSONObject(missing.toString()).put("url",prod(46,sha,tic+1).getString("url"))),
            receipt(JSONObject(missing.toString()).put("filename",correctFile).put("url",prod(46,sha,tic+1).getString("url"))),
            receipt(JSONObject(missing.toString()).put("filename",correctFile.replace("0217","0218")).put("sha256",sha))
                .put("products",JSONArray().put(prod(46,sha))).put("timeReference","BTJD_TDB")
        )
        for (r in invalid) {
            val raw=r.toString(); val key="mono_screen_$sha"
            val storage=mapOf(key to raw)
            assertFalse(HunterEvidenceIdentity.mono(json(raw)))
            val out=json(PlanetHunterEvidenceExport.json(snapshot(all=storage)))
            assertEquals(0,out.getAsJsonArray("single_dip_screens").size())
            assertEquals(1,out.get("rejected_mono_storage_key_count").asInt)
            assertTrue(PlanetHunterEvidenceExport.csv(snapshot(all=storage)).contains("RETAINED_STORAGE_KEYS_REJECTED_FROM_EXPORT"))
            // Legacy mono keys are append-only preserved; exporter does not rewrite the raw preference.
            assertEquals(raw,storage.getValue(key))
        }
    }

}
