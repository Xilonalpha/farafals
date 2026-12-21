package com.synthesis.service.worker

import com.synthesis.engine.xilon.HunterEphemeris
import com.synthesis.engine.xilon.HunterTceMatcher
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HunterExoMastTest {
    private val tic = 231717326L
    private val s64 = HunterExoMast.Ref("s0064-s0064", 1)
    // Measured by the unchanged local Kotlin FITS/BLS engine on MAST Sector 64.
    private val local = HunterEphemeris(tic, 2.332634189866285, 3041.454091313337, 1.7494756423997138)
    private val a = 3041.1169527780826
    private val b = 3150.112816016066
    private fun fixture(name: String) = requireNotNull(javaClass.getResource("/hunter/tic231717326/$name")).readText()
    private fun reference() = HunterExoMast.ephemeris(fixture("s0064-s0064-tce1.json"), tic, s64)

    @Test fun archived2023SignalIsRedetected() {
        val refs = HunterExoMast.list(fixture("list.json"))
        assertTrue(s64 in refs)
        assertEquals(8, refs.size)
        val ephemerides = refs.map { HunterExoMast.ephemeris(fixture("${it.span}-tce${it.number}.json"), tic, it) }
        assertEquals(2.3329365107184397, reference().periodDays, 0.0)
        val match = requireNotNull(HunterTceMatcher.compare(local, reference(), a, b))
        assertEquals(1, match.multiplier)
        assertTrue(ephemerides.any { HunterTceMatcher.compare(local, it, a, b) != null })
    }

    @Test fun aliasesRequirePhaseAndIdentity() {
        val official = reference()
        for (alias in 2..3) {
            assertEquals(alias, HunterTceMatcher.compare(official.copy(periodDays = official.periodDays * alias), official, a, b)?.multiplier)
            assertEquals(alias, HunterTceMatcher.compare(official.copy(periodDays = official.periodDays / alias), official, a, b)?.multiplier)
        }
        assertNull(HunterTceMatcher.compare(local.copy(tic = tic + 1), official, a, b))
        assertNull(HunterTceMatcher.compare(local.copy(epochBtjd = local.epochBtjd + official.periodDays / 4), official,a,b))
        assertNull(HunterTceMatcher.compare(local.copy(periodDays = official.periodDays * 1.005), official,a,a+400))
    }

    @Test fun conservesTheMeaningOfEachOutcome() {
        assertEquals(HunterStatus.Kind.TCE_REDETECTED, HunterExoMast.disposition(1, 0, 0))
        assertEquals(HunterStatus.Kind.TCE_REDETECTED, HunterExoMast.disposition(1, 1, 1))
        assertEquals(HunterStatus.Kind.KNOWN_UNCONFIRMED, HunterExoMast.disposition(0, 1, 0))
        assertEquals(HunterStatus.Kind.CATALOGUED_HOST, HunterExoMast.disposition(0, 1, 1))
        assertEquals(HunterStatus.Kind.NO_CATALOG_MATCH, HunterExoMast.disposition(0, 0, 0))
    }

    @Test fun malformedOrWrongMetadataCannotBecomeNoMatch() {
        assertTrue(HunterExoMast.list("""{"TCE":[]}""").isEmpty())
        fun invalid(block: () -> Unit) {
            try { HunterExoMast.parseChecked(block); fail("Invalid archive data accepted") }
            catch (_: IllegalArgumentException) { }
        }
        invalid { HunterExoMast.list("{}") }
        invalid { HunterExoMast.list("""{"TCE":["s0064-s0064:WRONG"]}""") }
        invalid { HunterExoMast.ephemeris(fixture("s0064-s0064-tce1.json"), tic + 1, s64) }
        invalid { HunterExoMast.ephemeris(fixture("s0064-s0064-tce1.json"), tic, s64.copy(number = 2)) }
        invalid {
            val x = JSONObject(fixture("s0064-s0064-tce1.json"))
            x.getJSONObject("DV Data Header").put("TIMESYS", "UTC")
            HunterExoMast.ephemeris(x.toString(), tic, s64)
        }
        invalid {
            val x = JSONObject(fixture("s0064-s0064-tce1.json"))
            x.getJSONObject("DV Data Header").put("TIMEREF", "LOCAL")
            HunterExoMast.ephemeris(x.toString(), tic, s64)
        }
    }
}
