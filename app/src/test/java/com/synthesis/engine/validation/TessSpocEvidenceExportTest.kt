package com.synthesis.engine.validation

import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class TessSpocEvidenceExportTest {
    private val filename = "tess2018206190142-s0001-s0013-0000000307210830-00226_dvr.xml"
    private val key = TessSpocDvBootstrapImporter.ArchiveKey(filename, 307210830L, 1, 13, 2, "7.450680700", "1355.28947760973050")

    // Synthetic identity/precision control, not a result downloaded from MAST.
    private val xml = """
        <dv:dvTargetResults xmlns:dv="http://www.nasa.gov/2018/TESS/DV" ticId="307210830"
            simData="false" pipelineTaskId="13896" planetCandidateCount="2" sectorsObserved="01000000000001">
          <dv:planetResults planetNumber="1">
            <dv:bootstrapResults significance="0" transitCount="9"/>
            <dv:planetCandidate planetNumber="1" orbitalPeriodInDays="3.6906037" epochTjd="1356.2047550110988"/>
          </dv:planetResults>
          <dv:planetResults planetNumber="2">
            <dv:bootstrapResults significance="1.3491914071858027E-393" transitCount="48.0"/>
            <dv:planetCandidate planetNumber="2" orbitalPeriodInDays="7.4506807" epochTjd="1355.2894776097305"/>
          </dv:planetResults>
        </dv:dvTargetResults>
    """.trimIndent().toByteArray()

    private fun receipt(): TessSpocEvidenceExport {
        val evidence = TessSpocDvBootstrapImporter.readVerifiedDvr(xml, key)
            as TessSpocDvBootstrapImporter.Evidence.Numeric
        return TessSpocEvidenceExport.fromVerified(evidence)
    }

    @Test fun exactVerifiedEventAndOfficialLexicalDecimalsSurviveStorage() {
        val receipt = receipt()
        val out = ByteArrayOutputStream()
        receipt.writeAndVerify({ out }, { out.toByteArray().inputStream() })
        val col = JsonParser.parseString(out.toString(Charsets.UTF_8.name())).asJsonObject
        assertEquals(filename.removeSuffix("_dvr.xml") + "_tce2_spoc.json", receipt.suggestedFilename)
        assertEquals("syntesys.tess-spoc-dvr-bootstrap-receipt.v1", col["schema"].asString)
        assertEquals(filename, col["product_filename"].asString)
        assertEquals(TessSpocDvBootstrapImporter.verifiedSourceUrl(key), col["archive_url"].asString)
        assertEquals("307210830", col["tic_id"].asString)
        assertEquals(1, col["search_first_sector"].asInt)
        assertEquals(13, col["search_last_sector"].asInt)
        assertEquals("01000000000001", col["sectors_observed_mask_index_0_is_sector_0"].asString)
        assertEquals(2, col["tce_number"].asInt)
        assertEquals("13896", col["pipeline_task_id"].asString)
        assertEquals(48, col["bootstrap_transit_count"].asInt)
        assertEquals("7.4506807", col["official_period_days_decimal"].asString)
        assertEquals("1355.2894776097305", col["official_epoch_btjd_tdb_decimal"].asString)
        assertTrue(col["bootstrap_significance_decimal"].asJsonPrimitive.isString)
        assertEquals("1.3491914071858027E-393", col["bootstrap_significance_decimal"].asString)
        val hash = java.security.MessageDigest.getInstance("SHA-256").digest(xml).joinToString("") { "%02x".format(it) }
        assertEquals(hash, col["original_xml_sha256"].asString)
        assertFalse(col.has("local_bls_fap"))
        assertTrue(col["scope"].asString.contains("not a local detection FAP"))
    }

    @Test fun rejectsFailedOrTruncatedReadbackAndUnexpectedTrailingBytes() {
        val receipt = receipt()
        assertThrows(IOException::class.java) { receipt.writeAndVerify({ null }, { null }) }
        assertThrows(IOException::class.java) { receipt.writeAndVerify({ ByteArrayOutputStream() }, { null }) }
        val truncated = ByteArrayOutputStream()
        assertThrows(IOException::class.java) {
            receipt.writeAndVerify({ truncated }, { truncated.toByteArray().dropLast(1).toByteArray().inputStream() })
        }
        val extended = ByteArrayOutputStream()
        assertThrows(IOException::class.java) {
            receipt.writeAndVerify({ extended }, { (extended.toByteArray() + 0.toByte()).inputStream() })
        }
    }

    @Test fun aDifferentEphemerisOrArchiveZeroNeverBecomesNumericEvidence() {
        assertEquals(
            TessSpocDvBootstrapImporter.Evidence.Unavailable(TessSpocDvBootstrapImporter.Reason.EPHEMERIS_MISMATCH),
            TessSpocDvBootstrapImporter.readVerifiedDvr(xml, key.copy(epochBtjd = "1355.2894776097306"))
        )
        assertEquals(
            TessSpocDvBootstrapImporter.Evidence.Unavailable(TessSpocDvBootstrapImporter.Reason.ARCHIVE_REPORTED_ZERO),
            TessSpocDvBootstrapImporter.readVerifiedDvr(xml, key.copy(tce = 1, periodDays = "3.6906037", epochBtjd = "1356.2047550110988"))
        )
    }
}
