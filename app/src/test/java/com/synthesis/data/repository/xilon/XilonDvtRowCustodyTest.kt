package com.synthesis.data.repository.xilon

import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import org.junit.Assert.*
import org.junit.Test

class XilonDvtRowCustodyTest {
    private fun archived(file: String, sha: String): JsonObject {
        val bytes = GZIPInputStream(checkNotNull(javaClass.getResourceAsStream("/xilon/s0046/$file.json.gz")))
            .use { it.readBytes() }
        assertEquals(sha, MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) })
        return JsonParser.parseString(bytes.decodeToString()).asJsonObject
    }

    private fun fixture(): Pair<JsonObject,JsonObject> = archived("info", "e582953e5679c3c21db77a61bcf69387e92cb7922d47a580e3781dd668d5714f")
        .getAsJsonObject("DV Data Header") to archived("table", "6cc63d06f4722b7736e95a389f040bb5e24f3c92bae54944777828f5ac7528ae")

    @Test fun foldedRealExoMastRowsAccountForEveryRejectionWithoutInventingChronology() {
        val (header, table) = fixture()
        val decoded = checkNotNull(decodeXilonDvtPhotometry("110996418","s0046-s0046","1",header,table,15.780519667008681))
        assertEquals(19_542, decoded.provenance.tableRowCount)
        assertEquals(15_617, decoded.provenance.acceptedResidualRowCount)
        assertEquals(3_925, decoded.provenance.rejectedResidualRowCount)
        assertEquals(decoded.points.size, decoded.provenance.acceptedResidualRowCount)
        assertEquals("days", decoded.provenance.archivePhaseUnit)
        assertEquals("LC_DETREND", decoded.provenance.fluxColumn)
        assertTrue(decoded.points.any { it.detrendedFlux < 0.0 })
        assertTrue(table.getAsJsonArray("data").none { it.asJsonObject.has("TIME") })
    }

    @Test fun malformedProjectionRowIsCountedButDoesNotBecomePhotometry() {
        val (header, table) = fixture()
        table.getAsJsonArray("data").add(JsonNull.INSTANCE)
        val decoded = checkNotNull(decodeXilonDvtPhotometry("110996418","s0046-s0046","1",header,table,15.780519667008681))
        assertEquals(19_543, decoded.provenance.tableRowCount)
        assertEquals(15_617, decoded.points.size)
        assertEquals(3_926, decoded.provenance.rejectedResidualRowCount)
    }
}
