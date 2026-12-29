package com.synthesis.engine.xilon
import java.io.File
fun main(){
 val maps=(97..98).map { PlanetHunterPolicy.index(File("s$it.txt").readText(),it) }
 val r=HunterSurveyCoverage.roster(maps.map { it.keys })
 val excluded=PlanetHunterPolicy.ebCatalog(File("eb.csv").readText())
 val withheld=r.matchingSeedTics.count { it in excluded }
 println("sources=${maps.map { it.size }} union=${r.unionCount} intersection=${r.matchingSeedTics.size} outside=${r.outsideSeedIntersection} ebWithheld=$withheld eligible=${r.matchingSeedTics.size-withheld} independentlyEnumerated=${maps.flatMap{ it.keys }.toSet().size==r.unionCount}")
}
