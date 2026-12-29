package com.synthesis.engine.xilon

import java.io.File
import java.security.MessageDigest
import kotlin.math.*

/** A-frozen mask-aware detrending. Retains the old exact median and the complete row set.
 * A new baseline is computed for each evaluated phase, including controls.
 */
internal object MaskedReview {
    data class Source(val time: Double,val flux: Double,val error: Double?)
    fun flatten(rows: List<Source>, epoch: Double, period: Double, hours: Double,
                exposureSeconds: Double=120.0, masked: Boolean=true, checkActive: ()->Unit={}): List<RawFitsCadence>? {
        if(rows.isEmpty()||!period.isFinite()||period<=0||!epoch.isFinite()||!hours.isFinite()||hours<=0||hours>=period*6||
           !exposureSeconds.isFinite()||exposureSeconds<=0)return null
        val mask=BooleanArray(rows.size)
        val half=(hours/24+exposureSeconds/86400)/2
        for(i in rows.indices){
            if((i and 255)==0)checkActive()
            val r=rows[i]
            if(!r.time.isFinite()||!r.flux.isFinite()||(i>0&&r.time<=rows[i-1].time))return null
            val offset=r.time-epoch
            if(!offset.isFinite()||abs(offset/period)>=4503599627370496.0)return null
            mask[i]=masked&&abs(Math.IEEEremainder(offset,period))<=half
        }
        val out=ArrayList<RawFitsCadence>(rows.size)
        var start=0
        while(start<rows.size){
            var end=start+1
            while(end<rows.size&&rows[end].time-rows[end-1].time<=.25)end++
            val window=MaskedCenteredMedianWindow()
            var left=start;var right=start
            for(i in start until end){
              if((i and 255)==0)checkActive()
              val t=rows[i].time
              while(right<end&&rows[right].time<=t+.5){
                  if(!mask[right])window.add(rows[right].flux)
                  right++
              }
              while(left<right&&rows[left].time<t-.5){
                  if(!mask[left])window.remove(rows[left].flux)
                  left++
              }
              val med=window.median()
              if(!med.isFinite()||med<=0)return null
              val norm=rows[i].flux/med-1
              if(!norm.isFinite()||norm < -1 || norm > .25)return null
              out+=RawFitsCadence(t,rows[i].flux,norm,rows[i].error?.takeIf{it.isFinite()&&it>0}?.div(med))
            }
            start=end
        }
        checkActive()
        return out
    }
}
private data class Trial(val tic:String,val cohort:String,val cls:String,val mode:String,val period:Double,val epoch:Double,val hours:Double,val depth:Double,val aMorph:String,val bMorph:String,val alias:String)
fun main(args:Array<String>){
 val repo=File(args[0]);val data=File(args[1]);val e=Engine()
 val parent=File(repo,"repair_audit/planet_hunter")
 val short=File(parent,"unified-followup-20261222")
 val all=File(parent,"independent-astropy-grid-20261222")
 val trials=mutableListOf<Trial>()
 val manifest=mutableMapOf<String,List<String>>()
 for(r in File(short,"panel.tsv").readLines().drop(1).map{it.split('\t')})manifest[r[0]]=r
 for(r in File(short,"result.tsv").readLines().drop(1).map{it.split('\t')}.filter{it[2]=="KOTLIN"}){
   trials+=Trial(r[0],"short",manifest.getValue(r[0]).last(),r[1],r[5].toDouble(),r[6].toDouble(),r[7].toDouble(),r[8].toDouble()/1e6,r[17],r[18],r[19])
 }
 for(cohort in listOf("fresh","weak")){
  val folder=File(all,cohort)
  for(r in File(folder,"manifest.tsv").readLines().drop(1).map{it.split('\t')})manifest[r[0]]=r
  val old=File(folder,"heldout-alias.tsv").readLines().map{it.split('\t')}.filter{it[1]=="KOTLIN"}.associateBy{it[0]}
  for(r in File(folder,"nominees.tsv").readLines().drop(1).map{it.split('\t')}.filter{it[1]=="KOTLIN"}){
    val a=old.getValue(r[0])
    trials+=Trial(r[0],cohort,manifest.getValue(r[0]).last(),"KOTLIN",r[2].toDouble(),r[3].toDouble(),r[4].toDouble()*24,r[5].toDouble(),a[11],a[12],a[13])
  }
 }
 println("tic\tcohort\tclass\tephemerisMode\tperiod\tmode\tphase\tn\tcovered\tsupported\tinternalControls\toldA_morph\toldB_morph\toldAlias\tnewBmorph")
 for(t in trials){
  try{
   val r=manifest.getValue(t.tic)
   val f=File(data,r[4])
   check(f.exists())
   check(MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}==r[6])
   val parsed=requireNotNull(e.parseTessFitsLightCurve(f.readBytes()))
   check(parsed.headerTicId?.trim()?.toLongOrNull()==t.tic.toLong()&&parsed.sector==r[2].toInt()&&
     matchesTessCadence(parsed.nativeCadenceSeconds,120)&&parsed.fluxColumnName=="PDCSAP_FLUX"&&parsed.qualityFlagStatus=="FILTERED_QUALITY_ZERO")
   val base=e.detrendLightCurve(parsed.times,parsed.fluxes,parsed.fluxErrors,true,t.mode!="CI_EXACT_TREND")
   // Existing admitted original chronology & raw errors. Conflicts already rejected by native caller.
   val raw=parsed.times.indices.associateBy{parsed.times[it]}
   val source=base.map{row->val i=raw.getValue(row.btjd);check(parsed.fluxes[i]==row.rawFlux);MaskedReview.Source(row.btjd,row.rawFlux,parsed.fluxErrors?.get(i))}
   for(mode in listOf("BASE","SEGMENTED_UNMASKED","MASKED"))for(phase in listOf(0.0,.25,.5,.75,.125)){
    val c=t.epoch+phase*t.period
    val rows=when(mode){
      "BASE"->base
      else->MaskedReview.flatten(source,c,t.period,t.hours,120.0,mode=="MASKED")
    }
    if(rows==null){println(listOf(t.tic,t.cohort,t.cls,t.mode,t.period,mode,phase,null,null,null,null,t.aMorph,t.bMorph,t.alias,null).joinToString("\t"));continue}
    check(rows.map{it.btjd}==base.map{it.btjd})
    val check=predictSector(rows,c,t.period,t.hours,t.depth)
    val bm=e.computeOddEvenAndSecondary(rows,t.period,c,t.hours)
    println(listOf(t.tic,t.cohort,t.cls,t.mode,t.period,mode,phase,rows.size,check.covered,check.supported,check.control,t.aMorph,t.bMorph,t.alias,
      PlanetHunterPolicy.passesVeto(bm.oddEvenSigmaDiff,bm.secondarySnr)).joinToString("\t"))
   }
  }catch(x:Exception){System.err.println("UNAVAILABLE\t${t.tic}\t${t.mode}\t${x.message}")}
 }
}

private class MaskedCenteredMedianWindow {
    private val lo = java.util.TreeMap<Double, Int>()
    private val hi = java.util.TreeMap<Double, Int>()
    private var lowCount = 0
    private var highCount = 0

    private fun increment(map: java.util.TreeMap<Double, Int>, x: Double) {
        map[x] = (map[x] ?: 0) + 1
    }

    private fun decrement(map: java.util.TreeMap<Double, Int>, x: Double) {
        val count = checkNotNull(map[x])
        if (count == 1) map.remove(x) else map[x] = count - 1
    }

    private fun balance() {
        if (lowCount > highCount + 1) {
            val x = lo.lastKey()
            decrement(lo, x)
            increment(hi, x)
            lowCount--
            highCount++
        } else if (highCount > lowCount) {
            val x = hi.firstKey()
            decrement(hi, x)
            increment(lo, x)
            highCount--
            lowCount++
        }
    }

    fun add(x: Double) {
        if (lo.isEmpty() || x.compareTo(lo.lastKey()) <= 0) {
            increment(lo, x)
            lowCount++
        } else {
            increment(hi, x)
            highCount++
        }
        balance()
    }

    fun remove(x: Double) {
        if (lo.containsKey(x)) {
            decrement(lo, x)
            lowCount--
        } else {
            decrement(hi, x)
            highCount--
        }
        balance()
    }

    fun median(): Double = when {
        lowCount == 0 -> Double.NaN
        lowCount > highCount -> lo.lastKey()
        else -> lo.lastKey() / 2.0 + hi.firstKey() / 2.0
    }
}

