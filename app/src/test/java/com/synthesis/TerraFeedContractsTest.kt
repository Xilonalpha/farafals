package com.synthesis

import com.google.gson.JsonParser
import com.synthesis.data.repository.terra.*
import com.synthesis.domain.model.terra.TerraEarthquake
import com.synthesis.domain.model.terra.TerraFeedOrigin
import com.synthesis.domain.model.terra.TerraTimedScalar
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Duration
import java.time.Instant

class TerraFeedContractsTest {
    @get:Rule val folder=TemporaryFolder()
    private val now=Instant.parse("2026-12-18T22:25:00Z")
    private fun array(s:String)=JsonParser.parseString(s).asJsonArray
    private fun obj(s:String)=JsonParser.parseString(s).asJsonObject

    @Test fun noaaObjectArraySelectsLatestUsableKpByUtcNotPosition() {
        val records=array("""[
            {"time_tag":"2026-12-18T21:00:00","Kp":3.67},
            {"time_tag":"2026-12-18T22:00:00Z","Kp":null},
            {"time_tag":"2026-12-19T00:00:00Z","Kp":9.0},
            {"time_tag":"2026-12-18 00:00:00","Kp":0.0}
        ]""")
        val kp=checkNotNull(parseTerraKp(records,now))
        assertEquals(3.67,kp.value,0.0)
        assertEquals("2026-12-18T21:00:00Z",kp.observedAtUtc)
        assertTrue(recentEnough(kp.observedAtUtc,now,Duration.ofHours(8)))
        assertNull(parseTerraKp(array("""[{"time_tag":"2026-12-18T20:00:00","Kp":10}]"""),now))
    }

    @Test fun noaaRtswSelectsTrustedActiveSpacecraftAndCorrectSpeedField() {
        val observations=array("""[
            {"time_tag":"2026-12-18T22:24:11","active":true,"source":"IMAP","proton_speed":950.0},
            {"time_tag":"2026-12-18T22:23:00Z","active":true,"source":"SOLAR1","proton_speed":337.7,"proton_density":4.1},
            {"time_tag":"2026-12-18T22:24:00Z","active":true,"source":"SOLAR1","proton_speed":null},
            {"time_tag":"2026-12-18T21:20:00Z","active":true,"source":"ACE","proton_speed":412.0}
        ]""")
        val newest=checkNotNull(parseTerraWind(observations,now))
        assertEquals("SOLAR1",newest.platform)
        assertEquals(337.7,newest.value,0.0)
        assertFalse(recentEnough("2026-12-18T21:20:00Z",now,Duration.ofMinutes(30)))
    }

    @Test fun noaaBulletinCountIsDeliveredHistoryAndEmptyIsDistinguishedFromInvalid() {
        val a=parseTerraBulletins(array("""[
            {"product_id":"A20F","issue_datetime":"2026-12-18 14:57:31.720","message":"Historical test bulletin"},
            {"product_id":"A20F","issue_datetime":"2026-12-18 14:57:31.720","message":"Historical test bulletin"}
        ]"""),now)
        assertEquals(1,a.bulletinCount)
        assertEquals("2026-12-18T14:57:31.720Z",a.latestIssuedAtUtc)
        assertEquals(0,parseTerraBulletins(array("[]"),now).bulletinCount)
        assertThrows(IllegalStateException::class.java) { parseTerraBulletins(array("[{}]"),now) }
    }

    @Test fun usgsCompleteWindowCrossesOldHundredRowLimitAndRetainsMissingDepth()=runBlocking {
        val offsets=mutableListOf<Int>()
        val window=collectTerraUsgsWindow(now.minusSeconds(30),now,205){offset,limit ->
            offsets+=offset
            (offset until offset+limit).map { i ->
                TerraEarthquake("quake$i",null,now.toString(),4.5,
                    if(i==130) null else if(i==201) 300.0 else 45.0,null,null,null)
            }
        }
        assertEquals(listOf(1,101,201,1,101,201),offsets)
        assertEquals(205,window.events.size)
        assertEquals(3,window.pages)
        assertEquals(1,window.deepCount)
        assertEquals(1,window.missingDepth)
        assertTrue(collectTerraUsgsWindow(now.minusSeconds(1),now,0) { _,_-> error("no page") }.events.isEmpty())
    }

    @Test fun usgsRejectsSameCountPopulationOrMagnitudeChangesAndTimeDisorder() = runBlocking {
        fun row(id:String,time:Instant,mag:Double=4.5)=
            TerraEarthquake(id,null,time.toString(),mag,null,null,null,null,"earthquake")
        val newest=row("one",now)
        val second=row("two",now.minusSeconds(1))
        for(changed in listOf(second.copy(id="replacement"),second.copy(magnitude=5.1))) {
            var calls=0
            val result=runCatching {
                collectTerraUsgsWindow(now.minusSeconds(30),now,2,pageSize=1,requiredMinimumMagnitude=4.5) { _,_ ->
                    listOf(when(calls++) { 0,2 -> newest; 1 -> second; else -> changed })
                }
            }
            assertTrue(result.exceptionOrNull() is IllegalStateException)
        }
        val misordered=runCatching {
            collectTerraUsgsWindow(now.minusSeconds(30),now,2,pageSize=2) { _,_ ->
                listOf(second,newest)
            }
        }
        assertTrue(misordered.exceptionOrNull() is IllegalArgumentException)
    }

    @Test fun usgsGeojsonUsesLongitudeLatitudeAndDepthKmAndRejectsBadPopulation() {
        val row=parseTerraUsgsPage(obj("""{"type":"FeatureCollection","features":[
            {"id":"abc","geometry":{"type":"Point","coordinates":[-150,40,301.7]},"properties":{"time":1797632600000,"mag":4.6,"place":"Source location"}},
            {"id":"def","geometry":{"type":"Point","coordinates":[150,-40,null]},"properties":{"time":1797632500000}}
        ]}"""))
        assertEquals(-150.0,row[0].longitude!!,0.0)
        assertEquals(40.0,row[0].latitude!!,0.0)
        assertEquals(301.7,row[0].depthKm!!,0.0)
        assertNull(row[1].depthKm)
        assertThrows(IllegalStateException::class.java) {
            runBlocking { collectTerraUsgsWindow(now.minusSeconds(20),now,2){_,_-> row.take(1) } }
        }
    }

    @Test fun usgsCompleteWindowRequiresVerifiableInclusiveOriginTimes() = runBlocking {
        val from = now.minusSeconds(30)
        fun event(time: String?) = TerraEarthquake("event", null, time, 4.5, null, null, null, null)
        for (invalid in listOf(null, "unparseable", from.minusMillis(1).toString(), now.plusMillis(1).toString())) {
            val result = runCatching { collectTerraUsgsWindow(from, now, 1) { _,_ -> listOf(event(invalid)) } }
            assertTrue(result.exceptionOrNull() is IllegalArgumentException)
        }
        for (boundary in listOf(from, now)) {
            val result = collectTerraUsgsWindow(from, now, 1) { _,_ -> listOf(event(boundary.toString())) }
            assertEquals(1, result.events.size)
        }
    }

    @Test fun countedEarthquakeScopeRejectsWrongTypeOrMissingMagnitude() = runBlocking {
        fun event(magnitude: Double?, type: String?) =
            TerraEarthquake("event", null, now.toString(), magnitude, null, null, null, null, type)
        for (invalid in listOf(event(5.0, "explosion"), event(null, "earthquake"), event(4.49, "earthquake"))) {
            assertTrue(runCatching {
                collectTerraUsgsWindow(now.minusSeconds(1),now,1,requiredMinimumMagnitude=4.5) { _,_ -> listOf(invalid) }
            }.isFailure)
        }
        assertEquals(1,collectTerraUsgsWindow(now.minusSeconds(1),now,1,requiredMinimumMagnitude=4.5) { _,_ ->
            listOf(event(4.5, "earthquake"))
        }.events.size)
    }

    @Test fun eonetVerifiesEachGeometryAndDoesNotInventPolygonCentroidOrStatus() {
        val parsed=parseTerraEonet(obj("""{"events":[
            {"id":"EONET_A","title":"A","link":"https://eonet.gsfc.nasa.gov/api/v3/events/EONET_A","closed":"2026-12-18T12:00:00Z",
            "categories":[{"title":"Storm"}],"sources":[{"id":"SOURCE","url":"https://example.com/a"}],
            "geometry":[{"type":"Point","date":"2026-12-17T10:00:00Z","coordinates":[21.5,35.8]},
              {"type":"Polygon","date":"2026-12-18T13:00:00Z","coordinates":[[[21,36],[22,36],[22,37],[21,36]]]},
              {"type":"Point","date":"2026-12-18T14:00:00Z","coordinates":[400,35]}]},
            {"id":"EONET_B","title":"B","closed":null,"geometry":[{"type":"Point","date":"2026-12-18T10:00:00Z","coordinates":[-55,32]}]},
            {"id":"EONET_C","title":"C","geometry":[]}
        ]}"""),"2026-11-19","2026-12-18")
        assertEquals(3,parsed.events.size)
        val a=parsed.events.first()
        assertEquals("Storm",a.category);assertEquals(false,a.isOpen);assertEquals("Polygon",a.geometryType)
        assertNull(a.latitude);assertNull(a.longitude);assertEquals(2,a.verifiedGeometryCount);assertEquals(1,a.invalidGeometryCount)
        assertEquals(listOf("SOURCE"),a.sourceIds)
        assertEquals(true,parsed.events[1].isOpen)
        assertEquals(-55.0,parsed.events[1].longitude!!,0.0)
        assertNull(parsed.events[2].isOpen)
        assertEquals("N/A",parsed.events[2].date)
    }

    @Test fun eonetNeverSelectsHistoryOutsideInclusiveRequestedDays() {
        val event="""{"events":[{"id":"A","title":"A","geometry":[
           {"type":"Point","date":"2026-12-01T22:30:00-02:00","coordinates":[10,20]},
           {"type":"Point","date":"2026-12-04T00:00:00Z","coordinates":[11,21]},
           {"type":"Point","date":"2026-12-03T23:59:59","coordinates":[12,22]}]}]}"""
        val result=parseTerraEonet(obj(event),"2026-12-02","2026-12-03").events.single()
        assertEquals("2026-12-02T00:30:00Z",result.date)
        assertThrows(IllegalArgumentException::class.java) {
            parseTerraEonet(obj(event),"2026-11-28","2026-11-30")
        }
    }

    @Test fun oceanCurrentSpeedConvertsOriginalProviderUnitAndUnknownStaysMissing() {
        val raw="""{"latitude":11.375,"longitude":142.20836,"utc_offset_seconds":0,"timezone":"GMT",
            "current":{"interval":900,"ocean_current_velocity":1.5,"sea_surface_temperature":28.7,"time":"2026-12-18T22:15"},
            "current_units":{"time":"iso8601","interval":"seconds","ocean_current_velocity":"km/h","sea_surface_temperature":"°C"}}"""
        fun parseMarine(json: com.google.gson.JsonObject) = parseTerraMarine(json,11.37,142.59,now)
        val marine=checkNotNull(parseMarine(obj(raw)))
        assertEquals(1.5/3.6,marine.currentVelocityMs!!,1e-12)
        assertEquals("2026-12-18T22:15:00Z",marine.modelTimestampUtc)
        assertNull(parseMarine(obj(raw.replace("km/h","arbitrary")))?.currentVelocityMs)
        assertNull(parseMarine(obj(raw.replace(":0,",":3600,"))))
        assertNull(parseMarine(obj(raw.replace("2026-12-18T22:15","invalid"))))
        assertNull(parseMarine(obj(raw.replace("142.20836","184.0"))))
        assertNull(parseMarine(obj(raw.replace("142.20836","133.0"))))
        assertNull(parseMarine(obj(raw.replace("22:15","21:15"))))
        assertNull(parseMarine(obj(raw.replace("22:15","23:15"))))
        assertNull(parseMarine(obj(raw.replace("22:15","22:15+01:00"))))
    }

    @Test fun diskCopyHasCacheOriginAndCannotProduceInventedTelemetry() {
        val dir=folder.newFolder()
        val files=TerraFeedFiles(dir)
        val type=TerraTimedScalar::class.java
        assertNull(files.read("kp",type,now))
        val value=TerraTimedScalar(0.0,"2026-12-18T21:00:00Z")
        files.write("kp",value,now.minusSeconds(5))
        val reread=checkNotNull(TerraFeedFiles(dir).read("kp",type,now))
        assertEquals(value,reread.value)
        assertEquals(TerraFeedOrigin.CACHE,reread.origin)
        assertEquals(now.minusSeconds(5).toString(),reread.acquiredAtUtc)
        assertNull(files.read("kp",type,now.minusSeconds(10)))
    }

    @Test fun cachedPayloadIntegrityRejectsValidJsonChangesAndMislabelledFeed() {
        val dir=folder.newFolder()
        val files=TerraFeedFiles(dir)
        files.write("plasma",TerraTimedScalar(337.7,now.minusSeconds(1).toString(),"SOLAR1"),now)
        val plasma=java.io.File(dir,"plasma.json")
        val kp=java.io.File(dir,"kp.json")
        plasma.copyTo(kp)
        assertNull(files.read("kp",TerraTimedScalar::class.java,now))
        plasma.writeText(plasma.readText().replace("337.7","999.7"))
        assertNull(files.read("plasma",TerraTimedScalar::class.java,now))
    }

}
