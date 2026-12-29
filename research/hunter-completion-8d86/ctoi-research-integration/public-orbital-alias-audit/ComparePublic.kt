package com.synthesis.service.worker
import java.io.File
fun main(args:Array<String>) {
    val rows=File(args[0]).readLines()
    require(rows.size==830)
    var direct=0;var harmonic=0;var none=0;var complete=0;var positive=0;var missing=0
    val overlaps=IntArray(5)
    for (line in rows) {
        val x=line.split('\t');require(x.size==4)
        fun n(i:Int)=x[i].toDoubleOrNull()?.takeIf{it.isFinite()&&it>0}
        val a=HunterReportedCatalogueQuantity(n(0),reportedSingleError=n(1))
        val b=HunterReportedCatalogueQuantity(n(2),reportedSingleError=n(3))
        if(a.value==null||b.value==null){missing++;continue}
        positive++
        val r=candidateCataloguePeriodRelations(a,b)
        require(!r.getBoolean("canMask")&&!r.getBoolean("canSupportExactOrbitalAssociation"))
        if(!r.getBoolean("periodUncertaintyFirstAvailable")||!r.getBoolean("periodUncertaintySecondAvailable"))continue
        complete++
        val rr=r.getJSONArray("relations");val bools=(0 until 5).map{rr.getJSONObject(it).getBoolean("reportedIntervalsOverlap")}
        bools.forEachIndexed{i,v->if(v)overlaps[i]++}
        if(bools[0])direct++ else if(bools.any{it})harmonic++ else none++
    }
    check(positive==670&&missing==160&&complete==180&&direct==108&&harmonic==9&&none==63)
    check(overlaps.contentEquals(intArrayOf(108,6,1,2,0)))
    println("ACTUAL_KOTLIN_PUBLIC_830_PERIOD_PAIRS_PARITY positive=$positive complete=$complete direct=$direct harmonicOnly=$harmonic noOverlap=$none, NOT_ORBITAL_IDENTITY")
}
