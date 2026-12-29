package com.synthesis

import org.junit.Assert.*
import org.junit.Test
import com.google.gson.JsonParser
import com.synthesis.service.worker.PlanetHunterEvidenceExport

class AppBuildIdentityTest {
    private val sha = "0123456789abcdef0123456789abcdef01234567"

    @Test fun exactCommitRequiresCleanFullSha() {
        val clean=AppBuildIdentity.Identity("7.1",71,"com.syntesys.debug",sha,"CLEAN")
        assertEquals(sha,clean.exactCommit)
        assertNull(clean.copy(sourceState="DIRTY").exactCommit)
        assertNull(clean.copy(sourceState="CI_HEAD_MISMATCH").exactCommit)
        assertNull(clean.copy(sourceState="UNKNOWN").exactCommit)
        assertNull(clean.copy(head="123").exactCommit)
        assertNull(clean.copy(head=null).exactCommit)
    }

    @Test fun generatedVariantValuesAndExporterAreConsistent() {
        val current=AppBuildIdentity.current
        assertEquals(BuildConfig.VERSION_NAME,current.versionName)
        assertEquals(BuildConfig.VERSION_CODE,current.versionCode)
        assertEquals(BuildConfig.APPLICATION_ID,current.applicationId)
        if (current.sourceState=="CLEAN") assertNotNull(current.exactCommit)
        else assertNull(current.exactCommit)
        val snap=PlanetHunterEvidenceExport.Snapshot(null,null,"","",0,0,1)
        val root=JsonParser.parseString(PlanetHunterEvidenceExport.json(snap)).asJsonObject
        val build=root.getAsJsonObject("exporter_build")
        assertEquals(current.versionName,build["app_version_name"].asString)
        if (current.versionCode >= 0) assertEquals(current.versionCode.toString(),build["app_version_code"].asString)
        else assertTrue(build["app_version_code"].isJsonNull)
        assertEquals(current.sourceState,build["source_git_state"].asString)
        assertTrue(root["candidate"].isJsonNull)
        val csv=PlanetHunterEvidenceExport.csv(snap)
        assertTrue(csv.contains("\"exporter_source_git_head\""))
        assertTrue(csv.contains("\"exporter_source_exact_git_commit\""))
    }
}
