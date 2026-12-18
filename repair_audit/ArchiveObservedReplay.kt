package com.synthesis.data.repository.exoplanet

import com.google.gson.Gson
import com.synthesis.data.remote.dto.ConfirmedExoplanetDto
import com.synthesis.data.remote.dto.KeplerKoiDto
import com.synthesis.data.remote.dto.TessObjectOfInterestDto
import com.synthesis.domain.model.archivePopulationFlags
import java.io.File

/**
 * Standalone JVM replay of the production mapping functions over unmodified NASA TAP JSON.
 * Keep HTTP acquisition separate. Args: directory with PS.json/TOI.json/KOI.json and cache scratch file.
 */
fun main(args: Array<String>) {
    require(args.size == 2)
    val raw = File(args[0]); val gson = Gson()
    fun <T> read(name:String, type: Class<Array<T>>) =
        File(raw,"$name.json").bufferedReader().use { gson.fromJson(it,type).toList() }
    val ps=read("PS",Array<ConfirmedExoplanetDto>::class.java)
    val toi=read("TOI",Array<TessObjectOfInterestDto>::class.java)
    val koi=read("KOI",Array<KeplerKoiDto>::class.java)
    val counts=mapOf("pscomppars" to ps.size,"toi" to toi.size,"cumulative" to koi.size)
    val now=System.currentTimeMillis()
    val p=ps.mapNotNull { mapNasaConfirmed(it,now) }
    val t=toi.mapNotNull { mapNasaToi(it,now) }
    val k=koi.mapNotNull { mapNasaKoi(it,now) }
    check(p.size==ps.size); check(t.none { it.disposition.name in listOf("FP","FA") })
    check(t.size==toi.count { parseNasaTfopwgDisposition(it.tfopwgDisp).name !in listOf("FP","FA") })
    check(k.size==koi.count { it.koiDisposition?.trim()?.uppercase(java.util.Locale.ROOT) !in listOf("FALSE POSITIVE","FALSE ALARM") })
    val merged=mergeNasaArchive(p,t,k)
    val allTois=toi.mapNotNull { toiNumber(it.toi)?.let { n -> "TOI-$n" } }.toSet()
    check(allTois.size==toi.size)
    val receipt=NasaArchiveSnapshot(now,counts,merged,allTois)
    receipt.validate(now)
    val diskFile=File(args[1])
    val disk=NasaArchiveDiskSnapshot(diskFile)
    disk.write(receipt)
    val readBack=checkNotNull(disk.read(System.currentTimeMillis()))
    check(readBack==receipt)
    check(readBack.offlineRows().all { it.isLocalSnapshot && it.archiveRetrievedAtMillis==now })
    check(merged.count { it.ticId=="TIC 260128333" && it.candidateName in listOf("TOI-1338 b","TOI-1338 c") }==2)
    check(merged.none { it.officialToiId in setOf("TOI-2404.02","TOI-2404.03") })
    println("source_counts=$counts mapped_before_crossmatches=${p.size}/${t.size}/${k.size} unique_loaded=${merged.size}")
    println("archive_tables=${merged.groupingBy { it.archiveTable }.eachCount()} disposition=${merged.groupingBy { it.disposition }.eachCount()}")
    println("reference_fields=${merged.sumOf { it.parameterReferences.size }} measured_mass=${merged.count{it.planetMassEarth!=null}} kic=${merged.count{it.kicId!=null}}")
    println("ultrashort_screen=${merged.count { archivePopulationFlags(it).hasScreeningFlag }} single_star_hz_model=${merged.count { archivePopulationFlags(it).inHabitableZone }} cache_bytes=${diskFile.length()}")
    for ((id,r) in listOf("TOI-2459.01" to 2.9531,"TOI-1338.01" to 7.661,"TOI-2404.01" to 4.2523478,"TOI-5171.01" to 10.8171259)) {
        val row=merged.single { it.officialToiId==id }
        check(row.planetRadiusEarth==r) { "Observed sample changed for $id" }
        check(row.parameterReferences["pl_rade"]!=null)
        if(id=="TOI-2459.01") check(row.planetMassEarth==null && row.nasaMassProvenance=="M-R relationship")
        if(id=="TOI-1338.01") check(row.isCircumbinary && row.hzStatus=="UNKNOWN")
        println("$id ${row.candidateName} ${row.ticId} ${row.disposition} ${row.orbitalPeriodDays}d ${row.planetRadiusEarth}R_earth ${row.planetMassEarth}M_earth ${row.equilibriumTempK}K ${row.archiveTable} ${row.parameterReferences["pl_rade"]}")
    }
    println("PASS: exact application Kotlin mapping and durable offline reopening, not Android transport/independent orbital fits")
}
