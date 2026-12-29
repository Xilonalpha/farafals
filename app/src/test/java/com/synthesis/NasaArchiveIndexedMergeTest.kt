package com.synthesis

import com.synthesis.data.remote.dto.ConfirmedExoplanetDto
import com.synthesis.data.remote.dto.KeplerKoiDto
import com.synthesis.data.remote.dto.TessObjectOfInterestDto
import com.synthesis.data.repository.exoplanet.*
import com.synthesis.domain.model.ExoplanetCandidate
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class NasaArchiveIndexedMergeTest {
    @Test fun boundedMergeExactlyMatchesExistingScienceAcrossAmbiguousFixtures() {
        val rng = Random(107)
        val now = 1_700_000_000_000
        repeat(150) {
            val ps = (1..18).map { i ->
                requireNotNull(mapNasaConfirmed(ConfirmedExoplanetDto(plName="Star $i b",
                    ticId="TIC ${rng.nextInt(1,7)}", plOrbPer=10.0 + rng.nextInt(0,12)*0.073,
                    circumbinaryFlag=if (i % 7 == 0) 1 else 0), now))
            }
            val tois = (1..27).map { i ->
                requireNotNull(mapNasaToi(TessObjectOfInterestDto(toi=100.0+i+0.01,
                    tid=rng.nextInt(1,7).toLong(), plOrbPer=10.0 + rng.nextInt(0,12)*0.073,
                    tfopwgDisp=listOf("CP","KP","PC")[i%3]),now))
            }
            val kois = (1..25).map { i ->
                requireNotNull(mapNasaKoi(KeplerKoiDto(kepoiName="K${i.toString().padStart(5,'0')}.01",
                    keplerName="Star ${rng.nextInt(1,20)} b", koiPeriod=10.0 + rng.nextInt(0,12)*0.073,
                    koiDisposition="CONFIRMED"),now))
            }
            val data = mapOf("pscomppars" to ps, "toi" to tois, "cumulative" to kois)
            val index = object : NasaArchiveMergeIndex {
                val used = mutableSetOf<String>()
                val offers = mutableMapOf<String, MutableList<String>>()
                override fun forEach(table:String,visit:(ExoplanetCandidate)->Unit) { data.getValue(table).forEach(visit) }
                override fun forKey(table:String,column:String,key:String,visit:(ExoplanetCandidate)->Unit) {
                    forEach(table) { row ->
                        if ((if(column=="tic") row.ticId.archiveTicDigits() else row.candidateName.archivePlanetNameKey()) == key) visit(row)
                    }
                }
                override fun offerToi(confirmed:String,toi:String) { offers.getOrPut(confirmed){ mutableListOf() }.add(toi) }
                override fun uniqueToi(confirmed:String) = offers[confirmed]?.singleOrNull()?.let { id ->
                    tois.single { it.archiveObjectKey == id }
                }
                override fun useAlias(alias:String) { used.add(alias) }
                override fun aliasUsed(alias:String) = alias in used
                override fun circumbinaryHost(tic:String) = ps.any { it.isCircumbinary && it.ticId.archiveTicDigits() == tic }
            }
            val streamed = mutableListOf<ExoplanetCandidate>()
            mergeNasaArchiveIndexed(index) { streamed.add(it) }
            assertEquals(mergeNasaArchive(ps,tois,kois), streamed)
        }
    }
}
