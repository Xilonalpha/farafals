package com.synthesis.data.repository.terra

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.synthesis.domain.model.terra.TerraFeedOrigin
import com.synthesis.domain.model.terra.TerraUsgsWindow
import kotlinx.coroutines.runBlocking
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

/** Observed-provider payload replay; source time is passed explicitly for reproducibility. */
fun main(args:Array<String>)=runBlocking {
    require(args.size==3) { "ARGS: raw-dir UTC-timestamp cache-scratch-dir" }
    val raw=File(args[0]); val end=Instant.parse(args[1])
    val storage=TerraFeedFiles(File(args[2]))
    fun row(name:String)=File(raw,"$name.json").reader().use(JsonParser::parseReader)
    val from=end.minusSeconds(30*86400)
    val count=row("usgs_before").asJsonObject["count"].asInt
    check(count==row("usgs_after").asJsonObject["count"].asInt)
    val usgs=collectTerraUsgsWindow(from,end,count) { offset,_ ->
        parseTerraUsgsPage(row("usgs_page_%03d".format(java.util.Locale.ROOT,(offset-1)/100+1)).asJsonObject)
    }
    check(usgs.events.size==count)
    storage.write("usgs",usgs,end)
    val cached=checkNotNull(storage.read("usgs",TerraUsgsWindow::class.java,end))
    check(cached.origin==TerraFeedOrigin.CACHE && cached.value==usgs)
    println("USGS ${usgs.events.size} unique ${usgs.pages} pages; depths>=300km ${usgs.deepCount}; missing depths ${usgs.missingDepth}; cache round trip exact.")
    val day=end.atOffset(ZoneOffset.UTC).toLocalDate()
    val eonet=parseTerraEonet(row("eonet").asJsonObject,day.minusDays(29).toString(),day.toString())
    val missingCats=eonet.events.count { it.category=="N/A" }
    val missingSources=eonet.events.count { it.sourceIds.isEmpty() }
    val unvalidatedGeometry=eonet.events.sumOf { it.invalidGeometryCount }
    val validated=eonet.events.sumOf { it.verifiedGeometryCount }
    check(eonet.events.map{it.id}.toSet().size==eonet.events.size)
    println("EONET ${eonet.events.size} unique; ${eonet.events.groupingBy { it.isOpen }.eachCount()}; geometry valid=$validated missing/invalid=$unvalidatedGeometry; categories missing=$missingCats sources missing=$missingSources")
    eonet.events.take(2).forEach { println("EONET example ${it.id} ${it.category} ${it.date} ${it.geometryType} ${it.latitude} ${it.longitude} ${it.sourceIds} closed=${it.closedAtUtc}") }
    // NOAA observations may post after the exact Earth window; allow one minute to acquire each independent feed.
    val readAt=end.plusSeconds(60)
    val kp=checkNotNull(parseTerraKp(row("kp").asJsonArray,readAt))
    val wind=checkNotNull(parseTerraWind(row("rtsw").asJsonArray,readAt))
    val bulletins=parseTerraBulletins(row("alerts").asJsonArray,readAt)
    check(recentEnough(kp.observedAtUtc,readAt,Duration.ofHours(8)))
    check(recentEnough(wind.observedAtUtc,readAt,Duration.ofMinutes(30)))
    println("NOAA Kp=$kp wind km/s=$wind bulletin payload (not active)=$bulletins")
    val marine=checkNotNull(parseTerraMarine(row("marine").asJsonObject))
    println("Open-Meteo MODEL $marine")
    println("PASS: production Kotlin parser/scope/cache against real provider HTTP responses")
}
