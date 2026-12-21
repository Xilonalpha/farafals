package com.synthesis

import com.synthesis.data.remote.dto.ConfirmedExoplanetDto
import com.synthesis.data.remote.dto.KeplerKoiDto
import com.synthesis.data.repository.exoplanet.*
import com.synthesis.domain.model.ExoplanetCatalogSource
import com.synthesis.domain.model.TfopwgDisposition
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class NasaArchiveCatalogIngestTest {
    @Test fun boundedPageCollectorForwardsLastKeyAndReturnsOnlyExpectedCompleteSnapshot() =
        runBlocking {
            val cursors = mutableListOf<String?>()
            val rows = collectVerifiedArchivePages(5, pageSize=2, key={ row: String -> row }) { after ->
                cursors += after
                when (after) {
                    null -> listOf("A b", "A c")
                    "A c" -> listOf("B b", "B c")
                    "B c" -> listOf("C b")
                    else -> error("Bad cursor: $after")
                }
            }
            assertEquals(listOf(null,"A c","B c"),cursors)
            assertEquals(listOf("A b","A c","B b","B c","C b"),rows)
        }

    @Test fun visitsInPageOrderAndRejectsOverBudgetBeforeFetchingAnything() = runBlocking {
        val observations = mutableListOf<String>()
        visitVerifiedArchivePages(3, pageSize=2, key={ it: String -> it },
            visit={ observations.add(it) }) { after ->
            if (after == null) listOf("A", "B") else {
                assertEquals(listOf("A", "B"), observations)
                listOf("C")
            }
        }
        assertEquals(listOf("A", "B", "C"), observations)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                visitVerifiedArchivePages(MAX_IN_MEMORY_ARCHIVE_ROWS_PER_TABLE + 1, key={ it: String -> it },
                    visit={ fail("Unadmitted rows cannot enter a snapshot") }) {
                    fail("Over-budget table must not be fetched")
                    emptyList()
                }
            }
        }
        Unit
    }

    @Test fun toiPaginationUsesRawTextKeyInTapLexicalOrder() = runBlocking {
        // Observed TAP cursor order. Numeric conversion would place 105.01 first.
        val seen = mutableListOf<String?>()
        val fixture = listOf("1048.01", "1049.01", "105.01", "1050.01")
        val collected = collectVerifiedArchivePages(4,pageSize=2,key={ it: String -> it }) {
            seen += it
            if (it == null) fixture.take(2) else fixture.drop(2)
        }
        assertEquals(fixture,collected)
        assertEquals(listOf(null,"1049.01"),seen)
    }

    @Test fun partialDuplicateAndOverlongPagesAreRejected() {
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                collectVerifiedArchivePages(3, pageSize=2, key={ it: String -> it }) {
                    if (it == null) listOf("A b","A c") else emptyList()
                }
            }
        }
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                collectVerifiedArchivePages(3, pageSize=2, key={ it: String -> it }) {
                    if (it == null) listOf("A b","A c") else listOf("A b")
                }
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking {
                collectVerifiedArchivePages(2, pageSize=2, key={ it: String -> it }) {
                    listOf("A b","A c","A d")
                }
            }
        }
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                collectVerifiedArchivePages(1, pageSize=2, key={ _: String -> null }) { listOf("row") }
            }
        }
    }

    @Test fun queryUsesStableEscapedKeysetAndTransportPageLimitNotAdqlTop() {
        val q = archivePageQuery("pscomppars","pl_name", "pl_name,hostname", "O'Brien b")
        assertTrue(q.contains("pl_name > 'O''Brien b'"))
        assertTrue(q.endsWith("order by pl_name asc", ignoreCase=true))
        assertFalse(Regex("\\btop\\b",RegexOption.IGNORE_CASE).containsMatchIn(q))
        assertEquals("2404.01",toiNumber(2404.01))
        assertEquals("5171.10",toiNumber(5171.1))
        assertNull(toiNumber(2459.001))
        assertNull(toiNumber(Double.NaN))
    }

    @Test fun nasaArchiveUnitsAndSourceIdentitiesDoNotCross() {
        val time=1_798_900_000_000L
        val ps=requireNotNull(mapNasaConfirmed(ConfirmedExoplanetDto(plName="TOI-2459 b",
            hostName="TOI-2459",ticId="TIC 192790476",
            discFacility="Transiting Exoplanet Survey Satellite (TESS)", plOrbPer=19.104718,
            plTranDur=3.0,plTranDep=0.25,plRadE=2.9531,plEqt=445.01,plBmassE=9.03,
            plBmassProv="M-R relationship",
            radiusReference="<a refstr=MISTRY href=https://ui.adsabs.harvard.edu/abs/2023AJ....166....9M/abstract target=ref>Mistry et al. 2023</a>",
            massReference="<a refstr=CALCULATED_VALUE href=/docs/pscp_calc.html target=_blank>Calculated Value</a>"
        ),time))
        assertEquals("TIC 192790476",ps.ticId)
        assertEquals("TOI-2459",ps.starName)
        assertEquals("PS:toi-2459 b",ps.archiveObjectKey)
        assertEquals("PSCompPars",ps.archiveTable)
        assertEquals(time,ps.archiveRetrievedAtMillis)
        assertEquals(ExoplanetCatalogSource.TESS,ps.catalogSource)
        assertEquals(TfopwgDisposition.CONFIRMED,ps.disposition)
        assertEquals(2500.0,ps.transitDepthPpm!!,0.0)
        assertEquals(3.0,ps.transitDurationHours!!,0.0)
        assertNull(ps.planetMassEarth)
        assertEquals("M-R relationship",ps.nasaMassProvenance)
        assertTrue(ps.parameterReferences.getValue("pl_rade").contains("https://ui.adsabs.harvard.edu/"))
        assertTrue(ps.parameterReferences.getValue("pl_bmasse").contains("https://exoplanetarchive.ipac.caltech.edu/docs/pscp_calc.html"))

        val cb = requireNotNull(mapNasaConfirmed(ConfirmedExoplanetDto(plName="TOI-1338 b",
            hostName="TOI-1338 A",ticId="TIC 260128333",plOrbPer=95.4001,
            circumbinaryFlag=1,plBmassE=11.3,plBmassProv="Mass",plInsol=1.0,stTeff=5772.0),time))
        assertTrue(cb.isCircumbinary)
        assertEquals("UNKNOWN",cb.hzStatus)
        assertEquals(11.3,cb.planetMassEarth!!,0.0)
        assertFalse(cb.isInHabitableZone)
        val missing = requireNotNull(mapNasaConfirmed(ConfirmedExoplanetDto(plName="Planet b",
            hostName="Host name but no TIC", plTranDep=101.0,plRadE=Double.NaN),time))
        assertEquals("",missing.ticId)
        assertNull(missing.transitDepthPpm)
        assertNull(missing.earthSimilarityIndex)

        val koi = requireNotNull(mapNasaKoi(KeplerKoiDto(kepoiName="K00042.01",kepId=123456,
            koiDisposition="CANDIDATE",koiDepth=2500.0,koiDuration=3.0,koiKepmag=14.1),time))
        assertEquals("KIC 123456",koi.kicId)
        assertEquals("",koi.ticId)
        assertEquals("KOI:K00042.01",koi.archiveObjectKey)
        assertEquals(2500.0,koi.transitDepthPpm!!,0.0)
        assertEquals(3.0,koi.transitDurationHours!!,0.0)
        assertNull(koi.stellarTessMagnitude)
        assertNull(mapNasaKoi(KeplerKoiDto(kepoiName="K00042.02",koiDisposition="FALSE POSITIVE"),time))
    }

    @Test fun mergeUsesStatusAndUniqueConsistentPeriodNotHostOrNameAlone() {
        val time=1L
        fun confirmed(name:String,p:Double) = requireNotNull(mapNasaConfirmed(
            ConfirmedExoplanetDto(plName=name,ticId="TIC 192790476",plOrbPer=p),time))
        val first=confirmed("TOI-2459 b",19.104718)
        val second=confirmed("TOI-2459 c",31.0)
        val ambiguous=confirmed("TOI-2459 d",19.15)
        val alias=first.copy(disposition=TfopwgDisposition.CP, officialToiId="2459.01",
            archiveTable="TOI",archiveObjectKey="TOI:2459.01",orbitalPeriodDays=19.1047019)
        val pendingSameHost=alias.copy(disposition=TfopwgDisposition.PC, officialToiId="2459.02",
            archiveObjectKey="TOI:2459.02",orbitalPeriodDays=31.0)
        val merged=mergeNasaArchive(listOf(first,second),listOf(alias,pendingSameHost),emptyList())
        assertEquals(3,merged.size)
        assertEquals("2459.01",merged.single { it.candidateName=="TOI-2459 b" && it.archiveTable=="PSCompPars" }.officialToiId)
        assertTrue(merged.any { it.archiveObjectKey=="TOI:2459.02" && it.disposition==TfopwgDisposition.PC })
        assertNull(merged.single { it.archiveObjectKey==second.archiveObjectKey }.officialToiId)
        val ambiguousResult=mergeNasaArchive(listOf(first,ambiguous),listOf(alias),emptyList())
        assertEquals(3,ambiguousResult.size)
        assertTrue(ambiguousResult.any { it.archiveObjectKey==alias.archiveObjectKey })
        val duplicateMatch = mergeNasaArchive(listOf(first),listOf(alias,alias.copy(
            officialToiId="2459.03",archiveObjectKey="TOI:2459.03")),emptyList())
        assertEquals(3,duplicateMatch.size)
        assertNull(duplicateMatch.single { it.archiveTable=="PSCompPars" }.officialToiId)
    }
}
