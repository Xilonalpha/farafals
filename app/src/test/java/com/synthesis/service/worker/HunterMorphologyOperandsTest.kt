package com.synthesis.service.worker
import com.synthesis.engine.xilon.*
import org.json.JSONObject
import com.synthesis.data.remote.api.MastPortalApi
import java.lang.reflect.Proxy
import java.io.IOException
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

class HunterMorphologyOperandsTest {
    private val engine=TessFitsLightCurveEngine(
        Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,arrayOf(MastPortalApi::class.java)) { _,method,_ ->
            throw IOException("Offline fixture: "+method.name)
        } as MastPortalApi,
        OkHttpClient.Builder().addInterceptor { throw IOException("No network in morphology fixture") }.build()
    )
    private fun rows()=(0..2400).map { i ->
        val t=i/120.0
        val cycle=t/2.0
        val phase=cycle-kotlin.math.floor(cycle+.5)
        val sec=cycle-kotlin.math.floor(cycle)-.5
        val y=(if(kotlin.math.abs(phase)<.025)-.003 else if(kotlin.math.abs(sec)<.025)-.0002 else 0.0)+
            .0001*kotlin.math.sin(i*.07)
        RawFitsCadence(t,1+y,y,.00015)
    }
    private fun capture(data:List<RawFitsCadence>,p:Double,epoch:Double,hours:Double):JSONObject {
        var operands:TessFitsLightCurveEngine.MorphologyOperands?=null
        val actual=engine.computeOddEvenAndSecondary(data,p,epoch,hours) {
            assertNull(operands);operands=it
        }
        assertEquals(engine.computeOddEvenAndSecondary(data,p,epoch,hours),actual)
        return morphologyOperandsReceipt(checkNotNull(operands),actual).also {
            assertTrue(it.toString(),validMorphologyOperandsReceipt(it))
        }
    }
    @Test fun exactOperandReconstructionAndTamperRejection() {
        val x=capture(rows(),2.0,0.0,2.4)
        assertEquals("PARTITION_AND_ESTIMATES_RETURNED",x.getString("status"))
        assertFalse(x.isNull("oddEvenSigmaDiffBits"));assertFalse(x.isNull("secondarySnrBits"))
        val y=JSONObject(x.toString());y.getJSONObject("odd").put("error2Bits",1.0.toRawBits().toString())
        assertFalse(validMorphologyOperandsReceipt(y))
        assertFalse(validMorphologyOperandsReceipt(JSONObject(x.toString()).put("secondarySnrBits","0")))
        assertFalse(validMorphologyOperandsReceipt(JSONObject(x.toString()).put("outsideRows",0)))
        assertFalse(validMorphologyOperandsReceipt(JSONObject(x.toString()).put("vetoPass",!x.getBoolean("vetoPass"))))
    }
    @Test fun noMeasuredEclipseVersusNoCoverageAreDistinct() {
        val complete=capture(rows(),2.0,0.0,2.4)
        val noSecondary=rows().filter { r ->
            val t=r.btjd/2.0
            kotlin.math.abs(t-kotlin.math.floor(t)-.5)>=.025
        }
        val missing=capture(noSecondary,2.0,0.0,2.4)
        assertFalse(complete.isNull("secondaryDepthPpmBits"))
        assertTrue(missing.isNull("secondaryDepthPpmBits"))
        assertEquals(0,missing.getJSONObject("secondary").getInt("eligibleEvents"))
        assertFalse(missing.getBoolean("vetoPass"))
    }
    @Test fun invalidAndShortInputRetainAbsenceNotZero() {
        val short=capture(rows().take(19),2.0,0.0,2.4)
        assertEquals("INSUFFICIENT_INPUT_OR_NONPOSITIVE_PERIOD",short.getString("status"))
        assertTrue(short.isNull("orderedRows"));assertTrue(short.isNull("oddEvenSigmaDiffBits"))
        val invalid=capture(rows(),2.0,0.0,Double.NaN)
        assertEquals("INVALID_GEOMETRY",invalid.getString("status"))
        assertFalse(validMorphologyOperandsReceipt(JSONObject(invalid.toString()).put("secondarySnrBits","0")))
    }
}
