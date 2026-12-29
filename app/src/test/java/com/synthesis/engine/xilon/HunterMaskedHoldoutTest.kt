package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class HunterMaskedHoldoutTest {
    private val period=1.0;private val epoch=.5;private val hours=2.4;private val depth=.01

    /** Explicit artificial control: raw model has identical events; the supplied
     * historical trend absorbed the third dip. This is not a real observation. */
    private fun artificial(): List<RawFitsCadence> = (0..2304).map { i ->
        val t=i/720.0
        val inTransit=abs(Math.IEEEremainder(t-epoch,period))<hours/48
        val raw=if(inTransit)1-depth else 1.0
        val original=if(inTransit && t<2.0)-depth else 0.0
        RawFitsCadence(t,raw,original,.0002,.0002)
    }
    private fun evaluate(rows: List<RawFitsCadence>,eligible:Boolean=true,veto:Boolean=true) =
        HunterMaskedHoldout.evaluate(rows,epoch,period,hours,depth,eligible,{ veto })

    @Test fun maskedRescueRetainsStrictAllEventRuleAndIndependentControls() {
        val x=evaluate(artificial())
        assertEquals(2,x.baseline.supported)
        assertEquals(3,x.baseline.covered)
        assertTrue(x.status,x.applied)
        assertEquals(3,x.effective.supported)
        assertEquals(x.baseline.covered,x.effective.covered)
        assertTrue(x.effective.hasControlCoverage)
        assertEquals(0,x.effective.control)
        assertEquals(listOf(25,50,75),x.separateControls.map{it.percent})
        assertTrue(x.separateControls.all{it.hits==0&&it.covered>0})
        assertEquals(.125,checkNotNull(x.extraControl).phase,0.0)
        assertEquals(0,x.extraControl!!.hits)
    }

    @Test fun noRescueWithoutOriginalErrorsOrEligibilityOrMorphology() {
        val rows=artificial()
        for(x in listOf(evaluate(rows,false),evaluate(rows,true,false),
            evaluate(rows.map{it.copy(rawFluxError=null)}))) {
            assertFalse(x.applied)
            assertEquals(x.baseline,x.effective)
        }
    }

    @Test fun independentlyMaskedControlsDoNotPermitHiddenSecondary() {
        val rows=artificial().map { r ->
            if(abs(Math.IEEEremainder(r.btjd-epoch-.25,period))<hours/48)
                r.copy(rawFlux=1-depth)
            else r
        }
        val x=evaluate(rows)
        assertFalse(x.applied)
        assertEquals(x.baseline,x.effective)
    }

    @Test fun cancellationPropagates() {
        assertThrows(IllegalStateException::class.java){
            HunterMaskedHoldout.evaluate(artificial(),epoch,period,hours,depth,true,{true}) {
                error("cancelled")
            }
        }
    }
    @Test fun researchObserverRecordsOnlyExistingVisitedGateCalls() {
        val receipts=linkedMapOf<String,SectorCheck>()
        val counts=linkedMapOf<Pair<String,Int>,MutableList<HunterGateWindowMeasurement>>()
        val observer=object:HunterMaskedHoldout.GateObserver {
            override fun retain(route:String,phase:Int,value:HunterGateWindowMeasurement) {
                counts.getOrPut(route to phase){mutableListOf()}.add(value)
            }
            override fun complete(route:String,rows:List<RawFitsCadence>,epoch:Double,result:SectorCheck) {
                assertNull(receipts.put(route,result))
                for(phase in listOf(0,25,50,75)) {
                    val values=counts[route to phase].orEmpty()
                    val ctl=result.controls.singleOrNull { it.percent==phase }
                    val covered=if(phase==0)result.covered else ctl?.covered
                    val supported=if(phase==0)result.supported else ctl?.hits
                    if(values.isNotEmpty()){
                        assertEquals(covered,values.count{it.rows>=2})
                        assertEquals(supported,values.count{it.supported})
                    }
                }
            }
        }
        val rows=artificial()
        val expected=evaluate(rows)
        val actual=HunterMaskedHoldout.evaluate(rows,epoch,period,hours,depth,true,{true},observer,{})
        assertEquals(expected,actual)
        assertTrue(actual.applied)
        assertEquals(listOf("BASELINE","MASKED_PRIMARY","MASKED_CONTROL_25","MASKED_CONTROL_50",
            "MASKED_CONTROL_75","BASELINE_EXTRA_125","MASKED_EXTRA_125"),receipts.keys.toList())
        assertEquals(actual.baseline,receipts["BASELINE"])
        receipts.clear();counts.clear()
        val early=HunterMaskedHoldout.evaluate(rows,epoch,period,hours,depth,false,{true},observer,{})
        assertEquals(evaluate(rows,false),early)
        assertEquals(listOf("BASELINE"),receipts.keys.toList())
    }

}
