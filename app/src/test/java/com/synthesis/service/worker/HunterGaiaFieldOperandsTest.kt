package com.synthesis.service.worker

import com.synthesis.engine.xilon.*
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test
import org.json.JSONObject
import org.json.JSONArray

class HunterGaiaFieldOperandsTest {
    private val ra=359.999
    private val dec=0.0
    private fun star(id:Long,dxArcsec:Double,mag:Double,target:Boolean,targetG:Double?):GaiaNeighborStar {
        val nra=(ra+dxArcsec/3600.0+360.0)%360.0
        var dra=nra-ra;if(dra>180)dra-=360.0;if(dra< -180)dra+=360.0
        val dg=if(targetG!=null)mag-targetG else Double.NaN
        val flux=when{target->1.0;targetG!=null&&dg.isFinite()->10.0.pow(-0.4*dg);else->Double.NaN}
        return GaiaNeighborStar(id.toString(),nra,dec,dra*cos(Math.toRadians(dec))*3600.0,0.0,
            gaiaAngularSeparationArcsec(ra,dec,nra,dec),mag,dg,flux,1.1,null,null,target,"DR3")
    }
    private fun hash(rows:List<GaiaNeighborStar>):String=GaiaRosterDigest().apply{
        rows.map{it.sourceId}.sortedBy{it.toLong()}.forEach(::add)
    }.finish()
    @Test fun exactParsedProxyAndLargeIdsAreBound() {
        val rows=listOf(star(9007199254740993,0.0,10.0,true,10.0),star(9007199254740995,30.0,12.0,false,10.0),
            star(9007199254740996,50.0,11.0,false,10.0)).sortedBy{it.separationArcsec}
        val e=hunterGaiaFieldOperands(ra,dec,rows,hash(rows),rows[0].sourceId,10.0,rows[1].fluxRatio,"WARN")
        assertTrue(e.toString(),validHunterGaiaFieldOperands(e))
        val field=JSONObject().put("raDeg",ra).put("decDeg",dec).put("gaiaNeighbours",rows.size)
            .put("gaiaRosterSha256",hash(rows)).put("gaiaTargetSourceId",rows[0].sourceId)
            .put("crowdingStatus","WARN").put("crowdingRatio",rows[1].fluxRatio).put("ruwe",1.1)
            .put("ruweStatus","PASS").put("gaiaRelease","DR3")
            .put("gaiaSourceIds",JSONArray(rows.map{it.sourceId}.sortedBy{it.toLong()}))
        assertTrue(gaiaOperandMatchesField(e,field))
        assertFalse(gaiaOperandMatchesField(e,JSONObject(field.toString()).put("crowdingRatio",0.0)))
        val corrupt=JSONObject(e.toString())
        corrupt.getJSONArray("rows").getJSONObject(1).put("fluxRatioBits","0")
        assertFalse(validHunterGaiaFieldOperands(corrupt))
        val badId=JSONObject(e.toString());badId.getJSONArray("rows").getJSONObject(1).put("sourceId","9007199254740993")
        assertFalse(validHunterGaiaFieldOperands(badId))
    }
    @Test fun ambiguousSourceDoesNotBecomeAZeroContaminationClaim() {
        val rows=listOf(star(9007199254740993,0.0,10.0,false,null),star(9007199254740995,3.0,12.0,false,null))
        val e=hunterGaiaFieldOperands(ra,dec,rows,hash(rows),null,null,Double.NaN,"UNAVAILABLE")
        assertTrue(validHunterGaiaFieldOperands(e))
        assertFalse(validHunterGaiaFieldOperands(JSONObject(e.toString()).put("crowdingRatioBits","0")))
    }
    @Test fun unavailableProviderAndVerifiedEmptyRosterRemainDistinct() {
        val a=hunterGaiaFieldOperands(ra,dec,emptyList(),null,null,null,Double.NaN,"UNAVAILABLE")
        val b=hunterGaiaFieldOperands(ra,dec,emptyList(),hash(emptyList()),null,null,Double.NaN,"UNAVAILABLE")
        assertTrue(validHunterGaiaFieldOperands(a));assertTrue(validHunterGaiaFieldOperands(b))
        assertNotEquals(a.getString("status"),b.getString("status"))
        assertFalse(validHunterGaiaFieldOperands(JSONObject(a.toString()).put("crowdingStatus","WARN")))
    }
}
