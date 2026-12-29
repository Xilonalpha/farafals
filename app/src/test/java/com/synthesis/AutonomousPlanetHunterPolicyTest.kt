package com.synthesis

import com.synthesis.engine.xilon.PlanetHunterPolicy as Policy
import org.junit.Assert.*
import org.junit.Test

class AutonomousPlanetHunterPolicyTest {
    private fun lc(sector: Int,tic: Long,release: String="0100"): String =
        "tess2018206045859-s"+sector.toString().padStart(4,'0')+"-"+tic.toString().padStart(16,'0')+"-$release-s_lc.fits"

    @Test fun exactSectorCadenceAndUniqueProductRequired() {
        val x=lc(1,11)
        val input="${x}\n$x\n${lc(1,12)}\n${lc(1,12,"0101")}\n${lc(2,13)}\n${lc(1,14).replace("_lc.fits","_fast-lc.fits")}"
        val row=Policy.index(input,1,1)
        assertEquals(setOf(11L),row.keys)
        assertEquals(x,row.getValue(11).filename)
        assertThrows(IllegalArgumentException::class.java) { Policy.index(input,1,2) }
    }
    @Test fun multiMegabyteIndexKeepsFirstSeenOrderAndRejectsLateAmbiguity() {
        val n = 13_000L
        val input = buildString {
            for (tic in n downTo 1L) {
                append("curl -C - -L --silent --fail -o ").append(lc(97, tic))
                    .append(" https://example.invalid/archive/").append(lc(97, tic)).append('\n')
            }
            append(lc(97, 9L, "0101")).append('\n')
            append(lc(98, n + 1)).append('\n')
        }
        assertTrue(input.length > 2_000_000)
        val rows = Policy.index(input, 97)
        val expected = (n downTo 1L).filterNot { it == 9L }
        assertEquals(expected, rows.keys.toList())
        assertEquals(lc(97, n), rows.getValue(n).filename)
    }

    @Test fun batchIsDeterministicBoundedResumableAndSkipsEb() {
        val a=Policy.index(listOf(22L,13L,19L,15L,4L).joinToString("\n") { lc(1,it) },1,1)
        val b=Policy.index(listOf(22L,19L,4L,13L).joinToString("\n") { lc(2,it) },2,1)
        assertEquals(listOf(4L,19L),Policy.batch(a,b,0) { it!=13L }.map { it.tic })
        assertEquals(listOf(22L),Policy.batch(a,b,19) { it!=13L }.map { it.tic })
        assertTrue(Policy.batch(a,b,22).isEmpty())
    }
    @Test fun ebCatalogueVetoRejectsInvalidOrTruncatedSources() {
        val csv="tess_id,signal_id,bjd0,sectors\n11,1,1000,\"1,2\"\n11,2,1001,1\n22,1,1100,2\n"
        assertEquals(setOf(11L,22L),Policy.ebCatalog(csv,2))
        assertThrows(IllegalArgumentException::class.java) { Policy.ebCatalog(csv,3) }
        assertThrows(IllegalArgumentException::class.java) { Policy.ebCatalog(csv.replace("tess_id","name"),2) }
    }
    @Test fun missingOrPositiveControlsAndEclipseWarningsBlockReview() {
        assertTrue(Policy.repeatPass("REPEATED",3,3,true,0))
        assertFalse(Policy.repeatPass("REPEATED",3,3,false,0))
        assertFalse(Policy.repeatPass("REPEATED",3,3,true,1))
        assertFalse(Policy.repeatPass("REPEATED",3,2,true,0))
        assertFalse(Policy.repeatPass("REPEATED",2,2,true,0))
        assertFalse(Policy.repeatPass("PARTIAL",3,3,true,0))
        assertFalse(Policy.passesVeto(null,0.0))
        assertFalse(Policy.passesVeto(0.0,null))
        assertFalse(Policy.passesVeto(1.0,Double.NaN))
        assertFalse(Policy.passesVeto(4.0,0.1))
        assertFalse(Policy.passesVeto(1.0,3.0))
        assertTrue(Policy.passesVeto(1.0,0.0))
    }

    @Test fun splitAcrossAnyBoundaryAndLateConflictsNeverResurrectAnAmbiguousTic() {
        val x=lc(97,42)
        for (split in 1 until x.length) {
            val text = " ".repeat(65536 - split) + x + lc(97,9) + lc(97,9,"0101") + lc(97,9)
            assertEquals(listOf(42L), Policy.index(text.reader(),97,1).keys.toList())
        }
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            Policy.index(x.reader(),97,1) { throw java.util.concurrent.CancellationException() }
        }
    }
}
