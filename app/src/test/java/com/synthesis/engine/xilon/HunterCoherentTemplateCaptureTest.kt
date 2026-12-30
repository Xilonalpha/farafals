package com.synthesis.engine.xilon
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.security.MessageDigest
class HunterCoherentTemplateCaptureTest {
    private fun rows(flat:Boolean=false)=(0 until 1800).map { i ->
        val t=i*.014;val phase=t-kotlin.math.floor(t)
        val y=if(flat)0.0 else (if(phase<.04||phase>.96)-.001 else .0001*kotlin.math.sin(i*.17))
        RawFitsCadence(t,1+y,y,.0001,.0001)
    }
    @Test fun exactOriginalAndOrderedTemplateDigest(){
        val a=rows();val records=ArrayList<ByteArray>();var grid:HunterCoherentGridEvidence?=null
        val old=HunterCoherentShadow.searchSingleDiscovery(a,1.0,.6,5.0,.08)
        val new=HunterCoherentShadow.searchSingleDiscoveryCaptured(a,1.0,.6,5.0,.08,{grid=it},{records.add(it)},{})
        assertEquals(old,new);assertEquals("SHADOW_LOCAL_ONLY",new.state)
        val g=checkNotNull(grid);val q=checkNotNull(g.templateEvidence)
        assertEquals(new.trialPeriods.toLong()*512L,q.visited);assertEquals(q.visited,records.size.toLong())
        val md=MessageDigest.getInstance("SHA-256");var positive=0L;var finite=0L;var unavailable=0L
        var max=Double.NEGATIVE_INFINITY;var min=Double.POSITIVE_INFINITY
        for(bytes in records){
            assertEquals(37,bytes.size);md.update(bytes);val buf=ByteBuffer.wrap(bytes);buf.int;buf.int;buf.int
            val status=buf.get().toInt();buf.long;buf.long;val score=Double.fromBits(buf.long)
            if(status==0)unavailable++ else if(status==1){finite++;if(score>0)positive++;max=maxOf(max,score);min=minOf(min,score)}
        }
        assertEquals(q.finite,finite);assertEquals(q.positive,positive);assertEquals(q.structurallyUnavailable,unavailable)
        assertEquals(q.minSigned!!,min,0.0);assertEquals(q.maxSigned!!,max,0.0)
        assertEquals(q.orderedSha256,md.digest().joinToString(""){"%02x".format(it)})
    }
    @Test fun finiteZeroIsNotUnavailable(){
        var grid:HunterCoherentGridEvidence?=null
        val a=HunterCoherentShadow.searchSingleDiscovery(rows(true),1.0,.6,5.0,.08,{grid=it},{})
        assertEquals("NO_POSITIVE_BOX",a.state);val q=checkNotNull(checkNotNull(grid).templateEvidence)
        assertTrue(q.finite>0);assertEquals(0L,q.positive);assertEquals(0.0,q.maxSigned!!,0.0);assertEquals(0.0,a.maximumConditionalWhiteGain!!,0.0)
    }
    @Test fun incompleteSearchCannotReturnGrid(){
        var grid:HunterCoherentGridEvidence?=null
        assertTrue(runCatching { HunterCoherentShadow.searchSingleDiscovery(rows(),1.0,.6,5.0,.08,{grid=it},{error("cancelled")}) }.isFailure)
        assertNull(grid)
    }
}
