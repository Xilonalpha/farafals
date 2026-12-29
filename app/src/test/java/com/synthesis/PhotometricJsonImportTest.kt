package com.synthesis
import com.synthesis.domain.model.exoplanet.ImportTimeUnit
import com.synthesis.domain.model.exoplanet.PhotometricTimeScale
import com.synthesis.viewmodel.exoplanet.AdvancedDiscoveryViewModel
import org.junit.Assert.*
import org.junit.Test
class PhotometricJsonImportTest {
    @Test fun equivalentNamedCsvAndJsonPreserveObservedFluxAndBjd() {
        val json="""[["Model","ERROR","JD_UTC","RNFLUX","BJD_TDB","AIRMASS CORR"],[0.2,"0.01",2460000.0,1.0,2460000.1,0.5],[0.2,0.02,2460000.1,0.9,2460000.2,0.7]]"""
        val csv="BJD_TDB,RNFLUX,ERROR\n2460000.1,1.0,0.01\n2460000.2,0.9,0.02"
        val a=AdvancedDiscoveryViewModel.parsePhotometricImportLines(json,ImportTimeUnit.BJD_TDB)
        val b=AdvancedDiscoveryViewModel.parsePhotometricImportLines(csv,ImportTimeUnit.BJD_TDB)
        assertEquals(2,a.points.size)
        assertEquals(b.points,a.points)
        assertEquals(PhotometricTimeScale.BJD_TDB,a.timeScale)
        assertEquals(2460000.1,a.points.first().bjdTime,0.0)
        assertTrue(a.timeOriginNote.contains("auxiliary fields not used"))
        assertTrue(AdvancedDiscoveryViewModel.isArchivePhotometryJson(json))
        assertEquals(com.synthesis.domain.model.exoplanet.PhotometricOrigin.UNKNOWN,
            com.synthesis.domain.model.exoplanet.PhotometryOriginPolicy.fromTabularImport(json,ImportTimeUnit.BJD_TDB,true))
    }
    @Test fun duplicateIdenticalCollapsesAndConflictingEpochsAreExcluded() {
        val json="""[["BJD_TDB","RNFLUX","ERROR"],[2460000.1,1.0,0.01],[2460000.1,1.0,0.01],[2460000.2,0.9,0.02],[2460000.2,0.8,0.02],[2460000.3,1.0,null]]"""
        val p=AdvancedDiscoveryViewModel.parsePhotometricImportLines(json,ImportTimeUnit.BJD_TDB)
        assertEquals(2,p.points.size)
        assertEquals(2460000.1,p.points[0].bjdTime,0.0)
        assertEquals(2460000.3,p.points[1].bjdTime,0.0)
        assertTrue(p.points[1].fluxError.isNaN())
    }
    @Test fun invalidShapesScalesModelsAndTrailingContentAreRejected() {
        val valid="""[["BJD_TDB","RNFLUX","ERROR"],[2460000.1,1.0,0.01]]"""
        assertTrue(AdvancedDiscoveryViewModel.parsePhotometricImportLines(valid,ImportTimeUnit.BTJD).points.isEmpty())
        for(bad in listOf("""[["BJD_TDB","Model","ERROR"],[2460000.1,1.0,0.01]]""",
            """[["BJD_TDB","RNFLUX","RNFLUX","ERROR"],[2460000.1,1.0,1.0,0.01]]""",
            """{"BJD_TDB":2460000.1,"RNFLUX":1.0,"ERROR":0.01}""",valid+" []"))
            assertTrue(bad,AdvancedDiscoveryViewModel.parsePhotometricImportLines(bad,ImportTimeUnit.BJD_TDB).points.isEmpty())
    }
    @Test fun invalidRowDoesNotShiftMeasurementsAndAuxiliaryObjectsIgnored() {
        val json="""[["BJD_TDB","RNFLUX","ERROR","AIRMASS"],[2460000.1,1.0,0.01,{"note":"auxiliary"}],[2460000.2,true,0.01,1.0],[2460000.3,0.9,null,1.0],[2460000.4,0.8]]"""
        val p=AdvancedDiscoveryViewModel.parsePhotometricImportLines(json,ImportTimeUnit.BJD_TDB)
        assertEquals(2,p.points.size)
        assertEquals(2460000.3,p.points.last().bjdTime,0.0)
        assertTrue(p.points.last().fluxError.isNaN())
        assertTrue(p.timeOriginNote.contains("invalid JSON rows=2"))
    }
}
