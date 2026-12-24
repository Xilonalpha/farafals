package com.synthesis.engine.xilon

import com.synthesis.data.remote.api.MastPortalApi
import java.io.File
import java.lang.reflect.Proxy
import java.util.concurrent.CancellationException
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

class TessFitsProvenanceTest {
    private val api = Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
        arrayOf(MastPortalApi::class.java)) { _, _, _ -> error("offline parser test") } as MastPortalApi
    private val engine = TessFitsLightCurveEngine(api, OkHttpClient())

    private fun official(): ByteArray = listOf(".", "..").map { File(it, "repair_audit/lot101/sector3.fits") }
        .first { it.isFile }.readBytes()

    // Mutation tests only. Remove the extension's CHECKSUM so the asserted
    // rejection exercises specific malformed metadata rather than checksum failure.
    private fun mutated(vararg edits: Pair<String, String>): ByteArray {
        val b = official()
        val primaryEnd = (0 until b.size step 80).first { String(b, it, 8, Charsets.US_ASCII).trim() == "END" }
        val extension = ((primaryEnd + 80 + 2879) / 2880) * 2880
        val end = (extension until b.size step 80).first { String(b, it, 8, Charsets.US_ASCII).trim() == "END" }
        val updates = listOf("CHECKSUM" to "COMMENT checksum intentionally absent in mutation") + edits
        for ((key, card) in updates) {
            val p = (extension until end step 80)
                .first { String(b, it, 8, Charsets.US_ASCII).trim() == key }
            card.padEnd(80).toByteArray(Charsets.US_ASCII).copyInto(b, p)
        }
        return b
    }

    private fun withFitsFile(bytes: ByteArray, block: (File) -> Unit) {
        val file = File.createTempFile("tess-fits-provenance-", ".fits")
        try {
            file.writeBytes(bytes)
            block(file)
        } finally {
            file.delete()
        }
    }

    @Test fun rejectsFullBlockOfTruncatedTrailingExtensionAfterLightCurve() {
        val existing = official()
        val trailingHeader = "XTENSION= 'IMAGE   '".padEnd(80) + "BITPIX  =                    8".padEnd(80) +
            "NAXIS   =                    1".padEnd(80) + "NAXIS1  =                 2880".padEnd(80) +
            "PCOUNT  =                    0".padEnd(80) + "GCOUNT  =                    1".padEnd(80) + "END".padEnd(80)
        val malformed = existing + trailingHeader.padEnd(2880).toByteArray(Charsets.US_ASCII)
        assertNull(engine.parseTessFitsLightCurve(malformed))
        withFitsFile(malformed) { assertNull(engine.parseTessFitsLightCurve(it)) }
        val complete = malformed + ByteArray(2880)
        assertNotNull(engine.parseTessFitsLightCurve(complete))
        withFitsFile(complete) { assertNotNull(engine.parseTessFitsLightCurve(it)) }
    }

    @Test fun fileWindowAndByteArrayPreserveAllArchivedSampleBitsAndMetadata() {
        val bytes = official()
        assertTrue(bytes.size > 2 * 65_536)
        val expected = requireNotNull(engine.parseTessFitsLightCurve(bytes))
        withFitsFile(bytes) { file ->
            val got = requireNotNull(engine.parseTessFitsLightCurve(file))
            assertEquals(expected.times.map(Double::toRawBits), got.times.map(Double::toRawBits))
            assertEquals(expected.fluxes.map(Double::toRawBits), got.fluxes.map(Double::toRawBits))
            assertEquals(expected.fluxErrors?.map(Double::toRawBits), got.fluxErrors?.map(Double::toRawBits))
            assertArrayEquals(expected.cadenceNumbers, got.cadenceNumbers)
            assertEquals(expected.copy(times = got.times, fluxes = got.fluxes,
                fluxErrors = got.fluxErrors, cadenceNumbers = got.cadenceNumbers), got)
        }
    }

    @Test fun fileWindowPreservesChecksumAndTruncationRejections() {
        val bytes = official()
        val corrupted = bytes.copyOf().apply { this[72_000] = (this[72_000].toInt() xor 1).toByte() }
        assertNull(engine.parseTessFitsLightCurve(corrupted))
        withFitsFile(corrupted) { assertNull(engine.parseTessFitsLightCurve(it)) }
        val truncated = bytes.copyOf(bytes.size / 2)
        assertNull(engine.parseTessFitsLightCurve(truncated))
        withFitsFile(truncated) { assertNull(engine.parseTessFitsLightCurve(it)) }
    }

    @Test fun fileWindowHonorsCancellationDuringChecksumOrCadenceScan() {
        withFitsFile(official()) { file ->
            var probes = 0
            assertThrows(CancellationException::class.java) {
                engine.parseTessFitsLightCurve(file) {
                    if (++probes >= 14) throw CancellationException("test cancelled")
                }
            }
            assertEquals(14, probes)
        }
    }

    @Test fun archivedSPOCRetainsPositiveErrorsAndAlignedCadenceIdentity() {
        val actual = requireNotNull(engine.parseTessFitsLightCurve(official()))
        assertEquals(12370, actual.times.size)
        assertEquals(1385.9481910522495, actual.times.first(), 1e-10)
        assertEquals("PDCSAP_FLUX", actual.fluxColumnName)
        assertEquals(TessFluxUnit.ELECTRONS_PER_SECOND, actual.fluxUnit)
        assertEquals("COMPLETE", actual.fluxUncertaintyStatus)
        assertTrue(requireNotNull(actual.fluxErrors).all { it.isFinite() && it > 0.0 })
        val ids = requireNotNull(actual.cadenceNumbers)
        assertEquals(actual.times.size, ids.size)
        assertTrue((1 until ids.size).all { ids[it] > ids[it-1] })
    }

    @Test fun columnOverridesCannotCreateSpuriousBarycentricChronology() {
        assertNull(engine.parseTessFitsLightCurve(mutated("TDISP1" to "TCTYP1  = 'UTC'")))
        assertNull(engine.parseTessFitsLightCurve(mutated("TDISP1" to "TRPOS1  = 'GEOCENTER'")))
        assertNull(engine.parseTessFitsLightCurve(mutated("TDISP1" to "TREFPOS = 'TOPOCENTER'")))
        assertNull(engine.parseTessFitsLightCurve(mutated("TDISP1" to "TCRVL1  =                    1")))
        val valid = requireNotNull(engine.parseTessFitsLightCurve(mutated("TDISP1" to "TCTYP1  = 'TDB'")))
        assertEquals(1385.9481910522495, valid.times.first(), 1e-10)
    }

    @Test fun incompatibleUncertaintyDoesNotBecomeAWeightAndMagnitudeIsNotFlux() {
        val samePhotometry = requireNotNull(engine.parseTessFitsLightCurve(
            mutated("TUNIT9" to "TUNIT9  = 'dimensionless'")))
        assertEquals("UNVERIFIED_ERROR_UNIT_OR_TYPE", samePhotometry.fluxUncertaintyStatus)
        assertNull(samePhotometry.fluxErrors)
        assertEquals(12370, samePhotometry.times.size)
        assertNull(engine.parseTessFitsLightCurve(mutated("TUNIT8" to "TUNIT8  = 'mag'")))
    }

    @Test fun productRoleAndMissionAreNotInferredFromSharedColumnNames() {
        assertNull(engine.parseTessFitsLightCurve(mutated("EXTNAME" to "EXTNAME = 'Statistics'")))
        assertNull(engine.parseTessFitsLightCurve(mutated("TELESCOP" to "TELESCOP= 'KEPLER'")))
        assertNull(engine.parseTessFitsLightCurve(mutated("TDISP1" to "SECTOR  =                   46")))
    }

    @Test fun missionCardPresenceIsNotInferredFromAnOtherwiseValidLightCurve() {
        val both=requireNotNull(engine.parseTessFitsLightCurve(official()))
        assertEquals("TESS_PRIMARY_AND_LIGHTCURVE_HEADERS",both.missionIdentityStatus)
        val primary=requireNotNull(engine.parseTessFitsLightCurve(mutated("TELESCOP" to "COMMENT missing extension telescope")))
        assertEquals("TESS_PRIMARY_HEADER_ONLY",primary.missionIdentityStatus)
        fun removePrimary(bytes:ByteArray):ByteArray {
            val end=(0 until bytes.size step 80).first{String(bytes,it,8,Charsets.US_ASCII).trim()=="END"}
            for(key in listOf("TELESCOP","CHECKSUM")){
                val i=(0 until end step 80).first{String(bytes,it,8,Charsets.US_ASCII).trim()==key}
                "COMMENT missing primary $key".padEnd(80).toByteArray(Charsets.US_ASCII).copyInto(bytes,i)
            }
            return bytes
        }
        val extension=requireNotNull(engine.parseTessFitsLightCurve(removePrimary(official())))
        assertEquals("TESS_LIGHTCURVE_HEADER_ONLY",extension.missionIdentityStatus)
        val missing=requireNotNull(engine.parseTessFitsLightCurve(removePrimary(mutated("TELESCOP" to "COMMENT missing extension telescope"))))
        assertEquals("TELESCOPE_UNDECLARED_OR_NOT_RECORDED",missing.missionIdentityStatus)
        assertEquals(both.times.map(Double::toRawBits),missing.times.map(Double::toRawBits))
        assertEquals(both.fluxes.map(Double::toRawBits),missing.fluxes.map(Double::toRawBits))
        assertNull(engine.parseTessFitsLightCurve(mutated("TELESCOP" to "TELESCOP= 'KEPLER'")))
    }

    @Test fun cancellationPropagatesFromParser() {
        var probes = 0
        assertThrows(CancellationException::class.java) {
            engine.parseTessFitsLightCurve(official()) {
                if (++probes >= 4) throw CancellationException("test cancelled")
            }
        }
        assertEquals(4, probes)
    }
}
