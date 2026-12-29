package com.synthesis.engine.xilon
import java.io.File
import java.security.MessageDigest
fun main(a:Array<String>) {
  val e=Engine()
  println("tic\tclass\tcohort\tbase_morph\told_cov\told_supported\told_status\tnew_cov\tnew_supported\tnew_status\tmask_status\tphase_hits\textra_hits")
  for(line in File(a[0]).readLines()) {
    val r=line.split('\t')
    try{
       val file=File(r[4]);val bytes=file.readBytes()
       check(MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}==r[5])
       val p=checkNotNull(e.parseTessFitsLightCurve(bytes))
       check(p.headerTicId?.trim()?.toLongOrNull()==r[0].toLong()&&p.sector==r[3].toInt()&&matchesTessCadence(p.nativeCadenceSeconds,120)&&p.fluxColumnName=="PDCSAP_FLUX"&&p.qualityFlagStatus=="FILTERED_QUALITY_ZERO")
       val b=e.detrendLightCurve(p.times,p.fluxes,p.fluxErrors,true,r[10].toBoolean())
       val t=r[6].toDouble();val period=r[7].toDouble();val h=r[8].toDouble();val depth=r[9].toDouble()
       val morph: (List<RawFitsCadence>)->Boolean={rows->val m=e.computeOddEvenAndSecondary(rows,period,t,h);PlanetHunterPolicy.passesVeto(m.oddEvenSigmaDiff,m.secondarySnr)}
       val q=HunterMaskedHoldout.evaluate(b,t,period,h,depth,true,morph)
       println(listOf(r[0],r[1],r[2],morph(b),q.baseline.covered,q.baseline.supported,q.baseline.status,q.effective.covered,q.effective.supported,q.effective.status,q.status,q.separateControls.joinToString("/") { it.hits.toString() },q.extraControl?.hits).joinToString("\t"))
    }catch(x:Exception){System.err.println("UNAVAILABLE\t${r[0]}\t${x.message}")}
  }
}
