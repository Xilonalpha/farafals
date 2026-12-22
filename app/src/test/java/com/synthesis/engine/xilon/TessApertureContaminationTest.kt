package com.synthesis.engine.xilon
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class TessApertureContaminationTest {
    private val model = TessApertureContamination
    private val pixel = listOf(TessApertureContamination.Pixel(1,1))
    @Test fun independentNormalCdfReference() {
        // Values from independent Python math.erf analytical Gaussian CDF.
        assertEquals(.2450397758798454, model.capture(pixel,1.0,1.0)!!,1e-14)
        assertEquals(.20235654736987785, model.capture(pixel,1.5,1.0)!!,1e-14)
        assertEquals(.11372591965522133, model.capture(pixel,2.0,1.0)!!,1e-14)
        assertEquals(.011049263589315385, model.capture(pixel,3.0,1.0)!!,1e-14)
        val full = (1..11).flatMap { x -> (1..11).map { y -> TessApertureContamination.Pixel(x,y) } }
        assertTrue(model.capture(full,6.0,6.0)!! > 1-1e-11)
        assertNull(model.capture(pixel+pixel,1.0,1.0))
        assertNull(model.capture(emptyList(),1.0,1.0))
    }
    @Test fun sapAndPdcsapNeverDoubleCorrect() {
        val sources=listOf(TessApertureContamination.Source("target",1.0,1.0,10.0),
            TessApertureContamination.Source("neighbour",1.0,1.0,12.5))
        val sap=model.evaluate(pixel,sources,"target",.1,"SAP_FLUX",true)!!
        val pdcsap=model.evaluate(pixel,sources,"target",.1,"PDCSAP_FLUX",true)!!
        assertEquals(1/1.1,sap.targetFluxFraction,1e-14)
        assertEquals(.1,sap.rawApertureDepthFraction,1e-14)
        assertEquals(.1/1.1,pdcsap.rawApertureDepthFraction,1e-14)
        assertEquals(.11,sap.sources[0].requiredDepthFraction,1e-14)
        assertEquals(.1,pdcsap.sources[0].requiredDepthFraction,1e-14)
        assertEquals(1.1,sap.sources[1].requiredDepthFraction,1e-14)
        assertFalse(sap.sources[1].compatibleWithModel)
        assertEquals(1.0,pdcsap.sources[1].requiredDepthFraction,1e-14)
    }
    @Test fun incompleteInputsAreUnknown() {
        val good=listOf(TessApertureContamination.Source("target",1.0,1.0,10.0))
        assertNull(model.evaluate(pixel,good,"target",.1,"PDCSAP_FLUX",false))
        assertNull(model.evaluate(pixel,good.map { it.copy(tMag=null) },"target",.1,"PDCSAP_FLUX",true))
        assertNull(model.evaluate(pixel,good,"unknown",.1,"PDCSAP_FLUX",true))
        assertNull(model.evaluate(pixel,good,"target",.1,"KSPSAP_FLUX",true))
        assertNull(model.evaluate(pixel,good+good,"target",.1,"PDCSAP_FLUX",true))
    }
}
