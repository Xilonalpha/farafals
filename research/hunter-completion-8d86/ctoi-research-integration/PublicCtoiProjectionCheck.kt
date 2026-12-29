package com.synthesis.service.worker
import com.google.gson.JsonParser
fun main() {
    var hosts=0; var total=0; var positiveTriplets=0; var positiveTripletsAndThreeErrors=0
    var promoted=0; var standalone=0; var declaredTrue=0; var declaredFalse=0; var unresolved=0; var known=0
    val ids=mutableSetOf<String>()
    generateSequence(::readLine).forEach { line ->
        val json=JsonParser.parseString(line).asJsonObject
        val tic=json.get("tic").asLong; val body=json.get("pipe").asString
        val rows=HunterCtoi.parseExperimental(body,tic)
        check(rows.isNotEmpty()); hosts++
        rows.forEach { row ->
            check(ids.add(row.id)); total++
            val a=row.candidateCatalogueAnnotation(tic); check(a.tic==tic); check(a.eventId==row.id)
            check(a.timing.epochBasis=="BJD_UNSPECIFIED_TIME_SCALE" && !a.timing.canMask && !a.timing.canSupportExactOrbitalAssociation)
            val triple=listOf(a.timing.periodDays,a.timing.epochBjd,a.timing.durationHours)
            if (triple.all{it.value!=null&&it.value>0.0}) {
                positiveTriplets++
                if(triple.all{it.reportedSingleError!=null&&it.reportedSingleError>0.0})positiveTripletsAndThreeErrors++
            }
            if(row.promotedToi!=null)promoted++
            when(row.isUnconfirmedCandidate){true->{declaredTrue++;if(row.promotedToi==null)standalone++};false->declaredFalse++;null->unresolved++}
            if(row.isKnownOrConfirmed)known++
        }
    }
    check(hosts==4936 && total==5139 && positiveTriplets==3769 && positiveTripletsAndThreeErrors==1456 && promoted==830)
    check(standalone==4259 && declaredTrue+declaredFalse+unresolved==total)
    println("PUBLIC_CTOI_CSV_PROJECTED_TO_PIPE hosts=$hosts rows=$total triplets=$positiveTriplets tripletsWithThreeErrors=$positiveTripletsAndThreeErrors promoted=$promoted standaloneDeclared=$standalone declaredTrue=$declaredTrue declaredFalse=$declaredFalse unresolved=$unresolved knownOrConfirmedLabels=$known")
    println("UNKNOWN_TIME_SCALE_NO_MASK_NO_EXACT_ORBITAL_ASSOCIATION_ALL_ROWS_PASS")
}
