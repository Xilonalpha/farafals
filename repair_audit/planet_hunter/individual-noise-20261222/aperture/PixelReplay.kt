package com.synthesis.engine.xilon
import java.io.DataInputStream
import java.io.File
fun main(args:Array<String>){
 val f=File(args[0])
 val a=DataInputStream(f.inputStream().buffered()).use { TessPixelAudit.read(it,"178284729",4,1412.7010952811065,2.2354928230661564,1.047887260812261){} }
 println(a)
 check(a.gaussianTargetCaptureFraction != null)
}
