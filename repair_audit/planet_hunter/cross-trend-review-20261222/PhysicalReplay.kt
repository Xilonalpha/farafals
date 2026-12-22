package com.synthesis.engine.xilon
fun main(){
 println("period\tdurationDays\tdepth\tphase\tprofile")
 for((p,d,dep) in listOf(Triple(.463,.022,.0042),Triple(2.4,.11,.00005),Triple(1.7,.1,.036),Triple(6.26,.14,.00024))){
  val model=checkNotNull(HunterPhysicalTransitProfile.fromBox(p,0.0,d,dep))
  for(i in -100..100){
   val time=i*d/100
   println(listOf(p,d,dep,time,model.exposureProfile(time,120.0/86400)).joinToString("\t"))
  }
 }
}
