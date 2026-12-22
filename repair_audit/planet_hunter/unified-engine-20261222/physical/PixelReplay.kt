package com.synthesis.engine.xilon
import java.io.DataInputStream
import java.io.File
import java.security.MessageDigest
fun main(args:Array<String>){
 println("tic\tlabel\tside\tsector\tfile\tsha\tstatus\tdiagnostic\tsignalWindows\tcontrolWindows\toffset\tcontrolOffset\tqualityRows\ttotalRows\toptimalPixels\tcapture\tuncertainty")
 for(line in File(args[0]).readLines().drop(1)){
    val r=line.split('\t');val f=File(args[1],r[4])
    if(!f.isFile){println(r.take(5).joinToString("\t")+"\tNA\tDOWNLOAD_UNAVAILABLE");continue}
    val digest=MessageDigest.getInstance("SHA-256")
    f.inputStream().use{inp->val buf=ByteArray(65536);while(true){val n=inp.read(buf);if(n<0)break;digest.update(buf,0,n)}}
    val sha=digest.digest().joinToString(""){"%02x".format(it)}
    try {
      val a=DataInputStream(f.inputStream().buffered()).use { TessPixelAudit.read(it,r[0],r[3].toInt(),r[6].toDouble(),r[5].toDouble(),r[7].toDouble()){} }
      println((r.take(5)+listOf(sha,a.status,a.diagnostic,a.events,a.controlEvents,a.offset,a.controlOffset,a.usableRows,a.totalRows,a.photometricAperturePixels,a.gaussianTargetCaptureFraction,a.offsetUncertaintyPixels)).joinToString("\t"))
    } catch(e:Exception){e.printStackTrace(System.err);println((r.take(5)+listOf(sha,"UNSUPPORTED_OR_INVALID",e::class.java.name+":"+e.message)).joinToString("\t"))}
 }
}
