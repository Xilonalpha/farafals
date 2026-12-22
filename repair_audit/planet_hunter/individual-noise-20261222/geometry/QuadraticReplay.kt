package com.synthesis.engine.xilon
import kotlin.math.*
fun main(){
    println("period\tduration\tradius\timpact\tu1\tu2\texposure\ttime\tflux\tsemi_major\tinc_deg")
    for((p,d,k) in listOf(Triple(0.35,.025,.02),Triple(3.0,.13,.1),Triple(10.0,.2,.3))){
        for(b in listOf(0.0,0.5,0.95,1+k-.005)){
            for((u1,u2) in listOf(0.0 to 0.0, .3 to .2,.7 to -.2)){
                val model=HunterPhysicalTransitProfile.fromGeometry(p,0.0,d,k,b,u1,u2)!!
                for(exposure in listOf(20.0/86400,120.0/86400)){
                    val ts=(-60..60).map{it*d/100}
                    for(t in ts) {
                        val value=model.exposureProfile(t,exposure)
                        check(value.isFinite()&&value>=0&&value*k*k<=1)
                        check(abs(value-model.exposureProfile(-t,exposure))<1e-10)
                        println(listOf(p,d,k,b,u1,u2,exposure,t,1-k*k*value,model.aOverR,model.inclinationDegrees).joinToString("\t"))
                    }
                }
            }
        }
    }
    check(HunterPhysicalTransitProfile.fromGeometry(2.0,0.0,.2,.1,1.1,.3,.2)==null)
    check(HunterPhysicalTransitProfile.fromGeometry(2.0,0.0,.2,.1,.4,.7,.5)==null)
    check(HunterPhysicalTransitProfile.fromGeometry(2.0,0.0,.2,.1,.4,.1,-.2)==null)
}
