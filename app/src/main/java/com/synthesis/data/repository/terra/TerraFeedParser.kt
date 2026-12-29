package com.synthesis.data.repository.terra

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.synthesis.domain.model.terra.*
import java.net.URI
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlin.math.*

internal fun JsonElement?.obj(): JsonObject? = this?.takeIf { it.isJsonObject }?.asJsonObject
internal fun JsonElement?.arr(): JsonArray? = this?.takeIf { it.isJsonArray }?.asJsonArray
internal fun JsonElement?.string(): String? = this?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }
    ?.asString?.trim()?.takeIf(String::isNotEmpty)
internal fun JsonElement?.number(): Double? = this?.takeIf { it.isJsonPrimitive }
    ?.let { runCatching { it.asString.toDoubleOrNull() }.getOrNull() }?.takeIf { it.isFinite() }
private fun JsonArray.at(i: Int): JsonElement? = if (i in 0 until size()) get(i) else null
private fun https(value: String?): String? = runCatching {
    val uri=URI(value ?: return null)
    value.takeIf { uri.scheme.equals("https",true) && !uri.host.isNullOrBlank() && uri.userInfo==null }
}.getOrNull()

internal fun utcTime(raw: String?): Instant? {
    val text=raw?.trim()?.replace(' ','T') ?: return null
    return runCatching { Instant.parse(text) }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(text).toInstant() }.getOrNull()
}

// Offsetless interpretations are explicit, source-specific rather than a generic fallback.
private fun providerUtcTime(raw: String?): Instant? = utcTime(raw)
    ?: raw?.trim()?.replace(' ', 'T')?.let {
        runCatching { LocalDateTime.parse(it).toInstant(ZoneOffset.UTC) }.getOrNull()
    }

internal fun parseTerraKp(rows: JsonArray, now: Instant): TerraTimedScalar? =
    rows.mapNotNull { item ->
        val obj=item.obj() ?: return@mapNotNull null
        val time=providerUtcTime(obj["time_tag"].string())?.takeIf { !it.isAfter(now) } ?: return@mapNotNull null
        val value=obj["Kp"].number()?.takeIf { it in 0.0..9.0 } ?: return@mapNotNull null
        time to TerraTimedScalar(value,time.toString())
    }.maxByOrNull { it.first }?.second

internal fun parseTerraWind(rows: JsonArray, now: Instant): TerraTimedScalar? =
    rows.mapNotNull { item ->
        val obj=item.obj() ?: return@mapNotNull null
        val active=obj["active"]?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean
        if (active!=true) return@mapNotNull null
        // The current RTSW JSON does not carry an offset; do not certify its naive time.
        val time=utcTime(obj["time_tag"].string())?.takeIf { !it.isAfter(now) } ?: return@mapNotNull null
        val value=obj["proton_speed"].number()?.takeIf { it>0 } ?: return@mapNotNull null
        val platform=obj["source"].string() ?: return@mapNotNull null
        time to TerraTimedScalar(value,time.toString(),platform)
    }.maxByOrNull { it.first }?.second

/** This endpoint is a bulletin listing, including old and superseded messages. Never call this active alerts. */
internal fun parseTerraBulletins(rows: JsonArray, now: Instant): TerraAlertListing {
    val messages=rows.map { item ->
        val obj=checkNotNull(item.obj()) { "NOAA alert is not an object" }
        val id=checkNotNull(obj["product_id"].string()) { "NOAA bulletin product incomplete" }
        val date=checkNotNull(providerUtcTime(obj["issue_datetime"].string())) { "NOAA bulletin date missing" }
        require(!date.isAfter(now.plusSeconds(60)))
        Triple(id,date,checkNotNull(obj["message"].string()) { "NOAA bulletin text missing" })
    }.distinct()
    return TerraAlertListing(messages.size,messages.maxOfOrNull { it.second }?.toString())
}

internal fun parseTerraUsgsPage(root: JsonObject): List<TerraEarthquake> {
    require(root["type"].string()=="FeatureCollection")
    val rows=checkNotNull(root["features"].arr()) { "USGS features missing" }
    return rows.map { el ->
        val row=checkNotNull(el.obj())
        val id=checkNotNull(row["id"].string()) { "USGS event lacks id" }
        val props=row["properties"].obj()
        val geom=row["geometry"].obj()
        val coords=geom?.get("coordinates").arr()?.takeIf { geom?.get("type").string()=="Point" }
        val lon=coords?.at(0).number()?.takeIf { it in -180.0..180.0 }
        val lat=coords?.at(1).number()?.takeIf { it in -90.0..90.0 }
        val depth=coords?.at(2).number()
        val epoch=props?.get("time").number()?.takeIf { it in 1.0..253402300799999.0 }
        TerraEarthquake(id,props?.get("place").string(),epoch?.toLong()?.let { Instant.ofEpochMilli(it).toString() },
            props?.get("mag").number(),depth,lon,lat,https(props?.get("url").string()),props?.get("type").string())
    }
}

internal suspend fun collectTerraUsgsWindow(
    from: Instant, to: Instant, expected: Int, pageSize: Int = 100,
    requiredMinimumMagnitude: Double? = null,
    readPage: suspend (offset: Int, limit: Int) -> List<TerraEarthquake>
): TerraUsgsWindow {
    require(from<to && expected in 0..20_000 && pageSize in 1..1_000)
    require(requiredMinimumMagnitude?.isFinite() != false)
    val ids=hashSetOf<String>()
    val all=ArrayList<TerraEarthquake>(expected)
    var pages=0
    var priorTime=to
    while(all.size<expected) {
        val n=minOf(pageSize,expected-all.size)
        val rows=readPage(all.size+1,n)
        check(rows.size==n) { "USGS page is incomplete" }
        require(rows.all { ids.add(it.id) }) { "USGS returned duplicate ids" }
        for(event in rows) {
            val time=event.dateUtc?.let(::utcTime)
            require(time != null && time in from..to) {
                "USGS event origin time missing, invalid, or outside requested window"
            }
            require(time <= priorTime) { "USGS event order changed" }
            priorTime=time
        }
        if (requiredMinimumMagnitude != null) {
            require(rows.all { event ->
                event.eventType == "earthquake" && event.magnitude?.let {
                    it.isFinite() && it >= requiredMinimumMagnitude
                } == true
            }) { "USGS catalog row does not establish requested event type or minimum magnitude" }
        }
        all.addAll(rows)
        pages++
    }
    // A multiple-page USGS query has no atomic snapshot ID. Equal counts
    // alone do not prove that the population did not change; verify the
    // exact ordered rows again before returning the completed window.
    if(pages>1) {
        var offset=0
        while(offset<all.size) {
            val n=minOf(pageSize,all.size-offset)
            check(readPage(offset+1,n)==all.subList(offset,offset+n)) {
                "USGS catalog changed during population verification"
            }
            offset+=n
        }
    }
    return TerraUsgsWindow(from.toString(),to.toString(),all,pages)
}

private data class GeometryStamp(val time: Instant, val kind: String, val point: Pair<Double,Double>?)
private fun pair(coordinates: JsonArray?): Pair<Double,Double>? {
    val lon=coordinates?.at(0).number()?.takeIf { it in -180.0..180.0 } ?: return null
    val lat=coordinates?.at(1).number()?.takeIf { it in -90.0..90.0 } ?: return null
    return lon to lat
}
private fun eonetGeometry(obj: JsonObject?): GeometryStamp? {
    if (obj==null) return null
    val date=utcTime(obj["date"].string()) ?: return null
    val type=obj["type"].string() ?: return null
    val cs=obj["coordinates"].arr() ?: return null
    val point=if (type=="Point") pair(cs) ?: return null else null
    fun ring(x: JsonElement): Boolean {
        val vertices=x.arr()?.map { pair(it.arr()) } ?: return false
        return vertices.size>=4 && vertices.all { it!=null } && vertices.first()==vertices.last()
    }
    val valid=when(type){
        "Point" -> point!=null
        "Polygon" -> cs.size()>0 && cs.all(::ring)
        "MultiPolygon" -> cs.size()>0 && cs.all { it.arr()?.let { p -> p.size()>0 && p.all(::ring) }==true }
        "LineString" -> cs.size()>=2 && cs.all { pair(it.arr())!=null }
        else -> false
    }
    return if (valid) GeometryStamp(date,type,point) else null
}

internal fun parseTerraEonet(
    root: JsonObject, fromUtcDay: String, toUtcDay: String
): TerraEonetWindow {
    val from=LocalDate.parse(fromUtcDay).atStartOfDay().toInstant(ZoneOffset.UTC)
    val endExclusive=LocalDate.parse(toUtcDay).plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC)
    require(from < endExclusive)
    val events=checkNotNull(root["events"].arr()) { "NASA EONET events missing" }
    val ids=hashSetOf<String>()
    val parsed=events.map { el ->
        val obj=checkNotNull(el.obj())
        val id=checkNotNull(obj["id"].string()) { "NASA EONET id missing" }
        require(ids.add(id)) { "NASA EONET duplicate id $id" }
        val title=checkNotNull(obj["title"].string()) { "NASA EONET title missing" }
        val category=obj["categories"].arr()?.mapNotNull { it.obj()?.get("title").string() }.orEmpty().distinct().joinToString(", ")
        val closed=utcTime(obj["closed"].string())
        val isOpen=when { closed!=null -> false; obj.has("closed") && obj["closed"].isJsonNull -> true; else -> null }
        val sources=obj["sources"].arr()?.mapNotNull { it.obj() }.orEmpty()
        val originalShapes=obj["geometry"].arr()?.toList().orEmpty()
        val stamps=originalShapes.mapNotNull { eonetGeometry(it.obj()) }
        // EONET returns full event histories even when filtering by date.
        val inWindow=stamps.filter { it.time >= from && it.time < endExclusive }
        require(stamps.isEmpty() || inWindow.isNotEmpty()) { "EONET dated geometry outside requested window" }
        val latest=inWindow.maxByOrNull { it.time }
        EonetEvent(title,category.ifBlank{"N/A"},latest?.time?.toString() ?: "N/A",
            https(obj["link"].string()) ?: "https://eonet.gsfc.nasa.gov/",
            id=id, latitude=latest?.point?.second, longitude=latest?.point?.first,
            isOpen=isOpen,closedAtUtc=closed?.toString(),sourceIds=sources.mapNotNull { it["id"].string() }.distinct(),
            sourceUrls=sources.mapNotNull { https(it["url"].string()) }.distinct(),
            geometryType=latest?.kind,verifiedGeometryCount=stamps.size,invalidGeometryCount=originalShapes.size-stamps.size)
    }.sortedWith(compareByDescending<EonetEvent> { utcTime(it.date) ?: Instant.MIN }.thenBy { it.id })
    return TerraEonetWindow(fromUtcDay,toUtcDay,parsed)
}

internal fun parseTerraMarine(root: JsonObject, requestedLat: Double, requestedLon: Double,
                             now: Instant): TerraMarineSample? {
    if (requestedLat !in -90.0..90.0 || requestedLon !in -180.0..180.0) return null
    val current=root["current"].obj() ?: return null
    val units=root["current_units"].obj() ?: return null
    fun converted(name: String, unit: String) = current[name].number()?.takeIf { units[name].string()==unit }
    val wave=converted("wave_height","m")?.takeIf { it>=0 }
    val period=converted("wave_period","s")?.takeIf { it>0 }
    val temp=converted("sea_surface_temperature","°C")
    val rawSpeed=current["ocean_current_velocity"].number()?.takeIf { it>=0 }
    val speed=when(units["ocean_current_velocity"].string()){
        "m/s" -> rawSpeed
        "km/h" -> rawSpeed?.div(3.6)
        "kn" -> rawSpeed?.times(1852.0/3600.0)
        else -> null
    }
    if (root["utc_offset_seconds"].number()!=0.0 || root["timezone"].string() !in setOf("GMT","UTC") ||
        units["time"].string()!="iso8601" || units["interval"].string()!="seconds") return null
    val interval=current["interval"].number()?.takeIf { it in 1.0..3600.0 && it==it.toLong().toDouble() }
        ?.toLong() ?: return null
    val timeText=current["time"].string()
    val utc=(utcTime(timeText)?.takeIf {
        runCatching { OffsetDateTime.parse(timeText).offset==ZoneOffset.UTC }.getOrDefault(false)
    } ?: runCatching { LocalDateTime.parse(timeText).toInstant(ZoneOffset.UTC) }.getOrNull()) ?: return null
    // "Current" is a model validity timestamp, not an observation or model issuance time.
    if (utc>now || Duration.between(utc, now)>Duration.ofSeconds(2*interval)) return null
    val latitude=root["latitude"].number()?.takeIf { it in -90.0..90.0 } ?: return null
    val longitude=root["longitude"].number()?.takeIf { it in -180.0..180.0 } ?: return null
    val a=sin(Math.toRadians(latitude-requestedLat)/2).pow(2) +
        cos(Math.toRadians(latitude))*cos(Math.toRadians(requestedLat))*
        sin(Math.toRadians(longitude-requestedLon)/2).pow(2)
    // Provider gives the grid-cell centre, not exact coordinates; 100 km is a local
    // plausibility guard allowing sea-cell selection, never an accuracy guarantee.
    if (2*6371.0088*asin(sqrt(a.coerceIn(0.0,1.0)))>100.0) return null
    if (listOf(wave,period,temp,speed).all { it==null }) return null
    return TerraMarineSample(wave,period,temp,speed,utc.toString(),latitude,longitude)
}

internal fun recentEnough(observedAtUtc: String, now: Instant, maxAge: Duration): Boolean =
    utcTime(observedAtUtc)?.let { it<=now && Duration.between(it,now)<=maxAge } == true

/** GOES XRS-B long-band irradiance in W/m², not the interleaved short band. */
internal fun parsePrimaryGoesLongBand(rows: JsonArray, now: Instant): TerraTimedScalar? =
    rows.mapNotNull { item ->
        val entry = item.obj() ?: return@mapNotNull null
        if (entry["energy"].string() != "0.1-0.8nm") return@mapNotNull null
        val time = utcTime(entry["time_tag"].string())?.takeIf { !it.isAfter(now) }
            ?: return@mapNotNull null
        val flux = entry["flux"].number()?.takeIf { it > 0.0 } ?: return@mapNotNull null
        time to TerraTimedScalar(flux, time.toString())
    }.maxByOrNull { it.first }?.second
