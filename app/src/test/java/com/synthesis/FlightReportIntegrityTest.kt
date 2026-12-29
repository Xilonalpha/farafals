package com.synthesis

import com.synthesis.domain.model.flight.*
import com.synthesis.service.FlightReadinessDossierExporter
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FlightReportIntegrityTest {
 @get:Rule val folder=TemporaryFolder()
 @Test fun exportedPairHasOneGenerationAndDigestBindsContent() { runBlocking {
    val e=FlightReadinessDossierExporter(folder.root)
    val d=FlightReadinessDossier("fixture","2026-01-01T00:00:00Z",assessedTrlLevel=0,
        totalBenchmarksCount=0,passedBenchmarksCount=0,qualificationRatePercent=0.0,averageErrorPercent=0.0,
        maxObservedErrorPercent=0.0,allLocalBenchmarksPassed=false,verificationHash="untrusted",
        benchmarkResults=emptyList(),systemEnvironment=FlightSystemEnvironment(memoryFootprintMb=12,parallelCoresCount=1),
        protocolCompliance=FlightProtocolCompliance())
    val (json,md)=e.exportDossierFiles(d)
    assertEquals(json.parentFile,md.parentFile)
    val payload=JsonParser.parseString(json.readText()).asJsonObject
    val digest=payload.remove("localPayloadSha256").asString
    val check=java.security.MessageDigest.getInstance("SHA-256").digest(payload.toString().toByteArray())
        .joinToString(""){ "%02x".format(it.toInt() and 255) }
    assertEquals(check,digest)
    assertTrue(md.readText().contains(digest))
    assertTrue(md.readText().contains("Not a NASA/ESA certification"))
    assertFalse(md.readText().contains("untrusted"))
    val (next,_) = e.exportDossierFiles(d.copy(systemEnvironment=d.systemEnvironment.copy(memoryFootprintMb=13)))
    assertNotEquals(next.parentFile,json.parentFile)
    assertNotEquals(JsonParser.parseString(next.readText()).asJsonObject["localPayloadSha256"].asString,digest)
    assertFalse(json.parentFile.parentFile.listFiles()!!.any { it.name.startsWith(".pending") })
 } }
}
