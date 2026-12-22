package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test

class HunterOccultationPhysicsTest {
    @Test fun publishedDvFormulaSeparateFromBandpassAndNoAssumedImpact() {
        val star=HunterOccultationPhysics.Star(1.0,1.0,6000.0)
        val p=2.0; val primary=.01; val sec=.0001
        val got=requireNotNull(HunterOccultationPhysics.evaluate(p,primary,sec,star))
        val expectedA=Math.cbrt(1.3271244e20*Math.pow(2*86400/(2*Math.PI),2.0))/6.957e8
        assertEquals(expectedA,got.aOverR,1e-12)
        assertEquals(sec*expectedA*expectedA/primary,got.reflectionOnlyAlbedo,1e-12)
        assertEquals(6000*Math.pow(sec/primary,.25),got.bolometricTemperatureProxy,1e-9)
        assertNull(got.tessBlackbodyBrightnessTemperature)
        assertNull(got.illustrativeTessOccultationEnvelope)
    }
    @Test fun physicalConditionalIntervalRejectsMissingOrInvalidErrors() {
        val star=HunterOccultationPhysics.Star(1.0,1.0,6000.0)
        val v=requireNotNull(HunterOccultationPhysics.evaluate(2.0,.01,.0001,star))
        val range=requireNotNull(HunterOccultationPhysics.albedoRange(2.0,.01,.0001,.00002,star,.1,.1))
        assertTrue(range.lower<v.reflectionOnlyAlbedo)
        assertTrue(range.upper>v.reflectionOnlyAlbedo)
        assertNull(HunterOccultationPhysics.albedoRange(2.0,.01,.0001,null,star,.1,.1))
        assertNull(HunterOccultationPhysics.albedoRange(2.0,.01,.0001,.00002,star,1.1,.1))
        assertNull(HunterOccultationPhysics.evaluate(.00001,.01,.0001,star))
        assertNull(HunterOccultationPhysics.evaluate(2.0,.01,0.0,star))
    }
    @Test fun photonWeightedResponseInvertsMonotonicBlackbody() {
        val band=listOf(HunterOccultationPhysics.PassbandPoint(600.0,.5),
            HunterOccultationPhysics.PassbandPoint(800.0,1.0),
            HunterOccultationPhysics.PassbandPoint(1000.0,.5))
        val star=HunterOccultationPhysics.Star(1.0,1.0,6000.0)
        val ratio=.01*HunterOccultationPhysics.photonFlux(2500.0,band)!!/
            HunterOccultationPhysics.photonFlux(6000.0,band)!!
        val result=requireNotNull(HunterOccultationPhysics.evaluate(2.0,.01,ratio/(1+ratio),star,band))
        assertEquals(2500.0,result.tessBlackbodyBrightnessTemperature!!,1e-8)
        assertNull(HunterOccultationPhysics.photonFlux(6000.0,band.reversed()))
    }
}
