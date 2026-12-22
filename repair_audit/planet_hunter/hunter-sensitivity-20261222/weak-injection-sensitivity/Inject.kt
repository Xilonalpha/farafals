package com.synthesis.engine.xilon
import java.io.File
import java.security.MessageDigest
import kotlin.math.*
private data class Ref(val tic:String,val name:String,val p:Double,val h:Double,val ppm:Double)
private data class Arm(val tic:String,val name:String,val p:Double,val h:Double,val ppm:Double,val phase:Double)
private fun cumulative(x:Double,d:Double):Double { val h=d/2;val ingress=d*.2;val flat=h-ingress;val u=abs(x).coerceAtMost(h);val part=(u-flat).coerceAtLeast(0.0);return sign(x)*(min(u,flat)+part-part*part/(2*ingress)) }
private fun template(t:Double,epoch:Double,p:Double,d:Double):Double { val x=Math.IEEEremainder(t-epoch,p);val exp=120.0/86400;return ((cumulative(x+exp/2,d)-cumulative(x-exp/2,d))/exp).coerceIn(0.0,1.0) }
private fun match(fitP:Double,fitT:Double,p:Double,e:Double,h:Double,rows:List<RawFitsCadence>):Boolean = abs(fitP/p-1)<=.01 && listOf(rows.first().btjd,rows.last().btjd).all{t->val k=round((t-e)/p);abs(Math.IEEEremainder(fitT-(e+k*p),fitP))<=h/48}
private fun hash(f:File)=MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}
fun main(args:Array<String>){
 val side=args[0];val dir=File(args[1]);val engine=Engine()
 val refs=File(dir,"timing.tsv").readLines().drop(1).map{it.split('\t')}.filter{it.size>=8&&it[2]=="KOI_CUMULATIVE"}.map{Ref(it[0],it[1],it[4].toDouble(),it[6].toDouble(),it[7].toDouble())}
 val arms=refs.groupBy{it.tic}.flatMap{(tic,rs)->listOf(Arm(tic,"CONTROL",rs.first().p,rs.first().h,0.0,.137))+rs.flatMap{r->listOf(1.0,3.0).flatMap{k->listOf(.137,.683).map{Arm(tic,r.name,r.p,r.h,k*r.ppm,it)}}}}
 val frozen=if(side=="B")File(dir,"A.tsv").readLines().drop(1).associateBy{it.split('\t').take(6).joinToString("\t")}else emptyMap()
 val receipts=File(dir,"$side-receipts.tsv").readLines().map{it.split('\t')}.groupBy{it[0]}
 fun load(tic:String)=receipts.getValue(tic).sortedBy{it[1]}.map{r->val f=File(File(dir,"fits"),r[3]);check(f.length()==r[5].toLong()&&hash(f)==r[4]);val x=requireNotNull(requireNotNull(engine.parseTessFitsLightCurve(f)).measuredRows());check(x.headerTicId?.trim()?.toLongOrNull()==tic.toLong()&&x.sector==r[2].toInt()&&matchesTessCadence(x.nativeCadenceSeconds,120)&&x.fluxColumnName=="PDCSAP_FLUX"&&x.qualityFlagStatus=="FILTERED_QUALITY_ZERO"&&x.fluxErrors!=null);x}
 if(side=="A")println("tic\tname\tinjectedPeriod\tinjectedDurationHours\tinjectedDepthPpm\tphase\tinjectedEpoch\trows\tspan\tgrid\tminP\tmaxP\tfitP\tfitEpoch\tfitDurationHr\tfitDepthPpm\tuncensoredSDE\tAqual\tAmorph\tAidentity")
 else println("tic\tname\tinjectedPeriod\tinjectedDurationHours\tinjectedDepthPpm\tphase\tBRows\tBSpan\tBstatus\tBcovered\tBsupport\tBcontrols\tBrepeat\tBmorph\tBidentity\taliasConflict\tfullScopedInjectedMatch\tknownTimingBcovered\tknownTimingBsupport")
 for((tic,items) in arms.groupBy{it.tic}){
  val tables=load(tic)
  check(tables.size==2&&tables.first().times.last()<tables.last().times.first())
  for(r in items){
   val prefix=listOf(r.tic,r.name,r.p,r.h,r.ppm,r.phase).joinToString("\t")
   val row=if(side=="B")frozen.getValue(prefix).split('\t')else null
   val epoch=row?.get(6)?.toDouble()?:tables.first().times.first()+r.phase*r.p
   fun curves(data:List<Engine.ParsedFitsTable>)=data.flatMap{x->engine.detrendLightCurve(x.times,DoubleArray(x.fluxes.size){i->x.fluxes[i]*(1-r.ppm/1e6*template(x.times[i],epoch,r.p,r.h/24))},x.fluxErrors,true,true)}
   val rows=curves(tables);val span=rows.last().btjd-rows.first().btjd
   if(side=="A"){
    val w=requireNotNull(HunterResiduals.periodWindow(span,span,1))
    val res=engine.runBoxLeastSquares(rows,w.minimum,w.maximum,w.gridPoints);val fit=requireNotNull(res.diagnosticBox)
    val sh=engine.computeOddEvenAndSecondary(rows,fit.periodDays,fit.epochBtjd,fit.durationHours)
    val aq=res.isSignificant&&res.weightingMode=="WEIGHTED_FLUX_ERR"&&HunterResiduals.coveragePass(1,res.distinctTransitEpochsCount)&&res.sde>=HunterResiduals.minimumSde(1)&&HunterResiduals.depthGate(res.transitDepthPpm)==HunterResiduals.DepthGate.WITHIN&&res.bestPeriodDays in w.minimum..w.maximum&&res.bestEpochBtjd.isFinite()&&res.transitDurationHours>0&&res.transitDurationHours<6*res.bestPeriodDays
    println(prefix+"\t"+listOf(epoch,rows.size,span,w.gridPoints,w.minimum,w.maximum,fit.periodDays,fit.epochBtjd,fit.durationHours,fit.depthPpm,res.uncensoredSde,aq,PlanetHunterPolicy.passesVeto(sh.oddEvenSigmaDiff,sh.secondarySnr),r.ppm>0&&match(fit.periodDays,fit.epochBtjd,r.p,epoch,r.h,rows)).joinToString("\t"))
   }else{
    val arow=checkNotNull(row);val p=arow[12].toDouble();val ep=arow[13].toDouble();val h=arow[14].toDouble();val d=arow[15].toDouble()/1e6
    val sh=engine.computeOddEvenAndSecondary(rows,p,ep,h);val held=predictSector(rows,ep,p,h,d);val repeat=HunterResiduals.passesRepeat(1,held);val bm=PlanetHunterPolicy.passesVeto(sh.oddEvenSigmaDiff,sh.secondarySnr);val bi=r.ppm>0&&match(p,ep,r.p,epoch,r.h,rows)
    val alias=if(repeat&&bm&&arow[17]=="true"&&arow[18]=="true")thirdAliasConflict(curves(File(dir,"A-receipts.tsv").readLines().map{it.split('\t')}.filter{it[0]==tic}.sortedBy{it[1]}.map{z->val f=File(File(dir,"fits"),z[3]);check(hash(f)==z[4]);requireNotNull(requireNotNull(engine.parseTessFitsLightCurve(f)).measuredRows())}),rows,ep,p,h,d,1)else null
    val known=if(r.ppm>0)predictSector(rows,epoch,r.p,r.h,r.ppm/1e6)else null
    println(prefix+"\t"+listOf(rows.size,span,held.status,held.covered,held.supported,held.control,repeat,bm,bi,alias,r.ppm>0&&arow[19]=="true"&&bi&&arow[17]=="true"&&arow[18]=="true"&&repeat&&bm&&alias==false,known?.covered,known?.supported).joinToString("\t"))
   }
  }
 }
}
