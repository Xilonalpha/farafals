package com.synthesis.engine.xilon
import java.io.File
fun main(args:Array<String>){
 val set=PlanetHunterPolicy.ebCatalog(File(args[0]).readText())
 println("uniqueTics="+set.size)
 for(t in args.drop(1).map{it.toLong()})println("$t\t"+(t in set))
}
